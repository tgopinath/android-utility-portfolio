package com.yourstudio.calculatorhub.domain

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.round

enum class AngleMode(val label: String) { DEG("Deg"), RAD("Rad") }

/** Thrown for any input the scientific parser can't read or evaluate. The message is shown to the user. */
class CalcException(message: String) : Exception(message)

/**
 * Parser for the scientific calculator and the graph plotter.
 *
 * Grammar (lowest to highest precedence):
 * ```
 * expr    := term (('+' | '−') term)*
 * term    := unary (('×' | '÷') unary | implicit unary)*     2π, 3(4), 2sin(30) multiply
 * unary   := ('−' | '+') unary | power                          −2^2 = −4
 * power   := postfix ('^' unary)?                               right-associative: 2^3^2 = 2^9
 * postfix := primary ('!' | '%' | '²')*
 * primary := number | π | e | Ans | x | func '(' args ')' | '(' expr ')' | '√' unary
 * ```
 * Functions: sin cos tan asin acos atan sinh cosh tanh asinh acosh atanh ln log log2 sqrt cbrt
 * abs exp floor ceil round root(x, n) nCr(n, r) nPr(n, r). Trig uses [AngleMode].
 * Brackets left open at the end are closed automatically, as on a pocket calculator.
 */
object ScientificEvaluator {
    sealed interface Node {
        fun eval(env: Env): Double
    }

    /** Values the expression can see while it is being evaluated. */
    class Env(val angle: AngleMode, val x: Double = Double.NaN, val ans: Double = 0.0)

    private data class Num(val v: Double) : Node { override fun eval(env: Env) = v }
    private data object VarX : Node { override fun eval(env: Env) = env.x }
    private data object Ans : Node { override fun eval(env: Env) = env.ans }
    private data class Neg(val a: Node) : Node { override fun eval(env: Env) = -a.eval(env) }
    private data class Bin(val op: Char, val a: Node, val b: Node) : Node {
        override fun eval(env: Env): Double {
            val l = a.eval(env); val r = b.eval(env)
            return when (op) {
                '+' -> l + r
                '-' -> l - r
                '*' -> l * r
                '/' -> if (r == 0.0) throw CalcException("Can't divide by zero") else l / r
                '^' -> power(l, r)
                else -> throw CalcException("Invalid input")
            }
        }
    }
    private data class Post(val op: Char, val a: Node) : Node {
        override fun eval(env: Env): Double {
            val v = a.eval(env)
            return when (op) {
                '!' -> factorial(v)
                '%' -> v / 100.0
                '²' -> v * v
                else -> throw CalcException("Invalid input")
            }
        }
    }
    private data class Fn(val name: String, val args: List<Node>) : Node {
        override fun eval(env: Env): Double = call(name, args.map { it.eval(env) }, env.angle)
    }

    val FUNCTIONS = mapOf(
        "sin" to 1, "cos" to 1, "tan" to 1, "asin" to 1, "acos" to 1, "atan" to 1,
        "sinh" to 1, "cosh" to 1, "tanh" to 1, "asinh" to 1, "acosh" to 1, "atanh" to 1,
        "ln" to 1, "log" to 1, "log2" to 1, "sqrt" to 1, "cbrt" to 1, "abs" to 1, "exp" to 1,
        "floor" to 1, "ceil" to 1, "round" to 1, "root" to 2, "nCr" to 2, "nPr" to 2,
    )

    /** Parses [input] once; the result can be evaluated many times (the graph plotter does). */
    fun compile(input: String, allowX: Boolean = false): Node {
        val tokens = tokenize(input, allowX)
        if (tokens.isEmpty()) throw CalcException("Enter a calculation")
        val p = Parser(tokens)
        val node = p.expr()
        if (!p.atEnd()) throw CalcException(if (p.peek() == ")") "Too many closing brackets" else "Invalid input")
        return node
    }

    /** Evaluates and checks the result is a finite real number. */
    fun evaluate(input: String, angle: AngleMode = AngleMode.DEG, ans: Double = 0.0): Double {
        val v = compile(input).eval(Env(angle, ans = ans))
        return checked(v)
    }

    fun checked(v: Double): Double = when {
        v.isNaN() -> throw CalcException("Not a real number")
        v.isInfinite() -> throw CalcException("Number too large")
        else -> if (v == -0.0) 0.0 else v
    }

