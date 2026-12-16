package com.yourstudio.phonetoolkit.tools

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.hardware.Sensor
import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Session
import com.yourstudio.phonetoolkit.domain.LengthUnit
import com.yourstudio.phonetoolkit.domain.MeasureMath
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.theme.Portfolio
import kotlinx.coroutines.delay

// ================================================================ Camera Measure
//
// With ARCore (most recent phones): measure real distances, lengths and areas by placing points on
// surfaces through the camera. Without it: a camera-and-tilt method that finds how far away and how
// tall something is from the angle the phone is held at and how high it's held.

private enum class ArSupport { CHECKING, READY, NEEDS_INSTALL, UNSUPPORTED }

private fun Context.activity(): Activity? = when (this) { is Activity -> this; is ContextWrapper -> baseContext.activity(); else -> null }

private fun arSupport(context: Context): ArSupport = when (val a = ArCoreApk.getInstance().checkAvailability(context)) {
    ArCoreApk.Availability.SUPPORTED_INSTALLED -> ArSupport.READY
    ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD, ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED -> ArSupport.NEEDS_INSTALL
    else -> if (a.isTransient) ArSupport.CHECKING else ArSupport.UNSUPPORTED
}

@Composable
fun CameraMeasureScreen(host: ToolHost) {
    val context = LocalContext.current
    var support by remember { mutableStateOf(ArSupport.CHECKING) }
    var mode by rememberSaveable { mutableStateOf<String?>(null) } // "ar" | "tilt"
    LaunchedEffect(Unit) { repeat(20) { support = arSupport(context); if (support != ArSupport.CHECKING) return@LaunchedEffect; delay(250) }; support = ArSupport.UNSUPPORTED }
    OnResume { if (support == ArSupport.NEEDS_INSTALL) support = arSupport(context) }
    val chosen = mode ?: if (support == ArSupport.READY) "ar" else "tilt"

    CameraPermissionGate("Camera Measure shows the camera view to place points or aim at things. Nothing is recorded or saved.") {
        Column(Modifier.fillMaxSize()) {
            if (support == ArSupport.READY) Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                SegmentedPicker(listOf("ar", "tilt"), chosen, { if (it == "ar") "AR measure" else "Height & distance" }, { mode = it })
            }
            when {
                chosen == "ar" && support == ArSupport.READY -> ArMeasure(onFail = { mode = "tilt" })
                else -> TiltMeasure(support, onInstall = {
                    context.activity()?.let { a -> runCatching { ArCoreApk.getInstance().requestInstall(a, true) } }
                })
            }
        }
    }
}

// ---------------------------------------------------------------- AR

@Composable
private fun ArMeasure(onFail: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var snapshot by remember { mutableStateOf(ArSnapshot()) }
    var unit by rememberSaveable { mutableStateOf(LengthUnit.CM) }
    var area by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val session = remember {
        runCatching {
            Session(context).also { s ->
                val c = Config(s).apply {
                    planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                    updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                    focusMode = Config.FocusMode.AUTO
                    if (s.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) depthMode = Config.DepthMode.AUTOMATIC
                }
                s.configure(c)
            }
        }.onFailure { error = "AR couldn't start on this phone (${it.javaClass.simpleName}). Use Height & distance instead." }.getOrNull()
    }
    if (session == null) {
        Column(Modifier.padding(16.dp)) { InfoBanner(error ?: "AR isn't available", tone = BannerTone.Error); SecondaryButton("Use Height & distance", onFail) }
        return
    }
    val renderer = remember { ArMeasureRenderer(context, session) { s -> snapshot = s } }
    var glView by remember { mutableStateOf<GLSurfaceView?>(null) }
    DisposableEffect(owner, glView) {
        val v = glView
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> { runCatching { session.resume(); v?.onResume() }.onFailure { error = "The camera is busy. Close other camera apps and try again." } }
                Lifecycle.Event.ON_PAUSE -> { v?.onPause(); session.pause() }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(obs)
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) runCatching { session.resume(); v?.onResume() }
        onDispose { owner.lifecycle.removeObserver(obs); v?.onPause(); session.pause() }
    }
    DisposableEffect(Unit) { onDispose { renderer.release(); session.close() } }
    LaunchedEffect(area) { renderer.closeShape = area }

    Box(Modifier.fillMaxSize()) {
        AndroidView(factory = { ctx ->
            GLSurfaceView(ctx).apply {
                preserveEGLContextOnPause = true
                setEGLContextClientVersion(2)
                setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                glView = this
            }
        }, modifier = Modifier.fillMaxSize().semantics { contentDescription = "Camera view for measuring" })
        // Centre dot: points are added where it meets a surface.
        Box(Modifier.align(Alignment.Center).size(18.dp).background(if (snapshot.surfaceAtCentre) Color(0xFFFFCC33) else Color.White.copy(alpha = 0.6f), CircleShape))

        val pts = snapshot.points
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PortfolioCard(Modifier.fillMaxWidth()) {
                Text(snapshot.hint, style = MaterialTheme.typography.bodyMedium)
                val live = snapshot.centre?.takeIf { pts.isNotEmpty() && !area }?.let { MeasureMath.distance(pts.last(), it) }
                if (live != null) Text("To the dot: ${MeasureMath.format(live, unit)}", style = MaterialTheme.typography.titleMedium, color = Portfolio.colors.primary)
                if (pts.size >= 2) {
                    val segs = pts.zipWithNext().map { (a, b) -> MeasureMath.distance(a, b) } + if (area && pts.size >= 3) listOf(MeasureMath.distance(pts.last(), pts.first())) else emptyList()
                    Text(segs.mapIndexed { i, d -> "${i + 1}: ${MeasureMath.format(d, unit)}" }.joinToString("   "), style = MaterialTheme.typography.bodySmall)
                    Text(if (area) "Perimeter ${MeasureMath.format(segs.sum(), unit)}" else "Total ${MeasureMath.format(segs.sum(), unit)}", style = MaterialTheme.typography.titleSmall)
                }
                if (area && pts.size >= 3) Text("Area ${MeasureMath.formatArea(MeasureMath.area(pts), unit)}", style = MaterialTheme.typography.titleMedium, color = Portfolio.colors.primary)
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PortfolioCard(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SegmentedPicker(listOf(false, true), area, { if (it) "Area" else "Length" }, { area = it }, Modifier.weight(1f))
                    SegmentedPicker(LengthUnit.entries, unit, { it.label }, { unit = it }, Modifier.weight(1.4f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PrimaryButton("+ Add point", { renderer.commands.add(ArMeasureRenderer.Command.Add) }, Modifier.weight(1f), enabled = snapshot.surfaceAtCentre)
                    TertiaryButton("Undo", { renderer.commands.add(ArMeasureRenderer.Command.Undo) })
                    TertiaryButton("Clear", { renderer.commands.add(ArMeasureRenderer.Command.Clear) })
                }
                Text("AR measurements are usually within 1–3 cm over a metre, less accurate further away or on shiny and plain surfaces.", style = MaterialTheme.typography.labelSmall, color = Portfolio.colors.textSecondary)
            }
        }
        error?.let { Box(Modifier.align(Alignment.Center).padding(24.dp)) { InfoBanner(it, tone = BannerTone.Error) } }
    }
}

