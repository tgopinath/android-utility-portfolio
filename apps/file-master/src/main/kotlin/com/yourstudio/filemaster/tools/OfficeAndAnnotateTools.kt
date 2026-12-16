package com.yourstudio.filemaster.tools

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yourstudio.filemaster.data.OutputStore
import com.yourstudio.filemaster.domain.InkStroke
import com.yourstudio.filemaster.domain.Sizes
import com.yourstudio.filemaster.domain.StampBox
import com.yourstudio.filemaster.engine.OfficeParser
import com.yourstudio.filemaster.engine.OfficePdfRenderer
import com.yourstudio.filemaster.engine.PdfEngine
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.InputField
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.theme.Portfolio
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlin.math.roundToInt

// ================================================================ Office to PDF

@HiltViewModel
class OfficeToPdfViewModel @Inject constructor(@ApplicationContext private val context: Context, val output: OutputStore) : WorkViewModel() {
    fun convert(uri: Uri) = launchWork("Reading the document…") {
        val picked = output.describe(uri)
        val src = File(output.dir, "office-${UUID.randomUUID()}")
        try {
            output.resolver.openInputStream(uri)!!.use { input -> src.outputStream().use { input.copyTo(it) } }
            val doc = OfficeParser.parse(src, picked.name)
            progress("Making the PDF…", null)
            val out = output.newFile(OutputStore.baseName(picked.name) + ".pdf")
            val pages = OfficePdfRenderer.render(doc, out)
            val what = when (doc) { is OfficeParser.Document.Word -> "Word document"; is OfficeParser.Document.Excel -> "${doc.sheets.size} sheet${if (doc.sheets.size == 1) "" else "s"}"; is OfficeParser.Document.PowerPoint -> "${doc.slides.size} slide${if (doc.slides.size == 1) "" else "s"}" }
            Work.Done(listOf(out), "application/pdf", "$what → $pages page${if (pages == 1) "" else "s"} · ${Sizes.format(out.length())}")
        } finally { src.delete() }
    }
}

@Composable
internal fun OfficeToPdfScreen(host: ToolHost, vm: OfficeToPdfViewModel = hiltViewModel()) {
    val work by vm.work.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::convert) }
    ToolBody("Turn Word, Excel and PowerPoint files into PDF on your phone. Nothing is uploaded.") {
        PrimaryButton("Choose a .docx, .xlsx or .pptx file", { pick.launch(OFFICE_MIMES) }, Modifier.fillMaxWidth(), enabled = work !is Work.Running)
        WorkPanel(work, vm.output, host, vm::cancel, vm::dismiss)
        InfoBanner("Keeps the text, headings, bold and italic, lists, tables, pictures, every sheet and each slide's layout. Fonts, colours, charts and shapes are simplified, so check the PDF before sending it. Old .doc, .xls and .ppt files need saving in the newer format first.", tone = BannerTone.Info)
    }
}

private val OFFICE_MIMES = arrayOf(
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "application/vnd.ms-word.document.macroEnabled.12", "application/vnd.ms-excel.sheet.macroEnabled.12",
    "application/vnd.ms-powerpoint.presentation.macroEnabled.12", "application/octet-stream", "application/zip",
)

// ================================================================ Annotate PDF

@HiltViewModel
class AnnotatePdfViewModel @Inject constructor(@ApplicationContext context: Context, val output: OutputStore) : WorkViewModel() {
    private val loader = PdfLoader(context, output)
    val doc = MutableStateFlow<LoadedPdf?>(null)
    val locked = MutableStateFlow<LockedPdf?>(null)
    val unlockError = MutableStateFlow<String?>(null)

    fun open(uri: Uri) = launchWork("Opening PDF…") {
        val (name, f) = loader.copyIn(uri)
        when (val r = loader.load(name, f)) { is LoadedPdf -> { doc.value = r; locked.value = null }; is LockedPdf -> { doc.value = null; locked.value = r } }
        Work.Idle
    }

