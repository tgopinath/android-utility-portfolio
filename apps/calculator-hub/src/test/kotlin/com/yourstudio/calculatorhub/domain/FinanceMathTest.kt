package com.yourstudio.calculatorhub.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

private fun bd(s: String) = BigDecimal(s)

class EmiCalculatorTest {
    @Test fun standardLoan() {
        // ₹10,00,000 at 9% p.a. for 20 years: EMI ₹8,997.26 (standard reducing-balance formula).
        val r = EmiCalculator.calculate(bd("1000000"), bd("9"), 240)
        assertEquals(bd("8997.26"), r.emi)
        assertEquals(240, r.schedule.size)
        assertEquals(bd("0.00"), r.schedule.last().balance)
        // Principal parts add up to the loan exactly.
        assertEquals(bd("1000000.00"), r.schedule.fold(BigDecimal.ZERO) { a, x -> a + x.principal }.setScale(2))
        assertEquals(r.totalPayment.subtract(bd("1000000")), r.totalInterest)
    }

    @Test fun zeroInterest() {
        val r = EmiCalculator.calculate(bd("12000"), BigDecimal.ZERO, 12)
        assertEquals(bd("1000.00"), r.emi)
        assertEquals(bd("0.00"), r.totalInterest)
    }

    @Test fun oneMonth() {
        val r = EmiCalculator.calculate(bd("10000"), bd("12"), 1)
        assertEquals(bd("10100.00"), r.emi)
    }

    @Test fun rejectsInvalid() {
        assertThrows(IllegalArgumentException::class.java) { EmiCalculator.calculate(bd("0"), bd("9"), 12) }
        assertThrows(IllegalArgumentException::class.java) { EmiCalculator.calculate(bd("1000"), bd("-1"), 12) }
        assertThrows(IllegalArgumentException::class.java) { EmiCalculator.calculate(bd("1000"), bd("9"), 0) }
    }
}

class GstCalculatorTest {
    @Test fun addGstIntraState() {
        val r = GstCalculator.calculate(bd("1000"), bd("18"), GstMode.ADD, interState = false)
        assertEquals(bd("180.00"), r.gst)
        assertEquals(bd("1180.00"), r.total)
        assertEquals(bd("90.00"), r.cgst)
        assertEquals(bd("90.00"), r.sgst)
        assertEquals(bd("0.00"), r.igst)
    }

    @Test fun removeGst() {
        val r = GstCalculator.calculate(bd("1180"), bd("18"), GstMode.REMOVE, interState = true)
        assertEquals(bd("1000.00"), r.base)
        assertEquals(bd("180.00"), r.gst)
        assertEquals(bd("180.00"), r.igst)
    }

    @Test fun oddPaiseSplitStillAddsUp() {
        val r = GstCalculator.calculate(bd("10.01"), bd("5"), GstMode.ADD, interState = false)
        assertEquals(r.gst, r.cgst + r.sgst)
    }

    @Test fun zeroRate() = assertEquals(bd("500.00"), GstCalculator.calculate(bd("500"), BigDecimal.ZERO, GstMode.REMOVE, false).base)
}

class DiscountCalculatorTest {
    @Test fun percentPlusExtra() {
        // 2000 −20% = 1600, then −10% = 1440. Effective 28%, not 30%.
        val r = DiscountCalculator.calculate(bd("2000"), bd("20"), true, bd("10"))
        assertEquals(bd("1440.00"), r.finalPrice)
        assertEquals(bd("560.00"), r.savings)
        assertEquals(bd("28.00"), r.effectivePercent)
    }

    @Test fun flatAmount() = assertEquals(bd("750.00"), DiscountCalculator.calculate(bd("1000"), bd("250"), false).finalPrice)

    @Test fun rejectsTooLarge() {
        assertThrows(IllegalArgumentException::class.java) { DiscountCalculator.calculate(bd("100"), bd("150"), true) }
        assertThrows(IllegalArgumentException::class.java) { DiscountCalculator.calculate(bd("100"), bd("150"), false) }
    }
}

class PercentageMathTest {
    @Test fun basics() {
        assertEquals(0, bd("50").compareTo(PercentageMath.percentOf(bd("25"), bd("200"))))
        assertEquals(0, bd("25").compareTo(PercentageMath.whatPercent(bd("50"), bd("200"))))
        assertEquals(0, bd("50").compareTo(PercentageMath.change(bd("100"), bd("150"))))
        assertEquals(0, bd("-20").compareTo(PercentageMath.change(bd("100"), bd("80"))))
    }

    @Test fun difference() = assertTrue((PercentageMath.difference(bd("100"), bd("150")) - bd("40")).abs() < bd("1e-20"))

    @Test fun originalBeforeIncreaseAndDecrease() {
        assertEquals(0, bd("100").compareTo(PercentageMath.original(bd("118"), bd("18"))))
        assertEquals(0, bd("200").compareTo(PercentageMath.original(bd("150"), bd("-25"))))
    }

    @Test fun zeroGuards() {
        assertThrows(ArithmeticException::class.java) { PercentageMath.whatPercent(bd("5"), BigDecimal.ZERO) }
        assertThrows(ArithmeticException::class.java) { PercentageMath.change(BigDecimal.ZERO, bd("5")) }
        assertThrows(ArithmeticException::class.java) { PercentageMath.original(bd("5"), bd("-100")) }
    }

    @Test fun changeFromNegativeBase() = assertEquals(0, bd("50").compareTo(PercentageMath.change(bd("-100"), bd("-50"))))
}

class TipCalculatorTest {
    @Test fun split() {
        val r = TipCalculator.calculate(bd("1000"), bd("10"), 4, roundUp = false)
        assertEquals(bd("100.00"), r.tip)
        assertEquals(bd("275.00"), r.perPerson)
    }

    @Test fun roundUpRaisesTipToMatch() {
        val r = TipCalculator.calculate(bd("999"), bd("10"), 3, roundUp = true)
        // 1098.90 / 3 = 366.30 -> 367 each, total 1101, tip 102
        assertEquals(bd("367.00"), r.perPerson)
        assertEquals(bd("1101.00"), r.total)
        assertEquals(bd("102.00"), r.tip)
    }

    @Test fun rejectsZeroPeople() { assertThrows(IllegalArgumentException::class.java) { TipCalculator.calculate(bd("100"), bd("10"), 0, false) } }
}
