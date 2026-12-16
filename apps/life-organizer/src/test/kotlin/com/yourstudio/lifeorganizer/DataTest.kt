package com.yourstudio.lifeorganizer

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.yourstudio.lifeorganizer.data.HabitCheckEntity
import com.yourstudio.lifeorganizer.data.HabitEntity
import com.yourstudio.lifeorganizer.data.LifeDatabase
import com.yourstudio.lifeorganizer.data.LifeReminderGate
import com.yourstudio.lifeorganizer.data.ReminderEntity
import com.yourstudio.lifeorganizer.data.ShoppingItemEntity
import com.yourstudio.lifeorganizer.data.ShoppingListEntity
import com.yourstudio.lifeorganizer.tools.NotesViewModel
import com.yourstudio.shared.notifications.Recurrence
import com.yourstudio.shared.notifications.ReminderScheduler
import com.yourstudio.shared.preferences.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DataTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var context: Context
    private lateinit var db: LifeDatabase

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, LifeDatabase::class.java).allowMainThreadQueries().build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
    }
    @After fun tearDown() = db.close()

    private fun prefs(scope: TestScope) = UserPreferencesRepository(PreferenceDataStoreFactory.create(scope = scope.backgroundScope) { tmp.newFile("p.preferences_pb") })

    private suspend fun reminder(recurrence: Recurrence, done: Boolean = false): ReminderEntity {
        val r = ReminderEntity(title = "Call", startAt = LocalDateTime.now().plusHours(1).toString(), recurrence = recurrence.encode(), done = done, createdAt = 1)
        return r.copy(id = db.reminders().upsert(r))
    }

    @Test fun gateFiresOnlyForActiveRemindersWithNotificationsOn() = runTest(UnconfinedTestDispatcher()) {
        val p = prefs(this)
        val gate = LifeReminderGate(db, p, ReminderScheduler(context))
        val active = reminder(Recurrence.None)
        val done = reminder(Recurrence.None, done = true)
        assertTrue(gate.shouldFire(LifeReminderGate.key(active.id)))
        assertFalse(gate.shouldFire(LifeReminderGate.key(done.id)))
        assertFalse(gate.shouldFire(LifeReminderGate.key(999)))   // deleted
        assertEquals(1, gate.activeReminders().size)
        p.setNotificationsEnabled(false)
        assertFalse(gate.shouldFire(LifeReminderGate.key(active.id)))
        assertTrue(gate.activeReminders().isEmpty())
    }

    @Test fun doneCompletesOneTimeButNotRepeating() = runTest(UnconfinedTestDispatcher()) {
        val gate = LifeReminderGate(db, prefs(this), ReminderScheduler(context))
        val once = reminder(Recurrence.None)
        val daily = reminder(Recurrence.Daily)
        gate.onDone(LifeReminderGate.key(once.id))
        gate.onDone(LifeReminderGate.key(daily.id))
        assertTrue(db.reminders().get(once.id)!!.done)
        assertFalse(db.reminders().get(daily.id)!!.done)
    }

    @Test fun emptyNewNoteIsNotSavedAndEditsUpdate() = runTest {
        val vm = NotesViewModel(db, context, com.yourstudio.lifeorganizer.data.NotesSyncRepository(db, tmp.newFolder(), MemoryRemote(), { 0L }))
        assertEquals(0L, vm.save(0, "  ", "", ""))
        val id = vm.save(0, "Groceries", "- milk", "Home")
        assertEquals(id, vm.save(id, "Groceries", "- milk\n- eggs", "Home"))
        assertEquals("- milk\n- eggs", db.notes().get(id)!!.body)
        assertEquals(1, db.notes().notes(false).first().size)
    }

    @Test fun deletingListDeletesItsItems() = runTest {
        val list = db.shopping().insertList(ShoppingListEntity(name = "Weekly", createdAt = 1))
        db.shopping().upsertItem(ShoppingItemEntity(listId = list, name = "Rice", quantity = "5 kg", unitPrice = "60"))
        db.shopping().deleteList(list)
        assertTrue(db.shopping().allItems().first().isEmpty())
    }

    @Test fun groceryStaplesCountRepeatAdds() = runTest {
        db.grocery().addItem("Milk", "Dairy"); db.grocery().addItem("milk", "Dairy"); db.grocery().addItem("Bread", "Snacks")
        val staples = db.grocery().staples().first()
        assertEquals("Milk", staples.first().name); assertEquals(2, staples.first().timesAdded)
        assertEquals(3, db.grocery().items().first().size)
    }

    @Test fun habitCheckIsIdempotentAndCascades() = runTest {
        val h = db.habits().insert(HabitEntity(name = "Walk", createdOn = "2026-11-01"))
        db.habits().check(HabitCheckEntity(h, "2026-11-27")); db.habits().check(HabitCheckEntity(h, "2026-11-27"))
        assertEquals(1, db.habits().checks().first().size)
        db.habits().delete(h)
        assertTrue(db.habits().checks().first().isEmpty())
    }

    @Test fun clipsAreNotDuplicated() = runTest {
        assertTrue(db.clips().insert(com.yourstudio.lifeorganizer.data.ClipEntity(text = "A-12, MG Road", createdAt = 1)) != -1L)
        assertEquals(-1L, db.clips().insert(com.yourstudio.lifeorganizer.data.ClipEntity(text = "A-12, MG Road", createdAt = 2)))
    }

    @Test fun encryptedNotesBackupRoundTrip(): Unit = kotlinx.coroutines.runBlocking {
        val b = com.yourstudio.lifeorganizer.domain.NotesBackup
        db.notes().insert(com.yourstudio.lifeorganizer.data.NoteEntity(title = "Shopping", body = "**Milk**\n- [ ] eggs", category = "Home", pinned = true, createdAt = 1, updatedAt = 2))
        db.notes().insert(com.yourstudio.lifeorganizer.data.NoteEntity(title = "Old", body = "x", archived = true, createdAt = 3, updatedAt = 4))
        val file = b.encrypt(b.toJson(db.notes().allNotes()), "correct horse".toCharArray(), iterations = 20_000)
        // The plain text never appears in the file.
        org.junit.Assert.assertFalse(String(file, Charsets.ISO_8859_1).contains("Milk"))
        val back = b.fromJson(b.decrypt(file, "correct horse".toCharArray()))
        org.junit.Assert.assertEquals(listOf("Shopping", "Old"), back.map { it.title }.sorted().reversed())
        org.junit.Assert.assertTrue(back.first { it.title == "Shopping" }.pinned)
        org.junit.Assert.assertTrue(back.first { it.title == "Old" }.archived)
        // Importing into the same phone adds nothing; into an empty one adds both.
        org.junit.Assert.assertEquals(0, b.newOnly(db.notes().allNotes(), back).size)
        org.junit.Assert.assertEquals(2, b.newOnly(emptyList(), back).size)
        // Wrong password and a changed byte are both refused.
        org.junit.Assert.assertThrows(com.yourstudio.lifeorganizer.domain.BackupException::class.java) { b.decrypt(file, "wrong password".toCharArray()) }
        val tampered = file.copyOf().also { it[it.size - 5] = (it[it.size - 5].toInt() xor 1).toByte() }
        org.junit.Assert.assertThrows(com.yourstudio.lifeorganizer.domain.BackupException::class.java) { b.decrypt(tampered, "correct horse".toCharArray()) }
        org.junit.Assert.assertThrows(com.yourstudio.lifeorganizer.domain.BackupException::class.java) { b.decrypt("hello".toByteArray(), "correct horse".toCharArray()) }
        org.junit.Assert.assertThrows(com.yourstudio.lifeorganizer.domain.BackupException::class.java) { b.encrypt(ByteArray(1), "short".toCharArray()) }
    }
}
