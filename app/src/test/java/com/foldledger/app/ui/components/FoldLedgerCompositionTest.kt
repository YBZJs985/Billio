package com.foldledger.app.ui.components

import com.foldledger.app.core.model.PrimaryCategoryRankItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldLedgerCompositionTest {
    @Test
    fun zeroAndSingleCategoryHaveExpectedGeometry() {
        assertTrue(compositionSlices(0, listOf(rank(1, 0))).isEmpty())
        val single = compositionSlices(1234, listOf(rank(1, 1234), rank(2, 0))).single()
        assertEquals(1L, single.categoryId)
        assertEquals(360f, single.sweep, .001f)
        assertEquals("100%", displayedShare(single.amountMinor, 1234))
    }

    @Test
    fun tailPreservesExactMinorUnitsAndClosesTheRing() {
        val amounts = listOf(1000L, 700L, 500L, 200L, 100L, 19L, 1L)
        val rows = amounts.mapIndexed { index, amount -> rank(index + 1L, amount) }
        val total = amounts.sum()
        val slices = compositionSlices(total, rows)
        assertEquals(6, slices.size)
        assertEquals(null, slices.last().categoryId)
        assertEquals(20L, slices.last().amountMinor)
        assertEquals(total, slices.sumOf { it.amountMinor })
        assertEquals(360f, slices.sumOf { it.sweep.toDouble() }.toFloat(), .001f)
    }

    @Test
    fun extremeTotalsAndTinySharesKeepTheirDisplaySemantics() {
        val rows = listOf(rank(1, Long.MAX_VALUE - 2), rank(2, 2))
        val slices = compositionSlices(Long.MAX_VALUE, rows)
        assertEquals(Long.MAX_VALUE, slices.sumOf { it.amountMinor })
        assertTrue(slices.all { it.sweep >= 0f })
        assertEquals("<0.1%", displayedShare(2, Long.MAX_VALUE))
        assertEquals("50%", displayedShare(100_000, 200_100))
    }

    private fun rank(id: Long, minor: Long) =
        PrimaryCategoryRankItem(id, "类别 $id", "other", minor, 1, 0f, emptyList())
}
