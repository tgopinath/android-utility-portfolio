package com.yourstudio.calculatorhub.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/** Reference values are the figures published by common Indian calculators (Groww, SBI, ClearTax) or worked by hand. */
class MoreCalculatorsTest {
    @Test fun sipMatchesPublishedExample() {
        // ₹5,000 a month, 12%, 10 years -> ₹11,61,695 (₹6,00,000 invested).
        val r = Investments.sip(5000.0, 12.0, 10.0)
        assertEquals(1_161_695.38, r.maturity, 0.01)
        assertEquals(600_000.0, r.invested, 0.0)
        assertEquals(2_323_390.76, Investments.sip(10000.0, 12.0, 10.0).maturity, 0.01)
        assertEquals(12_000.0, Investments.sip(1000.0, 0.0, 1.0).maturity, 1e-9)
    }

    @Test fun lumpsumAndInterest() {
        assertEquals(310_584.82, Investments.lumpsum(100_000.0, 12.0, 10.0).maturity, 0.01)
        assertEquals(150_000.0, Investments.simpleInterest(100_000.0, 10.0, 5.0).maturity, 1e-6)
        // 10,000 at 10% compounded yearly for 2 years = 12,100.
        assertEquals(12_100.0, Investments.fixedDeposit(10_000.0, 10.0, 24, 1).maturity, 1e-6)
    }

    @Test fun fixedDepositQuarterly() {
        // ₹1,00,000 at 7% for 5 years, quarterly -> ₹1,41,478.
        assertEquals(141_477.82, Investments.fixedDeposit(100_000.0, 7.0, 60, 4).maturity, 0.01)
        assertThrows(IllegalArgumentException::class.java) { Investments.fixedDeposit(100.0, 7.0, 12, 3) }
    }

    @Test fun recurringDepositQuarterlyCompounding() {
        // By hand: 100 a month for 3 months at 4%: 100(1.01)^1 + 100(1.01)^(2/3) + 100(1.01)^(1/3) = 301.998
        assertEquals(301.998, Investments.recurringDeposit(100.0, 4.0, 3).maturity, 0.001)
        // Closed form used by banks: M = R[(1+i)^n − 1] / (1 − (1+i)^(−1/3)), n quarters.
        val i = 6.5 / 400; val n = 20.0
        val closed = 5000 * (Math.pow(1 + i, n) - 1) / (1 - Math.pow(1 + i, -1.0 / 3))
        assertEquals(closed, Investments.recurringDeposit(5000.0, 6.5, 60).maturity, 0.01)
        assertEquals(300_000.0, Investments.recurringDeposit(5000.0, 6.5, 60).invested, 0.0)
    }

    @Test fun cagrInflationGratuity() {
        assertEquals(14.87, Investments.cagr(100.0, 200.0, 5.0), 0.005)
        val (future, worth) = Investments.inflation(100_000.0, 6.0, 10.0)
        assertEquals(179_084.77, future, 0.01)
        assertEquals(55_839.48, worth, 0.01)
        // ₹50,000 × 15/26 × 10 = ₹2,88,461.54; 9 years 7 months counts as 10.
        assertEquals(288_461.54, Investments.gratuity(50_000.0, 9, 7).first, 0.01)
        assertEquals(9, Investments.gratuity(50_000.0, 9, 6).second)
        assertEquals(Investments.GRATUITY_CAP, Investments.gratuity(500_000.0, 30, 0).first, 0.0)
    }

    @Test fun profitAndMargin() {
        val r = Business.profit(80.0, 100.0)
        assertEquals(20.0, r.profit, 1e-9)
        assertEquals(20.0, r.marginPercent, 1e-9)
        assertEquals(25.0, r.markupPercent, 1e-9)
        assertEquals(100.0, Business.priceForMargin(80.0, 20.0), 1e-9)
    }

    @Test fun bmrMifflinStJeor() {
        assertEquals(1648.75, Body.bmr(Sex.MALE, 70.0, 175.0, 30), 1e-9)
        assertEquals(1320.25, Body.bmr(Sex.FEMALE, 60.0, 165.0, 30), 1e-9)
    }

    @Test fun numberBasesAndRoman() {
        val v = NumberBases.parse("255", 10)
        assertEquals("FF", NumberBases.format(v, 16))
        assertEquals("11111111", NumberBases.format(v, 2))
        assertEquals("377", NumberBases.format(v, 8))
        assertEquals(BigInteger.valueOf(-26), NumberBases.parse("-1a", 16))
        assertThrows(IllegalArgumentException::class.java) { NumberBases.parse("102", 2) }
        assertEquals("MCMXCIV", RomanNumerals.toRoman(1994))
        assertEquals("MMMCMXCIX", RomanNumerals.toRoman(3999))
        assertEquals(2024, RomanNumerals.fromRoman("mmxxiv"))
        assertThrows(IllegalArgumentException::class.java) { RomanNumerals.fromRoman("IIII") }
        assertThrows(IllegalArgumentException::class.java) { RomanNumerals.toRoman(0) }
    }

    @Test fun statisticsAndDivisors() {
        val s = Statistics.of(Statistics.parse("2, 4 4\n4;5 5 7 9"))
        assertEquals(5.0, s.mean, 0.0)
        assertEquals(4.5, s.median, 0.0)
        assertEquals(listOf(4.0), s.modes)
        assertEquals(2.0, s.populationSd, 1e-12)
        assertEquals(2.138089935, s.sampleSd!!, 1e-9)
        assertNull(Statistics.of(listOf(3.0)).sampleSd)
        assertTrue(Statistics.of(listOf(1.0, 2.0)).modes.isEmpty())
        assertEquals(6L, Divisors.gcd(listOf(12L, 18L, 30L)))
        assertEquals(BigInteger.valueOf(180), Divisors.lcm(listOf(12L, 18L, 30L)))
    }

    @Test fun quadratic() {
        val r = Quadratic.solve(1.0, -3.0, 2.0).roots as QuadraticRoots.Real
        assertEquals(2.0, r.x1, 1e-12); assertEquals(1.0, r.x2, 1e-12)
        val c = Quadratic.solve(1.0, 0.0, 1.0).roots as QuadraticRoots.Complex
        assertEquals(0.0, c.re, 0.0); assertEquals(1.0, c.im, 1e-12)
        // Stable for large b: x² − 1e8 x + 1 has a root near 1e-8.
        val big = Quadratic.solve(1.0, -1e8, 1.0).roots as QuadraticRoots.Real
        assertEquals(1e-8, big.x2, 1e-20)
        assertThrows(IllegalArgumentException::class.java) { Quadratic.solve(0.0, 1.0, 1.0) }
    }

    @Test fun motionAndGrades() {
        assertEquals(60.0, Motion.solve(SdtSolve.SPEED, null, 120.0, 2.0), 0.0)
        assertEquals(150.0, Motion.solve(SdtSolve.DISTANCE, 60.0, null, 2.5), 0.0)
        assertEquals("2 h 30 min", Motion.hoursText(Motion.solve(SdtSolve.TIME, 60.0, 150.0, null)))
        assertEquals(85.5, Grades.cgpaToPercent(9.0), 1e-9)
        assertEquals(9.0, Grades.percentToCgpa(85.5), 1e-9)
    }
}
