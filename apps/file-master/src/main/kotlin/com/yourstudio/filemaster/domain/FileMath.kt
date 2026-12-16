package com.yourstudio.filemaster.domain

import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ---------------------------------------------------------------- sizes

object Sizes {
    /** Decimal units, as Android's own storage screens use (1 kB = 1000 bytes). */
    fun format(bytes: Long, locale: Locale = Locale.getDefault()): String {
        if (bytes < 1000) return "$bytes B"
        val units = listOf("kB", "MB", "GB", "TB")
        var v = bytes.toDouble(); var i = -1
        while (v >= 1000 && i < units.lastIndex) { v /= 1000; i++ }
        return String.format(locale, if (v >= 100) "%.0f %s" else if (v >= 10) "%.1f %s" else "%.2f %s", v, units[i])
    }

    /** "−42%" style change from [before] to [after]; null when before is 0. */
    fun change(before: Long, after: Long): Int? = if (before <= 0) null else ((after - before) * 100.0 / before).roundToInt()
}

// ---------------------------------------------------------------- page ranges

object PageRanges {
    /**
     * Parses "1-3, 5, 8-" (1-based, inclusive; "8-" means to the end) into 0-based page indexes,
     * in the order written and without duplicates. Errors are human-readable.
     */
    fun parse(text: String, pageCount: Int): Result<List<Int>> {
        if (pageCount <= 0) return Result.failure(IllegalArgumentException("The document has no pages"))
        val parts = text.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return Result.failure(IllegalArgumentException("Enter pages, e.g. 1-3, 5"))
        val out = LinkedHashSet<Int>()
        for (p in parts) {
            val m = Regex("""^(\d+)?\s*[-–]\s*(\d+)?$""").find(p)
            val (a, b) = when {
                m != null -> (m.groupValues[1].toIntOrNull() ?: 1) to (m.groupValues[2].toIntOrNull() ?: pageCount)
                p.toIntOrNull() != null -> p.toInt() to p.toInt()
                else -> return Result.failure(IllegalArgumentException("“$p” isn't a page or range"))
            }
            if (a < 1 || b < 1 || a > pageCount || b > pageCount) return Result.failure(IllegalArgumentException("Pages go from 1 to $pageCount"))
            if (a <= b) (a..b).forEach { out += it - 1 } else (a downTo b).forEach { out += it - 1 }
        }
        return Result.success(out.toList())
    }

    /** 0-based indexes back to "1–3, 5". */
    fun format(indexes: List<Int>): String {
        if (indexes.isEmpty()) return ""
        val s = indexes.map { it + 1 }
        val out = mutableListOf<String>()
        var start = s[0]; var prev = s[0]
        for (x in s.drop(1) + Int.MIN_VALUE) {
            if (x == prev + 1) { prev = x; continue }
            out += if (start == prev) "$start" else "$start–$prev"
            start = x; prev = x
        }
        return out.joinToString(", ")
    }

    /** Splits [pageCount] pages into chunks of [every] pages (0-based ranges). */
    fun splitEvery(pageCount: Int, every: Int): List<IntRange> {
        require(every >= 1)
        return (0 until pageCount step every).map { it until min(it + every, pageCount) }
    }
}

/** One page in an edited PDF: which original page, and extra clockwise rotation (0/90/180/270). */
data class PageEdit(val source: Int, val rotation: Int = 0) {
    fun rotated(by: Int) = copy(rotation = ((rotation + by) % 360 + 360) % 360)
}

// ---------------------------------------------------------------- images

data class Dim(val w: Int, val h: Int) {
    override fun toString() = "$w × $h"
    val megapixels: Double get() = w.toLong() * h / 1_000_000.0
}

data class ResizePreset(val label: String, val w: Int, val h: Int)

object ImageMath {
    val presets = listOf(
        ResizePreset("HD 1280 × 720", 1280, 720), ResizePreset("Full HD 1920 × 1080", 1920, 1080),
        ResizePreset("Square 1080", 1080, 1080), ResizePreset("Profile 500", 500, 500),
        ResizePreset("Passport 35×45 mm @300 dpi", 413, 531), ResizePreset("Email 800", 800, 600),
    )

