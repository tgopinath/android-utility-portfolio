package com.yourstudio.calculatorhub

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.yourstudio.calculatorhub.tools.CalculatorHubTools
import com.yourstudio.calculatorhub.tools.FuelScreen
import com.yourstudio.calculatorhub.tools.SalaryScreen
import com.yourstudio.calculatorhub.tools.UnitConverterScreen
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.tool.ToolDefinition
import com.yourstudio.shared.core.tool.ToolSearch
import com.yourstudio.shared.designsystem.theme.PortfolioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class Host(override val tool: ToolDefinition, override val restoredPayload: String? = null) : ToolHost {
    override fun saveToHistory(summary: String, detail: String, payload: String, announce: Boolean) {}
    override fun copy(label: String, text: String) {}
    override fun share(text: String, subject: String?) {}
    override fun toast(message: String) {}
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MoreToolsUiTest {
    @get:Rule val compose = createComposeRule()
    private fun tool(id: String) = CalculatorHubTools.all.first { it.id == id }

    @Test fun catalogueHasAllFifteenTools() = assertEquals(15, CalculatorHubTools.all.map { it.id }.toSet().size)

    @Test fun searchAliases() {
        assertEquals("emi", ToolSearch.search(CalculatorHubTools.all, "loan").first().id)
        assertEquals("age", ToolSearch.search(CalculatorHubTools.all, "birthday").first().id)
        assertEquals("fuel", ToolSearch.search(CalculatorHubTools.all, "petrol").first().id)
        assertEquals("salary", ToolSearch.search(CalculatorHubTools.all, "in hand").first().id)
        assertEquals("currency", ToolSearch.search(CalculatorHubTools.all, "dollar").first().id)
    }

    @Test fun unitConverterDefaultsConvertImmediately() {
        compose.setContent { PortfolioTheme { UnitConverterScreen(Host(tool("units"))) } }
        compose.onNodeWithText("3.280839895 ft").assertExists() // default Metre → Foot
    }

    @Test fun fuelValidatesAndCalculates() {
        compose.setContent { PortfolioTheme { FuelScreen(Host(tool("fuel"))) } }
        compose.onNodeWithText("Calculate").performScrollTo().performClick()
        compose.onNodeWithText("Enter distance").assertExists()
        compose.onNodeWithText("Distance (one way)").performTextInput("300")
        compose.onNodeWithText("Mileage").performTextInput("15")
        compose.onNodeWithText("Fuel price per litre").performTextInput("100")
        compose.onNodeWithText("Calculate").performScrollTo().performClick()
        compose.onNodeWithText("₹2,000.00").assertExists()
    }

    @Test fun salaryRestoredFromHistory() {
        val payload = """{"annual":false,"basic":"40000","hra":"16000","other":"24000","pf":true,"pfCap":false,"pt":"200","od":"","tax":"None","tds":""}"""
        compose.setContent { PortfolioTheme { SalaryScreen(Host(tool("salary"), payload)) } }
        compose.onNodeWithText("₹75,000.00").assertExists()
    }
}
