package com.yourstudio.calculatorhub.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.yourstudio.calculatorhub.domain.EvalResult
import com.yourstudio.calculatorhub.domain.ExpressionEvaluator
import com.yourstudio.calculatorhub.tools.CalculatorInput

/** Pure key handling for the widget, shared with its unit test. Returns the new (expression, result line). */
object QuickCalcKeys {
    fun press(expr: String, shown: String, key: String): Pair<String, String> = when (key) {
        "C" -> "" to ""
        "⌫" -> CalculatorInput.backspace(expr) to ""
        "=" -> when (val r = ExpressionEvaluator.evaluate(expr)) {
            is EvalResult.Value -> ExpressionEvaluator.format(r.value).replace('-', ExpressionEvaluator.MINUS).let { it to it }
            is EvalResult.Error -> expr to r.message
        }
        else -> {
            // A digit straight after "=" starts a new sum; an operator carries on from the result.
            val base = if (shown.isNotEmpty() && shown == expr && (key.first().isDigit() || key == ".")) "" else expr
            key.fold(base) { e, c -> CalculatorInput.append(e, c) } to ""
        }
    }
}

/** A working 4 × 5 calculator on the home screen. Exact decimal maths, same engine as Basic Calculator. */
class QuickCalculatorWidget : GlanceAppWidget() {
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { GlanceTheme { Content() } }
    }

    @Composable
    private fun Content() {
        val prefs = currentState<Preferences>()
        val expr = prefs[EXPR].orEmpty()
        val shown = prefs[SHOWN].orEmpty()
        Column(GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(20.dp).padding(8.dp)) {
            Text(expr.ifEmpty { "0" }.takeLast(16), maxLines = 1, modifier = GlanceModifier.fillMaxWidth().padding(horizontal = 6.dp),
                style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.End, color = GlanceTheme.colors.onSurface))
            val preview = if (shown.isNotEmpty() && shown != expr) shown
                else (ExpressionEvaluator.evaluate(expr) as? EvalResult.Value)?.takeIf { expr.any { it in ExpressionEvaluator.OPERATORS || it == '%' } }?.let { "= " + ExpressionEvaluator.format(it.value) }.orEmpty()
            Text(preview.ifEmpty { " " }, maxLines = 1, modifier = GlanceModifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                style = TextStyle(fontSize = 13.sp, textAlign = TextAlign.End, color = GlanceTheme.colors.onSurfaceVariant))
            listOf(
                listOf("C", "⌫", "%", "÷"), listOf("7", "8", "9", "×"), listOf("4", "5", "6", "−"),
                listOf("1", "2", "3", "+"), listOf("00", "0", ".", "="),
            ).forEach { row ->
                Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    row.forEach { k ->
                        val op = k in listOf("÷", "×", "−", "+", "=")
                        Box(GlanceModifier.defaultWeight().fillMaxSize().padding(2.dp)) {
                            Box(GlanceModifier.fillMaxSize().cornerRadius(12.dp)
                                .background(if (k == "=") GlanceTheme.colors.primary else if (op) GlanceTheme.colors.primaryContainer else GlanceTheme.colors.surfaceVariant)
                                .clickable(actionRunCallback<KeyAction>(actionParametersOf(KeyAction.KEY to k))), contentAlignment = Alignment.Center) {
                                Text(k, style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Medium,
                                    color = if (k == "=") GlanceTheme.colors.onPrimary else if (op) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSurface))
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        val EXPR = stringPreferencesKey("expr")
        val SHOWN = stringPreferencesKey("shown")
    }
}

class KeyAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val key = parameters[KEY] ?: return
        updateAppWidgetState(context, glanceId) { prefs ->
            val (expr, shown) = QuickCalcKeys.press(prefs[QuickCalculatorWidget.EXPR].orEmpty(), prefs[QuickCalculatorWidget.SHOWN].orEmpty(), key)
            prefs[QuickCalculatorWidget.EXPR] = expr
            prefs[QuickCalculatorWidget.SHOWN] = shown
        }
        QuickCalculatorWidget().update(context, glanceId)
    }

    companion object { val KEY = ActionParameters.Key<String>("key") }
}

class QuickCalculatorWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickCalculatorWidget()
}