    /** Height for [w] that keeps the [source] aspect ratio (at least 1). */
    fun heightFor(source: Dim, w: Int) = max(1, (w.toLong() * source.h / source.w.toDouble()).roundToInt())
    fun widthFor(source: Dim, h: Int) = max(1, (h.toLong() * source.w / source.h.toDouble()).roundToInt())

    /** Largest size that fits inside [box] keeping aspect ratio; never enlarges when [allowUpscale] is false. */
    fun fitWithin(source: Dim, box: Dim, allowUpscale: Boolean = false): Dim {
        val scale = min(box.w.toDouble() / source.w, box.h.toDouble() / source.h).let { if (allowUpscale) it else min(it, 1.0) }
        return Dim(max(1, (source.w * scale).roundToInt()), max(1, (source.h * scale).roundToInt()))
    }

    fun percent(source: Dim, pct: Int) = Dim(max(1, source.w * pct / 100), max(1, source.h * pct / 100))

    /** Power-of-two decode subsampling that still gives at least [target] pixels on each side. */
    fun sampleSize(source: Dim, target: Dim): Int {
        var s = 1
        while (source.w / (s * 2) >= target.w && source.h / (s * 2) >= target.h) s *= 2
        return s
    }

    /** Images bigger than this are refused, to avoid running out of memory (≈ 100 MP). */
    const val MAX_PIXELS = 100_000_000L
}

// ---------------------------------------------------------------- photo → PDF layout

enum class PageSize(val label: String, val wPt: Float, val hPt: Float) {
    A4("A4", 595.28f, 841.89f), Letter("US Letter", 612f, 792f), Fit("Same as photo", 0f, 0f)
}

enum class Orientation(val label: String) { Auto("Auto"), Portrait("Portrait"), Landscape("Landscape") }

enum class Margin(val label: String, val pt: Float) { None("None", 0f), Small("Small", 18f), Normal("Normal", 36f), Large("Large", 72f) }

data class Box(val left: Float, val top: Float, val width: Float, val height: Float)

object PdfLayout {
    /** Page size in points for an image of [img] pixels (72 points per inch; "Fit" uses the photo at 150 dpi). */
    fun page(img: Dim, size: PageSize, orientation: Orientation, margin: Margin): Pair<Float, Float> {
        if (size == PageSize.Fit) {
            val w = img.w * 72f / 150f; val h = img.h * 72f / 150f
            return (w + 2 * margin.pt) to (h + 2 * margin.pt)
        }
        val landscape = when (orientation) { Orientation.Landscape -> true; Orientation.Portrait -> false; Orientation.Auto -> img.w > img.h }
        return if (landscape) size.hPt to size.wPt else size.wPt to size.hPt
    }

    /** Where the image goes: as large as fits inside the margins, centred, aspect ratio kept. */
    fun place(img: Dim, pageW: Float, pageH: Float, margin: Margin): Box {
        val aw = pageW - 2 * margin.pt; val ah = pageH - 2 * margin.pt
        val scale = min(aw / img.w, ah / img.h)
        val w = img.w * scale; val h = img.h * scale
        return Box((pageW - w) / 2, (pageH - h) / 2, w, h)
    }
}

// ---------------------------------------------------------------- duplicates

data class Candidate(val id: String, val size: Long, val hash: String? = null)

object Duplicates {
    /** Only files sharing a size can be duplicates, so only those need hashing. Empty files are ignored. */
    fun sameSize(files: List<Candidate>): List<List<Candidate>> = files.filter { it.size > 0 }.groupBy { it.size }.values.filter { it.size > 1 }

    /** Groups of identical content (same size and same full hash), largest wasted space first. */
    fun groups(hashed: List<Candidate>): List<List<Candidate>> = hashed.filter { it.hash != null && it.size > 0 }
        .groupBy { it.size to it.hash }.values.filter { it.size > 1 }
        .sortedByDescending { g -> g.first().size * (g.size - 1) }

