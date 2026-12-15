package com.yourstudio.filemaster.tools

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yourstudio.filemaster.data.FileDatabase
import com.yourstudio.filemaster.data.FolderEntity
import com.yourstudio.filemaster.data.OutputStore
import com.yourstudio.filemaster.domain.JunkKind
import com.yourstudio.filemaster.domain.JunkRules
import com.yourstudio.filemaster.domain.Sizes
import com.yourstudio.filemaster.domain.StampBox
import com.yourstudio.filemaster.engine.Node
import com.yourstudio.filemaster.engine.PdfEngine
import com.yourstudio.filemaster.engine.PasswordNeeded
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import kotlin.math.roundToInt

// ================================================================ Sign PDF

@HiltViewModel
class SignPdfViewModel @Inject constructor(@ApplicationContext context: Context, val output: OutputStore) : WorkViewModel() {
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

    fun sign(page: Int, signature: Bitmap, box: StampBox) {
        val d = doc.value ?: return
        launchWork("Adding your signature…") {
            val out = output.newFile(OutputStore.baseName(d.name) + " (signed).pdf")
            PdfEngine.stamp(d.file, page, signature, box, out)
            Work.Done(listOf(out), "application/pdf", "Signed on page ${page + 1} · ${Sizes.format(out.length())}")
        }
    }
}

private typealias Stroke2 = List<Offset>

/** Draws the strokes onto a transparent bitmap, cropped to the ink with a small margin. */
internal fun renderSignature(strokes: List<Stroke2>, inkArgb: Int, widthPx: Float): Bitmap? {
    val pts = strokes.flatten()
    if (pts.size < 2) return null
    val pad = widthPx * 2
    val minX = pts.minOf { it.x } - pad; val minY = pts.minOf { it.y } - pad
    val w = (pts.maxOf { it.x } + pad - minX).roundToInt().coerceAtLeast(1)
    val h = (pts.maxOf { it.y } + pad - minY).roundToInt().coerceAtLeast(1)
    val bmp = createBitmap(w, h)
    val c = android.graphics.Canvas(bmp)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = inkArgb; style = android.graphics.Paint.Style.STROKE; strokeWidth = widthPx
        strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND
    }
    strokes.filter { it.isNotEmpty() }.forEach { s ->
        val p = android.graphics.Path()
        p.moveTo(s[0].x - minX, s[0].y - minY)
        s.drop(1).forEach { p.lineTo(it.x - minX, it.y - minY) }
        if (s.size == 1) p.lineTo(s[0].x - minX + 0.1f, s[0].y - minY)
        c.drawPath(p, paint)
    }
    return bmp
}

private enum class Ink(val label: String, val color: Color) { Black("Black", Color(0xFF111111)), Blue("Blue", Color(0xFF1A3DB8)) }

