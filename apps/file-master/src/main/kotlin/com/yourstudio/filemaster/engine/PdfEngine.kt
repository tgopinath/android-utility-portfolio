package com.yourstudio.filemaster.engine

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.yourstudio.filemaster.domain.Dim
import com.yourstudio.filemaster.domain.Margin
import com.yourstudio.filemaster.domain.Orientation
import com.yourstudio.filemaster.domain.PageEdit
import com.yourstudio.filemaster.domain.PageSize
import com.yourstudio.filemaster.domain.PdfLayout
import java.io.File
import java.io.IOException
import java.util.Calendar

data class PdfInfo(
    val pages: Int,
    val version: Float,
    val encrypted: Boolean,
    val title: String?,
    val author: String?,
    val subject: String?,
    val keywords: String?,
    val creator: String?,
    val producer: String?,
    val created: Calendar?,
    val modified: Calendar?,
    /** Width × height of the first page in points (1/72 inch), after rotation. */
    val firstPage: Pair<Float, Float>?,
)

/** Thrown when a PDF needs a password (or the one given is wrong). */
class PasswordNeeded(message: String) : IOException(message)

/**
 * PDF page operations with PDFBox: pages are copied as-is, so text stays selectable and
 * nothing is re-rendered. Large files are buffered in temporary files rather than memory.
 * Output files are never password-protected (the user unlocked the source to edit it).
 */
object PdfEngine {
    private fun memory() = MemoryUsageSetting.setupMixed(32L * 1024 * 1024)

    fun open(file: File, password: String?): PDDocument = try {
        PDDocument.load(file, password.orEmpty(), memory())
    } catch (e: InvalidPasswordException) {
        throw PasswordNeeded(if (password.isNullOrEmpty()) "This PDF is password-protected" else "That password isn't right")
    }

    fun info(file: File, password: String?): PdfInfo = open(file, password).use { d ->
        val i = d.documentInformation
        val first = d.pages.firstOrNull()?.let { p ->
            val box = p.cropBox ?: p.mediaBox
            if (p.rotation % 180 != 0) box.height to box.width else box.width to box.height
        }
        PdfInfo(d.numberOfPages, d.version, d.isEncrypted, i.title?.takeIf { it.isNotBlank() }, i.author?.takeIf { it.isNotBlank() },
            i.subject?.takeIf { it.isNotBlank() }, i.keywords?.takeIf { it.isNotBlank() }, i.creator?.takeIf { it.isNotBlank() },
            i.producer?.takeIf { it.isNotBlank() }, i.creationDate, i.modificationDate, first)
    }

    /**
     * Writes a new PDF with [edits]: the listed source pages, in that order, each with its extra
     * rotation. Covers reorder, delete (leave a page out), extract (list only some) and rotate.
     */
    fun edit(file: File, password: String?, edits: List<PageEdit>, out: File) {
        require(edits.isNotEmpty()) { "Keep at least one page" }
        open(file, password).use { src ->
            src.isAllSecurityToBeRemoved = true
            PDDocument(memory()).use { dst ->
                dst.documentInformation = src.documentInformation
                for (e in edits) {
                    val page = dst.importPage(src.getPage(e.source))
                    page.rotation = ((page.rotation + e.rotation) % 360 + 360) % 360
                }
                dst.save(out) // must happen while the source is still open
            }
        }
    }

    /** Merges [files] in order into [out]. [passwords] is matched by index (null = none). */
    fun merge(files: List<File>, passwords: List<String?>, out: File) {
        require(files.size >= 2) { "Choose at least two PDFs" }
        val merger = PDFMergerUtility()
        PDDocument(memory()).use { dst ->
            val sources = mutableListOf<PDDocument>()
            try {
                files.forEachIndexed { i, f ->
                    val src = try { open(f, passwords.getOrNull(i)) } catch (e: PasswordNeeded) { throw PasswordNeeded("${f.name}: ${e.message}") }
                    src.isAllSecurityToBeRemoved = true
                    sources += src
                    merger.appendDocument(dst, src)
                }
                dst.save(out)
            } finally { sources.forEach { runCatching { it.close() } } }
        }
    }

    /** One file per range, named "<base> (pages 1–3).pdf". */
    fun split(file: File, password: String?, ranges: List<IntRange>, outDir: File, base: String): List<File> =
        ranges.map { r ->
            val label = if (r.first == r.last) "page ${r.first + 1}" else "pages ${r.first + 1}–${r.last + 1}"
            File(outDir, "$base ($label).pdf").also { edit(file, password, r.map { PageEdit(it) }, it) }
        }

    /**
     * Builds a PDF from photos. Each bitmap is placed as large as fits inside the margins and
     * stored as JPEG at [jpegQuality] (0–1), which keeps the file small.
     * [bitmaps] is called lazily per page so only one photo is in memory at a time.
     */
    fun imagesToPdf(count: Int, bitmap: (Int) -> Bitmap, size: PageSize, orientation: Orientation, margin: Margin, jpegQuality: Float, out: File, progress: (Int) -> Unit = {}) {
        require(count >= 1) { "Choose at least one photo" }
        PDDocument(memory()).use { doc ->
            for (i in 0 until count) {
                val bmp = bitmap(i)
                try {
                    val dim = Dim(bmp.width, bmp.height)
                    val (pw, ph) = PdfLayout.page(dim, size, orientation, margin)
                    val page = PDPage(PDRectangle(pw, ph))
                    doc.addPage(page)
                    val image = JPEGFactory.createFromImage(doc, bmp, jpegQuality)
                    val box = PdfLayout.place(dim, pw, ph, margin)
                    // PDF y runs bottom-up.
                    PDPageContentStream(doc, page).use { it.drawImage(image, box.left, ph - box.top - box.height, box.width, box.height) }
                } finally { bmp.recycle() }
                progress(i + 1)
            }
            doc.save(out)
        }
    }

