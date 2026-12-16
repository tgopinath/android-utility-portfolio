package com.yourstudio.filemaster

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.zxing.BinaryBitmap
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.common.HybridBinarizer
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.yourstudio.filemaster.data.FileDatabase
import com.yourstudio.filemaster.data.FileEraser
import com.yourstudio.filemaster.data.OutputStore
import com.yourstudio.filemaster.data.SavedTextEntity
import com.yourstudio.filemaster.domain.BarcodeKind
import com.yourstudio.filemaster.domain.BarcodeMath
import com.yourstudio.filemaster.domain.Margin
import com.yourstudio.filemaster.domain.Orientation
import com.yourstudio.filemaster.domain.PageEdit
import com.yourstudio.filemaster.domain.PageSize
import com.yourstudio.filemaster.engine.BarcodeRenderer
import com.yourstudio.filemaster.engine.DuplicateScanner
import com.yourstudio.filemaster.engine.PasswordNeeded
import com.yourstudio.filemaster.engine.PdfEngine
import com.yourstudio.filemaster.engine.ScanFile
import com.yourstudio.filemaster.engine.WrongPassword
import com.yourstudio.filemaster.engine.ZipEngine
import com.yourstudio.filemaster.tools.CaseScreen
import com.yourstudio.filemaster.tools.FileMasterTools
import com.yourstudio.filemaster.tools.UnicodeScreen
import com.yourstudio.filemaster.tools.speechChunks
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.tool.ToolDefinition
import com.yourstudio.shared.core.tool.ToolSearch
import com.yourstudio.shared.designsystem.theme.PortfolioTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale
import kotlin.random.Random

private class Host(override val tool: ToolDefinition) : ToolHost {
    val copied = mutableListOf<String>()
    override val restoredPayload: String? = null
    override fun saveToHistory(summary: String, detail: String, payload: String, announce: Boolean) {}
    override fun copy(label: String, text: String) { copied += text }
    override fun share(text: String, subject: String?) {}
    override fun toast(message: String) {}
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EngineTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    /** A PDF whose page i is (100 + i) points wide, so page order can be checked after editing. */
    private fun pdf(pages: Int, name: String = "in.pdf", password: String? = null): File {
        val f = tmp.newFile(name)
        PDDocument().use { d ->
            repeat(pages) { d.addPage(PDPage(PDRectangle(100f + it, 200f))) }
            d.documentInformation.title = "Test $name"
            if (password != null) d.protect(StandardProtectionPolicy("owner-$password", password, AccessPermission()).apply { encryptionKeyLength = 128 })
            d.save(f)
        }
        return f
    }

    private fun widths(f: File) = PDDocument.load(f).use { d -> d.pages.map { it.mediaBox.width.toInt() - 100 } }
    private fun rotations(f: File) = PDDocument.load(f).use { d -> d.pages.map { it.rotation } }

    // ---------------------------------------------------------------- PDF

    @Test fun pdfInfoAndPageEdits() {
        val src = pdf(5)
        val info = PdfEngine.info(src, null)
        assertEquals(5, info.pages); assertEquals("Test in.pdf", info.title); assertEquals(100f, info.firstPage!!.first, 0.01f)
        val out = tmp.newFile("out.pdf")
        // reorder + delete page 2 + rotate the (new) first page
        PdfEngine.edit(src, null, listOf(PageEdit(4, 90), PageEdit(0), PageEdit(2), PageEdit(3)), out)
        assertEquals(listOf(4, 0, 2, 3), widths(out))
        assertEquals(listOf(90, 0, 0, 0), rotations(out))
        assertThrows(IllegalArgumentException::class.java) { PdfEngine.edit(src, null, emptyList(), tmp.newFile("x.pdf")) }
    }

    @Test fun pdfMergeAndSplit() {
        val a = pdf(2, "a.pdf"); val b = pdf(3, "b.pdf")
        val merged = tmp.newFile("m.pdf")
        PdfEngine.merge(listOf(a, b), listOf(null, null), merged)
        assertEquals(listOf(0, 1, 0, 1, 2), widths(merged))
        val parts = PdfEngine.split(merged, null, listOf(0..1, 2..4), tmp.newFolder("split"), "m")
        assertEquals(listOf("m (pages 1–2).pdf", "m (pages 3–5).pdf"), parts.map { it.name })
        assertEquals(listOf(0, 1, 2), widths(parts[1]))
    }

    @Test fun passwordProtectedPdf() {
        val locked = pdf(3, "locked.pdf", password = "secret")
        assertThrows(PasswordNeeded::class.java) { PdfEngine.info(locked, null) }
        val wrong = assertThrows(PasswordNeeded::class.java) { PdfEngine.info(locked, "nope") }
        assertEquals("That password isn't right", wrong.message)
        assertEquals(3, PdfEngine.info(locked, "secret").pages)
        val out = tmp.newFile("unlocked.pdf")
        PdfEngine.edit(locked, "secret", listOf(PageEdit(2), PageEdit(1)), out)
        assertFalse(PdfEngine.info(out, null).encrypted) // the result opens without a password
        assertEquals(listOf(2, 1), widths(out))
        assertThrows(PasswordNeeded::class.java) { PdfEngine.merge(listOf(locked, pdf(1, "z.pdf")), listOf(null, null), tmp.newFile("mm.pdf")) }
    }

