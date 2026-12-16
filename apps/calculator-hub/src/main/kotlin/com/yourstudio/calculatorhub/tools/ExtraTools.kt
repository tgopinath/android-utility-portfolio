package com.yourstudio.calculatorhub.tools

import androidx.compose.runtime.Composable
import com.yourstudio.calculatorhub.domain.Electrics
import com.yourstudio.calculatorhub.domain.Fitness
import com.yourstudio.calculatorhub.domain.Fraction
import com.yourstudio.calculatorhub.domain.Geometry
import com.yourstudio.calculatorhub.domain.HomeCalc
import com.yourstudio.calculatorhub.domain.MoreInvestments
import com.yourstudio.calculatorhub.domain.Motion
import com.yourstudio.calculatorhub.domain.Primes
import com.yourstudio.calculatorhub.domain.Ratios
import com.yourstudio.calculatorhub.domain.Sex
import com.yourstudio.calculatorhub.domain.Shape2D
import com.yourstudio.calculatorhub.domain.Shape3D
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.format.NumberFormats
import com.yourstudio.shared.designsystem.component.ResultLine

private fun money(v: Double) = NumberFormats.rupees(v, if (Math.abs(v) >= 1000) 0 else 2)
private fun n(v: Double, places: Int = 4) = NumberFormats.decimal(v, places)
private fun pct(v: Double) = NumberFormats.percent(v, 2)
private const val MARKET = "Assumes the same return every year. Market-linked returns aren't guaranteed and can be lower."

// ================================================================ savings & loans

@Composable
internal fun PpfScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("yearly", "Yearly deposit", prefix = "₹ ", supporting = "₹500 to ₹1,50,000"), Field("rate", "Interest rate", suffix = "%", default = "7.1",
        supporting = "Set by the government each quarter; check the current rate"), Field("years", "Years", decimal = false, default = "15", supporting = "15, or extended in 5-year blocks")),
    note = "Deposit made by the 5th of April each year; interest compounded yearly. Assumes today's rate for the whole term.",
) { i ->
    val r = MoreInvestments.ppf(i.num("yearly"), i.num("rate"), i.int("years"))
    listOf(ResultLine("Maturity value", money(r.maturity), true), ResultLine("Total deposited", money(r.invested)), ResultLine("Interest earned", money(r.gain)))
}

@Composable
internal fun SwpScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("corpus", "Total investment", prefix = "₹ "), Field("monthly", "Withdrawal per month", prefix = "₹ "),
        Field("rate", "Expected return (per year)", suffix = "%", default = "8"), Field("years", "Time period", suffix = "years")),
    note = "Withdrawals at the start of each month; the rest grows monthly. $MARKET",
) { i ->
    val r = MoreInvestments.swp(i.num("corpus"), i.num("monthly"), i.num("rate"), i.num("years"))
    listOfNotNull(
        ResultLine("Balance at the end", money(r.finalBalance), true),
        ResultLine("Total withdrawn", money(r.withdrawn)),
        if (r.ranOut) ResultLine("Money runs out after", "${r.monthsLasted} months") else null,
    )
}

@Composable
internal fun StepUpSipScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("monthly", "Starting monthly SIP", prefix = "₹ "), Field("step", "Increase every year", suffix = "%", default = "10"),
        Field("rate", "Expected return (per year)", suffix = "%", default = "12"), Field("years", "Time period", suffix = "years", decimal = false)),
    note = "The SIP goes up once every 12 months. Instalments at the start of each month, compounded monthly. $MARKET",
) { i ->
    val r = MoreInvestments.stepUpSip(i.num("monthly"), i.num("step"), i.num("rate"), i.int("years"))
    listOf(ResultLine("Maturity value", money(r.maturity), true), ResultLine("Amount invested", money(r.invested)), ResultLine("Estimated returns", money(r.gain)))
}

@Composable
internal fun LoanAmountScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("emi", "EMI you can pay", prefix = "₹ "), Field("rate", "Interest rate (per year)", suffix = "%"), Field("years", "Tenure", suffix = "years")),
    note = "Reducing-balance loan, as banks use for EMIs. Banks also look at income, age and credit score.",
) { i ->
    val months = Math.round(i.num("years") * 12).toInt()
    val p = MoreInvestments.loanForEmi(i.num("emi"), i.num("rate"), months)
    val paid = i.num("emi") * months
    listOf(ResultLine("Loan you can take", money(p), true), ResultLine("Total you repay", money(paid)), ResultLine("Total interest", money(paid - p)))
}

