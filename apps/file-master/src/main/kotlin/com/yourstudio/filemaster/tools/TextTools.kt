package com.yourstudio.filemaster.tools

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yourstudio.filemaster.data.FileDatabase
import com.yourstudio.filemaster.data.OutputStore
import com.yourstudio.filemaster.data.SavedTextEntity
import com.yourstudio.filemaster.domain.BarcodeKind
import com.yourstudio.filemaster.domain.BarcodeMath
import com.yourstudio.filemaster.domain.CaseMath
import com.yourstudio.filemaster.domain.CaseMode
import com.yourstudio.filemaster.domain.Encoding
import com.yourstudio.filemaster.domain.Unicode
import com.yourstudio.filemaster.engine.BarcodeRenderer
import com.yourstudio.filemaster.engine.ImageEngine
import com.yourstudio.filemaster.engine.ImageFormat
import com.yourstudio.filemaster.engine.OcrEngine
import com.yourstudio.filemaster.engine.OcrScript
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.DropdownPicker
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.InputField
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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

// ================================================================ 86 Image to Text (OCR)

@HiltViewModel
class OcrViewModel @Inject constructor(@ApplicationContext private val context: Context, val output: OutputStore, private val db: FileDatabase) : WorkViewModel() {
    val image = MutableStateFlow<Uri?>(null)
    val text = MutableStateFlow("")
    val saved = db.dao().texts("ocr").stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun recognise(uri: Uri, script: OcrScript) {
        image.value = uri
        launchWork("Reading text…") {
            val t = OcrEngine.recognise(context, uri, script)
            text.value = t
            if (t.isBlank()) throw java.io.IOException("No text found. Try a sharper, well-lit photo, or another script.")
            Work.Idle
        }
    }
    fun setText(t: String) { text.value = t }
    fun save(title: String, script: OcrScript) = viewModelScope.launch {
        db.dao().upsertText(SavedTextEntity(kind = "ocr", title = title.ifBlank { text.value.lineSequence().firstOrNull { it.isNotBlank() }?.take(40) ?: "Text" },
            text = text.value, language = script.name, at = System.currentTimeMillis()))
    }
    fun delete(id: Long) = viewModelScope.launch { db.dao().deleteText(id) }
}

@Composable
internal fun OcrScreen(host: ToolHost, vm: OcrViewModel = hiltViewModel()) {
    val image by vm.image.collectAsStateWithLifecycle()
    val text by vm.text.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val work by vm.work.collectAsStateWithLifecycle()
    var script by rememberSaveable { mutableStateOf(OcrScript.Latin) }
    var title by rememberSaveable { mutableStateOf("") }
    var cameraTarget by remember { mutableStateOf<Pair<File, Uri>?>(null) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let { u -> vm.recognise(u, script) } }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) cameraTarget?.second?.let { vm.recognise(it, script) } }

    ToolBody("Copy text from a photo of a page, sign or receipt. Recognition runs on your phone through Google Play services — images aren't uploaded.") {
        DropdownPicker(OcrScript.entries, script, "Script", { it.label }, { script = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Take photo", {
                cameraTarget = vm.output.newCameraTarget()
                runCatching { camera.launch(cameraTarget!!.second) }.onFailure { host.toast("No camera app found") }
            }, Modifier.weight(1f))
            SecondaryButton("Choose image", { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.weight(1f))
        }
        if (script != OcrScript.Latin) Text("The first time you use ${script.name}, Google Play services downloads its model (a few MB).", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
        image?.let { u -> Thumb(u.toString() + script, 180.dp) { ImageEngine.decode(ImageEngine.source(vm.output.resolver, u), maxSide = 800) } }
        WorkPanel(work, vm.output, host, vm::cancel, vm::dismiss)
        if (text.isNotBlank()) {
            InputField(text, vm::setText, "Recognised text", singleLine = false, minLines = 6, supporting = "Check and correct before using — recognition isn't perfect")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Copy", { host.copy("Text", text) }, Modifier.weight(1f))
                SecondaryButton("Share", { host.share(text) }, Modifier.weight(1f))
            }
            InputField(title, { title = it }, "Title (optional)")
            PrimaryButton("Save text", { vm.save(title, script); title = ""; host.toast("Saved") })
        }
        if (saved.isNotEmpty()) {
            SectionTitle("Saved")
            saved.forEach { t ->
                ItemCard({ vm.setText(t.text) }) {
                    TitleBlock(t.title, dateTime(t.at))
                    IconButton(onClick = { vm.delete(t.id) }) { Icon(Icons.Outlined.DeleteOutline, "Delete ${t.title}") }
                }
            }
        }
    }
}

