package com.yourstudio.filemaster.engine

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.LocalDateTime
import java.util.zip.ZipFile

/**
 * Reads Word (.docx), Excel (.xlsx) and PowerPoint (.pptx) files on the phone. These are ZIP files
 * of XML (Office Open XML, ECMA-376); this reads the parts that carry content — text with bold,
 * italic, underline and size, headings, lists, tables, pictures, sheets and slides — and leaves out
 * the rest (themes, charts, comments, tracked changes). Old binary .doc/.xls/.ppt aren't supported.
 */
object OfficeParser {
    enum class Kind(val label: String) { WORD("Word"), EXCEL("Excel"), POWERPOINT("PowerPoint") }

    data class Run(val text: String, val bold: Boolean = false, val italic: Boolean = false, val underline: Boolean = false, val sizePt: Float? = null)

    sealed interface Block {
        /** [heading] 0 = body text, 1–6 = heading level. [listLevel] -1 = not a list item. */
        data class Para(val runs: List<Run>, val heading: Int = 0, val listLevel: Int = -1, val align: Align = Align.START) : Block {
            val text get() = runs.joinToString("") { it.text }
        }
        data class Table(val rows: List<List<String>>) : Block
        data class Picture(val bytes: ByteArray) : Block
        data object PageBreak : Block
    }

    enum class Align { START, CENTER, END, JUSTIFY }

    data class Sheet(val name: String, val rows: List<List<String>>)

    /** A box on a slide in points from the top-left; null position = place automatically. */
    data class SlideItem(val x: Float?, val y: Float?, val w: Float?, val h: Float?, val paras: List<Block.Para> = emptyList(), val picture: ByteArray? = null, val isTitle: Boolean = false)
    data class Slide(val items: List<SlideItem>)

    sealed interface Document {
        data class Word(val blocks: List<Block>) : Document
        data class Excel(val sheets: List<Sheet>) : Document
        data class PowerPoint(val widthPt: Float, val heightPt: Float, val slides: List<Slide>) : Document
    }

    private const val MAX_XML = 64L * 1024 * 1024
    private const val MAX_MEDIA = 25L * 1024 * 1024
    private const val EMU_PER_PT = 12700f

    fun kindOf(name: String): Kind? = when (name.substringAfterLast('.', "").lowercase()) {
        "docx", "docm", "dotx" -> Kind.WORD
        "xlsx", "xlsm", "xltx" -> Kind.EXCEL
        "pptx", "pptm", "ppsx", "potx" -> Kind.POWERPOINT
        else -> null
    }

    fun parse(file: File, nameHint: String): Document {
        val zip = try { ZipFile(file) } catch (e: IOException) {
            throw IOException(if (nameHint.lowercase().matches(Regex(".*\\.(doc|xls|ppt)$"))) "Old .doc, .xls and .ppt files aren't supported. Save it as .docx, .xlsx or .pptx first." else "This isn't a Word, Excel or PowerPoint file")
        }
        return zip.use { z ->
            val kind = kindOf(nameHint) ?: when {
                z.getEntry("word/document.xml") != null -> Kind.WORD
                z.getEntry("xl/workbook.xml") != null -> Kind.EXCEL
                z.getEntry("ppt/presentation.xml") != null -> Kind.POWERPOINT
                else -> throw IOException("This isn't a Word, Excel or PowerPoint file")
            }
            when (kind) {
                Kind.WORD -> Document.Word(Docx(z).blocks())
                Kind.EXCEL -> Document.Excel(Xlsx(z).sheets())
                Kind.POWERPOINT -> Pptx(z).document()
            }
        }
    }

    // ---------------------------------------------------------------- shared helpers

    private fun ZipFile.bytes(path: String, max: Long): ByteArray? {
        val e = getEntry(path) ?: return null
        if (e.size > max) throw IOException("Part of this file is too big to convert on the phone")
        return getInputStream(e).use { limited(it, max) }
    }

    private fun limited(input: InputStream, max: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024); var total = 0L
        while (true) {
            val n = input.read(buf); if (n < 0) break
            total += n; if (total > max) throw IOException("Part of this file is too big to convert on the phone")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun parser(bytes: ByteArray): XmlPullParser = Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        setInput(bytes.inputStream(), null)
    }

