package com.yourstudio.shared.commonui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yourstudio.shared.core.AppInfo
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.HistoryItem
import com.yourstudio.shared.designsystem.component.HistoryList
import com.yourstudio.shared.designsystem.component.SearchBar
import java.text.DateFormat
import java.util.Date

@Composable
internal fun HistoryScreen(app: AppInfo, onOpen: (toolId: String, historyId: Long) -> Unit, vm: HistoryViewModel = hiltViewModel()) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    val list = entries ?: return
    val toolIdById = list.associate { it.id to it.toolId }
    Column(Modifier.fillMaxSize()) {
        if (list.isNotEmpty() || query.isNotEmpty()) {
            SearchBar(query, { vm.query.value = it }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), placeholder = "Search history")
        }
        HistoryList(
            items = list.map { HistoryItem(it.id, app.tool(it.toolId)?.title ?: it.toolId, it.summary, fmt.format(Date(it.createdAt))) },
            onOpen = { item -> toolIdById[item.id]?.let { onOpen(it, item.id) } },
            onDelete = { vm.delete(it.id) },
            modifier = Modifier.weight(1f),
            emptyTitle = if (query.isBlank()) "No history yet" else "Nothing matches “$query”",
            emptyBody = if (query.isBlank()) "Use “Save” on a result to keep it here." else "Try a different search.",
        )
        if (list.isNotEmpty()) com.yourstudio.shared.designsystem.component.TertiaryButton("Clear all history", { confirmClear = true }, Modifier.padding(8.dp))
    }
    if (confirmClear) {
        ConfirmationDialog("Clear all history?", "This permanently deletes ${list.size} saved results. It can't be undone.", "Clear all", vm::clearAll, { confirmClear = false }, destructive = true)
    }
}
