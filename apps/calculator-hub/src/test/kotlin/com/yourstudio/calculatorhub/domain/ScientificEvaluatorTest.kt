package com.yourstudio.calculatorhub.domain

import com.yourstudio.calculatorhub.tools.ScientificInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ScientificEvaluatorTest {
    private fun ev(s: String, angle: AngleMode = AngleMode.DEG, ans: Double = 0.0) = ScientificEvaluator.evaluate(s, angle, ans)
    private fun eq(expected: Double, s: String, angle: AngleMode = AngleMode.DEG) = assertEquals(s, expected, ev(s, angle), 1e-10)
    private fun err(s: String, msg: String? = null) {
        val e = assertThrows(CalcException::class.java) { ev(s) }
        if (msg != null) assertEquals(msg, e.message)
    }

    @Test fun precedenceAndAssociativity() {
        eq(14.0, "2+3×4")
        eq(20.0, "(2+3)×4")
        eq(512.0, "2^3^2")          // right-associative
        eq(-4.0, "−2^2")            // unary minus binds looser than ^
        eq(4.0, "(−2)^2")
        eq(0.5, "2^−1")
        eq(2.0, "10−4−4")           // left-associative
        eq(1.0, "8÷4÷2")
        eq(5.0, "−−5")
    }

    @Test fun implicitMultiplicationAndConstants() {
        eq(2 * Math.PI, "2π")
        eq(12.0, "3(4)")
        eq(6.0, "(2)(3)")
        eq(Math.E, "e")
        eq(1.0, "2sin(30)")
        eq(Math.PI * Math.PI, "pi×π")
    }

    @Test fun trigInDegreesIsExactAtKeyAngles() {
        eq(0.5, "sin(30)")
        eq(0.0, "sin(180)")
        eq(-1.0, "sin(270)")
        eq(0.0, "cos(90)")
        eq(0.5, "cos(60)")
        eq(1.0, "tan(45)")
        eq(30.0, "asin(0.5)")
        eq(45.0, "atan(1)")
        eq(60.0, "acos(0.5)")
        err("tan(90)", "tan is undefined here")
        err("asin(2)")
    }

    @Test fun trigInRadians() {
        eq(0.0, "sin(π)", AngleMode.RAD)
        eq(-1.0, "cos(π)", AngleMode.RAD)
        eq(1.0, "sin(π÷2)", AngleMode.RAD)
        eq(Math.PI / 4, "atan(1)", AngleMode.RAD)
    }

    @Test fun logsRootsPowers() {
        eq(3.0, "log(1000)")
        eq(1.0, "ln(e)")
        eq(10.0, "log2(1024)")
        eq(12.0, "sqrt(144)")
        eq(12.0, "√144")
        eq(3.0, "cbrt(27)")
        eq(-2.0, "(−8)^(1÷3)")     // real odd root of a negative
        eq(2.0, "root(16,4)")
        eq(1024.0, "2^10")
        eq(81.0, "9²")
        eq(Math.exp(2.0), "exp(2)")
        eq(1500.0, "1.5E3")
        err("ln(0)", "Log needs a number above 0")
        err("sqrt(−4)", "Not a real number")
    }

    @Test fun factorialCombinationsPercent() {
        eq(120.0, "5!")
        eq(1.0, "0!")
        eq(3628800.0, "10!")
        eq(10.0, "nCr(5,2)")
        eq(20.0, "nPr(5,2)")
        eq(0.25, "25%")
        err("2.5!", "Factorial needs a whole number, 0 or more")
        err("171!", "Number too large")
    }

    @Test fun errorsAndAutoClosingBrackets() {
        eq(5.0, "(2+3")             // closed automatically
        eq(1.0, "sin(90")
        err("5÷0", "Can't divide by zero")
        err("2+", "Incomplete calculation")
        err("()", "Empty brackets")
        err("2)", "Too many closing brackets")
        err("", "Enter a calculation")
        err("foo(2)")
        err("x+1", "x can only be used in the graph plotter")
    }

    @Test fun ansAndFloatingPointCleanUp() {
        assertEquals(15.0, ev("Ans×3", ans = 5.0), 0.0)
        assertEquals("0.3", ScientificEvaluator.format(ev("0.1+0.2")))
        assertEquals("0.5", ScientificEvaluator.format(ev("cos(60)")))
        assertEquals("1.2E20", ScientificEvaluator.format(1.2e20))
        assertEquals("-42", ScientificEvaluator.format(-42.0))
        assertEquals("3.14159265359", ScientificEvaluator.format(Math.PI))
    }

    @Test fun memoryKeys() {
        val m = CalculatorMemory().plus(10.0).plus(5.0).minus(3.0)
        assertEquals(12.0, m.value, 0.0)
        assertTrue(m.set)
        assertEquals(CalculatorMemory(), m.clear())
    }

    @Test fun backspaceRemovesWholeFunctionNames() {
        assertEquals("2+", ScientificInput.backspace("2+sin("))
        assertEquals("3×", ScientificInput.backspace("3×Ans"))
        assertEquals("12", ScientificInput.backspace("123"))
        assertEquals(2, ScientificInput.openBrackets("sin(cos(1"))
    }

    @Test fun graphSamplingBreaksAtAsymptotesAndHoles() {
        val sq = ScientificEvaluator.compile("x^2", allowX = true)
        val segs = GraphMath.sample(sq, -2.0, 2.0, 40, AngleMode.RAD)
        assertEquals(1, segs.size)
        assertEquals(4.0, segs[0].maxOf { it.y }, 1e-9)
        assertEquals(0.0, segs[0].minOf { it.y }, 1e-9)
        // 1/x is undefined at 0 and jumps from −∞ to +∞: two pieces, no vertical line.
        val inv = ScientificEvaluator.compile("1÷x", allowX = true)
        assertEquals(2, GraphMath.sample(inv, -1.0, 1.0, 100, AngleMode.RAD, -10.0, 10.0).size)
        // sqrt(x) only exists for x ≥ 0.
        val root = GraphMath.sample(ScientificEvaluator.compile("sqrt(x)", allowX = true), -4.0, 4.0, 80, AngleMode.RAD)
        assertTrue(root.flatten().all { it.x >= 0 })
        assertEquals(2.0, GraphMath.gridStep(16.0), 0.0)
        assertEquals(0.5, GraphMath.gridStep(4.0), 0.0)
    }
}
