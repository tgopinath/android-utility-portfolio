package com.yourstudio.shared.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.yourstudio.shared.designsystem.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val onboardingCompleted: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val analyticsEnabled: Boolean = true,
    val use24HourClock: Boolean = false,
    /** Unlocked through Google Play Billing once it is configured; never set by the app itself. */
    val premiumPurchased: Boolean = false,
    /** Epoch millis until which ads are switched off after the user chose to watch a rewarded ad. */
    val adFreeUntil: Long = 0L,
    val languageTag: String = "",
) {
    fun adsDisabled(now: Long = System.currentTimeMillis()) = premiumPurchased || adFreeUntil > now
}

@Singleton
class UserPreferencesRepository @Inject constructor(private val store: DataStore<Preferences>) {

    private object Keys {
        val theme = stringPreferencesKey("theme_mode")
        val onboarding = booleanPreferencesKey("onboarding_completed")
        val notifications = booleanPreferencesKey("notifications_enabled")
        val analytics = booleanPreferencesKey("analytics_enabled")
        val clock24 = booleanPreferencesKey("use_24h_clock")
        val premium = booleanPreferencesKey("premium_purchased")
        val adFreeUntil = longPreferencesKey("ad_free_until")
        val language = stringPreferencesKey("language_tag")
    }

    val preferences: Flow<UserPreferences> = store.data
        // A corrupt or unreadable file falls back to defaults instead of crashing the app.
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            UserPreferences(
                themeMode = p[Keys.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
                onboardingCompleted = p[Keys.onboarding] ?: false,
                notificationsEnabled = p[Keys.notifications] ?: true,
                analyticsEnabled = p[Keys.analytics] ?: true,
                use24HourClock = p[Keys.clock24] ?: false,
                premiumPurchased = p[Keys.premium] ?: false,
                adFreeUntil = p[Keys.adFreeUntil] ?: 0L,
                languageTag = p[Keys.language] ?: "",
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) = store.edit { it[Keys.theme] = mode.name }
    suspend fun setOnboardingCompleted(done: Boolean = true) = store.edit { it[Keys.onboarding] = done }
    suspend fun setNotificationsEnabled(enabled: Boolean) = store.edit { it[Keys.notifications] = enabled }
    suspend fun setAnalyticsEnabled(enabled: Boolean) = store.edit { it[Keys.analytics] = enabled }
    suspend fun setUse24HourClock(enabled: Boolean) = store.edit { it[Keys.clock24] = enabled }
    suspend fun setPremiumPurchased(purchased: Boolean) = store.edit { it[Keys.premium] = purchased }
    suspend fun grantAdFreeUntil(epochMillis: Long) = store.edit { it[Keys.adFreeUntil] = epochMillis }
    suspend fun setLanguageTag(tag: String) = store.edit { it[Keys.language] = tag }

    /** Part of "Delete all my data": resets every preference to its default. */
    suspend fun clear() = store.edit { it.clear() }
}