// ================================================================ 87 Unicode Converter

private enum class UniTab(val label: String) { Inspect("Inspect"), ToCode("Text → code"), ToText("Code → text") }

@Composable
internal fun UnicodeScreen(host: ToolHost) {
    var tab by rememberSaveable { mutableStateOf(UniTab.Inspect) }
    var input by rememberSaveable { mutableStateOf("") }
    var encoding by rememberSaveable { mutableStateOf(Encoding.UPlus) }
    ToolBody("Look up any character, see its code point and bytes, and convert between text and Unicode escapes.") {
        SegmentedPicker(UniTab.entries, tab, { it.label }, { tab = it })
        when (tab) {
            UniTab.Inspect -> {
                InputField(input, { input = it }, "Text or emoji", singleLine = false, minLines = 2)
                val cps = Unicode.codePoints(input)
                if (cps.isNotEmpty()) Text("${cps.size} character${if (cps.size == 1) "" else "s"} · ${input.length} UTF-16 units · ${input.toByteArray().size} UTF-8 bytes",
                    style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                cps.take(100).forEach { cp ->
                    val c = Unicode.info(cp)
                    PortfolioCard(Modifier.fillMaxWidth()) {
                        Row {
                            Text(if (Character.isISOControl(cp) || Character.isWhitespace(cp)) "␣" else c.text, fontSize = 36.sp, modifier = Modifier.width(64.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.uPlus + " · " + c.name.lowercase().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleSmall)
                                Text("${c.category} · ${c.block}", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                                Text("UTF-8 ${c.utf8} · UTF-16 ${c.utf16}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                                Text("${c.htmlHex}  ${c.escape}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                            }
                        }
                        Row { TertiaryButton("Copy U+", { host.copy("Code point", c.uPlus) }); TertiaryButton("Copy name", { host.copy("Name", c.name) }) }
                    }
                }
                if (cps.size > 100) Text("Showing the first 100 characters.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            }
            UniTab.ToCode -> {
                InputField(input, { input = it }, "Text", singleLine = false, minLines = 3)
                DropdownPicker(Encoding.entries, encoding, "Convert to", { it.label }, { encoding = it })
                if (input.isNotEmpty()) {
                    val out = Unicode.encode(input, encoding)
                    ResultCard(listOf(ResultLine(encoding.label, "")), title = "Result", onCopy = { host.copy("Unicode", out) }) {
                        Text(out, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                    }
                }
            }
            UniTab.ToText -> {
                InputField(input, { input = it }, "Codes", singleLine = false, minLines = 3, supporting = "\\u0041, U+1F600, &#x1F600;, &#128512; or UTF-8 bytes like F0 9F 98 80")
                if (input.isNotEmpty()) {
                    val out = Unicode.decode(input)
                    ResultCard(listOf(ResultLine("Text", "")), title = "Result", onCopy = { host.copy("Text", out) }) { Text(out, style = MaterialTheme.typography.bodyLarge) }
                    if (out == input) InfoBanner("Nothing recognised to convert.", tone = BannerTone.Warning)
                }
            }
        }
    }
}

// ================================================================ 88 Case Converter

@Composable
internal fun CaseScreen(host: ToolHost) {
    var input by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(CaseMode.Title) }
    val locale = currentLocale()
    ToolBody("Change text to UPPERCASE, lowercase, Title Case, Sentence case and more.") {
        InputField(input, { input = it }, "Text", singleLine = false, minLines = 4)
        ChipPicker(CaseMode.entries, mode, { it.label }, { mode = it })
        if (input.isNotEmpty()) {
            val out = CaseMath.convert(input, mode, locale)
            val n = CaseMath.counts(input)
            ResultCard(listOf(ResultLine(mode.label, "")), title = "Result", note = "${n.chars} characters · ${n.words} words · ${n.lines} lines", onCopy = { host.copy("Text", out) }, onShare = { host.share(out) }) {
                Text(out, style = MaterialTheme.typography.bodyLarge)
            }
            TertiaryButton("Use result as input", { input = out })
        }
    }
}

// ================================================================ 89 Barcode Generator

@HiltViewModel
class BarcodeViewModel @Inject constructor(val output: OutputStore) : WorkViewModel() {
    fun export(kind: BarcodeKind, content: String, showText: Boolean) = launchWork("Creating PNG…") {
        val bmp = BarcodeRenderer.bitmap(kind, content, 1200, showText)
        val out = output.newFile("${kind.label.replace(" ", "-")}-${OutputStore.safeName(content).take(24)}.png")
        try { ImageEngine.encode(bmp, ImageFormat.PNG, 100, out) } finally { bmp.recycle() }
        Work.Done(listOf(out), "image/png", "PNG ready · ${bmp.width} × ${bmp.height} px")
    }
}

@Composable
internal fun BarcodeScreen(host: ToolHost, vm: BarcodeViewModel = hiltViewModel()) {
    val work by vm.work.collectAsStateWithLifecycle()
    var kind by rememberSaveable { mutableStateOf(BarcodeKind.EAN13) }
    var input by rememberSaveable { mutableStateOf("") }
    var showText by rememberSaveable { mutableStateOf(true) }
    val checked = BarcodeMath.validate(kind, input)
    val content = checked.getOrNull()
    val preview: Bitmap? = remember(kind, content, showText) { content?.let { runCatching { BarcodeRenderer.bitmap(kind, it, 900, showText) }.getOrNull() } }
    ToolBody("Make product barcodes, QR codes and more, and save them as PNG images.") {
        DropdownPicker(BarcodeKind.entries, kind, "Format", { it.label }, { kind = it })
        InputField(input, { input = it }, if (kind in listOf(BarcodeKind.EAN13, BarcodeKind.EAN8, BarcodeKind.UPCA, BarcodeKind.UPCE)) "Product code" else "Content",
            singleLine = kind.linear, minLines = if (kind.linear) 1 else 3, supporting = kind.hint,
            error = if (input.isNotEmpty()) checked.exceptionOrNull()?.message else null)
        if (content != null && content != input.trim() && kind in listOf(BarcodeKind.EAN13, BarcodeKind.EAN8, BarcodeKind.UPCA, BarcodeKind.UPCE))
            InfoBanner("Check digit ${content.last()} added: $content", tone = BannerTone.Success)
        if (kind in listOf(BarcodeKind.EAN13, BarcodeKind.EAN8, BarcodeKind.UPCA, BarcodeKind.UPCE))
            Text("Real product codes are issued by GS1. Making up a number is fine for testing or in-house labels, but it won't be valid in shops.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
        if (kind.linear) SwitchRow("Show text under the barcode", showText, { showText = it })
        preview?.let { bmp ->
            PortfolioCard(Modifier.fillMaxWidth()) {
                Image(bmp.asImageBitmap(), "Barcode for $content", Modifier.fillMaxWidth().heightIn(max = 320.dp), contentScale = ContentScale.Fit)
            }
            PrimaryButton("Export PNG", { vm.export(kind, content!!, showText) }, enabled = work !is Work.Running)
        }
        if (content != null && preview == null) InfoBanner("This content can't be encoded in ${kind.label}.", tone = BannerTone.Error)
        WorkPanel(work, vm.output, host, vm::cancel, vm::dismiss)
    }
}
