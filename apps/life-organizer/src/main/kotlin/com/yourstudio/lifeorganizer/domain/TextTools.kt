package com.yourstudio.lifeorganizer.domain

import java.security.SecureRandom
import kotlin.math.ceil
import kotlin.math.log2

data class TextStats(val words: Int, val characters: Int, val charactersNoSpaces: Int, val sentences: Int, val paragraphs: Int, val readingMinutes: Int, val speakingMinutes: Int)

object TextCounter {
    private const val READ_WPM = 230
    private const val SPEAK_WPM = 140
    private val Word = Regex("""[\p{L}\p{N}]+(?:['’\-][\p{L}\p{N}]+)*""")
    private val SentenceEnd = Regex("""[.!?।]+(?=\s|$)""")

    fun stats(text: String): TextStats {
        val words = Word.findAll(text).count()
        // Count user-perceived characters (emoji, Indic conjuncts) instead of UTF-16 units.
        val chars = graphemes(text)
        val noSpaces = graphemes(text.filterNot { it.isWhitespace() })
        val trimmed = text.trim()
        val sentences = if (trimmed.isEmpty()) 0 else SentenceEnd.findAll(trimmed).count().let { if (!SentenceEnd.containsMatchIn(trimmed.takeLast(1)) && words > 0) it + 1 else it }.coerceAtLeast(if (words > 0) 1 else 0)
        val paragraphs = trimmed.split(Regex("""\n\s*\n""")).count { it.isNotBlank() }
        return TextStats(words, chars, noSpaces, sentences, paragraphs,
            if (words == 0) 0 else ceil(words / READ_WPM.toDouble()).toInt(), if (words == 0) 0 else ceil(words / SPEAK_WPM.toDouble()).toInt())
    }

    private fun graphemes(s: String): Int {
        if (s.isEmpty()) return 0
        val it = java.text.BreakIterator.getCharacterInstance()
        it.setText(s)
        var n = 0
        while (it.next() != java.text.BreakIterator.DONE) n++
        return n
    }
}

data class PasswordOptions(val length: Int = 16, val upper: Boolean = true, val lower: Boolean = true, val digits: Boolean = true, val symbols: Boolean = true, val avoidAmbiguous: Boolean = false)

enum class Strength(val label: String) { VeryWeak("Very weak"), Weak("Weak"), Fair("Fair"), Strong("Strong"), VeryStrong("Very strong") }

/** Generates passwords with SecureRandom. Nothing is stored or sent anywhere. */
class PasswordGenerator(private val random: SecureRandom = SecureRandom()) {
    companion object {
        const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        const val LOWER = "abcdefghijklmnopqrstuvwxyz"
        const val DIGITS = "0123456789"
        const val SYMBOLS = "!@#$%^&*()-_=+[]{};:,.?/"
        private const val AMBIGUOUS = "Il1O0o"
        val LENGTH_RANGE = 6..64
    }

    fun pools(o: PasswordOptions): List<String> = buildList {
        if (o.upper) add(UPPER); if (o.lower) add(LOWER); if (o.digits) add(DIGITS); if (o.symbols) add(SYMBOLS)
    }.map { p -> if (o.avoidAmbiguous) p.filterNot { it in AMBIGUOUS } else p }

    /** Guarantees at least one character from every selected set, then shuffles (Fisher–Yates). */
    fun generate(o: PasswordOptions): String {
        require(o.length in LENGTH_RANGE) { "Length must be ${LENGTH_RANGE.first}–${LENGTH_RANGE.last}" }
        val pools = pools(o)
        require(pools.isNotEmpty()) { "Choose at least one character type" }
        val all = pools.joinToString("")
        val chars = CharArray(o.length)
        pools.forEachIndexed { i, p -> chars[i] = p[random.nextInt(p.length)] }
        for (i in pools.size until o.length) chars[i] = all[random.nextInt(all.length)]
        for (i in chars.indices.reversed()) { val j = random.nextInt(i + 1); val t = chars[i]; chars[i] = chars[j]; chars[j] = t }
        return String(chars)
    }

    /** Entropy of a random password from these options, in bits. */
    fun entropyBits(o: PasswordOptions): Double = o.length * log2(pools(o).joinToString("").length.coerceAtLeast(1).toDouble())

    fun strength(bits: Double): Strength = when {
        bits < 28 -> Strength.VeryWeak
        bits < 36 -> Strength.Weak
        bits < 60 -> Strength.Fair
        bits < 128 -> Strength.Strong
        else -> Strength.VeryStrong
    }
}
