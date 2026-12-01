package com.yourstudio.calculatorhub.tools

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yourstudio.calculatorhub.domain.EvalResult
import com.yourstudio.calculatorhub.domain.ExpressionEvaluator
import com.yourstudio.calculatorhub.domain.ExpressionEvaluator.DIVIDE
import com.yourstudio.calculatorhub.domain.ExpressionEvaluator.MINUS
import com.yourstudio.calculatorhub.domain.ExpressionEvaluator.OPERATORS
import com.yourstudio.calculatorhub.domain.ExpressionEvaluator.PLUS
import com.yourstudio.calculatorhub.domain.ExpressionEvaluator.TIMES
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio

/** Pure input editing so it can be unit-tested without UI. */
object CalculatorInput {
    fun append(expr: String, key: Char): String {
        val last = expr.lastOrNull()
        return when {
            key.isDigit() -> {
                // Replace a lone leading zero ("0" -> "7") but keep "0." and "10".
                val currentNumber = expr.takeLastWhile { it.isDigit() || it == '.' }
                if (currentNumber == "0") expr.dropLast(1) + key else expr + key
            }
            key == '.' -> {
                val currentNumber = expr.takeLastWhile { it.isDigit() || it == '.' }
                when {
                    '.' in currentNumber -> expr
                    currentNumber.isEmpty() -> expr + "0."
                    else -> expr + key
                }
            }
            key == '%' -> if (last != null && (last.isDigit() || last == '%')) expr + key else expr
            key in OPERATORS -> when {
                expr.isEmpty() -> if (key == MINUS) "$MINUS" else expr
                last in OPERATORS -> {
                    // Allow "×−" / "÷−" for a negative number; otherwise swap the operator.
                    if (key == MINUS && last != MINUS && last != PLUS) expr + key
                    else expr.trimEnd(*OPERATORS.toCharArray()).ifEmpty { return if (key == MINUS) "$MINUS" else "" } + key
                }
                last == '.' -> expr + "0" + key
                else -> expr + key
            }
            else -> expr
        }
    }

    fun backspace(expr: String) = expr.dropLast(1)
}

@Composable
internal fun BasicCalculatorScreen(host: ToolHost) {
    val restored = host.restoredPayload.readPayload()
    var expr by rememberSaveable { mutableStateOfString(restored.str("expr")) }
    var shownResult by rememberSaveable { mutableStateOfString("") }
    var error by rememberSaveable { mutableStateOfString("") }

    val preview = when (val r = ExpressionEvaluator.evaluate(expr)) {
        is EvalResult.Value -> if (expr.any { it in OPERATORS || it == '%' }) ExpressionEvaluator.format(r.value) else ""
        is EvalResult.Error -> ""
    }

    fun press(key: Char) { error = ""; if (shownResult.isNotEmpty() && (key.isDigit() || key == '.')) expr = ""; shownResult = ""; expr = CalculatorInput.append(expr, key) }
    fun equals() {
        when (val r = ExpressionEvaluator.evaluate(expr)) {
            is EvalResult.Value -> {
                val v = ExpressionEvaluator.format(r.value)
                if (expr.any { it in OPERATORS || it == '%' }) host.saveToHistoryQuietly("$expr = $v", payloadOf("expr" to expr))
                shownResult = v; expr = v.replace('-', MINUS)
            }
            is EvalResult.Error -> error = r.message
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 480.dp).weight(1f), verticalArrangement = Arrangement.Bottom) {
            Text(
                text = expr.ifEmpty { "0" },
                style = MaterialTheme.typography.displaySmall.merge(NumericStyle).copy(fontSize = if (expr.length > 14) 28.sp else 40.sp),
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(), reverseScrolling = true)
                    .semantics { contentDescription = "Expression ${expr.ifEmpty { "0" }}" },
            )
            Text(
                text = error.ifEmpty { if (preview.isNotEmpty()) "= $preview" else " " },
                style = MaterialTheme.typography.titleLarge.merge(NumericStyle),
                color = if (error.isNotEmpty()) Portfolio.colors.errorText else Portfolio.colors.textSecondary,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                IconButton(onClick = { host.copy("Result", (shownResult.ifEmpty { preview.ifEmpty { expr } }).replace(MINUS, '-')) }) { Icon(Icons.Outlined.ContentCopy, "Copy result") }
                IconButton(onClick = {
                    val r = ExpressionEvaluator.evaluate(expr)
                    if (r is EvalResult.Value) host.saveToHistory("$expr = ${ExpressionEvaluator.format(r.value)}", "Basic Calculator", payloadOf("expr" to expr)) else host.toast("Nothing to save yet")
                }) { Icon(Icons.Outlined.BookmarkAdd, "Save to history") }
            }
        }
        val rows = listOf(
            listOf("C", "⌫", "%", "$DIVIDE"),
            listOf("7", "8", "9", "$TIMES"),
            listOf("4", "5", "6", "$MINUS"),
            listOf("1", "2", "3", "$PLUS"),
            listOf("00", "0", ".", "="),
        )
        Column(Modifier.widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { key ->
                        val kind = when (key) { "=" -> KeyKind.Equals; "C", "⌫", "%" -> KeyKind.Function; "$DIVIDE", "$TIMES", "$MINUS", "$PLUS" -> KeyKind.Operator; else -> KeyKind.Digit }
                        CalcKey(key, kind, Modifier.weight(1f)) {
                            when (key) {
                                "C" -> { expr = ""; shownResult = ""; error = "" }
                                "⌫" -> { expr = CalculatorInput.backspace(expr); shownResult = ""; error = "" }
                                "=" -> equals()
                                "00" -> { press('0'); press('0') }
                                else -> press(key.first())
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Calculations land in History automatically on "=" (de-duplicated), as the spec's calculation history asks. */
private fun ToolHost.saveToHistoryQuietly(summary: String, payload: String) {
    saveToHistory(summary, "Basic Calculator", payload, announce = false)
}

private enum class KeyKind { Digit, Operator, Function, Equals }

@Composable
private fun CalcKey(label: String, kind: KeyKind, modifier: Modifier, onClick: () -> Unit) {
    val (bg, fg) = when (kind) {
        KeyKind.Equals -> Portfolio.colors.primary to Portfolio.colors.onPrimary
        KeyKind.Operator -> Portfolio.colors.primaryContainer to Portfolio.colors.primary
        KeyKind.Function -> Portfolio.colors.surfaceMuted to Portfolio.colors.textPrimary
        KeyKind.Digit -> Portfolio.colors.surface to Portfolio.colors.textPrimary
    }
    val description = when (label) { "⌫" -> "Delete"; "C" -> "Clear"; "$TIMES" -> "Multiply"; "$DIVIDE" -> "Divide"; "$MINUS" -> "Minus"; "$PLUS" -> "Plus"; "%" -> "Percent"; "=" -> "Equals"; else -> label }
    Surface(
        onClick = onClick,
        modifier = modifier.aspectRatio(1.35f).semantics { contentDescription = description },
        shape = MaterialTheme.shapes.large,
        color = bg,
        border = if (kind == KeyKind.Digit) BorderStroke(1.dp, Portfolio.colors.border) else null,
    ) {
        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
            if (label == "⌫") Icon(Icons.AutoMirrored.Outlined.Backspace, null, tint = fg)
            else Text(label, style = MaterialTheme.typography.headlineSmall.merge(NumericStyle), color = fg)
        }
    }
}

private fun mutableStateOfString(v: String) = androidx.compose.runtime.mutableStateOf(v)
