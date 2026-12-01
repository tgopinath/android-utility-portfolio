package com.yourstudio.calculatorhub.domain

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

private val MC = MathContext(34, RoundingMode.HALF_EVEN)
private val HUNDRED = BigDecimal(100)
private fun BigDecimal.money() = setScale(2, RoundingMode.HALF_EVEN)

// ---------------------------------------------------------------- Fuel

enum class EfficiencyUnit(val label: String) { KmPerLitre("km/L"), LitresPer100Km("L/100 km") }

data class FuelResult(val distance: BigDecimal, val litres: BigDecimal, val cost: BigDecimal, val costPerKm: BigDecimal)

object FuelMath {
    fun calculate(distanceKm: BigDecimal, efficiency: BigDecimal, unit: EfficiencyUnit, pricePerLitre: BigDecimal, roundTrip: Boolean): FuelResult {
        require(distanceKm.signum() > 0) { "Distance must be more than zero" }
        require(efficiency.signum() > 0) { "Mileage must be more than zero" }
        require(pricePerLitre.signum() >= 0) { "Fuel price can't be negative" }
        val distance = if (roundTrip) distanceKm.multiply(BigDecimal(2)) else distanceKm
        val litres = when (unit) {
            EfficiencyUnit.KmPerLitre -> distance.divide(efficiency, MC)
            EfficiencyUnit.LitresPer100Km -> distance.multiply(efficiency, MC).divide(HUNDRED, MC)
        }
        val cost = litres.multiply(pricePerLitre, MC)
        return FuelResult(distance, litres.setScale(2, RoundingMode.HALF_EVEN), cost.money(), cost.divide(distance, MC).money())
    }
}

// ---------------------------------------------------------------- BMI

enum class BmiCategory(val label: String) { Underweight("Underweight"), Healthy("Healthy weight"), Overweight("Overweight"), Obese("Obesity") }

data class BmiResult(val bmi: BigDecimal, val category: BmiCategory, val healthyMinKg: BigDecimal, val healthyMaxKg: BigDecimal)

object BmiMath {
    const val CM_PER_INCH = 2.54
    const val KG_PER_LB = 0.45359237

    /** BMI = kg / m². Categories are the WHO adult cut-offs (18.5 / 25 / 30). */
    fun calculate(heightCm: BigDecimal, weightKg: BigDecimal): BmiResult {
        require(heightCm >= BigDecimal(50) && heightCm <= BigDecimal(272)) { "Height must be between 50 and 272 cm" }
        require(weightKg >= BigDecimal(2) && weightKg <= BigDecimal(635)) { "Weight must be between 2 and 635 kg" }
        val m = heightCm.divide(HUNDRED, MC)
        val m2 = m.multiply(m, MC)
        val bmi = weightKg.divide(m2, MC).setScale(1, RoundingMode.HALF_EVEN)
        val cat = when {
            bmi < BigDecimal("18.5") -> BmiCategory.Underweight
            bmi < BigDecimal("25.0") -> BmiCategory.Healthy
            bmi < BigDecimal("30.0") -> BmiCategory.Overweight
            else -> BmiCategory.Obese
        }
        return BmiResult(bmi, cat, BigDecimal("18.5").multiply(m2, MC).setScale(1, RoundingMode.HALF_EVEN), BigDecimal("24.9").multiply(m2, MC).setScale(1, RoundingMode.HALF_EVEN))
    }

    fun feetInchesToCm(feet: BigDecimal, inches: BigDecimal): BigDecimal =
        feet.multiply(BigDecimal(12)).add(inches).multiply(BigDecimal(CM_PER_INCH.toString()), MC)

    fun lbToKg(lb: BigDecimal): BigDecimal = lb.multiply(BigDecimal(KG_PER_LB.toString()), MC)
}

// ---------------------------------------------------------------- Electricity

/** A tariff slab: units above the previous slab up to [upTo] (null = no upper limit) cost [rate] per unit. */
data class TariffSlab(val upTo: BigDecimal?, val rate: BigDecimal)