    fun wasted(groups: List<List<Candidate>>): Long = groups.sumOf { g -> g.first().size * (g.size - 1) }

    fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
}

// ---------------------------------------------------------------- zip

object ZipPaths {
    /**
     * A safe relative path for an archive entry, or null if it tries to escape the destination
     * ("../", absolute paths, drive letters) — the "zip slip" attack.
     */
    fun safe(name: String): String? {
        val n = name.replace('\\', '/')
        if (n.startsWith("/") || Regex("^[A-Za-z]:").containsMatchIn(n)) return null
        val parts = mutableListOf<String>()
        for (p in n.split('/')) {
            when (p) {
                "", "." -> Unit
                ".." -> return null
                else -> parts += p
            }
        }
        return parts.joinToString("/").ifEmpty { null }
    }
}

// ---------------------------------------------------------------- unicode

data class CharInfo(
    val text: String,
    val codePoint: Int,
    val name: String,
    val block: String,
    val category: String,
    val utf8: String,
    val utf16: String,
) {
    val uPlus get() = "U+%04X".format(codePoint)
    val htmlHex get() = "&#x%X;".format(codePoint)
    val htmlDec get() = "&#$codePoint;"
    val escape get() = Unicode.javaEscape(text)
}

enum class Encoding(val label: String) {
    UPlus("U+ code points"), Escape("\\u escapes"), HtmlHex("HTML hex &#x…;"), HtmlDec("HTML decimal &#…;"), Utf8Hex("UTF-8 bytes"), Decimal("Decimal code points")
}

object Unicode {
    fun codePoints(s: String): List<Int> = s.codePoints().toArray().toList()

    fun info(cp: Int): CharInfo {
        val text = String(Character.toChars(cp))
        return CharInfo(
            text = text, codePoint = cp,
            name = Character.getName(cp) ?: if (Character.isISOControl(cp)) "Control character" else "Unassigned",
            block = runCatching { Character.UnicodeBlock.of(cp)?.toString()?.replace('_', ' ')?.lowercase()?.replaceFirstChar { it.uppercase() } }.getOrNull() ?: "—",
            category = category(Character.getType(cp)),
            utf8 = text.toByteArray(Charsets.UTF_8).joinToString(" ") { "%02X".format(it) },
            utf16 = text.map { "%04X".format(it.code) }.joinToString(" "),
        )
    }

    fun category(type: Int): String = when (type.toByte()) {
        Character.UPPERCASE_LETTER -> "Uppercase letter"; Character.LOWERCASE_LETTER -> "Lowercase letter"; Character.TITLECASE_LETTER -> "Titlecase letter"
        Character.MODIFIER_LETTER -> "Modifier letter"; Character.OTHER_LETTER -> "Letter"
        Character.NON_SPACING_MARK -> "Combining mark"; Character.COMBINING_SPACING_MARK -> "Spacing mark"; Character.ENCLOSING_MARK -> "Enclosing mark"
        Character.DECIMAL_DIGIT_NUMBER -> "Digit"; Character.LETTER_NUMBER -> "Letter number"; Character.OTHER_NUMBER -> "Number"
        Character.SPACE_SEPARATOR -> "Space"; Character.LINE_SEPARATOR -> "Line separator"; Character.PARAGRAPH_SEPARATOR -> "Paragraph separator"
        Character.CONTROL -> "Control"; Character.FORMAT -> "Format (invisible)"; Character.PRIVATE_USE -> "Private use"; Character.SURROGATE -> "Surrogate"
        Character.DASH_PUNCTUATION, Character.START_PUNCTUATION, Character.END_PUNCTUATION, Character.CONNECTOR_PUNCTUATION,
        Character.OTHER_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION -> "Punctuation"
        Character.MATH_SYMBOL -> "Math symbol"; Character.CURRENCY_SYMBOL -> "Currency symbol"; Character.MODIFIER_SYMBOL -> "Modifier symbol"; Character.OTHER_SYMBOL -> "Symbol"
        else -> "Unassigned"
    }

    fun javaEscape(s: String) = s.map { "\\u%04X".format(it.code) }.joinToString("")

