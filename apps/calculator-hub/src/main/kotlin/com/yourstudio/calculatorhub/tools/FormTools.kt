package com.yourstudio.calculatorhub.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.yourstudio.calculatorhub.domain.DiscountCalculator
import com.yourstudio.calculatorhub.domain.EmiCalculator
import com.yourstudio.calculatorhub.domain.EmiResult
import com.yourstudio.calculatorhub.domain.GstCalculator
import com.yourstudio.calculatorhub.domain.GstMode
import com.yourstudio.calculatorhub.domain.PercentageMath
import com.yourstudio.calculatorhub.domain.TipCalculator
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.format.NumberFormats
import com.yourstudio.shared.core.validation.Validate
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.FormActions
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.ResultCard
import com.yourstudio.shared.designsystem.component.ResultLine
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio
import java.math.BigDecimal
import java.math.RoundingMode

private fun rs(v: BigDecimal) = NumberFormats.rupees(v)
private fun pct(v: BigDecimal) = NumberFormats.indian(v.setScale(4, RoundingMode.HALF_EVEN), 4) + "%"
private fun num(v: BigDecimal) = NumberFormats.indian(v.setScale(4, RoundingMode.HALF_EVEN), 4)

/** Copy/share text: one "label: value" per line. */
private fun List<ResultLine>.asText(title: String) = title + "\n" + joinToString("\n") { "${it.label}: ${it.value}" }

@Composable
private fun SaveButton(onClick: () -> Unit) = SecondaryButton("Save to history", onClick, Modifier.fillMaxWidth(), icon = Icons.Outlined.BookmarkAdd)

// ---------------------------------------------------------------- EMI

@Composable
internal fun EmiScreen(host: ToolHost) {
    val p = host.restoredPayload.readPayload()
    var amount by rememberSaveable { mutableStateOf(p.str("amount")) }
    var rate by rememberSaveable { mutableStateOf(p.str("rate")) }
    var tenure by rememberSaveable { mutableStateOf(p.str("tenure")) }
    var inYears by rememberSaveable { mutableStateOf(p.bool("years", true)) }
    var submitted by rememberSaveable { mutableStateOf(p != null) }

    val vAmount = Validate.positive(amount, "loan amount", BigDecimal("1e12"))
    val vRate = Validate.nonNegative(rate, "interest rate", BigDecimal(100))
    val maxTenure = if (inYears) BigDecimal(50) else BigDecimal(600)
    val vTenure = Validate.positive(tenure, "tenure", maxTenure)
    val months = vTenure.value?.let { if (inYears) it.multiply(BigDecimal(12)) else it }
    val monthsValid = months != null && months.stripTrailingZeros().scale() <= 0
    val result: EmiResult? = if (submitted && vAmount.isValid && vRate.isValid && vTenure.isValid && monthsValid)
        runCatching { EmiCalculator.calculate(vAmount.value!!, vRate.value!!, months!!.toInt()) }.getOrNull() else null

    ToolBody(host.tool.description) {
        NumberInput(amount, { amount = it }, "Loan amount", prefix = "₹ ", error = vAmount.error.takeIf { submitted })
        NumberInput(rate, { rate = it }, "Interest rate (per year)", suffix = "%", error = vRate.error.takeIf { submitted })
        SegmentedPicker(listOf(true, false), inYears, { if (it) "Years" else "Months" }, { inYears = it })
        NumberInput(tenure, { tenure = it }, if (inYears) "Tenure in years" else "Tenure in months", allowDecimal = inYears,
            error = (vTenure.error ?: if (vTenure.isValid && !monthsValid) "Use whole months (e.g. 1.5 years)" else null).takeIf { submitted },
            imeAction = ImeAction.Done, onImeAction = { submitted = true })
        FormActions(onPrimary = { submitted = true }, onReset = { amount = ""; rate = ""; tenure = ""; submitted = false })

        if (result != null) {
            val lines = listOf(
                ResultLine("Monthly EMI", rs(result.emi), emphasized = true),
                ResultLine("Principal", rs(vAmount.value!!)),
                ResultLine("Total interest", rs(result.totalInterest)),
                ResultLine("Total repayment", rs(result.totalPayment)),
                ResultLine("Instalments", result.schedule.size.toString()),
            )
            ResultCard(lines, onCopy = { host.copy("EMI", lines.asText("EMI")) }, onShare = { host.share(lines.asText("Loan EMI")) },
                note = "Uses the standard reducing-balance method. Your lender's figures can differ slightly because of fees and rounding.")
            PrincipalInterestChart(vAmount.value!!, result.totalInterest)
            AmortisationSchedule(result)
            SaveButton { host.saveToHistory("EMI ${rs(result.emi)} · ${rs(vAmount.value!!)} @ ${rate}%", "${months} months", payloadOf("amount" to amount, "rate" to rate, "tenure" to tenure, "years" to inYears)) }
        }
    }
}

