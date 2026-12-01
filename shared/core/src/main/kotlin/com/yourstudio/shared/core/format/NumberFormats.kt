package com.yourstudio.shared.core.format

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** Number and money formatting shared by every app. */
object NumberFormats {

    /** Indian digit grouping: 12,34,56,789.50 */
    fun indian(value: BigDecimal, maxFractionDigits: Int = 2, minFractionDigits: Int = 0): String {
        val scaled = value.setScale(maxFractionDigits, RoundingMode.HALF_EVEN).stripTrailingZerosSafe()
        val negative = scaled.signum() < 0
        val plain = scaled.abs().toPlainString()
        val intPart = plain.substringBefore('.')
        var frac = plain.substringAfter('.', "")
        while (frac.length < minFractionDigits) frac += "0"
        val grouped = if (intPart.length <= 3) intPart else {
            val last3 = intPart.takeLast(3)
            val rest = intPart.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
            "$rest,$last3"
        }
        return (if (negative) "-" else "") + grouped + if (frac.isNotEmpty()) ".$frac" else ""
    }

    fun rupees(value: BigDecimal, fractionDigits: Int = 2): String =
        "₹" + indian(value, fractionDigits, minFractionDigits = fractionDigits)

    fun rupees(value: Double, fractionDigits: Int = 2): String = rupees(BigDecimal.valueOf(value), fractionDigits)

    /** General decimal formatting with the device locale's grouping. */
    fun decimal(value: Double, maxFractionDigits: Int = 4, locale: Locale = Locale.getDefault()): String {
        if (value.isNaN() || value.isInfinite()) return "—"
        val df = DecimalFormat("#,##0." + "#".repeat(maxFractionDigits.coerceAtLeast(1)), DecimalFormatSymbols.getInstance(locale))
        df.roundingMode = RoundingMode.HALF_EVEN
        return df.format(value)
    }

    fun percent(value: Double, maxFractionDigits: Int = 2): String = decimal(value, maxFractionDigits) + "%"

    /** Parses user input such as "1,23,456.7" or " 12 ". Returns null when it is not a number. */
    fun parse(input: String): BigDecimal? {
        val cleaned = input.trim().replace(",", "").replace("₹", "").replace(" ", "")
        if (cleaned.isEmpty() || cleaned == "-" || cleaned == ".") return null
        return cleaned.toBigDecimalOrNull()
    }

    private fun BigDecimal.stripTrailingZerosSafe(): BigDecimal =
        if (signum() == 0) BigDecimal.ZERO else stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }
}
