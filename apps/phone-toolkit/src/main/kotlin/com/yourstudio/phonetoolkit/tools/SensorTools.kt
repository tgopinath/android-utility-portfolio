package com.yourstudio.phonetoolkit.tools

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.getSystemService
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yourstudio.phonetoolkit.data.Calibration
import com.yourstudio.phonetoolkit.data.CalibrationStore
import com.yourstudio.phonetoolkit.data.PhoneDatabase
import com.yourstudio.phonetoolkit.data.SoundSessionEntity
import com.yourstudio.phonetoolkit.domain.CompassMath
import com.yourstudio.phonetoolkit.domain.Durations
import com.yourstudio.phonetoolkit.domain.LevelMath
import com.yourstudio.phonetoolkit.domain.SoundMath
import com.yourstudio.phonetoolkit.domain.VibrationPattern
import com.yourstudio.phonetoolkit.domain.VibrationPatterns
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.SwitchRow
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.sqrt

// ================================================================ sensor plumbing

/** Latest values of a sensor while the composable is on screen; null when the sensor is missing. */
@Composable
internal fun rememberSensorValues(type: Int, rate: Int = SensorManager.SENSOR_DELAY_GAME, onAccuracy: (Int) -> Unit = {}): FloatArray? {
    val context = LocalContext.current
    val manager = remember { context.getSystemService<SensorManager>() }
    val sensor = remember(type) { manager?.getDefaultSensor(type) }
    var values by remember { mutableStateOf<FloatArray?>(null) }
    DisposableEffect(sensor) {
        if (sensor == null || manager == null) return@DisposableEffect onDispose {}
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { values = e.values.copyOf() }
            override fun onAccuracyChanged(s: Sensor, accuracy: Int) = onAccuracy(accuracy)
        }
        manager.registerListener(listener, sensor, rate)
        onDispose { manager.unregisterListener(listener) }
    }
    return values
}

internal fun hasSensor(context: Context, type: Int) = context.getSystemService<SensorManager>()?.getDefaultSensor(type) != null

/** Gravity vector: the gravity sensor if present, otherwise an accelerometer low-passed inside the listener. */
@Composable
internal fun rememberGravity(): FloatArray? {
    val context = LocalContext.current
    val manager = remember { context.getSystemService<SensorManager>() }
    var values by remember { mutableStateOf<FloatArray?>(null) }
    DisposableEffect(manager) {
        val m = manager ?: return@DisposableEffect onDispose {}
        val gravity = m.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val sensor = gravity ?: m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return@DisposableEffect onDispose {}
        var filtered: FloatArray? = null
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val f = filtered
                filtered = if (gravity != null || f == null) e.values.copyOf() else FloatArray(3) { f[it] * 0.85f + e.values[it] * 0.15f }
                values = filtered
            }
            override fun onAccuracyChanged(s: Sensor, accuracy: Int) {}
        }
        m.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { m.unregisterListener(listener) }
    }
    return values
}

/** Compass state worked out in the sensor callbacks, so the screen only redraws when a reading arrives. */
internal data class CompassReading(val heading: Float, val accuracy: Int, val microTesla: Double?, val tilted: Boolean)

