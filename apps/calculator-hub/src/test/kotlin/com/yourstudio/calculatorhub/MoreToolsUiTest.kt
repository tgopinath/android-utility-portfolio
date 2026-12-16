package com.yourstudio.calculatorhub

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.yourstudio.calculatorhub.tools.CalculatorHubTools
import com.yourstudio.calculatorhub.tools.FuelScreen
import com.yourstudio.calculatorhub.tools.SalaryScreen
import com.yourstudio.calculatorhub.tools.UnitConverterScreen
import com.yourstudio.calculatorhub.tools.ScientificScreen
import com.yourstudio.calculatorhub.tools.SipScreen
import com.yourstudio.calculatorhub.tools.RomanScreen
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.tool.ToolDefinition
import com.yourstudio.shared.core.tool.ToolSearch
import com.yourstudio.shared.designsystem.theme.PortfolioTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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

    @Test fun catalogueHasAllFiftyTwoTools() = assertEquals(52, CalculatorHubTools.all.map { it.id }.toSet().size)

    @Test fun everyNewToolHasAScreen() {
        val ids = listOf("ppf", "swp", "stepup", "loanamount", "breakeven", "unitprice", "bodyfat", "idealweight", "pace",
            "fraction", "ratio", "prime", "area", "volume", "pythagoras", "ohm", "download", "paint")
        var current by androidx.compose.runtime.mutableStateOf(ids.first())
        compose.setContent { PortfolioTheme { val t = tool(current); com.yourstudio.calculatorhub.tools.CalculatorHubContent.Content(t.id, Host(t)) } }
        ids.forEach { id ->
            current = id
            compose.waitForIdle()
            compose.onNodeWithText(tool(id).description).assertExists()
        }
    }

    @Test fun ppfFormRestores() {
        compose.setContent { PortfolioTheme { com.yourstudio.calculatorhub.tools.PpfScreen(Host(tool("ppf"), """{"yearly":"150000","rate":"7.1","years":"15"}""")) } }
        compose.onNodeWithText("₹40,68,209").assertExists()
    }

    @Test fun fractionFormCalculates() {
        compose.setContent { PortfolioTheme { com.yourstudio.calculatorhub.tools.FractionScreen(Host(tool("fraction"), """{"op":"+","a":"1/2","b":"1/3"}""")) } }
        compose.onNodeWithText("1 1/2").assertDoesNotExist(); compose.onNodeWithText("0.83333333").assertExists()
    }

    @Test fun pythagorasNeedsTwoSides() {
        compose.setContent { PortfolioTheme { com.yourstudio.calculatorhub.tools.PythagorasScreen(Host(tool("pythagoras"), """{"a":"3","b":"4","c":""}""")) } }
        compose.onNodeWithText("3 · 4 · 5").assertExists()
    }

    @Test fun searchAliases() {
        assertEquals("emi", ToolSearch.search(CalculatorHubTools.all, "loan").first().id)
        assertEquals("age", ToolSearch.search(CalculatorHubTools.all, "birthday").first().id)
        assertEquals("fuel", ToolSearch.search(CalculatorHubTools.all, "petrol").first().id)
        assertEquals("salary", ToolSearch.search(CalculatorHubTools.all, "in hand").first().id)
        assertEquals("currency", ToolSearch.search(CalculatorHubTools.all, "dollar").first().id)
        assertEquals("scientific", ToolSearch.search(CalculatorHubTools.all, "sin").first().id)
        assertEquals("sip", ToolSearch.search(CalculatorHubTools.all, "mutual fund").first().id)
        assertEquals("fd", ToolSearch.search(CalculatorHubTools.all, "fixed deposit").first().id)
        assertEquals("ppf", ToolSearch.search(CalculatorHubTools.all, "provident").first().id)
        assertEquals("ohm", ToolSearch.search(CalculatorHubTools.all, "resistance").first().id)
        assertEquals("pace", ToolSearch.search(CalculatorHubTools.all, "marathon").first().id)
    }

    @Test fun scientificKeypadEvaluates() {
        compose.setContent { PortfolioTheme { ScientificScreen(Host(tool("scientific"))) } }
        compose.onNodeWithContentDescription("Square root").performClick()
        compose.onNodeWithText("8").performClick(); compose.onNodeWithText("1").performClick()
        compose.onNodeWithContentDescription("Equals").performClick()
        compose.onNodeWithContentDescription("Expression 9").assertExists()
    }

    @Test fun sipFormCalculatesAndRestores() {
        compose.setContent { PortfolioTheme { SipScreen(Host(tool("sip"), """{"monthly":"5000","rate":"12","years":"10"}""")) } }
        compose.onNodeWithText("₹11,61,695").assertExists()
    }

    @Test fun formShowsFriendlyErrors() {
        compose.setContent { PortfolioTheme { RomanScreen(Host(tool("roman"))) } }
        compose.onNodeWithText("Convert").performScrollTo().performClick()
        compose.onNodeWithText("Enter number (1 to 3999)").assertExists()
    }

    @Test fun frankfurterV2KeepsCurrenciesOnly() {
        val currencies = """[{"iso_code":"INR","name":"Indian Rupee","type":"currency"},{"iso_code":"AED","name":"UAE Dirham","type":"currency"},
            {"iso_code":"BTC","name":"Bitcoin","type":"crypto"},{"iso_code":"XAU","name":"Gold","type":"metal"},{"iso_code":"EUR","name":"Euro","type":"currency"}]"""
        val rates = """[{"date":"2026-12-14","base":"EUR","quote":"INR","rate":98.5},{"date":"2026-12-15","base":"EUR","quote":"AED","rate":3.95},
            {"date":"2026-12-15","base":"EUR","quote":"BTC","rate":0.00001},{"date":"2026-12-15","base":"EUR","quote":"XAU","rate":0.0003}]"""
        val t = com.yourstudio.calculatorhub.data.FrankfurterProvider.parse(currencies, rates)
        assertEquals(setOf("EUR", "INR", "AED"), t.perBase.keys)
        assertEquals("2026-12-15", t.date)
        assertEquals("UAE Dirham", t.names["AED"])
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
