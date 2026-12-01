package com.yourstudio.shared.designsystem

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.SearchBar
import com.yourstudio.shared.designsystem.component.filterNumeric
import com.yourstudio.shared.designsystem.theme.PortfolioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ComponentsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun numericFilter() {
        assertEquals("12.5", filterNumeric("1a2.5.6x".replace("6", "")))
        assertEquals("125", filterNumeric("1.2.5", allowDecimal = false))
        assertEquals("-3", filterNumeric("-3", allowNegative = true))
        assertEquals("3", filterNumeric("-3"))
    }

    @Test fun numberInputRejectsLetters() {
        var value = ""
        compose.setContent {
            var v by remember { mutableStateOf("") }
            PortfolioTheme { NumberInput(v, { v = it; value = it }, "Amount") }
        }
        compose.onNodeWithText("Amount").performTextInput("12abc.5")
        assertEquals("12.5", value)
    }

    @Test fun searchBarClearButtonEmptiesQuery() {
        var query = "loan"
        compose.setContent { PortfolioTheme { SearchBar(query, { query = it }) } }
        compose.onNodeWithContentDescription("Clear search").performClick()
        assertEquals("", query)
    }

    @Test fun confirmationDialogConfirms() {
        var confirmed = false
        compose.setContent { PortfolioTheme { ConfirmationDialog("Delete?", "Gone forever", "Delete", { confirmed = true }, {}, destructive = true) } }
        compose.onNodeWithText("Delete").performClick()
        assertEquals(true, confirmed)
    }
}