    fun encode(s: String, e: Encoding): String = when (e) {
        Encoding.UPlus -> codePoints(s).joinToString(" ") { "U+%04X".format(it) }
        Encoding.Escape -> javaEscape(s)
        Encoding.HtmlHex -> codePoints(s).joinToString("") { "&#x%X;".format(it) }
        Encoding.HtmlDec -> codePoints(s).joinToString("") { "&#$it;" }
        Encoding.Utf8Hex -> s.toByteArray(Charsets.UTF_8).joinToString(" ") { "%02X".format(it) }
        Encoding.Decimal -> codePoints(s).joinToString(" ")
    }

    private val token = Regex("""\\u\{([0-9A-Fa-f]{1,6})\}|\\U([0-9A-Fa-f]{8})|\\u([0-9A-Fa-f]{4})|[Uu]\+([0-9A-Fa-f]{4,6})|&#[xX]([0-9A-Fa-f]{1,6});|&#(\d{1,7});""")

    /**
     * Turns escapes back into text: \u0041, \u{1F600}, \U0001F600, U+1F600, &#x1F600;, &#128512;.
     * A run of UTF-8 hex bytes ("F0 9F 98 80") is decoded when the whole input is hex bytes.
     * Surrogate pairs written as two \u escapes combine. Invalid code points are left as written.
     */
    fun decode(s: String): String {
        val trimmed = s.trim()
        if (trimmed.isNotEmpty() && Regex("""^([0-9A-Fa-f]{2}[\s,]*)+$""").matches(trimmed) && trimmed.replace(Regex("[\\s,]"), "").length % 2 == 0) {
            val bytes = trimmed.replace(Regex("[\\s,]"), "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            val decoded = String(bytes, Charsets.UTF_8)
            if ('\uFFFD' !in decoded) return decoded
        }
        val sb = StringBuilder()
        var last = 0
        for (m in token.findAll(s)) {
            sb.append(s, last, m.range.first)
            val g = m.groupValues
            val cp = when {
                g[1].isNotEmpty() -> g[1].toInt(16); g[2].isNotEmpty() -> g[2].toInt(16); g[3].isNotEmpty() -> g[3].toInt(16)
                g[4].isNotEmpty() -> g[4].toInt(16); g[5].isNotEmpty() -> g[5].toInt(16); else -> g[6].toIntOrNull() ?: -1
            }
            if (Character.isValidCodePoint(cp)) sb.appendCodePoint(cp) else sb.append(m.value)
            last = m.range.last + 1
        }
        sb.append(s, last, s.length)
        return sb.toString() // a high + low surrogate appended one after the other form one character
    }
}

// ---------------------------------------------------------------- case

enum class CaseMode(val label: String) {
    Upper("UPPERCASE"), Lower("lowercase"), Title("Title Case"), Sentence("Sentence case"), Toggle("tOGGLE cASE"),
    Camel("camelCase"), Snake("snake_case"), Kebab("kebab-case"), Constant("CONSTANT_CASE")
}

object CaseMath {
    fun convert(s: String, mode: CaseMode, locale: Locale = Locale.getDefault()): String = when (mode) {
        CaseMode.Upper -> s.uppercase(locale)
        CaseMode.Lower -> s.lowercase(locale)
        CaseMode.Title -> title(s, locale)
        CaseMode.Sentence -> sentence(s, locale)
        CaseMode.Toggle -> buildString {
            var i = 0
            while (i < s.length) {
                val cp = s.codePointAt(i)
                appendCodePoint(if (Character.isUpperCase(cp)) Character.toLowerCase(cp) else if (Character.isLowerCase(cp)) Character.toUpperCase(cp) else cp)
                i += Character.charCount(cp)
            }
        }
        CaseMode.Camel -> words(s).mapIndexed { i, w -> if (i == 0) w.lowercase(locale) else w.lowercase(locale).replaceFirstChar { it.titlecase(locale) } }.joinToString("")
        CaseMode.Snake -> words(s).joinToString("_") { it.lowercase(locale) }
        CaseMode.Kebab -> words(s).joinToString("-") { it.lowercase(locale) }
        CaseMode.Constant -> words(s).joinToString("_") { it.uppercase(locale) }
    }

