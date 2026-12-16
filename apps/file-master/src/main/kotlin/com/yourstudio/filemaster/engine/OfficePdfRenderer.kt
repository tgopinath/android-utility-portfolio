package com.yourstudio.filemaster.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.AbsoluteSizeSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import com.yourstudio.filemaster.engine.OfficeParser.Align
import com.yourstudio.filemaster.engine.OfficeParser.Block
import com.yourstudio.filemaster.engine.OfficeParser.Document
import java.io.File

/**
 * Lays out a parsed Office document onto PDF pages with Android's own PdfDocument and text engine,
 * so every script the phone can show (Hindi, Tamil, Chinese, Arabic…) comes out as real, selectable
 * text. The layout is simplified — fonts are the phone's, not the document's — but the content,
 * reading order, emphasis, tables, pictures, sheets and slide positions are kept.
 */
object OfficePdfRenderer {
    private const val A4_W = 595; private const val A4_H = 842; private const val MARGIN = 48f
    private const val BODY_PT = 11f
    private val HEADING_PT = floatArrayOf(BODY_PT, 20f, 16f, 14f, 13f, 12f, 11.5f)

    /** Where pages are drawn: Android's PdfDocument normally; tests swap in plain bitmaps. */
    interface PageSink {
        fun start(width: Int, height: Int, number: Int): Canvas
        fun finishPage()
    }

    private class PdfSink(val pdf: PdfDocument) : PageSink {
        var page: PdfDocument.Page? = null
        override fun start(width: Int, height: Int, number: Int): Canvas =
            pdf.startPage(PdfDocument.PageInfo.Builder(width, height, number).create()).also { page = it }.canvas
        override fun finishPage() { page?.let { pdf.finishPage(it) }; page = null }
    }

    /** Converts [doc] to a PDF at [out]; returns the number of pages. [cancelled] is checked between pages. */
    fun render(doc: Document, out: File, cancelled: () -> Boolean = { false }): Int {
        val pdf = PdfDocument()
        try {
            val pages = layOut(doc, PdfSink(pdf), cancelled)
            out.outputStream().use { pdf.writeTo(it) }
            return pages
        } finally { pdf.close() }
    }

    /** Lays [doc] out page by page into [sink]; returns the page count. */
    fun layOut(doc: Document, sink: PageSink, cancelled: () -> Boolean = { false }): Int {
        val w = Writer(sink, cancelled)
        when (doc) {
            is Document.Word -> word(w, doc)
            is Document.Excel -> excel(w, doc)
            is Document.PowerPoint -> slides(w, doc)
        }
        w.finish()
        require(w.pages > 0) { "This file has nothing to convert" }
        return w.pages
    }

    /** Page cursor: opens pages as needed and tracks the current y. */
    private class Writer(val sink: PageSink, val cancelled: () -> Boolean) {
        private var current: Canvas? = null
        var pages = 0
        var width = A4_W; var height = A4_H
        var y = MARGIN
        val page: Canvas? get() = current
        val canvas: Canvas get() = current ?: newPage()
        val contentWidth get() = width - 2 * MARGIN
        val bottom get() = height - MARGIN

        fun newPage(w: Int = width, h: Int = height): Canvas {
            if (cancelled()) throw java.util.concurrent.CancellationException()
            if (current != null) sink.finishPage()
            width = w; height = h; pages++
            return sink.start(w, h, pages).also { current = it; y = MARGIN }
        }
        fun ensure(space: Float) { if (current == null || y + space > bottom) newPage() }
        fun finish() { if (current != null) sink.finishPage(); current = null }
    }