@Composable
internal fun rememberCompass(): CompassReading? {
    val context = LocalContext.current
    val manager = remember { context.getSystemService<SensorManager>() }
    var reading by remember { mutableStateOf<CompassReading?>(null) }
    DisposableEffect(manager) {
        val m = manager ?: return@DisposableEffect onDispose {}
        val rotationSensor = m.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val magSensor = m.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        val accSensor = m.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var rotation: FloatArray? = null; var magnetic: FloatArray? = null; var gravity: FloatArray? = null
        var heading = Float.NaN
        var accuracy = SensorManager.SENSOR_STATUS_ACCURACY_HIGH
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                when (e.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> rotation = e.values.copyOf()
                    Sensor.TYPE_MAGNETIC_FIELD -> magnetic = e.values.copyOf()
                    else -> gravity = gravity?.let { g -> FloatArray(3) { g[it] * 0.85f + e.values[it] * 0.15f } } ?: e.values.copyOf()
                }
                val matrix = FloatArray(9)
                val ok = rotation?.let { SensorManager.getRotationMatrixFromVector(matrix, it); true }
                    ?: (gravity != null && magnetic != null && SensorManager.getRotationMatrix(matrix, null, gravity, magnetic))
                if (!ok) return
                val o = FloatArray(3); SensorManager.getOrientation(matrix, o)
                val raw = CompassMath.normalize(Math.toDegrees(o[0].toDouble()))
                heading = if (heading.isNaN()) raw.toFloat() else CompassMath.smooth(heading.toDouble(), raw).toFloat()
                val strength = magnetic?.let { sqrt(it[0] * it[0] + it[1] * it[1] + it[2] * it[2].toDouble()) }
                val tilted = gravity?.let { LevelMath.inclination(it[0].toDouble(), it[1].toDouble(), it[2].toDouble()) > 35 } ?: false
                reading = CompassReading(heading, accuracy, strength, tilted)
            }
            override fun onAccuracyChanged(s: Sensor, a: Int) { if (s.type == Sensor.TYPE_MAGNETIC_FIELD) accuracy = a }
        }
        listOfNotNull(rotationSensor, magSensor, accSensor).forEach { m.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        onDispose { m.unregisterListener(listener) }
    }
    return reading
}

// ================================================================ 69. level

@HiltViewModel
class CalibrationViewModel @Inject constructor(private val store: CalibrationStore) : ViewModel() {
    val calibration = store.calibration.stateIn(viewModelScope, SharingStarted.Eagerly, Calibration())
    fun setFlat(x: Double, y: Double) = viewModelScope.launch { store.setLevelFlat(x, y) }
    fun setEdge(a: Double) = viewModelScope.launch { store.setLevelEdge(a) }
    fun resetLevel() = viewModelScope.launch { store.resetLevel() }
    fun setSoundOffset(v: Double) = viewModelScope.launch { store.setSoundOffset(v) }
    fun setRulerFactor(v: Double) = viewModelScope.launch { store.setRulerFactor(v) }
}

