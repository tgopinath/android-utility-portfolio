package com.yourstudio.lifeorganizer.domain

import com.yourstudio.lifeorganizer.data.NoteEntity
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-end encrypted cloud sync for Quick Notes.
 *
 * There is no account. The first phone makes a random sync code (130 bits); typing the same code
 * on another phone joins it. From the code come two separate values:
 *  - the space id, SHA-256("lo-notes-space:" + code), the only thing the server sees, and
 *  - the AES-256-GCM key, SHA-256("lo-notes-key:" + code), which never leaves the phone.
 * Each note is stored as { u: updatedAt, c: base64(iv | ciphertext) } with the note's id as AAD,
 * so the server holds no readable text and a record can't be moved to another note.
 *
 * Conflicts are settled note by note: the newer edit wins. Deleting writes a tombstone so the
 * delete reaches the other phones; an edit made elsewhere after the delete brings the note back.
 */
object NotesSync {
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // 32 symbols, no 0/O or 1/I
    const val CODE_LENGTH = 26 // 26 × 5 bits = 130 bits

    fun newCode(random: SecureRandom = SecureRandom()): String = (1..CODE_LENGTH).map { ALPHABET[random.nextInt(32)] }.joinToString("")

    /** Upper-case, without spaces or dashes; null if it isn't a valid code. */
    fun normalise(input: String): String? {
        val c = input.uppercase().filter { !it.isWhitespace() && it != '-' }
        return c.takeIf { it.length == CODE_LENGTH && it.all { ch -> ch in ALPHABET } }
    }

    /** Groups of 5 or fewer for reading aloud or typing: ABCDE-FGHJK-... */
    fun pretty(code: String) = code.chunked(5).joinToString("-")

    fun spaceId(code: String): String = sha256("lo-notes-space:$code").joinToString("") { "%02x".format(it) }
    private fun key(code: String) = SecretKeySpec(sha256("lo-notes-key:$code"), "AES")
    private fun sha256(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))

    fun encrypt(code: String, note: SyncedNote, random: SecureRandom = SecureRandom()): RemoteRecord {
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(code), GCMParameterSpec(128, iv))
        cipher.updateAAD(note.uid.toByteArray(Charsets.UTF_8))
        val body = cipher.doFinal(note.toJson().toString().toByteArray(Charsets.UTF_8))
        return RemoteRecord(note.updatedAt, Base64.getEncoder().encodeToString(iv + body))
    }

    /** Null when the record can't be opened with this code (wrong code, or changed on the server). */
    fun decrypt(code: String, uid: String, record: RemoteRecord): SyncedNote? = try {
        val bytes = Base64.getDecoder().decode(record.cipherText)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(code), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(uid.toByteArray(Charsets.UTF_8))
        val n = SyncedNote.fromJson(uid, JSONObject(String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)))
        n.takeIf { it.updatedAt == record.updatedAt }
    } catch (_: AEADBadTagException) { null } catch (_: IllegalArgumentException) { null } catch (_: org.json.JSONException) { null }

    /**
     * Works out what to change on this phone and what to upload. Pure, so it is unit-tested.
     * [remote] holds the decrypted notes from the server, keyed by note id.
     */
    fun plan(local: List<NoteEntity>, state: SyncState, remote: Map<String, SyncedNote>, now: Long, newUid: () -> String = { UUID.randomUUID().toString() }): SyncPlan {
        val uploads = mutableListOf<SyncedNote>()
        val inserts = mutableListOf<SyncedNote>()
        val updates = mutableListOf<Pair<Long, SyncedNote>>()
        val deletes = mutableListOf<Long>()
        val links = HashMap<Long, String>()
        val seen = HashMap<String, Long>()

        val localById = local.associateBy { it.id }
        // 1. Notes on this phone.
        for (n in local) {
            val uid = state.links[n.id] ?: newUid()
            val mine = SyncedNote.of(uid, n)
            val r = remote[uid]
            when {
                r == null -> { uploads += mine; links[n.id] = uid; seen[uid] = n.updatedAt }
                r.deleted && n.updatedAt <= r.updatedAt -> deletes += n.id // deleted elsewhere, not edited here since
                r.deleted || n.updatedAt > r.updatedAt -> { uploads += mine; links[n.id] = uid; seen[uid] = n.updatedAt }
                r.updatedAt > n.updatedAt -> { updates += n.id to r; links[n.id] = uid; seen[uid] = r.updatedAt }
                else -> { links[n.id] = uid; seen[uid] = n.updatedAt }
            }
        }
        // 2. Notes deleted on this phone since the last sync.
        val linkedUids = links.values.toHashSet()
        for ((localId, uid) in state.links) {
            if (localId in localById) continue
            val r = remote[uid]
            if (r != null && !r.deleted && r.updatedAt > (state.seen[uid] ?: 0L)) inserts += r // edited elsewhere after we last saw it: keep the edit
            else if (r == null || !r.deleted) uploads += SyncedNote.tombstone(uid, maxOf(now, (r?.updatedAt ?: 0L) + 1))
            linkedUids += uid
        }
        // 3. Notes that exist only on the server.
        for ((uid, r) in remote) {
            if (uid in linkedUids || r.deleted) continue
            if (inserts.none { it.uid == uid }) inserts += r
        }
        inserts.forEach { seen[it.uid] = it.updatedAt }
        return SyncPlan(uploads, inserts, updates, deletes, SyncState(links, seen))
    }
}

