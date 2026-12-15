package com.yourstudio.calculatorhub

import com.yourstudio.calculatorhub.tools.CalculatorInput
import org.junit.Assert.assertEquals
import org.junit.Test

class CalculatorInputTest {
    private fun type(keys: String) = keys.fold("") { acc, c -> CalculatorInput.append(acc, c) }

    @Test fun leadingZeroReplaced() = assertEquals("7", type("07"))
    @Test fun decimalOnlyOncePerNumber() = assertEquals("1.25+3.5", type("1.2.5+3.5"))
    @Test fun dotStartsWithZero() = assertEquals("0.5", type(".5"))
    @Test fun operatorSwap() = assertEquals("5×", type("5+×"))
    @Test fun negativeAfterTimes() = assertEquals("5×−", type("5×−"))
    @Test fun noOperatorAtStartExceptMinus() { assertEquals("", type("×")); assertEquals("−", type("−")) }
    @Test fun percentNeedsNumber() = assertEquals("5%", type("%5%"))
    @Test fun backspace() = assertEquals("12", CalculatorInput.backspace("123"))
}

class QuickCalcWidgetKeysTest {
    @org.junit.Test fun widgetKeysWorkLikeTheCalculator() {
        var state = "" to ""
        listOf("1", "2", "+", "3", "×", "2").forEach { state = com.yourstudio.calculatorhub.widget.QuickCalcKeys.press(state.first, state.second, it) }
        org.junit.Assert.assertEquals("12+3×2", state.first)
        state = com.yourstudio.calculatorhub.widget.QuickCalcKeys.press(state.first, state.second, "=")
        org.junit.Assert.assertEquals("18" to "18", state)
        state = com.yourstudio.calculatorhub.widget.QuickCalcKeys.press(state.first, state.second, "5") // new sum after "="
        org.junit.Assert.assertEquals("5", state.first)
        state = com.yourstudio.calculatorhub.widget.QuickCalcKeys.press("8÷0", "", "=")
        org.junit.Assert.assertEquals("Can't divide by zero", state.second)
        org.junit.Assert.assertEquals("" to "", com.yourstudio.calculatorhub.widget.QuickCalcKeys.press("12", "", "C"))
    }
}
