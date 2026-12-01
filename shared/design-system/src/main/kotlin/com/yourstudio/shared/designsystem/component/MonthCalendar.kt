package com.yourstudio.shared.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yourstudio.shared.designsystem.theme.Portfolio
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * Monday-first month grid. [marked] days are filled; [dotted] days get a small dot
 * (e.g. days with events); [selected] is outlined. Future days are disabled unless
 * [allowFuture].
 */
@Composable
fun MonthCalendar(
    month: YearMonth,
    marked: Set<LocalDate>,
    today: LocalDate,
    modifier: Modifier = Modifier,
    dotted: Set<LocalDate> = emptySet(),
    selected: LocalDate? = null,
    allowFuture: Boolean = false,
    onDay: (LocalDate) -> Unit,
) {
    val lead = month.atDay(1).dayOfWeek.value - DayOfWeek.MONDAY.value
    val cells = List(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth()) {
            DayOfWeek.entries.forEach {
                Text(it.getDisplayName(TextStyle.NARROW, Locale.getDefault()), Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.textSecondary)
            }
        }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                (0 until 7).forEach { i ->
                    val d = week.getOrNull(i)
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(3.dp), contentAlignment = Alignment.Center) {
                        if (d != null) {
                            val done = d in marked
                            val disabled = !allowFuture && d.isAfter(today)
                            val sel = d == selected
                            Box(
                                Modifier.fillMaxWidth().aspectRatio(1f)
                                    .background(
                                        when { done -> Portfolio.colors.success; sel -> Portfolio.colors.primaryContainer; else -> Color.Transparent },
                                        RoundedCornerShape(50),
                                    )
                                    .then(if (!disabled) Modifier.clickable { onDay(d) } else Modifier)
                                    .semantics { contentDescription = d.toString() + (if (done) ", done" else "") + (if (d in dotted) ", has events" else "") },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("${d.dayOfMonth}", style = MaterialTheme.typography.bodySmall,
                                    color = when { done -> Color.White; disabled -> Portfolio.colors.border; d == today -> Portfolio.colors.primary; else -> Portfolio.colors.textPrimary })
                                if (d in dotted) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).size(4.dp).background(if (done) Color.White else Portfolio.colors.primary, CircleShape))
                            }
                        }
                    }
                }
            }
        }
    }
}
