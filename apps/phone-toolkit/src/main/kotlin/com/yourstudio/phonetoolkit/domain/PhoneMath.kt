package com.yourstudio.phonetoolkit.domain

import java.util.Locale
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/** Byte sizes as people read them on phones (decimal units, like Android's own Settings). */
object Bytes {
    private val units = listOf("B", "KB", "MB", "GB", "TB")
    fun format(bytes: Long): String {
        if (bytes < 0) return "—"
        var v = bytes.toDouble(); var i = 0
        while (v >= 1000 && i < units.lastIndex) { v /= 1000; i++ }
        return when {
            i == 0 -> "$bytes B"
            v >= 100 -> String.format(Locale.getDefault(), "%.0f %s", v, units[i])
            v >= 10 -> String.format(Locale.getDefault(), "%.1f %s", v, units[i])
            else -> String.format(Locale.getDefault(), "%.2f %s", v, units[i])
        }
    }
}

/** Durations such as "2 h 05 m" or "14 m". */
object Durations {
    fun short(ms: Long): String {
        val totalMin = (ms / 60_000).coerceAtLeast(0)
        val h = totalMin / 60; val m = totalMin % 60
        return when {
            h > 0 -> String.format(Locale.getDefault(), "%d h %02d m", h, m)
            totalMin > 0 -> "$m m"
            ms > 0 -> "< 1 m"
            else -> "0 m"
        }
    }
}

// ---------------------------------------------------------------- speed test

object SpeedMath {
    /** Megabits per second from bytes moved over a period. */
    fun mbps(bytes: Long, nanos: Long): Double = if (nanos <= 0) 0.0 else bytes * 8.0 / (nanos / 1e9) / 1e6

    fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val s = values.sorted(); val n = s.size
        return if (n % 2 == 1) s[n / 2] else (s[n / 2 - 1] + s[n / 2]) / 2
    }

    /** Mean absolute difference between consecutive samples (the usual definition of jitter). */
    fun jitter(values: List<Double>): Double =
        if (values.size < 2) 0.0 else values.zipWithNext { a, b -> abs(b - a) }.average()

    /** Sum of the `dur=` values in a Server-Timing header: time the server spent before answering. */
    fun serverMillis(serverTiming: String?): Double =
        serverTiming?.split(',')?.sumOf { part -> Regex("dur=([0-9.]+)").find(part)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0 } ?: 0.0

    fun format(mbps: Double): String = when {
        mbps >= 100 -> String.format(Locale.getDefault(), "%.0f", mbps)
        mbps >= 10 -> String.format(Locale.getDefault(), "%.1f", mbps)
        else -> String.format(Locale.getDefault(), "%.2f", mbps)
    }

    /** Plain-language reading of a result. */
    fun verdict(downMbps: Double): String = when {
        downMbps >= 100 -> "Very fast — fine for 4K streaming and large downloads on several devices"
        downMbps >= 25 -> "Fast — HD/4K streaming and video calls"
        downMbps >= 8 -> "Good — HD streaming and video calls"
        downMbps >= 3 -> "Basic — browsing, music and SD video"
        else -> "Slow — pages and video may load slowly"
    }
}

// ---------------------------------------------------------------- wi-fi

enum class WifiBand(val label: String) { B2_4("2.4 GHz"), B5("5 GHz"), B6("6 GHz"), B60("60 GHz"), Unknown("—") }

object WifiMath {
    fun band(freqMhz: Int): WifiBand = when (freqMhz) {
        in 2400..2500 -> WifiBand.B2_4
        in 4900..5899 -> WifiBand.B5
        in 5925..7125 -> WifiBand.B6
        in 57000..71000 -> WifiBand.B60
        else -> WifiBand.Unknown
    }

    /** IEEE channel number from the centre frequency. */
    fun channel(freqMhz: Int): Int? = when (band(freqMhz)) {
        WifiBand.B2_4 -> if (freqMhz == 2484) 14 else (freqMhz - 2407) / 5
        WifiBand.B5 -> (freqMhz - 5000) / 5
        WifiBand.B6 -> if (freqMhz == 5935) 2 else (freqMhz - 5950) / 5
        else -> null
    }

