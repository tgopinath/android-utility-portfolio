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
import androidx.compose.runtime.Composable
import com.yourstudio.shared.commonui.ToolContentProvider
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.tool.ToolCategory
import com.yourstudio.shared.core.tool.ToolDefinition

/**
 * Calculator Hub catalogue: all 15 tools from the spec.
 */
object CalculatorHubTools {
    val LOGO = Icons.Outlined.Calculate

    val Everyday = ToolCategory("everyday", "Everyday")
    val Money = ToolCategory("money", "Money & tax")
    val Converters = ToolCategory("convert", "Converters")
    val DateTime = ToolCategory("datetime", "Date & time")
    val Health = ToolCategory("health", "Health")
    val categories = listOf(Everyday, Money, Converters, DateTime, Health)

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
        ToolDefinition("currency", "Currency Converter", "Convert between rupees and 30 major currencies", Converters, Icons.Outlined.CurrencyExchange,
            keywords = listOf("exchange rate", "forex", "dollar", "usd", "euro", "pound", "inr", "rupee", "money"), featured = true),
        ToolDefinition("fuel", "Fuel Cost Calculator", "Fuel needed and cost for a trip", Everyday, Icons.Outlined.LocalGasStation,
            keywords = listOf("petrol", "diesel", "mileage", "trip", "travel", "journey", "car", "bike", "cng")),
        ToolDefinition("electricity", "Electricity Bill Calculator", "Estimate your bill from units and slab rates", Money, Icons.Outlined.ElectricBolt,
            keywords = listOf("power bill", "current bill", "units", "kwh", "tariff", "slab", "eb bill")),
        ToolDefinition("bmi", "BMI Calculator", "Body mass index with history of your measurements", Health, Icons.Outlined.MonitorWeight,
            keywords = listOf("weight", "height", "body mass", "obesity", "fitness", "health")),
        ToolDefinition("salary", "Salary Calculator", "Estimated take-home pay after PF, tax and deductions", Money, Icons.Outlined.Payments,
            keywords = listOf("ctc", "in hand", "take home", "net pay", "pf", "income tax", "hra", "payslip")),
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
        }
    }
}
