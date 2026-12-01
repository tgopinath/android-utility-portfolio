package com.yourstudio.shared.core.validation

import com.yourstudio.shared.core.format.NumberFormats
import java.math.BigDecimal

/** Result of validating one form field. `error` is user-facing text. */
data class FieldResult<T>(val value: T?, val error: String?) {
    val isValid get() = error == null && value != null
}

object Validate {
    fun number(
        input: String,
        label: String,
        min: BigDecimal? = null,
        max: BigDecimal? = null,
        allowZero: Boolean = true,
        required: Boolean = true,
    ): FieldResult<BigDecimal> {
        if (input.isBlank()) return FieldResult(null, if (required) "Enter $label" else null)
        val v = NumberFormats.parse(input) ?: return FieldResult(null, "$label must be a number")
        if (!allowZero && v.signum() == 0) return FieldResult(null, "$label can't be zero")
        if (min != null && v < min) return FieldResult(null, "$label must be at least ${min.toPlainString()}")
        if (max != null && v > max) return FieldResult(null, "$label must be at most ${max.toPlainString()}")
        return FieldResult(v, null)
    }

    fun positive(input: String, label: String, max: BigDecimal? = null) =
        number(input, label, min = BigDecimal.ZERO, max = max, allowZero = false)

    fun nonNegative(input: String, label: String, max: BigDecimal? = null) =
        number(input, label, min = BigDecimal.ZERO, max = max)

    fun text(input: String, label: String, maxLength: Int = 200): FieldResult<String> {
        val t = input.trim()
        return when {
            t.isEmpty() -> FieldResult(null, "Enter $label")
            t.length > maxLength -> FieldResult(null, "$label is too long (max $maxLength)")
            else -> FieldResult(t, null)
        }
    }
}
