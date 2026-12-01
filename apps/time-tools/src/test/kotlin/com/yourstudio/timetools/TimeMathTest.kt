package com.yourstudio.timetools

import com.yourstudio.timetools.domain.AlarmMath
import com.yourstudio.timetools.domain.DateMath
import com.yourstudio.timetools.domain.MeetingMath
import com.yourstudio.timetools.domain.MilestoneMath
import com.yourstudio.timetools.domain.MilestoneUnit
import com.yourstudio.timetools.domain.PomodoroMath
import com.yourstudio.timetools.domain.PomodoroPhase
import com.yourstudio.timetools.domain.SleepMath
import com.yourstudio.timetools.domain.TimerMath
import com.yourstudio.timetools.domain.TravelMath
import com.yourstudio.timetools.domain.WorkHoursMath
import com.yourstudio.timetools.domain.WorkSession
import com.yourstudio.timetools.domain.WorldClockMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

private fun dt(s: String) = LocalDateTime.parse(s)
private fun t(s: String) = LocalTime.parse(s)

class AlarmMathTest {
    // 2026-11-27 is a Friday.
    @Test fun onceLaterToday() = assertEquals(dt("2026-11-27T22:00"), AlarmMath.next(22, 0, 0, dt("2026-11-27T21:00")))
    @Test fun onceTomorrowWhenPassed() = assertEquals(dt("2026-11-28T07:00"), AlarmMath.next(7, 0, 0, dt("2026-11-27T07:00")))
    @Test fun weekdaysSkipWeekend() {
        val weekdays = AlarmMath.maskOf(setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY))
        assertEquals(0b0011111, weekdays)
        assertEquals(dt("2026-11-30T06:30"), AlarmMath.next(6, 30, weekdays, dt("2026-11-27T08:00")))
        assertEquals("Weekdays", AlarmMath.describeDays(weekdays))
    }
    @Test fun maskRoundTrip() = assertEquals(setOf(DayOfWeek.SUNDAY, DayOfWeek.WEDNESDAY), AlarmMath.daysOf(AlarmMath.maskOf(setOf(DayOfWeek.SUNDAY, DayOfWeek.WEDNESDAY))))
    @Test fun untilText() {
        assertEquals("7 h 30 min", AlarmMath.untilText(dt("2026-11-27T23:00"), dt("2026-11-28T06:30")))
        assertEquals("7 h 31 min", AlarmMath.untilText(dt("2026-11-27T22:59:30"), dt("2026-11-28T06:30"))) // partial minute rounds up
        assertEquals("1 d 1 min", AlarmMath.untilText(dt("2026-11-27T07:00"), dt("2026-11-28T07:01")))
    }
}

class TimerAndPomodoroTest {
    @Test fun remainingWhileRunningAndPaused() {
        assertEquals(30_000, TimerMath.remaining(100_000, 999, 70_000))
        assertEquals(0, TimerMath.remaining(100_000, 999, 200_000))
        assertEquals(999, TimerMath.remaining(null, 999, 200_000))
    }
    @Test fun format() { assertEquals("1:01:05", TimerMath.format(3_665_000)); assertEquals("00:09.5", TimerMath.format(9_500, showTenths = true)) }
    @Test fun stopwatchAndLaps() {
        assertEquals(15_000, TimerMath.stopwatchElapsed(true, 10_000, 1_000, 6_000))
        assertEquals(listOf(5L, 7L, 3L), TimerMath.lapDurations(listOf(5, 12, 15)))
    }
    @Test fun pomodoroLongBreakEveryFourth() {
        assertEquals(PomodoroPhase.ShortBreak, PomodoroMath.nextPhase(PomodoroPhase.Work, 1, 4))
        assertEquals(PomodoroPhase.LongBreak, PomodoroMath.nextPhase(PomodoroPhase.Work, 4, 4))
        assertEquals(PomodoroPhase.Work, PomodoroMath.nextPhase(PomodoroPhase.LongBreak, 4, 4))
    }
}