    private fun paint(sizePt: Float, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK; textSize = sizePt; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun spanned(p: Block.Para, baseSize: Float): CharSequence {
        val sb = SpannableStringBuilder()
        if (p.listLevel >= 0) sb.append(if (p.listLevel % 2 == 0) "•  " else "◦  ")
        p.runs.forEach { r ->
            val start = sb.length
            sb.append(r.text.replace('\t', ' '))
            val end = sb.length
            if (end == start) return@forEach
            val style = when { r.bold && r.italic -> Typeface.BOLD_ITALIC; r.bold -> Typeface.BOLD; r.italic -> Typeface.ITALIC; else -> null }
            style?.let { sb.setSpan(StyleSpan(it), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
            if (r.underline) sb.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            r.sizePt?.takeIf { it in 4f..96f && p.heading == 0 }?.let { sb.setSpan(AbsoluteSizeSpan(it.toInt().coerceAtLeast(1)), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        }
        return sb
    }

    private fun layout(text: CharSequence, paint: TextPaint, width: Int, align: Align = Align.START): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
            .setAlignment(when (align) { Align.CENTER -> Layout.Alignment.ALIGN_CENTER; Align.END -> Layout.Alignment.ALIGN_OPPOSITE; else -> Layout.Alignment.ALIGN_NORMAL })
            .setJustificationMode(if (align == Align.JUSTIFY && android.os.Build.VERSION.SDK_INT >= 26) Layout.JUSTIFICATION_MODE_INTER_WORD else Layout.JUSTIFICATION_MODE_NONE)
            .setLineSpacing(0f, 1.15f).build()

    /** Draws a layout at the cursor, carrying lines over to new pages as needed. */
    private fun Writer.flow(l: StaticLayout, x: Float) {
        var line = 0
        while (line < l.lineCount) {
            if (page == null) newPage()
            val available = bottom - y
            var last = line
            while (last + 1 < l.lineCount && l.getLineBottom(last + 1) - l.getLineTop(line) <= available) last++
            if (l.getLineBottom(last) - l.getLineTop(line) > available && y > MARGIN) { newPage(); continue }
            val h = (l.getLineBottom(last) - l.getLineTop(line)).toFloat()
            canvas.save()
            canvas.clipRect(x, y, x + l.width, y + h)
            canvas.translate(x, y - l.getLineTop(line))
            l.draw(canvas)
            canvas.restore()
            y += h; line = last + 1
            if (line < l.lineCount) newPage()
        }
    }

    private fun decode(bytes: ByteArray, maxSide: Int = 1600): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    // ---------------------------------------------------------------- Word

    private fun word(w: Writer, doc: Document.Word) {
        w.newPage(A4_W, A4_H)
        for (b in doc.blocks) when (b) {
            is Block.PageBreak -> w.newPage()
            is Block.Para -> {
                val size = HEADING_PT[b.heading.coerceIn(0, 6)]
                val gapBefore = if (b.heading > 0) size * 0.8f else 0f
                if (b.text.isBlank()) { w.y += size * 0.9f; if (w.y > w.bottom) w.newPage(); continue }
                val indent = if (b.listLevel >= 0) 14f * (b.listLevel + 1) else 0f
                w.y += gapBefore
                val l = layout(spanned(b, size), paint(size, b.heading > 0), (w.contentWidth - indent).toInt(), b.align)
                if (b.heading > 0) w.ensure(l.getLineBottom(0) + size * 2f) // keep a heading with the next line
                w.flow(l, MARGIN + indent)
                w.y += size * 0.45f
            }
            is Block.Table -> table(w, b.rows, 9.5f)
            is Block.Picture -> decode(b.bytes)?.let { bmp ->
                val scale = minOf(1f, w.contentWidth / bmp.width, (w.bottom - MARGIN) * 0.6f / bmp.height)
                val dw = bmp.width * scale; val dh = bmp.height * scale
                w.ensure(dh)
                w.canvas.drawBitmap(bmp, null, RectF(MARGIN, w.y, MARGIN + dw, w.y + dh), Paint(Paint.FILTER_BITMAP_FLAG))
                w.y += dh + 8f
                bmp.recycle()
            }
        }
    }

    private val border = Paint().apply { color = Color.rgb(160, 160, 160); style = Paint.Style.STROKE; strokeWidth = 0.6f }

    /** A grid of text cells. Column widths follow the longest text in each column, within limits. */
    private fun table(w: Writer, rows: List<List<String>>, sizePt: Float, header: Boolean = false) {
        if (rows.isEmpty()) return
        val cols = rows.maxOf { it.size }.coerceAtLeast(1)
        val weights = (0 until cols).map { c -> rows.maxOf { r -> r.getOrNull(c)?.lines()?.maxOfOrNull { it.length } ?: 0 }.coerceIn(3, 40).toFloat() }
        val total = weights.sum()
        val widths = weights.map { it / total * w.contentWidth }
        val pad = 3f
        val p = paint(sizePt); val bold = paint(sizePt, true)
        rows.forEachIndexed { ri, row ->
            val layouts = (0 until cols).map { c -> layout(row.getOrNull(c).orEmpty(), if (header && ri == 0) bold else p, (widths[c] - 2 * pad).toInt()) }
            val h = (layouts.maxOf { it.height } + 2 * pad).coerceAtMost(w.bottom - MARGIN)
            w.ensure(h)
            var x = MARGIN
            layouts.forEachIndexed { c, l ->
                w.canvas.drawRect(x, w.y, x + widths[c], w.y + h, border)
                w.canvas.save(); w.canvas.clipRect(x, w.y, x + widths[c], w.y + h); w.canvas.translate(x + pad, w.y + pad); l.draw(w.canvas); w.canvas.restore()
                x += widths[c]
            }
            w.y += h
        }
        w.y += 10f
    }

    // ---------------------------------------------------------------- Excel

    private fun excel(w: Writer, doc: Document.Excel) {
        if (doc.sheets.all { it.rows.isEmpty() }) throw IllegalArgumentException("These sheets are empty")
        for (s in doc.sheets) {
            if (s.rows.isEmpty()) continue
            val cols = s.rows.maxOf { it.size }
            // Wide sheets go on landscape pages with smaller text.
            if (cols > 6) w.newPage(A4_H, A4_W) else w.newPage(A4_W, A4_H)
            val size = when { cols <= 6 -> 9f; cols <= 12 -> 7.5f; else -> 6f }
            w.flow(layout(s.name, paint(13f, true), w.contentWidth.toInt()), MARGIN)
            w.y += 6f
            // Very wide sheets are split into blocks of columns, so text never becomes unreadably small.
            val blocks = (0 until cols).chunked(20)
            blocks.forEachIndexed { bi, colRange ->
                if (bi > 0) { w.newPage(); w.flow(layout("${s.name} (columns ${colRange.first() + 1}–${colRange.last() + 1})", paint(11f, true), w.contentWidth.toInt()), MARGIN); w.y += 4f }
                table(w, s.rows.map { r -> colRange.map { r.getOrNull(it).orEmpty() } }, size, header = true)
            }
        }
    }

    // ---------------------------------------------------------------- PowerPoint

    private fun slides(w: Writer, doc: Document.PowerPoint) {
        val pw = doc.widthPt.toInt().coerceIn(200, 3000); val ph = doc.heightPt.toInt().coerceIn(200, 3000)
        if (doc.slides.isEmpty()) throw IllegalArgumentException("This presentation has no slides")
        for (s in doc.slides) {
            w.newPage(pw, ph)
            val c = w.canvas
            c.drawColor(Color.WHITE)
            var autoY = ph * 0.08f
            val ordered = s.items.sortedBy { if (it.isTitle) 0 else 1 }
            for (item in ordered) {
                val x = item.x ?: (pw * 0.07f); val boxW = item.w ?: (pw * 0.86f)
                val y = item.y ?: autoY
                if (item.picture != null) {
                    decode(item.picture)?.let { bmp ->
                        val bh = item.h ?: (boxW * bmp.height / bmp.width)
                        c.drawBitmap(bmp, null, RectF(x, y, x + boxW, y + bh), Paint(Paint.FILTER_BITMAP_FLAG))
                        if (item.y == null) autoY = y + bh + 12f
                        bmp.recycle()
                    }
                    continue
                }
                val base = if (item.isTitle) 32f else 18f
                val sb = SpannableStringBuilder()
                item.paras.forEachIndexed { i, p ->
                    if (i > 0) sb.append('\n')
                    val start = sb.length
                    if (p.listLevel >= 0) sb.append("    ".repeat(p.listLevel))
                    sb.append(spanned(p.copy(heading = 0), base))
                    if (item.isTitle) sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                val align = item.paras.firstOrNull()?.align ?: Align.START
                val l = layout(sb, paint(base), boxW.toInt(), align)
                val maxH = item.h?.let { maxOf(it, l.height.toFloat()) } ?: l.height.toFloat()
                c.save(); c.clipRect(x, y, x + boxW, minOf(ph.toFloat(), y + maxH)); c.translate(x, y); l.draw(c); c.restore()
                if (item.y == null) autoY = y + l.height + 16f
            }
        }
    }
}
