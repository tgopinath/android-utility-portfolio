package com.yourstudio.phonetoolkit.tools

import android.hardware.Sensor
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yourstudio.phonetoolkit.domain.MetalMath
import com.yourstudio.phonetoolkit.domain.ProtractorMath
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SwitchRow
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

// ================================================================ metal detector

@Composable
fun MetalDetectorScreen(host: ToolHost) {
    val context = LocalContext.current
    SensorScreenMode()
    val hasMag = remember { hasSensor(context, Sensor.TYPE_MAGNETIC_FIELD) }
    val v = rememberSensorValues(Sensor.TYPE_MAGNETIC_FIELD, SensorManager.SENSOR_DELAY_GAME)
    var baseline by rememberSaveable { mutableDoubleStateOf(Double.NaN) }
    var threshold by rememberSaveable { mutableFloatStateOf(15f) }
    var sound by rememberSaveable { mutableStateOf(true) }
    var peak by rememberSaveable { mutableDoubleStateOf(0.0) }

    ToolBody("Finds iron, steel and magnets using the phone's magnetic sensor. Move the top of the phone slowly over the spot.") {
        if (!hasMag) { EmptyState("No magnetic sensor", "This device doesn't have a magnetometer, so it can't detect metal."); return@ToolBody }
        val strength = v?.let { MetalMath.magnitude(it[0], it[1], it[2]) }
        if (strength != null && baseline.isNaN()) baseline = strength
        val delta = if (strength != null && !baseline.isNaN()) MetalMath.delta(strength, baseline) else 0.0
        if (delta > peak) peak = delta
        val found = MetalMath.detected(delta, threshold.toDouble())

        // Threshold beep: faster as the change grows. Released when the tool closes.
        val tone = remember { runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 70) }.getOrNull() }
        DisposableEffect(Unit) { onDispose { tone?.release() } }
        val latestDelta by rememberUpdatedState(delta)
        LaunchedEffect(sound, threshold) {
            while (sound) {
                val wait = MetalMath.beepIntervalMs(latestDelta, threshold.toDouble())
                if (wait == Long.MAX_VALUE) { delay(150); continue }
                tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 80)
                delay(wait)
            }
        }

        PortfolioCard {
            if (strength == null) Text("Waiting for the sensor…", color = Portfolio.colors.textSecondary)
            else Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("%.0f µT".format(strength), style = MaterialTheme.typography.displaySmall.merge(NumericStyle), fontWeight = FontWeight.SemiBold)
                Text("Field strength", color = Portfolio.colors.textSecondary)
                Text(if (found) "Metal or magnet nearby (+%.0f µT)".format(delta) else "Nothing detected (+%.0f µT)".format(delta),
                    style = MaterialTheme.typography.titleMedium, color = if (found) Portfolio.colors.errorText else Portfolio.colors.textPrimary)
            }
            LinearProgressIndicator(progress = { MetalMath.meter(delta, threshold.toDouble()) }, modifier = Modifier.fillMaxWidth().height(14.dp),
                color = if (found) Portfolio.colors.errorText else Portfolio.colors.primary, trackColor = Portfolio.colors.surfaceMuted)
        }
        PortfolioCard {
            Text("Alert when the field changes by %.0f µT".format(threshold), style = MaterialTheme.typography.titleSmall)
            Slider(threshold, { threshold = it }, valueRange = 5f..60f, steps = 10, modifier = Modifier.semantics { contentDescription = "Alert threshold" })
            SwitchRow("Beep", sound, { sound = it }, supporting = "Beeps faster as the reading rises")
            SecondaryButton("Set to zero here", { baseline = strength ?: Double.NaN; peak = 0.0 }, Modifier.fillMaxWidth())
            Text("Highest change this session: %.0f µT".format(peak), style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
        }
        InfoBanner("Phones only sense magnetic metals. Gold, silver, copper and aluminium won't show up. Keep the phone away from speakers, cases with magnets and laptops when you set it to zero.", tone = BannerTone.Info)
        InfoBanner("Don't use this to find wires in walls. It isn't a safety tool.", tone = BannerTone.Warning)
    }
}

// ================================================================ protractor

/** On-screen protractor: drag the two arms to match an object laid on the screen, or to read off an angle. */
@Composable
fun ProtractorScreen(host: ToolHost) {
    var armA by rememberSaveable { mutableDoubleStateOf(30.0) }
    var armB by rememberSaveable { mutableDoubleStateOf(120.0) }
    val angle = ProtractorMath.between(armA, armB)
    val ink = Portfolio.colors.textPrimary
    val faint = Portfolio.colors.border
    val a = Portfolio.colors.primary
    val b = Portfolio.colors.warning
    ToolBody("Lay a small object on the screen, or line the phone's edge up with something, then drag the two arms. For tilt angles use Level Meter.") {
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("%.1f°".format(angle), style = MaterialTheme.typography.displaySmall.merge(NumericStyle), fontWeight = FontWeight.SemiBold)
            Text("Arms at %.0f° and %.0f° · other side %.1f°".format(armA, armB, 360 - angle), color = Portfolio.colors.textSecondary)
        }
        PortfolioCard {
            Canvas(Modifier.fillMaxWidth().aspectRatio(2f)
                .semantics { contentDescription = "Protractor. Angle between arms %.0f degrees".format(angle) }
                .pointerInput(Unit) {
                    var dragging = 0
                    detectDragGestures(
                        onDragStart = { p ->
                            val c = Offset(size.width / 2f, size.height.toFloat())
                            val t = ProtractorMath.angleOf(c.x, c.y, p.x, p.y)
                            dragging = if (kotlin.math.abs(t - armA) <= kotlin.math.abs(t - armB)) 1 else 2
                        },
                        onDrag = { change, _ ->
                            val c = Offset(size.width / 2f, size.height.toFloat())
                            val t = ProtractorMath.angleOf(c.x, c.y, change.position.x, change.position.y)
                            if (dragging == 1) armA = t else armB = t
                        },
                    )
                }) {
                val c = Offset(size.width / 2f, size.height)
                val r = minOf(size.width / 2f, size.height) - 4.dp.toPx()
                drawArc(faint, 180f, 180f, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(2.dp.toPx()))
                for (d in 0..180) {
                    val len = when { d % 10 == 0 -> 16.dp.toPx(); d % 5 == 0 -> 10.dp.toPx(); else -> 5.dp.toPx() }
                    val rad = Math.toRadians(d.toDouble())
                    val o = Offset(c.x + (r * cos(rad)).toFloat(), c.y - (r * sin(rad)).toFloat())
                    val i = Offset(c.x + ((r - len) * cos(rad)).toFloat(), c.y - ((r - len) * sin(rad)).toFloat())
                    drawLine(ink, i, o, if (d % 10 == 0) 2f else 1f)
                }
                drawLine(faint, Offset(0f, c.y), Offset(size.width, c.y), 2f)
                listOf(armA to a, armB to b).forEach { (deg, col) ->
                    val rad = Math.toRadians(deg)
                    drawLine(col, c, Offset(c.x + (r * cos(rad)).toFloat(), c.y - (r * sin(rad)).toFloat()), 4.dp.toPx())
                }
                drawCircle(ink, 5.dp.toPx(), c)
            }
        }
        SecondaryButton("Reset arms", { armA = 0.0; armB = 90.0 }, Modifier.fillMaxWidth())
    }
}
