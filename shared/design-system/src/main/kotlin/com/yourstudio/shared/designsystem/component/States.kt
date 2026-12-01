package com.yourstudio.shared.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yourstudio.shared.designsystem.theme.Portfolio
import com.yourstudio.shared.designsystem.theme.ThemeMode

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, icon: ImageVector = Icons.Outlined.Inbox, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        IconTile(icon, Portfolio.colors.textSecondary, size = 56.dp)
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary, textAlign = TextAlign.Center)
        action?.invoke()
    }
}

@Composable
fun ErrorState(title: String, body: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = Portfolio.colors.error, modifier = Modifier.size(40.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary, textAlign = TextAlign.Center)
        if (onRetry != null) SecondaryButton("Try again", onRetry)
    }
}

/** Inline banner for notes, offline states and disclaimers inside a form. */
@Composable
fun InfoBanner(text: String, modifier: Modifier = Modifier, tone: BannerTone = BannerTone.Info) {
    val color = when (tone) {
        BannerTone.Info -> Portfolio.colors.textSecondary
        BannerTone.Warning -> Portfolio.colors.warningText
        BannerTone.Error -> Portfolio.colors.errorText
        BannerTone.Success -> Portfolio.colors.successText
    }
    Text(text, modifier = modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = color)
}

enum class BannerTone { Info, Warning, Error, Success }

@Composable
fun ConfirmationDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirmLabel, color = if (destructive) Portfolio.colors.errorText else Portfolio.colors.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheet(onDismiss: () -> Unit, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Portfolio.colors.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable
fun ThemeSelector(selected: ThemeMode, onSelect: (ThemeMode) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        listOf(ThemeMode.SYSTEM to "System default", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark").forEach { (mode, label) ->
            ListRow(
                title = label,
                onClick = { onSelect(mode) },
                trailing = { RadioButton(selected = mode == selected, onClick = { onSelect(mode) }) },
            )
        }
    }
}

@Immutable
data class HistoryItem(val id: Long, val title: String, val summary: String, val timestamp: String)

@Composable
fun HistoryList(
    items: List<HistoryItem>,
    onOpen: (HistoryItem) -> Unit,
    onDelete: (HistoryItem) -> Unit,
    modifier: Modifier = Modifier,
    emptyTitle: String = "No history yet",
    emptyBody: String = "Saved results will appear here.",
) {
    if (items.isEmpty()) {
        EmptyState(emptyTitle, emptyBody, modifier)
        return
    }
    LazyColumn(modifier) {
        items(items, key = { it.id }) { item ->
            ListRow(
                title = item.summary,
                subtitle = "${item.title} · ${item.timestamp}",
                onClick = { onOpen(item) },
                trailing = { IconButton(onClick = { onDelete(item) }) { Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete ${item.summary}") } },
            )
            HorizontalDivider(color = Portfolio.colors.border)
        }
    }
}