@Composable
fun LevelScreen(host: ToolHost, vm: CalibrationViewModel = hiltViewModel()) {
    val context = LocalContext.current
    SensorScreenMode()
    val haptics = LocalHapticFeedback.current
    val cal by vm.calibration.collectAsStateWithLifecycle()
    var edge by rememberSaveable { mutableStateOf(false) }
    val g = rememberGravity()
    var wasLevel by remember { mutableStateOf(false) }

    ToolBody("A spirit level. Lay the phone flat on a surface, or stand it on its edge against a wall or frame.") {
        if (!hasSensor(context, Sensor.TYPE_ACCELEROMETER)) { EmptyState("No motion sensor", "This device has no accelerometer, so the level can't work."); return@ToolBody }
        SegmentedPicker(listOf(false, true), edge, { if (it) "On edge" else "Flat" }, { edge = it })
        if (g == null) { Text("Waiting for the sensor…", color = Portfolio.colors.textSecondary); return@ToolBody }
        val gx = g[0].toDouble(); val gy = g[1].toDouble(); val gz = g[2].toDouble()
        val success = Portfolio.colors.success
        val primary = Portfolio.colors.primary
        val track = Portfolio.colors.surfaceMuted
        val border = Portfolio.colors.border
        if (!edge) {
            val raw = LevelMath.flat(gx, gy, gz)
            val x = raw.x - cal.levelFlatX; val y = raw.y - cal.levelFlatY
            val level = LevelMath.isLevel(x) && LevelMath.isLevel(y)
            LaunchedEffect(level) { if (level && !wasLevel) haptics.performHapticFeedback(HapticFeedbackType.LongPress); wasLevel = level }
            PortfolioCard {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = if (level) "Level" else "Tilted %.1f degrees left-right, %.1f degrees front-back".format(x, y) }) {
                    val r = size.minDimension / 2
                    val c = center
                    drawCircle(track, r)
                    drawCircle(border, r * 0.15f, c, style = Stroke(2.dp.toPx()))
                    drawLine(border, Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1.dp.toPx())
                    drawLine(border, Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1.dp.toPx())
                    // Bubble moves away from the low side, like a real level; 10° reaches the rim.
                    val bx = (-x / 10.0).coerceIn(-1.0, 1.0).toFloat() * (r - r * 0.12f)
                    val by = (y / 10.0).coerceIn(-1.0, 1.0).toFloat() * (r - r * 0.12f)
                    drawCircle(if (level) success else primary, r * 0.12f, Offset(c.x + bx, c.y + by))
                }
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.SpaceEvenly) {
                    AngleReadout("Left–right", x)
                    AngleReadout("Front–back", y)
                }
                if (level) Text("Level", color = Portfolio.colors.successText, style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.CenterHorizontally))
                Text("Tilt from flat: %.1f°".format(LevelMath.inclination(gx, gy, gz)), color = Portfolio.colors.textSecondary, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Set as level", { vm.setFlat(raw.x, raw.y); host.toast("Calibrated") }, Modifier.weight(1f))
                SecondaryButton("Reset", vm::resetLevel, Modifier.weight(1f))
            }
        } else {
            val angle = LevelMath.edgeAngle(gx, gy) - cal.levelEdge
            val off = LevelMath.offLevel(angle)
            val level = LevelMath.isLevel(off)
            LaunchedEffect(level) { if (level && !wasLevel) haptics.performHapticFeedback(HapticFeedbackType.LongPress); wasLevel = level }
            PortfolioCard {
                Canvas(Modifier.fillMaxWidth().height(220.dp).semantics { contentDescription = if (level) "Level" else "%.1f degrees off level".format(off) }) {
                    val c = center
                    rotate(-off.toFloat(), c) {
                        drawLine(if (level) success else primary, Offset(c.x - size.width * 0.4f, c.y), Offset(c.x + size.width * 0.4f, c.y), 6.dp.toPx())
                    }
                    drawLine(border, Offset(c.x - size.width * 0.45f, c.y), Offset(c.x + size.width * 0.45f, c.y), 1.dp.toPx())
                }
                Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("%.1f°".format(abs(off)), style = MaterialTheme.typography.displaySmall.merge(NumericStyle), fontWeight = FontWeight.SemiBold, color = if (level) Portfolio.colors.successText else Portfolio.colors.textPrimary)
                    Text(if (level) "Level" else "off level", color = Portfolio.colors.textSecondary)
                    Text("Angle: %.1f°".format(CompassMath.normalize(angle)), style = MaterialTheme.typography.bodyMedium.merge(NumericStyle), color = Portfolio.colors.textSecondary)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Set as level", { vm.setEdge(LevelMath.offLevel(LevelMath.edgeAngle(gx, gy))); host.toast("Calibrated") }, Modifier.weight(1f))
                SecondaryButton("Reset", vm::resetLevel, Modifier.weight(1f))
            }
        }
        Text(
            "To calibrate, place the phone on a surface you know is level and tap “Set as level”. For best accuracy, flip it 180° and check the reading matches.",
            style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary,
        )
    }
}

@Composable
private fun AngleReadout(label: String, value: Double) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.textSecondary)
        Text("%.1f°".format(value), style = MaterialTheme.typography.headlineSmall.merge(NumericStyle))
    }
}

// ================================================================ 70. compass