    /** Up to 12 significant digits; scientific notation for very large or very small numbers. */
    fun format(v: Double): String {
        if (v == 0.0) return "0"
        val bd = BigDecimal(v).round(MathContext(12)).stripTrailingZeros()
        val a = abs(v)
        return if (a >= 1e15 || a < 1e-9) {
            val s = "%.11E".format(java.util.Locale.ROOT, bd.toDouble())
            // 1.23400000000E+20 -> 1.234E20
            val (mant, exp) = s.split('E')
            mant.trimEnd('0').trimEnd('.') + "E" + exp.toInt()
        } else bd.toPlainString()
    }

    // ---------------------------------------------------------------- maths

    private fun power(base: Double, exp: Double): Double {
        if (base < 0 && exp != floor(exp)) {
            // Odd roots of negatives are real: (−8)^(1/3) = −2.
            val inv = 1.0 / exp
            if (abs(inv - round(inv)) < 1e-9 && round(inv).toLong() % 2L != 0L) return -(-base).pow(exp)
            return Double.NaN
        }
        if (base == 0.0 && exp < 0) throw CalcException("Can't divide by zero")
        return base.pow(exp)
    }

    fun factorial(v: Double): Double {
        if (v < 0 || v != floor(v)) throw CalcException("Factorial needs a whole number, 0 or more")
        if (v > 170) throw CalcException("Number too large")
        var r = 1.0
        for (i in 2..v.toInt()) r *= i
        return r
    }

    private fun combination(n: Double, r: Double, ordered: Boolean): Double {
        if (n < 0 || r < 0 || n != floor(n) || r != floor(r)) throw CalcException("nCr and nPr need whole numbers")
        if (r > n) return 0.0
        var result = 1.0
        val k = if (ordered) r.toInt() else minOf(r, n - r).toInt()
        for (i in 0 until k) result = if (ordered) result * (n - i) else result * (n - i) / (i + 1)
        return round(result).takeIf { abs(result) < 1e15 } ?: result
    }

    private fun toRad(v: Double, angle: AngleMode) = if (angle == AngleMode.DEG) Math.toRadians(v) else v
    private fun fromRad(v: Double, angle: AngleMode) = if (angle == AngleMode.DEG) Math.toDegrees(v) else v

    /** Exact answers at multiples of 90° so sin(180°) is 0, not 1.2e-16, and tan(90°) is undefined. */
    private fun trig(name: String, v: Double, angle: AngleMode): Double {
        val deg = if (angle == AngleMode.DEG) v else null
        if (deg != null && deg % 90.0 == 0.0) {
            val q = (((deg / 90.0) % 4) + 4).toInt() % 4
            return when (name) {
                "sin" -> doubleArrayOf(0.0, 1.0, 0.0, -1.0)[q]
                "cos" -> doubleArrayOf(1.0, 0.0, -1.0, 0.0)[q]
                else -> if (q % 2 == 1) throw CalcException("tan is undefined here") else 0.0
            }
        }
        val r = toRad(v, angle)
        val out = when (name) { "sin" -> kotlin.math.sin(r); "cos" -> kotlin.math.cos(r); else -> kotlin.math.tan(r) }
        if (name == "tan" && abs(out) > 1e15) throw CalcException("tan is undefined here")
        return if (abs(out) < 1e-15) 0.0 else out
    }

    private fun call(name: String, a: List<Double>, angle: AngleMode): Double {
        val x = a[0]
        return when (name) {
            "sin", "cos", "tan" -> trig(name, x, angle)
            "asin" -> { if (x !in -1.0..1.0) throw CalcException("asin needs a value from −1 to 1"); fromRad(kotlin.math.asin(x), angle) }
            "acos" -> { if (x !in -1.0..1.0) throw CalcException("acos needs a value from −1 to 1"); fromRad(kotlin.math.acos(x), angle) }
            "atan" -> fromRad(kotlin.math.atan(x), angle)
            "sinh" -> kotlin.math.sinh(x)
            "cosh" -> kotlin.math.cosh(x)
            "tanh" -> kotlin.math.tanh(x)
            "asinh" -> kotlin.math.asinh(x)
            "acosh" -> kotlin.math.acosh(x)
            "atanh" -> kotlin.math.atanh(x)
            "ln" -> { if (x <= 0) throw CalcException("Log needs a number above 0"); kotlin.math.ln(x) }
            "log" -> { if (x <= 0) throw CalcException("Log needs a number above 0"); kotlin.math.log10(x) }
            "log2" -> { if (x <= 0) throw CalcException("Log needs a number above 0"); kotlin.math.log2(x) }
            "sqrt" -> { if (x < 0) throw CalcException("Not a real number"); kotlin.math.sqrt(x) }
            "cbrt" -> kotlin.math.cbrt(x)
            "abs" -> abs(x)
            "exp" -> kotlin.math.exp(x)
            "floor" -> floor(x)
            "ceil" -> kotlin.math.ceil(x)
            "round" -> kotlin.math.round(x)
            "root" -> { val n = a[1]; if (n == 0.0) throw CalcException("Root index can't be zero"); power(x, 1.0 / n) }
            "nCr" -> combination(x, a[1], ordered = false)
            "nPr" -> combination(x, a[1], ordered = true)
            else -> throw CalcException("Unknown function $name")
        }
    }

