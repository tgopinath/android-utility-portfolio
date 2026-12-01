package com.yourstudio.shared.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoreDatabaseTest {
    private lateinit var context: Context
    private lateinit var db: CoreDatabase

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.databaseBuilder(context, CoreDatabase::class.java, "test.db").allowMainThreadQueries().build()
    }

    @After fun tearDown() { db.close(); context.deleteDatabase("test.db") }

    @Test fun favouritesAddAndRemove() = runTest {
        val repo = ToolUsageRepository(db.toolUsageDao())
        repo.setFavorite("emi", true)
        repo.setFavorite("emi", true) // no duplicate
        repo.setFavorite("gst", true)
        assertEquals(setOf("emi", "gst"), repo.favoriteIds.first().toSet())
        repo.setFavorite("emi", false)
        assertEquals(listOf("gst"), repo.favoriteIds.first())
    }

    @Test fun recentsCountUses() = runTest {
        val dao = db.toolUsageDao()
        dao.markUsed("emi", 1); dao.markUsed("gst", 2); dao.markUsed("emi", 3)
        assertEquals(listOf("emi", "gst"), dao.recents(10).first().map { it.toolId })
        assertEquals(2, dao.recent("emi")!!.useCount)
    }

    @Test fun historyDeduplicatesSameInputs() = runTest {
        val repo = HistoryRepository(db.historyDao())
        val a = repo.save("emi", "EMI ₹1,000", "d", """{"p":1}""")
        val b = repo.save("emi", "EMI ₹1,000", "d", """{"p":1}""")
        repo.save("emi", "EMI ₹2,000", "d", """{"p":2}""")
        assertEquals(a, b)
        assertEquals(2, repo.all.first().size)
        repo.delete(a)
        assertEquals(1, repo.all.first().size)
        repo.clearAll()
        assertTrue(repo.all.first().isEmpty())
    }

    @Test fun dataSurvivesReopen() = runTest {
        HistoryRepository(db.historyDao()).save("tip", "Tip", "d", "{}")
        db.close()
        db = Room.databaseBuilder(context, CoreDatabase::class.java, "test.db").allowMainThreadQueries().build()
        assertEquals(1, db.historyDao().all().first().size)
    }
}
