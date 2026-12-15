package com.yourstudio.filemaster.tools

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.compose.ui.unit.dp
import com.yourstudio.filemaster.data.OutputStore
import com.yourstudio.filemaster.domain.Margin
import com.yourstudio.filemaster.domain.Orientation
import com.yourstudio.filemaster.domain.PageEdit
import com.yourstudio.filemaster.domain.PageRanges
import com.yourstudio.filemaster.domain.PageSize
import com.yourstudio.filemaster.domain.Sizes
import com.yourstudio.filemaster.engine.ImageEngine
import com.yourstudio.filemaster.engine.ImageFormat
import com.yourstudio.filemaster.engine.PasswordNeeded
import com.yourstudio.filemaster.engine.PdfEngine
import com.yourstudio.filemaster.engine.PdfInfo
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.DropdownPicker
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.InputField
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.ResultCard
import com.yourstudio.shared.designsystem.component.ResultLine
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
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

/** A PDF copied into the cache. Password-protected ones get an unlocked working copy once the password is given. */
data class LoadedPdf(val name: String, val file: File, val info: PdfInfo, val bytes: Long, val wasProtected: Boolean)
data class LockedPdf(val name: String, val file: File)

/** Copies a picked PDF into the cache and reads it; shared by the three PDF tools. */
internal class PdfLoader(private val context: Context, private val output: OutputStore) {
    fun copyIn(uri: Uri): Pair<String, File> {
        val picked = output.describe(uri)
        val f = File(output.dir, "src-${UUID.randomUUID()}.pdf")
        output.resolver.openInputStream(uri)!!.use { input -> f.outputStream().use { input.copyTo(it) } }
        return picked.name to f
    }

    /** Null info means it's locked. */
    fun load(name: String, file: File): Any = try {
        LoadedPdf(name, file, PdfEngine.info(file, null), file.length(), false)
    } catch (e: PasswordNeeded) { LockedPdf(name, file) }

    /** Checks the password, then writes an unlocked copy so pages can be previewed and edited. */
    fun unlock(locked: LockedPdf, password: String): LoadedPdf {
        val info = PdfEngine.info(locked.file, password)
        val open = File(output.dir, "unlocked-${UUID.randomUUID()}.pdf")
        PdfEngine.edit(locked.file, password, (0 until info.pages).map { PageEdit(it) }, open)
        return LoadedPdf(locked.name, open, PdfEngine.info(open, null), locked.file.length(), true)
    }
}

