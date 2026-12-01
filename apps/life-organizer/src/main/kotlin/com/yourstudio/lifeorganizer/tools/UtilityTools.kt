package com.yourstudio.lifeorganizer.tools

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.yourstudio.lifeorganizer.data.FileStore
import com.yourstudio.lifeorganizer.data.LifeDatabase
import com.yourstudio.lifeorganizer.data.ScanEntity
import com.yourstudio.lifeorganizer.domain.PasswordGenerator
import com.yourstudio.lifeorganizer.domain.PasswordOptions
import com.yourstudio.lifeorganizer.domain.QrPayloads
import com.yourstudio.lifeorganizer.domain.ScannedContent
import com.yourstudio.lifeorganizer.domain.Strength
import com.yourstudio.lifeorganizer.domain.TextCounter
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.InputField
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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

// ================================================================ Text Counter

@Composable
internal fun TextCounterScreen(host: ToolHost) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    val s = remember(text) { TextCounter.stats(text) }
    ToolBody(host.tool.description) {
        InputField(text, { text = it }, "Paste or type text", singleLine = false, minLines = 6)
        val lines = listOf(
            ResultLine("Words", "${s.words}", true),
            ResultLine("Characters", "${s.characters}"),
            ResultLine("Characters (no spaces)", "${s.charactersNoSpaces}"),
            ResultLine("Sentences", "${s.sentences}"),
            ResultLine("Paragraphs", "${s.paragraphs}"),
            ResultLine("Reading time", if (s.words == 0) "—" else "~${s.readingMinutes} min"),
            ResultLine("Speaking time", if (s.words == 0) "—" else "~${s.speakingMinutes} min"),
        )
        ResultCard(lines, title = "Counts", onCopy = { host.copy("Counts", lines.joinToString("\n") { "${it.label}: ${it.value}" }) },
            note = "Reading time assumes 230 words per minute; speaking time 140.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Paste", { readClipboard(context)?.let { text = it } ?: host.toast("The clipboard is empty") }, Modifier.weight(1f))
            SecondaryButton("Clear", { text = "" }, Modifier.weight(1f))
        }
    }
}

// ================================================================ Password Generator

/** Copies a password flagged as sensitive, so Android 13+ hides it from clipboard previews. */
private fun copySensitive(context: Context, text: String) {
    val clip = ClipData.newPlainText("Password", text)
    if (Build.VERSION.SDK_INT >= 33) clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    else clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    context.getSystemService<ClipboardManager>()?.setPrimaryClip(clip)
}