    // ---------------------------------------------------------------- tokens

    private fun tokenize(raw: String, allowX: Boolean): List<String> {
        val s = raw.replace(" ", "")
            .replace('×', '*').replace('÷', '/').replace('−', '-').replace('–', '-')
            .replace("pi", "π")
        val out = mutableListOf<String>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c.isDigit() || c == '.' -> {
                    val start = i
                    while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                    // Scientific notation: 1.5E3, 2E-4
                    if (i < s.length && s[i] == 'E' && i + 1 < s.length && (s[i + 1].isDigit() || (s[i + 1] in "+-" && i + 2 < s.length && s[i + 2].isDigit()))) {
                        i += 2
                        while (i < s.length && s[i].isDigit()) i++
                    }
                    val text = s.substring(start, i)
                    if (text.count { it == '.' } > 1 || text == ".") throw CalcException("Invalid number")
                    out += text
                    continue
                }
                c.isLetter() && c != 'π' -> {
                    val start = i
                    while (i < s.length && (s[i].isLetterOrDigit()) && s[i] != 'π') i++
                    var word = s.substring(start, i)
                    // Split runs like "xsin" or "2ex" into known names.
                    while (word.isNotEmpty()) {
                        val match = (listOf("Ans") + FUNCTIONS.keys.sortedByDescending { it.length } + listOf("e", "x")).firstOrNull { word.startsWith(it) }
                            ?: throw CalcException("Unknown name ${word}")
                        if (match == "x" && !allowX) throw CalcException("x can only be used in the graph plotter")
                        out += match
                        word = word.removePrefix(match)
                    }
                    continue
                }
                c in "+-*/^()!%,π√²" -> out += c.toString()
                else -> throw CalcException("Invalid character $c")
            }
            i++
        }
        return out
    }

    private class Parser(val t: List<String>) {
        var pos = 0
        fun peek() = t.getOrNull(pos)
        fun atEnd() = pos >= t.size
        fun next() = t.getOrNull(pos++) ?: throw CalcException("Incomplete calculation")

        fun expr(): Node {
            var n = term()
            while (peek() == "+" || peek() == "-") {
                val op = next()[0]
                n = Bin(op, n, term())
            }
            return n
        }

        private fun startsPrimary(s: String?) = s != null && (s[0].isDigit() || s[0] == '.' || s == "(" || s == "π" || s == "√" || s == "e" || s == "x" || s == "Ans" || s in FUNCTIONS)

        fun term(): Node {
            var n = unary()
            while (true) {
                val p = peek()
                n = when {
                    p == "*" || p == "/" -> { next(); Bin(p[0], n, unary()) }
                    startsPrimary(p) -> Bin('*', n, power()) // implicit multiplication
                    else -> return n
                }
            }
        }

        fun unary(): Node = when (peek()) {
            "-" -> { next(); Neg(unary()) }
            "+" -> { next(); unary() }
            else -> power()
        }

        fun power(): Node {
            val base = postfix()
            if (peek() == "^") { next(); return Bin('^', base, unary()) }
            return base
        }

        fun postfix(): Node {
            var n = primary()
            while (peek() == "!" || peek() == "%" || peek() == "²") n = Post(next()[0], n)
            return n
        }

        fun primary(): Node {
            val s = next()
            return when {
                s[0].isDigit() || s[0] == '.' -> Num(s.toDoubleOrNull() ?: throw CalcException("Invalid number"))
                s == "π" -> Num(Math.PI)
                s == "e" -> Num(Math.E)
                s == "x" -> VarX
                s == "Ans" -> Ans
                s == "√" -> Fn("sqrt", listOf(if (peek() == "(") primary() else postfix()))
                s == "(" -> {
                    if (peek() == ")") throw CalcException("Empty brackets")
                    val inner = expr()
                    if (peek() == ")") next() else if (!atEnd()) throw CalcException("Invalid input")
                    inner
                }
                s in FUNCTIONS -> {
                    val arity = FUNCTIONS.getValue(s)
                    if (peek() != "(") {
                        if (arity != 1) throw CalcException("$s needs brackets, like $s(5, 2)")
                        return Fn(s, listOf(power())) // sin 30, ln 2
                    }
                    next()
                    val args = mutableListOf(expr())
                    while (peek() == ",") { next(); args += expr() }
                    if (peek() == ")") next() else if (!atEnd()) throw CalcException("Invalid input")
                    if (args.size != arity) throw CalcException("$s needs $arity value${if (arity > 1) "s" else ""}")
                    Fn(s, args)
                }
                else -> throw CalcException(if (s == ")") "Unexpected closing bracket" else "Invalid input")
            }
        }
    }
}

