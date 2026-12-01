package com.yourstudio.shared.notifications

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/**
 * When a reminder repeats. Times are kept as local wall-clock time, so a 9:00 reminder
 * stays at 9:00 after a time-zone or daylight-saving change.
 */
sealed interface Recurrence {
    data object None : Recurrence
    data object Daily : Recurrence
    data class EveryNDays(val days: Int) : Recurrence { init { require(days >= 1) } }
    data class Weekly(val days: Set<DayOfWeek>) : Recurrence { init { require(days.isNotEmpty()) } }
    data object Monthly : Recurrence
    data object Yearly : Recurrence

    fun encode(): String = when (this) {
        None -> "none"
        Daily -> "daily"
        is EveryNDays -> "every:$days"
        is Weekly -> "weekly:" + days.sorted().joinToString(",") { it.value.toString() }
        Monthly -> "monthly"
        Yearly -> "yearly"
    }

    companion object {
        fun decode(s: String): Recurrence = when {
            s == "daily" -> Daily
            s == "monthly" -> Monthly
            s == "yearly" -> Yearly
            s.startsWith("every:") -> EveryNDays(s.removePrefix("every:").toInt())
            s.startsWith("weekly:") -> Weekly(s.removePrefix("weekly:").split(",").map { DayOfWeek.of(it.toInt()) }.toSet())
            else -> None
        }
    }
}

object RecurrenceMath {

    /**
     * The first occurrence strictly after [after] for a reminder that started at [start].
     * Returns null when a one-time reminder is in the past.
     * Monthly/yearly keep the original day; short months use their last day (31 Jan -> 28/29 Feb -> 31 Mar).
     */
    fun next(start: LocalDateTime, recurrence: Recurrence, after: LocalDateTime): LocalDateTime? {
        if (start.isAfter(after)) {
            if (recurrence is Recurrence.Weekly && start.dayOfWeek !in recurrence.days) return nextWeekly(start.toLocalTime(), recurrence.days, start.minusNanos(1))
            return start
        }
        val time = start.toLocalTime()
        return when (recurrence) {
            Recurrence.None -> null
            Recurrence.Daily -> atOrNextDay(after, time) { it.plusDays(1) }
            is Recurrence.EveryNDays -> {
                val daysSince = java.time.temporal.ChronoUnit.DAYS.between(start.toLocalDate(), after.toLocalDate())
                var candidate = start.toLocalDate().plusDays((daysSince / recurrence.days) * recurrence.days).atTime(time)
                while (!candidate.isAfter(after)) candidate = candidate.plusDays(recurrence.days.toLong())
                candidate
            }
            is Recurrence.Weekly -> nextWeekly(time, recurrence.days, after)
            Recurrence.Monthly -> {
                var n = 0L
                var candidate: LocalDateTime
                do { candidate = clampDay(start.toLocalDate().plusMonths(n), start.dayOfMonth).atTime(time); n++ } while (!candidate.isAfter(after))
                candidate
            }
            Recurrence.Yearly -> {
                var n = 0L
                var candidate: LocalDateTime
                do { candidate = clampDay(start.toLocalDate().plusYears(n), start.dayOfMonth).atTime(time); n++ } while (!candidate.isAfter(after))
                candidate
            }
        }
    }

    /** Converts a local trigger time to an instant in [zone]. Times skipped by DST move forward. */
    fun toEpochMillis(local: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): Long =
        ZonedDateTime.of(local, zone).toInstant().toEpochMilli()

    private fun nextWeekly(time: LocalTime, days: Set<DayOfWeek>, after: LocalDateTime): LocalDateTime {
        var date = after.toLocalDate()
        repeat(8) {
            if (date.dayOfWeek in days) {
                val c = date.atTime(time)
                if (c.isAfter(after)) return c
            }
            date = date.plusDays(1)
        }
        error("unreachable")
    }

    private inline fun atOrNextDay(after: LocalDateTime, time: LocalTime, step: (LocalDate) -> LocalDate): LocalDateTime {
        val today = after.toLocalDate().atTime(time)
        return if (today.isAfter(after)) today else step(after.toLocalDate()).atTime(time)
    }

    private fun clampDay(monthDate: LocalDate, day: Int): LocalDate {
        val last = monthDate.with(TemporalAdjusters.lastDayOfMonth()).dayOfMonth
        return monthDate.withDayOfMonth(minOf(day, last))
    }
}