@Composable
internal fun PasswordScreen(host: ToolHost) {
    val context = LocalContext.current
    val gen = remember { PasswordGenerator() }
    var length by rememberSaveable { mutableStateOf(16f) }
    var upper by rememberSaveable { mutableStateOf(true) }
    var lower by rememberSaveable { mutableStateOf(true) }
    var digits by rememberSaveable { mutableStateOf(true) }
    var symbols by rememberSaveable { mutableStateOf(true) }
    var avoid by rememberSaveable { mutableStateOf(false) }
    val options = PasswordOptions(length.toInt(), upper, lower, digits, symbols, avoid)
    val valid = upper || lower || digits || symbols
    // Not saveable on purpose: a generated password isn't written to the saved-state bundle on disk.
    var password by remember { mutableStateOf("") }
    LaunchedEffect(options) { password = if (valid) gen.generate(options) else "" }
    val bits = gen.entropyBits(options)
    val strength = gen.strength(bits)

    ToolBody(host.tool.description) {
        PortfolioCard(Modifier.fillMaxWidth()) {
            Text(password.ifEmpty { "Choose at least one character type" }, style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.semantics { contentDescription = if (password.isEmpty()) "No password" else "Generated password" })
            LinearProgressIndicator({ (Strength.entries.indexOf(strength) + 1) / Strength.entries.size.toFloat() }, Modifier.fillMaxWidth().padding(top = 10.dp),
                color = when (strength) { Strength.VeryWeak, Strength.Weak -> Portfolio.colors.error; Strength.Fair -> Portfolio.colors.warning; else -> Portfolio.colors.success },
                trackColor = Portfolio.colors.surfaceMuted)
            Text("${strength.label} · about ${bits.toInt()} bits of randomness", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                SecondaryButton("Copy", { copySensitive(context, password); if (Build.VERSION.SDK_INT < 33) host.toast("Copied") }, Modifier.weight(1f), enabled = valid, icon = Icons.Outlined.ContentCopy)
                SecondaryButton("New", { if (valid) password = gen.generate(options) }, Modifier.weight(1f), enabled = valid, icon = Icons.Outlined.Refresh)
            }
        }
        Text("Length: ${length.toInt()}", style = MaterialTheme.typography.labelLarge)
        Slider(length, { length = it }, valueRange = PasswordGenerator.LENGTH_RANGE.first.toFloat()..PasswordGenerator.LENGTH_RANGE.last.toFloat(),
            steps = PasswordGenerator.LENGTH_RANGE.last - PasswordGenerator.LENGTH_RANGE.first - 1, modifier = Modifier.semantics { contentDescription = "Password length" })
        ToggleRow("Uppercase (A–Z)", upper) { upper = it }
        ToggleRow("Lowercase (a–z)", lower) { lower = it }
        ToggleRow("Numbers (0–9)", digits) { digits = it }
        ToggleRow("Symbols (!@#…)", symbols) { symbols = it }
        ToggleRow("Avoid look-alikes (I, l, 1, O, 0, o)", avoid) { avoid = it }
        InfoBanner("Generated on this phone with a cryptographically secure random source. Passwords are never saved or sent anywhere — store them in a password manager.")
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    com.yourstudio.shared.designsystem.component.SwitchRow(label, checked, onChange)

// ================================================================ QR Code Generator

enum class QrType(val label: String) { Text("Text"), Url("Link"), Wifi("Wi-Fi"), Contact("Contact"), Email("Email"), Phone("Phone") }

private val QrForegrounds = listOf(Color(0xFF000000), Color(0xFF172033), Color(0xFF315EF7), Color(0xFF6D4AE8), Color(0xFF16865A), Color(0xFFC03A3A))
private val QrBackgrounds = listOf(Color(0xFFFFFFFF), Color(0xFFFFF8E1), Color(0xFFE6ECFF), Color(0xFFE8F5E9))

object QrRenderer {
    /** Renders [content] with a 4-module quiet zone, as scanners expect. */
    fun bitmap(content: String, sizePx: Int, fg: Int, bg: Int): Bitmap {
        val hints = mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.MARGIN to 4, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M)
        val m = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(m.width * m.height) { i -> if (m[i % m.width, i / m.width]) fg else bg }
        return Bitmap.createBitmap(pixels, m.width, m.height, Bitmap.Config.ARGB_8888)
    }

    /** WCAG contrast ratio; below ~3:1 many phone cameras struggle to read the code. */
    fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }
}

@HiltViewModel
class QrViewModel @Inject constructor(private val files: FileStore, @ApplicationContext private val context: Context) : ViewModel() {
    fun share(bitmap: Bitmap) = viewModelScope.launch {
        val f = withContext(Dispatchers.IO) { File(files.shareDir, "qr-code.png").also { out -> out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
        context.startActivity(files.shareIntent(f, "image/png", "QR code"))
    }
    fun export(bitmap: Bitmap, uri: Uri, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        val ok = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri)!!.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }.isSuccess }
        onDone(ok)
    }
}