    // ---------------------------------------------------------------- signature stamp

    /** Number of pages and the displayed size (points) of page [index]. */
    fun pageInfo(file: File, index: Int): Triple<Int, Float, Float> = open(file, null).use { d ->
        val p = d.getPage(index)
        val box = p.cropBox ?: p.mediaBox
        val (w, h) = com.yourstudio.filemaster.domain.SignaturePlacement.displaySize(p.rotation, box.width, box.height)
        Triple(d.numberOfPages, w, h)
    }

    /**
     * Draws [signature] (transparent PNG-style bitmap) on page [index] inside [box], which is
     * measured on the page as displayed. The original pages are kept as they are, so text stays
     * selectable; only an image is added on top. This is a visual signature, not a certificate.
     */
    fun stamp(file: File, index: Int, signature: Bitmap, box: com.yourstudio.filemaster.domain.StampBox, out: File) {
        open(file, null).use { d ->
            require(index in 0 until d.numberOfPages) { "That page doesn't exist" }
            val page = d.getPage(index)
            val crop = page.cropBox ?: page.mediaBox
            val sp = com.yourstudio.filemaster.domain.SignaturePlacement
            val (dw, dh) = sp.displaySize(page.rotation, crop.width, crop.height)
            val m = sp.matrix(page.rotation, crop.lowerLeftX, crop.lowerLeftY, crop.width, crop.height)
            val r = sp.displayRect(box, dw, dh)
            val image = com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(d, signature)
            PDPageContentStream(d, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                cs.saveGraphicsState()
                cs.transform(com.tom_roush.pdfbox.util.Matrix(m[0], m[1], m[2], m[3], m[4], m[5]))
                cs.drawImage(image, r[0], r[1], r[2], r[3])
                cs.restoreGraphicsState()
            }
            d.save(out)
        }
    }

    /**
     * Adds annotations to page [index]: pen and highlighter strokes as vector lines (the highlighter
     * see-through, so text under it stays readable and selectable) and text notes as images. Points
     * and boxes are fractions of the page as displayed, y down, as on the preview.
     */
    fun annotate(file: File, index: Int, ink: List<com.yourstudio.filemaster.domain.InkStroke>, notes: List<Pair<Bitmap, com.yourstudio.filemaster.domain.StampBox>>, out: File) {
        open(file, null).use { d ->
            require(index in 0 until d.numberOfPages) { "That page doesn't exist" }
            require(ink.isNotEmpty() || notes.isNotEmpty()) { "Draw or add a note first" }
            val page = d.getPage(index)
            val crop = page.cropBox ?: page.mediaBox
            val sp = com.yourstudio.filemaster.domain.SignaturePlacement
            val (dw, dh) = sp.displaySize(page.rotation, crop.width, crop.height)
            val m = sp.matrix(page.rotation, crop.lowerLeftX, crop.lowerLeftY, crop.width, crop.height)
            PDPageContentStream(d, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                cs.saveGraphicsState()
                cs.transform(com.tom_roush.pdfbox.util.Matrix(m[0], m[1], m[2], m[3], m[4], m[5]))
                cs.setLineCapStyle(1); cs.setLineJoinStyle(1)
                for (s in ink.filter { it.points.isNotEmpty() }) {
                    cs.saveGraphicsState()
                    if (s.highlighter) cs.setGraphicsStateParameters(com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState().apply { strokingAlphaConstant = 0.35f })
                    cs.setStrokingColor(Color.red(s.argb) / 255f, Color.green(s.argb) / 255f, Color.blue(s.argb) / 255f)
                    cs.setLineWidth(s.width * dw)
                    val pts = s.points
                    cs.moveTo(pts[0].first * dw, dh - pts[0].second * dh)
                    if (pts.size == 1) cs.lineTo(pts[0].first * dw + 0.1f, dh - pts[0].second * dh)
                    pts.drop(1).forEach { (x, y) -> cs.lineTo(x * dw, dh - y * dh) }
                    cs.stroke()
                    cs.restoreGraphicsState()
                }
                for ((bmp, box) in notes) {
                    val r = sp.displayRect(box, dw, dh)
                    cs.drawImage(com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(d, bmp), r[0], r[1], r[2], r[3])
                }
                cs.restoreGraphicsState()
            }
            d.save(out)
        }
    }

    // ---------------------------------------------------------------- rendering (Android PdfRenderer)

    /** Opens [file] with Android's renderer. It can't open password-protected PDFs. */
    fun <T> withRenderer(file: File, block: (PdfRenderer) -> T): T {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = try { PdfRenderer(pfd) } catch (e: SecurityException) {
            pfd.close(); throw PasswordNeeded("This PDF is password-protected, so its pages can't be shown")
        } catch (e: IOException) { pfd.close(); throw IOException("This file isn't a PDF Android can read", e) }
        return renderer.use(block)
    }

    /** Renders page [index] [scale] times its size at 72 dpi (2.0 ≈ 144 dpi), on white. Width is capped at [maxSide]. */
    fun render(r: PdfRenderer, index: Int, scale: Float, maxSide: Int = 4096): Bitmap = r.openPage(index).use { p ->
        val s = minOf(scale, maxSide.toFloat() / maxOf(p.width, p.height))
        val bmp = createBitmap(maxOf(1, (p.width * s).toInt()), maxOf(1, (p.height * s).toInt()))
        Canvas(bmp).drawColor(Color.WHITE) // pages are transparent by default
        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        bmp
    }
}