@Composable
fun CompassScreen(host: ToolHost) {
    val context = LocalContext.current
    SensorScreenMode()
    val hasMag = remember { hasSensor(context, Sensor.TYPE_MAGNETIC_FIELD) }
    val reading = rememberCompass()

    ToolBody("Magnetic compass. Hold the phone flat, away from magnets, speakers and metal.") {
        if (!hasMag) { EmptyState("No compass sensor", "This device doesn't have a magnetometer, so it can't show direction."); return@ToolBody }
        val heading = reading?.heading ?: Float.NaN
        val accuracy = reading?.accuracy ?: SensorManager.SENSOR_STATUS_ACCURACY_HIGH
        val strength = reading?.microTesla
        val tilted = reading?.tilted ?: false
        val measurer = rememberTextMeasurer()
        val text = Portfolio.colors.textPrimary
        val accent = Portfolio.colors.errorText
        val ring = Portfolio.colors.surfaceMuted
        val primary = Portfolio.colors.primary
        PortfolioCard {
            if (heading.isNaN()) Text("Waiting for the sensor…", color = Portfolio.colors.textSecondary)
            else {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).padding(8.dp)) {
                    val r = size.minDimension / 2; val c = center
                    drawCircle(ring, r)
                    rotate(-heading, c) {
                        for (d in 0 until 360 step 10) {
                            val major = d % 30 == 0
                            rotate(d.toFloat(), c) { drawLine(text, Offset(c.x, c.y - r), Offset(c.x, c.y - r + (if (major) 14.dp else 7.dp).toPx()), (if (major) 2.dp else 1.dp).toPx()) }
                        }
                        listOf("N" to 0f, "E" to 90f, "S" to 180f, "W" to 270f).forEach { (l, a) ->
                            rotate(a, c) {
                                val m = measurer.measure(l, TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = if (l == "N") accent else text))
                                drawText(m, topLeft = Offset(c.x - m.size.width / 2, c.y - r + 20.dp.toPx()))
                            }
                        }
                    }
                    // Fixed pointer showing where the top of the phone points.
                    val p = Path().apply { moveTo(c.x, c.y - r * 0.62f); lineTo(c.x - 12.dp.toPx(), c.y - r * 0.38f); lineTo(c.x + 12.dp.toPx(), c.y - r * 0.38f); close() }
                    drawPath(p, primary)
                    drawCircle(primary, 5.dp.toPx(), c)
                }
                Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${heading.toInt()}° ${CompassMath.cardinal(heading.toDouble())}", style = MaterialTheme.typography.displaySmall.merge(NumericStyle), fontWeight = FontWeight.SemiBold)
                    Text("Magnetic heading", color = Portfolio.colors.textSecondary)
                }
            }
        }
        if (tilted) InfoBanner("Hold the phone flat for an accurate heading.", tone = BannerTone.Info)
        val poor = accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW
        val interference = strength?.let { CompassMath.interference(it) } ?: false
        if (poor || interference) InfoBanner(
            if (interference) "Strong magnetic interference (%.0f µT). Move away from magnets, speakers, laptops and metal.".format(strength) else "The compass needs calibrating.",
            tone = BannerTone.Warning,
        )
        InfoCard("Readings", listOfNotNull(
            strength?.let { "Field strength" to "%.0f µT".format(it) },
            "Sensor accuracy" to when (accuracy) {
                SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "High"; SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "Medium"
                SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "Low"; else -> "Unreliable"
            },
        ))
        PortfolioCard {
            Text("How to calibrate", style = MaterialTheme.typography.titleMedium)
            Text(
                "1. Move away from metal and electronics.\n2. Hold the phone and slowly draw a figure 8 in the air, 3–4 times, tilting it as you go.\n3. Check that accuracy shows “High”.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text("This shows magnetic north, which differs from true (map) north by a few degrees depending on where you are.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
        }
    }
}

// ================================================================ 71. sound meter

data class SoundUi(
    val running: Boolean = false,
    val current: Double? = null,
    val min: Double? = null,
    val max: Double? = null,
    val average: Double? = null,
    val recent: List<Double> = emptyList(),
    val startedAt: Long = 0,
    val error: String? = null,
)

