package com.yourstudio.lifeorganizer

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.yourstudio.lifeorganizer.tools.LifeOrganizerTools
import com.yourstudio.lifeorganizer.tools.PasswordScreen
import com.yourstudio.lifeorganizer.tools.QrGeneratorScreen
import com.yourstudio.lifeorganizer.tools.QrRenderer
import com.yourstudio.lifeorganizer.tools.QrViewModel
import com.yourstudio.lifeorganizer.tools.TextCounterScreen
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.tool.ToolDefinition
import com.yourstudio.shared.core.tool.ToolSearch
import com.yourstudio.shared.designsystem.theme.PortfolioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class Host(override val tool: ToolDefinition) : ToolHost {
    override val restoredPayload: String? = null
    override fun saveToHistory(summary: String, detail: String, payload: String, announce: Boolean) {}
    override fun copy(label: String, text: String) {}
    override fun share(text: String, subject: String?) {}
    override fun toast(message: String) {}
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UiTest {
    @get:Rule val compose = createComposeRule()
    private fun tool(id: String) = LifeOrganizerTools.all.first { it.id == id }

    @Test fun catalogueHasFifteenUniqueTools() = assertEquals(15, LifeOrganizerTools.all.map { it.id }.toSet().size)

    @Test fun searchAliases() {
        assertEquals("qrscan", ToolSearch.search(LifeOrganizerTools.all, "barcode").first().id)
        assertEquals("todo", ToolSearch.search(LifeOrganizerTools.all, "deadline").first().id)
        assertEquals("grocery", ToolSearch.search(LifeOrganizerTools.all, "kirana").first().id)
        assertEquals("voice", ToolSearch.search(LifeOrganizerTools.all, "record").first().id)
    }

    @Test fun textCounterUpdatesAsYouType() {
        compose.setContent { PortfolioTheme { TextCounterScreen(Host(tool("textcount"))) } }
        compose.onNodeWithText("Paste or type text").performTextInput("One two three. Four!")
        compose.onAllNodesWithText("4")[0].assertExists()
    }

    @Test fun passwordCopyDisabledWithNoCharacterTypes() {
        compose.setContent { PortfolioTheme { PasswordScreen(Host(tool("password"))) } }
        listOf("Uppercase (A–Z)", "Lowercase (a–z)", "Numbers (0–9)", "Symbols (!@#…)").forEach { compose.onNodeWithText(it).performScrollTo().performClick() }
        // Rows toggle via their switches; tap the switches directly if the text isn't clickable.
        compose.onNodeWithText("Choose at least one character type").assertExists()
        compose.onNodeWithText("Copy").assertIsNotEnabled()
    }

    @Test fun qrRendersWithQuietZoneAndContrast() {
        val bmp = QrRenderer.bitmap("https://example.com", 300, android.graphics.Color.BLACK, android.graphics.Color.WHITE)
        assertTrue(bmp.width >= 300)
        assertEquals(android.graphics.Color.WHITE, bmp.getPixel(2, 2)) // margin is background
        assertTrue(QrRenderer.contrast(androidx.compose.ui.graphics.Color.Black, androidx.compose.ui.graphics.Color.White) > 20)
    }
}