    /** First letter of every word upper, the rest lower; apostrophes stay inside words ("don't" → "Don't"). */
    private fun title(s: String, locale: Locale): String {
        val sb = StringBuilder(s.length)
        var startOfWord = true
        for (c in s) {
            if (c.isLetterOrDigit()) { sb.append(if (startOfWord) c.titlecase(locale) else c.lowercase(locale)); startOfWord = false }
            else { sb.append(c); if (c != '\'' && c != '’') startOfWord = true }
        }
        return sb.toString()
    }

    /** Lower-case everything, then capitalise the first letter of each sentence (after . ! ? or a blank line). */
    private fun sentence(s: String, locale: Locale): String {
        val lower = s.lowercase(locale)
        val sb = StringBuilder(lower.length)
        var capital = true
        for (c in lower) {
            if (capital && c.isLetter()) { sb.append(c.titlecase(locale)); capital = false } else sb.append(c)
            if (c == '.' || c == '!' || c == '?' || c == '\n') capital = true
        }
        val out = sb.toString()
        // English only: the pronoun "i" is always capital.
        return if (locale.language == "en") out.replace(Regex("""(?<![\p{L}'’])i(?!\p{L})""")) { "I" } else out
    }

    /** Words for programmer cases: splits on spaces/punctuation and on lower→Upper changes ("fileName2PDF" → file, Name2, PDF). */
    fun words(s: String): List<String> = s.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2")
        .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    data class Counts(val chars: Int, val words: Int, val lines: Int)
    fun counts(s: String) = Counts(s.codePointCount(0, s.length), s.split(Regex("\\s+")).count { it.isNotBlank() }, if (s.isEmpty()) 0 else s.lines().size)
}

// ---------------------------------------------------------------- barcodes

enum class BarcodeKind(val label: String, val linear: Boolean, val hint: String) {
    QR("QR code", false, "Any text or link"),
    EAN13("EAN-13", true, "12 digits (check digit added) or 13"),
    EAN8("EAN-8", true, "7 digits (check digit added) or 8"),
    UPCA("UPC-A", true, "11 digits (check digit added) or 12"),
    UPCE("UPC-E", true, "7 digits starting 0 or 1, or 8"),
    Code128("Code 128", true, "Letters, digits and symbols (ASCII)"),
    Code39("Code 39", true, "A–Z, 0–9, space and - . $ / + %"),
    Code93("Code 93", true, "A–Z, 0–9, space and - . $ / + %"),
    ITF("ITF (Interleaved 2 of 5)", true, "An even number of digits"),
    Codabar("Codabar", true, "Digits and - $ : / . +"),
    DataMatrix("Data Matrix", false, "Any text (ASCII works best)"),
    PDF417("PDF417", false, "Any text"),
    Aztec("Aztec", false, "Any text"),
}

object BarcodeMath {
    /** GS1 check digit (EAN/UPC): weights 3,1,3… from the right of the payload. */
    fun gtinCheckDigit(payload: String): Int {
        val sum = payload.reversed().mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 3 else 1 }.sum()
        return (10 - sum % 10) % 10
    }

    private fun gtin(input: String, len: Int): Result<String> = when {
        !input.all { it.isDigit() } -> Result.failure(IllegalArgumentException("Digits only"))
        input.length == len - 1 -> Result.success(input + gtinCheckDigit(input))
        input.length == len -> if (gtinCheckDigit(input.dropLast(1)) == input.last() - '0') Result.success(input)
            else Result.failure(IllegalArgumentException("Check digit should be ${gtinCheckDigit(input.dropLast(1))}"))
        else -> Result.failure(IllegalArgumentException("Needs ${len - 1} or $len digits"))
    }