@Composable
internal fun SignPdfScreen(host: ToolHost, vm: SignPdfViewModel = hiltViewModel()) {
    val doc by vm.doc.collectAsStateWithLifecycle()
    val locked by vm.locked.collectAsStateWithLifecycle()
    val unlockError by vm.unlockError.collectAsStateWithLifecycle()
    val work by vm.work.collectAsStateWithLifecycle()
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var ink by rememberSaveable { mutableStateOf(Ink.Black) }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var left by rememberSaveable { mutableFloatStateOf(0.55f) }
    var top by rememberSaveable { mutableFloatStateOf(0.8f) }
    var width by rememberSaveable { mutableFloatStateOf(0.3f) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { u -> page = 0; vm.open(u) } }
    val density = LocalDensity.current
    val strokePx = with(density) { 3.dp.toPx() }
    val signature = remember(strokes.toList(), ink) { renderSignature(strokes.toList(), android.graphics.Color.argb(255, (ink.color.red * 255).toInt(), (ink.color.green * 255).toInt(), (ink.color.blue * 255).toInt()), strokePx) }

    ToolBody("Draw your signature and place it on a page. Everything stays on your phone.") {
        SectionTitle("1. Draw your signature")
        val inkColor = ink.color
        PortfolioCard(Modifier.fillMaxWidth()) {
            Canvas(Modifier.fillMaxWidth().aspectRatio(2.5f).background(Color.White, MaterialTheme.shapes.small)
                .border(1.dp, Portfolio.colors.border, MaterialTheme.shapes.small)
                .semantics { contentDescription = "Signature pad. Draw with your finger." }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { strokes.add(listOf(it)) },
                        onDrag = { change, _ -> if (strokes.isNotEmpty()) strokes[strokes.lastIndex] = strokes.last() + change.position },
                    )
                }) {
                strokes.forEach { s ->
                    if (s.isEmpty()) return@forEach
                    val p = Path().apply { moveTo(s[0].x, s[0].y); s.drop(1).forEach { lineTo(it.x, it.y) } }
                    drawPath(p, inkColor, style = Stroke(strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                SegmentedPicker(Ink.entries, ink, { it.label }, { ink = it }, Modifier.weight(1f))
                TertiaryButton("Clear", { strokes.clear() })
                TertiaryButton("Undo", { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) })
            }
        }

        SectionTitle("2. Choose the PDF")
        SecondaryButton(if (doc == null) "Choose a PDF" else "Choose another PDF", { pick.launch(arrayOf("application/pdf")) }, Modifier.fillMaxWidth())
        locked?.let { PasswordCard(it.name, unlockError, vm::unlock) }
        doc?.let { d ->
            val pages = d.info.pages
            if (page >= pages) page = 0
            Text("${d.name} · page ${page + 1} of $pages", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Previous page", { page-- }, enabled = page > 0)
                SecondaryButton("Next page", { page++ }, enabled = page < pages - 1)
                SecondaryButton("Last", { page = pages - 1 }, enabled = page < pages - 1)
            }
            SectionTitle("3. Drag the signature into place")
            val preview by produceState<Bitmap?>(null, d.file, page) { value = withContext(Dispatchers.IO) { runCatching { PdfEngine.withRenderer(d.file) { PdfEngine.render(it, page, 1.5f, 1600) } }.getOrNull() } }
            val pv = preview
            if (pv == null) Text("Loading page…", color = Portfolio.colors.textSecondary)
            else BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(pv.width / pv.height.toFloat()).border(1.dp, Portfolio.colors.border)) {
                val boxW = constraints.maxWidth.toFloat(); val boxH = constraints.maxHeight.toFloat()
                Image(pv.asImageBitmap(), "Page ${page + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                val sig = signature
                if (sig != null) {
                    val sigH = width * boxW * sig.height / sig.width
                    val hFrac = sigH / boxH
                    left = left.coerceIn(0f, 1f - width); top = top.coerceIn(0f, (1f - hFrac).coerceAtLeast(0f))
                    Image(sig.asImageBitmap(), "Your signature, drag to move",
                        Modifier.offset { IntOffset((left * boxW).roundToInt(), (top * boxH).roundToInt()) }
                            .size(with(density) { (width * boxW).toDp() }, with(density) { sigH.toDp() })
                            .border(1.dp, Portfolio.colors.primary)
                            .pointerInput(boxW, boxH) {
                                detectDragGestures { change, drag ->
                                    change.consume()
                                    left = (left + drag.x / boxW).coerceIn(0f, 1f - width)
                                    top = (top + drag.y / boxH).coerceIn(0f, (1f - hFrac).coerceAtLeast(0f))
                                }
                            },
                        contentScale = ContentScale.FillBounds)
                }
            }
            if (signature == null) InfoBanner("Draw your signature above first.", tone = BannerTone.Info)
            else {
                Text("Size", style = MaterialTheme.typography.labelLarge)
                Slider(width, { width = it }, valueRange = 0.1f..0.8f, modifier = Modifier.semantics { contentDescription = "Signature size" })
                val sig = signature
                PrimaryButton("Sign page ${page + 1}", {
                    val ratio = pv?.let { it.width.toFloat() / it.height } ?: 0.7f
                    vm.sign(page, sig, StampBox(left, top, width, width * ratio * sig.height / sig.width))
                }, enabled = pv != null && work !is Work.Running)
            }
        }
        InfoBanner("This adds a picture of your signature. It isn't a certified digital signature, so some forms (for example tax or legal filings) may need a different kind.", tone = BannerTone.Info)
        WorkPanel(work, vm.output, host, vm::cancel, vm::dismiss)
    }
}

// ================================================================ Junk Cleaner

data class JunkFile(val node: Node, val path: String, val kinds: Set<JunkKind>)

@HiltViewModel
class JunkViewModel @Inject constructor(@ApplicationContext context: Context, db: FileDatabase) : FolderAccessViewModel(context, db) {
    val found = MutableStateFlow<List<JunkFile>?>(null)
    val selected = MutableStateFlow<Set<String>>(emptySet())
    val appCache = MutableStateFlow(0L)

    private fun id(n: Node) = n.treeUri.toString() + "|" + n.docId

    fun refreshAppCache() { appCache.value = context.cacheDir.walkBottomUp().filter { it.isFile }.sumOf { it.length() } }

