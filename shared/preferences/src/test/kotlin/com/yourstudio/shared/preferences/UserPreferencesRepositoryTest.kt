package com.yourstudio.shared.preferences

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.yourstudio.shared.designsystem.theme.ThemeMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UserPreferencesRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun repo(scope: TestScope) = UserPreferencesRepository(
        PreferenceDataStoreFactory.create(scope = scope.backgroundScope) { tmp.newFile("prefs.preferences_pb") },
    )

    @Test fun defaults() = runTest(UnconfinedTestDispatcher()) {
        val p = repo(this).preferences.first()
        assertEquals(ThemeMode.SYSTEM, p.themeMode)
        assertFalse(p.onboardingCompleted)
        assertFalse(p.adsDisabled())
    }

    @Test fun writesPersist() = runTest(UnconfinedTestDispatcher()) {
        val r = repo(this)
        r.setThemeMode(ThemeMode.DARK)
        r.setOnboardingCompleted()
        r.grantAdFreeUntil(System.currentTimeMillis() + 60_000)
        val p = r.preferences.first()
        assertEquals(ThemeMode.DARK, p.themeMode)
        assertTrue(p.onboardingCompleted)
        assertTrue(p.adsDisabled())
        r.clear()
        assertEquals(UserPreferences(), r.preferences.first())
    }

    @Test fun expiredRewardDoesNotDisableAds() =
        assertFalse(UserPreferences(adFreeUntil = 1000).adsDisabled(now = 2000))
}
