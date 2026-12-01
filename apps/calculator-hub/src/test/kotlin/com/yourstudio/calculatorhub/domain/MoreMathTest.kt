package com.yourstudio.calculatorhub.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime

private fun bd(s: String) = BigDecimal(s)
private fun d(s: String) = LocalDate.parse(s)
private fun assertBd(expected: String, actual: BigDecimal) = assertEquals(0, bd(expected).compareTo(actual))

class AgeMathTest {
    @Test fun exactAge() {
        val r = AgeMath.age(d("1990-05-15"), d("2026-11-26"))
        assertEquals(36, r.years); assertEquals(6, r.months); assertEquals(11, r.days)
        assertEquals(d("2027-05-15"), r.nextBirthday); assertEquals(37, r.turningAge)
    }
    @Test fun birthdayToday() { val r = AgeMath.age(d("2000-11-26"), d("2026-11-26")); assertEquals(0L, r.daysToNextBirthday); assertEquals(26, r.years) }
    @Test fun leapDayBirthdayInNonLeapYear() = assertEquals(d("2027-02-28"), AgeMath.age(d("2004-02-29"), d("2026-11-26")).nextBirthday)
    @Test fun totalDays() = assertEquals(366L, AgeMath.age(d("2024-01-01"), d("2025-01-01")).totalDays)
    @Test fun futureDobRejected() { assertThrows(IllegalArgumentException::class.java) { AgeMath.age(d("2030-01-01"), d("2026-01-01")) } }
}

class DateMathTest {
    @Test fun differenceAndWorkingDays() {
        // Mon 2 Nov 2026 to Mon 9 Nov 2026: 7 days, 5 working days.
        val r = DateMath.difference(d("2026-11-02"), d("2026-11-09"), includeEnd = false)
        assertEquals(7L, r.days); assertEquals(5L, r.workingDays); assertEquals(2L, r.weekendDays)
    }
    @Test fun includeEnd() = assertEquals(8L, DateMath.difference(d("2026-11-02"), d("2026-11-09"), true).days)
    @Test fun reversedOrder() = assertEquals(7L, DateMath.difference(d("2026-11-09"), d("2026-11-02"), false).days)
    @Test fun workingDaysLargeRangeMatchesLoop() {
        val a = d("2020-01-01"); val b = d("2031-07-17")
        var loop = 0L; var x = a
        while (x.isBefore(b)) { if (x.dayOfWeek.value <= 5) loop++; x = x.plusDays(1) }
        assertEquals(loop, DateMath.workingDaysBetween(a, b))
    }
    @Test fun addWorkingDaysSkipsWeekend() {
        assertEquals(d("2026-11-30"), DateMath.addDays(d("2026-11-27"), 1, true)) // Fri + 1 working day = Mon
        assertEquals(d("2026-11-27"), DateMath.addDays(d("2026-11-30"), -1, true))
        assertEquals(d("2026-12-06"), DateMath.addDays(d("2026-11-26"), 10, false))
    }
}

class TimeMathTest {
    @Test fun elapsedOvernight() = assertEquals(8 * 3600L, TimeMath.elapsed(LocalTime.of(22, 0), LocalTime.of(6, 0)))
    @Test fun addToClockRollsOver() {
        val (t, days) = TimeMath.addToClock(LocalTime.of(23, 30), 90 * 60)
        assertEquals(LocalTime.of(1, 0), t); assertEquals(1L, days)
        val (t2, d2) = TimeMath.addToClock(LocalTime.of(0, 30), -3600)
        assertEquals(LocalTime.of(23, 30), t2); assertEquals(-1L, d2)
    }
    @Test fun format() { assertEquals("26 h 03 m 09 s", TimeMath.formatDuration(26 * 3600 + 3 * 60 + 9L)); assertEquals("−05 s", TimeMath.formatDuration(-5)) }
}

class UnitConverterTest {
    private fun conv(c: UnitCategory, v: String, from: String, to: String): BigDecimal {
        val u = UnitConverter.units.getValue(c)
        return UnitConverter.convert(c, bd(v), u.first { it.id == from }, u.first { it.id == to })
    }
    @Test fun length() { assertBd("1.609344", conv(UnitCategory.Length, "1", "mi", "km")); assertBd("12", conv(UnitCategory.Length, "1", "ft", "in")) }
    @Test fun weight() = assertBd("2.20462262184877580722973801345", conv(UnitCategory.Weight, "1", "kg", "lb").setScale(29, java.math.RoundingMode.HALF_EVEN))
    @Test fun temperature() {
        assertBd("212", conv(UnitCategory.Temperature, "100", "c", "f"))
        assertBd("-40", conv(UnitCategory.Temperature, "-40", "f", "c"))
        assertBd("273.15", conv(UnitCategory.Temperature, "0", "c", "k"))
        assertThrows(IllegalArgumentException::class.java) { conv(UnitCategory.Temperature, "-300", "c", "k") }
    }
    @Test fun dataBinaryVsDecimal() { assertBd("1024", conv(UnitCategory.Data, "1", "mib", "kib")); assertBd("1000", conv(UnitCategory.Data, "1", "mb", "kb")) }
    @Test fun speed() = assertBd("100", conv(UnitCategory.Speed, "27.7777777777777777777777777777778", "mps", "kmh").setScale(10, java.math.RoundingMode.HALF_EVEN))
    @Test fun everyCategoryRoundTrips() {
        UnitConverter.units.forEach { (c, units) -> units.forEach { a -> units.forEach { b ->
            val back = UnitConverter.convert(c, UnitConverter.convert(c, bd("123.45"), a, b), b, a)
            assertTrue("$c ${a.id}->${b.id}", (back - bd("123.45")).abs() < bd("1e-20"))
        } } }
    }
    @Test fun everyCategoryHasValidDefaults() = UnitCategory.entries.forEach { c ->
        val (f, t) = UnitConverter.defaults.getValue(c); val ids = UnitConverter.units.getValue(c).map { it.id }
        assertTrue(c.name, f in ids && t in ids && f != t)
    }
    @Test fun formatting() { assertEquals("1.609344", UnitConverter.format(bd("1.609344"))); assertEquals("1.602176634e-19", UnitConverter.format(bd("1.602176634e-19"))) }
}

