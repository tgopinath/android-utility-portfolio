package com.yourstudio.filemaster.tools

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yourstudio.filemaster.data.OutputStore
import com.yourstudio.filemaster.data.PickedFile
import com.yourstudio.filemaster.domain.Dim
import com.yourstudio.filemaster.domain.ImageMath
import com.yourstudio.filemaster.domain.Sizes
import com.yourstudio.filemaster.engine.ImageEngine
import com.yourstudio.filemaster.engine.ImageFormat
import com.yourstudio.filemaster.engine.ImageMeta
import com.yourstudio.filemaster.engine.PasswordNeeded
import com.yourstudio.filemaster.engine.PdfEngine
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.ResultCard
import com.yourstudio.shared.designsystem.component.ResultLine
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.SwitchRow
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.theme.Portfolio
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.UUID
import javax.inject.Inject

/** Output format choice; Keep uses the input's own format (PNG stays PNG). */
enum class OutFormat(val label: String) { Keep("Same"), JPEG("JPEG"), WEBP("WebP"), PNG("PNG");
    fun resolve(mime: String): ImageFormat = when (this) { Keep -> ImageEngine.formatFor(mime); JPEG -> ImageFormat.JPEG; WEBP -> ImageFormat.WEBP; PNG -> ImageFormat.PNG }
}

data class ImageResult(val name: String, val before: Long, val after: Long, val beforeDim: Dim?, val afterDim: Dim, val file: File)

/** Shared by the compressor and the resizer: picked images and their per-file results. */
abstract class ImageBatchViewModel(val output: OutputStore) : WorkViewModel() {
    val images = MutableStateFlow<List<PickedFile>>(emptyList())
    val results = MutableStateFlow<List<ImageResult>>(emptyList())
    val firstDim = MutableStateFlow<Dim?>(null)

    fun add(uris: List<Uri>) {
        images.value = (images.value + uris.map(output::describe)).distinctBy { it.uri }.take(100)
        results.value = emptyList()
        images.value.firstOrNull()?.let { f -> launchWork("Reading image…") { firstDim.value = ImageEngine.dimensions(ImageEngine.source(output.resolver, f.uri)); Work.Idle } }
    }
    fun remove(i: Int) { images.value = images.value.filterIndexed { j, _ -> j != i }; results.value = emptyList() }

    /** Runs [target] (size for each image) and encodes; skips files that can't be read, and says so. */
    protected fun process(label: String, format: OutFormat, quality: Int, suffix: String, target: (Dim) -> Dim) {
        val list = images.value
        launchWork(label) {
            val out = mutableListOf<ImageResult>(); val failed = mutableListOf<String>()
            list.forEachIndexed { i, f ->
                progress("$label ${i + 1} of ${list.size}", i / list.size.toFloat())
                runCatching {
                    val src = ImageEngine.source(output.resolver, f.uri)
                    val dim = ImageEngine.dimensions(src) ?: error("not an image")
                    val fmt = format.resolve(f.mime)
                    val bmp = ImageEngine.decode(src, target(dim))
                    try {
                        val file = output.newFile(OutputStore.baseName(f.name) + suffix + "." + fmt.ext)
                        ImageEngine.encode(bmp, fmt, quality, file)
                        out += ImageResult(f.name, f.size, file.length(), dim, Dim(bmp.width, bmp.height), file)
                    } finally { bmp.recycle() }
                }.onFailure { failed += f.name }
            }
            results.value = out
            if (out.isEmpty()) throw java.io.IOException("None of the images could be processed")
            val mime = out.map { it.file.extension }.distinct().singleOrNull()?.let { ext -> ImageFormat.entries.first { it.ext == ext }.mime } ?: "image/*"
            val saved = out.sumOf { it.before.coerceAtLeast(0) } - out.sumOf { it.after }
            Work.Done(out.map { it.file }, mime, "${out.size} image${if (out.size == 1) "" else "s"} ready" +
                (if (saved > 0) " · ${Sizes.format(saved)} smaller" else "") + if (failed.isNotEmpty()) " · couldn't read: ${failed.joinToString()}" else "")
        }
    }
}