@Composable
internal fun PasswordCard(name: String, error: String?, onUnlock: (String) -> Unit) {
    var pw by remember { mutableStateOf("") }
    PortfolioCard(Modifier.fillMaxWidth()) {
        Text("$name is password-protected", style = MaterialTheme.typography.titleSmall)
        InputField(pw, { pw = it }, "Password", keyboardType = KeyboardType.Password, error = error)
        Text("The password is used only on this phone to open the file. Files you create from it won't have a password.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
        PrimaryButton("Unlock", { onUnlock(pw) }, enabled = pw.isNotEmpty())
    }
}

// ================================================================ 76 PDF Tools

private enum class PdfMode(val label: String) { Pages("Pages"), Merge("Merge"), Split("Split"), Info("Info") }

data class MergeItem(val name: String, val file: File, val pages: Int?, val password: String? = null)

@HiltViewModel
class PdfToolsViewModel @Inject constructor(@ApplicationContext context: Context, val output: OutputStore) : WorkViewModel() {
    private val loader = PdfLoader(context, output)
    val doc = MutableStateFlow<LoadedPdf?>(null)
    val locked = MutableStateFlow<LockedPdf?>(null)
    val unlockError = MutableStateFlow<String?>(null)
    val edits = MutableStateFlow<List<PageEdit>>(emptyList())
    val selected = MutableStateFlow<Set<Int>>(emptySet())
    val merge = MutableStateFlow<List<MergeItem>>(emptyList())

    private fun setDoc(d: LoadedPdf) { doc.value = d; locked.value = null; edits.value = (0 until d.info.pages).map { PageEdit(it) }; selected.value = emptySet() }

    fun open(uri: Uri) = launchWork("Opening PDF…") {
        val (name, f) = loader.copyIn(uri)
        when (val r = loader.load(name, f)) { is LoadedPdf -> setDoc(r); is LockedPdf -> { doc.value = null; locked.value = r } }
        Work.Idle
    }
    fun unlock(pw: String) {
        val l = locked.value ?: return
        launchWork("Unlocking…") {
            try { setDoc(loader.unlock(l, pw)); unlockError.value = null } catch (e: PasswordNeeded) { unlockError.value = e.message }
            Work.Idle
        }
    }

    fun rotate(i: Int) { edits.value = edits.value.toMutableList().also { it[i] = it[i].rotated(90) } }
    fun rotateAll() { edits.value = edits.value.map { it.rotated(90) } }
    fun remove(i: Int) { edits.value = edits.value.filterIndexed { j, _ -> j != i }; selected.value = selected.value.filter { it != i }.map { if (it > i) it - 1 else it }.toSet() }
    fun move(i: Int, by: Int) {
        val to = i + by
        if (to !in edits.value.indices) return
        edits.value = edits.value.moved(i, by)
        selected.value = selected.value.map { when (it) { i -> to; to -> i; else -> it } }.toSet()
    }
    fun toggle(i: Int) { selected.value = if (i in selected.value) selected.value - i else selected.value + i }
    fun reset() { doc.value?.let { setDoc(it) } }

    private fun base() = OutputStore.baseName(doc.value?.name ?: "document")

    fun save(onlySelected: Boolean) {
        val d = doc.value ?: return
        val list = if (onlySelected) edits.value.filterIndexed { i, _ -> i in selected.value } else edits.value
        launchWork(if (onlySelected) "Extracting pages…" else "Saving PDF…") {
            val out = output.newFile(base() + if (onlySelected) " (extract).pdf" else " (edited).pdf")
            PdfEngine.edit(d.file, null, list, out)
            Work.Done(listOf(out), "application/pdf", "${list.size} page${if (list.size == 1) "" else "s"} · ${Sizes.format(out.length())}")
        }
    }

    fun split(ranges: List<IntRange>) {
        val d = doc.value ?: return
        launchWork("Splitting…") {
            val dir = output.newFile("x").parentFile!!
            val files = PdfEngine.split(d.file, null, ranges, dir, base())
            Work.Done(files, "application/pdf", "${files.size} PDFs created")
        }
    }

    fun addToMerge(uris: List<Uri>) = launchWork("Adding PDFs…") {
        val added = uris.map { u ->
            val (name, f) = loader.copyIn(u)
            when (val r = loader.load(name, f)) { is LoadedPdf -> MergeItem(name, f, r.info.pages); else -> MergeItem(name, f, null) }
        }
        merge.value = merge.value + added
        Work.Idle
    }
    fun setMergePassword(i: Int, pw: String) { merge.value = merge.value.toMutableList().also { it[i] = it[i].copy(password = pw) } }
    fun moveMerge(i: Int, by: Int) { merge.value = merge.value.moved(i, by) }
    fun removeMerge(i: Int) { merge.value = merge.value.filterIndexed { j, _ -> j != i } }
    fun runMerge() {
        val items = merge.value
        launchWork("Merging ${items.size} PDFs…") {
            val out = output.newFile(OutputStore.baseName(items.first().name) + " (merged).pdf")
            PdfEngine.merge(items.map { it.file }, items.map { it.password }, out)
            val pages = PdfEngine.info(out, null).pages
            Work.Done(listOf(out), "application/pdf", "Merged · $pages pages · ${Sizes.format(out.length())}")
        }
    }
}

@Composable
internal fun PdfToolsScreen(host: ToolHost, vm: PdfToolsViewModel = hiltViewModel()) {
    val work by vm.work.collectAsStateWithLifecycle()
    val doc by vm.doc.collectAsStateWithLifecycle()
    val locked by vm.locked.collectAsStateWithLifecycle()
    val unlockError by vm.unlockError.collectAsStateWithLifecycle()
    var mode by rememberSaveable { mutableStateOf(PdfMode.Pages) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::open) }
    val pickMany = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) vm.addToMerge(it) }

    ToolBody("Rotate, reorder, delete, extract, split and merge PDF pages. Pages are copied as they are, so text stays sharp and selectable.") {
        SegmentedPicker(PdfMode.entries, mode, { it.label }, { mode = it })
        if (mode == PdfMode.Merge) MergePanel(vm, host) { pickMany.launch(arrayOf("application/pdf")) }
        else {
            val d = doc
            SecondaryButton(if (d == null) "Choose a PDF" else "Choose another PDF", { pick.launch(arrayOf("application/pdf")) }, Modifier.fillMaxWidth())
            locked?.let { PasswordCard(it.name, unlockError, vm::unlock) }
            if (d == null && locked == null && work !is Work.Running) EmptyState("No PDF open", "Choose a PDF from your phone or cloud storage.", icon = Icons.Outlined.PictureAsPdf)
            if (d != null) {
                Text("${d.name} · ${d.info.pages} pages · ${Sizes.format(d.bytes)}", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
                when (mode) {
                    PdfMode.Pages -> PagesPanel(d, vm)
                    PdfMode.Split -> SplitPanel(d, vm)
                    PdfMode.Info -> InfoPanel(d, host)
                    PdfMode.Merge -> Unit
                }
            }
        }
        WorkPanel(work, vm.output, host, vm::cancel, vm::dismiss)
    }
}

