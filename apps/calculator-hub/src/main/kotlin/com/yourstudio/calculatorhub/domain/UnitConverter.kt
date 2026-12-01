package com.yourstudio.calculatorhub.domain

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** A unit is defined by how many base units it equals (exact where the definition is exact). */
data class MeasureUnit(val id: String, val label: String, val symbol: String, val toBase: BigDecimal)

enum class UnitCategory(val label: String) {
    Length("Length"), Weight("Weight"), Temperature("Temperature"), Area("Area"), Volume("Volume"),
    Speed("Speed"), Pressure("Pressure"), Energy("Energy"), Power("Power"), Data("Data storage"),
}

object UnitConverter {
    private val MC = MathContext(34, RoundingMode.HALF_EVEN)
    private fun u(id: String, label: String, symbol: String, toBase: String) = MeasureUnit(id, label, symbol, BigDecimal(toBase))

    // Base units: metre, kilogram, square metre, litre, m/s, pascal, joule, watt, byte. Temperature is affine (handled separately).
    val units: Map<UnitCategory, List<MeasureUnit>> = mapOf(
        UnitCategory.Length to listOf(
            u("mm", "Millimetre", "mm", "0.001"), u("cm", "Centimetre", "cm", "0.01"), u("m", "Metre", "m", "1"),
            u("km", "Kilometre", "km", "1000"), u("in", "Inch", "in", "0.0254"), u("ft", "Foot", "ft", "0.3048"),
            u("yd", "Yard", "yd", "0.9144"), u("mi", "Mile", "mi", "1609.344"), u("nmi", "Nautical mile", "nmi", "1852"),
        ),
        UnitCategory.Weight to listOf(
            u("mg", "Milligram", "mg", "0.000001"), u("g", "Gram", "g", "0.001"), u("kg", "Kilogram", "kg", "1"),
            u("t", "Tonne", "t", "1000"), u("quintal", "Quintal", "q", "100"), u("oz", "Ounce", "oz", "0.028349523125"),
            u("lb", "Pound", "lb", "0.45359237"), u("st", "Stone", "st", "6.35029318"), u("ct", "Carat", "ct", "0.0002"),
            u("tola", "Tola", "tola", "0.01166375"),
        ),
        UnitCategory.Temperature to listOf(u("c", "Celsius", "°C", "1"), u("f", "Fahrenheit", "°F", "1"), u("k", "Kelvin", "K", "1")),
        UnitCategory.Area to listOf(
            u("cm2", "Square centimetre", "cm²", "0.0001"), u("m2", "Square metre", "m²", "1"), u("km2", "Square kilometre", "km²", "1000000"),
            u("ft2", "Square foot", "ft²", "0.09290304"), u("yd2", "Square yard (gaj)", "yd²", "0.83612736"), u("acre", "Acre", "ac", "4046.8564224"),
            u("ha", "Hectare", "ha", "10000"), u("in2", "Square inch", "in²", "0.00064516"), u("mi2", "Square mile", "mi²", "2589988.110336"),
        ),
        UnitCategory.Volume to listOf(
            u("ml", "Millilitre", "ml", "0.001"), u("l", "Litre", "L", "1"), u("m3", "Cubic metre", "m³", "1000"),
            u("tsp", "Teaspoon (metric)", "tsp", "0.005"), u("tbsp", "Tablespoon (metric)", "tbsp", "0.015"), u("cup", "Cup (metric)", "cup", "0.25"),
            u("usgal", "US gallon", "US gal", "3.785411784"), u("ukgal", "UK gallon", "UK gal", "4.54609"),
            u("usfloz", "US fluid ounce", "US fl oz", "0.0295735295625"), u("ft3", "Cubic foot", "ft³", "28.316846592"),
        ),
        UnitCategory.Speed to listOf(
            u("mps", "Metre per second", "m/s", "1"), u("kmh", "Kilometre per hour", "km/h", "0.27777777777777777777777777777778"),
            u("mph", "Mile per hour", "mph", "0.44704"), u("kn", "Knot", "kn", "0.51444444444444444444444444444444"), u("fps", "Foot per second", "ft/s", "0.3048"),
        ),
        UnitCategory.Pressure to listOf(
            u("pa", "Pascal", "Pa", "1"), u("kpa", "Kilopascal", "kPa", "1000"), u("bar", "Bar", "bar", "100000"),
            u("atm", "Atmosphere", "atm", "101325"), u("psi", "Pound per sq. inch", "psi", "6894.757293168361"),
            u("mmhg", "Millimetre of mercury", "mmHg", "133.322387415"), u("hpa", "Hectopascal", "hPa", "100"),
        ),
        UnitCategory.Energy to listOf(
            u("j", "Joule", "J", "1"), u("kj", "Kilojoule", "kJ", "1000"), u("cal", "Calorie", "cal", "4.184"),
            u("kcal", "Kilocalorie", "kcal", "4184"), u("wh", "Watt-hour", "Wh", "3600"), u("kwh", "Kilowatt-hour (unit)", "kWh", "3600000"),
            u("btu", "BTU", "BTU", "1055.05585262"), u("ev", "Electronvolt", "eV", "1.602176634e-19"),
        ),
        UnitCategory.Power to listOf(
            u("w", "Watt", "W", "1"), u("kw", "Kilowatt", "kW", "1000"), u("mw", "Megawatt", "MW", "1000000"),
            u("hp", "Horsepower (metric)", "PS", "735.49875"), u("hpi", "Horsepower (imperial)", "hp", "745.69987158227022"),
            u("btuh", "BTU per hour", "BTU/h", "0.29307107017222"), u("ton", "Ton of refrigeration", "TR", "3516.8528420667"),
        ),
        UnitCategory.Data to listOf(
            u("bit", "Bit", "bit", "0.125"), u("b", "Byte", "B", "1"),
            u("kb", "Kilobyte", "kB", "1000"), u("mb", "Megabyte", "MB", "1000000"), u("gb", "Gigabyte", "GB", "1000000000"), u("tb", "Terabyte", "TB", "1000000000000"),
            u("kib", "Kibibyte", "KiB", "1024"), u("mib", "Mebibyte", "MiB", "1048576"), u("gib", "Gibibyte", "GiB", "1073741824"), u("tib", "Tebibyte", "TiB", "1099511627776"),
        ),
    )