    /** Expands a 6-digit UPC-E body (with number system 0/1) to its UPC-A form, used for the check digit. */
    fun upceToUpca(ns: Char, body: String): String {
        val d = body
        val manufacturerProduct = when (d[5]) {
            '0', '1', '2' -> d.substring(0, 2) + d[5] + "0000" + d.substring(2, 5)
            '3' -> d.substring(0, 3) + "00000" + d.substring(3, 5)
            '4' -> d.substring(0, 4) + "00000" + d[4]
            else -> d.substring(0, 5) + "0000" + d[5]
        }
        return ns + manufacturerProduct
    }

    private const val CODE39 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ-. $/+%"

    /** Checks (and where it's standard, completes) the content for [kind]. Returns the exact text to encode. */
    fun validate(kind: BarcodeKind, raw: String): Result<String> {
        val input = if (kind.linear) raw.trim() else raw
        if (input.isEmpty()) return Result.failure(IllegalArgumentException("Enter something to encode"))
        return when (kind) {
            BarcodeKind.EAN13 -> gtin(input, 13)
            BarcodeKind.EAN8 -> gtin(input, 8)
            BarcodeKind.UPCA -> gtin(input, 12)
            BarcodeKind.UPCE -> when {
                !input.all { it.isDigit() } -> Result.failure(IllegalArgumentException("Digits only"))
                input.length !in 7..8 -> Result.failure(IllegalArgumentException("Needs 7 or 8 digits"))
                input[0] !in "01" -> Result.failure(IllegalArgumentException("UPC-E starts with 0 or 1"))
                else -> {
                    val check = gtinCheckDigit(upceToUpca(input[0], input.substring(1, 7)))
                    if (input.length == 7) Result.success(input + check)
                    else if (input[7] - '0' == check) Result.success(input)
                    else Result.failure(IllegalArgumentException("Check digit should be $check"))
                }
            }
            BarcodeKind.Code39, BarcodeKind.Code93 -> {
                val up = input.uppercase(Locale.ROOT)
                val bad = up.firstOrNull { it !in CODE39 }
                when {
                    bad != null -> Result.failure(IllegalArgumentException("“$bad” can't be used in ${kind.label}"))
                    up.length > 80 -> Result.failure(IllegalArgumentException("Up to 80 characters"))
                    else -> Result.success(up)
                }
            }
            BarcodeKind.Code128 -> when {
                input.any { it.code > 126 || it.code < 32 } -> Result.failure(IllegalArgumentException("Only plain ASCII letters, digits and symbols"))
                input.length > 80 -> Result.failure(IllegalArgumentException("Up to 80 characters"))
                else -> Result.success(input)
            }
            BarcodeKind.ITF -> when {
                !input.all { it.isDigit() } -> Result.failure(IllegalArgumentException("Digits only"))
                input.length % 2 != 0 -> Result.failure(IllegalArgumentException("ITF needs an even number of digits — add a leading 0"))
                input.length > 80 -> Result.failure(IllegalArgumentException("Up to 80 digits"))
                else -> Result.success(input)
            }
            BarcodeKind.Codabar -> {
                val body = input.uppercase(Locale.ROOT).let { if (it.first() in "ABCD" && it.last() in "ABCD" && it.length >= 2) it.substring(1, it.length - 1) else it }
                val bad = body.firstOrNull { it !in "0123456789-\$:/.+" }
                if (bad != null) Result.failure(IllegalArgumentException("“$bad” can't be used in Codabar"))
                else if (body.isEmpty()) Result.failure(IllegalArgumentException("Enter digits"))
                else Result.success("A${body}B")
            }
            BarcodeKind.QR -> if (input.toByteArray().size > 2900) Result.failure(IllegalArgumentException("Too long for a QR code (max about 2,900 bytes)")) else Result.success(input)
            BarcodeKind.DataMatrix -> if (input.toByteArray().size > 1500) Result.failure(IllegalArgumentException("Too long for Data Matrix")) else Result.success(input)
            BarcodeKind.PDF417 -> if (input.toByteArray().size > 1000) Result.failure(IllegalArgumentException("Too long for PDF417")) else Result.success(input)
            BarcodeKind.Aztec -> if (input.toByteArray().size > 1900) Result.failure(IllegalArgumentException("Too long for Aztec")) else Result.success(input)
        }
    }
}