data class SlabCharge(val fromUnits: BigDecimal, val toUnits: BigDecimal, val rate: BigDecimal, val amount: BigDecimal)

data class ElectricityResult(val slabCharges: List<SlabCharge>, val energyCharge: BigDecimal, val fixedCharge: BigDecimal, val duty: BigDecimal, val total: BigDecimal)

object ElectricityMath {
    /**
     * Telescopic billing: each slab's rate applies only to the units inside it.
     * Duty is a percentage of the energy charge. Real bills may add fuel surcharges,
     * subsidies or minimum charges that this estimate doesn't model.
     */
    fun calculate(units: BigDecimal, slabs: List<TariffSlab>, fixedCharge: BigDecimal, dutyPercent: BigDecimal): ElectricityResult {
        require(units.signum() >= 0) { "Units can't be negative" }
        require(slabs.isNotEmpty()) { "Add at least one slab" }
        validateSlabs(slabs)
        val charges = mutableListOf<SlabCharge>()
        var lower = BigDecimal.ZERO
        for (slab in slabs) {
            if (units <= lower) break
            val upper = slab.upTo?.min(units) ?: units
            val inSlab = upper.subtract(lower)
            charges += SlabCharge(lower, upper, slab.rate, inSlab.multiply(slab.rate, MC).money())
            lower = slab.upTo ?: break
        }
        val energy = charges.fold(BigDecimal.ZERO) { a, c -> a + c.amount }.money()
        val duty = energy.multiply(dutyPercent, MC).divide(HUNDRED, MC).money()
        return ElectricityResult(charges, energy, fixedCharge.money(), duty, energy.add(fixedCharge).add(duty).money())
    }

    fun validateSlabs(slabs: List<TariffSlab>) {
        var prev = BigDecimal.ZERO
        slabs.forEachIndexed { i, s ->
            require(s.rate.signum() >= 0) { "Slab ${i + 1}: rate can't be negative" }
            if (s.upTo == null) require(i == slabs.lastIndex) { "Only the last slab can be open-ended" }
            else { require(s.upTo > prev) { "Slab ${i + 1}: limit must be above ${prev.stripTrailingZeros().toPlainString()}" }; prev = s.upTo }
        }
    }
}

// ---------------------------------------------------------------- Salary

enum class TaxMode(val label: String) { None("No tax"), Manual("Enter TDS"), NewRegime("Estimate") }

data class SalaryInput(
    val basicMonthly: BigDecimal,
    val hraMonthly: BigDecimal,
    val otherAllowancesMonthly: BigDecimal,
    /** Employee PF at 12% of basic. */
    val pfEnabled: Boolean,
    /** Statutory wage ceiling: PF on at most ₹15,000 basic (₹1,800/month). */
    val pfCapped: Boolean,
    val professionalTaxMonthly: BigDecimal,
    val otherDeductionsMonthly: BigDecimal,
    val taxMode: TaxMode,
    val manualTdsMonthly: BigDecimal = BigDecimal.ZERO,
)

data class SalaryResult(
    val grossMonthly: BigDecimal, val grossAnnual: BigDecimal,
    val pfMonthly: BigDecimal, val professionalTaxMonthly: BigDecimal, val otherDeductionsMonthly: BigDecimal,
    val taxMonthly: BigDecimal, val taxAnnual: BigDecimal,
    val totalDeductionsMonthly: BigDecimal,
    val takeHomeMonthly: BigDecimal, val takeHomeAnnual: BigDecimal,
)

object SalaryMath {
    private val PF_RATE = BigDecimal("0.12")
    private val PF_WAGE_CEILING = BigDecimal(15_000)