@HiltViewModel
class SoundViewModel @Inject constructor(
    private val db: PhoneDatabase,
    private val calibration: CalibrationStore,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val sessions = db.dao().soundSessions().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val offset = calibration.calibration.stateIn(viewModelScope, SharingStarted.Eagerly, Calibration())
    private val _ui = MutableStateFlow(SoundUi())
    val ui = _ui.asStateFlow()
    private var job: Job? = null
    private val readings = ArrayList<Double>()

    @SuppressLint("MissingPermission") // only called after RECORD_AUDIO is granted
    fun start() {
        if (job?.isActive == true) return
        readings.clear()
        _ui.value = SoundUi(running = true, startedAt = System.currentTimeMillis())
        job = viewModelScope.launch(Dispatchers.Default) {
            val rate = 44_100
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (minBuf <= 0) { fail("This device's microphone can't be read."); return@launch }
            // Unprocessed audio (no noise suppression or auto gain) gives the most honest level where the phone supports it.
            val am = context.getSystemService<AudioManager>()
            val source = if (am?.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true") MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.VOICE_RECOGNITION
            val rec = runCatching { AudioRecord(source, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, rate / 5 * 2)) }.getOrNull()
            if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) { rec?.release(); fail("The microphone is busy or unavailable. Close other apps using it and try again."); return@launch }
            val buf = ShortArray(rate / 10) // 100 ms
            try {
                rec.startRecording()
                while (isActive) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n <= 0) continue
                    val db = SoundMath.approxDb(SoundMath.dbfs(buf, n), offset.value.soundOffset)
                    readings += db
                    val s = _ui.value
                    _ui.value = s.copy(
                        current = db, min = minOf(s.min ?: db, db), max = maxOf(s.max ?: db, db),
                        average = SoundMath.energyAverage(readings.takeLast(6000)), recent = (s.recent + db).takeLast(100),
                    )
                }
            } finally { runCatching { rec.stop() }; rec.release() }
        }
    }

    private fun fail(msg: String) { _ui.value = SoundUi(error = msg) }

    /** Stops measuring; sessions of 5 s or more are saved to history. */
    fun stop(save: Boolean = true) {
        val wasRunning = job?.isActive == true
        job?.cancel(); job = null
        val s = _ui.value
        _ui.value = s.copy(running = false)
        val duration = System.currentTimeMillis() - s.startedAt
        if (save && wasRunning && duration >= 5_000 && s.max != null) viewModelScope.launch {
            db.dao().insertSound(SoundSessionEntity(at = s.startedAt, durationMs = duration, averageDb = s.average ?: 0.0, maxDb = s.max, minDb = s.min ?: 0.0))
        }
    }

    fun delete(id: Long) = viewModelScope.launch { db.dao().deleteSound(id) }
    fun setOffset(v: Double) = viewModelScope.launch { calibration.setSoundOffset(v) }
    override fun onCleared() { job?.cancel() }
}

