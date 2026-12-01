package com.yourstudio.shared.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId

class RecurrenceMathTest {
    private fun dt(s: String) = LocalDateTime.parse(s)

    @Test fun oneTimeFuture() = assertEquals(dt("2026-12-01T09:00"), RecurrenceMath.next(dt("2026-12-01T09:00"), Recurrence.None, dt("2026-11-30T10:00")))
    @Test fun oneTimePastIsNull() = assertNull(RecurrenceMath.next(dt("2026-11-01T09:00"), Recurrence.None, dt("2026-11-30T10:00")))

    @Test fun dailyLaterToday() = assertEquals(dt("2026-11-30T21:00"), RecurrenceMath.next(dt("2026-01-01T21:00"), Recurrence.Daily, dt("2026-11-30T10:00")))
    @Test fun dailyTomorrow() = assertEquals(dt("2026-12-01T09:00"), RecurrenceMath.next(dt("2026-01-01T09:00"), Recurrence.Daily, dt("2026-11-30T09:00")))

    @Test fun everyThreeDays() = assertEquals(dt("2026-01-10T08:00"), RecurrenceMath.next(dt("2026-01-01T08:00"), Recurrence.EveryNDays(3), dt("2026-01-08T09:00")))

    @Test fun weeklyPicksNextSelectedDay() {
        val r = Recurrence.Weekly(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY))
        // 2026-11-26 is a Thursday.
        assertEquals(dt("2026-11-26T18:00"), RecurrenceMath.next(dt("2026-11-02T18:00"), r, dt("2026-11-26T10:00")))
        assertEquals(dt("2026-11-30T18:00"), RecurrenceMath.next(dt("2026-11-02T18:00"), r, dt("2026-11-26T18:00")))
    }

    @Test fun monthlyClampsToShortMonths() {
        val start = dt("2026-01-31T10:00")
        assertEquals(dt("2026-02-28T10:00"), RecurrenceMath.next(start, Recurrence.Monthly, dt("2026-02-01T00:00")))
        assertEquals(dt("2026-03-31T10:00"), RecurrenceMath.next(start, Recurrence.Monthly, dt("2026-03-01T00:00")))
    }

    @Test fun yearlyLeapDay() =
        assertEquals(dt("2027-02-28T09:00"), RecurrenceMath.next(dt("2024-02-29T09:00"), Recurrence.Yearly, dt("2026-03-01T00:00")))

    @Test fun encodeDecodeRoundTrip() {
        listOf(Recurrence.None, Recurrence.Daily, Recurrence.EveryNDays(5), Recurrence.Weekly(setOf(DayOfWeek.SUNDAY, DayOfWeek.FRIDAY)), Recurrence.Monthly, Recurrence.Yearly)
            .forEach { assertEquals(it, Recurrence.decode(it.encode())) }
    }

    @Test fun wallClockSurvivesTimeZoneChange() {
        // Same local 09:00 maps to different instants in different zones: rescheduling after a zone change keeps 09:00 local.
        val local = dt("2026-12-01T09:00")
        val india = RecurrenceMath.toEpochMillis(local, ZoneId.of("Asia/Kolkata"))
        val london = RecurrenceMath.toEpochMillis(local, ZoneId.of("Europe/London"))
        assertEquals(5.5 * 3600_000, (london - india).toDouble(), 0.0)
    }

    @Test fun dstGapMovesForward() {
        // UK clocks jump 01:00 -> 02:00 on 2026-03-29, so 01:30 does not exist; it resolves to 02:30 BST.
        val millis = RecurrenceMath.toEpochMillis(dt("2026-03-29T01:30"), ZoneId.of("Europe/London"))
        assertEquals(dt("2026-03-29T02:30"), LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(millis), ZoneId.of("Europe/London")))
    }
}