    /** 0–4 bars, matching Android's status-bar thresholds closely enough for display. */
    fun bars(rssi: Int): Int = when {
        rssi >= -55 -> 4
        rssi >= -66 -> 3
        rssi >= -77 -> 2
        rssi >= -88 -> 1
        else -> 0
    }

    fun quality(rssi: Int): String = when (bars(rssi)) {
        4 -> "Excellent"; 3 -> "Good"; 2 -> "Fair"; 1 -> "Weak"; else -> "Very weak"
    }

    /** Rough signal percentage (-100 dBm = 0 %, -50 dBm = 100 %). */
    fun percent(rssi: Int): Int = ((rssi + 100) * 2).coerceIn(0, 100)

    /** Security from the scan-result capabilities string, e.g. "[WPA2-PSK-CCMP][RSN-SAE-CCMP][ESS]". */
    fun security(capabilities: String): String = when {
        "SAE" in capabilities && "PSK" in capabilities -> "WPA2/WPA3"
        "SAE" in capabilities -> "WPA3"
        "EAP" in capabilities -> "Enterprise"
        "WPA2" in capabilities || "RSN" in capabilities -> "WPA2"
        "WPA" in capabilities -> "WPA"
        "WEP" in capabilities -> "WEP (insecure)"
        "OWE" in capabilities -> "Enhanced open"
        else -> "Open"
    }

    /** How many other networks share (2.4 GHz: overlap within 4 channels) the given channel. */
    fun congestion(channel: Int, band: WifiBand, others: List<Pair<Int, WifiBand>>): Int =
        others.count { (c, b) -> b == band && if (band == WifiBand.B2_4) abs(c - channel) < 5 else c == channel }
}

// ---------------------------------------------------------------- usage (screen time)

/** One UsageEvents event reduced to what the maths needs. type: 1 = resumed/foreground, 2 = paused/background, 16 = screen off, 26 = shutdown. */
data class UsageEvent(val pkg: String, val cls: String, val type: Int, val time: Long)

object UsageMath {
    const val RESUMED = 1
    const val PAUSED = 2
    const val SCREEN_OFF = 16
    const val SHUTDOWN = 26

    /**
     * Foreground time per package between [start] and [end]. An app counts as in front while any of its
     * activities is resumed; screen-off and shutdown end every open session. Sessions already open at
     * [start] (resumed before it) are only counted from the first event the caller gives us.
     */
    fun foreground(events: List<UsageEvent>, start: Long, end: Long): Map<String, Long> {
        val open = HashMap<String, MutableSet<String>>()
        val since = HashMap<String, Long>()
        val total = HashMap<String, Long>()
        fun close(pkg: String, at: Long) {
            val s = since.remove(pkg) ?: return
            val from = maxOf(s, start); val to = minOf(at, end)
            if (to > from) total[pkg] = (total[pkg] ?: 0) + (to - from)
        }
        for (e in events.sortedBy { it.time }) {
            when (e.type) {
                RESUMED -> {
                    val set = open.getOrPut(e.pkg) { mutableSetOf() }
                    if (set.isEmpty()) since[e.pkg] = e.time
                    set += e.cls
                }
                PAUSED -> {
                    val set = open[e.pkg] ?: continue
                    set -= e.cls
                    if (set.isEmpty()) close(e.pkg, e.time)
                }
                SCREEN_OFF, SHUTDOWN -> { open.keys.toList().forEach { close(it, e.time) }; open.clear() }
            }
        }
        open.filterValues { it.isNotEmpty() }.keys.forEach { close(it, end) }
        return total.filterValues { it > 0 }
    }
}

// ---------------------------------------------------------------- storage

data class StorageSlice(val label: String, val bytes: Long)

object StorageMath {
    /** Warning text when free space is low, or null. Low = under 10 % or under 2 GB. */
    fun warning(total: Long, free: Long): String? {
        if (total <= 0) return null
        val pct = free * 100.0 / total
        return when {
            pct < 5 || free < 1_000_000_000L -> "Storage is almost full. Apps may stop updating and photos may fail to save."
            pct < 10 || free < 2_000_000_000L -> "Storage is getting low. Consider clearing large videos or unused apps."
            else -> null
        }
    }

