package com.yourstudio.phonetoolkit.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yourstudio.phonetoolkit.data.Calibration
import com.yourstudio.phonetoolkit.data.CalibrationStore
import com.yourstudio.phonetoolkit.data.PhoneDatabase
import com.yourstudio.phonetoolkit.data.RulerMeasurementEntity
import com.yourstudio.phonetoolkit.domain.RulerMath
import com.yourstudio.phonetoolkit.domain.RulerUnit
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.BottomSheet
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt

@HiltViewModel
class RulerViewModel @Inject constructor(private val db: PhoneDatabase, private val store: CalibrationStore) : ViewModel() {
    val calibration: StateFlow<Calibration?> = store.calibration.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val history = db.dao().measurements().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun setFactor(f: Double) = viewModelScope.launch { store.setRulerFactor(f) }
    fun save(mm: Double) = viewModelScope.launch { db.dao().insertMeasurement(RulerMeasurementEntity(mm = mm, at = System.currentTimeMillis())) }
    fun delete(id: Long) = viewModelScope.launch { db.dao().deleteMeasurement(id) }
}

@Composable
fun RulerScreen(host: ToolHost, vm: RulerViewModel = hiltViewModel()) {
    SensorScreenMode(keepOn = false)
    val cal by vm.calibration.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val ydpi = androidx.compose.ui.platform.LocalResources.current.displayMetrics.ydpi
    var unit by rememberSaveable { mutableStateOf(RulerUnit.Cm) }
    var calibrating by rememberSaveable { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    val c = cal ?: return
    val pxPerMm = RulerMath.pxPerMm(ydpi, c.rulerFactor)

    if (calibrating) { Calibrate(ydpi, c.rulerFactor, onDone = { vm.setFactor(it); calibrating = false; host.toast("Ruler calibrated") }, onCancel = { calibrating = false }); return }

    var top by rememberSaveable { mutableFloatStateOf(0f) }
    var bottom by rememberSaveable { mutableFloatStateOf(-1f) }
    val mm = RulerMath.mm(abs(bottom - top).toDouble(), pxPerMm)

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!c.rulerCalibrated) InfoBanner("Not calibrated yet — readings use the size the screen reports, which is often a little off.", tone = BannerTone.Warning)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SegmentedPicker(RulerUnit.entries, unit, { it.label }, { unit = it }) }
                IconButton({ showHistory = true }) { Icon(Icons.Outlined.History, "Measurement history") }
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val density = LocalDensity.current
            val heightPx = with(density) { maxHeight.toPx() }
            if (bottom < 0) bottom = (heightPx * 0.6f)
            RulerCanvas(pxPerMm, unit, Modifier.fillMaxSize())
            Handle(top, heightPx, "Top marker") { top = it }
            Handle(bottom, heightPx, "Bottom marker") { bottom = it }
            Column(
                Modifier.align(Alignment.CenterEnd).padding(end = 16.dp).background(Portfolio.colors.surface, RoundedCornerShape(16.dp)).padding(16.dp)
                    .semantics(mergeDescendants = true) { contentDescription = "Measured ${RulerMath.format(mm, unit)}" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(RulerMath.format(mm, unit), style = MaterialTheme.typography.headlineMedium.merge(NumericStyle), fontWeight = FontWeight.SemiBold)
                Text(if (unit == RulerUnit.Cm) "%.0f mm".format(mm) else "%.1f mm".format(mm), color = Portfolio.colors.textSecondary)
                TertiaryButton("Save", { vm.save(mm); host.toast("Saved") })
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Drag the two markers. Measures only things placed flat on the screen.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            SecondaryButton(if (c.rulerCalibrated) "Recalibrate" else "Calibrate with a card", { calibrating = true }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Straighten)
        }
    }

    if (showHistory) BottomSheet({ showHistory = false }, "Saved measurements") {
        if (history.isEmpty()) Text("Saved measurements appear here.", color = Portfolio.colors.textSecondary, modifier = Modifier.padding(16.dp))
        history.forEachIndexed { i, m ->
            if (i > 0) HorizontalDivider(color = Portfolio.colors.border)
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${RulerMath.format(m.mm, RulerUnit.Cm)} · ${RulerMath.format(m.mm, RulerUnit.Inch)}", style = MaterialTheme.typography.bodyLarge.merge(NumericStyle))
                    Text(whenText(m.at), style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                }
                IconButton({ vm.delete(m.id) }) { Icon(Icons.Outlined.DeleteOutline, "Delete this measurement") }
            }
        }
    }
}

