package com.yourstudio.calculatorhub.domain

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

private val MC = MathContext(34, RoundingMode.HALF_EVEN)
private val HUNDRED = BigDecimal(100)
private fun BigDecimal.money() = setScale(2, RoundingMode.HALF_EVEN)

data class EmiRow(val month: Int, val emi: BigDecimal, val principal: BigDecimal, val interest: BigDecimal, val balance: BigDecimal)

data class EmiResult(
    val emi: BigDecimal,
    val totalInterest: BigDecimal,
    val totalPayment: BigDecimal,
    val schedule: List<EmiRow>,
)

object EmiCalculator {
    /**
     * Reducing-balance EMI: E = P·i·(1+i)^n / ((1+i)^n − 1), i = annual rate / 12 / 100.
     * The EMI is rounded to paise; the last instalment absorbs the rounding so the loan
     * closes at exactly zero.
     */
    fun calculate(principal: BigDecimal, annualRatePercent: BigDecimal, months: Int): EmiResult {
        require(principal.signum() > 0) { "Loan amount must be more than zero" }
        require(months in 1..600) { "Tenure must be between 1 month and 50 years" }
        require(annualRatePercent.signum() >= 0 && annualRatePercent <= HUNDRED) { "Interest rate must be between 0 and 100%" }
        val i = annualRatePercent.divide(BigDecimal(1200), MC)
        val emi = if (i.signum() == 0) principal.divide(BigDecimal(months), MC) else {
            val pow = BigDecimal.ONE.add(i).pow(months, MC)
            principal.multiply(i, MC).multiply(pow, MC).divide(pow.subtract(BigDecimal.ONE), MC)
        }.money()

        val rows = ArrayList<EmiRow>(months)
        var balance = principal
        for (m in 1..months) {
            val interest = balance.multiply(i, MC).money()
            var principalPart = emi.subtract(interest)
            var pay = emi
            if (m == months || principalPart > balance) { principalPart = balance; pay = balance.add(interest) }
            balance = balance.subtract(principalPart)
            rows += EmiRow(m, pay, principalPart, interest, balance.max(BigDecimal.ZERO).money())
            if (balance.signum() <= 0) break
        }
        val totalPayment = rows.fold(BigDecimal.ZERO) { a, r -> a + r.emi }
        return EmiResult(emi, totalPayment.subtract(principal).money(), totalPayment.money(), rows)
    }
}

enum class GstMode { ADD, REMOVE }

data class GstResult(val base: BigDecimal, val gst: BigDecimal, val total: BigDecimal, val cgst: BigDecimal, val sgst: BigDecimal, val igst: BigDecimal)

object GstCalculator {
    /**
     * ADD: amount excludes GST. REMOVE: amount includes GST (base = amount × 100 / (100 + rate)).
     * Intra-state supply splits GST equally into CGST + SGST; inter-state is all IGST.
     */
    fun calculate(amount: BigDecimal, ratePercent: BigDecimal, mode: GstMode, interState: Boolean): GstResult {
        require(amount.signum() >= 0) { "Amount can't be negative" }
        require(ratePercent.signum() >= 0 && ratePercent <= HUNDRED) { "GST rate must be between 0 and 100%" }
        val base: BigDecimal
        val gst: BigDecimal
        when (mode) {
            GstMode.ADD -> { base = amount.money(); gst = amount.multiply(ratePercent, MC).divide(HUNDRED, MC).money() }
            GstMode.REMOVE -> { base = amount.multiply(HUNDRED, MC).divide(HUNDRED.add(ratePercent), MC).money(); gst = amount.money().subtract(base) }
        }
        val half = gst.divide(BigDecimal(2), MC).money()
        return if (interState) GstResult(base, gst, base + gst, BigDecimal.ZERO.money(), BigDecimal.ZERO.money(), gst)
        // CGST gets the extra paisa when GST is an odd number of paise, so the halves always add up.
        else GstResult(base, gst, base + gst, gst.subtract(half), half, BigDecimal.ZERO.money())
    }
}

data class DiscountResult(val finalPrice: BigDecimal, val savings: BigDecimal, val effectivePercent: BigDecimal, val afterFirst: BigDecimal)

