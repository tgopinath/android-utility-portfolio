package com.yourstudio.filemaster

import com.yourstudio.filemaster.domain.BarcodeKind
import com.yourstudio.filemaster.domain.BarcodeMath
import com.yourstudio.filemaster.domain.Candidate
import com.yourstudio.filemaster.domain.CaseMath
import com.yourstudio.filemaster.domain.CaseMode
import com.yourstudio.filemaster.domain.Dim
import com.yourstudio.filemaster.domain.Duplicates
import com.yourstudio.filemaster.domain.Encoding
import com.yourstudio.filemaster.domain.ImageMath
import com.yourstudio.filemaster.domain.Margin
import com.yourstudio.filemaster.domain.Orientation
import com.yourstudio.filemaster.domain.PageEdit
import com.yourstudio.filemaster.domain.PageRanges
import com.yourstudio.filemaster.domain.PageSize
import com.yourstudio.filemaster.domain.PdfLayout
import com.yourstudio.filemaster.domain.Sizes
import com.yourstudio.filemaster.domain.Unicode
import com.yourstudio.filemaster.domain.ZipPaths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class FileMathTest {
    @Test fun sizes() {
        assertEquals("999 B", Sizes.format(999, Locale.US))
        assertEquals("1.50 kB", Sizes.format(1500, Locale.US))
        assertEquals("12.3 MB", Sizes.format(12_300_000, Locale.US))
        assertEquals("250 MB", Sizes.format(250_000_000, Locale.US))
        assertEquals(-40, Sizes.change(1000, 600))
        assertNull(Sizes.change(0, 10))
    }

    @Test fun pageRanges() {
        assertEquals(listOf(0, 1, 2, 4, 7, 8, 9), PageRanges.parse("1-3, 5, 8-", 10).getOrThrow())
        assertEquals(listOf(2, 1, 0), PageRanges.parse("3-1", 10).getOrThrow()) // reversed range keeps the order written
        assertEquals(listOf(0, 1), PageRanges.parse("-2", 10).getOrThrow())
        assertEquals(listOf(0, 1), PageRanges.parse("1, 2, 1", 10).getOrThrow()) // no duplicates
        assertTrue(PageRanges.parse("0", 10).isFailure)
        assertTrue(PageRanges.parse("11", 10).isFailure)
        assertTrue(PageRanges.parse("a", 10).isFailure)
        assertTrue(PageRanges.parse(" ", 10).isFailure)
        assertEquals("1–3, 5, 8–10", PageRanges.format(listOf(0, 1, 2, 4, 7, 8, 9)))
        assertEquals(listOf(0..2, 3..5, 6..6), PageRanges.splitEvery(7, 3))
        assertEquals(PageEdit(0, 0), PageEdit(0, 270).rotated(90))
        assertEquals(PageEdit(0, 270), PageEdit(0, 0).rotated(-90))
    }

    @Test fun imageSizes() {
        val photo = Dim(4000, 3000)
        assertEquals(750, ImageMath.heightFor(photo, 1000))
        assertEquals(1333, ImageMath.widthFor(photo, 1000))
        assertEquals(Dim(1280, 960), ImageMath.fitWithin(photo, Dim(1280, 1280)))
        assertEquals(Dim(400, 300), ImageMath.fitWithin(Dim(400, 300), Dim(1280, 1280))) // never enlarged by default
        assertEquals(Dim(1280, 960), ImageMath.fitWithin(Dim(400, 300), Dim(1280, 1280), allowUpscale = true))
        assertEquals(Dim(2000, 1500), ImageMath.percent(photo, 50))
        assertEquals(4, ImageMath.sampleSize(photo, Dim(1000, 750)))
        assertEquals(1, ImageMath.sampleSize(photo, Dim(3000, 2000)))
        assertEquals(12.0, photo.megapixels, 1e-9)
    }

    @Test fun photoPdfLayout() {
        val landscapePhoto = Dim(4000, 3000)
        val (w, h) = PdfLayout.page(landscapePhoto, PageSize.A4, Orientation.Auto, Margin.Normal)
        assertEquals(841.89f, w, 0.01f); assertEquals(595.28f, h, 0.01f) // auto turns the page to landscape
        assertEquals(595.28f, PdfLayout.page(landscapePhoto, PageSize.A4, Orientation.Portrait, Margin.Normal).first, 0.01f)
        val box = PdfLayout.place(landscapePhoto, w, h, Margin.Normal)
        assertEquals(36f, box.top, 0.01f) // height-limited: touches top and bottom margins
        assertEquals((w - box.width) / 2, box.left, 0.01f) // centred
        assertEquals(4f / 3f, box.width / box.height, 0.001f) // aspect kept
        val (fw, fh) = PdfLayout.page(Dim(1500, 3000), PageSize.Fit, Orientation.Auto, Margin.None)
        assertEquals(720f, fw, 0.01f); assertEquals(1440f, fh, 0.01f) // 150 dpi
    }

    @Test fun duplicateGrouping() {
        val files = listOf(Candidate("a", 10), Candidate("b", 10), Candidate("c", 20), Candidate("d", 0), Candidate("e", 0))
        assertEquals(listOf(listOf("a", "b")), Duplicates.sameSize(files).map { g -> g.map { it.id } }) // empty files ignored
        val hashed = listOf(Candidate("a", 10, "x"), Candidate("b", 10, "x"), Candidate("c", 10, "y"), Candidate("d", 500, "z"), Candidate("e", 500, "z"), Candidate("f", 500, "z"))
        val g = Duplicates.groups(hashed)
        assertEquals(listOf(listOf("d", "e", "f"), listOf("a", "b")), g.map { x -> x.map { it.id } }) // most wasted space first
        assertEquals(1010, Duplicates.wasted(g))
    }

    @Test fun zipSlipIsRefused() {
        assertEquals("docs/a.txt", ZipPaths.safe("docs/./a.txt"))
        assertEquals("docs/a.txt", ZipPaths.safe("docs\\a.txt"))
        assertNull(ZipPaths.safe("../evil.sh"))
        assertNull(ZipPaths.safe("docs/../../evil.sh"))
        assertNull(ZipPaths.safe("/etc/passwd"))
        assertNull(ZipPaths.safe("C:/Windows/x"))
        assertNull(ZipPaths.safe("./"))
    }

    @Test fun unicodeInfoAndEncoding() {
        val a = Unicode.info('A'.code)
        assertEquals("U+0041", a.uPlus); assertEquals("LATIN CAPITAL LETTER A", a.name); assertEquals("Uppercase letter", a.category); assertEquals("41", a.utf8)
        val smile = Unicode.info(0x1F600)
        assertEquals("F0 9F 98 80", smile.utf8); assertEquals("D83D DE00", smile.utf16); assertEquals("&#x1F600;", smile.htmlHex)
        assertEquals("₹", String(Character.toChars(0x20B9))); assertEquals("Currency symbol", Unicode.info(0x20B9).category)
        val s = "A😀"
        assertEquals("U+0041 U+1F600", Unicode.encode(s, Encoding.UPlus))
        assertEquals("\\u0041\\uD83D\\uDE00", Unicode.encode(s, Encoding.Escape))
        assertEquals("&#65;&#128512;", Unicode.encode(s, Encoding.HtmlDec))
        assertEquals("41 F0 9F 98 80", Unicode.encode(s, Encoding.Utf8Hex))
        assertEquals("65 128512", Unicode.encode(s, Encoding.Decimal))
    }

    @Test fun unicodeDecoding() {
        assertEquals("A😀", Unicode.decode("\\u0041\\uD83D\\uDE00")) // surrogate pair combines
        assertEquals("😀 ok", Unicode.decode("U+1F600 ok"))
        assertEquals("😀😀", Unicode.decode("&#x1F600;&#128512;"))
        assertEquals("😀", Unicode.decode("\\U0001F600"))
        assertEquals("😀", Unicode.decode("\\u{1F600}"))
        assertEquals("ஆ", Unicode.decode("E0 AE 86")) // UTF-8 bytes (Tamil letter)
        assertEquals("plain text", Unicode.decode("plain text"))
        assertEquals("&#x110000;", Unicode.decode("&#x110000;")) // beyond Unicode stays as written
        listOf(Encoding.UPlus, Encoding.Escape, Encoding.HtmlHex, Encoding.HtmlDec, Encoding.Utf8Hex).forEach {
            assertEquals(it.name, "नमस्ते 👋🏽", Unicode.decode(Unicode.encode("नमस्ते 👋🏽", it).let { e -> if (it == Encoding.UPlus) e.replace(" ", "") else e }))
        }
    }

    @Test fun caseConversion() {
        val en = Locale.ENGLISH
        val s = "hello WORLD. this is file-master's TEST! i think so"
        assertEquals("HELLO WORLD. THIS IS FILE-MASTER'S TEST! I THINK SO", CaseMath.convert(s, CaseMode.Upper, en))
        assertEquals("Hello World. This Is File-Master's Test! I Think So", CaseMath.convert(s, CaseMode.Title, en))
        assertEquals("Hello world. This is file-master's test! I think so", CaseMath.convert(s, CaseMode.Sentence, en))
        assertEquals("HELLO world", CaseMath.convert("hello WORLD", CaseMode.Toggle, en))
        assertEquals("fileNameToPdf", CaseMath.convert("File name to PDF", CaseMode.Camel, en))
        assertEquals("file_name2_pdf", CaseMath.convert("fileName2PDF", CaseMode.Snake, en))
        assertEquals("user-id", CaseMath.convert("userId", CaseMode.Kebab, en))
        assertEquals("MAX_VALUE", CaseMath.convert("max value", CaseMode.Constant, en))
        assertEquals("İSTANBUL", CaseMath.convert("istanbul", CaseMode.Upper, Locale.forLanguageTag("tr"))) // locale-aware dotted I
        assertEquals(CaseMath.Counts(11, 2, 2), CaseMath.counts("hello\nworld"))
    }

    @Test fun barcodeValidation() {
        assertEquals("4006381333931", BarcodeMath.validate(BarcodeKind.EAN13, "400638133393").getOrThrow()) // check digit added
        assertEquals("4006381333931", BarcodeMath.validate(BarcodeKind.EAN13, "4006381333931").getOrThrow())
        assertTrue(BarcodeMath.validate(BarcodeKind.EAN13, "4006381333932").exceptionOrNull()!!.message!!.contains("should be 1"))
        assertEquals("036000291452", BarcodeMath.validate(BarcodeKind.UPCA, "03600029145").getOrThrow())
        assertEquals("96385074", BarcodeMath.validate(BarcodeKind.EAN8, "9638507").getOrThrow())
        assertEquals("04252614", BarcodeMath.validate(BarcodeKind.UPCE, "0425261").getOrThrow()) // = UPC-A 042100005264
        assertTrue(BarcodeMath.validate(BarcodeKind.UPCE, "2425261").isFailure)
        assertEquals("HELLO-123", BarcodeMath.validate(BarcodeKind.Code39, "hello-123").getOrThrow())
        assertTrue(BarcodeMath.validate(BarcodeKind.Code39, "a@b").isFailure)
        assertTrue(BarcodeMath.validate(BarcodeKind.ITF, "12345").isFailure)
        assertEquals("A40156B", BarcodeMath.validate(BarcodeKind.Codabar, "40156").getOrThrow())
        assertTrue(BarcodeMath.validate(BarcodeKind.Code128, "café").isFailure)
        assertTrue(BarcodeMath.validate(BarcodeKind.QR, "").isFailure)
        assertEquals("https://example.com", BarcodeMath.validate(BarcodeKind.QR, "https://example.com").getOrThrow())
    }
}

