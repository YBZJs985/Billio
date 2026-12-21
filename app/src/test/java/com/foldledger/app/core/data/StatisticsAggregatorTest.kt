package com.foldledger.app.core.data

import com.foldledger.app.core.database.dao.TypeTotalProjection
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.StatsPeriodMode
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.core.model.TrendGranularity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class StatisticsAggregatorTest {

    private val utc = ZoneOffset.UTC

    private val categories = mapOf(
        1L to category(1L, null, TransactionType.EXPENSE, "餐饮", "dining"),
        2L to category(2L, 1L, TransactionType.EXPENSE, "咖啡", "coffee"),
        3L to category(3L, 1L, TransactionType.EXPENSE, "外卖", "takeout"),
        4L to category(4L, null, TransactionType.EXPENSE, "交通", "transport"),
        10L to category(10L, null, TransactionType.INCOME, "工资", "salary")
    )

    @Test
    fun monthlyStats_computesExactTotalsAverageComparisonAndExcludesDeleted() {
        val dec = YearMonth.of(2026, 12)
        val txs = listOf(
            tx(1L, TransactionType.EXPENSE, 3500L, 1L, 2L, ts(2026, 12, 1)),
            tx(2L, TransactionType.EXPENSE, 6500L, 1L, null, ts(2026, 12, 2)),
            tx(3L, TransactionType.EXPENSE, 2000L, 4L, null, ts(2026, 12, 3)),
            tx(4L, TransactionType.EXPENSE, 99999L, 4L, null, ts(2026, 12, 3), isDeleted = true),
            tx(5L, TransactionType.INCOME, 150000L, 10L, null, ts(2026, 12, 5))
        )
        val prevTotals = listOf(
            TypeTotalProjection(TransactionType.EXPENSE, 10000L, 2),
            TypeTotalProjection(TransactionType.INCOME, 100000L, 1)
        )

        val stats = StatisticsAggregator.buildMonthlyStats(
            yearMonth = dec,
            monthTransactions = txs,
            previousMonthTotals = prevTotals,
            focusType = TransactionType.EXPENSE,
            categoryById = categories,
            today = LocalDate.of(2026, 12, 10),
            zoneId = utc
        )

        assertEquals(12000L, stats.totalExpenseMinor)
        assertEquals(150000L, stats.totalIncomeMinor)
        assertEquals(138000L, stats.netBalanceMinor)
        assertEquals(10, stats.averageDivisorDays)
        assertEquals(1200L, stats.dailyAvgExpenseMinor)
        assertEquals(31, stats.dailyPoints.size)

        val comp = requireNotNull(stats.comparison)
        assertEquals("12月1日-12月10日", comp.currentRangeLabel)
        assertEquals("11月1日-11月10日", comp.previousRangeLabel)
        assertEquals(true, comp.isMonthToDate)
        assertEquals(2000L, comp.expenseDeltaMinor)
        assertEquals(0.2, comp.expenseChangeRatio!!, 0.0001)

        // 餐饮总计 10000（含二级咖啡 3500 + 直接归属餐饮 6500）
        assertEquals(2, stats.categoryRankings.size)
        val diningRank = stats.categoryRankings.first()
        assertEquals(1L, diningRank.primaryCategoryId)
        assertEquals(10000L, diningRank.amountMinor)
        assertEquals(2, diningRank.subItems.size)
        assertEquals("直接归属（餐饮）", diningRank.subItems.first().name)
        assertEquals(6500L, diningRank.subItems.first().amountMinor)
    }

    @Test
    fun leapYearAndCrossYearComparisonAndZeroEdgeCases_handledSafely() {
        // 闰年 2 月：2024-02 有 29 天
        val leapFeb = YearMonth.of(2024, 2)
        val leapStats = StatisticsAggregator.buildMonthlyStats(
            yearMonth = leapFeb,
            monthTransactions = listOf(
                tx(1L, TransactionType.EXPENSE, 2900L, 1L, null, ts(2024, 2, 29))
            ),
            previousMonthTotals = emptyList(),
            focusType = TransactionType.EXPENSE,
            categoryById = categories,
            today = LocalDate.of(2026, 12, 4),
            zoneId = utc
        )
        assertEquals(29, leapStats.dailyPoints.size)
        assertEquals(29, leapStats.averageDivisorDays)
        assertEquals(100L, leapStats.dailyAvgExpenseMinor)
        assertEquals(2900L, leapStats.dailyPoints.last().expenseMinor)
        assertEquals("2024年1月(1日-31日)", leapStats.comparison?.previousRangeLabel)
        assertNull(leapStats.comparison?.expenseChangeRatio)

        // 平年 2 月：2025-02 有 28 天
        val nonLeapStats = StatisticsAggregator.buildMonthlyStats(
            yearMonth = YearMonth.of(2025, 2),
            monthTransactions = emptyList(),
            previousMonthTotals = emptyList(),
            focusType = TransactionType.INCOME,
            categoryById = categories,
            today = LocalDate.of(2026, 12, 4),
            zoneId = utc
        )
        assertEquals(28, nonLeapStats.dailyPoints.size)
        assertEquals(0L, nonLeapStats.totalExpenseMinor)
        assertEquals(0L, nonLeapStats.totalIncomeMinor)
        assertEquals(0L, nonLeapStats.netBalanceMinor)
        assertTrue(nonLeapStats.categoryRankings.isEmpty())

        // 跨年对比：2026-01 对比 2025-12
        val jan2026 = StatisticsAggregator.buildMonthlyStats(
            yearMonth = YearMonth.of(2026, 1),
            monthTransactions = emptyList(),
            previousMonthTotals = emptyList(),
            focusType = TransactionType.EXPENSE,
            categoryById = categories,
            today = LocalDate.of(2026, 12, 4),
            zoneId = utc
        )
        assertEquals("2026年1月(1日-31日)", jan2026.comparison?.currentRangeLabel)
        assertEquals("2025年12月(1日-31日)", jan2026.comparison?.previousRangeLabel)

        // 3月31日对比2月（截断至28日）
        val marRange = StatisticsAggregator.resolveComparisonRanges(
            yearMonth = YearMonth.of(2026, 3),
            today = LocalDate.of(2026, 3, 15),
            zoneId = utc
        )
        assertTrue(marRange.isMonthToDate)
        assertEquals("3月1日-3月15日", marRange.currentRangeLabel)
        assertEquals("2月1日-2月15日", marRange.previousRangeLabel)

        // 未结束当月若月中已预录入月末账单，同期对比仅计入截至 today 的部分
        val mtdComparison = StatisticsAggregator.buildMonthlyStats(
            yearMonth = YearMonth.of(2026, 12),
            monthTransactions = listOf(
                tx(10L, TransactionType.EXPENSE, 5000L, 1L, null, ts(2026, 12, 5)),
                tx(11L, TransactionType.EXPENSE, 8000L, 1L, null, ts(2026, 12, 20))
            ),
            previousMonthTotals = listOf(TypeTotalProjection(TransactionType.EXPENSE, 3000L, 1)),
            focusType = TransactionType.EXPENSE,
            categoryById = categories,
            today = LocalDate.of(2026, 12, 10),
            zoneId = utc
        )
        assertEquals(13000L, mtdComparison.totalExpenseMinor)
        assertEquals(5000L, mtdComparison.comparison?.currentComparedExpenseMinor)
        assertEquals(2000L, mtdComparison.comparison?.expenseDeltaMinor)
    }

    @Test
    fun yearlyStatsAndDrillDown_computes12MonthsMonthlyAverageAndDayFiltering() {
        val yearTxs = listOf(
            tx(1L, TransactionType.EXPENSE, 60000L, 1L, 2L, ts(2025, 1, 10)),
            tx(2L, TransactionType.EXPENSE, 60000L, 4L, null, ts(2025, 12, 20)),
            tx(3L, TransactionType.INCOME, 240000L, 10L, null, ts(2025, 6, 15)),
            tx(4L, TransactionType.EXPENSE, 999999L, 1L, null, ts(2025, 6, 16), isDeleted = true)
        )

        val state = StatisticsAggregator.buildStatsUiState(
            periodMode = StatsPeriodMode.YEARLY,
            focusType = TransactionType.EXPENSE,
            selectedMonth = YearMonth.of(2025, 12),
            selectedYear = 2025,
            trendGranularity = TrendGranularity.MONTHLY,
            selectedPrimaryCategoryId = 1L,
            selectedSubCategoryId = 2L,
            selectedTrendDay = null,
            selectedTrendMonth = 12,
            monthTransactions = listOf(yearTxs[1]),
            previousMonthTotals = emptyList(),
            yearTransactions = yearTxs,
            categoryById = categories,
            today = LocalDate.of(2026, 12, 4),
            zoneId = utc
        )

        assertEquals(12, state.yearlyStats.monthlyPoints.size)
        assertEquals(120000L, state.yearlyStats.totalExpenseMinor)
        assertEquals(240000L, state.yearlyStats.totalIncomeMinor)
        assertEquals(120000L, state.yearlyStats.netBalanceMinor)
        assertEquals(12, state.yearlyStats.averageDivisorMonths)
        assertEquals(10000L, state.yearlyStats.monthlyAvgExpenseMinor)
        assertEquals(1, state.drillDownTransactions.size)
        assertEquals(60000L, state.drillDownTransactions.first().dayExpenseMinor)
        assertEquals(1, state.selectedPointTransactions.size)
        assertEquals(60000L, state.selectedPointTransactions.first().dayExpenseMinor)
    }

    private fun category(
        id: Long,
        parentId: Long?,
        type: TransactionType,
        name: String,
        iconKey: String
    ) = CategoryEntity(
        id = id,
        parentId = parentId,
        type = type,
        name = name,
        iconKey = iconKey,
        colorToken = "default",
        sortOrder = id.toInt(),
        isArchived = false,
        isSystemDefault = true,
        createdAtEpochMs = 0L,
        updatedAtEpochMs = 0L
    )

    private fun tx(
        id: Long,
        type: TransactionType,
        amountMinor: Long,
        primaryId: Long,
        subId: Long?,
        occurredAtEpochMs: Long,
        isDeleted: Boolean = false
    ) = TransactionEntity(
        id = id,
        type = type,
        amountMinor = amountMinor,
        occurredAtEpochMs = occurredAtEpochMs,
        primaryCategoryId = primaryId,
        subCategoryId = subId,
        note = "note-$id",
        source = TransactionSource.MANUAL,
        isDeleted = isDeleted,
        createdAtEpochMs = occurredAtEpochMs,
        updatedAtEpochMs = occurredAtEpochMs
    )

    private fun ts(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atTime(12, 0).atZone(utc).toInstant().toEpochMilli()
}