    fun unlock(pw: String) {
        val l = locked.value ?: return
        launchWork("Unlocking…") {
            try { doc.value = loader.unlock(l, pw); locked.value = null; unlockError.value = null } catch (e: com.yourstudio.filemaster.engine.PasswordNeeded) { unlockError.value = e.message }
            Work.Idle
        }
    }

    /** Saves this page's marks into the working copy, so more pages can be marked before sharing the result. */
    fun apply(page: Int, ink: List<InkStroke>, notes: List<Pair<Bitmap, StampBox>>, onDone: () -> Unit) {
        val d = doc.value ?: return
        launchWork("Saving your marks…") {
            val out = output.newFile(OutputStore.baseName(d.name).removeSuffix(" (annotated)") + " (annotated).pdf")
            PdfEngine.annotate(d.file, page, ink, notes, out)
            doc.value = d.copy(file = out, bytes = out.length())
            withContext(Dispatchers.Main) { onDone() }
            Work.Done(listOf(out), "application/pdf", "Marks added to page ${page + 1} · ${Sizes.format(out.length())}")
        }
    }
}

private enum class Pen(val label: String, val color: Color, val widthFrac: Float, val highlighter: Boolean) {
    Red("Red pen", Color(0xFFD32F2F), 0.004f, false),
    Blue("Blue pen", Color(0xFF1A3DB8), 0.004f, false),
    Highlight("Highlighter", Color(0xFFFFEB3B), 0.025f, true),
    Text("Text", Color(0xFF111111), 0f, false),
}

private data class Mark(val points: List<Offset>, val pen: Pen)
private data class Note(val text: String, val at: Offset, val color: Color)

/** A text note as a transparent picture, so any script prints correctly. Width as a fraction of the page. */
internal fun renderNote(text: String, argb: Int, pagePx: Int): Pair<Bitmap, Float>? {
    if (text.isBlank()) return null
    val paint = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = argb; textSize = pagePx * 0.028f }
    val maxW = (pagePx * 0.6f).toInt()
    val l = StaticLayout.Builder.obtain(text, 0, text.length, paint, maxW).build()
    val w = (0 until l.lineCount).maxOf { l.getLineWidth(it) }.coerceAtLeast(1f).toInt() + 4
    val bmp = createBitmap(w, l.height.coerceAtLeast(1))
    l.draw(android.graphics.Canvas(bmp))
    return bmp to w / pagePx.toFloat()
}