@Composable
private fun PagesPanel(d: LoadedPdf, vm: PdfToolsViewModel) {
    val edits by vm.edits.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    Text("Tap pages to select them for extracting. Use the arrows to reorder.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TertiaryButton("Rotate all", vm::rotateAll)
        TertiaryButton(if (selected.size == edits.size) "Select none" else "Select all", { if (selected.size == edits.size) edits.indices.forEach { if (it in selected) vm.toggle(it) } else edits.indices.forEach { if (it !in selected) vm.toggle(it) } })
        TertiaryButton("Reset", vm::reset)
    }
    edits.forEachIndexed { i, e ->
        ItemCard({ vm.toggle(i) }, selected = i in selected) {
            Row(Modifier.rotate(e.rotation.toFloat())) {
                Thumb(d.file.path + e.source) { PdfEngine.withRenderer(d.file) { PdfEngine.render(it, e.source, 0.35f, 400) } }
            }
            TitleBlock("${i + 1}. Page ${e.source + 1}", if (e.rotation != 0) "Rotated ${e.rotation}°" else null)
            IconButton(onClick = { vm.move(i, -1) }, enabled = i > 0) { Icon(Icons.Outlined.KeyboardArrowUp, "Move page ${e.source + 1} up") }
            IconButton(onClick = { vm.move(i, 1) }, enabled = i < edits.lastIndex) { Icon(Icons.Outlined.KeyboardArrowDown, "Move page ${e.source + 1} down") }
            IconButton(onClick = { vm.rotate(i) }) { Icon(Icons.AutoMirrored.Outlined.RotateRight, "Rotate page ${e.source + 1}") }
            IconButton(onClick = { vm.remove(i) }, enabled = edits.size > 1) { Icon(Icons.Outlined.Close, "Delete page ${e.source + 1}") }
        }
    }
    val changed = edits != (0 until d.info.pages).map { PageEdit(it) }
    PrimaryButton("Save edited PDF (${edits.size} pages)", { vm.save(false) }, enabled = changed || d.wasProtected)
    if (selected.isNotEmpty()) SecondaryButton("Extract ${selected.size} selected page${if (selected.size == 1) "" else "s"}", { vm.save(true) }, Modifier.fillMaxWidth())
}

