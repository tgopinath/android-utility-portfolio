package com.yourstudio.homeassistant.domain

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/** Small number formatting shared by the tools: up to [digits] decimals, no trailing zeros. */
object Num {
    fun format(v: Double, digits: Int = 2, locale: Locale = Locale.getDefault()): String {
        if (v.isNaN() || v.isInfinite()) return "—"
        val s = String.format(locale, "%.${digits}f", v)
        val sep = java.text.DecimalFormatSymbols.getInstance(locale).decimalSeparator
        return if (sep in s) s.trimEnd('0').trimEnd(sep) else s
    }

    /** Parses user input with either "." or "," as decimal separator. Null for blank or invalid. */
    fun parse(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
}

// ---------------------------------------------------------------- Water

object WaterMath {
    fun progress(totalMl: Int, targetMl: Int): Float = if (targetMl <= 0) 0f else (totalMl.toFloat() / targetMl).coerceIn(0f, 1f)

    /** Reminder times from [start] to [end] inclusive, every [everyMinutes]. Empty when the window is invalid. */
    fun reminderTimes(start: LocalTime, end: LocalTime, everyMinutes: Int): List<LocalTime> {
        if (everyMinutes < 15 || !end.isAfter(start)) return emptyList()
        val out = mutableListOf<LocalTime>()
        var t = start
        while (!t.isAfter(end)) {
            out += t
            val next = t.plusMinutes(everyMinutes.toLong())
            if (next.isBefore(t)) break // wrapped past midnight
            t = next
        }
        return out
    }

    /** Days (up to [today]) on which the total reached the target. */
    fun goalDays(totals: Map<LocalDate, Int>, targetMl: Int): Set<LocalDate> = totals.filterValues { targetMl > 0 && it >= targetMl }.keys

    /**
     * Suggested daily target: 35 ml per kg of body weight, plus 500 ml for every 30 minutes of
     * exercise, plus 500 ml in hot weather; rounded to 50 ml and kept between 1.5 and 5 litres.
     * A common rule of thumb, not medical advice.
     */
    fun suggestedGoal(weightKg: Double, exerciseMinutes: Int, hot: Boolean): Int {
        require(weightKg in 20.0..300.0) { "Weight must be between 20 and 300 kg" }
        require(exerciseMinutes in 0..600) { "Exercise must be between 0 and 600 minutes" }
        val ml = weightKg * 35 + exerciseMinutes / 30.0 * 500 + if (hot) 500 else 0
        return (Math.round(ml / 50.0) * 50).toInt().coerceIn(1500, 5000)
    }

    fun formatMl(ml: Int): String = if (ml >= 1000) Num.format(ml / 1000.0, 2) + " L" else "$ml ml"
}

// ---------------------------------------------------------------- Medicine

enum class DoseStatus(val label: String) { Taken("Taken"), Skipped("Skipped"), Missed("Missed"), Due("Due now"), Upcoming("Upcoming") }

data class MedicineSchedule(
    val times: List<LocalTime>,
    /** Empty means every day. */
    val days: Set<DayOfWeek>,
    val startDate: LocalDate,
    val endDate: LocalDate?,
)

object MedicineMath {
    /** A dose not marked within this long after its time counts as missed. */
    val GRACE: Duration = Duration.ofMinutes(60)

    fun encodeTimes(times: List<LocalTime>) = times.sorted().distinct().joinToString(",") { "%02d:%02d".format(it.hour, it.minute) }
    fun decodeTimes(s: String): List<LocalTime> = s.split(",").mapNotNull { runCatching { LocalTime.parse(it.trim()) }.getOrNull() }.sorted()
    fun encodeDays(days: Set<DayOfWeek>) = days.sorted().joinToString(",") { it.value.toString() }
    fun decodeDays(s: String): Set<DayOfWeek> = s.split(",").mapNotNull { it.trim().toIntOrNull()?.takeIf { v -> v in 1..7 }?.let(DayOfWeek::of) }.toSet()

    fun isActiveOn(s: MedicineSchedule, date: LocalDate): Boolean =
        !date.isBefore(s.startDate) && (s.endDate == null || !date.isAfter(s.endDate)) && (s.days.isEmpty() || date.dayOfWeek in s.days)

    fun dosesOn(s: MedicineSchedule, date: LocalDate): List<LocalTime> = if (isActiveOn(s, date)) s.times else emptyList()