object DiscountCalculator {
    /** Discount as a percent or a flat amount, then an optional extra percent on the reduced price. */
    fun calculate(price: BigDecimal, discount: BigDecimal, discountIsPercent: Boolean, extraPercent: BigDecimal = BigDecimal.ZERO): DiscountResult {
        require(price.signum() > 0) { "Price must be more than zero" }
        require(discount.signum() >= 0 && extraPercent.signum() >= 0) { "Discounts can't be negative" }
        val first = if (discountIsPercent) {
            require(discount <= HUNDRED) { "Discount can't be more than 100%" }
            price.multiply(discount, MC).divide(HUNDRED, MC)
        } else {
            require(discount <= price) { "Discount can't be more than the price" }
            discount
        }
        require(extraPercent <= HUNDRED) { "Extra discount can't be more than 100%" }
        val afterFirst = price.subtract(first)
        val final = afterFirst.subtract(afterFirst.multiply(extraPercent, MC).divide(HUNDRED, MC))
        val savings = price.subtract(final)
        return DiscountResult(final.money(), savings.money(), savings.multiply(HUNDRED, MC).divide(price, MC).setScale(2, RoundingMode.HALF_EVEN), afterFirst.money())
    }
}

object PercentageMath {
    /** x% of y */
    fun percentOf(x: BigDecimal, y: BigDecimal): BigDecimal = x.multiply(y, MC).divide(HUNDRED, MC)

    /** x is what percent of y */
    fun whatPercent(x: BigDecimal, y: BigDecimal): BigDecimal {
        if (y.signum() == 0) throw ArithmeticException("Can't compare with zero")
        return x.multiply(HUNDRED, MC).divide(y, MC)
    }

    /** Percent change from old to new (positive = increase). */
    fun change(old: BigDecimal, new: BigDecimal): BigDecimal {
        if (old.signum() == 0) throw ArithmeticException("Starting value can't be zero")
        return new.subtract(old).multiply(HUNDRED, MC).divide(old.abs(), MC)
    }

    /** Symmetric percentage difference: |a − b| / ((a + b) / 2). */
    fun difference(a: BigDecimal, b: BigDecimal): BigDecimal {
        val mean = a.add(b).divide(BigDecimal(2), MC)
        if (mean.signum() == 0) throw ArithmeticException("Average of the values can't be zero")
        return a.subtract(b).abs().multiply(HUNDRED, MC).divide(mean.abs(), MC)
    }

    /** Original value before a percent increase (positive) or decrease (negative) produced [result]. */
    fun original(result: BigDecimal, changePercent: BigDecimal): BigDecimal {
        val factor = HUNDRED.add(changePercent)
        if (factor.signum() == 0) throw ArithmeticException("A 100% decrease has no original value")
        return result.multiply(HUNDRED, MC).divide(factor, MC)
    }

    fun applyChange(value: BigDecimal, changePercent: BigDecimal): BigDecimal = value.add(percentOf(changePercent, value))
}

data class TipResult(val tip: BigDecimal, val total: BigDecimal, val perPerson: BigDecimal, val roundedUp: Boolean)

object TipCalculator {
    /** With [roundUp], each person's share is rounded up to the next whole rupee and the tip grows to match. */
    fun calculate(bill: BigDecimal, tipPercent: BigDecimal, people: Int, roundUp: Boolean): TipResult {
        require(bill.signum() > 0) { "Bill must be more than zero" }
        require(tipPercent.signum() >= 0 && tipPercent <= HUNDRED) { "Tip must be between 0 and 100%" }
        require(people in 1..1000) { "People must be between 1 and 1000" }
        val tip = bill.multiply(tipPercent, MC).divide(HUNDRED, MC)
        val total = bill.add(tip)
        var each = total.divide(BigDecimal(people), MC)
        if (roundUp) {
            each = each.setScale(0, RoundingMode.CEILING)
            val newTotal = each.multiply(BigDecimal(people))
            return TipResult(newTotal.subtract(bill).money(), newTotal.money(), each.money(), true)
        }
        return TipResult(tip.money(), total.money(), each.money(), false)
    }
}
