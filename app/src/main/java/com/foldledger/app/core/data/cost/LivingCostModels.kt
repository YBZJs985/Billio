package com.foldledger.app.core.data.cost

import com.foldledger.app.core.database.entity.CategoryCostProfileEntity
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.CostNature
import com.foldledger.app.core.database.entity.CostNecessity
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.TransactionCostTagEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import java.time.LocalDate
import java.time.ZoneId

enum class LivingCostPeriod(val label: String) {
    LAST_30_DAYS("近 30 天"),
    LAST_90_DAYS("近 90 天"),
    LAST_180_DAYS("近 180 天"),
    CUSTOM("自定义")
}

enum class CostReliability {
    INSUFFICIENT,
    PRELIMINARY,
    RELIABLE
}

enum class CostStructureBucket(val label: String) {
    FIXED("固定支出"),
    ESSENTIAL("日常必要"),
    DISCRETIONARY("日常弹性"),
    UNCLASSIFIED("未归类")
}

enum class CostInsightTone {
    NEUTRAL,
    DOWN,
    UP,
    WARN
}

data class CostInsightItem(
    val id: String,
    val text: String,
    val tone: CostInsightTone
)

enum class TxCostBucket {
    REGULAR,
    RECURRING_TX,
    ONE_OFF_INCLUDED
}

data class LivingCostTxItem(
    val transaction: TransactionEntity,
    val localDate: LocalDate,
    val subCategoryName: String?,
    val resolvedNecessity: CostNecessity,
    val natureBucket: TxCostBucket
)

data class LivingCostSubscriptionRow(
    val subscription: SubscriptionEntity,
    val name: String,
    val cycleLabel: String,
    val expectedMinor: Long,
    val dailyMinor: Long,
    val monthlyMinor: Long,
    val yearlyMinor: Long,
    val activeDays: Int = 0,
    val currentDailyMinor: Long = dailyMinor
)

data class LivingCostOneOffItem(
    val transaction: TransactionEntity,
    val localDate: LocalDate,
    val included: Boolean,
    val isAutoOneOff: Boolean,
    val dailyImpactMinor: Long
)

data class LivingCostCategorySummary(
    val categoryId: Long,
    val name: String,
    val iconKey: String,
    val necessity: CostNecessity,
    val isDefaultRecurring: Boolean,
    val isPureFixed: Boolean,
    val periodTotalMinor: Long,
    val dailyMinor: Long,
    val monthlyMinor: Long,
    val share: Double,
    val essentialMinor: Long,
    val discretionaryMinor: Long,
    val unclassifiedMinor: Long,
    val varEssentialMinor: Long,
    val varDiscretionaryMinor: Long,
    val varUnclassifiedMinor: Long,
    val transactions: List<LivingCostTxItem>,
    val subscriptions: List<LivingCostSubscriptionRow>
)

data class LivingCostTrendPoint(
    val label: String,
    val shortLabel: String,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val days: Int,
    val dailyCostMinor: Long,
    val actualDailyMinor: Long,
    val hasShock: Boolean,
    val shockMinor: Long
)

data class LivingCostInput(
    val transactions: List<TransactionEntity>,
    val subscriptions: List<SubscriptionEntity>,
    val linkedSubscriptionTxIds: Set<Long>,
    val categories: List<CategoryEntity>,
    val categoryProfiles: Map<Long, CategoryCostProfileEntity>,
    val txTags: Map<Long, TransactionCostTagEntity>,
    val includeAllOneOff: Boolean,
    val period: LivingCostPeriod,
    val customStart: LocalDate? = null,
    val customEnd: LocalDate? = null,
    val anchorToday: LocalDate,
    val zoneId: ZoneId = ZoneId.systemDefault()
)

data class LivingCostReport(
    val period: LivingCostPeriod,
    val anchorToday: LocalDate,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val periodDays: Int,
    val spanDays: Int,
    val txCount: Int,
    val reliability: CostReliability,
    val actualTotalMinor: Long,
    val actualDailyMinor: Long,
    val totalDailyMinor: Long,
    val totalMonthlyMinor: Long,
    val fixedDailyMinor: Long,
    val fixedMonthlyMinor: Long,
    val fixedYearlyMinor: Long,
    val subDailyTotal: Long,
    val subMonthlyTotal: Long,
    val subYearlyTotal: Long,
    val recurringTxDailyMinor: Long,
    val variableDailyMinor: Long,
    val essentialVarDaily: Long,
    val discretionaryVarDaily: Long,
    val unclassifiedVarDaily: Long,
    val deduplicatedSubCount: Int,
    val deduplicatedSubMinor: Long,
    val oneOffThresholdMinor: Long,
    val oneOffItems: List<LivingCostOneOffItem>,
    val isolatedOneOffSumMinor: Long,
    val includedOneOffSumMinor: Long,
    val includedOneOffDailyMinor: Long,
    val categories: List<LivingCostCategorySummary>,
    val subRows: List<LivingCostSubscriptionRow>,
    val recurringTransactions: List<Pair<String, LivingCostTxItem>>,
    val prevStartDate: LocalDate,
    val prevEndDate: LocalDate,
    val hasPrevComparison: Boolean,
    val prevDailyMinor: Long,
    val deltaDailyMinor: Long?,
    val deltaPctTenths: Int?,
    val trendPoints: List<LivingCostTrendPoint>,
    val trendBaselineDailyMinor: Long,
    val insights: List<CostInsightItem>
)

data class SplitAmountParts(
    val sign: String,
    val symbol: String,
    val intPart: String,
    val decPart: String
)