    /** Category slices; whatever the categories don't explain becomes "System & other". */
    fun slices(total: Long, free: Long, known: List<StorageSlice>): List<StorageSlice> {
        val used = (total - free).coerceAtLeast(0)
        val listed = known.filter { it.bytes > 0 }
        val other = (used - listed.sumOf { it.bytes }).coerceAtLeast(0)
        return (listed.sortedByDescending { it.bytes } + StorageSlice("System & other", other)).filter { it.bytes > 0 }
    }
}

// ---------------------------------------------------------------- level & compass

data class Tilt(val x: Double, val y: Double)

object LevelMath {
    private fun deg(r: Double) = Math.toDegrees(r)

    /** Phone lying flat: tilt left/right (x) and forward/back (y) in degrees. */
    fun flat(gx: Double, gy: Double, gz: Double): Tilt =
        Tilt(deg(atan2(gx, sqrt(gy * gy + gz * gz))), deg(atan2(gy, sqrt(gx * gx + gz * gz))))

    /** Phone standing on an edge: rotation in the screen plane, 0° = upright portrait. -180..180. */
    fun edgeAngle(gx: Double, gy: Double): Double = deg(atan2(gx, gy))

    /** Deviation from the nearest of 0/90/180/270 — what a spirit level shows on an edge. */
    fun offLevel(angle: Double): Double {
        val a = ((angle % 90) + 90) % 90
        return if (a > 45) a - 90 else a
    }

    /** Angle between the screen and the horizontal (0° flat, 90° upright). */
    fun inclination(gx: Double, gy: Double, gz: Double): Double {
        val g = sqrt(gx * gx + gy * gy + gz * gz)
        return if (g == 0.0) 0.0 else deg(acos((gz / g).coerceIn(-1.0, 1.0)))
    }

    fun isLevel(value: Double, tolerance: Double = 0.5) = abs(value) <= tolerance
}

object CompassMath {
    fun normalize(deg: Double): Double = ((deg % 360) + 360) % 360

    /** Low-pass filter that goes the short way round (359° → 1° doesn't spin backwards). */
    fun smooth(previous: Double, next: Double, alpha: Double = 0.15): Double {
        var d = next - previous
        if (d > 180) d -= 360
        if (d < -180) d += 360
        return normalize(previous + alpha * d)
    }

    private val points = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    fun cardinal(deg: Double): String = points[((normalize(deg) + 22.5) / 45).toInt() % 8]

    /** Earth's field is roughly 25–65 µT; much more usually means a magnet or metal nearby. */
    fun interference(microTesla: Double): Boolean = microTesla > 70 || (microTesla in 0.1..20.0)
}

// ---------------------------------------------------------------- sound

object SoundMath {
    /** Default offset from dBFS to an approximate dB reading. Phone mics differ; users can adjust it. */
    const val DEFAULT_OFFSET = 90.0

    /** Root-mean-square level of 16-bit PCM in dB full scale (0 = loudest possible, negative below). */
    fun dbfs(samples: ShortArray, count: Int = samples.size): Double {
        if (count <= 0) return -120.0
        var sum = 0.0
        for (i in 0 until count) { val s = samples[i] / 32768.0; sum += s * s }
        val rms = sqrt(sum / count)
        return if (rms <= 0) -120.0 else (20 * log10(rms)).coerceAtLeast(-120.0)
    }

    fun approxDb(dbfs: Double, offset: Double = DEFAULT_OFFSET): Double = (dbfs + offset).coerceAtLeast(0.0)

    /** Energy average of dB readings (averaging the numbers directly under-reports loud moments). */
    fun energyAverage(dbs: List<Double>): Double =
        if (dbs.isEmpty()) 0.0 else 10 * log10(dbs.sumOf { Math.pow(10.0, it / 10) } / dbs.size)

    fun describe(db: Double): String = when {
        db < 30 -> "Very quiet — whisper, quiet bedroom"
        db < 50 -> "Quiet — library, quiet office"
        db < 65 -> "Moderate — normal conversation"
        db < 80 -> "Loud — busy street, vacuum cleaner"
        db < 95 -> "Very loud — heavy traffic, blender. Limit long exposure"
        else -> "Extremely loud — can harm hearing quickly"
    }
}

// ---------------------------------------------------------------- colour