    @Test fun photosToPdfPlacesEachPhotoOnItsOwnPage() {
        val out = tmp.newFile("photos.pdf")
        val sizes = listOf(400 to 300, 300 to 600)
        var progress = 0
        PdfEngine.imagesToPdf(2, { i -> Bitmap.createBitmap(sizes[i].first, sizes[i].second, Bitmap.Config.ARGB_8888) }, PageSize.A4, Orientation.Auto, Margin.Small, 0.8f, out) { progress = it }
        assertEquals(2, progress)
        PDDocument.load(out).use { d ->
            assertEquals(2, d.numberOfPages)
            assertTrue(d.getPage(0).mediaBox.width > d.getPage(0).mediaBox.height) // landscape photo -> landscape page
            assertTrue(d.getPage(1).mediaBox.width < d.getPage(1).mediaBox.height)
        }
    }

    // ---------------------------------------------------------------- ZIP

    private fun zip(password: String? = null): File {
        val f = File(tmp.root, "t-${Random.nextInt()}.zip")
        val z = if (password != null) ZipFile(f, password.toCharArray()) else ZipFile(f)
        fun add(name: String, body: String) {
            val p = ZipParameters().apply { fileNameInZip = name; if (password != null) { isEncryptFiles = true; encryptionMethod = EncryptionMethod.AES } }
            z.addStream(body.byteInputStream(), p)
        }
        add("readme.txt", "hello"); add("docs/a.txt", "A".repeat(5000)); add("../evil.txt", "nope")
        z.close()
        return f
    }

    @Test fun zipListsAndExtractsSafely() {
        val e = ZipEngine(zip())
        val items = e.items()
        assertEquals(setOf("readme.txt", "docs/a.txt", "../evil.txt"), items.map { it.path }.toSet())
        assertNull(items.first { it.path == "../evil.txt" }.safePath)
        assertFalse(e.isEncrypted)
        val written = mutableMapOf<String, String>()
        var last = 0L to 0L
        e.extract(items.map { it.path }.toSet(), { p, input -> written[p] = input.readBytes().decodeToString() }, { false }) { d, t -> last = d to t }
        assertEquals(mapOf("readme.txt" to "hello", "docs/a.txt" to "A".repeat(5000)), written) // the ../ entry is skipped
        assertEquals(last.second, last.first)
        e.close()
    }

    @Test fun passwordProtectedZip() {
        val f = zip(password = "pa55")
        val e = ZipEngine(f)
        assertTrue(e.isEncrypted)
        assertTrue(e.items().all { it.encrypted })
        assertThrows(WrongPassword::class.java) { e.extract(setOf("readme.txt"), { _, i -> i.readBytes() }, { false }) { _, _ -> } }
        e.setPassword("wrong")
        assertThrows(WrongPassword::class.java) { e.extract(setOf("readme.txt"), { _, i -> i.readBytes() }, { false }) { _, _ -> } }
        val ok = ZipEngine(f).apply { setPassword("pa55") }
        var text = ""
        ok.extract(setOf("readme.txt"), { _, i -> text = i.readBytes().decodeToString() }, { false }) { _, _ -> }
        assertEquals("hello", text)
    }

    // ---------------------------------------------------------------- duplicates

    @Test fun duplicateScannerComparesContentNotNames() {
        val big = Random(1).nextBytes(100_000)
        val bigVariant = big.copyOf().also { it[99_999] = (it[99_999] + 1).toByte() } // same size, same first 64 KB, different end
        val files = listOf(
            ScanFile("photo.jpg", big.size.toLong()) { big.inputStream() },
            ScanFile("photo (1).jpg", big.size.toLong()) { big.copyOf().inputStream() },
            ScanFile("edited.jpg", bigVariant.size.toLong()) { bigVariant.inputStream() },
            ScanFile("note.txt", 5) { "hello".byteInputStream() },
            ScanFile("other.txt", 5) { "world".byteInputStream() },
            ScanFile("copy.txt", 5) { "hello".byteInputStream() },
            ScanFile("empty1", 0) { ByteArray(0).inputStream() },
            ScanFile("empty2", 0) { ByteArray(0).inputStream() },
            ScanFile("unreadable", 5) { throw java.io.IOException("gone") },
        )
        val groups = DuplicateScanner.scan(files).map { g -> g.map { it.id }.toSet() }
        assertEquals(listOf(setOf("photo.jpg", "photo (1).jpg"), setOf("note.txt", "copy.txt")), groups)
    }

    // ---------------------------------------------------------------- barcodes, speech text

