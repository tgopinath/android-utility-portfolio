package com.yourstudio.shared.core

import com.yourstudio.shared.core.format.NumberFormats
import com.yourstudio.shared.core.validation.Validate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class NumberFormatsTest {
    @Test fun indianGrouping() {
        assertEquals("12,34,56,789.5", NumberFormats.indian(BigDecimal("123456789.50")))
        assertEquals("999", NumberFormats.indian(BigDecimal("999")))
        assertEquals("1,000", NumberFormats.indian(BigDecimal("1000")))
        assertEquals("-1,00,000", NumberFormats.indian(BigDecimal("-100000")))
    }

    @Test fun rupeesKeepsTwoDecimals() = assertEquals("₹1,00,000.00", NumberFormats.rupees(BigDecimal("100000")))

    @Test fun zeroFormats() = assertEquals("₹0.00", NumberFormats.rupees(BigDecimal.ZERO))

    @Test fun parseHandlesGroupingAndSymbols() {
        assertEquals(BigDecimal("123456.7"), NumberFormats.parse("₹1,23,456.7"))
        assertNull(NumberFormats.parse("abc"))
        assertNull(NumberFormats.parse("-"))
    }

    @Test fun validation() {
        assertEquals("Enter Amount", Validate.positive("", "Amount").error)
        assertEquals("Amount can't be zero", Validate.positive("0", "Amount").error)
        assertEquals("Amount must be at least 0", Validate.positive("-5", "Amount").error)
        assertFalse(Validate.number("1e400x", "Amount").isValid)
    }
}