class WorldAndMeetingTest {
    private val at = Instant.parse("2026-11-27T12:00:00Z")
    @Test fun searchFindsAliasesAndIds() {
        assertTrue(WorldClockMath.search("mumbai").any { it.zoneId == "Asia/Kolkata" })
        assertTrue(WorldClockMath.search("new york").any { it.zoneId == "America/New_York" })
        assertEquals("San Francisco", WorldClockMath.search("san fr").first().city)
    }
    @Test fun offsets() {
        assertEquals("GMT+5:30", WorldClockMath.offsetLabel(ZoneId.of("Asia/Kolkata"), at))
        assertEquals("GMT−5", WorldClockMath.offsetLabel(ZoneId.of("America/New_York"), at))
        assertEquals("10 h 30 min behind", WorldClockMath.difference(ZoneId.of("America/New_York"), ZoneId.of("Asia/Kolkata"), at))
        assertEquals("Same time", WorldClockMath.difference(ZoneId.of("Asia/Kolkata"), ZoneId.of("Asia/Kolkata"), at))
    }
    @Test fun dayLabelAcrossDateLine() = assertEquals("Tomorrow", WorldClockMath.dayLabel(ZoneId.of("Pacific/Auckland"), ZoneId.of("America/Los_Angeles"), Instant.parse("2026-11-27T20:00:00Z")))
    @Test fun meetingConversion() {
        val r = MeetingMath.convert(LocalDate.parse("2026-11-30"), t("19:30"), t("20:30"), ZoneId.of("Asia/Kolkata"), listOf(ZoneId.of("Europe/London"), ZoneId.of("America/New_York")))
        assertEquals(t("14:00"), r[0].start.toLocalTime()); assertTrue(r[0].withinWorkHours)
        assertEquals(t("09:00"), r[1].start.toLocalTime()); assertTrue(r[1].withinWorkHours)
        val late = MeetingMath.convert(LocalDate.parse("2026-11-30"), t("22:00"), t("23:00"), ZoneId.of("Asia/Kolkata"), listOf(ZoneId.of("Asia/Tokyo")))
        assertFalse(late[0].withinWorkHours) // 01:30 next day in Tokyo
    }
}

class CalculatorsTest {
    @Test fun workHoursWithOvernightAndOvertime() {
        val r = WorkHoursMath.calculate(listOf(WorkSession(t("09:00"), t("13:00")), WorkSession(t("22:00"), t("02:00"))), 30, 480)
        assertEquals(480 - 30, r.workedMinutes.toInt()); assertEquals(30, r.shortfallMinutes.toInt())
        assertEquals(60, WorkHoursMath.calculate(listOf(WorkSession(t("08:00"), t("18:00"))), 60, 480).overtimeMinutes.toInt())
        assertThrows(IllegalArgumentException::class.java) { WorkHoursMath.calculate(listOf(WorkSession(t("09:00"), t("10:00"))), 90, 480) }
    }
    @Test fun sleepCycles() {
        assertEquals(t("22:15") to 6, SleepMath.bedtimesFor(t("07:30")).first())
        assertEquals(t("08:45") to 6, SleepMath.wakeTimesFor(t("23:30")).first()) // 23:30 + 15 min + 6 × 90 min
        assertEquals(480, SleepMath.duration(t("23:00"), t("07:00")).toInt())
    }
    @Test fun travel() {
        val r = TravelMath.calculate(BigDecimal("150"), BigDecimal("60"), dt("2026-11-27T08:00"), BigDecimal("7.5"), stopMinutes = 15)
        assertEquals(165, r.minutes.toInt()); assertEquals(dt("2026-11-27T10:45"), r.arrival); assertEquals(BigDecimal("1125.00"), r.cost)
        assertThrows(IllegalArgumentException::class.java) { TravelMath.calculate(BigDecimal("10"), BigDecimal.ZERO, null, null) }
    }
    @Test fun milestones() {
        val birth = dt("1990-01-01T00:00")
        assertEquals(dt("2017-05-19T00:00"), MilestoneMath.reachedAt(birth, 10_000, MilestoneUnit.Days))
        assertEquals(dt("2021-09-09T01:46:40"), MilestoneMath.reachedAt(birth, 1_000_000_000, MilestoneUnit.Seconds))
        assertEquals("1 billion seconds", MilestoneMath.label(1_000_000_000, MilestoneUnit.Seconds))
        assertEquals("10,000 days", MilestoneMath.label(10_000, MilestoneUnit.Days))
    }
    @Test fun birthdays() {
        val today = LocalDate.parse("2026-11-27")
        assertEquals(LocalDate.parse("2026-11-27"), DateMath.nextOccurrence(11, 27, today))
        assertEquals(LocalDate.parse("2027-01-05"), DateMath.nextOccurrence(1, 5, today))
        assertEquals(LocalDate.parse("2027-02-28"), DateMath.nextOccurrence(2, 29, today))
        assertEquals(37, DateMath.yearsOn(1990, LocalDate.parse("2027-01-05")))
        assertNull(DateMath.yearsOn(0, today))
    }
    @Test fun countdown() {
        val r = DateMath.remaining(dt("2026-12-25T00:00"), dt("2026-11-27T21:30"))
        assertEquals(27, r.days.toInt()); assertEquals(2, r.hours.toInt()); assertEquals(30, r.minutes.toInt()); assertFalse(r.passed)
        assertTrue(DateMath.remaining(dt("2026-01-01T00:00"), dt("2026-11-27T00:00")).passed)
    }
}
