package com.yourstudio.shared.commonui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.yourstudio.shared.core.AppInfo
import com.yourstudio.shared.designsystem.theme.PortfolioTheme
import com.yourstudio.shared.designsystem.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OnboardingScreenTest {
    @get:Rule val compose = createComposeRule()

    private val app = AppInfo("Test App", "Tagline", Icons.Filled.Star, Color.Blue, emptyList(), emptyList(),
        listOf("Point one"), null, null, "com.example", "1.0")

    private fun show(mode: ThemeMode, onDone: () -> Unit) = compose.setContent { PortfolioTheme(mode) { OnboardingScreen(app, onDone) } }

    @Test fun showsPrivacyPromiseAndGetStarted() {
        var done = 0
        show(ThemeMode.LIGHT) { done++ }
        compose.onNodeWithText("Your data stays on this phone").assertIsDisplayed()
        compose.onNodeWithText("Point one").assertIsDisplayed()
        compose.onNodeWithText("Get started").performScrollTo().performClick()
        assertEquals(1, done)
    }

    @Test fun skipAlsoFinishesInDarkTheme() {
        var done = 0
        show(ThemeMode.DARK) { done++ }
        compose.onNodeWithText("Skip").performClick()
        assertEquals(1, done)
    }
}
