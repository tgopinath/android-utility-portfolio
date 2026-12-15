package com.yourstudio.calculatorhub.tools

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yourstudio.calculatorhub.domain.AngleMode
import com.yourstudio.calculatorhub.domain.CalcException
import com.yourstudio.calculatorhub.domain.CalculatorMemory
import com.yourstudio.calculatorhub.domain.GraphMath
import com.yourstudio.calculatorhub.domain.ScientificEvaluator
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.InputField
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio

/** Key presses for the scientific calculator, kept pure so they can be unit-tested. */
object ScientificInput {
    /** Things a single key inserts and a single ⌫ removes. */
    private val TOKENS = (ScientificEvaluator.FUNCTIONS.keys.map { "$it(" } + listOf("Ans", "^(", "E")).sortedByDescending { it.length }

    fun backspace(expr: String): String {
        val t = TOKENS.firstOrNull { expr.endsWith(it) }
        return if (t != null) expr.dropLast(t.length) else expr.dropLast(1)
    }

    /** Opening brackets not yet closed, shown as a hint and closed automatically on "=". */
    fun openBrackets(expr: String) = (expr.count { it == '(' } - expr.count { it == ')' }).coerceAtLeast(0)
}

@Composable
internal fun ScientificScreen(host: ToolHost) {
    val restored = host.restoredPayload.readPayload()
    var expr by rememberSaveable { mutableStateOf(restored.str("expr")) }
    var angle by rememberSaveable { mutableStateOf(AngleMode.valueOf(restored.str("angle", AngleMode.DEG.name))) }
    var second by rememberSaveable { mutableStateOf(false) }
    var shown by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }
    var ans by rememberSaveable { mutableDoubleStateOf(0.0) }
    var memValue by rememberSaveable { mutableDoubleStateOf(0.0) }
    var memSet by rememberSaveable { mutableStateOf(false) }
    val memory = CalculatorMemory(memValue, memSet)
    fun setMemory(m: CalculatorMemory) { memValue = m.value; memSet = m.set }

    fun current(): Double? = runCatching { ScientificEvaluator.evaluate(expr, angle, ans) }.getOrNull()
    val preview = if (expr.isBlank() || shown.isNotEmpty()) "" else current()?.let { ScientificEvaluator.format(it) }.orEmpty()

    fun insert(s: String) {
        error = ""
        if (shown.isNotEmpty()) { expr = if (s.first().isDigit() || s == "." || s.endsWith("(") || s == "π" || s == "e") "" else expr; shown = "" }
        expr += s
    }
    fun equals() {
        try {
            val v = ScientificEvaluator.evaluate(expr, angle, ans)
            val f = ScientificEvaluator.format(v)
            host.saveToHistory("$expr = $f", "Scientific Calculator", payloadOf("expr" to expr, "angle" to angle.name), announce = false)
            ans = v; shown = f; expr = f
        } catch (e: CalcException) { error = e.message ?: "Invalid input" }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 520.dp).weight(1f), verticalArrangement = Arrangement.Bottom) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(listOfNotNull(angle.label.uppercase(), if (memory.set) "M" else null, if (second) "2nd" else null).joinToString("  "),
                    style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.primary, modifier = Modifier.weight(1f))
                IconButton(onClick = { host.copy("Result", (shown.ifEmpty { preview.ifEmpty { expr } })) }) { Icon(Icons.Outlined.ContentCopy, "Copy result") }
            }
            val open = ScientificInput.openBrackets(expr)
            Text(expr.ifEmpty { "0" } + ")".repeat(open), maxLines = 1, textAlign = TextAlign.End,
                style = MaterialTheme.typography.displaySmall.merge(NumericStyle).copy(fontSize = if (expr.length > 14) 26.sp else 36.sp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(), reverseScrolling = true).semantics { contentDescription = "Expression ${expr.ifEmpty { "0" }}" })
            Text(error.ifEmpty { if (preview.isNotEmpty()) "= $preview" else " " }, textAlign = TextAlign.End,
                style = MaterialTheme.typography.titleLarge.merge(NumericStyle),
                color = if (error.isNotEmpty()) Portfolio.colors.errorText else Portfolio.colors.textSecondary,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite })
        }
        // Label shown -> text inserted. "2nd" swaps in the inverse functions.
        val fnRows = listOf(
            listOf("2nd", if (angle == AngleMode.DEG) "Deg" else "Rad", "(", ")", if (second) "nCr" else "!"),
            if (second) listOf("sin⁻¹", "cos⁻¹", "tan⁻¹", "π", "e") else listOf("sin", "cos", "tan", "π", "e"),
            if (second) listOf("eˣ", "10ˣ", "∛", "x³", "ʸ√x") else listOf("ln", "log", "√", "x²", "xʸ"),
            listOf("MC", "MR", "M+", "M−", "Ans"),
        )
        val insertFor = mapOf(
            "sin" to "sin(", "cos" to "cos(", "tan" to "tan(", "sin⁻¹" to "asin(", "cos⁻¹" to "acos(", "tan⁻¹" to "atan(",
            "ln" to "ln(", "log" to "log(", "√" to "sqrt(", "∛" to "cbrt(", "eˣ" to "exp(", "10ˣ" to "10^(", "x²" to "^2", "x³" to "^3",
            "xʸ" to "^(", "ʸ√x" to "root(", "!" to "!", "nCr" to "nCr(", "π" to "π", "e" to "e", "(" to "(", ")" to ")", "Ans" to "Ans",
        )
        val described = mapOf("2nd" to "Second functions", "sin⁻¹" to "Inverse sine", "cos⁻¹" to "Inverse cosine", "tan⁻¹" to "Inverse tangent",
            "√" to "Square root", "∛" to "Cube root", "x²" to "Square", "x³" to "Cube", "xʸ" to "Power", "ʸ√x" to "Root: value, then comma, then index",
            "eˣ" to "e to the power", "10ˣ" to "10 to the power", "!" to "Factorial", "MC" to "Memory clear", "MR" to "Memory recall", "M+" to "Memory add", "M−" to "Memory subtract")
        Column(Modifier.widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            fnRows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { k ->
                        val active = (k == "2nd" && second)
                        SciKey(k, described[k] ?: if (k == "Deg" || k == "Rad") "Angle unit $k, tap to switch" else k, Modifier.weight(1f), small = true, accent = active) {
                            when (k) {
                                "2nd" -> second = !second
                                "Deg", "Rad" -> angle = if (angle == AngleMode.DEG) AngleMode.RAD else AngleMode.DEG
                                "MC" -> setMemory(memory.clear())
                                "MR" -> if (memory.set) insert(ScientificEvaluator.format(memory.value)) else host.toast("Memory is empty")
                                "M+", "M−" -> {
                                    val v = shown.toDoubleOrNull() ?: current()
                                    if (v == null) host.toast("Nothing to add yet")
                                    else setMemory(if (k == "M+") memory.plus(v) else memory.minus(v))
                                }
                                else -> { insert(insertFor.getValue(k)); if (second && k != "π" && k != "e" && k != "(" && k != ")") second = false }
                            }
                        }
                    }
                }
            }
            val rows = listOf(
                listOf("C", "⌫", "%", "÷"),
                listOf("7", "8", "9", "×"),
                listOf("4", "5", "6", "−"),
                listOf("1", "2", "3", "+"),
                listOf("0", ".", ",", "="),
            )
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { k ->
                        val desc = when (k) { "⌫" -> "Delete"; "C" -> "Clear"; "×" -> "Multiply"; "÷" -> "Divide"; "−" -> "Minus"; "+" -> "Plus"; "%" -> "Percent"; "=" -> "Equals"; "," -> "Comma"; else -> k }
                        SciKey(k, desc, Modifier.weight(1f), accent = k == "=", operator = k in listOf("÷", "×", "−", "+")) {
                            when (k) {
                                "C" -> { expr = ""; shown = ""; error = "" }
                                "⌫" -> { expr = ScientificInput.backspace(expr); shown = ""; error = "" }
                                "=" -> equals()
                                else -> insert(k)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SciKey(label: String, description: String, modifier: Modifier, small: Boolean = false, accent: Boolean = false, operator: Boolean = false, onClick: () -> Unit) {
    val bg = when { accent -> Portfolio.colors.primary; operator -> Portfolio.colors.primaryContainer; small -> Portfolio.colors.surfaceMuted; else -> Portfolio.colors.surface }
    val fg = when { accent -> Portfolio.colors.onPrimary; operator -> Portfolio.colors.primary; else -> Portfolio.colors.textPrimary }
    Surface(onClick = onClick, modifier = modifier.aspectRatio(if (small) 2.0f else 1.7f).semantics { contentDescription = description },
        shape = MaterialTheme.shapes.large, color = bg, border = if (!small && !accent && !operator) BorderStroke(1.dp, Portfolio.colors.border) else null) {
        Box(contentAlignment = Alignment.Center) {
            if (label == "⌫") Icon(Icons.AutoMirrored.Outlined.Backspace, null, tint = fg)
            else Text(label, style = (if (small) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleLarge).merge(NumericStyle), color = fg)
        }
    }
}

// ================================================================ graph plotter

@Composable
internal fun GraphScreen(host: ToolHost) {
    val p = host.restoredPayload.readPayload()
    var f1 by rememberSaveable { mutableStateOf(p.str("f1", "sin(x)")) }
    var f2 by rememberSaveable { mutableStateOf(p.str("f2", "")) }
    var angle by rememberSaveable { mutableStateOf(AngleMode.valueOf(p.str("angle", AngleMode.RAD.name))) }
    var xMin by rememberSaveable { mutableDoubleStateOf(p?.optDouble("xMin", -10.0) ?: -10.0) }
    var xMax by rememberSaveable { mutableDoubleStateOf(p?.optDouble("xMax", 10.0) ?: 10.0) }
    var yMin by rememberSaveable { mutableDoubleStateOf(Double.NaN) }
    var yMax by rememberSaveable { mutableDoubleStateOf(Double.NaN) }
    var traceX by rememberSaveable { mutableDoubleStateOf(Double.NaN) }

    val compiled = listOf(f1, f2).map { src -> if (src.isBlank()) null else runCatching { ScientificEvaluator.compile(src, allowX = true) } }
    val nodes = compiled.map { it?.getOrNull() }
    val errors = compiled.mapIndexed { i, r -> r?.exceptionOrNull()?.let { "Function ${i + 1}: ${it.message}" } }.filterNotNull()

    // Auto y-range from the first curve until the user pans or zooms.
    if (yMin.isNaN() || yMax.isNaN()) {
        val all = nodes.filterNotNull().flatMap { GraphMath.sample(it, xMin, xMax, 400, angle) }
        val (lo, hi) = GraphMath.autoRange(all)
        yMin = lo; yMax = hi
    }

    ToolBody("Plot y = f(x). Drag to move, pinch to zoom, tap to read a value.") {
        InputField(f1, { f1 = it; yMin = Double.NaN }, "y₁ =", supporting = "For example x^2 − 3x, sin(x), 2^x, sqrt(x)")
        InputField(f2, { f2 = it; yMin = Double.NaN }, "y₂ = (optional)")
        val keys = listOf("x", "^", "(", ")", "sin(", "cos(", "tan(", "sqrt(", "ln(", "log(", "abs(", "π", "e")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            keys.forEach { k -> SecondaryButton(k, { f1 += k; yMin = Double.NaN }) }
        }
        SegmentedPicker(AngleMode.entries.toList(), angle, { if (it == AngleMode.RAD) "x in radians" else "x in degrees" }, { angle = it; yMin = Double.NaN })
        errors.forEach { InfoBanner(it, tone = BannerTone.Error) }

        val c1 = Portfolio.colors.primary
        val c2 = Portfolio.colors.warning
        val grid = Portfolio.colors.border
        val axis = Portfolio.colors.textSecondary
        val textColor = Portfolio.colors.textSecondary
        val measurer = rememberTextMeasurer()
        PortfolioCard(Modifier.fillMaxWidth()) {
            Canvas(
                Modifier.fillMaxWidth().aspectRatio(1f)
                    .semantics { contentDescription = "Graph of y = $f1${if (f2.isNotBlank()) " and y = $f2" else ""}, x from ${fmt(xMin)} to ${fmt(xMax)}" }
                    .pointerInput(Unit) {
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            val w = size.width.toDouble(); val h = size.height.toDouble()
                            val xs = (xMax - xMin); val ys = (yMax - yMin)
                            val cx = xMin + centroid.x / w * xs; val cy = yMax - centroid.y / h * ys
                            val nx = (xs / zoom).coerceIn(1e-6, 1e7); val ny = (ys / zoom).coerceIn(1e-6, 1e7)
                            val dx = pan.x / w * nx; val dy = pan.y / h * ny
                            xMin = cx - (cx - xMin) / xs * nx - dx; xMax = xMin + nx
                            yMax = cy + (yMax - cy) / ys * ny + dy; yMin = yMax - ny
                        }
                    }
                    .pointerInput(Unit) { detectTapGestures { o -> traceX = xMin + o.x / size.width * (xMax - xMin) } },
            ) {
                val w = size.width; val h = size.height
                fun sx(x: Double) = ((x - xMin) / (xMax - xMin) * w).toFloat()
                fun sy(y: Double) = ((yMax - y) / (yMax - yMin) * h).toFloat()
                val gx = GraphMath.gridStep(xMax - xMin); val gy = GraphMath.gridStep(yMax - yMin)
                var x = kotlin.math.ceil(xMin / gx) * gx
                val label = TextStyle(fontSize = 10.sp, color = textColor)
                while (x <= xMax) {
                    drawLine(grid, Offset(sx(x), 0f), Offset(sx(x), h), 1f)
                    val m = measurer.measure(fmt(x), label)
                    drawText(m, topLeft = Offset(sx(x) + 2f, (sy(0.0).coerceIn(0f, h - m.size.height))))
                    x += gx
                }
                var y = kotlin.math.ceil(yMin / gy) * gy
                while (y <= yMax) {
                    drawLine(grid, Offset(0f, sy(y)), Offset(w, sy(y)), 1f)
                    if (kotlin.math.abs(y) > gy / 2) {
                        val m = measurer.measure(fmt(y), label)
                        drawText(m, topLeft = Offset(sx(0.0).coerceIn(0f, w - m.size.width) + 2f, sy(y)))
                    }
                    y += gy
                }
                if (0.0 in xMin..xMax) drawLine(axis, Offset(sx(0.0), 0f), Offset(sx(0.0), h), 2f)
                if (0.0 in yMin..yMax) drawLine(axis, Offset(0f, sy(0.0)), Offset(w, sy(0.0)), 2f)
                nodes.forEachIndexed { i, n ->
                    if (n == null) return@forEachIndexed
                    GraphMath.sample(n, xMin, xMax, 600, angle, yMin, yMax).forEach { seg ->
                        val path = Path()
                        seg.forEachIndexed { j, pt ->
                            val px = sx(pt.x); val py = sy(pt.y).coerceIn(-h, 2 * h)
                            if (j == 0) path.moveTo(px, py) else path.lineTo(px, py)
                        }
                        drawPath(path, if (i == 0) c1 else c2, style = Stroke(3.dp.toPx()))
                    }
                    if (!traceX.isNaN()) runCatching { n.eval(ScientificEvaluator.Env(angle, traceX)) }.getOrNull()?.takeIf { it.isFinite() }?.let { ty ->
                        drawCircle(if (i == 0) c1 else c2, 5.dp.toPx(), Offset(sx(traceX), sy(ty)))
                    }
                }
            }
        }
        if (!traceX.isNaN()) {
            val values = nodes.mapIndexedNotNull { i, n -> n?.let { "y${if (i == 0) "₁" else "₂"} = " + (runCatching { ScientificEvaluator.format(ScientificEvaluator.checked(it.eval(ScientificEvaluator.Env(angle, traceX)))) }.getOrDefault("undefined")) } }
            Text("x = ${fmt(traceX)}   " + values.joinToString("   "), style = MaterialTheme.typography.titleSmall.merge(NumericStyle),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Zoom in", { val cx = (xMin + xMax) / 2; val cy = (yMin + yMax) / 2; val hx = (xMax - xMin) / 4; val hy = (yMax - yMin) / 4; xMin = cx - hx; xMax = cx + hx; yMin = cy - hy; yMax = cy + hy })
            SecondaryButton("Zoom out", { val cx = (xMin + xMax) / 2; val cy = (yMin + yMax) / 2; val hx = (xMax - xMin); val hy = (yMax - yMin); xMin = cx - hx; xMax = cx + hx; yMin = cy - hy; yMax = cy + hy })
            SecondaryButton("Reset", { xMin = -10.0; xMax = 10.0; yMin = Double.NaN; traceX = Double.NaN })
        }
        SecondaryButton("Save to history", {
            host.saveToHistory("y = $f1" + if (f2.isNotBlank()) ", y = $f2" else "", "Graph Plotter", payloadOf("f1" to f1, "f2" to f2, "angle" to angle.name, "xMin" to xMin, "xMax" to xMax))
        }, Modifier.fillMaxWidth())
    }
}

private fun fmt(v: Double): String = ScientificEvaluator.format(if (kotlin.math.abs(v) < 1e-9) 0.0 else v.let { Math.round(it * 1e6) / 1e6 })
