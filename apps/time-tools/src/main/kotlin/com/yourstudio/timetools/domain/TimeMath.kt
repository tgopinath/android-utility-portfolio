package com.yourstudio.timetools.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.MonthDay
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

// ---------------------------------------------------------------- Alarms

object AlarmMath {
    fun maskOf(days: Set<DayOfWeek>) = days.fold(0) { m, d -> m or (1 shl (d.value - 1)) }
    fun daysOf(mask: Int) = DayOfWeek.entries.filter { mask and (1 shl (it.value - 1)) != 0 }.toSet()

    /** Next ring strictly after [now]. [mask] 0 = once (today if still ahead, else tomorrow). */
    fun next(hour: Int, minute: Int, mask: Int, now: LocalDateTime): LocalDateTime {
        val time = LocalTime.of(hour, minute)
        val days = daysOf(mask)
        for (i in 0..7) {
            val d = now.toLocalDate().plusDays(i.toLong())
            val c = d.atTime(time)
            if (c.isAfter(now) && (days.isEmpty() || d.dayOfWeek in days)) return c
        }
        error("unreachable")
    }

    /** "in 7 h 30 min" style text for the toast after setting an alarm. */
    fun untilText(from: LocalDateTime, to: LocalDateTime): String {
        // Round any partial minute up, so an alarm 7 h 29 min 30 s away reads "7 h 30 min".
        val mins = (ChronoUnit.SECONDS.between(from, to).coerceAtLeast(0) + 59) / 60
        val d = mins / 1440; val h = (mins % 1440) / 60; val m = mins % 60
        return listOfNotNull(d.takeIf { it > 0 }?.let { "$it d" }, h.takeIf { it > 0 }?.let { "$it h" }, m.takeIf { it > 0 || (d == 0L && h == 0L) }?.let { "$it min" }).joinToString(" ")
    }

    fun describeDays(mask: Int): String = when (mask) {
        0 -> "Once"; 0b1111111 -> "Every day"; 0b0011111 -> "Weekdays"; 0b1100000 -> "Weekends"
        else -> daysOf(mask).sorted().joinToString(", ") { it.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()) }
    }
}

// ---------------------------------------------------------------- Timers & stopwatch

object TimerMath {
    /** Remaining time of a timer: from its end time while running, or its stored remainder while paused. */
    fun remaining(endsAtWall: Long?, remainingMs: Long, nowWall: Long): Long =
        if (endsAtWall != null) (endsAtWall - nowWall).coerceAtLeast(0) else remainingMs

    fun format(ms: Long, showTenths: Boolean = false): String {
        val total = ms / 1000
        val h = total / 3600; val m = (total % 3600) / 60; val s = total % 60
        val base = if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
        return if (showTenths) base + "." + ((ms % 1000) / 100) else base
    }

    fun stopwatchElapsed(running: Boolean, accumulatedMs: Long, startedWall: Long, nowWall: Long) =
        accumulatedMs + if (running) (nowWall - startedWall).coerceAtLeast(0) else 0

    /** Lap durations from cumulative split times. */
    fun lapDurations(splits: List<Long>): List<Long> = splits.mapIndexed { i, s -> s - (splits.getOrNull(i - 1) ?: 0) }
}

// ---------------------------------------------------------------- Pomodoro

enum class PomodoroPhase(val label: String) { Work("Focus"), ShortBreak("Short break"), LongBreak("Long break") }

object PomodoroMath {
    /** After a work session: a long break every [longEvery]th, otherwise a short one. After any break: work. */
    fun nextPhase(current: PomodoroPhase, completedWorkSessions: Int, longEvery: Int): PomodoroPhase = when (current) {
        PomodoroPhase.Work -> if (completedWorkSessions > 0 && completedWorkSessions % longEvery == 0) PomodoroPhase.LongBreak else PomodoroPhase.ShortBreak
        else -> PomodoroPhase.Work
    }
}

// ---------------------------------------------------------------- World clock

data class CityZone(val city: String, val zoneId: String)

