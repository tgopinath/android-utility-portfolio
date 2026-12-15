package com.yourstudio.calculatorhub.domain

import java.math.BigInteger
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Investment and everyday formulas added after the first 15 tools. Growth with fractional
 * periods needs non-integer powers, so these use Double and round money to paise at the end.
 */

data class GrowthResult(val invested: Double, val maturity: Double) {
    val gain get() = maturity - invested
}

object Investments {
    /**
     * SIP future value with deposits at the start of each month (how Indian fund houses quote it):
     * FV = P × ((1 + i)^n − 1) / i × (1 + i), i = annual rate / 12.
     */
    fun sip(monthly: Double, annualRatePercent: Double, years: Double): GrowthResult {
        require(monthly > 0) { "Monthly amount must be more than zero" }
        require(annualRatePercent in 0.0..100.0) { "Return must be between 0 and 100%" }
        require(years > 0 && years <= 60) { "Years must be between 0 and 60" }
        val n = Math.round(years * 12).toInt()
        require(n >= 1) { "Use at least 1 month" }
        val i = annualRatePercent / 1200
        val fv = if (i == 0.0) monthly * n else monthly * ((1 + i).pow(n) - 1) / i * (1 + i)
        return GrowthResult(monthly * n, fv)
    }

    /** One-off investment compounded yearly: FV = P(1 + r)^t. */
    fun lumpsum(amount: Double, annualRatePercent: Double, years: Double): GrowthResult {
        require(amount > 0) { "Amount must be more than zero" }
        require(annualRatePercent in 0.0..100.0) { "Return must be between 0 and 100%" }
        require(years > 0 && years <= 100) { "Years must be between 0 and 100" }
        return GrowthResult(amount, amount * (1 + annualRatePercent / 100).pow(years))
    }

    /** Fixed deposit: A = P(1 + r/k)^(k·t), k = compounding periods per year (4 = quarterly, as most Indian banks). */
    fun fixedDeposit(principal: Double, annualRatePercent: Double, months: Int, perYear: Int = 4): GrowthResult {
        require(principal > 0) { "Deposit must be more than zero" }
        require(annualRatePercent in 0.0..50.0) { "Interest rate must be between 0 and 50%" }
        require(months in 1..1200) { "Tenure must be between 1 month and 100 years" }
        require(perYear in listOf(1, 2, 4, 12)) { "Choose how often interest is added" }
        return GrowthResult(principal, principal * (1 + annualRatePercent / 100 / perYear).pow(perYear * months / 12.0))
    }

    /**
     * Recurring deposit with quarterly compounding, the method Indian banks use: each monthly
     * instalment grows for the months left until maturity, M = Σ R(1 + r/4)^(k/3), k = months left.
     */
    fun recurringDeposit(monthly: Double, annualRatePercent: Double, months: Int): GrowthResult {
        require(monthly > 0) { "Monthly deposit must be more than zero" }
        require(annualRatePercent in 0.0..50.0) { "Interest rate must be between 0 and 50%" }
        require(months in 1..1200) { "Tenure must be between 1 month and 100 years" }
        val q = 1 + annualRatePercent / 400
        val m = (1..months).sumOf { k -> monthly * q.pow(k / 3.0) }
        return GrowthResult(monthly * months, m)
    }

    fun simpleInterest(principal: Double, annualRatePercent: Double, years: Double): GrowthResult {
        require(principal > 0) { "Amount must be more than zero" }
        require(annualRatePercent in 0.0..100.0) { "Rate must be between 0 and 100%" }
        require(years > 0 && years <= 100) { "Years must be between 0 and 100" }
        return GrowthResult(principal, principal * (1 + annualRatePercent * years / 100))
    }

    /** Compound annual growth rate in percent. */
    fun cagr(start: Double, end: Double, years: Double): Double {
        require(start > 0 && end > 0) { "Values must be more than zero" }
        require(years > 0) { "Years must be more than zero" }
        return ((end / start).pow(1 / years) - 1) * 100
    }

    /** What [today] will cost after [years] at [ratePercent] inflation, and what it will be worth. */
    fun inflation(today: Double, ratePercent: Double, years: Double): Pair<Double, Double> {
        require(today > 0) { "Amount must be more than zero" }
        require(ratePercent in -50.0..100.0) { "Inflation must be between −50 and 100%" }
        require(years > 0 && years <= 100) { "Years must be between 0 and 100" }
        val f = (1 + ratePercent / 100).pow(years)
        return today * f to today / f
    }

    const val GRATUITY_CAP = 2_000_000.0

