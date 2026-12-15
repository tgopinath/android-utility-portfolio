package com.yourstudio.phonetoolkit

import com.yourstudio.phonetoolkit.domain.Bytes
import com.yourstudio.phonetoolkit.domain.ColorMath
import com.yourstudio.phonetoolkit.domain.CompassMath
import com.yourstudio.phonetoolkit.domain.Durations
import com.yourstudio.phonetoolkit.domain.LevelMath
import com.yourstudio.phonetoolkit.domain.Rgb
import com.yourstudio.phonetoolkit.domain.RulerMath
import com.yourstudio.phonetoolkit.domain.RulerUnit
import com.yourstudio.phonetoolkit.domain.SoundMath
import com.yourstudio.phonetoolkit.domain.SpeedMath
import com.yourstudio.phonetoolkit.domain.StorageMath
import com.yourstudio.phonetoolkit.domain.StorageSlice
import com.yourstudio.phonetoolkit.domain.UsageEvent
import com.yourstudio.phonetoolkit.domain.UsageMath
import com.yourstudio.phonetoolkit.domain.VibrationPatterns
import com.yourstudio.phonetoolkit.domain.WifiBand
import com.yourstudio.phonetoolkit.domain.WifiMath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class FormatTest {
    init { Locale.setDefault(Locale.US) }
    @Test fun bytes() {
        assertEquals("512 B", Bytes.format(512))
        assertEquals("1.50 MB", Bytes.format(1_500_000))
        assertEquals("12.3 GB", Bytes.format(12_300_000_000))
        assertEquals("128 GB", Bytes.format(128_000_000_000))
    }
    @Test fun durations() {
        assertEquals("2 h 05 m", Durations.short(125 * 60_000L))
        assertEquals("14 m", Durations.short(14 * 60_000L + 59_000))
        assertEquals("< 1 m", Durations.short(30_000))
        assertEquals("0 m", Durations.short(0))
    }
}

class SpeedMathTest {
    @Test fun mbps() = assertEquals(80.0, SpeedMath.mbps(10_000_000, 1_000_000_000), 1e-9) // 10 MB in 1 s = 80 Mbit/s
    @Test fun medianAndJitter() {
        assertEquals(20.0, SpeedMath.median(listOf(30.0, 10.0, 20.0)), 1e-9)
        assertEquals(15.0, SpeedMath.median(listOf(10.0, 20.0)), 1e-9)
        assertEquals(10.0, SpeedMath.jitter(listOf(10.0, 20.0, 10.0)), 1e-9)
        assertEquals(0.0, SpeedMath.jitter(listOf(10.0)), 1e-9)
    }
    @Test fun serverTimingIgnoresMissing() {
        assertEquals(19.0, SpeedMath.serverMillis("cfSpeedEdge;dur=2, cfSpeedWorker;dur=17"), 1e-9)
        assertEquals(0.0, SpeedMath.serverMillis(null), 1e-9)
        assertEquals(0.0, SpeedMath.serverMillis("cfL4;desc=x"), 1e-9)
    }
    @Test fun verdictBands() {
        assertTrue(SpeedMath.verdict(150.0).startsWith("Very fast"))
        assertTrue(SpeedMath.verdict(1.0).startsWith("Slow"))
    }
}

class WifiMathTest {
    @Test fun channels() {
        assertEquals(1, WifiMath.channel(2412)); assertEquals(6, WifiMath.channel(2437)); assertEquals(14, WifiMath.channel(2484))
        assertEquals(36, WifiMath.channel(5180)); assertEquals(149, WifiMath.channel(5745))
        assertEquals(1, WifiMath.channel(5955)); assertEquals(2, WifiMath.channel(5935))
        assertEquals(WifiBand.B6, WifiMath.band(6115)); assertNull(WifiMath.channel(60480))
    }
    @Test fun signal() {
        assertEquals(4, WifiMath.bars(-50)); assertEquals(1, WifiMath.bars(-85)); assertEquals(0, WifiMath.bars(-95))
        assertEquals(100, WifiMath.percent(-40)); assertEquals(50, WifiMath.percent(-75)); assertEquals(0, WifiMath.percent(-110))
    }
    @Test fun security() {
        assertEquals("WPA2/WPA3", WifiMath.security("[WPA2-PSK-CCMP][RSN-SAE-CCMP][ESS]"))
        assertEquals("WPA3", WifiMath.security("[RSN-SAE-CCMP][ESS]"))
        assertEquals("WPA2", WifiMath.security("[WPA2-PSK-CCMP][ESS]"))
        assertEquals("Open", WifiMath.security("[ESS]"))
    }
    @Test fun overlappingChannelsOn24GHz() {
        val others = listOf(1 to WifiBand.B2_4, 3 to WifiBand.B2_4, 6 to WifiBand.B2_4, 11 to WifiBand.B2_4, 36 to WifiBand.B5)
        assertEquals(3, WifiMath.congestion(3, WifiBand.B2_4, others)) // 1, 3 and 6 overlap channel 3
        assertEquals(1, WifiMath.congestion(36, WifiBand.B5, others))
    }
}

