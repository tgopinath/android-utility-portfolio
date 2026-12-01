package com.yourstudio.calculatorhub.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yourstudio.calculatorhub.domain.BmiCategory
import com.yourstudio.calculatorhub.domain.BmiMath
import com.yourstudio.calculatorhub.domain.EfficiencyUnit
import com.yourstudio.calculatorhub.domain.ElectricityMath
import com.yourstudio.calculatorhub.domain.FuelMath
import com.yourstudio.calculatorhub.domain.IncomeTaxNewRegime
import com.yourstudio.calculatorhub.domain.SalaryInput
import com.yourstudio.calculatorhub.domain.SalaryMath
import com.yourstudio.calculatorhub.domain.TariffSlab
import com.yourstudio.calculatorhub.domain.TaxMode
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.format.NumberFormats
import com.yourstudio.shared.core.validation.Validate
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.FormActions
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.InputField
import com.yourstudio.shared.designsystem.component.ListRow
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.ResultCard
import com.yourstudio.shared.designsystem.component.ResultLine
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.ToolBody
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DateFormat
import java.util.Date

private fun rs(v: BigDecimal) = NumberFormats.rupees(v)
private fun dec(v: BigDecimal, digits: Int = 2) = NumberFormats.indian(v.setScale(digits, RoundingMode.HALF_EVEN), digits)
private fun String.bd(): BigDecimal = NumberFormats.parse(this) ?: BigDecimal.ZERO

// ---------------------------------------------------------------- Fuel

@Composable
internal fun FuelScreen(host: ToolHost) {
    val p = host.restoredPayload.readPayload()
    var distance by rememberSaveable { mutableStateOf(p.str("distance")) }
    var mileage by rememberSaveable { mutableStateOf(p.str("mileage")) }
    var unit by rememberSaveable { mutableStateOf(EfficiencyUnit.valueOf(p.str("unit", EfficiencyUnit.KmPerLitre.name))) }
    var price by rememberSaveable { mutableStateOf(p.str("price")) }
    var roundTrip by rememberSaveable { mutableStateOf(p.bool("round")) }
    var submitted by rememberSaveable { mutableStateOf(p != null) }

    val vD = Validate.positive(distance, "distance", BigDecimal(1_000_000))
    val vM = Validate.positive(mileage, "mileage", BigDecimal(1000))
    val vP = Validate.nonNegative(price, "fuel price", BigDecimal(10_000))
    val r = if (submitted && vD.isValid && vM.isValid && vP.isValid) FuelMath.calculate(vD.value!!, vM.value!!, unit, vP.value!!, roundTrip) else null

    ToolBody(host.tool.description) {
        NumberInput(distance, { distance = it }, "Distance (one way)", suffix = "km", error = vD.error.takeIf { submitted })
        SegmentedPicker(EfficiencyUnit.entries, unit, { it.label }, { unit = it })
        NumberInput(mileage, { mileage = it }, if (unit == EfficiencyUnit.KmPerLitre) "Mileage" else "Fuel use", suffix = unit.label, error = vM.error.takeIf { submitted })
        NumberInput(price, { price = it }, "Fuel price per litre", prefix = "₹ ", error = vP.error.takeIf { submitted }, imeAction = ImeAction.Done, onImeAction = { submitted = true })
        ToggleLine("Round trip (there and back)", roundTrip) { roundTrip = it }
        FormActions(onPrimary = { submitted = true }, onReset = { distance = ""; mileage = ""; price = ""; roundTrip = false; submitted = false })
        if (r != null) {
            val lines = listOf(
                ResultLine("Journey cost", rs(r.cost), true),
                ResultLine("Fuel needed", "${dec(r.litres)} L"),
                ResultLine("Total distance", "${dec(r.distance, 1)} km"),
                ResultLine("Cost per km", rs(r.costPerKm)),
            )
            ResultCard(lines, onCopy = { host.copy("Fuel", lines.text("Fuel cost")) }, onShare = { host.share(lines.text("Fuel cost")) },
                note = "Real mileage changes with traffic, load and driving style.")
            SaveRow { host.saveToHistory("${dec(r.distance, 0)} km → ${rs(r.cost)} (${dec(r.litres)} L)", "Fuel", payloadOf("distance" to distance, "mileage" to mileage, "unit" to unit.name, "price" to price, "round" to roundTrip)) }
        }
    }
}

