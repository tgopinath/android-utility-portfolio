package com.yourstudio.calculatorhub

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.yourstudio.calculatorhub.tools.BasicCalculatorScreen
import com.yourstudio.calculatorhub.tools.CalculatorHubTools
import com.yourstudio.calculatorhub.tools.EmiScreen
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.tool.ToolDefinition
import com.yourstudio.shared.designsystem.theme.PortfolioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class FakeHost(override val tool: ToolDefinition, override val restoredPayload: String? = null) : ToolHost {
    val saved = mutableListOf<String>()
    val copied = mutableListOf<String>()
    override fun saveToHistory(summary: String, detail: String, payload: String, announce: Boolean) { saved += summary }
    override fun copy(label: String, text: String) { copied += text }
    override fun share(text: String, subject: String?) {}
    override fun toast(message: String) {}
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BasicCalculatorUiTest {
    @get:Rule val compose = createComposeRule()
    private fun tool(id: String) = CalculatorHubTools.all.first { it.id == id }

    @Test fun keypadCalculatesAndSavesHistory() {
        val host = FakeHost(tool("basic"))
        compose.setContent { PortfolioTheme { BasicCalculatorScreen(host) } }
        listOf("1", "2", "Plus", "3", "Multiply", "4").forEach { compose.onNodeWithContentDescription(it).performClick() }
        compose.onNodeWithText("= 24").assertExists()
        compose.onNodeWithContentDescription("Equals").performClick()
        compose.onNodeWithContentDescription("Expression 24").assertExists()
        assertEquals(listOf("12+3×4 = 24"), host.saved)
        compose.onNodeWithContentDescription("Copy result").performClick()
        assertEquals("24", host.copied.single())
    }

    @Test fun divideByZeroShowsError() {
        compose.setContent { PortfolioTheme { BasicCalculatorScreen(FakeHost(tool("basic"))) } }
        listOf("8", "Divide", "0", "Equals").forEach { compose.onNodeWithContentDescription(it).performClick() }
        compose.onNodeWithText("Can't divide by zero").assertExists()
    }

    @Test fun emiValidatesThenCalculates() {
        compose.setContent { PortfolioTheme { EmiScreen(FakeHost(tool("emi"))) } }
        compose.onNodeWithText("Calculate").performClick()
        compose.onNodeWithText("Enter loan amount").assertExists()
        compose.onNodeWithText("Loan amount").performTextInput("1000000")
        compose.onNodeWithText("Interest rate (per year)").performTextInput("9")
        compose.onNodeWithText("Tenure in years").performTextInput("20")
        compose.onNodeWithText("Calculate").performClick()
        compose.onNodeWithText("₹8,997.26").assertExists()
    }

    @Test fun restoresInputsFromHistory() {
        val host = FakeHost(tool("emi"), restoredPayload = """{"amount":"12000","rate":"0","tenure":"12","years":false}""")
        compose.setContent { PortfolioTheme { EmiScreen(host) } }
        compose.onNodeWithText("₹1,000.00").assertExists()
        assertTrue(host.saved.isEmpty())
    }
}