@Composable
internal fun BreakEvenScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("fixed", "Fixed costs", prefix = "₹ ", supporting = "Rent, salaries and other costs that don't change with sales"),
        Field("price", "Selling price per unit", prefix = "₹ "), Field("variable", "Cost per unit", prefix = "₹ ")),
) { i ->
    val r = MoreInvestments.breakEven(i.num("fixed"), i.num("price"), i.num("variable"))
    listOf(ResultLine("Units to break even", n(Math.ceil(r.units - 1e-9), 0), true), ResultLine("Sales to break even", money(r.revenue)),
        ResultLine("Contribution per unit", money(r.contribution)))
}

@Composable
internal fun UnitPriceScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("pa", "Pack A price", prefix = "₹ "), Field("qa", "Pack A size", supporting = "Grams, ml or pieces: use the same unit for both"),
        Field("pb", "Pack B price", prefix = "₹ "), Field("qb", "Pack B size")),
    primaryLabel = "Compare",
) { i ->
    val r = MoreInvestments.unitPrice(i.num("pa"), i.num("qa"), i.num("pb"), i.num("qb"))
    listOf(
        ResultLine("Better buy", when (r.cheaper) { 0 -> "Same price"; 1 -> "Pack A"; else -> "Pack B" }, true),
        ResultLine("Pack A per unit", "₹" + n(r.perUnitA, 4)),
        ResultLine("Pack B per unit", "₹" + n(r.perUnitB, 4)),
        ResultLine("The dearer pack costs more by", pct(r.savingPercent)),
    )
}

// ================================================================ health

@Composable
internal fun BodyFatScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("height", "Height", suffix = "cm"), Field("neck", "Neck", suffix = "cm"), Field("waist", "Waist", suffix = "cm", supporting = "At the navel"),
        Field("hip", "Hip", suffix = "cm", visible = { it.choice("sex") == Sex.FEMALE.name })),
    choices = listOf(Choice("sex", Sex.entries.map { it.name }, { Sex.valueOf(it).label })),
    note = "US Navy tape-measure method. An estimate, not medical advice.",
) { i ->
    val sex = Sex.valueOf(i.choice("sex"))
    val bf = Fitness.bodyFatNavy(sex, i.num("height"), i.num("neck"), i.num("waist"), if (sex == Sex.FEMALE) i.num("hip") else null)
    require(bf in 2.0..70.0) { "Those measurements give an unlikely result; check them" }
    listOf(ResultLine("Body fat", pct(bf), true), ResultLine("Category", Fitness.bodyFatCategory(sex, bf)))
}

@Composable
internal fun IdealWeightScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("height", "Height", suffix = "cm")),
    choices = listOf(Choice("sex", Sex.entries.map { it.name }, { Sex.valueOf(it).label })),
    note = "Formulas made for adults. They ignore build and muscle, so treat them as a rough guide, not medical advice.",
) { i ->
    val w = Fitness.idealWeight(Sex.valueOf(i.choice("sex")), i.num("height"))
    listOf(
        ResultLine("Healthy BMI range", "${n(w.bmiLow, 1)} – ${n(w.bmiHigh, 1)} kg", true),
        ResultLine("Devine formula", "${n(w.devine, 1)} kg"),
        ResultLine("Robinson formula", "${n(w.robinson, 1)} kg"),
        ResultLine("Miller formula", "${n(w.miller, 1)} kg"),
        ResultLine("Hamwi formula", "${n(w.hamwi, 1)} kg"),
    )
}

@Composable
internal fun PaceScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("km", "Distance", suffix = "km"), Field("h", "Hours", decimal = false, default = "0"), Field("m", "Minutes", decimal = false), Field("s", "Seconds", decimal = false, default = "0")),
) { i ->
    val secs = i.int("h") * 3600.0 + i.int("m") * 60.0 + i.int("s")
    val p = Fitness.pace(i.num("km"), secs)
    listOf(ResultLine("Pace", "${Fitness.clock(p.secondsPerKm)} per km", true), ResultLine("Speed", "${n(p.kmh, 2)} km/h"),
        ResultLine("Pace per mile", Fitness.clock(p.secondsPerMile)), ResultLine("Total time", Motion.hoursText(secs / 3600)))
}

