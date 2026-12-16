package com.yourstudio.calculatorhub.domain

import java.math.BigInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The 18 calculators that took Calculator Hub past 50 tools. Every formula is a standard,
 * published one; tests check each against a worked example.
 */

// ================================================================ savings & loans

data class SwpResult(val finalBalance: Double, val withdrawn: Double, val monthsLasted: Int, val ranOut: Boolean)

object MoreInvestments {
    /** PPF: one deposit at the start of each year, interest compounded yearly. FV = P × ((1+r)^n − 1)/r × (1+r). */
    fun ppf(yearly: Double, annualRatePercent: Double, years: Int): GrowthResult {
        require(yearly in 500.0..150_000.0) { "PPF allows ₹500 to ₹1,50,000 a year" }
        require(annualRatePercent in 0.0..20.0) { "Rate must be between 0 and 20%" }
        require(years in 15..50) { "PPF runs for at least 15 years" }
        val r = annualRatePercent / 100
        val fv = if (r == 0.0) yearly * years else yearly * ((1 + r).pow(years) - 1) / r * (1 + r)
        return GrowthResult(yearly * years, fv)
    }

    /**
     * Systematic withdrawal plan, withdrawals at the start of each month and the rest growing
     * at the monthly rate: B ← (B − W)(1 + i). Stops early if the money runs out.
     */
    fun swp(corpus: Double, monthly: Double, annualRatePercent: Double, years: Double): SwpResult {
        require(corpus > 0) { "Investment must be more than zero" }
        require(monthly > 0) { "Withdrawal must be more than zero" }
        require(annualRatePercent in 0.0..50.0) { "Return must be between 0 and 50%" }
        require(years > 0 && years <= 50) { "Years must be between 0 and 50" }
        val n = Math.round(years * 12).toInt().coerceAtLeast(1)
        val i = annualRatePercent / 1200
        var b = corpus; var taken = 0.0
        for (m in 1..n) {
            if (b < monthly) { taken += b; return SwpResult(0.0, taken, m - 1, true) }
            b = (b - monthly) * (1 + i); taken += monthly
        }
        return SwpResult(b, taken, n, false)
    }

    /** SIP that grows by [stepUpPercent] every 12 months; deposits at the start of each month, compounded monthly. */
    fun stepUpSip(monthly: Double, stepUpPercent: Double, annualRatePercent: Double, years: Int): GrowthResult {
        require(monthly > 0) { "Monthly amount must be more than zero" }
        require(stepUpPercent in 0.0..100.0) { "Step-up must be between 0 and 100%" }
        require(annualRatePercent in 0.0..100.0) { "Return must be between 0 and 100%" }
        require(years in 1..60) { "Years must be between 1 and 60" }
        val i = annualRatePercent / 1200
        var p = monthly; var b = 0.0; var invested = 0.0
        for (m in 0 until years * 12) {
            if (m > 0 && m % 12 == 0) p *= 1 + stepUpPercent / 100
            b = (b + p) * (1 + i); invested += p
        }
        return GrowthResult(invested, b)
    }

    /** Largest loan a given EMI can repay: P = EMI × (1 − (1+i)^−n) / i. */
    fun loanForEmi(emi: Double, annualRatePercent: Double, months: Int): Double {
        require(emi > 0) { "EMI must be more than zero" }
        require(annualRatePercent in 0.0..50.0) { "Interest rate must be between 0 and 50%" }
        require(months in 1..600) { "Tenure must be between 1 and 600 months" }
        val i = annualRatePercent / 1200
        return if (i == 0.0) emi * months else emi * (1 - (1 + i).pow(-months)) / i
    }

    data class BreakEven(val units: Double, val revenue: Double, val contribution: Double)

    fun breakEven(fixedCosts: Double, pricePerUnit: Double, variableCostPerUnit: Double): BreakEven {
        require(fixedCosts >= 0) { "Fixed costs can't be negative" }
        require(pricePerUnit > 0) { "Price must be more than zero" }
        require(variableCostPerUnit >= 0) { "Cost per unit can't be negative" }
        val contribution = pricePerUnit - variableCostPerUnit
        require(contribution > 0) { "Price must be higher than the cost per unit, or you never break even" }
        val units = fixedCosts / contribution
        return BreakEven(units, units * pricePerUnit, contribution)
    }

    data class UnitPrice(val perUnitA: Double, val perUnitB: Double) {
        /** 0 = same, 1 = A cheaper, 2 = B cheaper. */
        val cheaper get() = when { abs(perUnitA - perUnitB) < 1e-12 -> 0; perUnitA < perUnitB -> 1; else -> 2 }
        /** How much more the dearer pack costs per unit, in percent of the cheaper one. */
        val savingPercent get() = if (cheaper == 0) 0.0 else (maxOf(perUnitA, perUnitB) / minOf(perUnitA, perUnitB) - 1) * 100
    }

