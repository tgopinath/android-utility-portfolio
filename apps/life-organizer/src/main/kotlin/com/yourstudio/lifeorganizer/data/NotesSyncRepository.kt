package com.yourstudio.lifeorganizer.data

import android.content.Context
import com.yourstudio.lifeorganizer.domain.NotesSync
import com.yourstudio.lifeorganizer.domain.RemoteRecord
import com.yourstudio.lifeorganizer.domain.SyncState
import com.yourstudio.lifeorganizer.domain.SyncedNote
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/** Where encrypted notes are kept: one map of note id -> record per sync space. */
interface NotesSyncRemote {
    suspend fun fetch(space: String): Map<String, RemoteRecord>
    suspend fun put(space: String, records: Map<String, RemoteRecord>)
}

/**
 * Firebase Realtime Database (project gopinath-apps) over its REST API: no SDK, no API key.
 * The database rules (firebase/notes-sync.rules.json) allow reading and writing one space by its
 * 64-character id but never listing spaces, and check every record's shape and size.
 */
class FirebaseRestNotesRemote(private val baseUrl: String = DEFAULT_URL) : NotesSyncRemote {
    private fun url(space: String) = URL("$baseUrl/lifeOrganizer/notesSync/$space/notes.json")

    override suspend fun fetch(space: String): Map<String, RemoteRecord> = withContext(Dispatchers.IO) {
        val c = (url(space).openConnection() as HttpURLConnection).apply { connectTimeout = 15_000; readTimeout = 30_000 }
        try {
            if (c.responseCode != 200) throw IOException("Sync server said ${c.responseCode}")
            val text = c.inputStream.bufferedReader().use { it.readText() }
            if (text.isBlank() || text == "null") return@withContext emptyMap()
            val o = JSONObject(text)
            o.keys().asSequence().mapNotNull { k ->
                val r = o.optJSONObject(k) ?: return@mapNotNull null
                if (!r.has("u") || !r.has("c")) null else k to RemoteRecord(r.getLong("u"), r.getString("c"))
            }.toMap()
        } finally { c.disconnect() }
    }

    override suspend fun put(space: String, records: Map<String, RemoteRecord>) = withContext(Dispatchers.IO) {
        if (records.isEmpty()) return@withContext
        val body = JSONObject().apply { records.forEach { (k, r) -> put(k, JSONObject().put("u", r.updatedAt).put("c", r.cipherText)) } }.toString()
        val c = (url(space).openConnection() as HttpURLConnection).apply {
            // HttpURLConnection has no PATCH; the REST API accepts this override header.
            requestMethod = "POST"; setRequestProperty("X-HTTP-Method-Override", "PATCH")
            doOutput = true; connectTimeout = 15_000; readTimeout = 30_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            if (c.responseCode != 200) throw IOException("Sync server said ${c.responseCode}")
        } finally { c.disconnect() }
    }

    companion object { const val DEFAULT_URL = "https://gopinath-apps-default-rtdb.asia-southeast1.firebasedatabase.app" }
}

data class SyncOutcome(val uploaded: Int, val added: Int, val updated: Int, val removed: Int, val unreadable: Int) {
    fun message(): String {
        val parts = listOfNotNull(
            added.takeIf { it > 0 }?.let { "$it new" }, updated.takeIf { it > 0 }?.let { "$it updated" },
            removed.takeIf { it > 0 }?.let { "$it removed" }, uploaded.takeIf { it > 0 }?.let { "$it sent" },
        )
        val base = if (parts.isEmpty()) "Notes are in sync." else "Synced: ${parts.joinToString(", ")}."
        return if (unreadable > 0) "$base $unreadable note${if (unreadable == 1) "" else "s"} couldn't be opened with this code." else base
    }
}

@Singleton
class NotesSyncRepository internal constructor(
    private val db: LifeDatabase,
    private val dir: File,
    private val remote: NotesSyncRemote,
    private val clock: () -> Long,
) {
    @Inject constructor(db: LifeDatabase, @ApplicationContext context: Context) : this(db, context.noBackupFilesDir, FirebaseRestNotesRemote(), System::currentTimeMillis)

    private val lock = Mutex()
    private val codeFile get() = File(dir, "notes_sync_code")
    private val stateFile get() = File(dir, "notes_sync_state.json")

    /** The sync code, or null when sync is off. Kept in no-backup storage so it never goes to a cloud backup. */
    fun code(): String? = codeFile.takeIf { it.exists() }?.readText()?.let(NotesSync::normalise)

    fun enable(code: String) { codeFile.writeText(code); stateFile.delete() }
    fun disable() { codeFile.delete(); stateFile.delete() }

    suspend fun sync(): SyncOutcome = lock.withLock {
        val code = code() ?: throw IllegalStateException("Sync is off")
        val space = NotesSync.spaceId(code)
        val records = remote.fetch(space)
        var unreadable = 0
        val remoteNotes = records.mapNotNull { (uid, r) -> NotesSync.decrypt(code, uid, r)?.let { uid to it } ?: run { unreadable++; null } }.toMap()
        val state = SyncState.fromJson(stateFile.takeIf { it.exists() }?.readText())
        val plan = NotesSync.plan(db.notes().allNotes(), state, remoteNotes, clock())

        // Upload first: if that fails nothing has changed on the phone and the next sync retries.
        remote.put(space, plan.uploads.associate { it.uid to NotesSync.encrypt(code, it) })
        var newState = plan.state
        plan.updates.forEach { (id, n) -> db.notes().update(n.toEntity(id)) }
        plan.deletes.forEach { db.notes().delete(it) }
        plan.inserts.forEach { n -> newState = newState.withInsert(db.notes().insert(n.toEntity()), n) }
        stateFile.writeText(newState.toJson())
        SyncOutcome(plan.uploads.size, plan.inserts.size, plan.updates.size, plan.deletes.size, unreadable)
    }
}
