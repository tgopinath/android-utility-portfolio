package com.yourstudio.calculatorhub.domain

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.MonthDay
import java.time.Period
import java.time.temporal.ChronoUnit

data class AgeResult(
    val years: Int, val months: Int, val days: Int,
    val totalDays: Long, val totalWeeks: Long, val totalMonths: Long,
    val nextBirthday: LocalDate, val daysToNextBirthday: Long, val turningAge: Int,
)

object AgeMath {
    /**
     * Age on [asOf]. People born on 29 February celebrate on 28 February in non-leap
     * years (the convention used for most Indian official documents).
     */
    fun age(dob: LocalDate, asOf: LocalDate): AgeResult {
        require(!dob.isAfter(asOf)) { "Date of birth can't be after the 'age on' date" }
        val p = Period.between(dob, asOf)
        var next = birthdayIn(dob, asOf.year)
        if (next.isBefore(asOf)) next = birthdayIn(dob, asOf.year + 1)
        return AgeResult(
            years = p.years, months = p.months, days = p.days,
            totalDays = ChronoUnit.DAYS.between(dob, asOf),
            totalWeeks = ChronoUnit.WEEKS.between(dob, asOf),
            totalMonths = ChronoUnit.MONTHS.between(dob, asOf),
            nextBirthday = next,
            daysToNextBirthday = ChronoUnit.DAYS.between(asOf, next),
            turningAge = next.year - dob.year,
        )
    }

    private fun birthdayIn(dob: LocalDate, year: Int): LocalDate {
        val md = MonthDay.from(dob)
        return if (md.isValidYear(year)) md.atYear(year) else LocalDate.of(year, 2, 28)
    }
}

data class DateDiff(val days: Long, val weeks: Long, val remainderDays: Long, val period: Period, val workingDays: Long, val weekendDays: Long)

object DateMath {
    private val Weekend = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

    /**
     * Days from [start] to [end]. With [includeEnd] the end date counts too ("1 to 3 March" = 3 days).
     * Working days are Monday–Friday in the same range; public holidays aren't known to the app.
     */
    fun difference(start: LocalDate, end: LocalDate, includeEnd: Boolean): DateDiff {
        val (a, b) = if (end.isBefore(start)) end to start else start to end
        val lastExclusive = if (includeEnd) b.plusDays(1) else b
        val days = ChronoUnit.DAYS.between(a, lastExclusive)
        val working = workingDaysBetween(a, lastExclusive)
        return DateDiff(days, days / 7, days % 7, Period.between(a, lastExclusive), working, days - working)
    }

    /** Monday–Friday count in [from, toExclusive). O(1) per call so large ranges are fine. */
    fun workingDaysBetween(from: LocalDate, toExclusive: LocalDate): Long {
        val total = ChronoUnit.DAYS.between(from, toExclusive)
        if (total <= 0) return 0
        val fullWeeks = total / 7
        var count = fullWeeks * 5
        var d = from.plusDays(fullWeeks * 7)
        while (d.isBefore(toExclusive)) { if (d.dayOfWeek !in Weekend) count++; d = d.plusDays(1) }
        return count
    }

    /** Adds (or with negative [days] subtracts) calendar days, or working days when [skipWeekends]. */
    fun addDays(start: LocalDate, days: Long, skipWeekends: Boolean): LocalDate {
        if (!skipWeekends) return start.plusDays(days)
        val step = if (days >= 0) 1L else -1L
        var remaining = kotlin.math.abs(days)
        var d = start
        while (remaining > 0) { d = d.plusDays(step); if (d.dayOfWeek !in Weekend) remaining-- }
        return d
    }
}

object TimeMath {
    /** Seconds from [start] to [end]; an end earlier than the start means the next day. */
    fun elapsed(start: LocalTime, end: LocalTime): Long {
        val s = Duration.between(start, end).seconds
        return if (s < 0) s + 86_400 else s
    }

    /** Clock time after adding signed seconds, plus how many days it rolled over (+1 = next day, −1 = previous). */
    fun addToClock(time: LocalTime, seconds: Long): Pair<LocalTime, Long> {
        val total = time.toSecondOfDay() + seconds
        return LocalTime.ofSecondOfDay(Math.floorMod(total, 86_400L).toLong()) to Math.floorDiv(total, 86_400L)
    }

    fun toSeconds(h: Long, m: Long, s: Long): Long = h * 3600 + m * 60 + s

    /** "26 h 03 m 09 s" style; negative values get a leading minus. */
    fun formatDuration(totalSeconds: Long): String {
        val neg = totalSeconds < 0
        val t = kotlin.math.abs(totalSeconds)
        val h = t / 3600; val m = (t % 3600) / 60; val s = t % 60
        val body = buildString {
            if (h > 0) append("$h h ")
            if (h > 0 || m > 0) append("%02d m ".format(m))
            append("%02d s".format(s))
        }
        return (if (neg) "−" else "") + body
    }
}