    fun unitPrice(priceA: Double, qtyA: Double, priceB: Double, qtyB: Double): UnitPrice {
        require(priceA > 0 && priceB > 0) { "Enter both prices" }
        require(qtyA > 0 && qtyB > 0) { "Enter both quantities" }
        return UnitPrice(priceA / qtyA, priceB / qtyB)
    }
}

// ================================================================ health & fitness

object Fitness {
    /** US Navy body-fat estimate (Hodgdon & Beckett), measurements in cm. */
    fun bodyFatNavy(sex: Sex, heightCm: Double, neckCm: Double, waistCm: Double, hipCm: Double? = null): Double {
        require(heightCm in 100.0..250.0) { "Height must be between 100 and 250 cm" }
        require(neckCm > 0 && waistCm > 0) { "Enter neck and waist" }
        return when (sex) {
            Sex.MALE -> {
                require(waistCm > neckCm) { "Waist must be bigger than neck" }
                495 / (1.0324 - 0.19077 * log10(waistCm - neckCm) + 0.15456 * log10(heightCm)) - 450
            }
            Sex.FEMALE -> {
                val hip = requireNotNull(hipCm) { "Enter hip" }
                require(waistCm + hip > neckCm) { "Check the measurements" }
                495 / (1.29579 - 0.35004 * log10(waistCm + hip - neckCm) + 0.22100 * log10(heightCm)) - 450
            }
        }
    }

    /** ACE body-fat categories. */
    fun bodyFatCategory(sex: Sex, percent: Double): String {
        val limits = if (sex == Sex.MALE) listOf(6.0, 14.0, 18.0, 25.0) else listOf(14.0, 21.0, 25.0, 32.0)
        return when {
            percent < limits[0] -> "Essential fat"
            percent < limits[1] -> "Athletes"
            percent < limits[2] -> "Fitness"
            percent < limits[3] -> "Average"
            else -> "Above average"
        }
    }

    data class IdealWeight(val devine: Double, val robinson: Double, val miller: Double, val hamwi: Double, val bmiLow: Double, val bmiHigh: Double)

    /** Classic ideal-weight formulas (kg, from height over 5 ft) and the BMI 18.5–24.9 range. */
    fun idealWeight(sex: Sex, heightCm: Double): IdealWeight {
        require(heightCm in 130.0..230.0) { "Height must be between 130 and 230 cm" }
        val over = (heightCm / 2.54 - 60).coerceAtLeast(0.0)
        val m = heightCm / 100
        return if (sex == Sex.MALE) IdealWeight(50 + 2.3 * over, 52 + 1.9 * over, 56.2 + 1.41 * over, 48 + 2.7 * over, 18.5 * m * m, 24.9 * m * m)
        else IdealWeight(45.5 + 2.3 * over, 49 + 1.7 * over, 53.1 + 1.36 * over, 45.5 + 2.2 * over, 18.5 * m * m, 24.9 * m * m)
    }

    data class Pace(val secondsPerKm: Double, val kmh: Double, val secondsPerMile: Double)

    fun pace(distanceKm: Double, totalSeconds: Double): Pace {
        require(distanceKm > 0) { "Distance must be more than zero" }
        require(totalSeconds > 0) { "Enter the time" }
        return Pace(totalSeconds / distanceKm, distanceKm / (totalSeconds / 3600), totalSeconds / (distanceKm / 1.609344))
    }

    fun clock(seconds: Double): String {
        val s = Math.round(seconds)
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }
}

// ================================================================ maths

data class Fraction(val num: BigInteger, val den: BigInteger) {
    init { require(den.signum() != 0) { "Denominator can't be zero" } }

    fun normalised(): Fraction {
        val g = num.gcd(den).let { if (it.signum() == 0) BigInteger.ONE else it }
        val s = if (den.signum() < 0) BigInteger.ONE.negate() else BigInteger.ONE
        return Fraction(num.divide(g).multiply(s), den.divide(g).multiply(s))
    }

    operator fun plus(o: Fraction) = Fraction(num * o.den + o.num * den, den * o.den).normalised()
    operator fun minus(o: Fraction) = Fraction(num * o.den - o.num * den, den * o.den).normalised()
    operator fun times(o: Fraction) = Fraction(num * o.num, den * o.den).normalised()
    operator fun div(o: Fraction): Fraction { require(o.num.signum() != 0) { "Can't divide by zero" }; return Fraction(num * o.den, den * o.num).normalised() }

