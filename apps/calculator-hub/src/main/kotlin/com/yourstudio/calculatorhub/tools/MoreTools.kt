package com.yourstudio.calculatorhub.tools

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.yourstudio.calculatorhub.domain.Activity
import com.yourstudio.calculatorhub.domain.Body
import com.yourstudio.calculatorhub.domain.Business
import com.yourstudio.calculatorhub.domain.Divisors
import com.yourstudio.calculatorhub.domain.Grades
import com.yourstudio.calculatorhub.domain.GrowthResult
import com.yourstudio.calculatorhub.domain.Investments
import com.yourstudio.calculatorhub.domain.Motion
import com.yourstudio.calculatorhub.domain.NumberBases
import com.yourstudio.calculatorhub.domain.Quadratic
import com.yourstudio.calculatorhub.domain.QuadraticRoots
import com.yourstudio.calculatorhub.domain.RomanNumerals
import com.yourstudio.calculatorhub.domain.SdtSolve
import com.yourstudio.calculatorhub.domain.Sex
import com.yourstudio.calculatorhub.domain.Statistics
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.format.NumberFormats
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.FormActions
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.InputField
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.ResultCard
import com.yourstudio.shared.designsystem.component.ResultLine
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.ToolBody
import org.json.JSONObject

// ================================================================ a small form engine
//
// The tools added after the first 15 are simple "fill in, calculate, read the result" forms.
// They share one screen so each tool is only its fields and its maths.

internal class Field(
    val key: String,
    val label: String,
    val prefix: String? = null,
    val suffix: String? = null,
    val decimal: Boolean = true,
    val negative: Boolean = false,
    val default: String = "",
    /** Free text (number lists, Roman numerals, hex) rather than a plain number. */
    val text: Boolean = false,
    val multiline: Boolean = false,
    val supporting: String? = null,
    val visible: (Inputs) -> Boolean = { true },
)

internal class Choice(val key: String, val options: List<String>, val label: (String) -> String, val default: String = options.first(), val visible: (Inputs) -> Boolean = { true })

/** Current form values with friendly parsing; a missing or bad value throws with a message for the user. */
internal class Inputs(private val values: Map<String, String>, private val labels: Map<String, String>) {
    fun raw(key: String) = values[key].orEmpty()
    fun choice(key: String) = values[key].orEmpty()
    fun opt(key: String): Double? = NumberFormats.parse(raw(key))?.toDouble()
    fun num(key: String): Double = opt(key) ?: throw IllegalArgumentException("Enter ${labels[key]?.lowercase() ?: key}")
    fun int(key: String): Int {
        val v = num(key)
        require(v == Math.floor(v) && v in 0.0..1e6) { "${labels[key] ?: key} must be a whole number" }
        return v.toInt()
    }
}

