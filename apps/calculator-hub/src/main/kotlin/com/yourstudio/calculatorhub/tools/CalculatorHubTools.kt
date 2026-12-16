package com.yourstudio.calculatorhub.tools

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Discount
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.CurrencyExchange
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.ElectricBolt
import androidx.compose.material.icons.outlined.LocalGasStation
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.PriceChange
import androidx.compose.material.icons.outlined.WorkHistory
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.TextFormat
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Superscript
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.RequestQuote
import androidx.compose.material.icons.outlined.Balance
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.Scale
import androidx.compose.material.icons.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material.icons.outlined.SquareFoot
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.ChangeHistory
import androidx.compose.material.icons.outlined.ElectricalServices
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FormatPaint
import androidx.compose.runtime.Composable
import com.yourstudio.shared.commonui.ToolContentProvider
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.tool.ToolCategory
import com.yourstudio.shared.core.tool.ToolDefinition

/**
 * Calculator Hub catalogue: the 15 tools from the spec plus 37 added later (52 in all).
 */
object CalculatorHubTools {
    val LOGO = Icons.Outlined.Calculate

    val Everyday = ToolCategory("everyday", "Everyday")
    val Money = ToolCategory("money", "Money & tax")
    val Converters = ToolCategory("convert", "Converters")
    val DateTime = ToolCategory("datetime", "Date & time")
    val Health = ToolCategory("health", "Health")
    val Maths = ToolCategory("maths", "Maths & science")
    val Invest = ToolCategory("invest", "Savings & investing")
    val categories = listOf(Everyday, Maths, Money, Invest, Converters, DateTime, Health)