@Composable
private fun PickedImages(vm: ImageBatchViewModel) {
    val images by vm.images.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { if (it.isNotEmpty()) vm.add(it) }
    SecondaryButton(if (images.isEmpty()) "Choose images" else "Add more images", { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth())
    images.forEachIndexed { i, f ->
        ItemCard(null) {
            Thumb(f.uri) { ImageEngine.decode(ImageEngine.source(vm.output.resolver, f.uri), maxSide = 200) }
            TitleBlock(f.name, if (f.size >= 0) Sizes.format(f.size) else null)
            IconButton(onClick = { vm.remove(i) }) { Icon(Icons.Outlined.Close, "Remove ${f.name}") }
        }
    }
}

@Composable
private fun ResultsList(vm: ImageBatchViewModel) {
    val results by vm.results.collectAsStateWithLifecycle()
    if (results.isEmpty()) return
    SectionTitle("Results")
    results.firstOrNull()?.let { r ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column { Text("Before", style = MaterialTheme.typography.labelMedium); Thumb("b" + r.name, 150.dp) { vm.images.value.firstOrNull()?.let { ImageEngine.decode(ImageEngine.source(vm.output.resolver, it.uri), maxSide = 600) } } }
            Column { Text("After", style = MaterialTheme.typography.labelMedium); Thumb(r.file.path, 150.dp) { ImageEngine.decode(ImageEngine.source(r.file), maxSide = 600) } }
        }
    }
    results.forEach { r ->
        val change = Sizes.change(r.before, r.after)
        ItemCard(null) {
            TitleBlock(r.file.name, "${r.beforeDim ?: "?"} → ${r.afterDim} · ${if (r.before >= 0) Sizes.format(r.before) else "?"} → ${Sizes.format(r.after)}" +
                (change?.let { " (" + (if (it > 0) "+" else "") + "$it%)" } ?: ""))
        }
        if (r.before in 1..r.after) InfoBanner("${r.name}: the new file isn't smaller — the original is already well compressed. Keep the original, or lower the quality.", tone = BannerTone.Warning)
    }
}

// ================================================================ 77 Image Compressor

@HiltViewModel
class CompressViewModel @Inject constructor(output: OutputStore) : ImageBatchViewModel(output) {
    fun run(format: OutFormat, quality: Int, maxSide: Int?) =
        process("Compressing", format, quality, " (compressed)") { d -> if (maxSide == null) d else ImageMath.fitWithin(d, Dim(maxSide, maxSide)) }
}

