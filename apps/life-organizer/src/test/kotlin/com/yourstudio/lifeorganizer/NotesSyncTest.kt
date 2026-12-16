package com.yourstudio.lifeorganizer

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.yourstudio.lifeorganizer.data.LifeDatabase
import com.yourstudio.lifeorganizer.data.NoteEntity
import com.yourstudio.lifeorganizer.data.NotesSyncRemote
import com.yourstudio.lifeorganizer.data.NotesSyncRepository
import com.yourstudio.lifeorganizer.domain.NotesSync
import com.yourstudio.lifeorganizer.domain.RemoteRecord
import com.yourstudio.lifeorganizer.domain.SyncState
import com.yourstudio.lifeorganizer.domain.SyncedNote
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Stands in for the Realtime Database: one map of records per space. */
class MemoryRemote : NotesSyncRemote {
    val spaces = HashMap<String, HashMap<String, RemoteRecord>>()
    var failPut = false
    override suspend fun fetch(space: String) = spaces[space].orEmpty().toMap()
    override suspend fun put(space: String, records: Map<String, RemoteRecord>) {
        if (failPut) throw java.io.IOException("offline")
        spaces.getOrPut(space) { HashMap() }.putAll(records)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotesSyncCryptoTest {
    private val code = NotesSync.newCode()

    @Test fun codesAreLongRandomAndForgiving() {
        assertEquals(26, code.length)
        assertNotEquals(code, NotesSync.newCode())
        assertEquals(code, NotesSync.normalise(NotesSync.pretty(code).lowercase()))
        assertNull(NotesSync.normalise(code.dropLast(1)))
        assertNull(NotesSync.normalise(code.dropLast(1) + "0")) // 0 isn't in the alphabet
    }

    @Test fun spaceIdRevealsNothingAndIsStable() {
        val id = NotesSync.spaceId(code)
        assertEquals(64, id.length); assertEquals(id, NotesSync.spaceId(code))
        assertFalse(id.contains(code, ignoreCase = true))
        assertNotEquals(id, NotesSync.spaceId(NotesSync.newCode()))
    }

    @Test fun recordsAreEncryptedAndBoundToTheirNote() {
        val n = SyncedNote("uid-1", "Shopping", "milk, eggs", "Home", true, false, 10, 20)
        val r = NotesSync.encrypt(code, n)
        assertFalse(String(java.util.Base64.getDecoder().decode(r.cipherText), Charsets.ISO_8859_1).contains("milk"))
        assertEquals(n, NotesSync.decrypt(code, "uid-1", r))
        assertNull(NotesSync.decrypt(NotesSync.newCode(), "uid-1", r)) // wrong code
        assertNull(NotesSync.decrypt(code, "uid-2", r)) // moved to another note
        assertNull(NotesSync.decrypt(code, "uid-1", r.copy(updatedAt = 99))) // timestamp tampered
        assertNull(NotesSync.decrypt(code, "uid-1", r.copy(cipherText = "AAAA")))
    }

    @Test fun planNewerEditWins() {
        val local = listOf(NoteEntity(id = 1, title = "A", body = "local", createdAt = 1, updatedAt = 100))
        val state = SyncState(mapOf(1L to "u1"), mapOf("u1" to 50))
        val remoteNewer = mapOf("u1" to SyncedNote("u1", "A", "remote", "", false, false, 1, 200))
        val p1 = NotesSync.plan(local, state, remoteNewer, now = 300)
        assertEquals(listOf(1L to remoteNewer.getValue("u1")), p1.updates); assertTrue(p1.uploads.isEmpty())
        val remoteOlder = mapOf("u1" to SyncedNote("u1", "A", "remote", "", false, false, 1, 60))
        val p2 = NotesSync.plan(local, state, remoteOlder, now = 300)
        assertEquals("local", p2.uploads.single().body); assertTrue(p2.updates.isEmpty())
    }

    @Test fun planDeletes() {
        // Deleted here (linked before, gone now) -> tombstone uploaded.
        val p = NotesSync.plan(emptyList(), SyncState(mapOf(1L to "u1"), mapOf("u1" to 100)), mapOf("u1" to SyncedNote("u1", "A", "x", "", false, false, 1, 100)), now = 500)
        assertTrue(p.uploads.single().deleted); assertEquals(500, p.uploads.single().updatedAt)
        // ...unless the other phone edited it after we last saw it: the edit is kept.
        val edited = NotesSync.plan(emptyList(), SyncState(mapOf(1L to "u1"), mapOf("u1" to 100)), mapOf("u1" to SyncedNote("u1", "A", "new", "", false, false, 1, 150)), now = 500)
        assertTrue(edited.uploads.isEmpty()); assertEquals("new", edited.inserts.single().body)
        // Deleted elsewhere and not edited here -> removed here.
        val gone = NotesSync.plan(listOf(NoteEntity(id = 1, title = "A", body = "x", createdAt = 1, updatedAt = 100)), SyncState(mapOf(1L to "u1")),
            mapOf("u1" to SyncedNote.tombstone("u1", 200)), now = 500)
        assertEquals(listOf(1L), gone.deletes)
        // Edited here after the delete elsewhere -> brought back.
        val back = NotesSync.plan(listOf(NoteEntity(id = 1, title = "A", body = "x", createdAt = 1, updatedAt = 300)), SyncState(mapOf(1L to "u1")),
            mapOf("u1" to SyncedNote.tombstone("u1", 200)), now = 500)
        assertFalse(back.uploads.single().deleted)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotesSyncRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val dbs = mutableListOf<LifeDatabase>()
    private fun db() = Room.inMemoryDatabaseBuilder(context, LifeDatabase::class.java).allowMainThreadQueries().build().also { dbs += it }
    @After fun close() = dbs.forEach { it.close() }

    @Test fun twoPhonesStayInSync() = runTest {
        val server = MemoryRemote()
        var time = 1_000L
        val dbA = db(); val dbB = db()
        val a = NotesSyncRepository(dbA, tmp.newFolder("a"), server) { time }
        val b = NotesSyncRepository(dbB, tmp.newFolder("b"), server) { time }
        val code = NotesSync.newCode()

        dbA.notes().insert(NoteEntity(title = "Groceries", body = "milk", createdAt = 1, updatedAt = 10))
        dbB.notes().insert(NoteEntity(title = "Ideas", body = "app", createdAt = 2, updatedAt = 20))
        a.enable(code); b.enable(code)
        assertEquals(1, a.sync().uploaded)
        val first = b.sync()
        assertEquals(1, first.added); assertEquals(1, first.uploaded)
        assertEquals(1, a.sync().added)
        assertEquals(setOf("Groceries", "Ideas"), dbA.notes().allNotes().map { it.title }.toSet())
        assertEquals(setOf("Groceries", "Ideas"), dbB.notes().allNotes().map { it.title }.toSet())
        // The server only holds ciphertext.
        assertFalse(server.spaces.values.single().values.any { it.cipherText.contains("milk") })

        // Edit on B reaches A.
        val onB = dbB.notes().allNotes().first { it.title == "Groceries" }
        dbB.notes().update(onB.copy(body = "milk, bread", updatedAt = 50))
        b.sync(); assertEquals(1, a.sync().updated)
        assertEquals("milk, bread", dbA.notes().allNotes().first { it.title == "Groceries" }.body)

        // Delete on A reaches B, and stays deleted.
        time = 2_000
        dbA.notes().delete(dbA.notes().allNotes().first { it.title == "Ideas" }.id)
        a.sync(); assertEquals(1, b.sync().removed)
        assertEquals(listOf("Groceries"), dbB.notes().allNotes().map { it.title })
        assertEquals("Notes are in sync.", a.sync().message())
        assertEquals(1, dbA.notes().allNotes().size)
    }

    @Test fun failedUploadChangesNothing() = runTest {
        val server = MemoryRemote()
        val d = db()
        val repo = NotesSyncRepository(d, tmp.newFolder(), server) { 5L }
        d.notes().insert(NoteEntity(title = "x", body = "y", createdAt = 1, updatedAt = 1))
        repo.enable(NotesSync.newCode())
        server.failPut = true
        assertTrue(runCatching { repo.sync() }.isFailure)
        server.failPut = false
        assertEquals(1, repo.sync().uploaded)
    }

    @Test fun wrongCodeNotesAreReported() = runTest {
        val server = MemoryRemote()
        val code = NotesSync.newCode()
        val space = NotesSync.spaceId(code)
        server.spaces[space] = hashMapOf("bad" to RemoteRecord(1, "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"))
        val repo = NotesSyncRepository(db(), tmp.newFolder(), server) { 5L }
        repo.enable(code)
        assertEquals(1, repo.sync().unreadable)
    }
}