// ================================================================ maths

private val FractionOps = mapOf("+" to "Add", "−" to "Subtract", "×" to "Multiply", "÷" to "Divide")

@Composable
internal fun FractionScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("a", "First fraction", text = true, default = "1/2", supporting = "Like 3/4 or 1 1/2"), Field("b", "Second fraction", text = true, default = "1/3")),
    choices = listOf(Choice("op", FractionOps.keys.toList(), { "$it ${FractionOps.getValue(it)}" })),
) { i ->
    val a = Fraction.parse(i.raw("a")); val b = Fraction.parse(i.raw("b"))
    val r = when (i.choice("op")) { "+" -> a + b; "−" -> a - b; "×" -> a * b; else -> a / b }
    listOf(ResultLine("$a ${i.choice("op")} $b", r.toString(), true), ResultLine("Mixed number", r.mixed()), ResultLine("Decimal", n(r.toDouble(), 8)))
}

@Composable
internal fun RatioScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("a", "A"), Field("b", "B"), Field("c", "C", visible = { it.choice("mode") == "solve" })),
    choices = listOf(Choice("mode", listOf("solve", "simplify"), { if (it == "solve") "A : B = C : ?" else "Simplify A : B" })),
) { i ->
    if (i.choice("mode") == "solve") {
        val x = Ratios.solve(i.num("a"), i.num("b"), i.num("c"))
        listOf(ResultLine("?", n(x, 6), true), ResultLine("Proportion", "${n(i.num("a"))} : ${n(i.num("b"))} = ${n(i.num("c"))} : ${n(x, 6)}"))
    } else {
        val (x, y) = Ratios.simplify(i.num("a"), i.num("b"))
        listOf(ResultLine("Simplest form", "$x : $y", true), ResultLine("As 1 : n", "1 : ${n(y.toDouble() / x, 4)}"))
    }
}

@Composable
internal fun PrimeScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("n", "Whole number", decimal = false)), primaryLabel = "Check",
) { i ->
    val v = NumberFormats.parse(i.raw("n"))?.toLong() ?: throw IllegalArgumentException("Enter a whole number")
    val f = Primes.factorise(v)
    val prime = f.size == 1 && f[0].second == 1
    listOf(ResultLine("Prime?", if (prime) "Yes, $v is prime" else "No", true), ResultLine("Prime factors", Primes.format(f)),
        ResultLine("Number of divisors", Primes.divisorCount(f).toString()))
}

@Composable
internal fun AreaScreen(host: ToolHost) = FormCalculator(host,
    listOf(
        Field("a", "Size", supporting = "Use one unit (cm, m, ft) for every size"),
        Field("b", "Second size", visible = { it.choice("shape") !in listOf(Shape2D.SQUARE.name, Shape2D.CIRCLE.name) }),
        Field("c", "Third size", visible = { it.choice("shape") in listOf(Shape2D.TRIANGLE.name, Shape2D.TRAPEZIUM.name) }),
    ),
    choices = listOf(Choice("shape", Shape2D.entries.map { it.name }, { Shape2D.valueOf(it).label })),
    note = "Square: side. Rectangle: length, width. Circle: radius. Triangle: three sides. Trapezium: the two parallel sides, then the height. Ellipse: the two semi-axes.",
) { i ->
    val s = Shape2D.valueOf(i.choice("shape"))
    val m = Geometry.area(s, i.num("a"), i.opt("b") ?: 0.0, i.opt("c") ?: 0.0)
    listOfNotNull(ResultLine("Area", "${n(m.main, 4)} sq units", true),
        m.other?.let { ResultLine(if (s == Shape2D.CIRCLE) "Circumference" else if (s == Shape2D.ELLIPSE) "Perimeter (Ramanujan)" else "Perimeter", "${n(it, 4)} units") })
}