@Composable
internal fun CompressScreen(host: ToolHost, vm: CompressViewModel = hiltViewModel()) {
    val images by vm.images.collectAsStateWithLifecycle()
    val work by vm.work.collectAsStateWithLifecycle()
    var format by rememberSaveable { mutableStateOf(OutFormat.JPEG) }
    var quality by rememberSaveable { mutableFloatStateOf(70f) }
    var maxSide by rememberSaveable { mutableStateOf<Int?>(2048) }
    ToolBody("Make photos smaller to send or upload. Lower quality and size give smaller files; originals are never changed.") {
        PickedImages(vm)
        if (images.isNotEmpty()) {
            SegmentedPicker(OutFormat.entries.filter { it != OutFormat.PNG }, format, { it.label }, { format = it })
            Text("Quality ${quality.toInt()}" + when { quality >= 85 -> " · near original"; quality >= 60 -> " · good balance"; else -> " · smallest, visible loss" },
                style = MaterialTheme.typography.labelLarge)
            Slider(quality, { quality = it }, valueRange = 10f..100f)
            Text("Longest side", style = MaterialTheme.typography.labelLarge)
            ChipPicker(listOf<Int?>(null, 4096, 2048, 1280, 800), maxSide, { it?.let { "$it px" } ?: "Keep" }, { maxSide = it })
            if (format == OutFormat.Keep && images.any { it.mime.contains("png") }) InfoBanner("PNG is lossless, so quality doesn't shrink it much. Choose JPEG or WebP for photos.")
            PrimaryButton("Compress ${images.size} image${if (images.size == 1) "" else "s"}", { vm.run(format, quality.toInt(), maxSide) }, enabled = work !is Work.Running)
        }
        ResultsList(vm)
        WorkPanel(work, vm.output, host, vm::cancel, vm::dismiss)
        Text("Location and camera details (EXIF) aren't copied into compressed images.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
    }
}

// ================================================================ 78 Image Resizer

private enum class ResizeMode(val label: String) { Size("Size"), Percent("Percent"), Preset("Preset") }

@HiltViewModel
class ResizeViewModel @Inject constructor(output: OutputStore) : ImageBatchViewModel(output) {
    fun run(format: OutFormat, quality: Int, target: (Dim) -> Dim) = process("Resizing", format, quality, " (resized)", target)
}

@Composable
internal fun ResizeScreen(host: ToolHost, vm: ResizeViewModel = hiltViewModel()) {
    val images by vm.images.collectAsStateWithLifecycle()
    val first by vm.firstDim.collectAsStateWithLifecycle()
    val work by vm.work.collectAsStateWithLifecycle()
    var mode by rememberSaveable { mutableStateOf(ResizeMode.Size) }
    var w by rememberSaveable { mutableStateOf("") }
    var h by rememberSaveable { mutableStateOf("") }
    var lock by rememberSaveable { mutableStateOf(true) }
    var pct by rememberSaveable { mutableFloatStateOf(50f) }
    var preset by rememberSaveable { mutableStateOf(0) }
    var format by rememberSaveable { mutableStateOf(OutFormat.Keep) }
    LaunchedEffect(first) { first?.let { if (w.isBlank()) { w = it.w.toString(); h = it.h.toString() } } }

    ToolBody("Change the pixel size of one or many images. With the aspect ratio locked, each image fits inside the size you set without stretching.") {
        PickedImages(vm)
        if (images.isNotEmpty()) {
            first?.let { Text("First image: $it (${"%.1f".format(it.megapixels)} MP)", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary) }
            SegmentedPicker(ResizeMode.entries, mode, { it.label }, { mode = it })
            val target: ((Dim) -> Dim)? = when (mode) {
                ResizeMode.Size -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberInput(w, { v -> w = v; if (lock) first?.let { d -> v.toIntOrNull()?.takeIf { it > 0 }?.let { h = ImageMath.heightFor(d, it).toString() } } }, "Width", Modifier.weight(1f), suffix = "px", allowDecimal = false)
                        NumberInput(h, { v -> h = v; if (lock) first?.let { d -> v.toIntOrNull()?.takeIf { it > 0 }?.let { w = ImageMath.widthFor(d, it).toString() } } }, "Height", Modifier.weight(1f), suffix = "px", allowDecimal = false)
                    }
                    SwitchRow("Lock aspect ratio", lock, { lock = it }, supporting = if (lock) "Each image fits inside ${w}×${h}" else "Every image becomes exactly this size (may stretch)")
                    val ww = w.toIntOrNull(); val hh = h.toIntOrNull()
                    val sized: ((Dim) -> Dim)? = if (ww != null && hh != null && ww in 1..12000 && hh in 1..12000) { d: Dim -> if (lock) ImageMath.fitWithin(d, Dim(ww, hh), allowUpscale = true) else Dim(ww, hh) } else null
                    if (sized == null) InfoBanner("Width and height from 1 to 12,000 px.", tone = BannerTone.Error)
                    sized
                }
                ResizeMode.Percent -> {
                    Text("${pct.toInt()}%" + (first?.let { " → ${ImageMath.percent(it, pct.toInt())}" } ?: ""), style = MaterialTheme.typography.labelLarge)
                    Slider(pct, { pct = it }, valueRange = 5f..200f)
                    val byPercent: (Dim) -> Dim = { d -> ImageMath.percent(d, pct.toInt()) }
                    byPercent
                }
                ResizeMode.Preset -> {
                    ChipPicker(ImageMath.presets.indices.toList(), preset, { ImageMath.presets[it].label }, { preset = it })
                    val p = ImageMath.presets[preset]
                    SwitchRow("Keep proportions", lock, { lock = it }, supporting = if (lock) "Fits inside ${p.w}×${p.h}" else "Exactly ${p.w}×${p.h} (may stretch)")
                    val byPreset: (Dim) -> Dim = { d -> if (lock) ImageMath.fitWithin(d, Dim(p.w, p.h), allowUpscale = true) else Dim(p.w, p.h) }
                    byPreset
                }
            }
            first?.let { d -> target?.invoke(d)?.let { t -> if (t.w > d.w || t.h > d.h) InfoBanner("Enlarging adds pixels but not detail — the image may look soft.", tone = BannerTone.Warning) } }
            SegmentedPicker(OutFormat.entries, format, { it.label }, { format = it })
            PrimaryButton("Resize ${images.size} image${if (images.size == 1) "" else "s"}", { target?.let { vm.run(format, 90, it) } }, enabled = target != null && work !is Work.Running)
        }
        ResultsList(vm)
        WorkPanel(work, vm.output, host, vm::cancel, vm::dismiss)
    }
}

// ================================================================ 90 Metadata Viewer

data class FileReport(
    val file: PickedFile,
    val modified: Long?,
    val image: ImageMeta?,
    val extra: List<ResultLine>,
)

@HiltViewModel
class MetadataViewModel @Inject constructor(@ApplicationContext private val context: Context, val output: OutputStore) : WorkViewModel() {
    val report = MutableStateFlow<FileReport?>(null)