    private val XmlPullParser.local get() = name.substringAfter(':')
    private fun XmlPullParser.attr(local: String): String? {
        for (i in 0 until attributeCount) if (getAttributeName(i).substringAfter(':') == local) return getAttributeValue(i)
        return null
    }
    /** The relationship id (r:id), not a plain id attribute that may sit on the same element. */
    private fun XmlPullParser.rid(): String? {
        for (i in 0 until attributeCount) { val n = getAttributeName(i); if (n.contains(':') && n.substringAfter(':') == "id") return getAttributeValue(i) }
        return null
    }
    /** OOXML on/off properties: present means on unless val is 0/false/off. */
    private fun XmlPullParser.flag() = attr("val")?.lowercase() !in setOf("0", "false", "off", "none")

    /** Relationship id -> part path, resolved against the folder of [part]. */
    private fun ZipFile.rels(part: String): Map<String, String> {
        val dir = part.substringBeforeLast('/', "")
        val relsPath = (if (dir.isEmpty()) "" else "$dir/") + "_rels/" + part.substringAfterLast('/') + ".rels"
        val bytes = bytes(relsPath, MAX_XML) ?: return emptyMap()
        val p = parser(bytes); val out = HashMap<String, String>()
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG && p.local == "Relationship" && p.attr("TargetMode") != "External") {
                val id = p.attr("Id") ?: continue; val target = p.attr("Target") ?: continue
                out[id] = resolve(dir, target)
            }
        }
        return out
    }

    internal fun resolve(dir: String, target: String): String {
        if (target.startsWith("/")) return target.drop(1)
        val parts = (if (dir.isEmpty()) emptyList() else dir.split('/')).toMutableList()
        target.split('/').forEach { seg -> when (seg) { ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex); ".", "" -> Unit; else -> parts += seg } }
        return parts.joinToString("/")
    }

    /** Reads runs of an a:p / w:p style paragraph; shared by Word and PowerPoint (DrawingML) text. */
    private class RunBuilder {
        val runs = mutableListOf<Run>()
        var text = StringBuilder(); var bold = false; var italic = false; var underline = false; var size: Float? = null
        fun startRun() { text = StringBuilder(); bold = false; italic = false; underline = false; size = null }
        fun endRun() { if (text.isNotEmpty()) runs += Run(text.toString(), bold, italic, underline, size) }
    }

    // ---------------------------------------------------------------- Word

    private class Docx(val z: ZipFile) {
        val rels = z.rels("word/document.xml")
        val headingStyles = styleHeadings()

        /** Style id -> heading level, from styles.xml (outline level or a "heading N"/"Title" name). */
        fun styleHeadings(): Map<String, Int> {
            val bytes = z.bytes("word/styles.xml", MAX_XML) ?: return emptyMap()
            val p = parser(bytes); val out = HashMap<String, Int>()
            var id: String? = null
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType != XmlPullParser.START_TAG) continue
                when (p.local) {
                    "style" -> id = p.attr("styleId")
                    "name" -> { val n = p.attr("val")?.lowercase().orEmpty(); val i = id ?: continue
                        Regex("^heading (\\d)$").find(n)?.let { out[i] = it.groupValues[1].toInt().coerceIn(1, 6) }
                        if (n == "title") out[i] = 1 }
                    "outlineLvl" -> { val i = id ?: continue; p.attr("val")?.toIntOrNull()?.let { if (it in 0..5) out.putIfAbsent(i, it + 1) } }
                }
            }
            return out
        }

        fun blocks(): List<Block> {
            val bytes = z.bytes("word/document.xml", MAX_XML) ?: throw IOException("This Word file has no document part")
            val p = parser(bytes)
            val out = mutableListOf<Block>()
            var tableDepth = 0
            var rows = mutableListOf<List<String>>(); var row = mutableListOf<String>(); var cell = StringBuilder()
            var rb = RunBuilder(); var heading = 0; var list = -1; var align = Align.START
            var inRun = false; var inRunProps = false; var inText = false
            val pictures = mutableListOf<ByteArray>()
            var pageBreakBefore = false
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                when (p.eventType) {
                    XmlPullParser.START_TAG -> when (p.local) {
                        "tbl" -> { if (tableDepth == 0) rows = mutableListOf(); tableDepth++ }
                        "tr" -> if (tableDepth == 1) row = mutableListOf()
                        "tc" -> if (tableDepth == 1) cell = StringBuilder()
                        "p" -> { rb = RunBuilder(); heading = 0; list = -1; align = Align.START }
                        "pStyle" -> if (tableDepth == 0) heading = headingStyles[p.attr("val")] ?: 0
                        "ilvl" -> list = p.attr("val")?.toIntOrNull() ?: 0
                        "numPr" -> if (list < 0) list = 0
                        "jc" -> align = when (p.attr("val")) { "center" -> Align.CENTER; "right", "end" -> Align.END; "both", "distribute" -> Align.JUSTIFY; else -> Align.START }
                        "r" -> { inRun = true; rb.startRun() }
                        "rPr" -> if (inRun) inRunProps = true
                        "b" -> if (inRunProps) rb.bold = p.flag()
                        "i" -> if (inRunProps) rb.italic = p.flag()
                        "u" -> if (inRunProps) rb.underline = p.flag()
                        "sz" -> if (inRunProps) p.attr("val")?.toFloatOrNull()?.let { rb.size = it / 2 }
                        "t" -> inText = true
                        "tab" -> if (inRun) rb.text.append('\t')
                        "br" -> if (inRun) { if (p.attr("type") == "page" && tableDepth == 0) pageBreakBefore = true else rb.text.append('\n') }
                        "blip" -> if (tableDepth == 0) p.attr("embed")?.let { rels[it] }?.let { z.bytes(it, MAX_MEDIA) }?.let { pictures += it }
                    }
                    XmlPullParser.TEXT -> if (inText && inRun) { if (tableDepth > 0) cell.append(p.text) else rb.text.append(p.text) }
                    XmlPullParser.END_TAG -> when (p.local) {
                        "t" -> inText = false
                        "rPr" -> inRunProps = false
                        "r" -> { if (tableDepth == 0) rb.endRun(); inRun = false }
                        "p" -> if (tableDepth > 0) { if (cell.isNotEmpty() && !cell.endsWith("\n")) cell.append('\n') } else {
                            if (pageBreakBefore) { out += Block.PageBreak; pageBreakBefore = false }
                            out += Block.Para(rb.runs.toList(), heading, list, align)
                            pictures.forEach { out += Block.Picture(it) }; pictures.clear()
                        }
                        "tc" -> if (tableDepth == 1) row += cell.toString().trimEnd()
                        "tr" -> if (tableDepth == 1) rows += row.toList()
                        "tbl" -> { tableDepth--; if (tableDepth == 0 && rows.isNotEmpty()) out += Block.Table(rows.toList()) }
                    }
                }
            }
            return out
        }
    }

    // ---------------------------------------------------------------- Excel

    private class Xlsx(val z: ZipFile) {
        val shared = sharedStrings()
        val styles = cellStyles()

        fun sharedStrings(): List<String> {
            val bytes = z.bytes("xl/sharedStrings.xml", MAX_XML) ?: return emptyList()
            val p = parser(bytes); val out = mutableListOf<String>()
            var cur: StringBuilder? = null; var inT = false; var inPhonetic = false
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                when (p.eventType) {
                    XmlPullParser.START_TAG -> when (p.local) { "si" -> cur = StringBuilder(); "t" -> inT = true; "rPh" -> inPhonetic = true }
                    XmlPullParser.TEXT -> if (inT && !inPhonetic) cur?.append(p.text)
                    XmlPullParser.END_TAG -> when (p.local) { "si" -> { out += cur.toString(); cur = null }; "t" -> inT = false; "rPh" -> inPhonetic = false }
                }
            }
            return out
        }

        /** For each cell style index: does it show a date? */
        fun cellStyles(): List<Boolean> {
            val bytes = z.bytes("xl/styles.xml", MAX_XML) ?: return emptyList()
            val p = parser(bytes); val custom = HashMap<Int, String>(); val xfs = mutableListOf<Int>()
            var inCellXfs = false
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType == XmlPullParser.START_TAG) when (p.local) {
                    "numFmt" -> p.attr("numFmtId")?.toIntOrNull()?.let { custom[it] = p.attr("formatCode").orEmpty() }
                    "cellXfs" -> inCellXfs = true
                    "xf" -> if (inCellXfs) xfs += p.attr("numFmtId")?.toIntOrNull() ?: 0
                } else if (p.eventType == XmlPullParser.END_TAG && p.local == "cellXfs") inCellXfs = false
            }
            return xfs.map { id -> isDateFormat(id, custom[id]) }
        }

        fun sheets(): List<Sheet> {
            val wb = z.bytes("xl/workbook.xml", MAX_XML) ?: throw IOException("This Excel file has no workbook part")
            val rels = z.rels("xl/workbook.xml")
            val p = parser(wb); val list = mutableListOf<Pair<String, String>>()
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType == XmlPullParser.START_TAG && p.local == "sheet" && p.attr("state") != "hidden" && p.attr("state") != "veryHidden") {
                    val target = p.rid()?.let { rels[it] } ?: continue
                    list += (p.attr("name") ?: "Sheet") to target
                }
            }
            return list.mapNotNull { (name, path) -> z.bytes(path, MAX_XML)?.let { Sheet(name, rows(it)) } }
        }

        fun rows(bytes: ByteArray): List<List<String>> {
            val p = parser(bytes)
            val grid = sortedMapOf<Int, MutableMap<Int, String>>()
            var rowIndex = 0; var col = 0; var type = ""; var style = 0
            var value = StringBuilder(); var inV = false; var inT = false; var nextCol = 0
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                when (p.eventType) {
                    XmlPullParser.START_TAG -> when (p.local) {
                        "row" -> { rowIndex = p.attr("r")?.toIntOrNull()?.minus(1) ?: (rowIndex + 1); nextCol = 0 }
                        "c" -> {
                            col = p.attr("r")?.let(::columnIndex) ?: nextCol
                            nextCol = col + 1
                            type = p.attr("t").orEmpty(); style = p.attr("s")?.toIntOrNull() ?: 0; value = StringBuilder()
                        }
                        "v" -> inV = true
                        "t" -> inT = true
                    }
                    XmlPullParser.TEXT -> if (inV || inT) value.append(p.text)
                    XmlPullParser.END_TAG -> when (p.local) {
                        "v" -> inV = false
                        "t" -> inT = false
                        "c" -> {
                            val raw = value.toString()
                            val shown = when (type) {
                                "s" -> raw.trim().toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
                                "b" -> if (raw.trim() == "1") "TRUE" else "FALSE"
                                "inlineStr", "str", "e" -> raw
                                else -> formatNumber(raw, styles.getOrElse(style) { false })
                            }
                            if (shown.isNotEmpty() && rowIndex < 100_000 && col < 1_000) grid.getOrPut(rowIndex) { HashMap() }[col] = shown
                        }
                    }
                }
            }
            if (grid.isEmpty()) return emptyList()
            val first = grid.firstKey(); val last = grid.lastKey()
            val maxCol = grid.values.maxOf { it.keys.max() }
            return (first..last).map { r -> val cells = grid[r]; (0..maxCol).map { c -> cells?.get(c).orEmpty() } }
        }
    }

    /** "B12" -> 1 (zero-based column). */
    internal fun columnIndex(ref: String): Int? {
        val letters = ref.takeWhile { it.isLetter() }.uppercase()
        if (letters.isEmpty()) return null
        return letters.fold(0) { acc, ch -> acc * 26 + (ch - 'A' + 1) } - 1
    }

    internal fun isDateFormat(id: Int, code: String?): Boolean {
        if (id in 14..22 || id in 45..47) return true
        if (code == null) return false
        val bare = code.replace(Regex("\"[^\"]*\"|\\[[^]]*]|\\\\."), "").lowercase()
        return bare.any { it == 'd' || it == 'y' } || (bare.contains('m') && (bare.contains('h') || bare.contains('s')))
    }

    /** Excel numbers as text: whole numbers without ".0", others to 10 significant digits; dates as ISO dates. */
    internal fun formatNumber(raw: String, date: Boolean): String {
        val d = raw.trim().toDoubleOrNull() ?: return raw
        if (date && d >= 1 && d < 2_958_466) {
            val base = LocalDateTime.of(1899, 12, 30, 0, 0)
            val dt = base.plusSeconds(Math.round(d * 86400))
            return if (dt.toLocalTime().toSecondOfDay() == 0) dt.toLocalDate().toString() else dt.toString().replace('T', ' ')
        }
        if (d == Math.rint(d) && Math.abs(d) < 1e15) return d.toLong().toString()
        return java.math.BigDecimal(d).round(java.math.MathContext(10)).stripTrailingZeros().toPlainString()
    }

    // ---------------------------------------------------------------- PowerPoint

    private class Pptx(val z: ZipFile) {
        fun document(): Document.PowerPoint {
            val pres = z.bytes("ppt/presentation.xml", MAX_XML) ?: throw IOException("This PowerPoint file has no presentation part")
            val rels = z.rels("ppt/presentation.xml")
            val p = parser(pres); val slides = mutableListOf<String>()
            var w = 960f; var h = 540f
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType != XmlPullParser.START_TAG) continue
                when (p.local) {
                    "sldId" -> p.rid()?.let { id -> rels[id] }?.let { slides += it }
                    "sldSz" -> { p.attr("cx")?.toFloatOrNull()?.let { w = it / EMU_PER_PT }; p.attr("cy")?.toFloatOrNull()?.let { h = it / EMU_PER_PT } }
                }
            }
            return Document.PowerPoint(w, h, slides.mapNotNull { path -> z.bytes(path, MAX_XML)?.let { slide(path, it) } })
        }

        fun slide(path: String, bytes: ByteArray): Slide {
            val rels = z.rels(path)
            val p = parser(bytes); val items = mutableListOf<SlideItem>()
            var inShape = false; var inPic = false; var isTitle = false
            var x: Float? = null; var y: Float? = null; var w: Float? = null; var h: Float? = null
            var paras = mutableListOf<Block.Para>(); var rb = RunBuilder(); var level = -1; var align = Align.START
            var inRun = false; var inT = false; var picture: ByteArray? = null; var inXfrm = false; var groupDepth = 0
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                when (p.eventType) {
                    XmlPullParser.START_TAG -> when (p.local) {
                        "grpSp" -> groupDepth++
                        "sp", "pic" -> { inShape = p.local == "sp"; inPic = p.local == "pic"; isTitle = false; x = null; y = null; w = null; h = null; paras = mutableListOf(); picture = null }
                        "ph" -> { val t = p.attr("type"); if (t == "title" || t == "ctrTitle") isTitle = true }
                        "xfrm" -> if ((inShape || inPic)) inXfrm = true
                        "off" -> if (inXfrm && groupDepth == 0) { x = p.attr("x")?.toFloatOrNull()?.div(EMU_PER_PT); y = p.attr("y")?.toFloatOrNull()?.div(EMU_PER_PT) }
                        "ext" -> if (inXfrm && groupDepth == 0) { w = p.attr("cx")?.toFloatOrNull()?.div(EMU_PER_PT); h = p.attr("cy")?.toFloatOrNull()?.div(EMU_PER_PT) }
                        "p" -> { rb = RunBuilder(); level = -1; align = Align.START }
                        "pPr" -> { p.attr("lvl")?.toIntOrNull()?.let { level = it }; align = when (p.attr("algn")) { "ctr" -> Align.CENTER; "r" -> Align.END; "just" -> Align.JUSTIFY; else -> Align.START } }
                        "buChar", "buAutoNum" -> if (level < 0) level = 0
                        "r", "fld" -> { inRun = true; rb.startRun() }
                        "rPr" -> if (inRun) {
                            rb.bold = p.attr("b") == "1"; rb.italic = p.attr("i") == "1"; rb.underline = p.attr("u")?.let { it != "none" } ?: false
                            rb.size = p.attr("sz")?.toFloatOrNull()?.div(100)
                        }
                        "t" -> inT = true
                        "br" -> rb.runs += Run("\n")
                        "blip" -> if (inPic) picture = p.attr("embed")?.let { rels[it] }?.let { z.bytes(it, MAX_MEDIA) }
                    }
                    XmlPullParser.TEXT -> if (inT && inRun) rb.text.append(p.text)
                    XmlPullParser.END_TAG -> when (p.local) {
                        "grpSp" -> groupDepth--
                        "xfrm" -> inXfrm = false
                        "t" -> inT = false
                        "r", "fld" -> { rb.endRun(); inRun = false }
                        "p" -> if (inShape) paras += Block.Para(rb.runs.toList(), if (isTitle) 1 else 0, level, align)
                        "sp" -> { if (paras.any { it.text.isNotBlank() }) items += SlideItem(x, y, w, h, paras.toList(), null, isTitle); inShape = false }
                        "pic" -> { picture?.let { items += SlideItem(x, y, w, h, picture = it) }; inPic = false }
                    }
                }
            }
            return Slide(items)
        }
    }
}