object WorldClockMath {
    /** Common names people search for that aren't IANA zone cities. */
    private val Aliases = mapOf(
        "Mumbai" to "Asia/Kolkata", "Delhi" to "Asia/Kolkata", "New Delhi" to "Asia/Kolkata", "Bengaluru" to "Asia/Kolkata", "Bangalore" to "Asia/Kolkata",
        "Chennai" to "Asia/Kolkata", "Hyderabad" to "Asia/Kolkata", "Pune" to "Asia/Kolkata", "Ahmedabad" to "Asia/Kolkata", "India" to "Asia/Kolkata",
        "San Francisco" to "America/Los_Angeles", "Seattle" to "America/Los_Angeles", "Silicon Valley" to "America/Los_Angeles",
        "Washington" to "America/New_York", "Boston" to "America/New_York", "Toronto" to "America/Toronto", "Houston" to "America/Chicago",
        "Dallas" to "America/Chicago", "Beijing" to "Asia/Shanghai", "Abu Dhabi" to "Asia/Dubai", "Doha" to "Asia/Qatar", "Riyadh" to "Asia/Riyadh",
        "Muscat" to "Asia/Muscat", "Kathmandu" to "Asia/Kathmandu", "Colombo" to "Asia/Colombo", "Dhaka" to "Asia/Dhaka", "Sydney" to "Australia/Sydney",
        "Melbourne" to "Australia/Melbourne", "Auckland" to "Pacific/Auckland", "Frankfurt" to "Europe/Berlin", "Munich" to "Europe/Berlin",
        "Edinburgh" to "Europe/London", "Manchester" to "Europe/London", "Geneva" to "Europe/Zurich", "Kyoto" to "Asia/Tokyo", "Osaka" to "Asia/Tokyo",
    )

    val all: List<CityZone> by lazy {
        val fromIds = ZoneId.getAvailableZoneIds()
            .filter { id -> id.contains('/') && listOf("Africa/", "America/", "Asia/", "Atlantic/", "Australia/", "Europe/", "Indian/", "Pacific/").any { id.startsWith(it) } && !id.startsWith("America/Argentina/Comod") }
            .map { CityZone(it.substringAfterLast('/').replace('_', ' '), it) }
        (fromIds + Aliases.map { (c, z) -> CityZone(c, z) }).distinctBy { it.city + it.zoneId }.sortedBy { it.city }
    }

    fun search(query: String): List<CityZone> {
        val q = query.trim()
        if (q.isEmpty()) return all
        return all.filter { it.city.contains(q, true) || it.zoneId.contains(q.replace(' ', '_'), true) }
            .sortedWith(compareBy({ !it.city.startsWith(q, true) }, { it.city }))
    }

    fun offsetLabel(zone: ZoneId, at: Instant): String {
        val o = zone.rules.getOffset(at).totalSeconds
        val sign = if (o < 0) "−" else "+"
        val a = kotlin.math.abs(o)
        return "GMT$sign${a / 3600}" + if (a % 3600 != 0) ":%02d".format((a % 3600) / 60) else ""
    }

    /** "5 h 30 min ahead" / "9 h 30 min behind" / "Same time" relative to [home]. */
    fun difference(zone: ZoneId, home: ZoneId, at: Instant): String {
        val diff = zone.rules.getOffset(at).totalSeconds - home.rules.getOffset(at).totalSeconds
        if (diff == 0) return "Same time"
        val a = kotlin.math.abs(diff); val h = a / 3600; val m = (a % 3600) / 60
        return listOfNotNull(h.takeIf { it > 0 }?.let { "$it h" }, m.takeIf { it > 0 }?.let { "$it min" }).joinToString(" ") + if (diff > 0) " ahead" else " behind"
    }

    /** "Today" / "Tomorrow" / "Yesterday" for a zone's local date compared with the home zone. */
    fun dayLabel(zone: ZoneId, home: ZoneId, at: Instant): String {
        val d = ChronoUnit.DAYS.between(at.atZone(home).toLocalDate(), at.atZone(zone).toLocalDate())
        return when (d) { 0L -> "Today"; 1L -> "Tomorrow"; -1L -> "Yesterday"; else -> "" }
    }
}

// ---------------------------------------------------------------- Meeting planner

data class ParticipantTime(val zone: ZoneId, val start: ZonedDateTime, val end: ZonedDateTime, val withinWorkHours: Boolean)