@Composable
internal fun AnnotatePdfScreen(host: ToolHost, vm: AnnotatePdfViewModel = hiltViewModel()) {
    val doc by vm.doc.collectAsStateWithLifecycle()
    val locked by vm.locked.collectAsStateWithLifecycle()
    val unlockError by vm.unlockError.collectAsStateWithLifecycle()
    val work by vm.work.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableIntStateOf(0) }
    var pen by rememberSaveable { mutableStateOf(Pen.Red) }
    val marks = remember { mutableStateListOf<Mark>() } // points as fractions of the page
    val notes = remember { mutableStateListOf<Note>() }
    var typing by remember { mutableStateOf<Offset?>(null) }
    var typed by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { u -> page = 0; marks.clear(); notes.clear(); vm.open(u) } }
    val density = LocalDensity.current

    ToolBody("Draw, highlight and write notes on a PDF. Text in the PDF stays selectable. Everything stays on your phone.") {
        SecondaryButton(if (doc == null) "Choose a PDF" else "Choose another PDF", { pick.launch(arrayOf("application/pdf")) }, Modifier.fillMaxWidth())
        locked?.let { PasswordCard(it.name, unlockError, vm::unlock) }
        doc?.let { d ->
            val pages = d.info.pages
            if (page >= pages) page = 0
            Text("${d.name} · page ${page + 1} of $pages", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Previous", { page--; marks.clear(); notes.clear() }, enabled = page > 0)
                SecondaryButton("Next", { page++; marks.clear(); notes.clear() }, enabled = page < pages - 1)
            }
            SegmentedPicker(Pen.entries, pen, { it.label }, { pen = it })
            val preview by produceState<Bitmap?>(null, d.file, page) { value = withContext(Dispatchers.IO) { runCatching { PdfEngine.withRenderer(d.file) { PdfEngine.render(it, page, 1.5f, 1600) } }.getOrNull() } }
            val pv = preview
            if (pv == null) Text("Loading page…", color = Portfolio.colors.textSecondary)
            else BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(pv.width / pv.height.toFloat()).border(1.dp, Portfolio.colors.border)) {
                val boxW = constraints.maxWidth.toFloat(); val boxH = constraints.maxHeight.toFloat()
                Image(pv.asImageBitmap(), "Page ${page + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                Canvas(Modifier.fillMaxSize()
                    .semantics { contentDescription = "Page ${page + 1}. Draw with your finger, or tap to add text in Text mode." }
                    .pointerInput(pen, boxW, boxH) {
                        if (pen == Pen.Text) detectTapGestures { typing = Offset(it.x / boxW, it.y / boxH); typed = "" }
                        else detectDragGestures(
                            onDragStart = { marks.add(Mark(listOf(Offset(it.x / boxW, it.y / boxH)), pen)) },
                            onDrag = { change, _ -> change.consume(); if (marks.isNotEmpty()) marks[marks.lastIndex] = marks.last().let { m -> m.copy(points = m.points + Offset(change.position.x / boxW, change.position.y / boxH)) } },
                        )
                    }) {
                    marks.forEach { m ->
                        if (m.points.isEmpty()) return@forEach
                        val p = Path().apply { moveTo(m.points[0].x * boxW, m.points[0].y * boxH); m.points.drop(1).forEach { lineTo(it.x * boxW, it.y * boxH) } }
                        drawPath(p, m.pen.color.copy(alpha = if (m.pen.highlighter) 0.35f else 1f), style = Stroke(m.pen.widthFrac * boxW, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
                notes.forEach { n ->
                    Text(n.text, color = n.color, style = MaterialTheme.typography.bodySmall.copy(fontSize = with(density) { (boxW * 0.028f).toSp() }),
                        modifier = Modifier.offset { IntOffset((n.at.x * boxW).roundToInt(), (n.at.y * boxH).roundToInt()) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TertiaryButton("Undo", { if (notes.isNotEmpty() && (marks.isEmpty() || pen == Pen.Text)) notes.removeAt(notes.lastIndex) else if (marks.isNotEmpty()) marks.removeAt(marks.lastIndex) })
                TertiaryButton("Clear page", { marks.clear(); notes.clear() })
            }
            PrimaryButton("Save marks on page ${page + 1}", {
                val pagePx = pv?.width ?: 1000
                val ink = marks.map { m -> InkStroke(m.points.map { it.x to it.y }, m.pen.color.toArgb(), m.pen.widthFrac, m.pen.highlighter) }
                val stamped = notes.mapNotNull { n ->
                    renderNote(n.text, n.color.toArgb(), pagePx)?.let { (bmp, wFrac) ->
                        val ratio = (pv?.let { it.width.toFloat() / it.height } ?: 0.7f)
                        bmp to StampBox(n.at.x.coerceIn(0f, 1f - wFrac.coerceAtMost(1f)), n.at.y.coerceIn(0f, 0.98f), wFrac, wFrac * ratio * bmp.height / bmp.width)
                    }
                }
                vm.apply(page, ink, stamped) { marks.clear(); notes.clear() }
            }, Modifier.fillMaxWidth(), enabled = pv != null && (marks.isNotEmpty() || notes.isNotEmpty()) && work !is Work.Running)
            Text("Save each page's marks before moving to another page. The result builds up, so share it once you're done.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
        }
        WorkPanel(work, vm.output, host, vm::cancel, vm::dismiss)
    }

    typing?.let { at ->
        AlertDialog(
            onDismissRequest = { typing = null },
            title = { Text("Add text") },
            text = { InputField(typed, { typed = it }, "Note", singleLine = false, minLines = 2) },
            confirmButton = { TextButton(onClick = { if (typed.isNotBlank()) notes.add(Note(typed.trim(), at, Pen.Text.color)); typing = null }) { Text("Add") } },
            dismissButton = { TextButton(onClick = { typing = null }) { Text("Cancel") } },
        )
    }
}