class EverydayMathTest {
    @Test fun fuel() {
        val r = FuelMath.calculate(bd("300"), bd("15"), EfficiencyUnit.KmPerLitre, bd("100"), roundTrip = true)
        assertBd("600", r.distance); assertBd("40", r.litres); assertBd("4000", r.cost); assertBd("6.67", r.costPerKm)
        assertBd("30", FuelMath.calculate(bd("500"), bd("6"), EfficiencyUnit.LitresPer100Km, bd("0"), false).litres)
    }

    @Test fun bmi() {
        val r = BmiMath.calculate(bd("175"), bd("70"))
        assertBd("22.9", r.bmi); assertEquals(BmiCategory.Healthy, r.category)
        assertEquals(BmiCategory.Obese, BmiMath.calculate(bd("160"), bd("90")).category)
        assertEquals(BmiCategory.Underweight, BmiMath.calculate(bd("180"), bd("55")).category)
        assertTrue((BmiMath.feetInchesToCm(bd("5"), bd("9")) - bd("175.26")).abs() < bd("1e-10"))
        assertThrows(IllegalArgumentException::class.java) { BmiMath.calculate(bd("20"), bd("70")) }
    }

    @Test fun electricityTelescopic() {
        val slabs = listOf(TariffSlab(bd("100"), bd("3")), TariffSlab(bd("200"), bd("4.5")), TariffSlab(null, bd("6")))
        val r = ElectricityMath.calculate(bd("250"), slabs, bd("50"), bd("5"))
        // 100×3 + 100×4.5 + 50×6 = 1050; duty 5% = 52.50; total 1152.50
        assertBd("1050", r.energyCharge); assertBd("52.50", r.duty); assertBd("1152.50", r.total)
        assertEquals(3, r.slabCharges.size)
        assertBd("150", ElectricityMath.calculate(bd("50"), slabs, bd("0"), bd("0")).total)
        assertBd("0", ElectricityMath.calculate(bd("0"), slabs, bd("0"), bd("0")).total)
    }

    @Test fun electricityRejectsBadSlabs() {
        assertThrows(IllegalArgumentException::class.java) { ElectricityMath.validateSlabs(listOf(TariffSlab(bd("200"), bd("1")), TariffSlab(bd("100"), bd("2")))) }
        assertThrows(IllegalArgumentException::class.java) { ElectricityMath.validateSlabs(listOf(TariffSlab(null, bd("1")), TariffSlab(bd("100"), bd("2")))) }
    }

    @Test fun incomeTaxNewRegime() {
        assertBd("0", IncomeTaxNewRegime.tax(bd("1275000")))          // taxable 12L → rebate
        // taxable 12.1L: slab tax 61,500 capped by marginal relief to 10,000; +4% cess = 10,400
        assertBd("10400", IncomeTaxNewRegime.tax(bd("1285000")))
        // taxable 20L: 0+20k+40k+60k+80k = 2,00,000 → with cess 2,08,000
        assertBd("208000", IncomeTaxNewRegime.tax(bd("2075000")))
        // taxable 30L: 2,00,000 + 1,00,000 (25%) + 1,80,000 (30% on 6L) = 4,80,000 → 4,99,200
        assertBd("499200", IncomeTaxNewRegime.tax(bd("3075000")))
    }

    @Test fun salary() {
        val r = SalaryMath.calculate(SalaryInput(bd("40000"), bd("16000"), bd("24000"), pfEnabled = true, pfCapped = false,
            professionalTaxMonthly = bd("200"), otherDeductionsMonthly = bd("0"), taxMode = TaxMode.None))
        assertBd("80000", r.grossMonthly); assertBd("4800", r.pfMonthly); assertBd("75000", r.takeHomeMonthly)
        val capped = SalaryMath.calculate(SalaryInput(bd("40000"), bd("0"), bd("0"), true, true, bd("0"), bd("0"), TaxMode.Manual, bd("1000")))
        assertBd("1800", capped.pfMonthly); assertBd("37200", capped.takeHomeMonthly); assertBd("12000", capped.taxAnnual)
    }

    @Test fun currencyCrossRate() {
        // EUR base: USD 1.1, INR 99 → 1 USD = 90 INR
        assertBd("90", CurrencyMath.rate(bd("1.1"), bd("99")))
        assertBd("900", CurrencyMath.convert(bd("10"), bd("1.1"), bd("99")))
    }
}