object MeetingMath {
    /** Converts a meeting given in [hostZone] to each participant's local time; 09:00–18:00 on a weekday counts as working hours. */
    fun convert(date: LocalDate, start: LocalTime, end: LocalTime, hostZone: ZoneId, zones: List<ZoneId>): List<ParticipantTime> {
        val s = ZonedDateTime.of(date, start, hostZone)
        val e = ZonedDateTime.of(if (end.isAfter(start)) date else date.plusDays(1), end, hostZone)
        return zones.map { z ->
            val ls = s.withZoneSameInstant(z); val le = e.withZoneSameInstant(z)
            val work = ls.dayOfWeek.value <= 5 && !ls.toLocalTime().isBefore(LocalTime.of(9, 0)) &&
                (le.toLocalDate() == ls.toLocalDate() && !le.toLocalTime().isAfter(LocalTime.of(18, 0)))
            ParticipantTime(z, ls, le, work)
        }
    }
}

// ---------------------------------------------------------------- Work hours

data class WorkSession(val start: LocalTime, val end: LocalTime)
data class WorkHoursResult(val workedMinutes: Long, val grossMinutes: Long, val breakMinutes: Long, val overtimeMinutes: Long, val shortfallMinutes: Long)

object WorkHoursMath {
    /** A session ending earlier than it starts runs past midnight. Breaks can't exceed the time worked. */
    fun calculate(sessions: List<WorkSession>, breakMinutes: Long, standardMinutes: Long): WorkHoursResult {
        require(sessions.isNotEmpty()) { "Add at least one session" }
        require(breakMinutes >= 0) { "Break can't be negative" }
        val gross = sessions.sumOf { s -> Duration.between(s.start, s.end).toMinutes().let { if (it <= 0) it + 1440 else it } }
        require(breakMinutes <= gross) { "Break is longer than the time worked" }
        val worked = gross - breakMinutes
        return WorkHoursResult(worked, gross, breakMinutes, (worked - standardMinutes).coerceAtLeast(0), (standardMinutes - worked).coerceAtLeast(0))
    }

    fun hm(minutes: Long) = "${minutes / 60} h %02d min".format(minutes % 60)
}

// ---------------------------------------------------------------- Sleep

object SleepMath {
    const val CYCLE_MIN = 90L
    const val FALL_ASLEEP_MIN = 15L

    /** Bedtimes for 6, 5, 4 and 3 full sleep cycles before [wake], including time to fall asleep. */
    fun bedtimesFor(wake: LocalTime): List<Pair<LocalTime, Int>> =
        listOf(6, 5, 4, 3).map { c -> wake.minusMinutes(c * CYCLE_MIN + FALL_ASLEEP_MIN) to c }

    /** Wake times after going to bed at [bed]: 3 to 6 cycles. */
    fun wakeTimesFor(bed: LocalTime): List<Pair<LocalTime, Int>> =
        listOf(6, 5, 4, 3).map { c -> bed.plusMinutes(FALL_ASLEEP_MIN + c * CYCLE_MIN) to c }

    fun duration(bed: LocalTime, wake: LocalTime): Long = Duration.between(bed, wake).toMinutes().let { if (it <= 0) it + 1440 else it }
}

// ---------------------------------------------------------------- Travel

enum class TransportMode(val label: String, val typicalKmh: Int) {
    Walking("Walking", 5), Cycling("Cycling", 15), CityDriving("Car (city)", 25), Highway("Car (highway)", 70),
    Bus("Bus", 30), Train("Train", 60), Flight("Flight", 700), Custom("Custom", 0),
}

data class TravelResult(val minutes: Long, val arrival: LocalDateTime?, val cost: BigDecimal?)

object TravelMath {
    fun calculate(distanceKm: BigDecimal, speedKmh: BigDecimal, departure: LocalDateTime?, costPerKm: BigDecimal?, stopMinutes: Long = 0): TravelResult {
        require(distanceKm.signum() > 0) { "Distance must be more than zero" }
        require(speedKmh.signum() > 0) { "Speed must be more than zero" }
        val minutes = distanceKm.multiply(BigDecimal(60)).divide(speedKmh, 0, RoundingMode.HALF_UP).toLong() + stopMinutes
        return TravelResult(minutes, departure?.plusMinutes(minutes), costPerKm?.multiply(distanceKm)?.setScale(2, RoundingMode.HALF_EVEN))
    }
}

