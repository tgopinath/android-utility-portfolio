package com.yourstudio.shared.commonui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yourstudio.shared.analytics.Analytics
import com.yourstudio.shared.core.AppInfo
import com.yourstudio.shared.core.tool.ToolCategory
import com.yourstudio.shared.core.tool.ToolDefinition
import com.yourstudio.shared.core.tool.ToolSearch
import com.yourstudio.shared.database.HistoryEntryEntity
import com.yourstudio.shared.database.HistoryRepository
import com.yourstudio.shared.database.ToolUsageRepository
import com.yourstudio.shared.designsystem.theme.ThemeMode
import com.yourstudio.shared.notifications.ReminderScheduler
import com.yourstudio.shared.preferences.UserPreferences
import com.yourstudio.shared.preferences.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Optional
import javax.inject.Inject

@HiltViewModel
class AppViewModel @Inject constructor(
    private val preferences: UserPreferencesRepository,
    analytics: Analytics,
) : ViewModel() {
    /** Null while DataStore is loading, so the first frame never flashes onboarding. */
    val prefs: StateFlow<UserPreferences?> = preferences.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch { preferences.preferences.collect { analytics.setCollectionEnabled(it.analyticsEnabled) } }
    }

    fun completeOnboarding() = viewModelScope.launch { preferences.setOnboardingCompleted() }
}

data class HomeState(
    val query: String = "",
    val category: ToolCategory? = null,
    val results: List<ToolDefinition> = emptyList(),
    val featured: List<ToolDefinition> = emptyList(),
    val recents: List<ToolDefinition> = emptyList(),
    val favorites: List<ToolDefinition> = emptyList(),
    val favoriteIds: Set<String> = emptySet(),
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val app: AppInfo,
    private val usage: ToolUsageRepository,
) : ViewModel() {
    private val query = MutableStateFlow("")
    private val category = MutableStateFlow<ToolCategory?>(null)

    val state: StateFlow<HomeState> = combine(query, category, usage.favoriteIds, usage.recentIds(8)) { q, c, favs, recents ->
        val byId = app.tools.associateBy { it.id }
        HomeState(
            query = q,
            category = c,
            results = ToolSearch.search(app.tools, q, c),
            featured = app.tools.filter { it.featured },
            recents = recents.mapNotNull(byId::get),
            favorites = favs.mapNotNull(byId::get),
            favoriteIds = favs.toSet(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState(results = app.tools, featured = app.tools.filter { it.featured }))

    fun setQuery(q: String) { query.value = q }
    fun setCategory(c: ToolCategory?) { category.value = c }
    fun toggleFavorite(toolId: String, favorite: Boolean) = viewModelScope.launch { usage.setFavorite(toolId, favorite) }
    fun clearRecents() = viewModelScope.launch { usage.clearRecents() }
}

@HiltViewModel
class HistoryViewModel @Inject constructor(private val history: HistoryRepository) : ViewModel() {
    val query = MutableStateFlow("")
    val entries: StateFlow<List<HistoryEntryEntity>?> = combine(history.all, query) { all, q ->
        if (q.isBlank()) all else all.filter { it.summary.contains(q, true) || it.detail.contains(q, true) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun delete(id: Long) = viewModelScope.launch { history.delete(id) }
    fun clearAll() = viewModelScope.launch { history.clearAll() }
}

@HiltViewModel
class ToolViewModel @Inject constructor(
    private val usage: ToolUsageRepository,
    private val history: HistoryRepository,
    private val analytics: Analytics,
) : ViewModel() {
    val restored = MutableStateFlow<String?>(null)

    fun opened(toolId: String, historyId: Long?) = viewModelScope.launch {
        usage.markUsed(toolId)
        analytics.toolOpened(toolId)
        if (historyId != null) restored.value = history.get(historyId)?.payload
    }

    fun isFavorite(toolId: String) = usage.favoriteIds.map { toolId in it }
    fun setFavorite(toolId: String, fav: Boolean) = viewModelScope.launch { usage.setFavorite(toolId, fav) }
    fun save(toolId: String, summary: String, detail: String, payload: String) =
        viewModelScope.launch { history.save(toolId, summary, detail, payload) }
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferences: UserPreferencesRepository,
    private val usage: ToolUsageRepository,
    private val history: HistoryRepository,
    private val scheduler: ReminderScheduler,
    private val eraser: Optional<AppDataEraser>,
) : ViewModel() {
    val prefs = preferences.preferences.stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    fun setTheme(mode: ThemeMode) = viewModelScope.launch { preferences.setThemeMode(mode) }
    fun setNotifications(enabled: Boolean) = viewModelScope.launch {
        preferences.setNotificationsEnabled(enabled)
        if (!enabled) scheduler.cancelAll()
    }
    fun setAnalytics(enabled: Boolean) = viewModelScope.launch { preferences.setAnalyticsEnabled(enabled) }
    fun set24h(enabled: Boolean) = viewModelScope.launch { preferences.setUse24HourClock(enabled) }

    /** Deletes everything this app stored on the device. Onboarding is kept as done. */
    fun deleteAllData(onDone: () -> Unit) = viewModelScope.launch {
        scheduler.cancelAll()
        history.clearAll()
        usage.clearAll()
        if (eraser.isPresent) eraser.get().eraseAll()
        preferences.clear()
        preferences.setOnboardingCompleted()
        onDone()
    }
}