@Composable
internal fun FormCalculator(
    host: ToolHost,
    fields: List<Field>,
    choices: List<Choice> = emptyList(),
    note: String? = null,
    primaryLabel: String = "Calculate",
    compute: (Inputs) -> List<ResultLine>,
) {
    val restored = host.restoredPayload.readPayload()
    val keys = choices.map { it.key } + fields.map { it.key }
    val defaults = choices.associate { it.key to it.default } + fields.associate { it.key to it.default }
    var values by rememberSaveable { mutableStateOf(HashMap(keys.associateWith { restored.str(it, defaults.getValue(it)) })) }
    var submitted by rememberSaveable { mutableStateOf(restored != null) }
    fun set(k: String, v: String) { values = HashMap(values).apply { put(k, v) } }
    val labels = fields.associate { it.key to it.label }
    val inputs = Inputs(values, labels)
    val outcome = if (submitted) runCatching { compute(inputs) } else null

    ToolBody(host.tool.description) {
        choices.filter { it.visible(inputs) }.forEach { c ->
            if (c.options.size <= 3) SegmentedPicker(c.options, inputs.choice(c.key), c.label, { set(c.key, it) })
            else ChipPicker(c.options, inputs.choice(c.key), c.label, { set(c.key, it) })
        }
        fields.filter { it.visible(inputs) }.forEachIndexed { i, f ->
            val last = i == fields.count { it.visible(inputs) } - 1
            if (f.text) InputField(inputs.raw(f.key), { set(f.key, it) }, f.label, supporting = f.supporting, singleLine = !f.multiline, minLines = if (f.multiline) 3 else 1,
                keyboardType = KeyboardType.Ascii)
            else NumberInput(inputs.raw(f.key), { set(f.key, it) }, f.label, prefix = f.prefix, suffix = f.suffix, allowDecimal = f.decimal, allowNegative = f.negative,
                supporting = f.supporting, imeAction = if (last) androidx.compose.ui.text.input.ImeAction.Done else androidx.compose.ui.text.input.ImeAction.Next,
                onImeAction = if (last) ({ submitted = true }) else null)
        }
        FormActions(onPrimary = { submitted = true }, onReset = { values = HashMap(defaults); submitted = false }, primaryLabel = primaryLabel)

        val lines = outcome?.getOrNull()
        outcome?.exceptionOrNull()?.let { InfoBanner(it.message ?: "Check the values", tone = BannerTone.Error) }
        if (lines != null) {
            val title = host.tool.title
            ResultCard(lines, onCopy = { host.copy(title, lines.text(title)) }, onShare = { host.share(lines.text(title)) }, note = note)
            SaveRow {
                val head = lines.firstOrNull { it.emphasized } ?: lines.first()
                host.saveToHistory("${head.label}: ${head.value}", title, JSONObject(values as Map<*, *>).toString())
            }
        }
    }
}

private fun rs(v: Double) = NumberFormats.rupees(v, if (Math.abs(v) >= 1000) 0 else 2)
private fun num(v: Double, places: Int = 4) = NumberFormats.decimal(v, places)
private fun pctText(v: Double) = NumberFormats.percent(v, 2)

private fun growthLines(r: GrowthResult, investedLabel: String = "Amount invested", gainLabel: String = "Estimated returns", totalLabel: String = "Maturity value") = listOf(
    ResultLine(totalLabel, rs(r.maturity), emphasized = true),
    ResultLine(investedLabel, rs(r.invested)),
    ResultLine(gainLabel, rs(r.gain)),
)

private const val MARKET_NOTE = "Assumes the same return every year. Market-linked returns aren't guaranteed and can be lower."

// ================================================================ investments

@Composable
internal fun SipScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("monthly", "Monthly investment", prefix = "₹ "), Field("rate", "Expected return (per year)", suffix = "%", default = "12"), Field("years", "Time period", suffix = "years")),
    note = "Instalments at the start of each month, compounded monthly. $MARKET_NOTE",
) { i -> growthLines(Investments.sip(i.num("monthly"), i.num("rate"), i.num("years"))) }

@Composable
internal fun LumpsumScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("amount", "Amount invested", prefix = "₹ "), Field("rate", "Expected return (per year)", suffix = "%", default = "12"), Field("years", "Time period", suffix = "years")),
    note = "Compounded once a year. $MARKET_NOTE",
) { i -> growthLines(Investments.lumpsum(i.num("amount"), i.num("rate"), i.num("years"))) }

private val Compounding = mapOf("4" to "Quarterly", "12" to "Monthly", "2" to "Half-yearly", "1" to "Yearly")

@Composable
internal fun FdScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("amount", "Deposit amount", prefix = "₹ "), Field("rate", "Interest rate (per year)", suffix = "%"),
        Field("years", "Years", decimal = false, default = "1"), Field("months", "Extra months", decimal = false, default = "0")),
    choices = listOf(Choice("comp", Compounding.keys.toList(), { "Added " + Compounding.getValue(it).lowercase() })),
    note = "Most Indian banks add FD interest quarterly. Before tax; TDS may apply.",
) { i ->
    val months = i.int("years") * 12 + i.int("months")
    growthLines(Investments.fixedDeposit(i.num("amount"), i.num("rate"), months, i.choice("comp").toInt()), investedLabel = "Deposit", gainLabel = "Interest earned") +
        ResultLine("Tenure", "$months months")
}