    /** [logged] is what the user recorded for this dose ("Taken"/"Skipped"), if anything. */
    fun status(scheduled: LocalDateTime, logged: DoseStatus?, now: LocalDateTime): DoseStatus = when {
        logged == DoseStatus.Taken || logged == DoseStatus.Skipped -> logged
        now.isBefore(scheduled) -> DoseStatus.Upcoming
        now.isBefore(scheduled.plus(GRACE)) -> DoseStatus.Due
        else -> DoseStatus.Missed
    }

    /** Share of past (no longer upcoming/due) doses that were taken, 0–100; null when there are none yet. */
    fun adherence(statuses: List<DoseStatus>): Int? {
        val decided = statuses.filter { it == DoseStatus.Taken || it == DoseStatus.Missed || it == DoseStatus.Skipped }
        if (decided.isEmpty()) return null
        return (decided.count { it == DoseStatus.Taken } * 100.0 / decided.size).toInt()
    }
}

// ---------------------------------------------------------------- Cooking units

enum class Kind { Mass, Volume }

/** Cup and spoon sizes differ by country. */
enum class MeasureSystem(val label: String) { US("US cups"), Metric("Metric cups (250 ml)") }

enum class CookUnit(val symbol: String, val label: String, val kind: Kind) {
    G("g", "Grams", Kind.Mass), KG("kg", "Kilograms", Kind.Mass), OZ("oz", "Ounces", Kind.Mass), LB("lb", "Pounds", Kind.Mass),
    ML("ml", "Millilitres", Kind.Volume), L("L", "Litres", Kind.Volume),
    TSP("tsp", "Teaspoons", Kind.Volume), TBSP("tbsp", "Tablespoons", Kind.Volume), CUP("cup", "Cups", Kind.Volume), FLOZ("fl oz", "Fluid ounces (US)", Kind.Volume);

    /** Grams for mass units, millilitres for volume units. */
    fun toBase(system: MeasureSystem): Double = when (this) {
        G -> 1.0; KG -> 1000.0; OZ -> 28.349523125; LB -> 453.59237
        ML -> 1.0; L -> 1000.0; FLOZ -> 29.5735295625
        TSP -> if (system == MeasureSystem.US) 4.92892159375 else 5.0
        TBSP -> if (system == MeasureSystem.US) 14.78676478125 else 15.0
        CUP -> if (system == MeasureSystem.US) 236.5882365 else 250.0
    }
}

/** Typical densities in g per ml. Approximate: they change with how the cup is filled, packing and brand. */
data class Ingredient(val name: String, val gramsPerMl: Double)

object CookingMath {
    val ingredients = listOf(
        Ingredient("Water", 1.00), Ingredient("Milk", 1.03), Ingredient("Yogurt / curd", 1.03), Ingredient("Cooking oil", 0.92),
        Ingredient("Ghee", 0.91), Ingredient("Butter", 0.96), Ingredient("Honey", 1.42),
        Ingredient("All-purpose flour (maida)", 0.53), Ingredient("Whole wheat flour (atta)", 0.51), Ingredient("Gram flour (besan)", 0.39),
        Ingredient("Granulated sugar", 0.85), Ingredient("Brown sugar, packed", 0.93), Ingredient("Powdered sugar", 0.51),
        Ingredient("Rice, uncooked", 0.80), Ingredient("Rolled oats", 0.38), Ingredient("Cocoa powder", 0.42), Ingredient("Table salt", 1.22),
    )

    /**
     * Converts between units. Mass↔volume needs a density, because a cup of flour and a cup of
     * sugar weigh very different amounts; without one the answer is null rather than a guess.
     */
    fun convert(value: Double, from: CookUnit, to: CookUnit, system: MeasureSystem, gramsPerMl: Double? = null): Double? {
        val base = value * from.toBase(system)
        val inTarget = when {
            from.kind == to.kind -> base
            gramsPerMl == null || gramsPerMl <= 0 -> return null
            from.kind == Kind.Volume -> base * gramsPerMl // ml -> g
            else -> base / gramsPerMl // g -> ml
        }
        return inTarget / to.toBase(system)
    }
}

enum class TempUnit(val label: String) { C("°C"), F("°F"), GAS("Gas mark") }

object TempMath {
    private val gasMarks = listOf(0.25, 0.5, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0, 9.0, 10.0)
    fun gasToF(mark: Double): Double = when { mark >= 1 -> 250 + 25 * mark; mark >= 0.5 -> 250.0; else -> 225.0 }
    fun fToC(f: Double) = (f - 32) * 5 / 9
    fun cToF(c: Double) = c * 9 / 5 + 32

    /** Nearest gas mark, or null when the oven temperature is outside the gas-mark range. */
    fun nearestGas(f: Double): Double? {
        if (f < 212 || f > 512) return null
        return gasMarks.minBy { abs(gasToF(it) - f) }
    }