/** M+, M−, MR and MC for the scientific calculator. */
data class CalculatorMemory(val value: Double = 0.0, val set: Boolean = false) {
    fun plus(v: Double) = CalculatorMemory(value + v, true)
    fun minus(v: Double) = CalculatorMemory(value - v, true)
    fun clear() = CalculatorMemory()
}

/** Sampling for the graph plotter: points in screen order, split where the curve breaks. */
object GraphMath {
    data class Pt(val x: Double, val y: Double)

    /**
     * Evaluates [f] at [steps] + 1 evenly spaced x values. A new segment starts wherever the
     * function is undefined, or jumps across the visible window between neighbours (asymptotes,
     * e.g. tan at 90°), so no false vertical line is drawn.
     */
    fun sample(f: ScientificEvaluator.Node, xMin: Double, xMax: Double, steps: Int, angle: AngleMode, yMin: Double = Double.NEGATIVE_INFINITY, yMax: Double = Double.POSITIVE_INFINITY): List<List<Pt>> {
        require(xMax > xMin && steps > 0)
        val segments = mutableListOf<List<Pt>>()
        var current = mutableListOf<Pt>()
        val span = if (yMax.isFinite() && yMin.isFinite()) yMax - yMin else Double.POSITIVE_INFINITY
        var prev: Pt? = null
        for (i in 0..steps) {
            val x = xMin + (xMax - xMin) * i / steps
            val y = runCatching { f.eval(ScientificEvaluator.Env(angle, x)) }.getOrDefault(Double.NaN)
            if (!y.isFinite()) { if (current.size > 1) segments += current; current = mutableListOf(); prev = null; continue }
            val p = Pt(x, y)
            val last = prev
            if (last != null && abs(y - last.y) > span) {
                if (current.size > 1) segments += current
                current = mutableListOf()
            }
            current += p
            prev = p
        }
        if (current.size > 1) segments += current
        return segments
    }

    /** A y-range that shows the curve, ignoring the most extreme 5% of points at each end (asymptotes). */
    fun autoRange(segments: List<List<Pt>>): Pair<Double, Double> {
        val ys = segments.flatten().map { it.y }.sorted()
        if (ys.isEmpty()) return -10.0 to 10.0
        var lo = ys[(ys.size * 0.05).toInt().coerceAtMost(ys.size - 1)]
        var hi = ys[(ys.size * 0.95).toInt().coerceAtMost(ys.size - 1)]
        if (ys.size < 20) { lo = ys.first(); hi = ys.last() }
        if (hi - lo < 1e-9) { lo -= 1; hi += 1 }
        val pad = (hi - lo) * 0.1
        return (lo - pad) to (hi + pad)
    }

    /** "Nice" grid spacing (1, 2 or 5 × 10ⁿ) for a visible range. */
    fun gridStep(range: Double, targetLines: Int = 8): Double {
        val raw = range / targetLines
        val mag = 10.0.pow(floor(kotlin.math.log10(raw)))
        val n = raw / mag
        return mag * when { n < 1.5 -> 1.0; n < 3.5 -> 2.0; n < 7.5 -> 5.0; else -> 10.0 }
    }
}
