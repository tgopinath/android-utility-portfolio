package com.yourstudio.timetools.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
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
import com.yourstudio.timetools.data.CountdownEntity
import com.yourstudio.timetools.data.TimeDatabase
import com.yourstudio.timetools.domain.DateMath
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.LocalDateTime

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint { fun database(): TimeDatabase; fun scheduler(): com.yourstudio.timetools.alarm.AlarmScheduler }

/** Up to 4 upcoming countdowns (pinned first). Refreshed hourly and whenever countdowns change. */
class CountdownWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val now = LocalDateTime.now()
        val items = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java).database().dates().allCountdowns()
            .filter { !LocalDateTime.parse(it.target).isBefore(now) }.take(4)
        provideContent { GlanceTheme { Content(context, items, now) } }
    }

    @Composable
    private fun Content(context: Context, items: List<CountdownEntity>, now: LocalDateTime) {
        val open = actionStartActivity(Intent(context, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(ReminderWorker.EXTRA_ROUTE, "tool/countdowns"))
        Column(GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(20.dp).padding(12.dp).clickable(open)) {
            Text("Countdowns", style = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, color = GlanceTheme.colors.onSurface))
            Spacer(GlanceModifier.height(6.dp))
            if (items.isEmpty()) Text("No upcoming countdowns. Tap to add one.", style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onSurfaceVariant))
            items.forEach { c ->
                val r = DateMath.remaining(LocalDateTime.parse(c.target), now)
                Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(c.title, maxLines = 1, style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onSurface), modifier = GlanceModifier.defaultWeight())
                    Text(if (r.days > 0) "${r.days} d" else "${r.hours} h ${r.minutes} m",
                        style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.primary))
                }
            }
        }
    }
}

class CountdownWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CountdownWidget()
}
