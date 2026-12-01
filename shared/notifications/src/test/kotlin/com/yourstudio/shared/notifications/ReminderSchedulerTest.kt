package com.yourstudio.shared.notifications

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderSchedulerTest {
    private lateinit var context: Context
    private lateinit var scheduler: ReminderScheduler

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
        scheduler = ReminderScheduler(context)
    }

    private fun pending(key: String) = WorkManager.getInstance(context)
        .getWorkInfosForUniqueWork(ReminderScheduler.workName(key)).get()
        .filter { it.state == WorkInfo.State.ENQUEUED }

    @Test fun reschedulingSameKeyKeepsOneWorkItem() {
        val now = LocalDateTime.now()
        val spec = ReminderSpec("water", "Drink water", "", now.plusHours(1), Recurrence.Daily)
        scheduler.schedule(spec, now)
        scheduler.schedule(spec, now)
        scheduler.schedule(spec.copy(title = "Hydrate"), now)
        assertEquals(1, pending("water").size)
    }

    @Test fun pastOneTimeReminderIsNotScheduled() {
        val now = LocalDateTime.now()
        assertNull(scheduler.schedule(ReminderSpec("old", "Old", "", now.minusDays(1)), now))
        assertEquals(0, pending("old").size)
    }

    @Test fun cancelRemovesWork() {
        val now = LocalDateTime.now()
        scheduler.schedule(ReminderSpec("plant", "Water plant", "", now.plusDays(1), Recurrence.EveryNDays(3)), now)
        scheduler.cancel("plant")
        assertEquals(0, pending("plant").size)
    }

    @Test fun snoozeKeyMapsBackToOwner() {
        assertEquals("todo-5", ReminderActions.ownerKey("todo-5#snooze"))
        assertEquals("todo-5", ReminderActions.ownerKey("todo-5"))
    }

    @Test fun dataRoundTrip() {
        val spec = ReminderSpec("k", "T", "body", LocalDateTime.parse("2026-12-01T09:00"), Recurrence.Monthly, Channel.Updates, "tool/x", actions = true)
        assertEquals(spec, ReminderScheduler.fromData(ReminderScheduler.toData(spec, spec.start)))
    }
}
