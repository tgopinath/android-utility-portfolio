package com.yourstudio.timetools.widget

import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.yourstudio.shared.notifications.ReminderWorker
import com.yourstudio.timetools.MainActivity
import com.yourstudio.timetools.data.TimerEntity
import dagger.hilt.android.EntryPointAccessors
import java.util.Date

/** One-tap timers (1, 5, 10, 15 min) from the home screen. They are normal Multi Timer timers. */
class QuickTimerWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val now = System.currentTimeMillis()
        val running = entry(context).database().clocks().runningTimers().filter { (it.endsAtWall ?: 0) > now }.sortedBy { it.endsAtWall }.take(2)
        provideContent { GlanceTheme { Content(context, running) } }
    }

    @Composable
    private fun Content(context: Context, running: List<TimerEntity>) {
        val open = actionStartActivity(Intent(context, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(ReminderWorker.EXTRA_ROUTE, "tool/timers"))
        Column(GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(20.dp).padding(10.dp)) {
            Text("Quick timer", modifier = GlanceModifier.clickable(open), style = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, color = GlanceTheme.colors.onSurface))
            Spacer(GlanceModifier.height(6.dp))
            Row(GlanceModifier.fillMaxWidth()) {
                PRESETS.forEach { min ->
                    Box(GlanceModifier.defaultWeight().padding(2.dp)) {
                        Box(GlanceModifier.fillMaxWidth().height(40.dp).cornerRadius(12.dp).background(GlanceTheme.colors.primaryContainer)
                            .clickable(actionRunCallback<StartTimerAction>(actionParametersOf(StartTimerAction.MINUTES to min))), contentAlignment = Alignment.Center) {
                            Text("$min min", style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = GlanceTheme.colors.onPrimaryContainer))
                        }
                    }
                }
            }
            Spacer(GlanceModifier.height(6.dp))
            if (running.isEmpty()) Text("Tap a time to start. It rings even if the app is closed.", modifier = GlanceModifier.clickable(open),
                style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant))
            running.forEach { t ->
                Text("${t.label} · ends ${DateFormat.getTimeFormat(context).format(Date(t.endsAtWall!!))}", maxLines = 1, modifier = GlanceModifier.clickable(open),
                    style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onSurface))
            }
        }
    }

    companion object {
        val PRESETS = listOf(1, 5, 10, 15)
        internal fun entry(context: Context) = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
    }
}

class StartTimerAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val min = parameters[MINUTES] ?: return
        val e = QuickTimerWidget.entry(context)
        val now = System.currentTimeMillis()
        val ms = min * 60_000L
        val id = e.database().clocks().upsertTimer(TimerEntity(label = "$min min", durationMs = ms, remainingMs = ms, endsAtWall = now + ms, createdAt = now))
        e.scheduler().scheduleTimer(id, now + ms)
        QuickTimerWidget().updateAll(context)
    }

    companion object { val MINUTES = ActionParameters.Key<Int>("minutes") }
}

class QuickTimerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickTimerWidget()
}