// ---------------------------------------------------------------- Electricity

private data class SlabRow(val upTo: String, val rate: String)
private val SlabRowsSaver = listSaver<MutableList<SlabRow>, String>(
    save = { rows -> rows.flatMap { listOf(it.upTo, it.rate) } },
    restore = { flat -> mutableStateListOf<SlabRow>().apply { flat.chunked(2).forEach { add(SlabRow(it[0], it[1])) } } },
)

/** Starting point only; users edit it to match their own bill. Not any board's official tariff. */
private val ExampleSlabs = listOf(SlabRow("100", "3"), SlabRow("200", "4.5"), SlabRow("", "6"))

@Composable
internal fun ElectricityScreen(host: ToolHost, vm: ToolsViewModel = hiltViewModel()) {
    val profiles by vm.tariffs.collectAsStateWithLifecycle()
    val p = host.restoredPayload.readPayload()
    var units by rememberSaveable { mutableStateOf(p.str("units")) }
    val slabs = rememberSaveable(saver = SlabRowsSaver) {
        mutableStateListOf<SlabRow>().apply {
            val saved = p.str("slabs")
            if (saved.isNotEmpty()) saved.split(";").forEach { val (u, r) = it.split(":"); add(SlabRow(if (u == "-") "" else u, r)) } else addAll(ExampleSlabs)
        }
    }
    var fixed by rememberSaveable { mutableStateOf(p.str("fixed", "0")) }
    var duty by rememberSaveable { mutableStateOf(p.str("duty", "0")) }
    var profileName by rememberSaveable { mutableStateOf(p.str("name")) }
    var submitted by rememberSaveable { mutableStateOf(p != null) }
    var toDelete by rememberSaveable { mutableStateOf<Long?>(null) }

    val vUnits = Validate.nonNegative(units, "units consumed", BigDecimal(1_000_000))
    val vFixed = Validate.nonNegative(fixed, "fixed charge")
    val vDuty = Validate.nonNegative(duty, "duty", BigDecimal(100))
    val parsedSlabs: Result<List<TariffSlab>> = runCatching {
        slabs.mapIndexed { i, s ->
            val rate = NumberFormats.parse(s.rate) ?: error("Slab ${i + 1}: enter a rate")
            val upTo = if (i == slabs.lastIndex && s.upTo.isBlank()) null else NumberFormats.parse(s.upTo) ?: error("Slab ${i + 1}: enter the upper unit limit")
            TariffSlab(upTo, rate)
        }.also { ElectricityMath.validateSlabs(it); require(it.last().upTo == null) { "Leave the last slab's limit empty so it covers all higher units" } }
    }
    val r = if (submitted && vUnits.isValid && vFixed.isValid && vDuty.isValid && parsedSlabs.isSuccess)
        ElectricityMath.calculate(vUnits.value!!, parsedSlabs.getOrThrow(), vFixed.value!!, vDuty.value!!) else null

    ToolBody(host.tool.description) {
        InfoBanner("Enter the slab rates printed on your bill or your electricity board's tariff order. The example slabs are not any board's real tariff.", tone = BannerTone.Warning)
        if (profiles.isNotEmpty()) {
            Text("Saved tariffs", style = MaterialTheme.typography.titleSmall)
            PortfolioCard(Modifier.fillMaxWidth()) {
                profiles.forEach { t ->
                    ListRow(t.name, subtitle = "${t.slabs.size} slabs · fixed ${rs(t.fixedCharge)}", onClick = {
                        slabs.clear(); t.slabs.forEach { slabs.add(SlabRow(it.upTo?.stripTrailingZeros()?.toPlainString() ?: "", it.rate.stripTrailingZeros().toPlainString())) }
                        fixed = t.fixedCharge.stripTrailingZeros().toPlainString(); duty = t.dutyPercent.stripTrailingZeros().toPlainString(); profileName = t.name
                    }, trailing = { IconButton(onClick = { toDelete = t.id }) { Icon(Icons.Outlined.DeleteOutline, "Delete ${t.name}") } })
                }
            }
        }
        NumberInput(units, { units = it }, "Units consumed", suffix = "kWh", error = vUnits.error.takeIf { submitted })
        Text("Tariff slabs", style = MaterialTheme.typography.titleSmall)
        slabs.forEachIndexed { i, s ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberInput(s.upTo, { slabs[i] = s.copy(upTo = it) }, if (i == slabs.lastIndex) "Up to (blank = above)" else "Up to units", Modifier.weight(1f), allowDecimal = false)
                NumberInput(s.rate, { slabs[i] = s.copy(rate = it) }, "₹ per unit", Modifier.weight(1f))
                IconButton(onClick = { if (slabs.size > 1) slabs.removeAt(i) }, enabled = slabs.size > 1) { Icon(Icons.Outlined.Close, "Remove slab ${i + 1}") }
            }
        }
        SecondaryButton("Add slab", { slabs.add(SlabRow("", "")) }, icon = Icons.Outlined.Add)
        if (submitted) parsedSlabs.exceptionOrNull()?.let { InfoBanner(it.message ?: "Check the slabs", tone = BannerTone.Error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberInput(fixed, { fixed = it }, "Fixed charge", Modifier.weight(1f), prefix = "₹ ", error = vFixed.error.takeIf { submitted })
            NumberInput(duty, { duty = it }, "Duty / tax", Modifier.weight(1f), suffix = "%", error = vDuty.error.takeIf { submitted })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            InputField(profileName, { profileName = it }, "Tariff name (to save it)", Modifier.weight(1f))
            IconButton(onClick = {
                when {
                    profileName.isBlank() -> host.toast("Enter a name for this tariff")
                    parsedSlabs.isFailure -> host.toast(parsedSlabs.exceptionOrNull()?.message ?: "Check the slabs")
                    else -> { vm.saveTariff(profileName, parsedSlabs.getOrThrow(), fixed.bd(), duty.bd()); host.toast("Tariff saved") }
                }
            }) { Icon(Icons.Outlined.Save, "Save tariff") }
        }
        FormActions(onPrimary = { submitted = true }, onReset = { units = ""; slabs.clear(); slabs.addAll(ExampleSlabs); fixed = "0"; duty = "0"; profileName = ""; submitted = false })
        if (r != null) {
            val lines = buildList {
                add(ResultLine("Estimated bill", rs(r.total), true))
                r.slabCharges.forEach { add(ResultLine("${dec(it.fromUnits, 0)}–${dec(it.toUnits, 0)} units @ ₹${it.rate.stripTrailingZeros().toPlainString()}", rs(it.amount))) }
                add(ResultLine("Energy charge", rs(r.energyCharge)))
                add(ResultLine("Fixed charge", rs(r.fixedCharge)))
                if (r.duty.signum() > 0) add(ResultLine("Duty", rs(r.duty)))
            }
            ResultCard(lines, onCopy = { host.copy("Electricity", lines.text("Electricity bill estimate")) }, onShare = { host.share(lines.text("Electricity bill estimate")) },
                note = "Estimate only — not an official bill. Your board may add fuel adjustment charges, subsidies or minimum charges.")
            SaveRow {
                host.saveToHistory("${units} units → ${rs(r.total)}" + (profileName.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""), "Electricity",
                    payloadOf("units" to units, "slabs" to slabs.joinToString(";") { (it.upTo.ifBlank { "-" }) + ":" + it.rate }, "fixed" to fixed, "duty" to duty, "name" to profileName))
            }
        }
    }
    toDelete?.let { id -> ConfirmationDialog("Delete tariff?", "This removes the saved tariff from this phone.", "Delete", { vm.deleteTariff(id) }, { toDelete = null }, destructive = true) }
}

