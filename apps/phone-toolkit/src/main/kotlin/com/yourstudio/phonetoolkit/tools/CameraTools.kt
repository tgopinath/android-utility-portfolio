package com.yourstudio.phonetoolkit.tools

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FlashlightOff
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.getSystemService
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yourstudio.phonetoolkit.data.PhoneDatabase
import com.yourstudio.phonetoolkit.data.SavedColorEntity
import com.yourstudio.phonetoolkit.domain.ColorMath
import com.yourstudio.phonetoolkit.domain.Rgb
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.roundToInt

// ================================================================ 67. flashlight

internal class Torch(context: Context) {
    private val cm = context.getSystemService<CameraManager>()
    val id: String? = cm?.let { m ->
        runCatching {
            val withFlash = m.cameraIdList.filter { m.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            withFlash.firstOrNull { m.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK } ?: withFlash.firstOrNull()
        }.getOrNull()
    }
    /** Brightness steps the flash supports (Android 13+); 1 means on/off only. */
    val maxLevel: Int = if (Build.VERSION.SDK_INT >= 33 && id != null) runCatching { cm!!.getCameraCharacteristics(id!!).get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1 }.getOrDefault(1) else 1

    fun set(on: Boolean, level: Int = maxLevel): Boolean = runCatching {
        val m = cm!!; val i = id!!
        if (on && maxLevel > 1 && Build.VERSION.SDK_INT >= 33) m.turnOnTorchWithStrengthLevel(i, level.coerceIn(1, maxLevel)) else m.setTorchMode(i, on)
    }.isSuccess

    fun listen(onChange: (Boolean) -> Unit, onUnavailable: () -> Unit): () -> Unit {
        val m = cm ?: return {}
        val cb = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { if (cameraId == id) onChange(enabled) }
            override fun onTorchModeUnavailable(cameraId: String) { if (cameraId == id) onUnavailable() }
        }
        m.registerTorchCallback(cb, Handler(Looper.getMainLooper()))
        return { m.unregisterTorchCallback(cb) }
    }
}

private enum class TorchMode(val label: String) { Steady("Steady"), Strobe("Strobe"), Sos("SOS") }

/** Morse SOS as on/off durations in ms (dot 200, dash 600). */
private val SosTimings = listOf(200L, 200L, 200L, 200L, 200L, 600L, 600L, 200L, 600L, 200L, 600L, 600L, 200L, 200L, 200L, 200L, 200L, 1400L)

@Composable
fun FlashlightScreen(host: ToolHost) {
    val context = LocalContext.current
    val torch = remember { Torch(context) }
    var on by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf(TorchMode.Steady) }
    var level by rememberSaveable { mutableIntStateOf(torch.maxLevel) }
    var hz by rememberSaveable { mutableFloatStateOf(5f) }
    var active by remember { mutableStateOf(false) } // the user's switch; "on" is the actual torch state
    var screenLight by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val stop = torch.listen({ on = it; busy = false }, { busy = true; on = false })
        onDispose { stop(); torch.set(false) }
    }
    LaunchedEffect(active, mode, level, hz) {
        if (!active) { torch.set(false); return@LaunchedEffect }
        when (mode) {
            TorchMode.Steady -> torch.set(true, level)
            TorchMode.Strobe -> while (true) { torch.set(true, level); delay((500 / hz).toLong()); torch.set(false); delay((500 / hz).toLong()) }
            TorchMode.Sos -> while (true) { SosTimings.forEachIndexed { i, t -> torch.set(i % 2 == 0, level); delay(t) } }
        }
    }

    ToolBody("Your phone's camera flash as a torch, with brightness, strobe and SOS.") {
        if (torch.id == null) {
            InfoBanner("This device has no camera flash. You can use the screen as a light instead.", tone = BannerTone.Info)
            PrimaryButton("Screen light", { screenLight = true }, icon = Icons.Outlined.LightMode)
        } else {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                FilledIconToggleButton(
                    checked = active, onCheckedChange = { active = it },
                    modifier = Modifier.size(160.dp).semantics { contentDescription = if (active) "Turn flashlight off" else "Turn flashlight on" },
                    colors = IconButtonDefaults.filledIconToggleButtonColors(containerColor = Portfolio.colors.surfaceMuted, checkedContainerColor = Portfolio.colors.primary, checkedContentColor = Portfolio.colors.onPrimary),
                ) { Icon(if (active) Icons.Outlined.FlashlightOn else Icons.Outlined.FlashlightOff, null, Modifier.size(72.dp)) }
            }
            Text(if (active) (if (mode == TorchMode.Steady) "On" else "${mode.label} on") else "Off", style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.CenterHorizontally))
            if (busy) InfoBanner("The flash is being used by another app (for example the camera). Close it and try again.", tone = BannerTone.Warning)
            SegmentedPicker(TorchMode.entries, mode, { it.label }, { mode = it })
            if (torch.maxLevel > 1) {
                Text("Brightness: $level of ${torch.maxLevel}", style = MaterialTheme.typography.titleSmall)
                Slider(level.toFloat(), { level = it.roundToInt() }, valueRange = 1f..torch.maxLevel.toFloat(), steps = (torch.maxLevel - 2).coerceAtLeast(0))
            } else Text("This phone's flash has a single brightness level.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            if (mode == TorchMode.Strobe) {
                Text("Strobe speed: %.0f flashes per second".format(hz), style = MaterialTheme.typography.titleSmall)
                Slider(hz, { hz = it }, valueRange = 1f..12f, steps = 10)
                InfoBanner("Flashing lights can trigger seizures in people with photosensitive epilepsy.", tone = BannerTone.Warning)
            }
            SecondaryButton("Screen light", { screenLight = true }, Modifier.fillMaxWidth(), icon = Icons.Outlined.LightMode)
            Text("The flashlight turns off when you leave this screen. Long use warms the phone and drains the battery.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
        }
    }
    if (screenLight) ScreenLight { screenLight = false }
}