    fun open(uri: Uri) = launchWork("Reading file details…") {
        val f = output.describe(uri)
        val modified = runCatching {
            output.resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }
        }.getOrNull()
        val image = if (f.mime.startsWith("image/")) ImageEngine.metadata(ImageEngine.source(output.resolver, uri)) else null
        val extra = mutableListOf<ResultLine>()
        when {
            f.mime == "application/pdf" -> {
                val tmp = File(output.dir, "meta-${UUID.randomUUID()}.pdf")
                try {
                    output.resolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                    val info = PdfEngine.info(tmp, null)
                    extra += ResultLine("Pages", info.pages.toString())
                    info.title?.let { extra += ResultLine("Title", it) }; info.author?.let { extra += ResultLine("Author", it) }
                    info.creator?.let { extra += ResultLine("Created with", it) }; info.created?.let { extra += ResultLine("Created", dateTime(it.timeInMillis)) }
                } catch (e: PasswordNeeded) { extra += ResultLine("Password-protected", "Yes") } finally { tmp.delete() }
            }
            f.mime.startsWith("audio/") || f.mime.startsWith("video/") -> MediaMetadataRetriever().apply {
                try {
                    setDataSource(context, uri)
                    extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { extra += ResultLine("Duration", "%d:%02d".format(it / 60000, it / 1000 % 60)) }
                    val vw = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH); val vh = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    if (vw != null && vh != null) extra += ResultLine("Video size", "$vw × $vh")
                    extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()?.let { extra += ResultLine("Bit rate", "${it / 1000} kbps") }
                    listOf(MediaMetadataRetriever.METADATA_KEY_TITLE to "Title", MediaMetadataRetriever.METADATA_KEY_ARTIST to "Artist", MediaMetadataRetriever.METADATA_KEY_ALBUM to "Album",
                        MediaMetadataRetriever.METADATA_KEY_DATE to "Date", MediaMetadataRetriever.METADATA_KEY_LOCATION to "Location")
                        .forEach { (k, label) -> extractMetadata(k)?.takeIf { it.isNotBlank() }?.let { extra += ResultLine(label, it) } }
                } catch (_: RuntimeException) { } finally { release() }
            }
        }
        report.value = FileReport(f, modified, image, extra)
        Work.Idle
    }

    /** Copies the image to the cache without its GPS tags, ready to Save or Share. The original is untouched. */
    fun withoutLocation() {
        val r = report.value ?: return
        launchWork("Removing location…") {
            val out = output.newFile(OutputStore.baseName(r.file.name) + " (no location)." + r.file.name.substringAfterLast('.', "jpg"))
            output.resolver.openInputStream(r.file.uri)!!.use { i -> out.outputStream().use { i.copyTo(it) } }
            if (!ImageEngine.stripLocation(out)) throw java.io.IOException("This image format can't be edited — only JPEG, PNG and WebP")
            Work.Done(listOf(out), r.file.mime, "Copy without location ready")
        }
    }
}

@Composable
internal fun MetadataScreen(host: ToolHost, vm: MetadataViewModel = hiltViewModel()) {
    val report by vm.report.collectAsStateWithLifecycle()
    val work by vm.work.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::open) }
    ToolBody("See what's inside a file: size, type, dates and — for photos — camera details and location. Everything is read on your phone; nothing is uploaded.") {
        SecondaryButton(if (report == null) "Choose a file" else "Choose another file", { pick.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth())
        report?.let { r ->
            val f = r.file
            val img = r.image
            if (img?.latLng != null) PortfolioCard(Modifier.fillMaxWidth()) {
                InfoBanner("This photo contains its location: ${"%.5f, %.5f".format(img.latLng[0], img.latLng[1])}. Anyone you send the original to can see where it was taken.", tone = BannerTone.Warning)
                TertiaryButton("Make a copy without location", vm::withoutLocation)
            }
            val lines = buildList {
                add(ResultLine("Name", f.name)); add(ResultLine("Size", if (f.size >= 0) Sizes.format(f.size) + " (${"%,d".format(f.size)} bytes)" else "Unknown"))
                add(ResultLine("Type", f.mime)); r.modified?.let { add(ResultLine("Modified", dateTime(it))) }
                img?.size?.let { add(ResultLine("Dimensions", "$it px · ${"%.1f".format(it.megapixels)} MP")) }
                img?.fields?.forEach { add(ResultLine(it.label, it.value)) }
                img?.latLng?.let { add(ResultLine("GPS", "%.6f, %.6f".format(it[0], it[1]))) }
                addAll(r.extra)
            }
            ResultCard(lines, title = "Details", onCopy = { host.copy("File details", lines.joinToString("\n") { "${it.label}: ${it.value}" }) })
            if (img != null && img.latLng == null) InfoBanner("No location found. Note: when a photo is picked from the Photos section, Android may hide its location from apps, so the original file can still contain it.")
            if (img != null && img.fields.isEmpty()) Text("No camera (EXIF) details in this image — screenshots and edited images often have none.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
        }
        WorkPanel(work, vm.output, host, vm::cancel, vm::dismiss)
    }
}