    fun gasLabel(mark: Double) = when (mark) { 0.25 -> "¼"; 0.5 -> "½"; else -> Num.format(mark, 0) }

    /** Value in °C, °F and gas mark (null when out of range or when [value] isn't a valid gas mark). */
    fun all(value: Double, unit: TempUnit): Triple<Double, Double, Double?>? {
        val f = when (unit) {
            TempUnit.C -> cToF(value)
            TempUnit.F -> value
            TempUnit.GAS -> if (value in gasMarks) gasToF(value) else return null
        }
        return Triple(fToC(f), f, nearestGas(f))
    }
}

// ---------------------------------------------------------------- Recipe scaling

object RecipeMath {
    fun factor(original: Double, desired: Double): Double? = if (original > 0 && desired > 0) desired / original else null

    fun scale(amount: Double, factor: Double) = amount * factor

    private val fractions = listOf(0.125 to "⅛", 0.25 to "¼", 1.0 / 3 to "⅓", 0.5 to "½", 2.0 / 3 to "⅔", 0.75 to "¾")

    /**
     * Kitchen-friendly amount: whole numbers and common fractions where they're close
     * (1.5 -> "1½", 0.33 -> "⅓"), otherwise up to two decimals. Large amounts are rounded.
     */
    fun formatAmount(v: Double): String {
        if (v <= 0) return "0"
        if (v >= 100) return Num.format(v, 0)
        if (v >= 10) return Num.format(v, 1)
        val whole = floor(v).toLong()
        val frac = v - whole
        if (frac < 0.03) return whole.toString()
        if (frac > 0.97) return (whole + 1).toString()
        fractions.firstOrNull { abs(it.first - frac) < 0.03 }?.let { return (if (whole > 0) whole.toString() else "") + it.second }
        return Num.format(v, 2)
    }

    /** Units that are counted, not measured: a scaled "1.5 eggs" deserves a note. */
    fun isCountable(unit: String) = unit.trim().lowercase() in setOf("", "pc", "pcs", "piece", "pieces", "no", "nos", "egg", "eggs", "clove", "cloves", "whole")
    fun needsRounding(amount: Double, unit: String) = isCountable(unit) && abs(amount - amount.roundToLong()) > 0.03
}

// ---------------------------------------------------------------- Inventory

object InventoryMath {
    val defaultCategories = listOf("Electronics", "Appliances", "Furniture", "Kitchen", "Tools", "Documents", "Clothing", "Other")

    data class Searchable(val name: String, val category: String, val location: String, val notes: String, val warrantyRef: String)

    fun matches(item: Searchable, query: String, category: String?, location: String?): Boolean {
        if (category != null && !item.category.equals(category, ignoreCase = true)) return false
        if (location != null && !item.location.equals(location, ignoreCase = true)) return false
        val q = query.trim()
        if (q.isEmpty()) return true
        return q.split(Regex("\\s+")).all { word ->
            listOf(item.name, item.category, item.location, item.notes, item.warrantyRef).any { it.contains(word, ignoreCase = true) }
        }
    }
}

// ---------------------------------------------------------------- Plants

object PlantMath {
    /** Never-watered plants are due today. */
    fun next(lastWatered: LocalDate?, everyDays: Int, today: LocalDate): LocalDate = lastWatered?.plusDays(everyDays.toLong()) ?: today

    /** Negative = overdue by that many days. */
    fun daysUntil(next: LocalDate, today: LocalDate) = ChronoUnit.DAYS.between(today, next)

    fun label(daysUntil: Long) = when {
        daysUntil < -1 -> "Overdue by ${-daysUntil} days"
        daysUntil == -1L -> "Overdue by 1 day"
        daysUntil == 0L -> "Water today"
        daysUntil == 1L -> "Tomorrow"
        else -> "In $daysUntil days"
    }

    /** Average days between waterings in the history, or null with fewer than two. */
    fun averageInterval(dates: List<LocalDate>): Double? {
        val s = dates.distinct().sorted()
        if (s.size < 2) return null
        return ChronoUnit.DAYS.between(s.first(), s.last()).toDouble() / (s.size - 1)
    }
}

// ---------------------------------------------------------------- Laundry

data class LaundryPreset(val label: String, val minutes: Int, val drying: Boolean)

object LaundryMath {
    /** Typical cycle lengths — machines differ, so every preset can be edited before starting. */
    val presets = listOf(
        LaundryPreset("Quick wash", 30, false), LaundryPreset("Synthetics", 60, false), LaundryPreset("Delicates", 40, false),
        LaundryPreset("Cotton", 120, false), LaundryPreset("Bedding", 90, false),
        LaundryPreset("Tumble dry", 60, true), LaundryPreset("Delicate dry", 40, true), LaundryPreset("Air-dry check", 240, true),
    )