    /** Reads a ZXing BitMatrix back with ZXing's own decoder, proving the generated code scans. */
    private fun decode(kind: BarcodeKind, content: String): String {
        val m = BarcodeRenderer.matrix(kind, content)
        val scale = 4; val w = m.width * scale; val h = (if (kind.linear) 60 else m.height) * scale
        val px = ByteArray(w * h) { i -> val x = (i % w) / scale; val y = if (kind.linear) m.height / 2 else (i / w) / scale; if (m.get(x, y)) 0 else 255.toByte() }
        val src = object : LuminanceSource(w, h) {
            override fun getRow(y: Int, row: ByteArray?) = px.copyOfRange(y * w, y * w + w)
            override fun getMatrix() = px
        }
        return MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(src))).text
    }

    @Test fun generatedBarcodesScanBack() {
        listOf(BarcodeKind.EAN13 to "400638133393", BarcodeKind.UPCA to "03600029145", BarcodeKind.EAN8 to "9638507", BarcodeKind.Code128 to "File-Master 42",
            BarcodeKind.Code39 to "ABC-123", BarcodeKind.ITF to "12345678", BarcodeKind.QR to "https://example.com/ஆ", BarcodeKind.DataMatrix to "DM test", BarcodeKind.Aztec to "Aztec 1", BarcodeKind.PDF417 to "PDF417 test",
        ).forEach { (k, input) ->
            val content = BarcodeMath.validate(k, input).getOrThrow()
            val read = runCatching { decode(k, content) }.getOrElse { "FAILED ${it.javaClass.simpleName}" }
            assertEquals(k.label, content, read)
        }
        val bmp = BarcodeRenderer.bitmap(BarcodeKind.EAN13, "4006381333931", 1200)
        assertTrue(bmp.width in 900..1200 && bmp.height > 300)
    }

    @Test fun speechIsSplitIntoSentences() {
        val parts = speechChunks("Hello there. How are you? Fine!", Locale.ENGLISH)
        assertEquals(listOf("Hello there.", "How are you?", "Fine!"), parts)
        assertTrue(speechChunks("x".repeat(7000), Locale.ENGLISH, 3000).all { it.length <= 3000 })
    }

    // ---------------------------------------------------------------- app

    @Test fun catalogueAndSearch() {
        assertEquals(20, FileMasterTools.all.map { it.id }.toSet().size)
        assertEquals("pdftools", ToolSearch.search(FileMasterTools.all, "merge pdf").first().id)
        assertEquals("phototopdf", ToolSearch.search(FileMasterTools.all, "jpg to pdf").first().id)
        assertEquals("ocr", ToolSearch.search(FileMasterTools.all, "image to text").first().id)
        assertEquals("zip", ToolSearch.search(FileMasterTools.all, "unzip").first().id)
        assertEquals("stt", ToolSearch.search(FileMasterTools.all, "dictation").first().id)
        assertEquals("officetopdf", ToolSearch.search(FileMasterTools.all, "word to pdf").first().id)
        assertEquals("annotatepdf", ToolSearch.search(FileMasterTools.all, "highlight").first().id)
    }

    @Test fun eraserClearsSavedTextsAndCachedResults() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, FileDatabase::class.java).allowMainThreadQueries().build()
        val output = OutputStore(context)
        db.dao().upsertText(SavedTextEntity(kind = "ocr", title = "Receipt", text = "Total 120", at = 1))
        val f = output.newFile("result.pdf").apply { writeText("x") }
        FileEraser(db, output, context).eraseAll()
        assertTrue(db.dao().texts("ocr").first().isEmpty())
        assertFalse(f.exists())
        db.close()
    }

    @Test fun caseAndUnicodeScreens() {
        val host = Host(FileMasterTools.all.first { it.id == "case" })
        compose.setContent { PortfolioTheme { CaseScreen(host) } }
        compose.onNodeWithText("Text").performTextInput("make me title")
        compose.onNodeWithText("Make Me Title").performScrollTo().assertExists()
        compose.onNodeWithText("UPPERCASE").performScrollTo().performClick()
        compose.onNodeWithText("MAKE ME TITLE").performScrollTo().assertExists()
    }

    @Test fun unicodeScreenInspectsEmoji() {
        val host = Host(FileMasterTools.all.first { it.id == "unicode" })
        compose.setContent { PortfolioTheme { UnicodeScreen(host) } }
        compose.onNodeWithText("Text or emoji").performTextInput("₹")
        compose.onNodeWithText("U+20B9 · Indian rupee sign").performScrollTo().assertExists()
    }

    @Test fun signatureIsStampedOnTheChosenPageOnly() {
        val src = pdf(3)
        val sig = android.graphics.Bitmap.createBitmap(40, 20, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.BLUE) }
        val out = tmp.newFile("signed.pdf")
        PdfEngine.stamp(src, 1, sig, com.yourstudio.filemaster.domain.StampBox(0.5f, 0.8f, 0.3f, 0.1f), out)
        PDDocument.load(out).use { d ->
            assertEquals(3, d.numberOfPages)
            assertEquals(listOf(0, 1, 2), widths(out))          // pages kept, in order, not rasterised
            val images = d.pages.map { p -> p.resources?.let { r -> r.xObjectNames.count { r.isImageXObject(it) } } ?: 0 }
            assertEquals(listOf(0, 1, 0), images)
        }
    }
}