@Composable
internal fun RdScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("monthly", "Monthly deposit", prefix = "₹ "), Field("rate", "Interest rate (per year)", suffix = "%"), Field("months", "Tenure", suffix = "months", decimal = false, default = "12")),
    note = "Interest compounded quarterly, as Indian banks and the post office do. Before tax.",
) { i -> growthLines(Investments.recurringDeposit(i.num("monthly"), i.num("rate"), i.int("months")), investedLabel = "Total deposited", gainLabel = "Interest earned") }

@Composable
internal fun InterestScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("amount", "Principal", prefix = "₹ "), Field("rate", "Interest rate (per year)", suffix = "%"), Field("years", "Time", suffix = "years")),
    choices = listOf(Choice("type", listOf("simple", "compound"), { if (it == "simple") "Simple" else "Compound" }),
        Choice("comp", Compounding.keys.toList(), { "Compounded " + Compounding.getValue(it).lowercase() }, visible = { it.choice("type") == "compound" })),
) { i ->
    val p = i.num("amount"); val r = i.num("rate"); val t = i.num("years")
    val res = if (i.choice("type") == "simple") Investments.simpleInterest(p, r, t)
    else { require(t <= 100) { "Years must be up to 100" }; Investments.fixedDeposit(p, r, Math.round(t * 12).toInt().coerceAtLeast(1), i.choice("comp").toInt()) }
    growthLines(res, investedLabel = "Principal", gainLabel = "Interest", totalLabel = "Total amount")
}

@Composable
internal fun CagrScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("start", "Starting value", prefix = "₹ "), Field("end", "Final value", prefix = "₹ "), Field("years", "Years")),
) { i ->
    val start = i.num("start"); val end = i.num("end")
    listOf(
        ResultLine("CAGR", pctText(Investments.cagr(start, end, i.num("years"))), emphasized = true),
        ResultLine("Total change", pctText((end - start) / start * 100)),
        ResultLine("Absolute gain", rs(end - start)),
    )
}

@Composable
internal fun InflationScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("amount", "Amount today", prefix = "₹ "), Field("rate", "Inflation (per year)", suffix = "%", default = "6"), Field("years", "Years")),
    note = "Uses one average rate for every year. Real price rises vary.",
) { i ->
    val (future, worth) = Investments.inflation(i.num("amount"), i.num("rate"), i.num("years"))
    listOf(
        ResultLine("Cost in ${num(i.num("years"), 1)} years", rs(future), emphasized = true),
        ResultLine("What ${rs(i.num("amount"))} will buy then (in today's money)", rs(worth)),
    )
}

@Composable
internal fun GratuityScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("salary", "Last monthly basic + DA", prefix = "₹ "), Field("years", "Years of service", decimal = false), Field("months", "Extra months", decimal = false, default = "0")),
    note = "For employers covered by the Payment of Gratuity Act: 15 days' pay (÷ 26 working days) per year. Needs 5 years' service in most cases. Capped at ₹20 lakh.",
) { i ->
    val (g, counted) = Investments.gratuity(i.num("salary"), i.int("years"), i.int("months"))
    listOf(ResultLine("Gratuity", rs(g), emphasized = true), ResultLine("Years counted", counted.toString()),
        ResultLine("Eligible", if (counted >= 5) "Yes, 5 years or more" else "Usually not: under 5 years"))
}

// ================================================================ business, health, maths

@Composable
internal fun ProfitScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("cost", "Cost price", prefix = "₹ "),
        Field("sell", "Selling price", prefix = "₹ ", visible = { it.choice("mode") == "price" }),
        Field("margin", "Target margin", suffix = "%", visible = { it.choice("mode") == "margin" })),
    choices = listOf(Choice("mode", listOf("price", "margin"), { if (it == "price") "Find profit" else "Find price" })),
) { i ->
    val cost = i.num("cost")
    val sell = if (i.choice("mode") == "price") i.num("sell") else Business.priceForMargin(cost, i.num("margin"))
    val r = Business.profit(cost, sell)
    listOfNotNull(
        if (i.choice("mode") == "margin") ResultLine("Selling price", rs(sell), emphasized = true) else null,
        ResultLine(if (r.profit >= 0) "Profit" else "Loss", rs(Math.abs(r.profit)), emphasized = i.choice("mode") == "price"),
        ResultLine("Margin (on selling price)", pctText(r.marginPercent)),
        ResultLine("Markup (on cost)", pctText(r.markupPercent)),
    )
}