data class Rgb(val r: Int, val g: Int, val b: Int)

object ColorMath {
    fun fromArgb(argb: Int) = Rgb((argb shr 16) and 0xFF, (argb shr 8) and 0xFF, argb and 0xFF)
    fun toArgb(c: Rgb): Int = (0xFF shl 24) or (c.r shl 16) or (c.g shl 8) or c.b
    fun hex(c: Rgb) = String.format(Locale.ROOT, "#%02X%02X%02X", c.r, c.g, c.b)
    fun rgb(c: Rgb) = "rgb(${c.r}, ${c.g}, ${c.b})"

    fun parseHex(text: String): Rgb? {
        val t = text.trim().removePrefix("#")
        val full = when (t.length) { 3 -> t.map { "$it$it" }.joinToString(""); 6 -> t; else -> return null }
        val v = full.toIntOrNull(16) ?: return null
        return fromArgb(v)
    }

    /** Hue 0–360, saturation and lightness 0–100. */
    fun hsl(c: Rgb): Triple<Int, Int, Int> {
        val r = c.r / 255.0; val g = c.g / 255.0; val b = c.b / 255.0
        val max = maxOf(r, g, b); val min = minOf(r, g, b); val l = (max + min) / 2
        if (max == min) return Triple(0, 0, (l * 100).roundToInt())
        val d = max - min
        val s = if (l > 0.5) d / (2 - max - min) else d / (max + min)
        val h = when (max) { r -> (g - b) / d + (if (g < b) 6 else 0); g -> (b - r) / d + 2; else -> (r - g) / d + 4 } * 60
        return Triple(h.roundToInt() % 360, (s * 100).roundToInt(), (l * 100).roundToInt())
    }

    fun hslText(c: Rgb) = hsl(c).let { (h, s, l) -> "hsl($h, $s%, $l%)" }

    /** Average of several pixels (camera noise makes single pixels jumpy). */
    fun average(pixels: IntArray): Rgb {
        if (pixels.isEmpty()) return Rgb(0, 0, 0)
        var r = 0L; var g = 0L; var b = 0L
        pixels.forEach { r += (it shr 16) and 0xFF; g += (it shr 8) and 0xFF; b += it and 0xFF }
        return Rgb((r / pixels.size).toInt(), (g / pixels.size).toInt(), (b / pixels.size).toInt())
    }

    /** Whether dark or light text reads better on this colour. */
    fun isLight(c: Rgb): Boolean = (0.299 * c.r + 0.587 * c.g + 0.114 * c.b) > 150

    private val names = listOf(
        "Black" to Rgb(0, 0, 0), "White" to Rgb(255, 255, 255), "Grey" to Rgb(128, 128, 128), "Silver" to Rgb(192, 192, 192),
        "Red" to Rgb(220, 20, 30), "Maroon" to Rgb(128, 0, 0), "Pink" to Rgb(255, 160, 190), "Magenta" to Rgb(220, 0, 200),
        "Orange" to Rgb(255, 140, 0), "Brown" to Rgb(140, 80, 30), "Beige" to Rgb(235, 220, 190), "Yellow" to Rgb(255, 220, 0),
        "Olive" to Rgb(128, 128, 0), "Lime" to Rgb(150, 220, 40), "Green" to Rgb(30, 140, 50), "Dark green" to Rgb(0, 80, 30),
        "Teal" to Rgb(0, 128, 128), "Cyan" to Rgb(0, 200, 220), "Sky blue" to Rgb(120, 190, 240), "Blue" to Rgb(30, 80, 220),
        "Navy" to Rgb(0, 0, 110), "Purple" to Rgb(120, 40, 160), "Lavender" to Rgb(190, 170, 230), "Gold" to Rgb(212, 175, 55),
        "Cream" to Rgb(255, 250, 220), "Peach" to Rgb(255, 200, 160), "Coral" to Rgb(255, 120, 90), "Mint" to Rgb(170, 240, 200),
    )

    /** Closest everyday colour name (simple RGB distance, good enough as a hint). */
    fun nearestName(c: Rgb): String = names.minBy { (_, n) ->
        val dr = c.r - n.r; val dg = c.g - n.g; val db = c.b - n.b; 2 * dr * dr + 4 * dg * dg + 3 * db * db
    }.first
}

