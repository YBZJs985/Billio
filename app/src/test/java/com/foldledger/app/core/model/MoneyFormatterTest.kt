package com.foldledger.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyFormatterTest {

    @Test
    fun formatCny_handlesPositiveZeroAndNegativeValues() {
        assertEquals("¥0.00", MoneyFormatter.formatCny(0L))
        assertEquals("¥12.50", MoneyFormatter.formatCny(1250L))
        assertEquals("-¥99.05", MoneyFormatter.formatCny(-9905L))
        assertEquals("12.50", MoneyFormatter.formatCny(1250L, includeSymbol = false))
        assertEquals("-¥92233720368547758.08", MoneyFormatter.formatCny(Long.MIN_VALUE))
    }

    @Test
    fun parseYuanToMinorOrNull_enforcesTwoDecimalPrecisionWithoutFloatingError() {
        assertEquals(1999L, MoneyFormatter.parseYuanToMinorOrNull("19.99"))
        assertEquals(1000L, MoneyFormatter.parseYuanToMinorOrNull("10"))
        assertEquals(50L, MoneyFormatter.parseYuanToMinorOrNull("0.5"))
        assertNull(MoneyFormatter.parseYuanToMinorOrNull("12.345"))
        assertNull(MoneyFormatter.parseYuanToMinorOrNull("1e2"))
        assertNull(MoneyFormatter.parseYuanToMinorOrNull("-12.50"))
        assertNull(MoneyFormatter.parseYuanToMinorOrNull("abc"))
        assertNull(MoneyFormatter.parseYuanToMinorOrNull(""))
    }

    @Test
    fun moneyValueClass_performsExactMinorArithmetic() {
        val a = Money(1990L)
        val b = Money(10L)
        assertEquals(2000L, (a + b).amountMinor)
        assertEquals(1980L, (a - b).amountMinor)
    }
}