    val all = listOf(
        ToolDefinition("basic", "Basic Calculator", "Add, subtract, multiply, divide and percentages, with history", Everyday, Icons.Outlined.Calculate,
            keywords = listOf("calculator", "add", "plus", "minus", "multiply", "divide", "sum", "math"), featured = true),
        ToolDefinition("emi", "EMI Calculator", "Monthly instalment, total interest and repayment schedule for any loan", Money, Icons.Outlined.AccountBalance,
            keywords = listOf("loan", "home loan", "car loan", "personal loan", "interest", "amortisation", "amortization", "mortgage", "instalment"), featured = true),
        ToolDefinition("gst", "GST Calculator", "Add or remove GST with CGST, SGST and IGST split", Money, Icons.Outlined.ReceiptLong,
            keywords = listOf("tax", "cgst", "sgst", "igst", "invoice", "inclusive", "exclusive"), featured = true),
        ToolDefinition("discount", "Discount Calculator", "Sale price and savings, including extra discounts", Money, Icons.Outlined.Discount,
            keywords = listOf("sale", "offer", "off", "price", "savings", "coupon", "deal")),
        ToolDefinition("percentage", "Percentage Calculator", "Percent of a value, change, difference and original value", Everyday, Icons.Outlined.Percent,
            keywords = listOf("percent", "increase", "decrease", "growth", "marks", "ratio", "compare")),
        ToolDefinition("tip", "Tip Calculator", "Tip amount and each person's share of the bill", Everyday, Icons.Outlined.Restaurant,
            keywords = listOf("restaurant", "split", "bill", "service", "gratuity", "share")),
        ToolDefinition("age", "Age Calculator", "Exact age in years, months and days, and your next birthday", DateTime, Icons.Outlined.Cake,
            keywords = listOf("birthday", "dob", "date of birth", "born", "how old", "profile"), featured = true),
        ToolDefinition("date", "Date Calculator", "Days between dates, working days, and adding or subtracting days", DateTime, Icons.Outlined.DateRange,
            keywords = listOf("days between", "difference", "working days", "business days", "weekend", "countdown", "deadline", "add days")),
        ToolDefinition("time", "Time Calculator", "Add and subtract times, elapsed time and unit conversion", DateTime, Icons.Outlined.Schedule,
            keywords = listOf("hours", "minutes", "seconds", "duration", "elapsed", "clock", "24 hour", "12 hour")),
        ToolDefinition("units", "Unit Converter", "Length, weight, temperature, area, volume, speed and more", Converters, Icons.Outlined.Straighten,
            keywords = listOf("convert", "length", "weight", "temperature", "celsius", "fahrenheit", "area", "volume", "speed", "pressure", "energy", "power", "data", "kg", "pound", "km", "mile", "feet", "acre", "gb", "mb")),
        ToolDefinition("currency", "Currency Converter", "Convert between 160+ world currencies", Converters, Icons.Outlined.CurrencyExchange,
            keywords = listOf("exchange rate", "forex", "dollar", "usd", "euro", "pound", "inr", "rupee", "money"), featured = true),
        ToolDefinition("fuel", "Fuel Cost Calculator", "Fuel needed and cost for a trip", Everyday, Icons.Outlined.LocalGasStation,
            keywords = listOf("petrol", "diesel", "mileage", "trip", "travel", "journey", "car", "bike", "cng")),
        ToolDefinition("electricity", "Electricity Bill Calculator", "Estimate your bill from units and slab rates", Money, Icons.Outlined.ElectricBolt,
            keywords = listOf("power bill", "current bill", "units", "kwh", "tariff", "slab", "eb bill")),
        ToolDefinition("bmi", "BMI Calculator", "Body mass index with history of your measurements", Health, Icons.Outlined.MonitorWeight,
            keywords = listOf("weight", "height", "body mass", "obesity", "fitness", "health")),
        ToolDefinition("salary", "Salary Calculator", "Estimated take-home pay after PF, tax and deductions", Money, Icons.Outlined.Payments,
            keywords = listOf("ctc", "in hand", "take home", "net pay", "pf", "income tax", "hra", "payslip")),
        ToolDefinition("scientific", "Scientific Calculator", "Trig, logs, powers, roots, factorials and memory, in degrees or radians", Maths, Icons.Outlined.Functions,
            keywords = listOf("sin", "cos", "tan", "log", "ln", "power", "root", "square root", "factorial", "trigonometry", "radian", "degree", "exponent", "scientific"), featured = true),
        ToolDefinition("graph", "Graph Plotter", "Draw y = f(x), zoom, pan and read values", Maths, Icons.Outlined.ShowChart,
            keywords = listOf("graph", "plot", "function", "curve", "parabola", "equation", "chart", "y=")),
        ToolDefinition("quadratic", "Quadratic Solver", "Roots of ax² + bx + c = 0, including complex roots", Maths, Icons.Outlined.Superscript,
            keywords = listOf("quadratic", "equation", "roots", "discriminant", "solve", "algebra")),
        ToolDefinition("stats", "Average & Statistics", "Mean, median, mode, range and standard deviation", Maths, Icons.Outlined.BarChart,
            keywords = listOf("average", "mean", "median", "mode", "standard deviation", "variance", "statistics")),
        ToolDefinition("gcdlcm", "HCF & LCM", "Highest common factor and lowest common multiple", Maths, Icons.Outlined.Tag,
            keywords = listOf("hcf", "gcd", "lcm", "factor", "multiple", "divisor")),
        ToolDefinition("numbase", "Number Base Converter", "Binary, octal, decimal and hex", Converters, Icons.Outlined.Numbers,
            keywords = listOf("binary", "hex", "hexadecimal", "octal", "decimal", "base", "programmer")),
        ToolDefinition("roman", "Roman Numerals", "Numbers to Roman numerals and back", Converters, Icons.Outlined.TextFormat,
            keywords = listOf("roman", "numeral", "mcm", "xiv", "convert")),
        ToolDefinition("sip", "SIP Calculator", "What a monthly SIP could grow to", Invest, Icons.Outlined.TrendingUp,
            keywords = listOf("sip", "mutual fund", "systematic investment", "monthly investment", "returns", "wealth"), featured = true),
        ToolDefinition("lumpsum", "Lump Sum Calculator", "Growth of a one-off investment", Invest, Icons.Outlined.Insights,
            keywords = listOf("lumpsum", "one time", "one-off", "investment", "returns", "compound")),
        ToolDefinition("fd", "FD Calculator", "Fixed deposit maturity and interest", Invest, Icons.Outlined.Savings,
            keywords = listOf("fd", "fixed deposit", "bank", "maturity", "interest", "term deposit")),
        ToolDefinition("rd", "RD Calculator", "Recurring deposit maturity and interest", Invest, Icons.Outlined.EventRepeat,
            keywords = listOf("rd", "recurring deposit", "post office", "monthly deposit", "maturity")),
        ToolDefinition("interest", "Simple & Compound Interest", "Interest on a sum over time, simple or compound", Invest, Icons.Outlined.AccountBalanceWallet,
            keywords = listOf("simple interest", "compound interest", "si", "ci", "principal", "rate")),
        ToolDefinition("cagr", "CAGR Calculator", "Average yearly growth between two values", Invest, Icons.Outlined.TrendingUp,
            keywords = listOf("cagr", "growth rate", "annual return", "compound annual")),
        ToolDefinition("inflation", "Inflation Calculator", "Future cost and what your money will be worth", Invest, Icons.Outlined.PriceChange,
            keywords = listOf("inflation", "future value", "purchasing power", "price rise", "cost of living")),
        ToolDefinition("gratuity", "Gratuity Calculator", "Gratuity on leaving a job, under the Gratuity Act", Money, Icons.Outlined.WorkHistory,
            keywords = listOf("gratuity", "resignation", "retirement", "service", "basic", "da")),
        ToolDefinition("profit", "Profit & Margin", "Profit, margin and markup, or the price for a target margin", Money, Icons.Outlined.Storefront,
            keywords = listOf("profit", "loss", "margin", "markup", "selling price", "cost price", "business")),
        ToolDefinition("bmr", "Calorie & BMR Calculator", "Daily calories to maintain or lose weight", Health, Icons.Outlined.LocalFireDepartment,
            keywords = listOf("calorie", "bmr", "tdee", "diet", "weight loss", "kcal", "metabolism")),
        ToolDefinition("speed", "Speed, Distance & Time", "Find any one from the other two", Everyday, Icons.Outlined.Speed,
            keywords = listOf("speed", "distance", "time", "km/h", "travel", "velocity")),
        ToolDefinition("cgpa", "CGPA to Percentage", "Convert CGPA to percentage and back", Everyday, Icons.Outlined.School,
            keywords = listOf("cgpa", "gpa", "percentage", "cbse", "marks", "grade")),
        ToolDefinition("ppf", "PPF Calculator", "Public Provident Fund maturity over 15 years or more", Invest, Icons.Outlined.Savings,
            keywords = listOf("ppf", "public provident fund", "tax saving", "80c", "post office")),
        ToolDefinition("swp", "SWP Calculator", "How long monthly withdrawals from an investment last", Invest, Icons.Outlined.Payments,
            keywords = listOf("swp", "systematic withdrawal", "monthly income", "pension", "retirement")),
        ToolDefinition("stepup", "Step-up SIP Calculator", "SIP that grows by a set percent every year", Invest, Icons.Outlined.TrendingUp,
            keywords = listOf("step up", "top up", "increasing sip", "sip")),
        ToolDefinition("loanamount", "Borrowing Power from EMI", "How big a loan an EMI you can afford will cover", Money, Icons.Outlined.RequestQuote,
            keywords = listOf("eligibility", "affordability", "how much can i borrow", "borrow")),
        ToolDefinition("breakeven", "Break-even Calculator", "Units and sales needed to cover your costs", Money, Icons.Outlined.Balance,
            keywords = listOf("break even", "breakeven", "fixed cost", "variable cost", "contribution", "business")),
        ToolDefinition("unitprice", "Unit Price Compare", "Which pack is cheaper per gram, ml or piece", Everyday, Icons.Outlined.ShoppingCart,
            keywords = listOf("unit price", "price per kg", "compare", "cheaper", "value", "grocery", "shopping")),
        ToolDefinition("bodyfat", "Body Fat Calculator", "Body fat percent from tape measurements", Health, Icons.Outlined.Accessibility,
            keywords = listOf("body fat", "fat percentage", "navy method", "waist", "fitness")),
        ToolDefinition("idealweight", "Ideal Weight Calculator", "Healthy weight range for your height", Health, Icons.Outlined.Scale,
            keywords = listOf("ideal weight", "healthy weight", "target weight", "devine", "height")),
        ToolDefinition("pace", "Running Pace Calculator", "Pace per km and mile, and speed, from distance and time", Health, Icons.Outlined.DirectionsRun,
            keywords = listOf("pace", "running", "marathon", "5k", "10k", "jogging", "min per km")),
        ToolDefinition("fraction", "Fraction Calculator", "Add, subtract, multiply and divide fractions", Maths, Icons.Outlined.Calculate,
            keywords = listOf("fraction", "numerator", "denominator", "mixed number", "simplify")),
        ToolDefinition("ratio", "Ratio & Proportion", "Solve a : b = c : x, or simplify a ratio", Maths, Icons.Outlined.CompareArrows,
            keywords = listOf("ratio", "proportion", "rule of three", "scale", "simplify")),
        ToolDefinition("prime", "Prime Checker & Factors", "Is it prime? Its prime factors and divisors", Maths, Icons.Outlined.Pin,
            keywords = listOf("prime", "factor", "factorisation", "factorization", "divisors", "composite")),
        ToolDefinition("area", "Area & Perimeter", "Square, rectangle, circle, triangle, trapezium and ellipse", Maths, Icons.Outlined.SquareFoot,
            keywords = listOf("area", "perimeter", "circumference", "circle", "triangle", "square feet", "plot")),
        ToolDefinition("volume", "Volume & Surface Area", "Cube, cuboid, cylinder, sphere and cone", Maths, Icons.Outlined.ViewInAr,
            keywords = listOf("volume", "surface area", "cylinder", "sphere", "cone", "cube", "capacity")),
        ToolDefinition("pythagoras", "Right Triangle Solver", "Missing side and angles with Pythagoras", Maths, Icons.Outlined.ChangeHistory,
            keywords = listOf("pythagoras", "hypotenuse", "right angle", "triangle", "trigonometry")),
        ToolDefinition("ohm", "Ohm's Law Calculator", "Voltage, current, resistance and power", Maths, Icons.Outlined.ElectricalServices,
            keywords = listOf("ohm", "voltage", "current", "resistance", "watts", "power", "electrical")),
        ToolDefinition("download", "Download Time Calculator", "How long a file takes at your internet speed", Everyday, Icons.Outlined.Download,
            keywords = listOf("download", "internet speed", "mbps", "file size", "bandwidth", "gb")),
        ToolDefinition("paint", "Paint Calculator", "Litres and tins of paint for a room's walls", Everyday, Icons.Outlined.FormatPaint,
            keywords = listOf("paint", "wall", "litres", "coats", "room", "home improvement")),
    )
}