@Composable
internal fun BmrScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("weight", "Weight", suffix = "kg"), Field("height", "Height", suffix = "cm"), Field("age", "Age", suffix = "years", decimal = false)),
    choices = listOf(Choice("sex", Sex.entries.map { it.name }, { Sex.valueOf(it).label }), Choice("activity", Activity.entries.map { it.name }, { Activity.valueOf(it).label }, Activity.LIGHT.name)),
    note = "Mifflin–St Jeor estimate for adults. Not medical advice; needs vary from person to person.",
) { i ->
    val bmr = Body.bmr(Sex.valueOf(i.choice("sex")), i.num("weight"), i.num("height"), i.int("age"))
    val tdee = bmr * Activity.valueOf(i.choice("activity")).factor
    listOf(
        ResultLine("Calories to maintain weight", "${num(tdee, 0)} kcal/day", emphasized = true),
        ResultLine("Basal metabolic rate", "${num(bmr, 0)} kcal/day"),
        ResultLine("Mild weight loss (about 0.25 kg a week)", "${num(tdee - 275, 0)} kcal/day"),
        ResultLine("Weight loss (about 0.5 kg a week)", "${num(tdee - 550, 0)} kcal/day"),
    )
}

@Composable
internal fun NumberBaseScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("value", "Number", text = true, default = "255")),
    choices = listOf(Choice("base", NumberBases.BASES.map { it.toString() }, { when (it) { "2" -> "Binary"; "8" -> "Octal"; "10" -> "Decimal"; else -> "Hex" } }, "10")),
    primaryLabel = "Convert",
) { i ->
    val v = NumberBases.parse(i.raw("value"), i.choice("base").toInt())
    listOf(
        ResultLine("Decimal", NumberBases.format(v, 10), emphasized = i.choice("base") != "10"),
        ResultLine("Binary", NumberBases.format(v, 2)),
        ResultLine("Octal", NumberBases.format(v, 8)),
        ResultLine("Hex", NumberBases.format(v, 16), emphasized = i.choice("base") == "10"),
    )
}

@Composable
internal fun RomanScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("value", "Number (1 to 3999)", decimal = false, visible = { it.choice("dir") == "toRoman" }),
        Field("roman", "Roman numeral", text = true, visible = { it.choice("dir") == "fromRoman" })),
    choices = listOf(Choice("dir", listOf("toRoman", "fromRoman"), { if (it == "toRoman") "Number to Roman" else "Roman to number" })),
    primaryLabel = "Convert",
) { i ->
    if (i.choice("dir") == "toRoman") listOf(ResultLine("Roman numeral", RomanNumerals.toRoman(i.int("value")), emphasized = true))
    else listOf(ResultLine("Number", RomanNumerals.fromRoman(i.raw("roman")).toString(), emphasized = true))
}

@Composable
internal fun StatsScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("values", "Numbers", text = true, multiline = true, supporting = "Separate with commas, spaces or new lines")),
) { i ->
    val s = Statistics.of(Statistics.parse(i.raw("values")))
    listOfNotNull(
        ResultLine("Average (mean)", num(s.mean), emphasized = true),
        ResultLine("Median", num(s.median)),
        ResultLine("Mode", if (s.modes.isEmpty()) "None (no repeats)" else s.modes.joinToString(", ") { num(it) }),
        ResultLine("Count", s.count.toString()),
        ResultLine("Sum", num(s.sum)),
        ResultLine("Smallest · largest", "${num(s.min)} · ${num(s.max)}"),
        ResultLine("Range", num(s.max - s.min)),
        ResultLine("Standard deviation (population)", num(s.populationSd)),
        s.sampleSd?.let { ResultLine("Standard deviation (sample)", num(it)) },
    )
}

