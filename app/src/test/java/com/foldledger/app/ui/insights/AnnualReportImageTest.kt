package com.foldledger.app.ui.insights

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnualReportImageTest {
    private val data = AnnualShareData(2026, 8, 2, 1, 3, 123456L, 500000L, 3500L,
        "13 小时 15 分钟", 1450L)

    @Test
    fun hiddenImageKeepsCountsAndDropsAmountsAndDerivedWorkTime() {
        val lines = annualImageSections(data, hide = true).flatMap { it.lines }
        assertTrue(lines.any { it.contains("8 笔") })
        assertFalse(lines.any { it.contains("可比价格") || it.contains("3 组") })
        assertFalse(lines.any { it.contains('¥') || it.contains("分钟") || it.contains("1,234") })
    }

    @Test
    fun visibleImageUsesExactFormattedAmountsAndOmitsEmptyChapters() {
        val lines = annualImageSections(data, hide = false).flatMap { it.lines }
        assertTrue(lines.any { it.contains("¥1,234.56") })
        assertTrue(lines.any { it.contains("13 小时 15 分钟") })
        val empty = AnnualShareData(2025, 0, 0, 0, 0, null, null, null, null, null)
        assertEquals(emptyList<ReportImageSection>(), annualImageSections(empty, hide = false))
    }
}