    fun calculate(i: SalaryInput): SalaryResult {
        listOf(i.basicMonthly, i.hraMonthly, i.otherAllowancesMonthly, i.professionalTaxMonthly, i.otherDeductionsMonthly, i.manualTdsMonthly)
            .forEach { require(it.signum() >= 0) { "Amounts can't be negative" } }
        require(i.basicMonthly.signum() > 0) { "Basic salary must be more than zero" }
        val gross = i.basicMonthly + i.hraMonthly + i.otherAllowancesMonthly
        val pfBase = if (i.pfCapped) i.basicMonthly.min(PF_WAGE_CEILING) else i.basicMonthly
        val pf = if (i.pfEnabled) pfBase.multiply(PF_RATE, MC).setScale(0, RoundingMode.HALF_UP) else BigDecimal.ZERO
        val annualTax = when (i.taxMode) {
            TaxMode.None -> BigDecimal.ZERO
            TaxMode.Manual -> i.manualTdsMonthly.multiply(BigDecimal(12))
            // Simplification: HRA and other allowances are fully taxable under the new regime; employee PF isn't deductible there.
            TaxMode.NewRegime -> IncomeTaxNewRegime.tax(gross.multiply(BigDecimal(12)))
        }
        val taxMonthly = annualTax.divide(BigDecimal(12), MC).money()
        val deductions = pf + i.professionalTaxMonthly + i.otherDeductionsMonthly + taxMonthly
        val takeHome = gross - deductions
        return SalaryResult(
            gross.money(), gross.multiply(BigDecimal(12)).money(), pf.money(), i.professionalTaxMonthly.money(), i.otherDeductionsMonthly.money(),
            taxMonthly, annualTax.money(), deductions.money(), takeHome.money(), takeHome.multiply(BigDecimal(12)).money(),
        )
    }
}

/**
 * Income tax under India's new regime, slabs from Budget 2025 (FY 2025-26):
 * standard deduction ₹75,000; 0–4L nil, 4–8L 5%, 8–12L 10%, 12–16L 15%, 16–20L 20%,
 * 20–24L 25%, above 24L 30%; section 87A rebate makes tax nil up to ₹12L taxable income,
 * with marginal relief just above it; 4% health & education cess.
 * Surcharge (income above ₹50L) is not included. An estimate, not a tax assessment.
 */
object IncomeTaxNewRegime {
    const val LABEL = "New regime, FY 2025-26 slabs"
    val STANDARD_DEDUCTION = BigDecimal(75_000)
    private val REBATE_LIMIT = BigDecimal(1_200_000)
    private val SLABS = listOf(400_000 to 0, 800_000 to 5, 1_200_000 to 10, 1_600_000 to 15, 2_000_000 to 20, 2_400_000 to 25)

    fun taxableIncome(grossAnnual: BigDecimal): BigDecimal = (grossAnnual - STANDARD_DEDUCTION).max(BigDecimal.ZERO)

    fun tax(grossAnnual: BigDecimal): BigDecimal {
        val taxable = taxableIncome(grossAnnual)
        var tax = slabTax(taxable)
        if (taxable <= REBATE_LIMIT) tax = BigDecimal.ZERO
        else tax = tax.min(taxable - REBATE_LIMIT) // marginal relief
        return tax.multiply(BigDecimal("1.04"), MC).setScale(0, RoundingMode.HALF_UP)
    }

    internal fun slabTax(taxable: BigDecimal): BigDecimal {
        var tax = BigDecimal.ZERO
        var lower = BigDecimal.ZERO
        for ((limit, rate) in SLABS) {
            val upper = BigDecimal(limit)
            if (taxable > lower) tax += (taxable.min(upper) - lower).multiply(BigDecimal(rate)).divide(HUNDRED, MC)
            lower = upper
        }
        if (taxable > lower) tax += (taxable - lower).multiply(BigDecimal(30)).divide(HUNDRED, MC)
        return tax
    }
}

// ---------------------------------------------------------------- Currency

object CurrencyMath {
    /** Cross rate through the provider's base currency: amount × (to per base) / (from per base). */
    fun convert(amount: BigDecimal, fromPerBase: BigDecimal, toPerBase: BigDecimal): BigDecimal {
        require(fromPerBase.signum() > 0 && toPerBase.signum() > 0) { "Missing rate" }
        return amount.multiply(toPerBase, MC).divide(fromPerBase, MC)
    }

    fun rate(fromPerBase: BigDecimal, toPerBase: BigDecimal): BigDecimal = toPerBase.divide(fromPerBase, MC)
}