@Composable
private fun PrincipalInterestChart(principal: BigDecimal, interest: BigDecimal) {
    val total = principal + interest
    val principalShare = if (total.signum() == 0) 1f else principal.divide(total, 6, RoundingMode.HALF_EVEN).toFloat()
    val principalColor = Portfolio.colors.primary
    val interestColor = Portfolio.colors.warning
    val track = Portfolio.colors.surfaceMuted
    val pPct = (principalShare * 100).let { "%.1f".format(it) }
    val iPct = ((1 - principalShare) * 100).let { "%.1f".format(it) }
    PortfolioCard(Modifier.fillMaxWidth()) {
        Text("Principal vs interest", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.padding(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(120.dp).semantics { contentDescription = "Chart: principal $pPct percent, interest $iPct percent" }) {
                val stroke = 22.dp.toPx()
                val arcSize = Size(size.width - stroke, size.height - stroke)
                val topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2)
                drawArc(track, 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
                drawArc(principalColor, -90f, 360f * principalShare, false, topLeft, arcSize, style = Stroke(stroke))
                drawArc(interestColor, -90f + 360f * principalShare, 360f * (1 - principalShare), false, topLeft, arcSize, style = Stroke(stroke))
            }
            Spacer(Modifier.width(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Legend(principalColor, "Principal", "${rs(principal)} · $pPct%")
                Legend(interestColor, "Interest", "${rs(interest)} · $iPct%")
            }
        }
    }
}

@Composable
private fun Legend(color: Color, label: String, value: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 5.dp).size(10.dp).background(color, CircleShape))
        Column(Modifier.padding(start = 8.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            Text(value, style = MaterialTheme.typography.titleSmall.merge(NumericStyle))
        }
    }
}