    fun toDouble() = num.toDouble() / den.toDouble()
    override fun toString() = if (den == BigInteger.ONE) num.toString() else "$num/$den"

    /** "1 1/2" style; whole numbers stay whole. */
    fun mixed(): String {
        val n = normalised()
        if (n.den == BigInteger.ONE || n.num.abs() < n.den) return n.toString()
        val (q, r) = n.num.abs().divideAndRemainder(n.den)
        val sign = if (n.num.signum() < 0) "−" else ""
        return "$sign$q ${r}/${n.den}"
    }

    companion object {
        /** Reads "3/4", "-3/4", "2 1/2" (mixed) or a whole number. */
        fun parse(text: String): Fraction {
            val t = text.trim().replace('−', '-')
            require(t.isNotEmpty()) { "Enter both fractions" }
            val mixed = Regex("""^(-?)(\d+)\s+(\d+)\s*/\s*(\d+)$""").matchEntire(t)
            if (mixed != null) {
                val (sign, whole, n, d) = mixed.destructured
                val f = Fraction(BigInteger(whole) * BigInteger(d) + BigInteger(n), BigInteger(d)).normalised()
                return if (sign == "-") Fraction(f.num.negate(), f.den) else f
            }
            val simple = Regex("""^(-?\d+)\s*(?:/\s*(-?\d+))?$""").matchEntire(t) ?: throw IllegalArgumentException("Write fractions like 3/4 or 1 1/2")
            val (n, d) = simple.destructured
            return Fraction(BigInteger(n), BigInteger(d.ifEmpty { "1" })).normalised()
        }
    }
}

object Ratios {
    /** a : b = c : x. */
    fun solve(a: Double, b: Double, c: Double): Double { require(a != 0.0) { "First term can't be zero" }; return b * c / a }

    /** Simplest whole-number form of a : b (decimals are scaled up first, up to 6 places). */
    fun simplify(a: Double, b: Double): Pair<Long, Long> {
        require(a > 0 && b > 0) { "Both terms must be more than zero" }
        var scale = 1L
        while (scale < 1_000_000 && (abs(a * scale - Math.round(a * scale)) > 1e-9 || abs(b * scale - Math.round(b * scale)) > 1e-9)) scale *= 10
        val x = Math.round(a * scale); val y = Math.round(b * scale)
        val g = Divisors.gcd(x, y)
        return x / g to y / g
    }
}

object Primes {
    const val MAX = 1_000_000_000_000L

    fun factorise(n: Long): List<Pair<Long, Int>> {
        require(n in 2..MAX) { "Enter a whole number from 2 to 1,000,000,000,000" }
        val out = mutableListOf<Pair<Long, Int>>()
        var x = n; var p = 2L
        while (p * p <= x) {
            var k = 0
            while (x % p == 0L) { x /= p; k++ }
            if (k > 0) out += p to k
            p += if (p == 2L) 1 else 2
        }
        if (x > 1) out += x to 1
        return out
    }

    fun isPrime(n: Long) = n >= 2 && factorise(n).let { it.size == 1 && it[0].second == 1 }
    fun divisorCount(f: List<Pair<Long, Int>>) = f.fold(1L) { acc, (_, k) -> acc * (k + 1) }
    fun format(f: List<Pair<Long, Int>>) = f.joinToString(" × ") { (p, k) -> if (k == 1) "$p" else "$p^$k" }
}

enum class Shape2D(val label: String) { SQUARE("Square"), RECTANGLE("Rectangle"), CIRCLE("Circle"), TRIANGLE("Triangle"), TRAPEZIUM("Trapezium"), ELLIPSE("Ellipse") }
enum class Shape3D(val label: String) { CUBE("Cube"), CUBOID("Cuboid"), CYLINDER("Cylinder"), SPHERE("Sphere"), CONE("Cone") }

/** Area and perimeter (null when there is no simple exact perimeter). */
data class Measure(val main: Double, val other: Double?)

object Geometry {
    private fun pos(vararg v: Double) = require(v.all { it > 0 }) { "Every size must be more than zero" }