class SignAndJunkMathTest {
    private val sp = com.yourstudio.filemaster.domain.SignaturePlacement

    @org.junit.Test fun placementLandsInTheSameSpotOnRotatedPages() {
        // A 600 × 800 page. The display-space bottom-left corner must map to the page corner that is shown there.
        fun corner(rot: Int) = sp.apply(sp.matrix(rot, 0f, 0f, 600f, 800f), 0f, 0f)
        org.junit.Assert.assertEquals(0f to 0f, corner(0))
        org.junit.Assert.assertEquals(600f to 0f, corner(90))     // shown clockwise: user bottom-right is at the display's bottom-left
        org.junit.Assert.assertEquals(600f to 800f, corner(180))
        org.junit.Assert.assertEquals(0f to 800f, corner(270))
        org.junit.Assert.assertEquals(800f to 600f, sp.displaySize(90, 600f, 800f))
        // Display top-left (0, displayH) on a 90° page is the user origin.
        org.junit.Assert.assertEquals(0f to 0f, sp.apply(sp.matrix(90, 0f, 0f, 600f, 800f), 0f, 600f))
        // Crop box offset is respected.
        org.junit.Assert.assertEquals(10f to 20f, sp.apply(sp.matrix(0, 10f, 20f, 600f, 800f), 0f, 0f))
        val r = sp.displayRect(com.yourstudio.filemaster.domain.StampBox(0.5f, 0.8f, 0.25f, 0.1f), 600f, 800f)
        org.junit.Assert.assertArrayEquals(floatArrayOf(300f, 80f, 150f, 80f), r, 1e-3f)
    }