@Composable
internal fun GcdLcmScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("values", "Whole numbers", text = true, supporting = "For example 12, 18, 30")),
) { i ->
    val v = Divisors.parse(i.raw("values"))
    listOf(ResultLine("HCF / GCD", Divisors.gcd(v).toString(), emphasized = true), ResultLine("LCM", Divisors.lcm(v).toString()))
}

@Composable
internal fun QuadraticScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("a", "a (x²)", negative = true, default = "1"), Field("b", "b (x)", negative = true), Field("c", "c", negative = true)),
    primaryLabel = "Solve",
) { i ->
    val r = Quadratic.solve(i.num("a"), i.num("b"), i.num("c"))
    val roots = when (val x = r.roots) {
        is QuadraticRoots.Real -> if (x.x1 == x.x2) listOf(ResultLine("x (repeated root)", num(x.x1, 6), true))
            else listOf(ResultLine("x₁", num(x.x1, 6), true), ResultLine("x₂", num(x.x2, 6), true))
        is QuadraticRoots.Complex -> listOf(ResultLine("x₁", "${num(x.re, 6)} + ${num(x.im, 6)}i", true), ResultLine("x₂", "${num(x.re, 6)} − ${num(x.im, 6)}i", true))
    }
    roots + listOf(ResultLine("Discriminant (b² − 4ac)", num(r.discriminant, 6)), ResultLine("Vertex", "(${num(r.vertexX, 4)}, ${num(r.vertexY, 4)})"))
}

@Composable
internal fun SpeedScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("speed", "Speed", suffix = "km/h", visible = { it.choice("solve") != SdtSolve.SPEED.name }),
        Field("distance", "Distance", suffix = "km", visible = { it.choice("solve") != SdtSolve.DISTANCE.name }),
        Field("hours", "Time", suffix = "hours", supporting = "1.5 = 1 h 30 min", visible = { it.choice("solve") != SdtSolve.TIME.name })),
    choices = listOf(Choice("solve", SdtSolve.entries.map { it.name }, { "Find " + SdtSolve.valueOf(it).label.lowercase() })),
) { i ->
    val what = SdtSolve.valueOf(i.choice("solve"))
    val v = Motion.solve(what, i.opt("speed"), i.opt("distance"), i.opt("hours"))
    when (what) {
        SdtSolve.SPEED -> listOf(ResultLine("Speed", "${num(v, 2)} km/h", true), ResultLine("In m/s", "${num(v / 3.6, 2)} m/s"), ResultLine("In mph", "${num(v / 1.609344, 2)} mph"))
        SdtSolve.DISTANCE -> listOf(ResultLine("Distance", "${num(v, 2)} km", true), ResultLine("In miles", "${num(v / 1.609344, 2)} mi"))
        SdtSolve.TIME -> listOf(ResultLine("Time", Motion.hoursText(v), true), ResultLine("In hours", num(v, 3)))
    }
}

@Composable
internal fun CgpaScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("cgpa", "CGPA (out of 10)", visible = { it.choice("dir") == "toPct" }),
        Field("pct", "Percentage", suffix = "%", visible = { it.choice("dir") == "toCgpa" }),
        Field("factor", "Multiply by", default = "9.5", supporting = "9.5 for CBSE. Check your university's own factor")),
    choices = listOf(Choice("dir", listOf("toPct", "toCgpa"), { if (it == "toPct") "CGPA to %" else "% to CGPA" })),
    primaryLabel = "Convert",
) { i ->
    if (i.choice("dir") == "toPct") listOf(ResultLine("Percentage", pctText(Grades.cgpaToPercent(i.num("cgpa"), i.num("factor"))), true))
    else listOf(ResultLine("CGPA", num(Grades.percentToCgpa(i.num("pct"), i.num("factor")), 2), true))
}