    fun scan(roots: List<FolderEntity>, largeMb: Int, oldDays: Int) = launchWork("Looking through folders…") {
        selected.value = emptySet(); found.value = null
        val ctx = kotlinx.coroutines.currentCoroutineContext()
        val now = System.currentTimeMillis()
        val all = roots.flatMap { f -> saf.walk(saf.root(f.uri.toUri()), { !ctx.isActive }) { path -> progress("Looking in $path…", null) } }.distinctBy { id(it.first) }
        found.value = all.mapNotNull { (n, path) ->
            val k = JunkRules.classify(n.name, path, n.size, n.modified, now, largeMb * 1024L * 1024L, oldDays)
            if (k.isEmpty()) null else JunkFile(n, path, k)
        }.sortedByDescending { it.node.size }
        Work.Idle
    }

    fun toggle(f: JunkFile) { val k = id(f.node); selected.value = if (k in selected.value) selected.value - k else selected.value + k }
    fun isSelected(f: JunkFile) = id(f.node) in selected.value
    fun selectGroup(kind: JunkKind, on: Boolean) {
        val ids = found.value.orEmpty().filter { kind in it.kinds && it.node.canDelete }.map { id(it.node) }
        selected.value = if (on) selected.value + ids else selected.value - ids.toSet()
    }

    /** Deletes only what the user ticked, after they confirmed. */
    fun deleteSelected() {
        val ids = selected.value
        launchWork("Deleting ${ids.size} files…") {
            val failed = mutableListOf<String>()
            found.value = found.value.orEmpty().filter { f ->
                if (id(f.node) in ids) { val ok = runCatching { saf.delete(f.node) }.isSuccess; if (!ok) failed += f.node.name; !ok } else true
            }
            selected.value = emptySet()
            if (failed.isNotEmpty()) throw java.io.IOException("Couldn't delete: ${failed.joinToString()}")
            Work.Idle
        }
    }

    fun clearAppCache() {
        context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        refreshAppCache()
    }
}