data class RemoteRecord(val updatedAt: Long, val cipherText: String)

data class SyncedNote(
    val uid: String, val title: String, val body: String, val category: String, val pinned: Boolean,
    val archived: Boolean, val createdAt: Long, val updatedAt: Long, val deleted: Boolean = false,
) {
    fun toEntity(id: Long = 0) = NoteEntity(id = id, title = title, body = body, category = category, pinned = pinned, archived = archived, createdAt = createdAt, updatedAt = updatedAt)

    fun toJson(): JSONObject = JSONObject().put("t", title).put("b", body).put("g", category).put("p", pinned).put("a", archived)
        .put("cr", createdAt).put("u", updatedAt).put("d", deleted)

    companion object {
        fun of(uid: String, n: NoteEntity) = SyncedNote(uid, n.title, n.body, n.category, n.pinned, n.archived, n.createdAt, n.updatedAt)
        fun tombstone(uid: String, at: Long) = SyncedNote(uid, "", "", "", false, false, 0, at, deleted = true)
        fun fromJson(uid: String, o: JSONObject) = SyncedNote(uid, o.optString("t"), o.optString("b"), o.optString("g"), o.optBoolean("p"), o.optBoolean("a"),
            o.optLong("cr"), o.getLong("u"), o.optBoolean("d"))
    }
}

/**
 * What this phone remembers between syncs: which server note each local note is ([links]) and
 * the version last seen for each ([seen]), used to tell "deleted here" from "edited there".
 */
data class SyncState(val links: Map<Long, String> = emptyMap(), val seen: Map<String, Long> = emptyMap()) {
    fun withInsert(localId: Long, n: SyncedNote) = copy(links = links + (localId to n.uid), seen = seen + (n.uid to n.updatedAt))

    fun toJson(): String = JSONObject()
        .put("links", JSONObject().apply { links.forEach { (k, v) -> put(k.toString(), v) } })
        .put("seen", JSONObject().apply { seen.forEach { (k, v) -> put(k, v) } }).toString()

    companion object {
        fun fromJson(s: String?): SyncState {
            if (s.isNullOrBlank()) return SyncState()
            return runCatching {
                val o = JSONObject(s)
                val l = o.getJSONObject("links"); val se = o.getJSONObject("seen")
                SyncState(l.keys().asSequence().associate { it.toLong() to l.getString(it) }, se.keys().asSequence().associate { it to se.getLong(it) })
            }.getOrDefault(SyncState())
        }
    }
}

data class SyncPlan(
    val uploads: List<SyncedNote>,
    val inserts: List<SyncedNote>,
    val updates: List<Pair<Long, SyncedNote>>,
    val deletes: List<Long>,
    /** State before inserts get their local ids; add each with [SyncState.withInsert]. */
    val state: SyncState,
)