@Composable
private fun SplitPanel(d: LoadedPdf, vm: PdfToolsViewModel) {
    var byRanges by rememberSaveable { mutableStateOf(false) }
    var every by rememberSaveable { mutableStateOf("1") }
    var ranges by rememberSaveable { mutableStateOf("") }
    SegmentedPicker(listOf(false, true), byRanges, { if (it) "By ranges" else "Every N pages" }, { byRanges = it })
    val result: Result<List<IntRange>> = if (!byRanges) {
        val n = every.toIntOrNull()
        if (n == null || n < 1) Result.failure(IllegalArgumentException("Enter a number of pages")) else Result.success(PageRanges.splitEvery(d.info.pages, n))
    } else {
        val parts = ranges.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) Result.failure(IllegalArgumentException("Enter ranges, e.g. 1-3, 4-6, 7-"))
        else runCatching { parts.map { p -> PageRanges.parse(p, d.info.pages).getOrThrow().let { it.min()..it.max() } } }
    }
    if (!byRanges) NumberInput(every, { every = it }, "Pages per file", allowDecimal = false)
    else InputField(ranges, { ranges = it }, "Ranges", supporting = "Each comma-separated range becomes one file: 1-3, 4-6, 7-")
    result.onSuccess { r ->
        InfoBanner("${r.size} file${if (r.size == 1) "" else "s"}: " + r.take(6).joinToString(", ") { if (it.first == it.last) "${it.first + 1}" else "${it.first + 1}–${it.last + 1}" } + if (r.size > 6) "…" else "")
        if (r.size > 200) InfoBanner("That's a lot of files — consider a larger number.", tone = BannerTone.Warning)
    }.onFailure { InfoBanner(it.message ?: "Check the ranges", tone = BannerTone.Error) }
    PrimaryButton("Split", { vm.split(result.getOrThrow()) }, enabled = result.isSuccess && (result.getOrNull()?.size ?: 0) in 1..500)
}

@Composable
private fun InfoPanel(d: LoadedPdf, host: ToolHost) {
    val i = d.info
    val lines = listOfNotNull(
        ResultLine("Pages", i.pages.toString(), emphasized = true),
        ResultLine("File size", Sizes.format(d.bytes)),
        ResultLine("PDF version", i.version.toString()),
        ResultLine("Password-protected", if (d.wasProtected) "Yes" else "No"),
        i.firstPage?.let { (w, h) -> ResultLine("Page size", "%.0f × %.0f mm".format(w / 72 * 25.4, h / 72 * 25.4) + paperName(w, h)) },
        i.title?.let { ResultLine("Title", it) }, i.author?.let { ResultLine("Author", it) }, i.subject?.let { ResultLine("Subject", it) },
        i.keywords?.let { ResultLine("Keywords", it) }, i.creator?.let { ResultLine("Created with", it) }, i.producer?.let { ResultLine("Producer", it) },
        i.created?.let { ResultLine("Created", dateTime(it.timeInMillis)) }, i.modified?.let { ResultLine("Modified", dateTime(it.timeInMillis)) },
    )
    ResultCard(lines, title = d.name, onCopy = { host.copy("PDF info", lines.joinToString("\n") { "${it.label}: ${it.value}" }) })
}

private fun paperName(w: Float, h: Float): String {
    val (a, b) = minOf(w, h) to maxOf(w, h)
    fun near(x: Float, y: Float) = kotlin.math.abs(a - x) < 4 && kotlin.math.abs(b - y) < 4
    return when { near(595f, 842f) -> " (A4)"; near(612f, 792f) -> " (Letter)"; near(612f, 1008f) -> " (Legal)"; near(420f, 595f) -> " (A5)"; else -> "" }
}