// ================================================================ PDF signature placement

/** Where the signature goes, as fractions of the page as displayed: left, top and width (0..1); height follows the image. */
data class StampBox(val left: Float, val top: Float, val width: Float, val height: Float)

/** A pen or highlighter line on a page: points as fractions of the displayed page (y down); width as a fraction of its width. */
data class InkStroke(val points: List<Pair<Float, Float>>, val argb: Int, val width: Float, val highlighter: Boolean = false)

object SignaturePlacement {
    /**
     * PDF transform (a, b, c, d, e, f) from "display space" (origin at the bottom-left of the page as
     * it is shown, y up) to the page's own user space, for /Rotate 0, 90, 180 or 270 and a crop box at
     * (llx, lly) of unrotated size w × h. Lets a signature placed on the preview land in the same spot.
     */
    fun matrix(rotation: Int, llx: Float, lly: Float, w: Float, h: Float): FloatArray = when (((rotation % 360) + 360) % 360) {
        90 -> floatArrayOf(0f, 1f, -1f, 0f, llx + w, lly)
        180 -> floatArrayOf(-1f, 0f, 0f, -1f, llx + w, lly + h)
        270 -> floatArrayOf(0f, -1f, 1f, 0f, llx, lly + h)
        else -> floatArrayOf(1f, 0f, 0f, 1f, llx, lly)
    }

    /** Size of the page as displayed (width, height). */
    fun displaySize(rotation: Int, w: Float, h: Float): Pair<Float, Float> = if (rotation % 180 != 0) h to w else w to h

    /** The box in display space (x, y from bottom-left, width, height). */
    fun displayRect(box: StampBox, displayW: Float, displayH: Float): FloatArray =
        floatArrayOf(box.left * displayW, displayH - (box.top + box.height) * displayH, box.width * displayW, box.height * displayH)

    fun apply(m: FloatArray, x: Float, y: Float): Pair<Float, Float> = (m[0] * x + m[2] * y + m[4]) to (m[1] * x + m[3] * y + m[5])
}

// ================================================================ junk cleaner

enum class JunkKind(val label: String, val explain: String) {
    TEMP("Temporary files", "Unfinished downloads, .tmp and backup copies left behind by apps"),
    LOGS("Logs and thumbnails", "Log files and thumbnail caches that apps rebuild when needed"),
    INSTALLERS("App installers", "APK files. Once an app is installed, the installer isn't needed"),
    EMPTY("Empty files", "Files with nothing in them"),
    LARGE("Large files", "Big files worth checking. They may still be important"),
    OLD("Not opened in a long time", "Files not changed for the time you chose. They may still be important"),
}

object JunkRules {
    private val tempExt = setOf("tmp", "temp", "bak", "old", "crdownload", "part", "partial", "download", "dmp")
    private val logExt = setOf("log")
    private val installerExt = setOf("apk", "apks", "xapk")
    private val thumbNames = setOf("thumbs.db", ".ds_store", "desktop.ini")

    /**
     * Every reason a file might be clutter. Nothing is ever selected or deleted from this alone;
     * the user reviews the list and ticks what to remove.
     */
    fun classify(name: String, path: String, size: Long, modified: Long, now: Long, largeBytes: Long, oldDays: Int): Set<JunkKind> {
        val lower = name.lowercase()
        val ext = lower.substringAfterLast('.', "")
        val out = mutableSetOf<JunkKind>()
        if (ext in tempExt || lower.startsWith("~$") || lower.startsWith(".~")) out += JunkKind.TEMP
        if (ext in logExt || lower in thumbNames || path.lowercase().split('/').any { it == ".thumbnails" }) out += JunkKind.LOGS
        if (ext in installerExt) out += JunkKind.INSTALLERS
        if (size == 0L) out += JunkKind.EMPTY
        if (size >= largeBytes && largeBytes > 0) out += JunkKind.LARGE
        if (modified in 1 until now - oldDays * 86_400_000L) out += JunkKind.OLD
        return out
    }
}