    /** Starting from/to pair for each category: the conversion people most often need. */
    val defaults: Map<UnitCategory, Pair<String, String>> = mapOf(
        UnitCategory.Length to ("m" to "ft"), UnitCategory.Weight to ("kg" to "lb"), UnitCategory.Temperature to ("c" to "f"),
        UnitCategory.Area to ("ft2" to "m2"), UnitCategory.Volume to ("l" to "ml"), UnitCategory.Speed to ("kmh" to "mph"),
        UnitCategory.Pressure to ("bar" to "psi"), UnitCategory.Energy to ("kcal" to "kj"), UnitCategory.Power to ("kw" to "hp"),
        UnitCategory.Data to ("gb" to "gib"),
    )

    fun convert(category: UnitCategory, value: BigDecimal, from: MeasureUnit, to: MeasureUnit): BigDecimal {
        if (category == UnitCategory.Temperature) return convertTemperature(value, from.id, to.id)
        return value.multiply(from.toBase, MC).divide(to.toBase, MC)
    }

    private val ZERO_K = BigDecimal("273.15")
    private val NINE_FIFTHS = BigDecimal("1.8")

    private fun convertTemperature(v: BigDecimal, from: String, to: String): BigDecimal {
        val celsius = when (from) { "f" -> v.subtract(BigDecimal(32)).divide(NINE_FIFTHS, MC); "k" -> v.subtract(ZERO_K); else -> v }
        require(celsius >= ZERO_K.negate()) { "That's below absolute zero" }
        return when (to) { "f" -> celsius.multiply(NINE_FIFTHS, MC).add(BigDecimal(32)); "k" -> celsius.add(ZERO_K); else -> celsius }
    }

    /** Up to 10 significant digits; scientific notation only for very small/large magnitudes. */
    fun format(v: BigDecimal): String {
        if (v.signum() == 0) return "0"
        val r = v.round(MathContext(10, RoundingMode.HALF_EVEN)).stripTrailingZeros()
        val abs = r.abs()
        return if (abs >= BigDecimal("1e15") || abs < BigDecimal("1e-6")) r.toString().replace("E+", "e").replace("E", "e") else r.toPlainString()
    }
}
