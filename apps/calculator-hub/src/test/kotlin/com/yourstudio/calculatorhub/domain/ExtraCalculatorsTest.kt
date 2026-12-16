package com.yourstudio.calculatorhub.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/** Worked examples for the 18 calculators added to pass 50 tools. */
class ExtraCalculatorsTest {
    @Test fun ppfMatchesPublishedFigure() {
        // ₹1.5 lakh a year at 7.1% for 15 years -> ₹40,68,209 (the figure on most PPF calculators).
        val r = MoreInvestments.ppf(150_000.0, 7.1, 15)
        assertEquals(4_068_209.22, r.maturity, 0.01)
        assertEquals(2_250_000.0, r.invested, 0.0)
        assertThrows(IllegalArgumentException::class.java) { MoreInvestments.ppf(200_000.0, 7.1, 15) }
        assertThrows(IllegalArgumentException::class.java) { MoreInvestments.ppf(1000.0, 7.1, 10) }
    }

    @Test fun swpMatchesClosedForm() {
        // ₹10 lakh, ₹10,000 a month, 12%, 5 years: P(1+i)^n − W((1+i)^n − 1)/i (1+i) = ₹9,91,833.03.
        val r = MoreInvestments.swp(1_000_000.0, 10_000.0, 12.0, 5.0)
        assertEquals(991_833.03, r.finalBalance, 0.01)
        assertEquals(600_000.0, r.withdrawn, 1e-6)
        assertFalse(r.ranOut)
        // ₹1 lakh at 0% with ₹30,000 a month lasts 3 full months, then ₹10,000 is left to take.
        val out = MoreInvestments.swp(100_000.0, 30_000.0, 0.0, 1.0)
        assertTrue(out.ranOut); assertEquals(3, out.monthsLasted); assertEquals(100_000.0, out.withdrawn, 1e-9)
    }

    @Test fun stepUpSip() {
        // No step-up is a plain SIP.
        assertEquals(Investments.sip(5000.0, 12.0, 10.0).maturity, MoreInvestments.stepUpSip(5000.0, 0.0, 12.0, 10).maturity, 1e-6)
        // ₹5,000 rising 10% after a year, 12%, 2 years: worked month by month = ₹1,42,620.66; ₹1,26,000 invested.
        val r = MoreInvestments.stepUpSip(5000.0, 10.0, 12.0, 2)
        assertEquals(142_620.66, r.maturity, 0.01)
        assertEquals(126_000.0, r.invested, 1e-6)
    }

    @Test fun loanForEmiIsInverseOfEmi() {
        assertEquals(470_653.69, MoreInvestments.loanForEmi(10_000.0, 10.0, 60), 0.01)
        // Round trip with the EMI formula: EMI = P i (1+i)^n / ((1+i)^n − 1).
        val p = MoreInvestments.loanForEmi(25_000.0, 8.5, 240); val i = 8.5 / 1200
        assertEquals(25_000.0, p * i * Math.pow(1 + i, 240.0) / (Math.pow(1 + i, 240.0) - 1), 1e-6)
        assertEquals(12_000.0, MoreInvestments.loanForEmi(1000.0, 0.0, 12), 1e-9)
    }

    @Test fun breakEvenAndUnitPrice() {
        val b = MoreInvestments.breakEven(50_000.0, 100.0, 60.0)
        assertEquals(1250.0, b.units, 1e-9); assertEquals(125_000.0, b.revenue, 1e-9)
        assertThrows(IllegalArgumentException::class.java) { MoreInvestments.breakEven(1.0, 50.0, 60.0) }
        val u = MoreInvestments.unitPrice(120.0, 500.0, 220.0, 1000.0)
        assertEquals(2, u.cheaper); assertEquals(0.24, u.perUnitA, 1e-12); assertEquals(0.22, u.perUnitB, 1e-12)
        assertEquals(9.0909, u.savingPercent, 1e-4)
    }

    @Test fun navyBodyFat() {
        // log10 by hand: male 180 cm, neck 40, waist 90 -> 18.37%; female 165, neck 34, waist 75, hip 100 -> 28.94%.
        assertEquals(18.367, Fitness.bodyFatNavy(Sex.MALE, 180.0, 40.0, 90.0), 0.001)
        assertEquals(28.936, Fitness.bodyFatNavy(Sex.FEMALE, 165.0, 34.0, 75.0, 100.0), 0.001)
        assertEquals("Fitness", Fitness.bodyFatCategory(Sex.MALE, 15.0))
        assertEquals("Average", Fitness.bodyFatCategory(Sex.FEMALE, 28.9))
    }

    @Test fun idealWeight() {
        // 6 ft (182.88 cm) man: Devine 50 + 2.3×12 = 77.6 kg; Robinson 52 + 1.9×12 = 74.8 kg.
        val w = Fitness.idealWeight(Sex.MALE, 182.88)
        assertEquals(77.6, w.devine, 1e-6); assertEquals(74.8, w.robinson, 1e-6)
        assertEquals(18.5 * 1.8288 * 1.8288, w.bmiLow, 1e-9)
        assertEquals(45.5, Fitness.idealWeight(Sex.FEMALE, 152.4).devine, 1e-6)
    }

    @Test fun pace() {
        // 10 km in 50:00 -> 5:00 per km, 12 km/h, 8:03 per mile.
        val p = Fitness.pace(10.0, 3000.0)
        assertEquals("5:00", Fitness.clock(p.secondsPerKm)); assertEquals(12.0, p.kmh, 1e-9); assertEquals("8:03", Fitness.clock(p.secondsPerMile))
        assertEquals("1:01:01", Fitness.clock(3661.0))
    }