    /** a, b, c are the shape's sizes in the order the screen asks for them. Triangle: three sides (Heron). */
    fun area(shape: Shape2D, a: Double, b: Double = 0.0, c: Double = 0.0): Measure = when (shape) {
        Shape2D.SQUARE -> { pos(a); Measure(a * a, 4 * a) }
        Shape2D.RECTANGLE -> { pos(a, b); Measure(a * b, 2 * (a + b)) }
        Shape2D.CIRCLE -> { pos(a); Measure(PI * a * a, 2 * PI * a) }
        Shape2D.TRIANGLE -> {
            pos(a, b, c)
            require(a + b > c && a + c > b && b + c > a) { "These sides can't make a triangle" }
            val s = (a + b + c) / 2
            Measure(sqrt(s * (s - a) * (s - b) * (s - c)), a + b + c)
        }
        Shape2D.TRAPEZIUM -> { pos(a, b, c); Measure((a + b) / 2 * c, null) }
        Shape2D.ELLIPSE -> {
            pos(a, b)
            // Ramanujan's second approximation for the perimeter.
            val h = (a - b).pow(2) / (a + b).pow(2)
            Measure(PI * a * b, PI * (a + b) * (1 + 3 * h / (10 + sqrt(4 - 3 * h))))
        }
    }

    /** Volume and total surface area. */
    fun volume(shape: Shape3D, a: Double, b: Double = 0.0, c: Double = 0.0): Measure = when (shape) {
        Shape3D.CUBE -> { pos(a); Measure(a * a * a, 6 * a * a) }
        Shape3D.CUBOID -> { pos(a, b, c); Measure(a * b * c, 2 * (a * b + b * c + a * c)) }
        Shape3D.CYLINDER -> { pos(a, b); Measure(PI * a * a * b, 2 * PI * a * (a + b)) }
        Shape3D.SPHERE -> { pos(a); Measure(4.0 / 3 * PI * a * a * a, 4 * PI * a * a) }
        Shape3D.CONE -> { pos(a, b); Measure(PI * a * a * b / 3, PI * a * (a + sqrt(a * a + b * b))) }
    }

    data class RightTriangle(val a: Double, val b: Double, val c: Double) {
        val angleA get() = Math.toDegrees(atan(a / b))
        val angleB get() = 90 - angleA
        val area get() = a * b / 2
    }

    /** Give any two of legs a, b and hypotenuse c. */
    fun rightTriangle(a: Double?, b: Double?, c: Double?): RightTriangle {
        val given = listOfNotNull(a, b, c)
        require(given.size == 2) { "Enter exactly two sides" }
        require(given.all { it > 0 }) { "Sides must be more than zero" }
        return when {
            c == null -> RightTriangle(a!!, b!!, sqrt(a * a + b * b))
            a == null -> { require(c > b!!) { "The hypotenuse must be the longest side" }; RightTriangle(sqrt(c * c - b * b), b, c) }
            else -> { require(c > a) { "The hypotenuse must be the longest side" }; RightTriangle(a, sqrt(c * c - a * a), c) }
        }
    }
}

// ================================================================ science & home

object Electrics {
    data class Ohm(val volts: Double, val amps: Double, val ohms: Double) { val watts get() = volts * amps }

    /** Give any two of voltage, current and resistance. */
    fun ohm(v: Double?, i: Double?, r: Double?): Ohm {
        val given = listOfNotNull(v, i, r)
        require(given.size == 2) { "Enter exactly two values" }
        require(given.all { it > 0 }) { "Values must be more than zero" }
        return when {
            v == null -> Ohm(i!! * r!!, i, r)
            i == null -> Ohm(v, v / r!!, r)
            else -> Ohm(v, i!!, v / i)
        }
    }
}

object HomeCalc {
    /** Download time in seconds: size in MB (decimal, 1 MB = 8 megabits) at a speed in megabits per second. */
    fun downloadSeconds(sizeMb: Double, speedMbps: Double): Double {
        require(sizeMb > 0) { "File size must be more than zero" }
        require(speedMbps > 0) { "Speed must be more than zero" }
        return sizeMb * 8 / speedMbps
    }

    data class Paint(val area: Double, val litres: Double)

    /**
     * Paint for a room's walls: perimeter × height, less doors and windows, times coats, divided by
     * the coverage per litre printed on the tin.
     */
    fun paint(lengthM: Double, widthM: Double, heightM: Double, openingsM2: Double, coats: Int, coverageM2PerL: Double): Paint {
        require(lengthM > 0 && widthM > 0 && heightM > 0) { "Enter the room's length, width and height" }
        require(openingsM2 >= 0) { "Doors and windows can't be negative" }
        require(coats in 1..5) { "Coats must be 1 to 5" }
        require(coverageM2PerL > 0) { "Coverage must be more than zero" }
        val area = 2 * (lengthM + widthM) * heightM - openingsM2
        require(area > 0) { "Doors and windows are bigger than the walls" }
        return Paint(area, area * coats / coverageM2PerL)
    }

    /** Whole tins needed (rounded up) for [litres] in tins of [tinLitres]. */
    fun tins(litres: Double, tinLitres: Double) = ceil(litres / tinLitres - 1e-9).toInt()
}
