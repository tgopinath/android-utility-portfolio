package com.yourstudio.calculatorhub.domain

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

sealed interface EvalResult {
    data class Value(val value: BigDecimal) : EvalResult
    data class Error(val message: String) : EvalResult
}

/**
 * Evaluates calculator input such as "12.5+3×4−10%" with exact decimal arithmetic
 * (no 0.1+0.2 floating-point errors). × and ÷ bind tighter than + and −.
 *
 * Percent follows the convention of pocket calculators:
 *  - "200+10%"  -> 220  (10% of the left operand)
 *  - "200×10%"  -> 20   (10% as 0.10)
 *  - "10%"      -> 0.1
 */
object ExpressionEvaluator {
    private val MC = MathContext(34, RoundingMode.HALF_EVEN)
    /** Beyond this the result is reported as too large rather than shown in a huge scale. */
    private val LIMIT = BigDecimal("1e30")

    const val PLUS = '+'
    const val MINUS = '−'
    const val TIMES = '×'
    const val DIVIDE = '÷'
    const val PERCENT = '%'
    val OPERATORS = setOf(PLUS, MINUS, TIMES, DIVIDE)

    fun evaluate(input: String): EvalResult {
        val tokens = try { tokenize(normalize(input)) } catch (e: IllegalArgumentException) { return EvalResult.Error(e.message ?: "Invalid input") }
        if (tokens.isEmpty()) return EvalResult.Error("Enter a calculation")
        return try {
            val value = parseExpression(tokens)
            if (value.abs() > LIMIT) EvalResult.Error("Number too large") else EvalResult.Value(value.stripTrailingZeros())
        } catch (_: ArithmeticException) {
            EvalResult.Error("Can't divide by zero")
        } catch (e: IllegalArgumentException) {
            EvalResult.Error(e.message ?: "Invalid input")
        }
    }

    /** Formats a result for the display: plain digits, at most 12 fraction digits, no trailing zeros. */
    fun format(value: BigDecimal): String {
        val v = value.setScale(12, RoundingMode.HALF_EVEN).stripTrailingZeros()
        return if (v.signum() == 0) "0" else v.toPlainString()
    }

    private fun normalize(s: String) = s.replace('*', TIMES).replace('/', DIVIDE).replace('-', MINUS).replace(" ", "").trimEnd(*OPERATORS.toCharArray())

    private sealed interface Tok {
        data class Num(val v: BigDecimal) : Tok
        data class Op(val c: Char) : Tok
        data object Pct : Tok
    }

    private fun tokenize(s: String): List<Tok> {
        val out = mutableListOf<Tok>()
        var negateNext = false
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c.isDigit() || c == '.' -> {
                    val start = i
                    while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                    val text = s.substring(start, i)
                    require(text.count { it == '.' } <= 1 && text != ".") { "Invalid number" }
                    val v = BigDecimal(if (text.endsWith('.')) text + "0" else if (text.startsWith('.')) "0$text" else text)
                    out += Tok.Num(if (negateNext) v.negate() else v)
                    negateNext = false
                    continue
                }
                c == PERCENT -> { require(out.lastOrNull() is Tok.Num || out.lastOrNull() is Tok.Pct) { "Invalid input" }; out += Tok.Pct }
                c in OPERATORS -> {
                    val prev = out.lastOrNull()
                    if (c == MINUS && (prev == null || prev is Tok.Op) && !negateNext) {
                        negateNext = true // unary minus: "−5", "3×−2", "5−−3"
                    } else {
                        require(prev != null && prev !is Tok.Op && !negateNext) { "Invalid input" }
                        out += Tok.Op(c)
                    }
                }
                else -> throw IllegalArgumentException("Invalid character")
            }
            i++
        }
        require(!negateNext) { "Invalid input" }
        return out
    }

    // expression := term ((+|−) term)* ; term := factor ((×|÷) factor)* ; factor := number %*
    private fun parseExpression(tokens: List<Tok>): BigDecimal {
        var pos = 0
        fun factor(leftForPercent: BigDecimal?, additive: Boolean): BigDecimal {
            val t = tokens.getOrNull(pos++) as? Tok.Num ?: throw IllegalArgumentException("Invalid input")
            var v = t.v
            while (tokens.getOrNull(pos) == Tok.Pct) {
                pos++
                v = if (additive && leftForPercent != null) leftForPercent.multiply(v, MC).divide(BigDecimal(100), MC) else v.divide(BigDecimal(100), MC)
            }
            return v
        }
        fun term(leftOfAdditive: BigDecimal?): BigDecimal {
            // A percent directly after + or − refers to the running total, but only when it is the whole term.
            val single = tokens.getOrNull(pos + 1) == Tok.Pct && tokens.getOrNull(pos + 2).let { it == null || (it is Tok.Op && it.c !in setOf(TIMES, DIVIDE)) }
            var v = factor(leftOfAdditive, additive = leftOfAdditive != null && single)
            while (true) {
                val op = tokens.getOrNull(pos) as? Tok.Op ?: break
                if (op.c != TIMES && op.c != DIVIDE) break
                pos++
                val rhs = factor(null, additive = false)
                v = if (op.c == TIMES) v.multiply(rhs, MC) else {
                    if (rhs.signum() == 0) throw ArithmeticException("div0")
                    v.divide(rhs, MC)
                }
            }
            return v
        }
        var acc = term(null)
        while (pos < tokens.size) {
            val op = tokens[pos++] as? Tok.Op ?: throw IllegalArgumentException("Invalid input")
            val rhs = term(acc)
            acc = if (op.c == PLUS) acc.add(rhs, MC) else acc.subtract(rhs, MC)
        }
        return acc
    }
}
