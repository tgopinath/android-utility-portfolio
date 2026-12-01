package com.yourstudio.lifeorganizer.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.yourstudio.lifeorganizer.MainActivity
import com.yourstudio.lifeorganizer.data.LifeDatabase
import com.yourstudio.lifeorganizer.data.StickyNoteEntity
import com.yourstudio.lifeorganizer.tools.StickyColors
import com.yourstudio.lifeorganizer.tools.StickyText
import com.yourstudio.shared.notifications.ReminderWorker
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint { fun database(): LifeDatabase }

/** Home-screen widget: pinned sticky notes first, then the most recent. Tapping opens Sticky Notes. */
class StickyNotesWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val notes = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java).database().sticky().top(6)
        provideContent { GlanceTheme { Content(context, notes) } }
    }

    @Composable
    private fun Content(context: Context, notes: List<StickyNoteEntity>) {
        val open = actionStartActivity(
            android.content.Intent(context, MainActivity::class.java)
                .setFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(ReminderWorker.EXTRA_ROUTE, "tool/sticky"),
        )
        Column(GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(20.dp).padding(10.dp).clickable(open)) {
            Text("Sticky notes", style = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, color = GlanceTheme.colors.onSurface))
            Spacer(GlanceModifier.height(6.dp))
            if (notes.isEmpty()) {
                Text("No sticky notes yet. Tap to add one.", style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onSurfaceVariant))
            } else LazyColumn {
                items(notes, itemId = { it.id }) { n ->
                    Column(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
                        Text(
                            (if (n.pinned) "📌 " else "") + n.text,
                            maxLines = 3,
                            style = TextStyle(fontSize = 13.sp, color = ColorProvider(StickyText)),
                            modifier = GlanceModifier.fillMaxWidth().background(StickyColors[n.color.coerceIn(StickyColors.indices)]).cornerRadius(10.dp).padding(8.dp).clickable(open),
                        )
                    }
                }
            }
        }
    }
}

class StickyNotesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StickyNotesWidget()
}