    /**
     * Gratuity under the Payment of Gratuity Act (employer covered): last basic + DA × 15/26 ×
     * completed years, where more than 6 months in the final year counts as a full year.
     */
    fun gratuity(lastMonthly: Double, years: Int, extraMonths: Int): Pair<Double, Int> {
        require(lastMonthly > 0) { "Salary must be more than zero" }
        require(years in 0..60 && extraMonths in 0..11) { "Check the years and months" }
        val counted = years + if (extraMonths > 6) 1 else 0
        return minOf(lastMonthly * 15 / 26 * counted, GRATUITY_CAP) to counted
    }
}

data class ProfitResult(val profit: Double, val marginPercent: Double, val markupPercent: Double)

object Business {
    fun profit(cost: Double, selling: Double): ProfitResult {
        require(cost > 0) { "Cost must be more than zero" }
        require(selling > 0) { "Selling price must be more than zero" }
        val p = selling - cost
        return ProfitResult(p, p / selling * 100, p / cost * 100)
    }

    /** Selling price for a target margin on the selling price. */
    fun priceForMargin(cost: Double, marginPercent: Double): Double {
        require(marginPercent < 100) { "Margin must be under 100%" }
        return cost / (1 - marginPercent / 100)
    }
}

enum class Sex(val label: String) { MALE("Male"), FEMALE("Female") }

enum class Activity(val label: String, val factor: Double) {
    SEDENTARY("Little or no exercise", 1.2),
    LIGHT("Light, 1–3 days a week", 1.375),
    MODERATE("Moderate, 3–5 days a week", 1.55),
    ACTIVE("Hard, 6–7 days a week", 1.725),
    VERY("Very hard or physical job", 1.9),
}

object Body {
    /** Mifflin–St Jeor basal metabolic rate in kcal/day. */
    fun bmr(sex: Sex, weightKg: Double, heightCm: Double, age: Int): Double {
        require(weightKg in 20.0..400.0) { "Weight must be between 20 and 400 kg" }
        require(heightCm in 100.0..250.0) { "Height must be between 100 and 250 cm" }
        require(age in 15..100) { "Age must be between 15 and 100" }
        return 10 * weightKg + 6.25 * heightCm - 5 * age + if (sex == Sex.MALE) 5 else -161
    }
}

object NumberBases {
    val BASES = listOf(2, 8, 10, 16)

    /** Parses a whole number in [base]; negative numbers keep their minus sign. */
    fun parse(text: String, base: Int): BigInteger {
        val t = text.trim().replace(" ", "").replace("_", "")
        require(t.isNotEmpty()) { "Enter a number" }
        return runCatching { BigInteger(t, base) }.getOrElse { throw IllegalArgumentException("Not a valid base-$base number") }
            .also { require(it.abs().bitLength() <= 256) { "Number too large" } }
    }

    fun format(v: BigInteger, base: Int): String = v.toString(base).uppercase()
}

object RomanNumerals {
    private val table = listOf(1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC", 50 to "L", 40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I")

    fun toRoman(n: Int): String {
        require(n in 1..3999) { "Roman numerals go from 1 to 3999" }
        var left = n
        return buildString { table.forEach { (v, s) -> while (left >= v) { append(s); left -= v } } }
    }

    /** Accepts only standard (canonical) numerals, so "IIII" or "VX" are rejected. */
    fun fromRoman(text: String): Int {
        val s = text.trim().uppercase()
        require(s.isNotEmpty() && s.all { it in "MDCLXVI" }) { "Use the letters I, V, X, L, C, D and M" }
        var i = 0; var total = 0
        table.forEach { (v, sym) -> while (s.startsWith(sym, i)) { total += v; i += sym.length } }
        require(i == s.length && total in 1..3999 && toRoman(total) == s) { "That isn't a standard Roman numeral" }
        return total
    }
}

data class Stats(
    val count: Int, val sum: Double, val mean: Double, val median: Double, val modes: List<Double>,
    val min: Double, val max: Double, val populationSd: Double, val sampleSd: Double?,
)

object Statistics {
    /** Numbers separated by commas, spaces, semicolons or new lines. */
    fun parse(text: String): List<Double> {
        val parts = text.split(Regex("[\\s,;]+")).filter { it.isNotBlank() }
        require(parts.isNotEmpty()) { "Enter some numbers" }
        return parts.map { it.replace('−', '-').toDoubleOrNull() ?: throw IllegalArgumentException("“$it” isn't a number") }
    }