@Composable
internal fun QrGeneratorScreen(host: ToolHost, vm: QrViewModel = hiltViewModel()) {
    var type by rememberSaveable { mutableStateOf(QrType.Text) }
    var a by rememberSaveable { mutableStateOf("") }   // text / url / ssid / name / email / phone
    var b by rememberSaveable { mutableStateOf("") }   // wifi password / contact phone / email subject
    var c by rememberSaveable { mutableStateOf("") }   // contact email / email body
    var d by rememberSaveable { mutableStateOf("") }   // contact organisation
    var security by rememberSaveable { mutableStateOf(QrPayloads.WifiSecurity.WPA) }
    var hidden by rememberSaveable { mutableStateOf(false) }
    var fg by rememberSaveable { mutableStateOf(0) }
    var bg by rememberSaveable { mutableStateOf(0) }

    val error: String? = when (type) {
        QrType.Text -> if (a.isBlank()) "Enter some text" else null
        QrType.Url -> if (!QrPayloads.isValidUrl(a)) "Enter a web address like example.com" else null
        QrType.Wifi -> if (a.isBlank()) "Enter the network name" else if (security != QrPayloads.WifiSecurity.None && b.isEmpty()) "Enter the Wi-Fi password" else null
        QrType.Contact -> if (a.isBlank()) "Enter a name" else if (b.isBlank() && c.isBlank()) "Add a phone number or email" else if (c.isNotBlank() && !QrPayloads.isValidEmail(c)) "Check the email address" else null
        QrType.Email -> if (!QrPayloads.isValidEmail(a)) "Enter a valid email address" else null
        QrType.Phone -> if (a.count { it.isDigit() } < 3) "Enter a phone number" else null
    }
    val payload = if (error != null) null else when (type) {
        QrType.Text -> a
        QrType.Url -> QrPayloads.url(a)
        QrType.Wifi -> QrPayloads.wifi(a, b, security, hidden)
        QrType.Contact -> QrPayloads.contact(a, b, c, d)
        QrType.Email -> QrPayloads.email(a, b, c)
        QrType.Phone -> QrPayloads.phone(a)
    }
    val fgc = QrForegrounds[fg]; val bgc = QrBackgrounds[bg]
    val bitmap = remember(payload, fg, bg) { payload?.let { runCatching { QrRenderer.bitmap(it, 768, fgc.toArgb(), bgc.toArgb()) }.getOrNull() } }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null && bitmap != null) vm.export(bitmap, uri) { ok -> host.toast(if (ok) "QR code saved" else "Couldn't save the file") }
    }

    ToolBody(host.tool.description) {
        ChipPicker(QrType.entries, type, { it.label }, { type = it; a = ""; b = ""; c = ""; d = "" })
        when (type) {
            QrType.Text -> InputField(a, { a = it.take(1000) }, "Text", singleLine = false, minLines = 3)
            QrType.Url -> InputField(a, { a = it }, "Web address", keyboardType = KeyboardType.Uri)
            QrType.Wifi -> {
                InputField(a, { a = it }, "Network name (SSID)")
                SegmentedPicker(QrPayloads.WifiSecurity.entries, security, { it.label }, { security = it })
                if (security != QrPayloads.WifiSecurity.None) InputField(b, { b = it }, "Password", keyboardType = KeyboardType.Password)
                ToggleRow("Hidden network", hidden) { hidden = it }
            }
            QrType.Contact -> {
                InputField(a, { a = it }, "Name"); InputField(b, { b = it }, "Phone", keyboardType = KeyboardType.Phone)
                InputField(c, { c = it }, "Email", keyboardType = KeyboardType.Email); InputField(d, { d = it }, "Organisation (optional)")
            }
            QrType.Email -> { InputField(a, { a = it }, "To", keyboardType = KeyboardType.Email); InputField(b, { b = it }, "Subject (optional)"); InputField(c, { c = it }, "Message (optional)", singleLine = false, minLines = 2) }
            QrType.Phone -> InputField(a, { a = it }, "Phone number", keyboardType = KeyboardType.Phone)
        }
        Text("Colours", style = MaterialTheme.typography.labelLarge)
        Swatches(QrForegrounds, fg) { fg = it }
        Swatches(QrBackgrounds, bg) { bg = it }
        if (QrRenderer.contrast(fgc, bgc) < 4.0) InfoBanner("Low contrast — some cameras may not read this code.", tone = BannerTone.Warning)
        if (bitmap == null) InfoBanner(error ?: "This content is too long for a QR code.", tone = if (a.isEmpty()) BannerTone.Info else BannerTone.Error)
        else {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Image(bitmap.asImageBitmap(), contentDescription = "QR code for ${type.label}", modifier = Modifier.widthIn(max = 280.dp).fillMaxWidth())
            }
            if (type == QrType.Wifi && security != QrPayloads.WifiSecurity.None) InfoBanner("Anyone who scans this code gets your Wi-Fi password.", tone = BannerTone.Warning)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Save PNG", { export.launch("qr-${type.name.lowercase()}.png") }, Modifier.weight(1f), icon = Icons.Outlined.Download)
                SecondaryButton("Share", { vm.share(bitmap) }, Modifier.weight(1f), icon = Icons.Outlined.Share)
            }
        }
    }
}