@Composable
private fun AmortisationSchedule(result: EmiResult) {
    var expandedYear by remember(result) { mutableStateOf<Int?>(null) }
    val years = result.schedule.groupBy { (it.month - 1) / 12 + 1 }
    PortfolioCard(Modifier.fillMaxWidth()) {
        Text("Repayment schedule", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
            listOf("Year", "Principal", "Interest", "Balance").forEachIndexed { i, h ->
                Text(h, style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.textSecondary, modifier = Modifier.weight(if (i == 0) 0.7f else 1f))
            }
        }
        years.forEach { (year, rows) ->
            HorizontalDivider(color = Portfolio.colors.border)
            val p = rows.fold(BigDecimal.ZERO) { a, r -> a + r.principal }
            val i = rows.fold(BigDecimal.ZERO) { a, r -> a + r.interest }
            Row(Modifier.fillMaxWidth().clickable { expandedYear = if (expandedYear == year) null else year }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(0.7f), verticalAlignment = Alignment.CenterVertically) {
                    Text("$year", style = MaterialTheme.typography.bodyMedium.merge(NumericStyle))
                    Icon(if (expandedYear == year) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = if (expandedYear == year) "Hide months of year $year" else "Show months of year $year", modifier = Modifier.size(18.dp))
                }
                ScheduleCell(p); ScheduleCell(i); ScheduleCell(rows.last().balance)
            }
            if (expandedYear == year) rows.forEach { r ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text("M${r.month}", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary, modifier = Modifier.weight(0.7f))
                    ScheduleCell(r.principal, small = true); ScheduleCell(r.interest, small = true); ScheduleCell(r.balance, small = true)
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.ScheduleCell(v: BigDecimal, small: Boolean = false) =
    Text(NumberFormats.indian(v.setScale(0, RoundingMode.HALF_EVEN)), modifier = Modifier.weight(1f),
        style = (if (small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium).merge(NumericStyle))

// ---------------------------------------------------------------- GST

private val GstRates = listOf("0", "5", "12", "18", "28", "40")

@Composable
internal fun GstScreen(host: ToolHost) {
    val p = host.restoredPayload.readPayload()
    var amount by rememberSaveable { mutableStateOf(p.str("amount")) }
    var rate by rememberSaveable { mutableStateOf(p.str("rate", "18")) }
    var mode by rememberSaveable { mutableStateOf(GstMode.valueOf(p.str("mode", GstMode.ADD.name))) }
    var interState by rememberSaveable { mutableStateOf(p.bool("inter")) }
    var submitted by rememberSaveable { mutableStateOf(p != null) }

    val vAmount = Validate.nonNegative(amount, "amount", BigDecimal("1e12"))
    val vRate = Validate.nonNegative(rate, "GST rate", BigDecimal(100))
    val r = if (submitted && vAmount.isValid && vRate.isValid) GstCalculator.calculate(vAmount.value!!, vRate.value!!, mode, interState) else null

    ToolBody(host.tool.description) {
        SegmentedPicker(GstMode.entries, mode, { if (it == GstMode.ADD) "Add GST" else "Remove GST" }, { mode = it })
        NumberInput(amount, { amount = it }, if (mode == GstMode.ADD) "Amount before GST" else "Amount including GST", prefix = "₹ ", error = vAmount.error.takeIf { submitted })
        Text("GST rate", style = MaterialTheme.typography.labelLarge)
        ChipPicker(GstRates, rate.takeIf { it in GstRates }, { "$it%" }, { rate = it })
        NumberInput(rate, { rate = it }, "Or enter a rate", suffix = "%", error = vRate.error.takeIf { submitted })
        com.yourstudio.shared.designsystem.component.SwitchRow("Inter-state supply", interState, { interState = it }, supporting = if (interState) "IGST applies" else "CGST + SGST apply")
        InfoBanner("GST slabs were revised from 22 September 2025. Check the current rate for your goods or service.", tone = BannerTone.Warning)
        FormActions(onPrimary = { submitted = true }, onReset = { amount = ""; rate = "18"; submitted = false })
        if (r != null) {
            val lines = buildList {
                add(ResultLine(if (mode == GstMode.ADD) "Total including GST" else "Amount before GST", rs(if (mode == GstMode.ADD) r.total else r.base), emphasized = true))
                add(ResultLine("Amount before GST", rs(r.base)))
                add(ResultLine("GST @ ${rate}%", rs(r.gst)))
                if (interState) add(ResultLine("IGST", rs(r.igst))) else { add(ResultLine("CGST", rs(r.cgst))); add(ResultLine("SGST / UTGST", rs(r.sgst))) }
                add(ResultLine("Total", rs(r.total)))
            }
            ResultCard(lines, onCopy = { host.copy("GST", lines.asText("GST calculation")) }, onShare = { host.share(lines.asText("GST calculation")) },
                note = "For estimates only. This isn't tax advice.")
            SaveButton { host.saveToHistory("GST ${rate}% on ${rs(vAmount.value!!)} → ${rs(r.total)}", if (interState) "IGST" else "CGST+SGST", payloadOf("amount" to amount, "rate" to rate, "mode" to mode.name, "inter" to interState)) }
        }
    }
}

// ---------------------------------------------------------------- Discount

@Composable
internal fun DiscountScreen(host: ToolHost) {
    val p = host.restoredPayload.readPayload()
    var price by rememberSaveable { mutableStateOf(p.str("price")) }
    var discount by rememberSaveable { mutableStateOf(p.str("discount")) }
    var isPercent by rememberSaveable { mutableStateOf(p.bool("pct", true)) }
    var extra by rememberSaveable { mutableStateOf(p.str("extra")) }
    var submitted by rememberSaveable { mutableStateOf(p != null) }

    val vPrice = Validate.positive(price, "original price", BigDecimal("1e12"))
    val vDiscount = Validate.nonNegative(discount, "discount", if (isPercent) BigDecimal(100) else vPrice.value)
    val vExtra = Validate.number(extra, "extra discount", BigDecimal.ZERO, BigDecimal(100), required = false)
    val r = if (submitted && vPrice.isValid && vDiscount.isValid && vExtra.error == null)
        runCatching { DiscountCalculator.calculate(vPrice.value!!, vDiscount.value!!, isPercent, vExtra.value ?: BigDecimal.ZERO) }.getOrNull() else null

    ToolBody(host.tool.description) {
        NumberInput(price, { price = it }, "Original price", prefix = "₹ ", error = vPrice.error.takeIf { submitted })
        SegmentedPicker(listOf(true, false), isPercent, { if (it) "Percent off" else "Amount off" }, { isPercent = it })
        NumberInput(discount, { discount = it }, "Discount", prefix = if (isPercent) null else "₹ ", suffix = if (isPercent) "%" else null, error = vDiscount.error.takeIf { submitted })
        NumberInput(extra, { extra = it }, "Extra discount (optional)", suffix = "%", supporting = "Applied after the first discount, like bank or coupon offers", error = vExtra.error.takeIf { submitted }, imeAction = ImeAction.Done, onImeAction = { submitted = true })
        FormActions(onPrimary = { submitted = true }, onReset = { price = ""; discount = ""; extra = ""; submitted = false })
        if (r != null) {
            val lines = buildList {
                add(ResultLine("You pay", rs(r.finalPrice), emphasized = true))
                add(ResultLine("You save", rs(r.savings)))
                if ((vExtra.value ?: BigDecimal.ZERO).signum() > 0) add(ResultLine("Price after first discount", rs(r.afterFirst)))
                add(ResultLine("Total discount", pct(r.effectivePercent)))
            }
            ResultCard(lines, onCopy = { host.copy("Discount", lines.asText("Discount")) }, onShare = { host.share(lines.asText("Discount")) })
            SaveButton { host.saveToHistory("${rs(vPrice.value!!)} → ${rs(r.finalPrice)} (save ${rs(r.savings)})", "Discount", payloadOf("price" to price, "discount" to discount, "pct" to isPercent, "extra" to extra)) }
        }
    }
}

// ---------------------------------------------------------------- Percentage

private enum class PercentMode(val label: String, val a: String, val b: String, val aSuffix: String?, val bSuffix: String?) {
    PercentOf("X% of Y", "Percentage (X)", "Value (Y)", "%", null),
    WhatPercent("X is what % of Y", "Value (X)", "Total (Y)", null, null),
    Change("Increase / decrease", "From", "To", null, null),
    Difference("Difference", "First value", "Second value", null, null),
    Original("Find original", "Final value", "Change (use − for a decrease)", null, "%"),
}

@Composable
internal fun PercentageScreen(host: ToolHost) {
    val p = host.restoredPayload.readPayload()
    var mode by rememberSaveable { mutableStateOf(PercentMode.valueOf(p.str("mode", PercentMode.PercentOf.name))) }
    var a by rememberSaveable { mutableStateOf(p.str("a")) }
    var b by rememberSaveable { mutableStateOf(p.str("b")) }
    var submitted by rememberSaveable { mutableStateOf(p != null) }

    val va = Validate.number(a, mode.a.lowercase())
    val vb = Validate.number(b, mode.b.lowercase())
    var calcError: String? = null
    val lines: List<ResultLine>? = if (submitted && va.isValid && vb.isValid) {
        val x = va.value!!; val y = vb.value!!
        try {
            when (mode) {
                PercentMode.PercentOf -> listOf(ResultLine("${num(x)}% of ${num(y)}", num(PercentageMath.percentOf(x, y)), true))
                PercentMode.WhatPercent -> listOf(ResultLine("${num(x)} is", pct(PercentageMath.whatPercent(x, y)) + " of ${num(y)}", true))
                PercentMode.Change -> {
                    val c = PercentageMath.change(x, y)
                    listOf(ResultLine(if (c.signum() >= 0) "Increase" else "Decrease", pct(c.abs()), true), ResultLine("Difference", num(y - x)))
                }
                PercentMode.Difference -> listOf(ResultLine("Percentage difference", pct(PercentageMath.difference(x, y)), true), ResultLine("Absolute difference", num((x - y).abs())),
                    ResultLine("First as % of second", if (y.signum() != 0) pct(PercentageMath.whatPercent(x, y)) else "—"))
                PercentMode.Original -> listOf(ResultLine("Original value", num(PercentageMath.original(x, y)), true))
            }
        } catch (e: ArithmeticException) { calcError = e.message; null }
    } else null

    ToolBody(host.tool.description) {
        ChipPicker(PercentMode.entries, mode, { it.label }, { mode = it; submitted = false })
        NumberInput(a, { a = it }, mode.a, suffix = mode.aSuffix, allowNegative = true, error = va.error.takeIf { submitted })
        NumberInput(b, { b = it }, mode.b, suffix = mode.bSuffix, allowNegative = true, error = vb.error.takeIf { submitted }, imeAction = ImeAction.Done, onImeAction = { submitted = true })
        FormActions(onPrimary = { submitted = true }, onReset = { a = ""; b = ""; submitted = false })
        calcError?.let { InfoBanner(it, tone = BannerTone.Error) }
        if (lines != null) {
            ResultCard(lines, title = mode.label, onCopy = { host.copy("Percentage", lines.asText(mode.label)) }, onShare = { host.share(lines.asText(mode.label)) })
            SaveButton { host.saveToHistory("${mode.label}: ${lines.first().label} ${lines.first().value}", mode.label, payloadOf("mode" to mode.name, "a" to a, "b" to b)) }
        }
    }
}

// ---------------------------------------------------------------- Tip

private val TipPresets = listOf("5", "10", "15", "20")

@Composable
internal fun TipScreen(host: ToolHost) {
    val p = host.restoredPayload.readPayload()
    var bill by rememberSaveable { mutableStateOf(p.str("bill")) }
    var tip by rememberSaveable { mutableStateOf(p.str("tip", "10")) }
    var people by rememberSaveable { mutableStateOf(p.str("people", "1")) }
    var roundUp by rememberSaveable { mutableStateOf(p.bool("round")) }
    var submitted by rememberSaveable { mutableStateOf(p != null) }

    val vBill = Validate.positive(bill, "bill amount", BigDecimal("1e10"))
    val vTip = Validate.nonNegative(tip, "tip", BigDecimal(100))
    val vPeople = Validate.number(people, "number of people", BigDecimal.ONE, BigDecimal(1000))
    val r = if (submitted && vBill.isValid && vTip.isValid && vPeople.isValid)
        TipCalculator.calculate(vBill.value!!, vTip.value!!, vPeople.value!!.toInt(), roundUp) else null

    ToolBody(host.tool.description) {
        NumberInput(bill, { bill = it }, "Bill amount", prefix = "₹ ", error = vBill.error.takeIf { submitted })
        Text("Tip", style = MaterialTheme.typography.labelLarge)
        ChipPicker(TipPresets, tip.takeIf { it in TipPresets }, { "$it%" }, { tip = it })
        NumberInput(tip, { tip = it }, "Tip percentage", suffix = "%", error = vTip.error.takeIf { submitted })
        NumberInput(people, { people = it }, "Number of people", allowDecimal = false, error = vPeople.error.takeIf { submitted }, imeAction = ImeAction.Done, onImeAction = { submitted = true })
        com.yourstudio.shared.designsystem.component.SwitchRow("Round each share up to the next rupee", roundUp, { roundUp = it })
        FormActions(onPrimary = { submitted = true }, onReset = { bill = ""; tip = "10"; people = "1"; roundUp = false; submitted = false })
        if (r != null) {
            val lines = buildList {
                add(ResultLine(if (vPeople.value!!.toInt() > 1) "Each person pays" else "Total to pay", rs(r.perPerson), true))
                add(ResultLine("Tip", rs(r.tip)))
                add(ResultLine("Total with tip", rs(r.total)))
                if (r.roundedUp) add(ResultLine("Effective tip", pct(r.tip.multiply(BigDecimal(100)).divide(vBill.value!!, 4, RoundingMode.HALF_EVEN))))
            }
            ResultCard(lines, onCopy = { host.copy("Tip", lines.asText("Tip")) }, onShare = { host.share(lines.asText("Bill split")) })
            SaveButton { host.saveToHistory("${rs(vBill.value!!)} + ${tip}% tip ÷ ${people} = ${rs(r.perPerson)} each", "Tip", payloadOf("bill" to bill, "tip" to tip, "people" to people, "round" to roundUp)) }
        }
    }
}