@Composable
fun SoundMeterScreen(host: ToolHost, vm: SoundViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val cal by vm.offset.collectAsStateWithLifecycle()
    val mic = rememberPermissions(Manifest.permission.RECORD_AUDIO) { if (it) vm.start() }
    var showCal by rememberSaveable { mutableStateOf(false) }
    SensorScreenMode()
    OnStop { vm.stop() }
    DisposableEffect(Unit) { onDispose { vm.stop() } }

    ToolBody("Approximate loudness from your phone's microphone. Sound is measured live — nothing is recorded or saved.") {
        if (!mic.granted) {
            PermissionCard("Allow the microphone", "The sound meter needs the microphone to measure loudness. Audio is analysed as it arrives and is never stored or sent anywhere.", mic)
        } else {
            PortfolioCard {
                Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(ui.current?.let { "%.0f".format(it) } ?: "—", style = MaterialTheme.typography.displayLarge.merge(NumericStyle), fontWeight = FontWeight.SemiBold)
                    Text("dB (approx.)", color = Portfolio.colors.textSecondary)
                    ui.current?.let { Text(SoundMath.describe(it), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)) }
                }
                LevelGraph(ui.recent)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    AngleLike("Min", ui.min); AngleLike("Average", ui.average); AngleLike("Max", ui.max)
                }
            }
            ui.error?.let { InfoBanner(it, tone = BannerTone.Error) }
            if (ui.running) SecondaryButton("Stop", { vm.stop() }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Stop)
            else PrimaryButton(if (ui.max != null) "Measure again" else "Start measuring", vm::start, icon = Icons.Outlined.Mic)
        }
        InfoBanner(
            "Readings are approximate and depend on the phone's microphone. They are not a calibrated sound-level meter and shouldn't be used for legal or safety decisions.",
            tone = BannerTone.Info,
        )
        TertiaryButton(if (showCal) "Hide calibration" else "Adjust calibration", { showCal = !showCal })
        if (showCal) PortfolioCard {
            Text("Calibration offset: %.0f dB".format(cal.soundOffset), style = MaterialTheme.typography.titleSmall)
            Text("If you have a real sound-level meter, measure the same steady sound with both and adjust until they match.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            Slider(cal.soundOffset.toFloat(), { vm.setOffset(Math.round(it).toDouble()) }, valueRange = 60f..120f, steps = 59)
            TertiaryButton("Reset to default", { vm.setOffset(SoundMath.DEFAULT_OFFSET) })
        }
        SectionTitle("History")
        if (sessions.isEmpty()) Text("Measurements of 5 seconds or longer are saved here.", color = Portfolio.colors.textSecondary)
        else PortfolioCard {
            sessions.forEachIndexed { i, s ->
                if (i > 0) HorizontalDivider(color = Portfolio.colors.border)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                        Text("Avg %.0f dB · max %.0f dB".format(s.averageDb, s.maxDb), style = MaterialTheme.typography.bodyLarge.merge(NumericStyle))
                        Text("${whenText(s.at)} · ${Durations.short(s.durationMs)}", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                    }
                    IconButton({ vm.delete(s.id) }) { Icon(Icons.Outlined.DeleteOutline, "Delete this measurement") }
                }
            }
        }
    }
}

@Composable
private fun AngleLike(label: String, v: Double?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.textSecondary)
        Text(v?.let { "%.0f dB".format(it) } ?: "—", style = MaterialTheme.typography.titleMedium.merge(NumericStyle))
    }
}

/** Last 10 seconds of readings as a line, 30–110 dB. */
@Composable
private fun LevelGraph(values: List<Double>) {
    val line = Portfolio.colors.primary; val grid = Portfolio.colors.border
    Canvas(Modifier.fillMaxWidth().height(90.dp).semantics { contentDescription = "Loudness over the last 10 seconds" }) {
        listOf(0.25f, 0.5f, 0.75f).forEach { f -> drawLine(grid, Offset(0f, size.height * f), Offset(size.width, size.height * f), 1f) }
        if (values.size < 2) return@Canvas
        val step = size.width / 99f
        val start = 100 - values.size
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = (start + i) * step
            val y = size.height * (1f - ((v - 30) / 80).toFloat().coerceIn(0f, 1f))
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, line, style = Stroke(2.dp.toPx()))
    }
}

// ================================================================ 72. vibration tester