/** Full-screen white light at full brightness; tap anywhere to close. */
@Composable
private fun ScreenLight(onClose: () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        val activity = LocalContext.current.findActivity()
        DisposableEffect(Unit) {
            val window = activity?.window
            val before = window?.attributes?.screenBrightness
            window?.attributes = window?.attributes?.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL }
            onDispose { window?.attributes = window?.attributes?.apply { screenBrightness = before ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } }
        }
        Box(Modifier.fillMaxSize().background(Color.White).clickable(onClickLabel = "Close screen light", role = Role.Button, onClick = onClose), contentAlignment = Alignment.BottomCenter) {
            Text("Tap to close", color = Color(0xFF646D80), modifier = Modifier.padding(32.dp))
        }
    }
}

// ================================================================ camera plumbing (CameraX)

@Composable
internal fun rememberCameraController(): LifecycleCameraController {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val controller = remember {
        LifecycleCameraController(context).apply {
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            setEnabledUseCases(0) // preview only; frames are read from the preview
        }
    }
    DisposableEffect(owner) {
        controller.bindToLifecycle(owner)
        onDispose { controller.unbind() }
    }
    return controller
}

@Composable
internal fun CameraPreview(controller: LifecycleCameraController, modifier: Modifier = Modifier, onView: (PreviewView) -> Unit = {}) {
    AndroidView(
        factory = { ctx -> PreviewView(ctx).apply { this.controller = controller; scaleType = PreviewView.ScaleType.FILL_CENTER; onView(this) } },
        modifier = modifier,
    )
}

@Composable
internal fun CameraPermissionGate(why: String, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val hasCamera = remember { context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY) }
    val perm = rememberPermissions(Manifest.permission.CAMERA)
    when {
        !hasCamera -> EmptyState("No camera", "This device doesn't have a camera.")
        !perm.granted -> Column(Modifier.padding(16.dp)) { PermissionCard("Allow the camera", why, perm) }
        else -> content()
    }
}

// ================================================================ 68. magnifying glass

@Composable
fun MagnifierScreen(host: ToolHost) {
    SensorScreenMode()
    CameraPermissionGate("The magnifier shows the camera view enlarged on screen. Nothing is recorded or saved.") {
        val context = LocalContext.current
        val controller = rememberCameraController()
        var zoom by remember { mutableFloatStateOf(0.5f) }
        var ratio by remember { mutableFloatStateOf(1f) }
        var torch by remember { mutableStateOf(false) }
        var hasFlash by remember { mutableStateOf(false) }
        var view by remember { mutableStateOf<PreviewView?>(null) }
        var frozen by remember { mutableStateOf<Bitmap?>(null) }
        val owner = LocalLifecycleOwner.current
        DisposableEffect(controller) {
            val obs = Observer<androidx.camera.core.ZoomState> { ratio = it.zoomRatio; zoom = it.linearZoom }
            controller.zoomState.observe(owner, obs)
            controller.initializationFuture.addListener({ hasFlash = controller.cameraInfo?.hasFlashUnit() == true; controller.setLinearZoom(0.5f) }, androidx.core.content.ContextCompat.getMainExecutor(context))
            onDispose { controller.zoomState.removeObserver(obs) }
        }
        LaunchedEffect(torch) { controller.enableTorch(torch) }

        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                CameraPreview(controller, Modifier.fillMaxSize()) { view = it }
                frozen?.let { bmp ->
                    var scale by remember(bmp) { mutableFloatStateOf(1f) }
                    var pan by remember(bmp) { mutableStateOf(Offset.Zero) }
                    val state = rememberTransformableState { z, p, _ -> scale = (scale * z).coerceIn(1f, 6f); pan += p }
                    Image(
                        bmp.asImageBitmap(), "Frozen magnified image", contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().background(Color.Black).transformable(state)
                            .graphicsLayer { scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y },
                    )
                }
                Text(
                    if (frozen != null) "Frozen · pinch to zoom" else "%.1f×".format(ratio),
                    color = Color.White, style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.TopCenter).padding(12.dp).background(Color(0x99000000), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Zoom", style = MaterialTheme.typography.titleSmall)
                Slider(zoom, { zoom = it; controller.setLinearZoom(it) }, enabled = frozen == null, modifier = Modifier.semantics { contentDescription = "Zoom" })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton(if (frozen == null) "Freeze" else "Live view", {
                        frozen = if (frozen == null) view?.bitmap else null
                    }, Modifier.weight(1f), icon = Icons.Outlined.AcUnit)
                    if (hasFlash) SecondaryButton(if (torch) "Light off" else "Light on", { torch = !torch }, Modifier.weight(1f), icon = if (torch) Icons.Outlined.FlashlightOff else Icons.Outlined.FlashlightOn)
                }
                Text("Tap the picture to focus. Hold the phone 10–15 cm from small text for the sharpest view.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            }
        }
    }
}