// ---------------------------------------------------------------- Milestones

enum class MilestoneUnit(val label: String) { Seconds("seconds"), Minutes("minutes"), Hours("hours"), Days("days"), Weeks("weeks"), Months("months") }

data class Milestone(val label: String, val amount: Long, val unit: MilestoneUnit, val at: LocalDateTime, val custom: Boolean = false, val id: Long = 0)

object MilestoneMath {
    val Builtin = listOf(
        1_000L to MilestoneUnit.Days, 5_000L to MilestoneUnit.Days, 10_000L to MilestoneUnit.Days, 15_000L to MilestoneUnit.Days, 20_000L to MilestoneUnit.Days, 25_000L to MilestoneUnit.Days,
        1_000L to MilestoneUnit.Weeks, 2_000L to MilestoneUnit.Weeks, 3_000L to MilestoneUnit.Weeks,
        500L to MilestoneUnit.Months, 1_000L to MilestoneUnit.Months,
        100_000L to MilestoneUnit.Hours, 250_000L to MilestoneUnit.Hours, 500_000L to MilestoneUnit.Hours,
        1_000_000_000L to MilestoneUnit.Seconds, 2_000_000_000L to MilestoneUnit.Seconds,
        10_000_000L to MilestoneUnit.Minutes, 20_000_000L to MilestoneUnit.Minutes,
    )

    fun reachedAt(birth: LocalDateTime, amount: Long, unit: MilestoneUnit): LocalDateTime = when (unit) {
        MilestoneUnit.Seconds -> birth.plusSeconds(amount); MilestoneUnit.Minutes -> birth.plusMinutes(amount)
        MilestoneUnit.Hours -> birth.plusHours(amount); MilestoneUnit.Days -> birth.plusDays(amount)
        MilestoneUnit.Weeks -> birth.plusWeeks(amount); MilestoneUnit.Months -> birth.plusMonths(amount)
    }

    fun lived(birth: LocalDateTime, now: LocalDateTime): Map<MilestoneUnit, Long> = mapOf(
        MilestoneUnit.Days to ChronoUnit.DAYS.between(birth, now), MilestoneUnit.Weeks to ChronoUnit.WEEKS.between(birth, now),
        MilestoneUnit.Months to ChronoUnit.MONTHS.between(birth, now), MilestoneUnit.Hours to ChronoUnit.HOURS.between(birth, now),
        MilestoneUnit.Minutes to ChronoUnit.MINUTES.between(birth, now), MilestoneUnit.Seconds to ChronoUnit.SECONDS.between(birth, now),
    )

    fun label(amount: Long, unit: MilestoneUnit): String {
        val n = when {
            amount % 1_000_000_000L == 0L -> "${amount / 1_000_000_000L} billion"
            amount % 1_000_000L == 0L -> "${amount / 1_000_000L} million"
            else -> "%,d".format(amount)
        }
        return "$n ${unit.label}"
    }
}

// ---------------------------------------------------------------- Birthdays, anniversaries, countdowns

object DateMath {
    /** Next occurrence on or after [today]; 29 Feb falls on 28 Feb in non-leap years. */
    fun nextOccurrence(month: Int, day: Int, today: LocalDate): LocalDate {
        val md = MonthDay.of(month, day)
        fun inYear(y: Int) = if (md.isValidYear(y)) md.atYear(y) else LocalDate.of(y, 2, 28)
        val thisYear = inYear(today.year)
        return if (thisYear.isBefore(today)) inYear(today.year + 1) else thisYear
    }

    fun daysUntil(target: LocalDate, today: LocalDate) = ChronoUnit.DAYS.between(today, target)

    /** Age (or years together) reached on [next]; null when the start year is unknown. */
    fun yearsOn(startYear: Int, next: LocalDate): Int? = if (startYear <= 0) null else next.year - startYear

    data class Remaining(val totalMs: Long, val days: Long, val hours: Long, val minutes: Long, val passed: Boolean)

    fun remaining(target: LocalDateTime, now: LocalDateTime): Remaining {
        val ms = Duration.between(now, target).toMillis()
        val a = kotlin.math.abs(ms)
        return Remaining(ms, a / 86_400_000, (a % 86_400_000) / 3_600_000, (a % 3_600_000) / 60_000, ms < 0)
    }
}