@Composable
private fun Swatches(colors: List<Color>, selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        colors.forEachIndexed { i, c ->
            Box(Modifier.size(34.dp).background(c, CircleShape).clickable { onSelect(i) }
                .then(if (i == selected) Modifier.padding(2.dp) else Modifier).semantics { contentDescription = "Colour ${i + 1}" + if (i == selected) ", selected" else "" },
                contentAlignment = Alignment.Center) {
                if (i == selected) Text("✓", color = if (c.luminance() > 0.5f) Color.Black else Color.White)
            }
        }
    }
}

// ================================================================ QR Scanner

@HiltViewModel
class ScannerViewModel @Inject constructor(private val db: LifeDatabase, @ApplicationContext private val context: Context) : ViewModel() {
    val history = db.scans().all().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun record(raw: String, format: String) = viewModelScope.launch {
        db.scans().insert(ScanEntity(rawValue = raw, kind = ScannedContent.parse(raw).kind, format = format, createdAt = System.currentTimeMillis()))
    }
    fun delete(id: Long) = viewModelScope.launch { db.scans().delete(id) }
    fun clear() = viewModelScope.launch { db.scans().clear() }

    /** Google's code scanner: Play services shows the camera, so this app needs no camera permission and never sees the video. */
    suspend fun scanWithCamera(): Result<Barcode?> = runCatching {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS).enableAutoZoom().build()
        val scanner = GmsBarcodeScanning.getClient(context, options)
        ModuleInstall.getClient(context).installModules(ModuleInstallRequest.newBuilder().addApi(scanner).build()).await()
        scanner.startScan().await()
    }.recoverCatching { e -> if (e is com.google.mlkit.common.MlKitException && e.errorCode == com.google.mlkit.common.MlKitException.CODE_SCANNER_CANCELLED) null else throw e }

    /** Reads codes from a picked photo, on the device. */
    suspend fun scanImage(uri: Uri): Result<List<Barcode>> = runCatching {
        BarcodeScanning.getClient().process(InputImage.fromFilePath(context, uri)).await()
    }
}

internal fun formatName(f: Int) = when (f) {
    Barcode.FORMAT_QR_CODE -> "QR"; Barcode.FORMAT_EAN_13 -> "EAN-13"; Barcode.FORMAT_EAN_8 -> "EAN-8"; Barcode.FORMAT_UPC_A -> "UPC-A"
    Barcode.FORMAT_CODE_128 -> "Code 128"; Barcode.FORMAT_DATA_MATRIX -> "Data Matrix"; Barcode.FORMAT_PDF417 -> "PDF417"; else -> "Barcode"
}

