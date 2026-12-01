package com.yourstudio.shared.core.tool

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector

/** A group shown as a filter chip on the dashboard. */
@Immutable
data class ToolCategory(val id: String, val label: String)

/**
 * One utility inside an app. Only tools whose screen is fully implemented are registered,
 * so every entry on the dashboard opens a working screen.
 */
@Immutable
data class ToolDefinition(
    val id: String,
    val title: String,
    val description: String,
    val category: ToolCategory,
    val icon: ImageVector,
    /** Extra words people type when they mean this tool ("loan" -> EMI). */
    val keywords: List<String> = emptyList(),
    val featured: Boolean = false,
)