/** A horizontal marker line with a 48 dp touch strip, dragged vertically. */
@Composable
private fun Handle(y: Float, maxY: Float, label: String, onMove: (Float) -> Unit) {
    val density = LocalDensity.current
    val strip = with(density) { 48.dp.toPx() }
    val line = Portfolio.colors.errorText
    var current by remember { mutableFloatStateOf(y) }
    current = y
    Box(
        Modifier.fillMaxWidth().height(48.dp).offset { IntOffset(0, (y - strip / 2).roundToInt()) }
            .draggable(rememberDraggableState { d -> current = (current + d).coerceIn(0f, maxY); onMove(current) }, Orientation.Vertical)
            .semantics { contentDescription = "$label, drag up or down" },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawLine(line, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx())
            drawCircle(line, 8.dp.toPx(), Offset(size.width * 0.5f, size.height / 2))
        }
    }
}

/** Ticks down the left edge, starting at the very top of the area. */
@Composable
private fun RulerCanvas(pxPerMm: Double, unit: RulerUnit, modifier: Modifier) {
    val ink = Portfolio.colors.textPrimary
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        when (unit) {
            RulerUnit.Cm -> {
                var mm = 0
                while (mm * pxPerMm <= size.height) {
                    val y = (mm * pxPerMm).toFloat()
                    val len = when { mm % 10 == 0 -> 34.dp; mm % 5 == 0 -> 24.dp; else -> 14.dp }.toPx()
                    drawLine(ink, Offset(0f, y), Offset(len, y), 1.5f)
                    if (mm % 10 == 0 && mm > 0) {
                        val t = measurer.measure("${mm / 10}", TextStyle(fontSize = 14.sp, color = ink))
                        drawText(t, topLeft = Offset(len + 4.dp.toPx(), y - t.size.height / 2))
                    }
                    mm++
                }
            }
            RulerUnit.Inch -> {
                val perSixteenth = pxPerMm * 25.4 / 16
                var i = 0
                while (i * perSixteenth <= size.height) {
                    val y = (i * perSixteenth).toFloat()
                    val len = when { i % 16 == 0 -> 34.dp; i % 8 == 0 -> 26.dp; i % 4 == 0 -> 20.dp; i % 2 == 0 -> 14.dp; else -> 9.dp }.toPx()
                    drawLine(ink, Offset(0f, y), Offset(len, y), 1.5f)
                    if (i % 16 == 0 && i > 0) {
                        val t = measurer.measure("${i / 16}", TextStyle(fontSize = 14.sp, color = ink))
                        drawText(t, topLeft = Offset(len + 4.dp.toPx(), y - t.size.height / 2))
                    }
                    i++
                }
            }
        }
    }
}

/** Calibrate by matching an on-screen outline to a standard bank/ID card held upright on the screen. */
@Composable
private fun Calibrate(ydpi: Float, current: Double, onDone: (Double) -> Unit, onCancel: () -> Unit) {
    var factor by rememberSaveable { mutableFloatStateOf(current.toFloat()) }
    val cardHeightPx = (RulerMath.CARD_WIDTH_MM * RulerMath.pxPerMm(ydpi, factor.toDouble())).toFloat()
    val outline = Portfolio.colors.primary
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Calibrate the ruler", style = MaterialTheme.typography.titleLarge)
        Text(
            "Hold any bank card or standard ID card upright against the screen, its top edge on the top line. Move the slider until the bottom line meets the card's bottom edge.",
            style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary,
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Card outline" }) {
                val w = cardHeightPx * (53.98f / 85.60f)
                drawRect(outline, topLeft = Offset((size.width - w) / 2, 0f), size = Size(w, cardHeightPx.coerceAtMost(size.height)), style = Stroke(3.dp.toPx()))
            }
        }
        Slider(factor, { factor = it }, valueRange = 0.8f..1.2f, modifier = Modifier.semantics { contentDescription = "Card outline size" })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Cancel", onCancel, Modifier.weight(1f))
            SecondaryButton("Reset", { factor = 1f }, Modifier.weight(1f))
        }
        PrimaryButton("Save calibration", { onDone(factor.toDouble()) }, icon = Icons.Outlined.BookmarkAdd)
        Text("Bank and most ID cards are 85.6 × 54 mm (ISO/IEC 7810 ID-1).", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary, modifier = Modifier.width(400.dp))
    }
}