    fun remaining(endsAtWall: Long?, remainingMs: Long, nowWall: Long): Long =
        if (endsAtWall != null) (endsAtWall - nowWall).coerceAtLeast(0) else remainingMs

    fun format(ms: Long): String {
        val total = (ms + 999) / 1000 // round up so it never shows 0:00 while still running
        val h = total / 3600; val m = (total % 3600) / 60; val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }

    fun progress(durationMs: Long, leftMs: Long): Float = if (durationMs <= 0) 0f else (1f - leftMs.toFloat() / durationMs).coerceIn(0f, 1f)
}

// ---------------------------------------------------------------- Parking

object ParkingMath {
    fun elapsed(fromMillis: Long, nowMillis: Long): String {
        val mins = ((nowMillis - fromMillis).coerceAtLeast(0) / 60_000)
        return when {
            mins < 1 -> "Just now"
            mins < 60 -> "$mins min"
            mins < 24 * 60 -> "${mins / 60} h ${mins % 60} min"
            else -> "${mins / (24 * 60)} d ${(mins / 60) % 24} h"
        }
    }

    fun coords(lat: Double, lng: Double) = String.format(Locale.US, "%.6f, %.6f", lat, lng)

    /** Opens the default maps app at the spot. The label shows on the pin. */
    fun geoUri(lat: Double, lng: Double, label: String = "Parked car"): String =
        String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", lat, lng, lat, lng, java.net.URLEncoder.encode(label, "UTF-8").replace("+", "%20"))
}

// ---------------------------------------------------------------- Warranty & returns

enum class WarrantyState(val label: String) { Active("Active"), ExpiringSoon("Expiring soon"), Expired("Expired") }

object WarrantyMath {
    const val SOON_DAYS = 30L

    /** Expiry = purchase date + duration. Check the warranty card: some start from delivery or installation. */
    fun expiry(purchase: LocalDate, months: Int): LocalDate = purchase.plusMonths(months.toLong())

    fun state(expiry: LocalDate, today: LocalDate): WarrantyState {
        val left = ChronoUnit.DAYS.between(today, expiry)
        return when { left < 0 -> WarrantyState.Expired; left <= SOON_DAYS -> WarrantyState.ExpiringSoon; else -> WarrantyState.Active }
    }

    fun durationLabel(months: Int) = when {
        months % 12 == 0 -> (months / 12).let { "$it year" + if (it == 1) "" else "s" }
        else -> "$months month" + if (months == 1) "" else "s"
    }

    fun daysLeftLabel(expiry: LocalDate, today: LocalDate): String {
        val d = ChronoUnit.DAYS.between(today, expiry)
        return when {
            d < 0 -> "Expired ${-d} day${if (d == -1L) "" else "s"} ago"
            d == 0L -> "Expires today"
            d < 60 -> "$d day${if (d == 1L) "" else "s"} left"
            else -> "${ChronoUnit.MONTHS.between(today, expiry)} months left"
        }
    }

    /** When to remind, or null if that moment has passed. */
    fun reminderAt(expiry: LocalDate, daysBefore: Int, now: LocalDateTime, at: LocalTime = LocalTime.of(9, 0)): LocalDateTime? =
        expiry.minusDays(daysBefore.toLong()).atTime(at).takeIf { it.isAfter(now) }
}

enum class ReturnStatus(val label: String) { Pending("Not returned yet"), Started("Return started"), Refunded("Refunded"), Kept("Keeping it") }

object ReturnMath {
    fun deadline(purchase: LocalDate, windowDays: Int): LocalDate = purchase.plusDays(windowDays.toLong())

    fun daysLeft(deadline: LocalDate, today: LocalDate) = ChronoUnit.DAYS.between(today, deadline)

    fun label(deadline: LocalDate, today: LocalDate, status: ReturnStatus): String {
        if (status != ReturnStatus.Pending) return status.label
        val d = daysLeft(deadline, today)
        return when { d < 0 -> "Return window closed"; d == 0L -> "Last day to return"; d == 1L -> "1 day left"; else -> "$d days left" }
    }

    /** Daily reminders start [daysBefore] days ahead and continue until the deadline while the return is still pending. */
    fun reminderStart(deadline: LocalDate, daysBefore: Int, at: LocalTime = LocalTime.of(9, 0)): LocalDateTime =
        deadline.minusDays(daysBefore.toLong()).atTime(at)
}