// ---------------------------------------------------------------- ruler

enum class RulerUnit(val label: String, val mmPer: Double) { Cm("cm", 10.0), Inch("inch", 25.4) }

object RulerMath {
    /** ID-1 card size (bank cards, most ID cards). */
    const val CARD_WIDTH_MM = 85.60

    fun pxPerMm(dpi: Float, calibration: Double = 1.0): Double = dpi / 25.4 * calibration

    /** Calibration factor so that [cardPx] on screen equals a real card width. */
    fun calibrationFromCard(cardPx: Double, dpi: Float): Double = cardPx / (CARD_WIDTH_MM * dpi / 25.4)

    fun mm(px: Double, pxPerMm: Double): Double = if (pxPerMm <= 0) 0.0 else px / pxPerMm

    fun format(mm: Double, unit: RulerUnit): String = when (unit) {
        RulerUnit.Cm -> String.format(Locale.getDefault(), "%.1f cm", mm / 10)
        RulerUnit.Inch -> String.format(Locale.getDefault(), "%.2f in", mm / 25.4)
    }
}

// ---------------------------------------------------------------- vibration

/** A vibration pattern: alternating off/on durations in ms, with optional amplitudes (0–255) for each step. */
data class VibrationPattern(val name: String, val timings: LongArray, val amplitudes: IntArray? = null) {
    val totalMs: Long get() = timings.sum()
    override fun equals(other: Any?) = other is VibrationPattern && name == other.name
    override fun hashCode() = name.hashCode()
}

object VibrationPatterns {
    val Continuous = VibrationPattern("Continuous", longArrayOf(0, 1000))
    val Pulse = VibrationPattern("Pulse", longArrayOf(0, 200, 200))
    val Heartbeat = VibrationPattern("Heartbeat", longArrayOf(0, 100, 120, 160, 700))
    val Sos = VibrationPattern("SOS", longArrayOf(0, 150, 150, 150, 150, 150, 300, 450, 150, 450, 150, 450, 300, 150, 150, 150, 150, 150, 1000))
    val Ramp = VibrationPattern("Ramp", LongArray(11) { if (it == 0) 0L else 100L }, IntArray(11) { if (it == 0) 0 else (it * 25).coerceAtMost(255) })
    val Tick = VibrationPattern("Ticks", longArrayOf(0, 20, 480))
    val all = listOf(Continuous, Pulse, Heartbeat, Sos, Ramp, Tick)

    /** Scales a pattern's strength (amplitudes) by [intensity] 0..1; null amplitudes become a flat level. */
    fun amplitudes(p: VibrationPattern, intensity: Float): IntArray =
        (p.amplitudes ?: IntArray(p.timings.size) { if (it % 2 == 1) 255 else 0 })
            .map { (it * intensity.coerceIn(0f, 1f)).roundToLong().toInt().coerceIn(0, 255) }.toIntArray()
}

// ---------------------------------------------------------------- metal detector

/**
 * The metal detector reads the magnetometer. Ferrous metal (iron, steel, nickel) and magnets bend
 * the Earth's field near the phone; gold, silver, aluminium and copper barely change it.
 */
object MetalMath {
    fun magnitude(x: Float, y: Float, z: Float): Double = kotlin.math.sqrt((x * x + y * y + z * z).toDouble())

    /** Change from the reference taken when the user tapped "Set to zero" (or the first reading). */
    fun delta(current: Double, baseline: Double): Double = kotlin.math.abs(current - baseline)

    /** 0..1 for the meter: [threshold] sits at the middle, 3 × threshold fills it. */
    fun meter(delta: Double, threshold: Double): Float = (delta / (threshold * 3)).coerceIn(0.0, 1.0).toFloat()

    fun detected(delta: Double, threshold: Double) = delta >= threshold

    /** Beeps faster the stronger the change: 900 ms at the threshold down to 120 ms. */
    fun beepIntervalMs(delta: Double, threshold: Double): Long {
        if (delta < threshold) return Long.MAX_VALUE
        val k = ((delta - threshold) / (threshold * 4)).coerceIn(0.0, 1.0)
        return (900 - k * 780).toLong()
    }
}

// ---------------------------------------------------------------- protractor