class UsageMathTest {
    private fun e(pkg: String, type: Int, t: Long, cls: String = "A") = UsageEvent(pkg, cls, type, t)

    @Test fun simpleSession() {
        val r = UsageMath.foreground(listOf(e("yt", 1, 100), e("yt", 2, 400)), 0, 1000)
        assertEquals(300L, r["yt"])
    }
    @Test fun activitySwitchInsideAppIsOneSession() {
        // B resumes before A pauses (normal Android order): no gap, no double count.
        val r = UsageMath.foreground(listOf(e("app", 1, 0, "A"), e("app", 1, 100, "B"), e("app", 2, 110, "A"), e("app", 2, 500, "B")), 0, 1000)
        assertEquals(500L, r["app"])
    }
    @Test fun screenOffEndsSession() {
        val r = UsageMath.foreground(listOf(e("chat", 1, 0), UsageEvent("", "", UsageMath.SCREEN_OFF, 250)), 0, 1000)
        assertEquals(250L, r["chat"])
    }
    @Test fun clippedToWindowAndStillOpen() {
        val r = UsageMath.foreground(listOf(e("maps", 1, -500), e("news", 1, 900)), 0, 1000)
        assertEquals(1000L, r["maps"]) // opened before the window, still open at the end
        assertEquals(100L, r["news"])
    }
    @Test fun pauseWithoutResumeIgnored() = assertTrue(UsageMath.foreground(listOf(e("x", 2, 10)), 0, 100).isEmpty())
}

class StorageMathTest {
    @Test fun warning() {
        assertNull(StorageMath.warning(128_000_000_000, 40_000_000_000))
        assertTrue(StorageMath.warning(128_000_000_000, 9_000_000_000)!!.startsWith("Storage is getting low"))
        assertTrue(StorageMath.warning(64_000_000_000, 500_000_000)!!.startsWith("Storage is almost full"))
    }
    @Test fun slicesFillRemainder() {
        val s = StorageMath.slices(100, 40, listOf(StorageSlice("Apps", 30), StorageSlice("Photos", 10), StorageSlice("Audio", 0)))
        assertEquals(listOf("Apps" to 30L, "Photos" to 10L, "System & other" to 20L), s.map { it.label to it.bytes })
    }
}

class LevelAndCompassTest {
    private val g = 9.81
    @Test fun flatIsZero() {
        val t = LevelMath.flat(0.0, 0.0, g)
        assertEquals(0.0, t.x, 1e-9); assertEquals(0.0, t.y, 1e-9)
        assertEquals(0.0, LevelMath.inclination(0.0, 0.0, g), 1e-9)
    }
    @Test fun tiltedTenDegrees() {
        val r = Math.toRadians(10.0)
        assertEquals(10.0, LevelMath.flat(g * Math.sin(r), 0.0, g * Math.cos(r)).x, 1e-6)
    }
    @Test fun edgeAngles() {
        assertEquals(0.0, LevelMath.edgeAngle(0.0, g), 1e-9) // upright portrait
        assertEquals(90.0, LevelMath.edgeAngle(g, 0.0), 1e-9) // landscape
        assertEquals(2.0, LevelMath.offLevel(92.0), 1e-9)
        assertEquals(-3.0, LevelMath.offLevel(357.0), 1e-9)
        assertEquals(-1.0, LevelMath.offLevel(-1.0), 1e-9)
        assertTrue(LevelMath.isLevel(0.4)); assertFalse(LevelMath.isLevel(0.6))
    }
    @Test fun compass() {
        assertEquals(350.0, CompassMath.normalize(-10.0), 1e-9)
        assertEquals("N", CompassMath.cardinal(355.0)); assertEquals("NE", CompassMath.cardinal(40.0)); assertEquals("W", CompassMath.cardinal(271.0))
        // Smoothing across north goes the short way: 350 -> 10 moves forward to 353, not back towards 180.
        assertEquals(353.0, CompassMath.smooth(350.0, 10.0, 0.15), 1e-9)
        assertTrue(CompassMath.interference(120.0)); assertFalse(CompassMath.interference(45.0))
    }
}

