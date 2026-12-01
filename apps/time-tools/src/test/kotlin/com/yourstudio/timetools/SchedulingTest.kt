package com.yourstudio.timetools

import android.app.AlarmManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.yourstudio.shared.core.tool.ToolSearch
import com.yourstudio.shared.notifications.Recurrence
import com.yourstudio.timetools.alarm.AlarmScheduler
import com.yourstudio.timetools.data.AlarmEntity
import com.yourstudio.timetools.data.BirthdayEntity
import com.yourstudio.timetools.data.EventEntity
import com.yourstudio.timetools.data.TimeDatabase
import com.yourstudio.timetools.data.TimeReminderGate
import com.yourstudio.timetools.tools.TimeToolsTools
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SchedulingTest {
    private lateinit var context: Context
    private lateinit var db: TimeDatabase
    private lateinit var scheduler: AlarmScheduler
    private val am get() = context.getSystemService(AlarmManager::class.java)

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, TimeDatabase::class.java).allowMainThreadQueries().build()
        scheduler = AlarmScheduler(context, db)
    }
    @After fun tearDown() = db.close()

    @Test fun enabledAlarmIsScheduledAsAlarmClockAndDisabledIsNot() {
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val now = LocalDateTime.parse("2026-11-27T21:00")
        val at = scheduler.schedule(AlarmEntity(id = 1, hour = 22, minute = 30), now)
        assertEquals(LocalDateTime.parse("2026-11-27T22:30"), at)
        assertNotNull(am.nextAlarmClock)
        assertNull(scheduler.schedule(AlarmEntity(id = 1, hour = 22, minute = 30, enabled = false), now))
        assertNull(am.nextAlarmClock) // disabling cancels the pending ring
    }

    @Test fun withoutExactPermissionFallsBackToInexact() {
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(false)
        scheduler.schedule(AlarmEntity(id = 2, hour = 6, minute = 0), LocalDateTime.parse("2026-11-27T21:00"))
        assertNull(am.nextAlarmClock)
        assertEquals(1, shadowOf(am).scheduledAlarms.size)
    }

    @Test fun pendingSnoozeWinsOverNormalTime() {
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val snooze = System.currentTimeMillis() + 10 * 60_000
        scheduler.schedule(AlarmEntity(id = 3, hour = 6, minute = 0, snoozedUntil = snooze))
        assertEquals(snooze, am.nextAlarmClock.triggerTime)
    }

    @Test fun timersRescheduleAfterReboot() = runTest {
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val id = db.clocks().upsertTimer(com.yourstudio.timetools.data.TimerEntity(label = "Rice", durationMs = 60_000, remainingMs = 60_000, endsAtWall = System.currentTimeMillis() + 60_000, createdAt = 1))
        db.alarms().upsert(AlarmEntity(hour = 7, minute = 0))
        scheduler.rescheduleAll()
        assertTrue(id > 0)
        assertEquals(2, shadowOf(am).scheduledAlarms.size)
    }

    @Test fun birthdayReminderIsYearlyAtNineAndHandlesLeapDay() {
        val spec = TimeReminderGate.spec(BirthdayEntity(id = 5, name = "Asha", month = 2, day = 29, year = 2004, daysBefore = 1))
        assertEquals(Recurrence.Yearly, spec.recurrence)
        assertEquals(LocalTime.of(9, 0), spec.start.toLocalTime())
        val next = spec.start.toLocalDate().plusDays(1)
        assertTrue(next.monthValue == 2 && (next.dayOfMonth == 28 || next.dayOfMonth == 29))
        assertTrue(spec.text.contains("turning"))
    }

    @Test fun eventReminderTimingAndPastEventsSkipped() {
        val tomorrow = LocalDate.now().plusDays(1)
        val e = TimeReminderGate.spec(EventEntity(id = 9, date = tomorrow.toString(), start = "10:00", title = "Dentist", remindBefore = 30))!!
        assertEquals(tomorrow.atTime(9, 30), e.start)
        assertNull(TimeReminderGate.spec(EventEntity(id = 10, date = LocalDate.now().minusDays(1).toString(), start = "10:00", title = "Old", remindBefore = 0)))
        assertNull(TimeReminderGate.spec(EventEntity(id = 11, date = tomorrow.toString(), title = "No reminder")))
        assertEquals(tomorrow.atTime(9, 0), TimeReminderGate.spec(EventEntity(id = 12, date = tomorrow.toString(), title = "All day", remindBefore = 0))!!.start)
    }

    @Test fun catalogueAndSearch() {
        assertEquals(15, TimeToolsTools.all.map { it.id }.toSet().size)
        assertEquals("birthdays", ToolSearch.search(TimeToolsTools.all, "birthday").first().id)
        assertEquals("pomodoro", ToolSearch.search(TimeToolsTools.all, "focus").first().id)
        assertEquals("worldclock", ToolSearch.search(TimeToolsTools.all, "timezone").first().id)
    }
}