    fun of(values: List<Double>): Stats {
        require(values.isNotEmpty()) { "Enter some numbers" }
        val sorted = values.sorted()
        val n = values.size
        val mean = values.sum() / n
        val median = if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2
        val counts = values.groupingBy { it }.eachCount()
        val top = counts.values.max()
        val modes = if (top == 1) emptyList() else counts.filterValues { it == top }.keys.sorted()
        val ss = values.sumOf { (it - mean) * (it - mean) }
        return Stats(n, values.sum(), mean, median, modes, sorted.first(), sorted.last(), sqrt(ss / n), if (n > 1) sqrt(ss / (n - 1)) else null)
    }
}

object Divisors {
    fun parse(text: String): List<Long> {
        val parts = text.split(Regex("[\\s,;]+")).filter { it.isNotBlank() }
        require(parts.size >= 2) { "Enter at least two whole numbers" }
        return parts.map { p -> p.toLongOrNull()?.takeIf { it > 0 && it <= 1_000_000_000_000L } ?: throw IllegalArgumentException("“$p” isn't a whole number from 1 to 10¹²") }
    }

    fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)
    fun gcd(values: List<Long>): Long = values.reduce(::gcd)

    /** Exact (BigInteger), so large lists don't overflow. */
    fun lcm(values: List<Long>): BigInteger = values.fold(BigInteger.ONE) { acc, v -> val b = BigInteger.valueOf(v); acc.multiply(b).divide(acc.gcd(b)) }
}

sealed interface QuadraticRoots {
    data class Real(val x1: Double, val x2: Double) : QuadraticRoots
    data class Complex(val re: Double, val im: Double) : QuadraticRoots
}

data class QuadraticResult(val discriminant: Double, val roots: QuadraticRoots, val vertexX: Double, val vertexY: Double)

object Quadratic {
    /** Solves ax² + bx + c = 0 with a numerically stable formula (no cancellation for large b). */
    fun solve(a: Double, b: Double, c: Double): QuadraticResult {
        require(a != 0.0) { "a can't be zero (that's a linear equation)" }
        val d = b * b - 4 * a * c
        val roots = if (d >= 0) {
            val q = -0.5 * (b + Math.copySign(sqrt(d), b))
            val r1 = if (q != 0.0) q / a else 0.0
            val r2 = if (q != 0.0) c / q else 0.0
            QuadraticRoots.Real(maxOf(r1, r2), minOf(r1, r2))
        } else QuadraticRoots.Complex(-b / (2 * a), sqrt(-d) / (2 * abs(a)))
        val vx = -b / (2 * a)
        return QuadraticResult(d, roots, vx, a * vx * vx + b * vx + c)
    }
}

enum class SdtSolve(val label: String) { SPEED("Speed"), DISTANCE("Distance"), TIME("Time") }

object Motion {
    /** Speed in km/h, distance in km, time in hours: gives the missing one. */
    fun solve(what: SdtSolve, speed: Double?, distance: Double?, hours: Double?): Double = when (what) {
        SdtSolve.SPEED -> { require(distance != null && hours != null && hours > 0) { "Enter distance and a time above zero" }; distance / hours }
        SdtSolve.DISTANCE -> { require(speed != null && hours != null) { "Enter speed and time" }; speed * hours }
        SdtSolve.TIME -> { require(distance != null && speed != null && speed > 0) { "Enter distance and a speed above zero" }; distance / speed }
    }

    /** 2.5 h -> "2 h 30 min" */
    fun hoursText(h: Double): String {
        val totalMin = Math.round(h * 60)
        val hh = totalMin / 60; val mm = totalMin % 60
        return if (hh == 0L) "$mm min" else if (mm == 0L) "$hh h" else "$hh h $mm min"
    }
}

object Grades {
    /** CBSE's published conversion: percentage ≈ CGPA × 9.5 (other boards and universities use their own factor). */
    fun cgpaToPercent(cgpa: Double, factor: Double = 9.5, scale: Double = 10.0): Double {
        require(cgpa in 0.0..scale) { "CGPA must be between 0 and ${scale.toInt()}" }
        require(factor > 0) { "Factor must be more than zero" }
        return minOf(cgpa * factor, 100.0)
    }

    fun percentToCgpa(percent: Double, factor: Double = 9.5): Double {
        require(percent in 0.0..100.0) { "Percentage must be between 0 and 100" }
        return percent / factor
    }
}

/** Rounds x to [places] decimals for display, avoiding "-0". */
internal fun Double.roundTo(places: Int): Double { val f = 10.0.pow(places); val r = floor(this * f + 0.5) / f; return if (r == -0.0) 0.0 else r }