@Composable
internal fun JunkCleanerScreen(host: ToolHost, vm: JunkViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val folders by vm.folders.collectAsStateWithLifecycle()
    val found by vm.found.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val appCache by vm.appCache.collectAsStateWithLifecycle()
    val work by vm.work.collectAsStateWithLifecycle()
    var chosen by rememberSaveable { mutableStateOf(setOf<String>()) }
    var largeMb by rememberSaveable { mutableIntStateOf(100) }
    var oldDays by rememberSaveable { mutableIntStateOf(365) }
    var confirm by remember { mutableStateOf(false) }
    var confirmCache by remember { mutableStateOf(false) }
    OnResume { vm.refreshAppCache() }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(vm::addFolder) }

    ToolBody("Find temporary files, old installers, large and old files in folders you choose. You review the list; nothing is deleted unless you tick it and confirm.") {
        PortfolioCard(Modifier.fillMaxWidth()) {
            Text("This app's cache: ${Sizes.format(appCache)}", style = MaterialTheme.typography.titleSmall)
            Text("Android doesn't let apps clear other apps' caches. Open Storage settings and choose an app to clear its cache there.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Clear this app's cache", { confirmCache = true }, enabled = appCache > 0)
                SecondaryButton("Storage settings", { context.startSafely(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), host) })
            }
        }
        SectionTitle("Folders to scan")
        val list = folders.orEmpty()
        list.forEach { f ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(f.uri in chosen, { chosen = if (it) chosen + f.uri else chosen - f.uri })
                Text(f.name, Modifier.weight(1f))
            }
        }
        SecondaryButton(if (list.isEmpty()) "Choose a folder (Download is a good start)" else "Add another folder", { pickFolder.launch(null) }, Modifier.fillMaxWidth())
        Text("Large means at least", style = MaterialTheme.typography.labelLarge)
        ChipPicker(listOf(50, 100, 500, 1024), largeMb, { if (it >= 1024) "1 GB" else "$it MB" }, { largeMb = it })
        Text("Old means not changed for", style = MaterialTheme.typography.labelLarge)
        ChipPicker(listOf(180, 365, 730), oldDays, { when (it) { 180 -> "6 months"; 365 -> "1 year"; else -> "2 years" } }, { oldDays = it })
        PrimaryButton("Scan", { vm.scan(list.filter { it.uri in chosen }, largeMb, oldDays) }, enabled = chosen.any { c -> list.any { it.uri == c } } && work !is Work.Running)

        found?.let { files ->
            if (files.isEmpty()) InfoBanner("Nothing to clean up in these folders.", tone = BannerTone.Success)
            JunkKind.entries.forEach { kind ->
                val group = files.filter { kind in it.kinds }
                if (group.isEmpty()) return@forEach
                SectionTitle("${kind.label} · ${group.size} · ${Sizes.format(group.sumOf { it.node.size.coerceAtLeast(0) })}")
                Text(kind.explain, style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                val allOn = group.filter { it.node.canDelete }.all { vm.isSelected(it) }
                TertiaryButton(if (allOn) "Untick these" else "Tick all of these", { vm.selectGroup(kind, !allOn) })
                group.take(200).forEach { f ->
                    val sel = vm.isSelected(f)
                    ItemCard({ openUri(context, f.node.uri, f.node.mime, host) }, selected = sel) {
                        Checkbox(sel, { vm.toggle(f) }, enabled = f.node.canDelete)
                        Icon(iconFor(f.node.mime, false), null, Modifier.size(20.dp), tint = Portfolio.colors.textSecondary)
                        TitleBlock(f.node.name, "${Sizes.format(f.node.size.coerceAtLeast(0))} · ${f.path} · ${dateTime(f.node.modified)}")
                    }
                }
                if (group.size > 200) Text("Showing the largest 200.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            }
            if (selected.isNotEmpty()) {
                val bytes = files.filter { vm.isSelected(it) }.sumOf { it.node.size.coerceAtLeast(0) }
                PrimaryButton("Delete ${selected.size} ticked (${Sizes.format(bytes)})", { confirm = true })
            }
        }
        WorkPanel(work, OutputStore(context), host, vm::cancel, vm::dismiss)
    }
    if (confirm) ConfirmationDialog("Delete ${selected.size} files?", "The ticked files will be permanently deleted from your phone. This can't be undone.",
        "Delete", vm::deleteSelected, { confirm = false }, destructive = true)
    if (confirmCache) ConfirmationDialog("Clear this app's cache?", "Removes temporary copies and results you haven't saved. Your saved files and settings aren't touched.",
        "Clear", vm::clearAppCache, { confirmCache = false })
}

// ================================================================ Share Files (offline)

@Composable
internal fun ShareFilesScreen(host: ToolHost) {
    val context = LocalContext.current
    val files = remember { mutableStateListOf<Uri>() }
    val output = remember { OutputStore(context) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { picked -> picked.forEach { if (it !in files) files.add(it) } }
    ToolBody("Send files to a phone nearby without mobile data. Choose the files, tap Send, then pick Quick Share (Nearby Share) or Bluetooth.") {
        SecondaryButton(if (files.isEmpty()) "Choose files" else "Add more files", { pick.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth())
        if (files.isEmpty()) EmptyState("No files chosen", "Pick photos, videos, PDFs or anything else.", icon = Icons.AutoMirrored.Outlined.InsertDriveFile)
        val described = files.map { output.describe(it) }
        described.forEach { f ->
            ItemCard(null) {
                Icon(iconFor(f.mime, false), null, Modifier.size(20.dp), tint = Portfolio.colors.textSecondary)
                TitleBlock(f.name, if (f.size >= 0) Sizes.format(f.size) else null)
                TertiaryButton("Remove", { files.remove(f.uri) })
            }
        }
        if (files.isNotEmpty()) {
            Text("${files.size} file${if (files.size == 1) "" else "s"} · ${Sizes.format(described.sumOf { it.size.coerceAtLeast(0) })}", style = MaterialTheme.typography.titleSmall)
            PrimaryButton("Send", { context.startSafely(shareFilesIntent(files.toList(), described.map { it.mime }), host) }, Modifier.fillMaxWidth())
        }
        InfoBanner("Quick Share works between nearby Android phones and many Windows PCs, over Bluetooth and Wi-Fi Direct with no internet needed. Both phones need it turned on. Some phones call it Nearby Share.", tone = BannerTone.Info)
    }
}

/** ACTION_SEND(_MULTIPLE) with read access passed on, so the receiving app (Quick Share, Bluetooth…) can read the files. */
internal fun shareFilesIntent(uris: List<Uri>, mimes: List<String>): Intent {
    val mime = mimes.distinct().let { m ->
        when {
            m.size == 1 -> m[0]
            m.map { it.substringBefore('/') }.distinct().size == 1 -> m[0].substringBefore('/') + "/*"
            else -> "*/*"
        }
    }
    val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    send.type = mime
    send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return Intent.createChooser(send, "Send files").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