object ProtractorMath {
    /** Angle in degrees (0..180, counter-clockwise from the right-hand baseline) of point (x, y) around centre (cx, cy), screen y down. */
    fun angleOf(cx: Float, cy: Float, x: Float, y: Float): Double {
        val a = Math.toDegrees(kotlin.math.atan2((cy - y).toDouble(), (x - cx).toDouble()))
        return when { a < 0 && a < -90 -> 180.0; a < 0 -> 0.0; else -> a }
    }

    /** The angle between two arms, always 0..180. */
    fun between(a: Double, b: Double): Double = kotlin.math.abs(a - b).let { if (it > 180) 360 - it else it }
}

// ---------------------------------------------------------------- camera measure

/** A point in metres in the AR world. */
data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length get() = sqrt(x * x + y * y + z * z)
}

enum class LengthUnit(val label: String) { CM("cm"), M("m"), INCH("in"), FT("ft") }

object MeasureMath {
    fun distance(a: Vec3, b: Vec3) = (a - b).length

    /** Length of the path through the points, in metres. */
    fun pathLength(points: List<Vec3>) = points.zipWithNext().sumOf { (a, b) -> distance(a, b) }

    /**
     * Area of the polygon through the points (m²), for points on one flat surface in any
     * orientation: half the length of the summed cross products (the 3D shoelace formula).
     */
    fun area(points: List<Vec3>): Double {
        if (points.size < 3) return 0.0
        val o = points[0]
        var s = Vec3(0.0, 0.0, 0.0)
        for (i in 1 until points.size - 1) s += (points[i] - o).cross(points[i + 1] - o)
        return s.length / 2
    }

    fun format(metres: Double, unit: LengthUnit): String = when (unit) {
        LengthUnit.CM -> String.format(Locale.getDefault(), "%.1f cm", metres * 100)
        LengthUnit.M -> String.format(Locale.getDefault(), "%.2f m", metres)
        LengthUnit.INCH -> String.format(Locale.getDefault(), "%.1f in", metres / 0.0254)
        LengthUnit.FT -> String.format(Locale.getDefault(), "%.2f ft", metres / 0.3048)
    }

    fun formatArea(m2: Double, unit: LengthUnit): String = when (unit) {
        LengthUnit.CM -> String.format(Locale.getDefault(), "%.0f cm²", m2 * 10_000)
        LengthUnit.M -> String.format(Locale.getDefault(), "%.2f m²", m2)
        LengthUnit.INCH -> String.format(Locale.getDefault(), "%.0f in²", m2 / (0.0254 * 0.0254))
        LengthUnit.FT -> String.format(Locale.getDefault(), "%.2f ft²", m2 / (0.3048 * 0.3048))
    }

    // ---- without AR: camera + tilt sensor ----

    /**
     * Elevation of the back camera's line of sight, in degrees (+ above the horizon, − below),
     * from the gravity sensor (x, y, z in device axes; the camera looks along −z).
     */
    fun cameraElevation(gx: Float, gy: Float, gz: Float): Double {
        val g = sqrt((gx * gx + gy * gy + gz * gz).toDouble())
        if (g < 1e-6) return 0.0
        return Math.toDegrees(kotlin.math.asin((-gz / g).coerceIn(-1.0, 1.0)))
    }

    /**
     * Distance along the floor to where the camera points, holding the phone [eyeHeight] metres up
     * and aiming at the object's base [baseElevation] degrees below the horizon: d = h / tan(θ).
     */
    fun groundDistance(eyeHeight: Double, baseElevation: Double): Double {
        require(eyeHeight > 0) { "Enter how high you hold the phone" }
        require(baseElevation < -2) { "Aim lower, at the bottom of the object where it meets the floor" }
        return eyeHeight / kotlin.math.tan(Math.toRadians(-baseElevation))
    }

    /** Height of the object's top, aimed at [topElevation] degrees, standing [distance] metres away. */
    fun objectHeight(eyeHeight: Double, distance: Double, topElevation: Double): Double {
        require(topElevation in -85.0..85.0) { "Aim at the top of the object" }
        val h = eyeHeight + distance * kotlin.math.tan(Math.toRadians(topElevation))
        require(h > 0) { "The top must be above the base" }
        return h
    }
}
