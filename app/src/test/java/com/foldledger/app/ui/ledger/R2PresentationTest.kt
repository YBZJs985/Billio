package com.foldledger.app.ui.ledger

import com.foldledger.app.ui.components.shortSpend
import com.foldledger.app.ui.statistics.legendShares
import org.junit.Assert.assertEquals
import org.junit.Test

class R2PresentationTest {
    @Test fun roundingAndSmallSlices() {
        assertEquals(listOf("33.4%", "33.3%", "33.3%"), legendShares(listOf(1L, 1L, 1L)))
        assertEquals(listOf("50%", "50%", "<0.1%"), legendShares(listOf(Long.MAX_VALUE, Long.MAX_VALUE, 1L)))
        assertEquals(listOf("0%"), legendShares(listOf(0L)))
    }

    @Test fun shortMonthSpendUsesMinorUnits() {
        assertEquals("—", shortSpend(null))
        assertEquals("<1", shortSpend(5L))
        assertEquals("6.2万", shortSpend(6231309L))
        assertEquals("1亿", shortSpend(10000000000L))
    }
}