// ---------------------------------------------------------------- without AR: camera + tilt

@Composable
private fun TiltMeasure(support: ArSupport, onInstall: () -> Unit) {
    val controller = rememberCameraController()
    val gravity = rememberSensorValues(Sensor.TYPE_GRAVITY, SensorManager.SENSOR_DELAY_UI)
    val accel = rememberSensorValues(Sensor.TYPE_ACCELEROMETER, SensorManager.SENSOR_DELAY_UI)
    val g = gravity ?: accel
    val elevation = g?.let { MeasureMath.cameraElevation(it[0], it[1], it[2]) }
    var eye by rememberSaveable { mutableStateOf("1.5") }
    var base by rememberSaveable { mutableStateOf<Double?>(null) }
    var top by rememberSaveable { mutableStateOf<Double?>(null) }
    var unit by rememberSaveable { mutableStateOf(LengthUnit.M) }
    val h = eye.replace(',', '.').toDoubleOrNull()
    val distance = runCatching { MeasureMath.groundDistance(h ?: 0.0, base ?: 0.0) }
    val height = distance.getOrNull()?.let { d -> top?.let { t -> runCatching { MeasureMath.objectHeight(h!!, d, t) } } }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            CameraPreview(controller, Modifier.fillMaxSize())
            // Crosshair
            Box(Modifier.align(Alignment.Center).size(width = 48.dp, height = 2.dp).background(Color(0xFFFFCC33)))
            Box(Modifier.align(Alignment.Center).size(width = 2.dp, height = 48.dp).background(Color(0xFFFFCC33)))
            elevation?.let {
                Text(String.format(java.util.Locale.getDefault(), "%+.1f°", it), color = Color.White, style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).background(Color.Black.copy(alpha = 0.5f), MaterialTheme.shapes.small).padding(horizontal = 8.dp, vertical = 4.dp))
            }
        }
        ToolBody("Hold the phone upright at eye level. Aim the cross at the bottom of the object where it meets the floor, tap Mark base, then aim at the top and tap Mark top.") {
            when (support) {
                ArSupport.NEEDS_INSTALL -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("This phone can also measure with AR after installing Google Play Services for AR.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TertiaryButton("Install", onInstall)
                }
                ArSupport.UNSUPPORTED -> Text("This phone doesn't support AR, so measuring uses the camera and tilt sensor.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                else -> Unit
            }
            NumberInput(eye, { eye = it }, "Phone height above the floor", suffix = "m", supporting = "About your height minus 10 cm when held at eye level")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Mark base", { base = elevation; top = null }, Modifier.weight(1f), enabled = elevation != null)
                SecondaryButton("Mark top", { top = elevation }, Modifier.weight(1f), enabled = elevation != null && distance.isSuccess)
            }
            SegmentedPicker(LengthUnit.entries, unit, { it.label }, { unit = it })
            if (base != null) PortfolioCard(Modifier.fillMaxWidth()) {
                distance.fold(
                    { d -> Text("Distance: ${MeasureMath.format(d, unit)}", style = MaterialTheme.typography.titleMedium) },
                    { e -> InfoBanner(e.message ?: "Aim at the base again", tone = BannerTone.Error) },
                )
                height?.fold(
                    { v -> Text("Height: ${MeasureMath.format(v, unit)}", style = MaterialTheme.typography.titleMedium, color = Portfolio.colors.primary) },
                    { e -> InfoBanner(e.message ?: "Aim at the top again", tone = BannerTone.Error) },
                )
            }
            Text("Works on level ground. Accuracy depends on holding the phone at the height you entered; expect within about 5–10% at a few metres.", style = MaterialTheme.typography.labelSmall, color = Portfolio.colors.textSecondary)
        }
    }
}
