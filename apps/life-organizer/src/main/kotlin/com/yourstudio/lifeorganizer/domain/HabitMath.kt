package com.yourstudio.lifeorganizer.domain

import java.math.BigDecimal
import java.math.RoundingMode

object ShoppingMath {
    /** Sum of quantity × unit price for items with a price; quantities like "2", "1.5" or "2 kg" use the leading number. */
    fun total(items: List<Pair<String, String>>): BigDecimal = items.fold(BigDecimal.ZERO) { acc, (qty, price) ->
        val p = price.trim().toBigDecimalOrNull() ?: return@fold acc
        acc + p.multiply(quantity(qty))
    }.setScale(2, RoundingMode.HALF_EVEN)

    fun quantity(q: String): BigDecimal = Regex("""^\s*(\d+(?:\.\d+)?)""").find(q)?.groupValues?.get(1)?.toBigDecimalOrNull() ?: BigDecimal.ONE
}