    @Test fun fractions() {
        val half = Fraction.parse("1/2"); val third = Fraction.parse("1/3")
        assertEquals("5/6", (half + third).toString())
        assertEquals("1/6", (half - third).toString())
        assertEquals("1/6", (half * third).toString())
        assertEquals("3/2", (half / third).toString())
        assertEquals("1 1/2", (half / third).mixed())
        assertEquals("7/2", Fraction.parse("3 1/2").toString())
        assertEquals("-7/2", Fraction.parse("-3 1/2").toString())
        assertEquals("−1 1/4", Fraction.parse("-10/8").mixed())
        assertEquals("2", Fraction.parse("4/2").toString())
        assertThrows(IllegalArgumentException::class.java) { Fraction.parse("1/0") }
        assertThrows(IllegalArgumentException::class.java) { half / Fraction.parse("0") }
        assertThrows(IllegalArgumentException::class.java) { Fraction.parse("abc") }
    }

    @Test fun ratios() {
        assertEquals(10.0, Ratios.solve(2.0, 4.0, 5.0), 1e-12)
        assertEquals(3L to 4L, Ratios.simplify(15.0, 20.0))
        assertEquals(3L to 5L, Ratios.simplify(1.5, 2.5))
    }

    @Test fun primes() {
        assertTrue(Primes.isPrime(97)); assertFalse(Primes.isPrime(91))
        assertEquals("2^2 × 3^2 × 5", Primes.format(Primes.factorise(180)))
        assertEquals(18L, Primes.divisorCount(Primes.factorise(180)))
        assertTrue(Primes.isPrime(999_999_999_989L))
        assertEquals("2^12 × 5^12", Primes.format(Primes.factorise(1_000_000_000_000L)))
        assertThrows(IllegalArgumentException::class.java) { Primes.factorise(1) }
    }

    @Test fun areas() {
        assertEquals(12.0, Geometry.area(Shape2D.RECTANGLE, 3.0, 4.0).main, 1e-12)
        assertEquals(14.0, Geometry.area(Shape2D.RECTANGLE, 3.0, 4.0).other!!, 1e-12)
        assertEquals(PI * 4, Geometry.area(Shape2D.CIRCLE, 2.0).main, 1e-12)
        assertEquals(6.0, Geometry.area(Shape2D.TRIANGLE, 3.0, 4.0, 5.0).main, 1e-12) // Heron, 3-4-5
        assertEquals(15.0, Geometry.area(Shape2D.TRAPEZIUM, 4.0, 6.0, 3.0).main, 1e-12)
        // A circle is an ellipse with equal axes: perimeter must be exactly 2πr.
        assertEquals(2 * PI * 3, Geometry.area(Shape2D.ELLIPSE, 3.0, 3.0).other!!, 1e-9)
        assertThrows(IllegalArgumentException::class.java) { Geometry.area(Shape2D.TRIANGLE, 1.0, 2.0, 5.0) }
    }

    @Test fun volumes() {
        assertEquals(24.0, Geometry.volume(Shape3D.CUBOID, 2.0, 3.0, 4.0).main, 1e-12)
        assertEquals(52.0, Geometry.volume(Shape3D.CUBOID, 2.0, 3.0, 4.0).other!!, 1e-12)
        assertEquals(4.0 / 3 * PI * 27, Geometry.volume(Shape3D.SPHERE, 3.0).main, 1e-9)
        assertEquals(PI * 4 * 5, Geometry.volume(Shape3D.CYLINDER, 2.0, 5.0).main, 1e-9)
        // Cone r=3, h=4: slant 5, V = 12π, surface = π·3·(3+5) = 24π.
        assertEquals(12 * PI, Geometry.volume(Shape3D.CONE, 3.0, 4.0).main, 1e-9)
        assertEquals(24 * PI, Geometry.volume(Shape3D.CONE, 3.0, 4.0).other!!, 1e-9)
    }

    @Test fun rightTriangle() {
        assertEquals(5.0, Geometry.rightTriangle(3.0, 4.0, null).c, 1e-12)
        assertEquals(4.0, Geometry.rightTriangle(3.0, null, 5.0).b, 1e-12)
        val t = Geometry.rightTriangle(1.0, 1.0, null)
        assertEquals(45.0, t.angleA, 1e-9); assertEquals(0.5, t.area, 1e-12)
        assertThrows(IllegalArgumentException::class.java) { Geometry.rightTriangle(5.0, null, 3.0) }
        assertThrows(IllegalArgumentException::class.java) { Geometry.rightTriangle(3.0, 4.0, 5.0) }
    }

    @Test fun ohmsLaw() {
        assertEquals(12.0, Electrics.ohm(null, 2.0, 6.0).volts, 1e-12)
        assertEquals(0.5, Electrics.ohm(230.0, null, 460.0).amps, 1e-12)
        val o = Electrics.ohm(9.0, 3.0, null)
        assertEquals(3.0, o.ohms, 1e-12); assertEquals(27.0, o.watts, 1e-12)
    }

    @Test fun homeCalcs() {
        // 1 GB at 100 Mbps = 8000 Mb / 100 = 80 s.
        assertEquals(80.0, HomeCalc.downloadSeconds(1000.0, 100.0), 1e-12)
        // 4 × 3 m room, 3 m walls: 42 m² of wall, less 4 m² = 38 m²; 2 coats at 10 m²/L = 7.6 L -> two 4 L tins.
        val p = HomeCalc.paint(4.0, 3.0, 3.0, 4.0, 2, 10.0)
        assertEquals(38.0, p.area, 1e-12); assertEquals(7.6, p.litres, 1e-12)
        assertEquals(2, HomeCalc.tins(7.6, 4.0)); assertEquals(2, HomeCalc.tins(8.0, 4.0))
    }
}
