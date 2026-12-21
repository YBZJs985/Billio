package com.foldledger.app.core.model

import com.foldledger.app.ui.designpreview.PreviewDayGroup
import java.time.LocalDate
import java.time.YearMonth

enum class StatsPeriodMode {
    MONTHLY,
    YEARLY,
    TREND
}

enum class TrendGranularity {
    DAILY,
    MONTHLY
}

data class PeriodComparison(
    val currentRangeLabel: String,
    val previousRangeLabel: String,
    val previousExpenseMinor: Long,
    val previousIncomeMinor: Long,
    val expenseDeltaMinor: Long,
    val expenseChangeRatio: Double?,
    val incomeDeltaMinor: Long,
    val balanceDeltaMinor: Long,
    val isMonthToDate: Boolean = false,
    val currentComparedExpenseMinor: Long = 0L,
    val currentComparedIncomeMinor: Long = 0L
)

data class SubCategoryRankItem(
    val subCategoryId: Long?,
    val name: String,
    val iconKey: String,
    val amountMinor: Long,
    val txCount: Int,
    val ratioInPrimary: Float
)

data class PrimaryCategoryRankItem(
    val primaryCategoryId: Long,
    val name: String,
    val iconKey: String,
    val amountMinor: Long,
    val txCount: Int,
    val ratio: Float,
    val subItems: List<SubCategoryRankItem>
)

data class DailyTrendPoint(
    val date: LocalDate,
    val dayOfMonth: Int,
    val expenseMinor: Long,
    val incomeMinor: Long,
    val txCount: Int
)

data class MonthlyTrendPoint(
    val yearMonth: YearMonth,
    val monthValue: Int,
    val expenseMinor: Long,
    val incomeMinor: Long,
    val balanceMinor: Long,
    val txCount: Int
)

data class MonthlyStatsSnapshot(
    val yearMonth: YearMonthKey = YearMonthKey.from(YearMonth.now()),
    val totalIncomeMinor: Long = 0L,
    val totalExpenseMinor: Long = 0L,
    val netBalanceMinor: Long = 0L,
    val dailyAvgExpenseMinor: Long = 0L,
    val averageDivisorDays: Int = 1,
    val txCount: Int = 0,
    val comparison: PeriodComparison? = null,
    val categoryRankings: List<PrimaryCategoryRankItem> = emptyList(),
    val dailyPoints: List<DailyTrendPoint> = emptyList()
)

data class YearlyStatsSnapshot(
    val year: Int = YearMonth.now().year,
    val totalIncomeMinor: Long = 0L,
    val totalExpenseMinor: Long = 0L,
    val netBalanceMinor: Long = 0L,
    val monthlyAvgExpenseMinor: Long = 0L,
    val averageDivisorMonths: Int = 12,
    val txCount: Int = 0,
    val monthlyPoints: List<MonthlyTrendPoint> = emptyList(),
    val categoryRankings: List<PrimaryCategoryRankItem> = emptyList()
)

data class StatsUiState(
    val periodMode: StatsPeriodMode = StatsPeriodMode.MONTHLY,
    val focusType: TransactionType = TransactionType.EXPENSE,
    val selectedYear: Int = YearMonth.now().year,
    val trendGranularity: TrendGranularity = TrendGranularity.DAILY,
    val selectedPrimaryCategoryId: Long? = null,
    val selectedSubCategoryId: Long? = null,
    val selectedTrendDay: Int? = null,
    val selectedTrendMonth: Int? = null,
    val monthlyStats: MonthlyStatsSnapshot = MonthlyStatsSnapshot(),
    val yearlyStats: YearlyStatsSnapshot = YearlyStatsSnapshot(),
    val selectedDirectSub: Boolean = false,
    val yearPending: Boolean = false,
    val categoryMonthlyPoints: Map<Long, List<MonthlyTrendPoint>> = emptyMap(),
    val drillDownTransactions: List<PreviewDayGroup> = emptyList(),
    val selectedPointTransactions: List<PreviewDayGroup> = emptyList()
)

data class StatsDetailScope(
    val title: String,
    val startDate: LocalDate,
    val endDateExclusive: LocalDate,
    val type: TransactionType? = null,
    val primaryId: Long? = null,
    val subId: Long? = null,
    val directOnly: Boolean = false
)

data class StatsDetailCursor(val occurredAtEpochMs: Long, val id: Long)

data class StatsDetailPage(
    val scope: StatsDetailScope,
    val page: Int = 0,
    val groups: List<PreviewDayGroup> = emptyList(),
    val nextCursor: StatsDetailCursor? = null,
    val loading: Boolean = true
) {
    val hasNext: Boolean get() = nextCursor != null
}