@Composable
internal fun QrScannerScreen(host: ToolHost, vm: ScannerViewModel = hiltViewModel()) {
    val history by vm.history.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var current by remember { mutableStateOf<ScannedContent?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmOpen by remember { mutableStateOf<Intent?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    fun handle(raw: String, format: String) { current = ScannedContent.parse(raw); vm.record(raw, format); error = null }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            vm.scanImage(uri).onSuccess { codes ->
                val first = codes.firstOrNull { it.rawValue != null }
                if (first == null) error = "No QR code or barcode found in that image." else handle(first.rawValue!!, formatName(first.format))
            }.onFailure { error = "Couldn't read that image." }
            busy = false
        }
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Scan with camera", icon = Icons.Outlined.QrCodeScanner, modifier = Modifier.weight(1f), enabled = !busy, onClick = {
                    scope.launch {
                        busy = true
                        vm.scanWithCamera().onSuccess { b -> if (b?.rawValue != null) handle(b.rawValue!!, formatName(b.format)) }
                            .onFailure { error = "The scanner isn't available. It needs Google Play services; check your connection and try again." }
                        busy = false
                    }
                })
            }
        }
        item { SecondaryButton("Scan from a photo", { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth(), enabled = !busy, icon = Icons.Outlined.Image) }
        if (busy) item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        error?.let { item { InfoBanner(it, tone = BannerTone.Error) } }
        current?.let { sc -> item { ScanResult(sc, host, onOpen = { confirmOpen = it }) } }
        item { InfoBanner("Scanning happens on your phone. Links never open until you confirm.") }
        val h = history.orEmpty()
        if (h.isNotEmpty()) {
            item { SectionTitle("Scan history", action = { TertiaryButton("Clear", { confirmClear = true }) }) }
            items(h, key = { it.id }) { s ->
                Surface(onClick = { current = ScannedContent.parse(s.rawValue) }, shape = MaterialTheme.shapes.medium, color = Portfolio.colors.surface, border = BorderStroke(1.dp, Portfolio.colors.border)) {
                    Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                            Text(s.rawValue, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${s.kind} · ${s.format} · ${ago(s.createdAt)}", style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.textSecondary)
                        }
                        IconButton(onClick = { host.copy("Scan", s.rawValue) }) { Icon(Icons.Outlined.ContentCopy, "Copy") }
                        IconButton(onClick = { vm.delete(s.id) }) { Icon(Icons.Outlined.DeleteOutline, "Delete from history") }
                    }
                }
            }
        } else if (history != null) item { EmptyState("No scans yet", "Scan a QR code or barcode with the camera or from a photo.", icon = Icons.Outlined.QrCodeScanner) }
    }
    confirmOpen?.let { intent ->
        ConfirmationDialog("Open this?", intent.dataString.orEmpty(), "Open", {
            try { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: android.content.ActivityNotFoundException) { host.toast("No app can open this") }
        }, { confirmOpen = null })
    }
    if (confirmClear) ConfirmationDialog("Clear scan history?", "All saved scans are deleted.", "Clear", vm::clear, { confirmClear = false }, destructive = true)
}

@Composable
private fun ScanResult(sc: ScannedContent, host: ToolHost, onOpen: (Intent) -> Unit) {
    val lines = buildList {
        add(ResultLine("Type", sc.kind))
        when (sc) {
            is ScannedContent.Wifi -> { add(ResultLine("Network", sc.ssid)); add(ResultLine("Security", sc.security)); if (sc.password.isNotEmpty()) add(ResultLine("Password", sc.password)) }
            is ScannedContent.Email -> add(ResultLine("Email", sc.address))
            is ScannedContent.Phone -> add(ResultLine("Phone", sc.number))
            is ScannedContent.Contact -> add(ResultLine("Name", sc.name))
            else -> Unit
        }
    }
    ResultCard(lines, title = "Scanned", onCopy = { host.copy("Scan", if (sc is ScannedContent.Wifi && sc.password.isNotEmpty()) sc.password else sc.raw) }, onShare = { host.share(sc.raw) }) {
        Text(sc.raw, style = MaterialTheme.typography.bodyMedium, maxLines = 8, overflow = TextOverflow.Ellipsis)
        when (sc) {
            is ScannedContent.Url -> SecondaryButton("Open link…", { onOpen(Intent(Intent.ACTION_VIEW, Uri.parse(sc.raw))) }, Modifier.fillMaxWidth())
            is ScannedContent.Email -> SecondaryButton("Write email…", { onOpen(Intent(Intent.ACTION_SENDTO, Uri.parse(if (sc.raw.startsWith("mailto:", true)) sc.raw else "mailto:" + sc.address))) }, Modifier.fillMaxWidth())
            is ScannedContent.Phone -> SecondaryButton("Call…", { onOpen(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + sc.number))) }, Modifier.fillMaxWidth())
            is ScannedContent.Wifi -> Text(if (sc.password.isNotEmpty()) "Copy puts the password on the clipboard; join the network from Wi-Fi settings." else "Open network — join it from Wi-Fi settings.",
                style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            else -> Unit
        }
    }
}