object CalculatorHubContent : ToolContentProvider {
    @Composable
    override fun Content(toolId: String, host: ToolHost) {
        when (toolId) {
            "basic" -> BasicCalculatorScreen(host)
            "emi" -> EmiScreen(host)
            "gst" -> GstScreen(host)
            "discount" -> DiscountScreen(host)
            "percentage" -> PercentageScreen(host)
            "tip" -> TipScreen(host)
            "age" -> AgeScreen(host)
            "date" -> DateScreen(host)
            "time" -> TimeScreen(host)
            "units" -> UnitConverterScreen(host)
            "currency" -> CurrencyScreen(host)
            "fuel" -> FuelScreen(host)
            "electricity" -> ElectricityScreen(host)
            "bmi" -> BmiScreen(host)
            "salary" -> SalaryScreen(host)
            "scientific" -> ScientificScreen(host)
            "graph" -> GraphScreen(host)
            "quadratic" -> QuadraticScreen(host)
            "stats" -> StatsScreen(host)
            "gcdlcm" -> GcdLcmScreen(host)
            "numbase" -> NumberBaseScreen(host)
            "roman" -> RomanScreen(host)
            "sip" -> SipScreen(host)
            "lumpsum" -> LumpsumScreen(host)
            "fd" -> FdScreen(host)
            "rd" -> RdScreen(host)
            "interest" -> InterestScreen(host)
            "cagr" -> CagrScreen(host)
            "inflation" -> InflationScreen(host)
            "gratuity" -> GratuityScreen(host)
            "profit" -> ProfitScreen(host)
            "bmr" -> BmrScreen(host)
            "speed" -> SpeedScreen(host)
            "cgpa" -> CgpaScreen(host)
            "ppf" -> PpfScreen(host)
            "swp" -> SwpScreen(host)
            "stepup" -> StepUpSipScreen(host)
            "loanamount" -> LoanAmountScreen(host)
            "breakeven" -> BreakEvenScreen(host)
            "unitprice" -> UnitPriceScreen(host)
            "bodyfat" -> BodyFatScreen(host)
            "idealweight" -> IdealWeightScreen(host)
            "pace" -> PaceScreen(host)
            "fraction" -> FractionScreen(host)
            "ratio" -> RatioScreen(host)
            "prime" -> PrimeScreen(host)
            "area" -> AreaScreen(host)
            "volume" -> VolumeScreen(host)
            "pythagoras" -> PythagorasScreen(host)
            "ohm" -> OhmScreen(host)
            "download" -> DownloadTimeScreen(host)
            "paint" -> PaintScreen(host)
        }
    }
}
