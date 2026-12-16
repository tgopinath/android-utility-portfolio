package com.yourstudio.filemaster

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.yourstudio.filemaster.domain.InkStroke
import com.yourstudio.filemaster.domain.StampBox
import com.yourstudio.filemaster.domain.TransferManifest
import com.yourstudio.filemaster.engine.OfficeParser
import com.yourstudio.filemaster.engine.OfficeParser.Block
import com.yourstudio.filemaster.engine.OfficeParser.Document
import com.yourstudio.filemaster.engine.PdfEngine
import com.yourstudio.filemaster.tools.NearbyShareViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfficeAndShareTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()
    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun zip(name: String, parts: Map<String, Any>): File {
        val f = tmp.newFile(name)
        ZipOutputStream(f.outputStream()).use { z -> parts.forEach { (path, body) -> z.putNextEntry(ZipEntry(path)); z.write(if (body is ByteArray) body else body.toString().toByteArray()); z.closeEntry() } }
        return f
    }

    private val W = """xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main""""

    private fun docx(): File = zip("report.docx", mapOf(
        "word/document.xml" to """<?xml version="1.0"?><w:document $W><w:body>
            <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Quarterly report</w:t></w:r></w:p>
            <w:p><w:pPr><w:jc w:val="center"/></w:pPr><w:r><w:rPr><w:b/></w:rPr><w:t xml:space="preserve">Bold </w:t></w:r><w:r><w:rPr><w:i/><w:b w:val="0"/><w:sz w:val="28"/></w:rPr><w:t>italic 14pt</w:t></w:r></w:p>
            <w:p><w:pPr><w:numPr><w:ilvl w:val="1"/><w:numId w:val="3"/></w:numPr></w:pPr><w:r><w:t>Second-level item</w:t></w:r></w:p>
            <w:tbl><w:tr><w:tc><w:p><w:r><w:t>Name</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>Qty</w:t></w:r></w:p></w:tc></w:tr>
                   <w:tr><w:tc><w:p><w:r><w:t>மாம்பழம்</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>4</w:t></w:r></w:p></w:tc></w:tr></w:tbl>
            <w:p><w:r><w:br w:type="page"/><w:t>After break</w:t></w:r></w:p>
            <w:p><w:r><w:drawing><a:graphic><a:graphicData><a:blip r:embed="rId9"/></a:graphicData></a:graphic></w:drawing></w:r></w:p>
            </w:body></w:document>""",
        "word/styles.xml" to """<?xml version="1.0"?><w:styles $W><w:style w:styleId="Heading1"><w:name w:val="heading 1"/></w:style></w:styles>""",
        "word/_rels/document.xml.rels" to """<?xml version="1.0"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId9" Target="media/image1.png" Type="image"/></Relationships>""",
        "word/media/image1.png" to png(),
    ))

    private fun png(): ByteArray {
        val bmp = android.graphics.Bitmap.createBitmap(20, 10, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }
        return java.io.ByteArrayOutputStream().also { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    @Test fun wordDocumentIsRead() {
        val doc = OfficeParser.parse(docx(), "report.docx") as Document.Word
        val paras = doc.blocks.filterIsInstance<Block.Para>()
        assertEquals("Quarterly report", paras[0].text); assertEquals(1, paras[0].heading)
        val runs = paras[1].runs
        assertTrue(runs[0].bold); assertFalse(runs[1].bold); assertTrue(runs[1].italic); assertEquals(14f, runs[1].sizePt!!, 0f)
        assertEquals(OfficeParser.Align.CENTER, paras[1].align)
        assertEquals(1, paras[2].listLevel)
        assertEquals(listOf(listOf("Name", "Qty"), listOf("மாம்பழம்", "4")), doc.blocks.filterIsInstance<Block.Table>().single().rows)
        val breakAt = doc.blocks.indexOf(Block.PageBreak)
        assertEquals("After break", (doc.blocks[breakAt + 1] as Block.Para).text)
        assertEquals(1, doc.blocks.filterIsInstance<Block.Picture>().size)
    }

    @Test fun excelWorkbookIsRead() {
        val f = zip("sales.xlsx", mapOf(
            "xl/workbook.xml" to """<workbook xmlns:r="r"><sheets><sheet name="Sales" sheetId="1" r:id="rId1"/><sheet name="Hidden" state="hidden" r:id="rId2"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<Relationships><Relationship Id="rId1" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Target="/xl/worksheets/sheet2.xml"/></Relationships>""",
            "xl/sharedStrings.xml" to """<sst><si><t>Item</t></si><si><r><t>Pri</t></r><r><t>ce</t></r></si></sst>""",
            "xl/styles.xml" to """<styleSheet><numFmts><numFmt numFmtId="164" formatCode="dd/mm/yyyy"/></numFmts><cellXfs><xf numFmtId="0"/><xf numFmtId="164"/></cellXfs></styleSheet>""",
            "xl/worksheets/sheet1.xml" to """<worksheet><sheetData>
                <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c><c r="D1" t="inlineStr"><is><t>Note</t></is></c></row>
                <row r="2"><c r="A2" t="str"><v>Tea</v></c><c r="B2"><v>12.5</v></c><c r="C2" t="b"><v>1</v></c><c r="D2" s="1"><v>46372</v></c></row>
                <row r="3"><c r="B3"><v>0.1</v></c><c r="C3"><v>3.0</v></c></row>
              </sheetData></worksheet>""",
            "xl/worksheets/sheet2.xml" to "<worksheet/>",
        ))
        val doc = OfficeParser.parse(f, "sales.xlsx") as Document.Excel
        assertEquals(listOf("Sales"), doc.sheets.map { it.name })
        assertEquals(listOf(listOf("Item", "Price", "", "Note"), listOf("Tea", "12.5", "TRUE", "2026-12-16"), listOf("", "0.1", "3", "")), doc.sheets[0].rows)
    }

    @Test fun excelHelpers() {
        assertEquals(0, OfficeParser.columnIndex("A1")); assertEquals(27, OfficeParser.columnIndex("AB7"))
        assertTrue(OfficeParser.isDateFormat(14, null)); assertFalse(OfficeParser.isDateFormat(0, null))
        assertFalse(OfficeParser.isDateFormat(165, "0.00\"days\"")); assertTrue(OfficeParser.isDateFormat(166, "[\$-409]mmm d, yyyy"))
        assertEquals("2026-12-16 06:00", OfficeParser.formatNumber("46372.25", true))
        assertEquals("ppt/media/a.png", OfficeParser.resolve("ppt/slides", "../media/a.png"))
    }

    @Test fun powerPointSlidesAreRead() {
        val f = zip("deck.pptx", mapOf(
            "ppt/presentation.xml" to """<p:presentation xmlns:p="p" xmlns:r="r"><p:sldIdLst><p:sldId id="256" r:id="rId2"/></p:sldIdLst><p:sldSz cx="12192000" cy="6858000"/></p:presentation>""",
            "ppt/_rels/presentation.xml.rels" to """<Relationships><Relationship Id="rId2" Target="slides/slide1.xml"/></Relationships>""",
            "ppt/slides/slide1.xml" to """<p:sld xmlns:p="p" xmlns:a="a" xmlns:r="r"><p:cSld><p:spTree>
                <p:sp><p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr><p:spPr/><p:txBody><a:p><a:r><a:t>Roadmap</a:t></a:r></a:p></p:txBody></p:sp>
                <p:sp><p:spPr><a:xfrm><a:off x="1270000" y="2540000"/><a:ext cx="6350000" cy="1270000"/></a:xfrm></p:spPr>
                  <p:txBody><a:p><a:pPr lvl="1"/><a:r><a:rPr sz="2400" b="1"/><a:t>Ship it</a:t></a:r></a:p></p:txBody></p:sp>
                <p:pic><p:blipFill><a:blip r:embed="rId5"/></p:blipFill><p:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="127000" cy="127000"/></a:xfrm></p:spPr></p:pic>
              </p:spTree></p:cSld></p:sld>""",
            "ppt/slides/_rels/slide1.xml.rels" to """<Relationships><Relationship Id="rId5" Target="../media/image1.png"/></Relationships>""",
            "ppt/media/image1.png" to png(),
        ))
        val doc = OfficeParser.parse(f, "deck.pptx") as Document.PowerPoint
        assertEquals(960f, doc.widthPt, 0.01f); assertEquals(540f, doc.heightPt, 0.01f)
        val items = doc.slides.single().items
        assertTrue(items[0].isTitle); assertEquals("Roadmap", items[0].paras.single().text); assertNull(items[0].x)
        assertEquals(100f, items[1].x!!, 0.01f); assertEquals(200f, items[1].y!!, 0.01f); assertEquals(500f, items[1].w!!, 0.01f)
        assertEquals(24f, items[1].paras.single().runs.single().sizePt!!, 0f); assertEquals(1, items[1].paras.single().listLevel)
        assertTrue(items[2].picture != null); assertEquals(10f, items[2].w!!, 0.01f)
    }

    /** Robolectric has no native PdfDocument, so layout is checked on bitmap pages; the PDF writing itself is Android's. */
    private class BitmapSink : com.yourstudio.filemaster.engine.OfficePdfRenderer.PageSink {
        val sizes = mutableListOf<Pair<Int, Int>>()
        override fun start(width: Int, height: Int, number: Int): android.graphics.Canvas {
            sizes += width to height
            return android.graphics.Canvas(android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888))
        }
        override fun finishPage() {}
    }

    @Test fun layoutPaginates() {
        val r = com.yourstudio.filemaster.engine.OfficePdfRenderer
        val word = BitmapSink()
        assertEquals(2, r.layOut(OfficeParser.parse(docx(), "report.docx"), word)) // the page break starts page 2
        assertEquals(595 to 842, word.sizes[0])
        // A long document flows onto more pages.
        val long = Document.Word(List(300) { Block.Para(listOf(OfficeParser.Run("Line $it of a long document that wraps across the page width. ".repeat(3)))) })
        assertTrue(r.layOut(long, BitmapSink()) > 5)
        // A wide sheet goes landscape; each slide is one page at the slide's size.
        val wide = Document.Excel(listOf(OfficeParser.Sheet("Wide", listOf(List(10) { "c$it" }, List(10) { "$it" }))))
        val sheet = BitmapSink(); r.layOut(wide, sheet); assertEquals(842 to 595, sheet.sizes[0])
        val deck = Document.PowerPoint(960f, 540f, List(3) { OfficeParser.Slide(listOf(OfficeParser.SlideItem(null, null, null, null, listOf(Block.Para(listOf(OfficeParser.Run("Slide $it")))), isTitle = true))) })
        val slides = BitmapSink(); assertEquals(3, r.layOut(deck, slides)); assertEquals(960 to 540, slides.sizes[2])
        assertTrue(runCatching { r.layOut(Document.Excel(listOf(OfficeParser.Sheet("Empty", emptyList()))), BitmapSink()) }.isFailure)
    }

    @Test fun notAnOfficeFile() {
        val f = tmp.newFile("old.doc").apply { writeBytes(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte())) }
        val e = runCatching { OfficeParser.parse(f, "old.doc") }.exceptionOrNull()
        assertTrue(e?.message.orEmpty().contains("Old .doc"))
    }

    @Test fun annotationsAreVectorAndOnlyOnTheChosenPage() {
        val src = tmp.newFile("in.pdf")
        PDDocument().use { d -> repeat(2) { d.addPage(PDPage(PDRectangle.A4)) }; d.save(src) }
        val note = android.graphics.Bitmap.createBitmap(30, 10, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.BLACK) }
        val out = tmp.newFile("out.pdf")
        PdfEngine.annotate(src, 1, listOf(InkStroke(listOf(0.1f to 0.1f, 0.5f to 0.5f), android.graphics.Color.RED, 0.004f), InkStroke(listOf(0.2f to 0.3f, 0.8f to 0.3f), android.graphics.Color.YELLOW, 0.02f, highlighter = true)),
            listOf(note to StampBox(0.1f, 0.8f, 0.3f, 0.05f)), out)
        PDDocument.load(out).use { d ->
            assertEquals(2, d.numberOfPages)
            val content = String(d.getPage(1).contents.readBytes(), Charsets.ISO_8859_1)
            assertTrue(content.contains(" l") && content.contains("S")) // line-to and stroke operators: real vector ink
            assertEquals(1, d.getPage(1).resources.extGStateNames.count()) // the see-through highlighter
            assertEquals(1, d.getPage(1).resources.xObjectNames.count()) // the text note
            assertEquals(0, d.getPage(0).resources?.xObjectNames?.count() ?: 0)
        }
    }

    @Test fun transferManifestRoundTripAndSafety() {
        val m = TransferManifest(listOf(TransferManifest.Entry(7, "photo.jpg", 1234, "image/jpeg"), TransferManifest.Entry(8, "notes.txt", 10, "text/plain")))
        assertEquals(m, TransferManifest.decode(m.encode()))
        assertEquals(1244, m.totalBytes)
        assertNull(TransferManifest.decode("hello".toByteArray()))
        assertNull(TransferManifest.decode("""{"app":"other","v":1,"files":[]}""".toByteArray()))
        assertEquals("passwd", TransferManifest.safeIncomingName("../../etc/passwd"))
        assertEquals("evil.sh", TransferManifest.safeIncomingName("..\\..\\.evil.sh"))
        assertEquals("a_b.txt", TransferManifest.safeIncomingName("a:b.txt"))
        assertEquals("file", TransferManifest.safeIncomingName("   "))
    }

    @Test fun nearbyPermissionsPerAndroidVersion() {
        assertEquals(listOf(android.Manifest.permission.ACCESS_FINE_LOCATION), NearbyShareViewModel.permissions(29))
        assertTrue(NearbyShareViewModel.permissions(31).containsAll(listOf(android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.ACCESS_FINE_LOCATION)))
        val t = NearbyShareViewModel.permissions(34)
        assertTrue(android.Manifest.permission.NEARBY_WIFI_DEVICES in t); assertFalse(android.Manifest.permission.ACCESS_FINE_LOCATION in t)
    }
}