@Composable
internal fun VolumeScreen(host: ToolHost) = FormCalculator(host,
    listOf(
        Field("a", "Size", supporting = "Use one unit for every size"),
        Field("b", "Second size", visible = { it.choice("shape") in listOf(Shape3D.CUBOID.name, Shape3D.CYLINDER.name, Shape3D.CONE.name) }),
        Field("c", "Third size", visible = { it.choice("shape") == Shape3D.CUBOID.name }),
    ),
    choices = listOf(Choice("shape", Shape3D.entries.map { it.name }, { Shape3D.valueOf(it).label })),
    note = "Cube: side. Cuboid: length, width, height. Cylinder and cone: radius, then height. Sphere: radius.",
) { i ->
    val m = Geometry.volume(Shape3D.valueOf(i.choice("shape")), i.num("a"), i.opt("b") ?: 0.0, i.opt("c") ?: 0.0)
    listOf(ResultLine("Volume", "${n(m.main, 4)} cubic units", true), ResultLine("Surface area", "${n(m.other ?: 0.0, 4)} sq units"))
}

@Composable
internal fun PythagorasScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("a", "Side a"), Field("b", "Side b"), Field("c", "Hypotenuse c")),
    note = "Fill in any two sides and leave the third empty.", primaryLabel = "Solve",
) { i ->
    val t = Geometry.rightTriangle(i.opt("a"), i.opt("b"), i.opt("c"))
    listOf(ResultLine("a · b · c", "${n(t.a, 4)} · ${n(t.b, 4)} · ${n(t.c, 4)}", true), ResultLine("Angle opposite a", "${n(t.angleA, 2)}°"),
        ResultLine("Angle opposite b", "${n(t.angleB, 2)}°"), ResultLine("Area", n(t.area, 4)))
}

// ================================================================ science & home

@Composable
internal fun OhmScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("v", "Voltage", suffix = "V"), Field("i", "Current", suffix = "A"), Field("r", "Resistance", suffix = "Ω")),
    note = "Fill in any two and leave the third empty. V = I × R, P = V × I.", primaryLabel = "Solve",
) { i ->
    val o = Electrics.ohm(i.opt("v"), i.opt("i"), i.opt("r"))
    listOf(ResultLine("Voltage", "${n(o.volts, 4)} V", i.opt("v") == null), ResultLine("Current", "${n(o.amps, 4)} A", i.opt("i") == null),
        ResultLine("Resistance", "${n(o.ohms, 4)} Ω", i.opt("r") == null), ResultLine("Power", "${n(o.watts, 4)} W"))
}

@Composable
internal fun DownloadTimeScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("size", "File size"), Field("speed", "Connection speed", suffix = "Mbps")),
    choices = listOf(Choice("unit", listOf("MB", "GB"), { it })),
    note = "1 GB = 1,000 MB and 1 byte = 8 bits. Real downloads are often slower than the plan speed.",
) { i ->
    val mb = i.num("size") * if (i.choice("unit") == "GB") 1000 else 1
    val s = HomeCalc.downloadSeconds(mb, i.num("speed"))
    listOf(ResultLine("Download time", Fitness.clock(s), true), ResultLine("In minutes", n(s / 60, 2)))
}

@Composable
internal fun PaintScreen(host: ToolHost) = FormCalculator(host,
    listOf(Field("l", "Room length", suffix = "m"), Field("w", "Room width", suffix = "m"), Field("h", "Wall height", suffix = "m", default = "3"),
        Field("open", "Doors and windows", suffix = "m²", default = "4"), Field("coats", "Coats", decimal = false, default = "2"),
        Field("cover", "Coverage per litre", suffix = "m²", default = "10", supporting = "Printed on the tin"), Field("tin", "Tin size", suffix = "litres", default = "4")),
    note = "Walls only, not the ceiling. Buy a little extra for touch-ups.",
) { i ->
    val p = HomeCalc.paint(i.num("l"), i.num("w"), i.num("h"), i.num("open"), i.int("coats"), i.num("cover"))
    listOf(ResultLine("Paint needed", "${n(p.litres, 1)} litres", true), ResultLine("Tins to buy", HomeCalc.tins(p.litres, i.num("tin")).toString()),
        ResultLine("Wall area", "${n(p.area, 1)} m²"))
}
