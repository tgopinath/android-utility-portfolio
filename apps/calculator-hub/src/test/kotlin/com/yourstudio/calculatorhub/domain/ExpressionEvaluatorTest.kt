package com.yourstudio.calculatorhub.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class ExpressionEvaluatorTest {
    private fun eval(s: String): String = when (val r = ExpressionEvaluator.evaluate(s)) {
        is EvalResult.Value -> ExpressionEvaluator.format(r.value)
        is EvalResult.Error -> "ERR:" + r.message
    }

    @Test fun arithmetic() {
        assertEquals("7", eval("3+4"))
        assertEquals("-1", eval("3−4"))
        assertEquals("12", eval("3×4"))
        assertEquals("0.75", eval("3÷4"))
    }

    @Test fun precedence() {
        assertEquals("14", eval("2+3×4"))
        assertEquals("-10", eval("2−3×4"))
        assertEquals("5", eval("10÷4×2"))
    }

    @Test fun exactDecimals() {
        assertEquals("0.3", eval("0.1+0.2"))
        assertEquals("0.333333333333", eval("1÷3"))
        assertEquals("1", eval("1÷3×3"))
    }

    @Test fun divideByZero() = assertEquals("ERR:Can't divide by zero", eval("5÷0"))

    @Test fun negatives() {
        assertEquals("-5", eval("−5"))
        assertEquals("-6", eval("3×−2"))
        assertEquals("8", eval("5−−3"))
        assertEquals("-0.05", eval("−5%"))
    }

    @Test fun percent() {
        assertEquals("220", eval("200+10%"))
        assertEquals("180", eval("200−10%"))
        assertEquals("20", eval("200×10%"))
        assertEquals("0.1", eval("10%"))
        assertEquals("2000", eval("200÷10%"))
    }

    @Test fun trailingOperatorIgnored() = assertEquals("5", eval("5+"))

    @Test fun invalidInput() {
        assertTrue(eval("5++3").startsWith("ERR"))
        assertTrue(eval("1.2.3").startsWith("ERR"))
        assertTrue(eval("%5").startsWith("ERR"))
        assertTrue(eval("").startsWith("ERR"))
    }

    @Test fun largeValues() {
        assertEquals("999999999999999999999", eval("999999999999999999998+1"))
        assertEquals("ERR:Number too large", eval("1000000000000000×1000000000000000×10"))
    }

    @Test fun asciiOperatorsAccepted() = assertEquals(BigDecimal("6"), (ExpressionEvaluator.evaluate("2*3") as EvalResult.Value).value)
}
