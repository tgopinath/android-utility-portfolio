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
