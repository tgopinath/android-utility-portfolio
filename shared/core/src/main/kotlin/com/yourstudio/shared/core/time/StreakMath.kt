package com.yourstudio.shared.core.time

import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class StreakStats(val current: Int, val longest: Int, val totalDays: Int, val completionPercent: Int)

/** Streaks for anything ticked off by day (Habit Tracker, Daily Streak Counter). */
object StreakMath {
    /**
     * Current streak counts back from today; if today isn't done yet, it counts back from
     * yesterday so an unfinished day doesn't show the streak as broken until it's over.
     * Completion % is over the days since [since] (inclusive), up to today.
     */
    fun stats(done: Set<LocalDate>, today: LocalDate, since: LocalDate): StreakStats {
        var d = if (today in done) today else today.minusDays(1)
        var current = 0
        while (d in done) { current++; d = d.minusDays(1) }
        var longest = 0; var run = 0; var prev: LocalDate? = null
        for (x in done.filter { !it.isAfter(today) }.sorted()) {
            run = if (prev != null && ChronoUnit.DAYS.between(prev, x) == 1L) run + 1 else 1
            longest = maxOf(longest, run); prev = x
        }
        val start = minOf(since, done.minOrNull() ?: since)
        val span = ChronoUnit.DAYS.between(start, today) + 1
        val inSpan = done.count { !it.isBefore(start) && !it.isAfter(today) }
        return StreakStats(current, longest, done.size, if (span <= 0) 0 else (inSpan * 100 / span).toInt())
    }
}