// ---------------------------------------------------------------- BMI

@Composable
internal fun BmiScreen(host: ToolHost, vm: ToolsViewModel = hiltViewModel()) {
    val records by vm.bmiRecords.collectAsStateWithLifecycle()
    val p = host.restoredPayload.readPayload()
    var metric by rememberSaveable { mutableStateOf(p.bool("metric", true)) }
    var cm by rememberSaveable { mutableStateOf(p.str("cm")) }
    var ft by rememberSaveable { mutableStateOf(p.str("ft")) }
    var inch by rememberSaveable { mutableStateOf(p.str("in")) }
    var weight by rememberSaveable { mutableStateOf(p.str("w")) }
    var submitted by rememberSaveable { mutableStateOf(p != null) }
    var savedNotice by rememberSaveable { mutableStateOf(false) }
    var toDelete by rememberSaveable { mutableStateOf<Long?>(null) }

    val heightCm: BigDecimal? = if (metric) NumberFormats.parse(cm) else NumberFormats.parse(ft)?.let { BmiMath.feetInchesToCm(it, NumberFormats.parse(inch) ?: BigDecimal.ZERO) }
    val weightKg: BigDecimal? = NumberFormats.parse(weight)?.let { if (metric) it else BmiMath.lbToKg(it) }
    val result = if (submitted && heightCm != null && weightKg != null) runCatching { BmiMath.calculate(heightCm, weightKg) } else null

    ToolBody(host.tool.description) {
        SegmentedPicker(listOf(true, false), metric, { if (it) "Metric (cm, kg)" else "Imperial (ft, lb)" }, { metric = it })
        if (metric) NumberInput(cm, { cm = it }, "Height", suffix = "cm", error = if (submitted && heightCm == null) "Enter height" else null)
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberInput(ft, { ft = it }, "Feet", Modifier.weight(1f), allowDecimal = false, error = if (submitted && heightCm == null) "Enter height" else null)
            NumberInput(inch, { inch = it }, "Inches", Modifier.weight(1f))
        }
        NumberInput(weight, { weight = it }, "Weight", suffix = if (metric) "kg" else "lb", error = if (submitted && weightKg == null) "Enter weight" else null, imeAction = ImeAction.Done, onImeAction = { submitted = true })
        FormActions(onPrimary = { submitted = true; savedNotice = false }, onReset = { cm = ""; ft = ""; inch = ""; weight = ""; submitted = false })
        result?.exceptionOrNull()?.let { InfoBanner(it.message ?: "Check the values", tone = BannerTone.Error) }
        result?.getOrNull()?.let { r ->
            val range = if (metric) "${dec(r.healthyMinKg, 1)}–${dec(r.healthyMaxKg, 1)} kg"
                else "${dec(r.healthyMinKg.divide(BigDecimal(BmiMath.KG_PER_LB.toString()), 1, RoundingMode.HALF_EVEN), 1)}–${dec(r.healthyMaxKg.divide(BigDecimal(BmiMath.KG_PER_LB.toString()), 1, RoundingMode.HALF_EVEN), 1)} lb"
            val lines = listOf(ResultLine("BMI", r.bmi.toPlainString(), true), ResultLine("Category", r.category.label), ResultLine("Healthy weight for your height", range))
            ResultCard(lines, onCopy = { host.copy("BMI", lines.text("BMI")) }, onShare = { host.share(lines.text("BMI")) },
                note = "BMI is a screening number for adults, not a diagnosis. It doesn't account for muscle, age, sex or body shape, and lower cut-offs are often used for South Asian adults. Talk to a doctor about your health.")
            if (r.category != BmiCategory.Healthy) InfoBanner("Categories use WHO adult ranges: under 18.5, 18.5–24.9, 25–29.9, 30 and above.")
            SecondaryButton(if (savedNotice) "Saved to your measurements" else "Save measurement", {
                vm.saveBmi(heightCm!!.toDouble(), weightKg!!.toDouble(), r.bmi.toDouble()); savedNotice = true
                host.saveToHistory("BMI ${r.bmi} · ${r.category.label}", "BMI", payloadOf("metric" to metric, "cm" to cm, "ft" to ft, "in" to inch, "w" to weight), announce = false)
            }, Modifier.fillMaxWidth(), enabled = !savedNotice, icon = Icons.Outlined.Save)
        }
        if (records.isNotEmpty()) {
            Text("Your measurements", style = MaterialTheme.typography.titleSmall)
            PortfolioCard(Modifier.fillMaxWidth()) {
                val fmt = DateFormat.getDateInstance(DateFormat.MEDIUM)
                records.forEachIndexed { i, rec ->
                    val prev = records.getOrNull(i + 1)
                    val change = prev?.let { rec.bmi - it.bmi }?.let { if (it > 0) " ▲ %.1f".format(it) else if (it < 0) " ▼ %.1f".format(-it) else "" } ?: ""
                    ListRow("BMI %.1f$change".format(rec.bmi), subtitle = "${fmt.format(Date(rec.measuredAt))} · %.1f kg · %.0f cm".format(rec.weightKg, rec.heightCm),
                        trailing = { IconButton(onClick = { toDelete = rec.id }) { Icon(Icons.Outlined.DeleteOutline, "Delete measurement") } })
                }
            }
        }
    }
    toDelete?.let { id -> ConfirmationDialog("Delete measurement?", "This removes it from this phone.", "Delete", { vm.deleteBmi(id) }, { toDelete = null }, destructive = true) }
}