class SoundMathTest {
    @Test fun fullScaleSquareIsZeroDbfs() = assertEquals(0.0, SoundMath.dbfs(ShortArray(100) { if (it % 2 == 0) 32767 else -32768 }), 0.01)
    @Test fun halfAmplitudeIsMinusSix() = assertEquals(-6.02, SoundMath.dbfs(ShortArray(100) { if (it % 2 == 0) 16384 else -16384 }), 0.01)
    @Test fun silence() = assertEquals(-120.0, SoundMath.dbfs(ShortArray(10)), 1e-9)
    @Test fun offsetAndAverage() {
        assertEquals(60.0, SoundMath.approxDb(-30.0, 90.0), 1e-9)
        // Energy average of 60 and 80 dB is ~77 dB, not 70.
        assertEquals(77.04, SoundMath.energyAverage(listOf(60.0, 80.0)), 0.01)
    }
}

class ColorMathTest {
    @Test fun hexRoundTrip() {
        val c = Rgb(11, 114, 133)
        assertEquals("#0B7285", ColorMath.hex(c))
        assertEquals(c, ColorMath.parseHex("#0b7285")); assertEquals(Rgb(255, 0, 170), ColorMath.parseHex("f0a"))
        assertNull(ColorMath.parseHex("12345")); assertEquals(c, ColorMath.fromArgb(ColorMath.toArgb(c)))
    }
    @Test fun hsl() {
        assertEquals(Triple(0, 100, 50), ColorMath.hsl(Rgb(255, 0, 0)))
        assertEquals(Triple(0, 0, 100), ColorMath.hsl(Rgb(255, 255, 255)))
        assertEquals(Triple(240, 100, 25), ColorMath.hsl(Rgb(0, 0, 128)))
    }
    @Test fun averageAndNames() {
        assertEquals(Rgb(100, 50, 0), ColorMath.average(intArrayOf(0xFFC86400.toInt(), 0xFF000000.toInt())))
        assertEquals("Red", ColorMath.nearestName(Rgb(230, 30, 40)))
        assertTrue(ColorMath.isLight(Rgb(250, 250, 200))); assertFalse(ColorMath.isLight(Rgb(20, 20, 60)))
    }
}

class RulerAndVibrationTest {
    @Test fun ruler() {
        assertEquals(400.0 / 25.4, RulerMath.pxPerMm(400f), 1e-9)
        assertEquals(1.05, RulerMath.calibrationFromCard(85.60 * 400 / 25.4 * 1.05, 400f), 1e-9)
        assertEquals("2.5 cm", RulerMath.format(25.0, RulerUnit.Cm).replace(',', '.'))
        assertEquals("1.00 in", RulerMath.format(25.4, RulerUnit.Inch).replace(',', '.'))
    }
    @Test fun amplitudesScale() {
        assertArrayEquals(intArrayOf(0, 128), VibrationPatterns.amplitudes(VibrationPatterns.Continuous, 0.5f))
        assertEquals(VibrationPatterns.Ramp.timings.size, VibrationPatterns.amplitudes(VibrationPatterns.Ramp, 1f).size)
        assertTrue(VibrationPatterns.all.all { it.timings.isNotEmpty() && it.totalMs > 0 })
    }
}

class MeasureMathTest {
    @Test fun metalDetector() {
        val m = com.yourstudio.phonetoolkit.domain.MetalMath
        assertEquals(50.0, m.magnitude(30f, 40f, 0f), 1e-9)
        assertEquals(25.0, m.delta(75.0, 50.0), 1e-9)
        assertFalse(m.detected(9.9, 10.0))
        assertTrue(m.detected(10.0, 10.0))
        assertEquals(0.5f, m.meter(15.0, 10.0), 1e-6f)
        assertEquals(1f, m.meter(500.0, 10.0), 0f)
        assertEquals(Long.MAX_VALUE, m.beepIntervalMs(5.0, 10.0))
        assertEquals(900L, m.beepIntervalMs(10.0, 10.0))
        assertEquals(120L, m.beepIntervalMs(100.0, 10.0))
    }

    @Test fun protractor() {
        val p = com.yourstudio.phonetoolkit.domain.ProtractorMath
        assertEquals(0.0, p.angleOf(100f, 100f, 200f, 100f), 1e-9)
        assertEquals(90.0, p.angleOf(100f, 100f, 100f, 0f), 1e-9)
        assertEquals(45.0, p.angleOf(100f, 100f, 150f, 50f), 1e-9)
        assertEquals(180.0, p.angleOf(100f, 100f, 0f, 100f), 1e-9)
        assertEquals(0.0, p.angleOf(100f, 100f, 150f, 120f), 1e-9)   // below the baseline snaps to the nearest end
        assertEquals(180.0, p.angleOf(100f, 100f, 50f, 120f), 1e-9)
        assertEquals(60.0, p.between(30.0, 90.0), 1e-9)
    }
}