// ================================================================ 73. colour picker

@HiltViewModel
class ColorViewModel @Inject constructor(private val db: PhoneDatabase) : ViewModel() {
    val saved = db.dao().colors().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun save(c: Rgb) = viewModelScope.launch { db.dao().insertColor(SavedColorEntity(argb = ColorMath.toArgb(c), label = ColorMath.nearestName(c), at = System.currentTimeMillis())) }
    fun delete(id: Long) = viewModelScope.launch { db.dao().deleteColor(id) }
}

/** Averages a square of pixels around (x, y). */
internal fun sample(bmp: Bitmap, x: Int, y: Int, radius: Int = 4): Rgb {
    val x0 = (x - radius).coerceIn(0, bmp.width - 1); val y0 = (y - radius).coerceIn(0, bmp.height - 1)
    val w = (radius * 2 + 1).coerceAtMost(bmp.width - x0); val h = (radius * 2 + 1).coerceAtMost(bmp.height - y0)
    val px = IntArray(w * h)
    bmp.getPixels(px, 0, w, x0, y0, w, h)
    return ColorMath.average(px)
}

private suspend fun decode(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE // readable pixels
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > 2048) d.setTargetSampleSize((longest + 2047) / 2048)
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val sampleSize = (maxOf(bounds.outWidth, bounds.outHeight) / 2048).coerceAtLeast(1)
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sampleSize }) }
        }
    }.getOrNull()
}

@Composable
fun ColorPickerScreen(host: ToolHost, vm: ColorViewModel = hiltViewModel()) {
    var fromCamera by rememberSaveable { mutableStateOf(true) }
    var picked by remember { mutableStateOf<Rgb?>(null) }
    val saved by vm.saved.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            SegmentedPicker(listOf(true, false), fromCamera, { if (it) "Camera" else "Photo" }, { fromCamera = it; picked = null })
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (fromCamera) CameraColorPicker { picked = it } else PhotoColorPicker { picked = it }
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            picked?.let { c -> ColorResult(c, host, onSave = { vm.save(c); host.toast("Colour saved") }) }
                ?: Text(if (fromCamera) "Point the centre circle at a colour." else "Choose a photo, then tap the colour you want.", color = Portfolio.colors.textSecondary)
            if (saved.isNotEmpty()) SavedColors(saved, host, vm::delete)
        }
    }
}

@Composable
private fun CameraColorPicker(onColor: (Rgb) -> Unit) {
    CameraPermissionGate("The colour picker reads colours from the camera view. Nothing is recorded or saved.") {
        val controller = rememberCameraController()
        var view by remember { mutableStateOf<PreviewView?>(null) }
        var paused by remember { mutableStateOf(false) }
        LaunchedEffect(view, paused) {
            while (view != null && !paused) {
                delay(250)
                val bmp = view?.bitmap ?: continue
                onColor(sample(bmp, bmp.width / 2, bmp.height / 2, radius = 6))
                bmp.recycle()
            }
        }
        Box(Modifier.fillMaxSize()) {
            CameraPreview(controller, Modifier.fillMaxSize()) { view = it }
            Canvas(Modifier.size(44.dp).align(Alignment.Center)) {
                drawCircle(Color.White, size.minDimension / 2, style = Stroke(3.dp.toPx()))
                drawCircle(Color.Black, size.minDimension / 2 - 3.dp.toPx(), style = Stroke(1.dp.toPx()))
            }
            SecondaryButton(if (paused) "Resume" else "Hold colour", { paused = !paused }, Modifier.align(Alignment.BottomCenter).padding(12.dp).background(Portfolio.colors.surface, RoundedCornerShape(12.dp)))
        }
    }
}

