package com.foldledger.app.ui.insights

import com.foldledger.app.core.data.annual.AnnualSemanticAnalyzer
import com.foldledger.app.core.data.annual.*
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class AnnualPromptTest {
    @Test fun promptOnlyIncludesPublicAggregates() {
        val start = LocalDate.of(2026, 1, 1)
        val profile = AnnualSemanticAnalyzer.analyze(2026, start, start.plusDays(80), ZoneId.of("UTC"),
            emptyList(), 123456789L, 0, 0, emptyMap(), emptyList(), emptyMap(), 0)
            .copy(totalNetExpenseMinor = 987654321L, maxSingleTxLabel = "私人备注", coffeeTeaCount = 4, expenseTxCount = 7)
        val prompt = annualImagePrompt(profile, 6, 3)
        listOf("9:16", "咖啡茶饮", "7 笔", "6 天", "消费画像").forEach { assertTrue(prompt.contains(it)) }
        listOf("私人备注", "123456", "987654", "收入", "支出", "元", "¥").forEach { assertFalse(prompt.contains(it)) }
    }

    @Test fun categoriesTimeAndBrandsDoNotExposeFreeTextOrAmounts() {
        val start = LocalDate.of(2026, 1, 1)
        val slot = AnnualTimeSlot.EVENING
        val profile = AnnualSemanticAnalyzer.analyze(2026, start, start.plusDays(80), ZoneId.of("UTC"),
            emptyList(), 0L, 0, 0, emptyMap(), emptyList(), emptyMap(), 0).copy(
            expenseTxCount = 100, monthlyCounts = listOf(45, 55), weekendCount = 30,
            timedTxCount = 80, slotCounts = mapOf(slot to 80), dominantTimeSlot = slot,
            topByAmount = listOf(AnnualCategorySlice(1, "餐饮", "", 329888, 71, .45f, .71f),
                AnnualCategorySlice(2, "房贷三千元", "", 349999, 29, .55f, .29f)),
            frequentBrands = listOf(requireNotNull(posterBrand(null, "麦当劳 13800138000")) to 71))
        val text = annualImagePrompt(profile, 50, 12)
        listOf("餐饮 71 笔", "71.0%", "45.0%", "麦当劳 71 次", "18:00–22:29", "周末 30 笔", "2月 55 笔")
            .forEach { assertTrue(it, text.contains(it)) }
        listOf("房贷三千元", "329888", "349999", "1234", "13800138000").forEach { assertFalse(text.contains(it)) }
        assertNull(posterBrand("银行卡 尾号1234", "私人备注"))
    }

    @Test fun repeatedBrandAndMissingClockUseOnlyEligibleTransactions() {
        val start = LocalDate.of(2026, 1, 1)
        val zone = ZoneId.of("Asia/Shanghai")
        val bills = listOf("麦当劳午餐", "麦当劳", "北京东站", "北京东站").mapIndexed { i, note ->
            val time = start.plusDays(i.toLong()).atTime(if (i == 0) 0 else 13, 0).atZone(zone).toInstant().toEpochMilli()
            com.foldledger.app.core.database.entity.TransactionEntity(id = i + 1L,
                type = com.foldledger.app.core.model.TransactionType.EXPENSE, amountMinor = 893721,
                occurredAtEpochMs = time, primaryCategoryId = 1L, note = note, createdAtEpochMs = time, updatedAtEpochMs = time)
        }
        val profile = AnnualSemanticAnalyzer.analyze(2026, start, start.plusDays(5), zone, bills,
            0L, 0, 0, emptyMap(), emptyList(), emptyMap(), 0)
        assertEquals(listOf("麦当劳" to 2), profile.frequentBrands)
        assertEquals(3, profile.timedTxCount)
        assertEquals(2, profile.weekendCount)
        val prompt = annualImagePrompt(profile, 4, 4)
        assertTrue(prompt.contains("麦当劳 2 次"))
        assertFalse(prompt.contains("893721"))
        assertFalse(prompt.contains("午餐"))
    }
}