    @org.junit.Test fun junkRulesNeverFlagOrdinaryRecentFiles() {
        val j = com.yourstudio.filemaster.domain.JunkRules
        val now = 1_800_000_000_000L
        val mb = 1024L * 1024
        fun c(name: String, size: Long = 1000, ageDays: Int = 1, path: String = "Download") = j.classify(name, path, size, now - ageDays * 86_400_000L, now, 100 * mb, 365)
        org.junit.Assert.assertTrue(c("photo.jpg").isEmpty())
        org.junit.Assert.assertEquals(setOf(com.yourstudio.filemaster.domain.JunkKind.TEMP), c("video.mp4.crdownload"))
        org.junit.Assert.assertEquals(setOf(com.yourstudio.filemaster.domain.JunkKind.TEMP), c("~\$report.docx"))
        org.junit.Assert.assertEquals(setOf(com.yourstudio.filemaster.domain.JunkKind.LOGS), c("debug.log"))
        org.junit.Assert.assertEquals(setOf(com.yourstudio.filemaster.domain.JunkKind.LOGS), c("a.jpg", path = "DCIM/.thumbnails"))
        org.junit.Assert.assertEquals(setOf(com.yourstudio.filemaster.domain.JunkKind.INSTALLERS), c("WhatsApp.apk"))
        org.junit.Assert.assertEquals(setOf(com.yourstudio.filemaster.domain.JunkKind.EMPTY), c("note.txt", size = 0))
        org.junit.Assert.assertEquals(setOf(com.yourstudio.filemaster.domain.JunkKind.LARGE), c("movie.mkv", size = 700 * mb))
        org.junit.Assert.assertEquals(setOf(com.yourstudio.filemaster.domain.JunkKind.OLD), c("old.pdf", ageDays = 400))
        org.junit.Assert.assertEquals(setOf(com.yourstudio.filemaster.domain.JunkKind.INSTALLERS, com.yourstudio.filemaster.domain.JunkKind.LARGE, com.yourstudio.filemaster.domain.JunkKind.OLD), c("game.apk", size = 150 * mb, ageDays = 800))
    }
}
