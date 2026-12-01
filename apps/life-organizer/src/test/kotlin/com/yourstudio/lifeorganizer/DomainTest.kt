package com.yourstudio.lifeorganizer

import com.yourstudio.shared.core.time.StreakMath
import com.yourstudio.lifeorganizer.domain.PasswordGenerator
import com.yourstudio.lifeorganizer.domain.PasswordOptions
import com.yourstudio.lifeorganizer.domain.QrPayloads
import com.yourstudio.lifeorganizer.domain.RichText
import com.yourstudio.lifeorganizer.domain.ScannedContent
import com.yourstudio.lifeorganizer.domain.ShoppingMath
import com.yourstudio.lifeorganizer.domain.Strength
import com.yourstudio.lifeorganizer.domain.TextCounter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class RichTextTest {
    @Test fun renderStripsMarkup() {
        assertEquals("•  buy milk\n☐  call mum\nbold and italic", RichText.render("- buy milk\n[ ] call mum\n**bold** and _italic_").text)
    }
    @Test fun plainForSearch() = assertEquals("Title\nitem\nsome bold", RichText.plain("# Title\n- item\nsome **bold**"))
    @Test fun snakeCaseIsNotItalic() = assertEquals("file_name_here", RichText.plain("file_name_here"))
    @Test fun wrapSelection() = assertEquals("a **bc** d", RichText.wrap("a bc d", 2, 4, "**").first)
    @Test fun toggleLinePrefix() {
        val (t1, _) = RichText.toggleLinePrefix("one\ntwo", 5, "- ")
        assertEquals("one\n- two", t1)
        assertEquals("one\ntwo", RichText.toggleLinePrefix(t1, 7, "- ").first)
        assertEquals("one\n# two", RichText.toggleLinePrefix(t1, 7, "# ").first)
    }
    @Test fun toggleTask() = assertEquals("[x] a\n[ ] b", RichText.toggleTask("[ ] a\n[ ] b", 0))
}

class TextCounterTest {
    @Test fun counts() {
        val s = TextCounter.stats("Hello world. How are you?\n\nI'm fine — thanks!")
        assertEquals(8, s.words) // Hello world How are you I.m fine thanks
        assertEquals(3, s.sentences)
        assertEquals(2, s.paragraphs)
        assertEquals(1, s.readingMinutes)
    }
    @Test fun empty() = assertEquals(0, TextCounter.stats("   ").let { it.words + it.sentences + it.paragraphs + it.readingMinutes })
    @Test fun graphemesNotCodeUnits() {
        assertEquals(1, TextCounter.stats("👍🏽").characters)
        // Devanagari conjuncts and vowel signs join into clusters, so fewer characters than UTF-16 units.
        assertTrue(TextCounter.stats("नमस्ते").characters < "नमस्ते".length)
    }
    @Test fun noSpaces() = assertEquals(8, TextCounter.stats("ab cd\nef gh").charactersNoSpaces)
    @Test fun sentenceWithoutFinalPunctuation() = assertEquals(2, TextCounter.stats("One. Two").sentences)
}

class PasswordGeneratorTest {
    private val g = PasswordGenerator()
    @Test fun lengthAndClasses() = repeat(200) {
        val p = g.generate(PasswordOptions(length = 8))
        assertEquals(8, p.length)
        assertTrue(p.any { it in PasswordGenerator.UPPER } && p.any { it in PasswordGenerator.LOWER } && p.any { it in PasswordGenerator.DIGITS } && p.any { it in PasswordGenerator.SYMBOLS })
    }
    @Test fun onlyDigits() = assertTrue(g.generate(PasswordOptions(12, false, false, true, false)).all { it.isDigit() })
    @Test fun avoidAmbiguous() = repeat(100) { assertFalse(g.generate(PasswordOptions(40, avoidAmbiguous = true)).any { it in "Il1O0o" }) }
    @Test fun noTypeSelected() { assertThrows(IllegalArgumentException::class.java) { g.generate(PasswordOptions(12, false, false, false, false)) } }
    @Test fun distinct() = assertNotEquals(g.generate(PasswordOptions()), g.generate(PasswordOptions()))
    @Test fun entropy() {
        assertEquals(16 * kotlin.math.log2(86.0), g.entropyBits(PasswordOptions()), 1e-9)
        assertEquals(Strength.Strong, g.strength(g.entropyBits(PasswordOptions())))
        assertEquals(Strength.VeryWeak, g.strength(g.entropyBits(PasswordOptions(6, false, false, true, false))))
    }
}

class QrPayloadsTest {
    @Test fun wifiEscapesAndRoundTrips() {
        val raw = QrPayloads.wifi("Home;Net", "p@ss:word\\1", QrPayloads.WifiSecurity.WPA, hidden = true)
        assertEquals("WIFI:T:WPA;S:Home\\;Net;P:p@ss\\:word\\\\1;H:true;;", raw)
        val parsed = ScannedContent.parse(raw) as ScannedContent.Wifi
        assertEquals("Home;Net", parsed.ssid); assertEquals("p@ss:word\\1", parsed.password); assertTrue(parsed.hidden)
    }
    @Test fun openWifiHasNoPassword() = assertEquals("WIFI:T:nopass;S:Cafe;;", QrPayloads.wifi("Cafe", "ignored", QrPayloads.WifiSecurity.None, false))
    @Test fun email() = assertEquals("mailto:a@b.in?subject=Hi%20there", QrPayloads.email("a@b.in", "Hi there", ""))
    @Test fun phone() = assertEquals("tel:+919876543210", QrPayloads.phone("+91 98765-43210"))
    @Test fun url() { assertEquals("https://example.com", QrPayloads.url("example.com")); assertTrue(QrPayloads.isValidUrl("example.com")); assertFalse(QrPayloads.isValidUrl("hello")) }
    @Test fun parseKinds() {
        assertTrue(ScannedContent.parse("https://x.org/a") is ScannedContent.Url)
        assertTrue(ScannedContent.parse("javascript:alert(1)") is ScannedContent.Text) // never treated as a link
        assertEquals("Asha", (ScannedContent.parse(QrPayloads.contact("Asha", "1", "", "")) as ScannedContent.Contact).name)
        assertEquals("a@b.in", (ScannedContent.parse("mailto:a@b.in?subject=x") as ScannedContent.Email).address)
    }
}

class HabitAndShoppingTest {
    private val today = LocalDate.parse("2026-11-27")
    private fun days(vararg back: Long) = back.map { today.minusDays(it) }.toSet()

    @Test fun streakIncludingToday() = assertEquals(3, StreakMath.stats(days(0, 1, 2, 4), today, today.minusDays(9)).current)
    @Test fun unfinishedTodayKeepsStreak() = assertEquals(2, StreakMath.stats(days(1, 2), today, today.minusDays(9)).current)
    @Test fun brokenStreak() = assertEquals(0, StreakMath.stats(days(2, 3), today, today.minusDays(9)).current)
    @Test fun longestAndPercent() {
        val s = StreakMath.stats(days(0, 5, 6, 7, 8), today, today.minusDays(9))
        assertEquals(4, s.longest); assertEquals(50, s.completionPercent)
    }
    @Test fun shoppingTotal() {
        assertEquals(BigDecimal("135.00"), ShoppingMath.total(listOf("2" to "50", "0.5 kg" to "70", "3" to "")))
        assertEquals(BigDecimal.ONE, ShoppingMath.quantity("a dozen"))
    }
}
