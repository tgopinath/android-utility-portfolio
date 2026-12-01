package com.yourstudio.shared.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yourstudio.shared.core.tool.ToolDefinition
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio

@Composable
fun PortfolioCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val colors = CardDefaults.cardColors(containerColor = Portfolio.colors.surface, contentColor = Portfolio.colors.textPrimary)
    val border = BorderStroke(1.dp, Portfolio.colors.border)
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier, colors = colors, border = border, shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(16.dp), content = content)
        }
    } else {
        Card(modifier = modifier, colors = colors, border = border, shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(16.dp), content = content)
        }
    }
}

/** Dashboard entry for a tool. */
@Composable
fun ToolCard(
    tool: ToolDefinition,
    accent: Color,
    isFavorite: Boolean,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onOpen,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = Portfolio.colors.surface,
        border = BorderStroke(1.dp, Portfolio.colors.border),
    ) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(tool.icon, accent)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(tool.title, style = MaterialTheme.typography.titleSmall, color = Portfolio.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tool.description, style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = if (isFavorite) "Remove ${tool.title} from favourites" else "Add ${tool.title} to favourites",
                    tint = if (isFavorite) Portfolio.colors.warning else Portfolio.colors.textSecondary,
                )
            }
        }
    }
}

/** Compact square tile for horizontal rows (recent / featured). */
@Composable
fun ToolChipCard(tool: ToolDefinition, accent: Color, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onOpen,
        modifier = modifier.width(132.dp),
        shape = MaterialTheme.shapes.large,
        color = Portfolio.colors.surface,
        border = BorderStroke(1.dp, Portfolio.colors.border),
    ) {
        Column(Modifier.padding(14.dp)) {
            IconTile(tool.icon, accent, size = 38.dp)
            Spacer(Modifier.height(10.dp))
            Text(tool.title, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Portfolio.colors.textPrimary)
        }
    }
}

@Immutable
data class ResultLine(val label: String, val value: String, val emphasized: Boolean = false)

/**
 * Result panel. The first emphasized line is the headline figure. [note] holds the
 * estimate/disclaimer text that several tools are required to show.
 */
@Composable
fun ResultCard(
    lines: List<ResultLine>,
    modifier: Modifier = Modifier,
    title: String = "Result",
    note: String? = null,
    onCopy: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Portfolio.colors.primaryContainer, contentColor = Portfolio.colors.textPrimary),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = Portfolio.colors.textSecondary, modifier = Modifier.weight(1f))
                if (onCopy != null) IconButton(onClick = onCopy) { Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy result") }
                if (onShare != null) IconButton(onClick = onShare) { Icon(Icons.Outlined.Share, contentDescription = "Share result") }
            }
            lines.forEach { line ->
                if (line.emphasized) {
                    Column(Modifier.semantics(mergeDescendants = true) {}) {
                        Text(line.label, style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
                        Text(line.value, style = MaterialTheme.typography.headlineMedium.merge(NumericStyle), fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                        Text(line.label, style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary, modifier = Modifier.weight(1f))
                        Text(line.value, style = MaterialTheme.typography.titleSmall.merge(NumericStyle))
                    }
                }
            }
            extra?.invoke(this)
            if (note != null) {
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = Portfolio.colors.border)
                Text(note, style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
            }
        }
    }
}

/** Upsell card. Only shown where premium adds something real. */
@Composable
fun PremiumBanner(title: String, body: String, actionLabel: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    PortfolioCard(modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
        Spacer(Modifier.height(12.dp))
        SecondaryButton(actionLabel, onClick = onAction)
    }
}

/** Simple clickable list row used in settings and history. */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clickable(role = Role.Button, onClick = onClick) else it }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Portfolio.colors.textPrimary)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
        }
        trailing?.invoke()
    }
}
