package com.yourstudio.shared.commonui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yourstudio.shared.ads.AdContainer
import com.yourstudio.shared.ads.AdsManager
import com.yourstudio.shared.ads.NativeAdCard
import com.yourstudio.shared.core.AppInfo
import com.yourstudio.shared.core.tool.ToolDefinition
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.IconTile
import com.yourstudio.shared.designsystem.component.SearchBar
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.component.ToolCard
import com.yourstudio.shared.designsystem.component.ToolChipCard
import com.yourstudio.shared.designsystem.theme.Portfolio

private val GridMinWidth = 320.dp

@Composable
internal fun HomeScreen(app: AppInfo, ads: AdsManager, onOpenTool: (String) -> Unit, vm: HomeViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val searching = state.query.isNotBlank() || state.category != null
    LazyVerticalGrid(
        columns = GridCells.Adaptive(GridMinWidth),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        full("brand") {
            Row(Modifier.padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTile(app.logo, app.brandColor, size = 48.dp, contentDescription = null)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(app.appName, style = MaterialTheme.typography.headlineSmall)
                    Text(app.tagline, style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
                }
            }
        }
        full("search") { SearchBar(state.query, vm::setQuery, placeholder = "Search ${app.tools.size} tools") }
        if (app.categories.size > 1) full("categories") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { CategoryChip("All", state.category == null) { vm.setCategory(null) } }
                items(app.categories, key = { it.id }) { c -> CategoryChip(c.label, state.category?.id == c.id) { vm.setCategory(if (state.category?.id == c.id) null else c) } }
            }
        }
        if (!searching) {
            if (state.recents.isNotEmpty()) {
                full("recent-title") { SectionTitle("Recently used", action = { TertiaryButton("Clear", vm::clearRecents) }) }
                full("recent") { ToolRow(state.recents, app, onOpenTool) }
            }
            if (state.favorites.isNotEmpty()) {
                full("fav-title") { SectionTitle("Favourites") }
                full("fav") { ToolRow(state.favorites, app, onOpenTool) }
            }
            if (state.featured.isNotEmpty()) {
                full("featured-title") { SectionTitle("Featured") }
                full("featured") { ToolRow(state.featured, app, onOpenTool) }
            }
            full("native-ad") { NativeAdCard(ads) }
            full("all-title") { SectionTitle("All tools") }
        }
        if (searching && state.results.isEmpty()) {
            full("no-results") { EmptyState("No matching tools", "Try another word, like a tool name or what you want to do.", icon = Icons.Outlined.SearchOff) }
        }
        items(state.results, key = { it.id }) { tool ->
            ToolCard(tool, app.brandColor, tool.id in state.favoriteIds, onOpen = { onOpenTool(tool.id) }, onToggleFavorite = { vm.toggleFavorite(tool.id, tool.id !in state.favoriteIds) })
        }
        full("banner") { AdContainer(ads, Modifier.padding(top = 8.dp)) }
    }
}

@Composable
internal fun FavoritesScreen(app: AppInfo, onOpenTool: (String) -> Unit, vm: HomeViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    if (state.favorites.isEmpty()) {
        EmptyState("No favourites yet", "Tap the star on any tool to keep it here for quick access.", icon = Icons.Outlined.StarOutline)
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(GridMinWidth),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(state.favorites, key = { it.id }) { tool ->
            ToolCard(tool, app.brandColor, true, onOpen = { onOpenTool(tool.id) }, onToggleFavorite = { vm.toggleFavorite(tool.id, false) })
        }
    }
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.full(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun ToolRow(tools: List<ToolDefinition>, app: AppInfo, onOpenTool: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(tools, key = { it.id }) { ToolChipCard(it, app.brandColor, onOpen = { onOpenTool(it.id) }) }
    }
}

@Composable
private fun CategoryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Portfolio.colors.primaryContainer),
    )
}