// ---------------------------------------------------------------- Salary

@Composable
internal fun SalaryScreen(host: ToolHost) {
    val p = host.restoredPayload.readPayload()
    var annualInput by rememberSaveable { mutableStateOf(p.bool("annual")) }
    var basic by rememberSaveable { mutableStateOf(p.str("basic")) }
    var hra by rememberSaveable { mutableStateOf(p.str("hra")) }
    var other by rememberSaveable { mutableStateOf(p.str("other")) }
    var pf by rememberSaveable { mutableStateOf(p.bool("pf", true)) }
    var pfCap by rememberSaveable { mutableStateOf(p.bool("pfCap", false)) }
    var pt by rememberSaveable { mutableStateOf(p.str("pt", "200")) }
    var otherDed by rememberSaveable { mutableStateOf(p.str("od")) }
    var taxMode by rememberSaveable { mutableStateOf(TaxMode.valueOf(p.str("tax", TaxMode.None.name))) }
    var tds by rememberSaveable { mutableStateOf(p.str("tds")) }
    var submitted by rememberSaveable { mutableStateOf(p != null) }

    val per = if (annualInput) "per year" else "per month"
    fun monthly(s: String) = NumberFormats.parse(s)?.let { if (annualInput) it.divide(BigDecimal(12), 10, RoundingMode.HALF_EVEN) else it }
    val vBasic = Validate.positive(basic, "basic salary")
    val fields = listOf(hra, other, pt, otherDed, tds).map { Validate.number(it, "amount", BigDecimal.ZERO, required = false) }
    val result = if (submitted && vBasic.isValid && fields.all { it.error == null }) runCatching {
        SalaryMath.calculate(SalaryInput(
            basicMonthly = monthly(basic)!!, hraMonthly = monthly(hra) ?: BigDecimal.ZERO, otherAllowancesMonthly = monthly(other) ?: BigDecimal.ZERO,
            pfEnabled = pf, pfCapped = pfCap, professionalTaxMonthly = NumberFormats.parse(pt) ?: BigDecimal.ZERO,
            otherDeductionsMonthly = NumberFormats.parse(otherDed) ?: BigDecimal.ZERO, taxMode = taxMode, manualTdsMonthly = NumberFormats.parse(tds) ?: BigDecimal.ZERO,
        ))
    } else null

    ToolBody(host.tool.description) {
        SegmentedPicker(listOf(false, true), annualInput, { if (it) "Enter yearly" else "Enter monthly" }, { annualInput = it })
        Text("Earnings $per", style = MaterialTheme.typography.titleSmall)
        NumberInput(basic, { basic = it }, "Basic salary", prefix = "₹ ", error = vBasic.error.takeIf { submitted })
        NumberInput(hra, { hra = it }, "HRA", prefix = "₹ ")
        NumberInput(other, { other = it }, "Other allowances (special, conveyance…)", prefix = "₹ ")
        Text("Deductions per month", style = MaterialTheme.typography.titleSmall)
        ToggleLine("Employee PF (12% of basic)", pf) { pf = it }
        if (pf) ToggleLine("Cap PF at ₹15,000 basic (₹1,800/month)", pfCap) { pfCap = it }
        NumberInput(pt, { pt = it }, "Professional tax", prefix = "₹ ", supporting = "Varies by state; ₹200 is common, some states have none")
        NumberInput(otherDed, { otherDed = it }, "Other deductions (insurance, loans…)", prefix = "₹ ")
        Text("Income tax", style = MaterialTheme.typography.titleSmall)
        SegmentedPicker(TaxMode.entries, taxMode, { it.label }, { taxMode = it })
        when (taxMode) {
            TaxMode.Manual -> NumberInput(tds, { tds = it }, "TDS per month (from your payslip)", prefix = "₹ ")
            TaxMode.NewRegime -> InfoBanner("${IncomeTaxNewRegime.LABEL}: ₹75,000 standard deduction, 87A rebate up to ₹12 lakh taxable income, 4% cess. Surcharge and exemptions aren't included. Check the slabs for the current year.", tone = BannerTone.Warning)
            TaxMode.None -> Unit
        }
        FormActions(onPrimary = { submitted = true }, onReset = { basic = ""; hra = ""; other = ""; otherDed = ""; tds = ""; pt = "200"; submitted = false })
        result?.exceptionOrNull()?.let { InfoBanner(it.message ?: "Check the values", tone = BannerTone.Error) }
        result?.getOrNull()?.let { r ->
            val lines = buildList {
                add(ResultLine("Estimated take-home per month", rs(r.takeHomeMonthly), true))
                add(ResultLine("Take-home per year", rs(r.takeHomeAnnual)))
                add(ResultLine("Gross per month", rs(r.grossMonthly)))
                add(ResultLine("Gross per year", rs(r.grossAnnual)))
                if (r.pfMonthly.signum() > 0) add(ResultLine("Employee PF", rs(r.pfMonthly)))
                if (r.professionalTaxMonthly.signum() > 0) add(ResultLine("Professional tax", rs(r.professionalTaxMonthly)))
                if (r.otherDeductionsMonthly.signum() > 0) add(ResultLine("Other deductions", rs(r.otherDeductionsMonthly)))
                if (taxMode != TaxMode.None) add(ResultLine("Income tax per month", rs(r.taxMonthly)))
                if (taxMode == TaxMode.NewRegime) add(ResultLine("Income tax per year", rs(r.taxAnnual)))
                add(ResultLine("Total deductions per month", rs(r.totalDeductionsMonthly)))
            }
            ResultCard(lines, onCopy = { host.copy("Salary", lines.text("Salary estimate")) }, onShare = { host.share(lines.text("Salary estimate")) },
                note = "Estimate only — not a tax assessment or payslip. Your employer's figures depend on your actual salary structure and declarations.")
            SaveRow { host.saveToHistory("Take-home ${rs(r.takeHomeMonthly)}/month (gross ${rs(r.grossMonthly)})", "Salary",
                payloadOf("annual" to annualInput, "basic" to basic, "hra" to hra, "other" to other, "pf" to pf, "pfCap" to pfCap, "pt" to pt, "od" to otherDed, "tax" to taxMode.name, "tds" to tds)) }
        }
    }
}