internal class VibratorAccess(context: Context) {
    val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) context.getSystemService<VibratorManager>()?.defaultVibrator
    else @Suppress("DEPRECATION") context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    val present get() = vibrator?.hasVibrator() == true
    val amplitude get() = vibrator?.hasAmplitudeControl() == true

    fun play(p: VibrationPattern, intensity: Float, repeat: Boolean) {
        val v = vibrator ?: return
        val repeatAt = if (repeat) (if (p.timings.size > 1) 1 else 0) else -1
        val effect = if (amplitude) VibrationEffect.createWaveform(p.timings, VibrationPatterns.amplitudes(p, intensity), repeatAt)
        else VibrationEffect.createWaveform(p.timings, repeatAt)
        v.vibrate(effect)
    }

    fun predefined(id: Int) { if (Build.VERSION.SDK_INT >= 29) vibrator?.vibrate(VibrationEffect.createPredefined(id)) }

    /** Support for click, double click, heavy click and tick, in that order (null = the phone doesn't say). */
    fun effectSupport(): List<Boolean?> {
        val v = vibrator
        if (Build.VERSION.SDK_INT < 30 || v == null) return List(4) { null }
        return v.areEffectsSupported(VibrationEffect.EFFECT_CLICK, VibrationEffect.EFFECT_DOUBLE_CLICK, VibrationEffect.EFFECT_HEAVY_CLICK, VibrationEffect.EFFECT_TICK).map {
            when (it) { Vibrator.VIBRATION_EFFECT_SUPPORT_YES -> true; Vibrator.VIBRATION_EFFECT_SUPPORT_NO -> false; else -> null }
        }
    }

    fun stop() = vibrator?.cancel()
}

@Composable
fun VibrationScreen(host: ToolHost) {
    val context = LocalContext.current
    val vib = remember { VibratorAccess(context) }
    var pattern by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.Saver<VibrationPattern, String>({ it.name }, { n -> VibrationPatterns.all.first { it.name == n } })) { mutableStateOf(VibrationPatterns.Continuous) }
    var intensity by rememberSaveable { mutableFloatStateOf(1f) }
    var repeat by rememberSaveable { mutableStateOf(true) }
    var playing by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { vib.stop() } }
    OnStop { vib.stop(); playing = false }
    // A non-repeating pattern ends on its own; reflect that in the button.
    LaunchedEffect(playing, repeat, pattern) { if (playing && !repeat) { kotlinx.coroutines.delay(pattern.totalMs + 100); playing = false } }

    ToolBody("Check that your phone's vibration motor works and try different patterns.") {
        if (!vib.present) { EmptyState("No vibration motor", "This device reports that it can't vibrate."); return@ToolBody }
        InfoCard("This phone", listOf(
            "Vibration motor" to "Yes",
            "Strength control" to if (vib.amplitude) "Yes" else "No (on/off only)",
        ))
        SectionTitle("Pattern")
        ChipPicker(VibrationPatterns.all, pattern, { it.name }, { pattern = it; if (playing) vib.play(it, intensity, repeat) })
        if (vib.amplitude) {
            Text("Strength: ${(intensity * 100).toInt()}%", style = MaterialTheme.typography.titleSmall)
            Slider(intensity, { intensity = it }, onValueChangeFinished = { if (playing) vib.play(pattern, intensity, repeat) }, valueRange = 0.1f..1f)
        }
        SwitchRow("Repeat until stopped", repeat, { repeat = it; if (playing) vib.play(pattern, intensity, it) })
        if (playing) SecondaryButton("Stop", { vib.stop(); playing = false }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Stop)
        else PrimaryButton("Start", { vib.play(pattern, intensity, repeat); playing = true }, icon = Icons.Outlined.PlayArrow)

        if (Build.VERSION.SDK_INT >= 29) {
            SectionTitle("Built-in effects")
            val effects = listOf("Click" to VibrationEffect.EFFECT_CLICK, "Double click" to VibrationEffect.EFFECT_DOUBLE_CLICK, "Heavy click" to VibrationEffect.EFFECT_HEAVY_CLICK, "Tick" to VibrationEffect.EFFECT_TICK)
            val support = remember { vib.effectSupport() }
            PortfolioCard {
                effects.forEachIndexed { i, (name, id) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.bodyLarge)
                            Text(when (support[i]) { true -> "Supported"; false -> "Not supported — a fallback is used"; null -> "Support unknown" }, style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                        }
                        IconButton({ vib.predefined(id) }) { Icon(Icons.Outlined.Vibration, "Play $name") }
                    }
                }
            }
        }
        Text("If nothing happens, check that vibration and touch feedback aren't switched off in Settings › Sound & vibration, and that battery saver isn't limiting it.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
    }
}