@Composable
private fun PhotoColorPicker(onColor: (Rgb) -> Unit) {
    val context = LocalContext.current
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    var marker by remember { mutableStateOf<Offset?>(null) }
    var uri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let { u -> uri = u } }
    LaunchedEffect(uri) {
        val u = uri ?: return@LaunchedEffect
        loading = true; failed = false; marker = null
        bitmap = decode(context, u); failed = bitmap == null; loading = false
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        val bmp = bitmap
        if (bmp == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when {
                    loading -> Text("Opening photo…", color = Portfolio.colors.textSecondary)
                    failed -> InfoBanner("That image couldn't be opened.", tone = BannerTone.Error)
                    else -> EmptyState("Pick a photo", "Your photo stays on this phone.", icon = Icons.Outlined.Image)
                }
            }
        } else {
            // Maps a touch point in the displayed (fit) image back to a bitmap pixel.
            fun pickAt(p: Offset) {
                val s = minOf(box.width / bmp.width.toFloat(), box.height / bmp.height.toFloat())
                val dx = (box.width - bmp.width * s) / 2; val dy = (box.height - bmp.height * s) / 2
                val x = ((p.x - dx) / s).toInt(); val y = ((p.y - dy) / s).toInt()
                if (x in 0 until bmp.width && y in 0 until bmp.height) { marker = p; onColor(sample(bmp, x, y, radius = 1)) }
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().onSizeChanged { box = it }
                    .pointerInput(bmp) { detectTapGestures { pickAt(it) } }
                    .pointerInput(bmp) { detectDragGestures { change, _ -> pickAt(change.position) } },
            ) {
                Image(bmp.asImageBitmap(), "Selected photo. Tap or drag to pick a colour.", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                marker?.let { m ->
                    Canvas(Modifier.fillMaxSize()) {
                        drawCircle(Color.White, 14.dp.toPx(), m, style = Stroke(3.dp.toPx()))
                        drawCircle(Color.Black, 11.dp.toPx(), m, style = Stroke(1.dp.toPx()))
                    }
                }
            }
        }
        SecondaryButton(if (bmp == null) "Choose photo" else "Choose another photo", {
            pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }, Modifier.fillMaxWidth().padding(top = 8.dp), icon = Icons.Outlined.Image)
    }
}

@Composable
private fun ColorResult(c: Rgb, host: ToolHost, onSave: () -> Unit) {
    val hex = ColorMath.hex(c); val rgb = ColorMath.rgb(c)
    PortfolioCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(56.dp).background(Color(ColorMath.toArgb(c)), RoundedCornerShape(12.dp)).border(1.dp, Portfolio.colors.border, RoundedCornerShape(12.dp)))
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                Text(hex, style = MaterialTheme.typography.titleLarge.merge(NumericStyle), fontWeight = FontWeight.SemiBold)
                Text("$rgb · ${ColorMath.hslText(c)}", style = MaterialTheme.typography.bodySmall.merge(NumericStyle), color = Portfolio.colors.textSecondary)
                Text("Close to ${ColorMath.nearestName(c).lowercase()}", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("HEX", { host.copy("Colour", hex) }, Modifier.weight(1f), icon = Icons.Outlined.ContentCopy)
            SecondaryButton("RGB", { host.copy("Colour", rgb) }, Modifier.weight(1f), icon = Icons.Outlined.ContentCopy)
            SecondaryButton("Save", onSave, Modifier.weight(1f), icon = Icons.Outlined.BookmarkAdd)
        }
    }
}

@Composable
private fun SavedColors(saved: List<SavedColorEntity>, host: ToolHost, onDelete: (Long) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    SectionTitle("Saved colours (${saved.size})", action = { com.yourstudio.shared.designsystem.component.TertiaryButton(if (expanded) "Hide" else "Show", { expanded = !expanded }) })
    if (expanded) PortfolioCard(Modifier.widthIn(max = 640.dp)) {
        saved.take(30).forEachIndexed { i, s ->
            val c = ColorMath.fromArgb(s.argb)
            if (i > 0) HorizontalDivider(color = Portfolio.colors.border)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(32.dp).background(Color(s.argb), CircleShape).border(1.dp, Portfolio.colors.border, CircleShape))
                Column(Modifier.weight(1f)) {
                    Text(ColorMath.hex(c), style = MaterialTheme.typography.bodyLarge.merge(NumericStyle))
                    Text(ColorMath.rgb(c), style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                }
                IconButton({ host.copy("Colour", ColorMath.hex(c)) }) { Icon(Icons.Outlined.ContentCopy, "Copy ${ColorMath.hex(c)}") }
                IconButton({ onDelete(s.id) }) { Icon(Icons.Outlined.DeleteOutline, "Delete ${ColorMath.hex(c)}") }
            }
        }
    }
}