@Composable
private fun MergePanel(vm: PdfToolsViewModel, host: ToolHost, onAdd: () -> Unit) {
    val items by vm.merge.collectAsStateWithLifecycle()
    SecondaryButton("Add PDFs", onAdd, Modifier.fillMaxWidth())
    if (items.isEmpty()) Text("Add two or more PDFs. They're joined in the order shown.", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
    items.forEachIndexed { i, m ->
        ItemCard(null) {
            TitleBlock("${i + 1}. ${m.name}", m.pages?.let { "$it pages" } ?: "Password-protected")
            IconButton(onClick = { vm.moveMerge(i, -1) }, enabled = i > 0) { Icon(Icons.Outlined.KeyboardArrowUp, "Move ${m.name} up") }
            IconButton(onClick = { vm.moveMerge(i, 1) }, enabled = i < items.lastIndex) { Icon(Icons.Outlined.KeyboardArrowDown, "Move ${m.name} down") }
            IconButton(onClick = { vm.removeMerge(i) }) { Icon(Icons.Outlined.Close, "Remove ${m.name}") }
        }
        if (m.pages == null) InputField(m.password.orEmpty(), { vm.setMergePassword(i, it) }, "Password for ${m.name}", keyboardType = KeyboardType.Password)
    }
    if (items.size >= 2) {
        Text("Total ${items.sumOf { it.pages ?: 0 }} pages" + if (items.any { it.pages == null }) " + protected files" else "", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
        PrimaryButton("Merge ${items.size} PDFs", vm::runMerge, enabled = items.all { it.pages != null || !it.password.isNullOrEmpty() })
    }
    @Suppress("UNUSED_EXPRESSION") host
}

// ================================================================ 79 Photo to PDF

enum class PdfQuality(val label: String, val maxSide: Int, val jpeg: Float) { High("High", 2480, 0.9f), Medium("Medium", 1754, 0.8f), Small("Small file", 1240, 0.6f) }

@HiltViewModel
class PhotoPdfViewModel @Inject constructor(val output: OutputStore) : WorkViewModel() {
    val photos = MutableStateFlow<List<Uri>>(emptyList())
    fun add(uris: List<Uri>) { photos.value = (photos.value + uris).distinct().take(200) }
    fun move(i: Int, by: Int) { photos.value = photos.value.moved(i, by) }
    fun remove(i: Int) { photos.value = photos.value.filterIndexed { j, _ -> j != i } }
    fun clear() { photos.value = emptyList() }

    fun build(name: String, size: PageSize, orientation: Orientation, margin: Margin, q: PdfQuality) {
        val list = photos.value
        launchWork("Creating PDF…") {
            val out = output.newFile(OutputStore.safeName(name.ifBlank { "Photos" }).removeSuffix(".pdf") + ".pdf")
            PdfEngine.imagesToPdf(list.size, { i -> ImageEngine.decode(ImageEngine.source(output.resolver, list[i]), maxSide = q.maxSide) },
                size, orientation, margin, q.jpeg, out) { done -> progress("Adding photo $done of ${list.size}…", done / list.size.toFloat()) }
            Work.Done(listOf(out), "application/pdf", "${list.size} page${if (list.size == 1) "" else "s"} · ${Sizes.format(out.length())}")
        }
    }
}

@Composable
internal fun PhotoToPdfScreen(host: ToolHost, vm: PhotoPdfViewModel = hiltViewModel()) {
    val photos by vm.photos.collectAsStateWithLifecycle()
    val work by vm.work.collectAsStateWithLifecycle()
    var size by rememberSaveable { mutableStateOf(PageSize.A4) }
    var orientation by rememberSaveable { mutableStateOf(Orientation.Auto) }
    var margin by rememberSaveable { mutableStateOf(Margin.Small) }
    var quality by rememberSaveable { mutableStateOf(PdfQuality.Medium) }
    var name by rememberSaveable { mutableStateOf("Photos") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { vm.add(it) }
    ToolBody("Turn photos into one PDF — receipts, notes, documents. Each photo becomes a page.") {
        SecondaryButton(if (photos.isEmpty()) "Choose photos" else "Add more photos", { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth())
        photos.forEachIndexed { i, u ->
            ItemCard(null) {
                Thumb(u) { ImageEngine.decode(ImageEngine.source(vm.output.resolver, u), maxSide = 200) }
                TitleBlock("Page ${i + 1}", null)
                IconButton(onClick = { vm.move(i, -1) }, enabled = i > 0) { Icon(Icons.Outlined.KeyboardArrowUp, "Move page ${i + 1} up") }
                IconButton(onClick = { vm.move(i, 1) }, enabled = i < photos.lastIndex) { Icon(Icons.Outlined.KeyboardArrowDown, "Move page ${i + 1} down") }
                IconButton(onClick = { vm.remove(i) }) { Icon(Icons.Outlined.Close, "Remove page ${i + 1}") }
            }
        }
        if (photos.isNotEmpty()) {
            SectionTitle("Page setup")
            SegmentedPicker(PageSize.entries, size, { it.label }, { size = it })
            if (size != PageSize.Fit) SegmentedPicker(Orientation.entries, orientation, { it.label }, { orientation = it })
            DropdownPicker(Margin.entries, margin, "Margins", { it.label }, { margin = it })
            SegmentedPicker(PdfQuality.entries, quality, { it.label }, { quality = it })
            InputField(name, { name = it }, "File name")
            PrimaryButton("Create PDF", { vm.build(name, size, orientation, margin, quality) }, enabled = work !is Work.Running)
            TertiaryButton("Clear all", vm::clear)
        }
        WorkPanel(work, vm.output, host, vm::cancel, vm::dismiss)
    }
}

// ================================================================ 80 PDF to Image

@HiltViewModel
class PdfToImageViewModel @Inject constructor(@ApplicationContext context: Context, val output: OutputStore) : WorkViewModel() {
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
            try { doc.value = loader.unlock(l, pw); locked.value = null; unlockError.value = null } catch (e: PasswordNeeded) { unlockError.value = e.message }
            Work.Idle
        }
    }

    fun convert(pages: List<Int>, format: ImageFormat, dpi: Int, quality: Int) {
        val d = doc.value ?: return
        launchWork("Converting pages…") {
            val dir = output.newFile("x").parentFile!!
            val base = OutputStore.baseName(d.name)
            val files = PdfEngine.withRenderer(d.file) { r ->
                pages.mapIndexed { n, p ->
                    progress("Page ${p + 1} (${n + 1} of ${pages.size})…", n / pages.size.toFloat())
                    val bmp = PdfEngine.render(r, p, dpi / 72f, 6000)
                    try { File(dir, "$base - page ${p + 1}.${format.ext}").also { ImageEngine.encode(bmp, format, quality, it) } } finally { bmp.recycle() }
                }
            }
            Work.Done(files, format.mime, "${files.size} image${if (files.size == 1) "" else "s"} · ${Sizes.format(files.sumOf { it.length() })}")
        }
    }
}

@Composable
internal fun PdfToImageScreen(host: ToolHost, vm: PdfToImageViewModel = hiltViewModel()) {
    val doc by vm.doc.collectAsStateWithLifecycle()
    val locked by vm.locked.collectAsStateWithLifecycle()
    val unlockError by vm.unlockError.collectAsStateWithLifecycle()
    val work by vm.work.collectAsStateWithLifecycle()
    var pages by rememberSaveable { mutableStateOf("") }
    var format by rememberSaveable { mutableStateOf(ImageFormat.PNG) }
    var dpi by rememberSaveable { mutableStateOf(150) }
    var quality by rememberSaveable { mutableStateOf(85f) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { u -> pages = ""; vm.open(u) } }
    ToolBody("Save PDF pages as images. Higher resolution gives sharper text and bigger files.") {
        SecondaryButton(if (doc == null) "Choose a PDF" else "Choose another PDF", { pick.launch(arrayOf("application/pdf")) }, Modifier.fillMaxWidth())
        locked?.let { PasswordCard(it.name, unlockError, vm::unlock) }
        doc?.let { d ->
            Text("${d.name} · ${d.info.pages} pages", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, minOf(1, d.info.pages - 1)).distinct().forEach { p -> Thumb(d.file.path + p, 96.dp) { PdfEngine.withRenderer(d.file) { PdfEngine.render(it, p, 0.5f, 500) } } }
            }
            InputField(pages, { pages = it }, "Pages", supporting = "Leave empty for all, or e.g. 1-3, 5")
            val selection = if (pages.isBlank()) Result.success((0 until d.info.pages).toList()) else PageRanges.parse(pages, d.info.pages)
            selection.exceptionOrNull()?.let { InfoBanner(it.message ?: "", tone = BannerTone.Error) }
            SegmentedPicker(ImageFormat.entries, format, { it.label }, { format = it })
            SegmentedPicker(listOf(72, 150, 300), dpi, { "$it dpi" }, { dpi = it })
            if (format.lossy) {
                Text("Quality ${quality.toInt()}", style = MaterialTheme.typography.labelLarge)
                Slider(quality, { quality = it }, valueRange = 30f..100f)
            }
            val n = selection.getOrNull()?.size ?: 0
            PrimaryButton("Convert $n page${if (n == 1) "" else "s"}", { vm.convert(selection.getOrThrow(), format, dpi, quality.toInt()) }, enabled = n in 1..500 && work !is Work.Running)
        }
        WorkPanel(work, vm.output, host, vm::cancel, vm::dismiss)
    }
}
