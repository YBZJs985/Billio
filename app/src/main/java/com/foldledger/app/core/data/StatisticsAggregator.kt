package com.foldledger.app.core.data

import com.foldledger.app.core.database.dao.TypeTotalProjection
import com.foldledger.app.core.database.dao.StatsBucketTotal
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.DailyTrendPoint
import com.foldledger.app.core.model.LedgerDataMapper
import com.foldledger.app.core.model.MonthlyStatsSnapshot
import com.foldledger.app.core.model.MonthlyTrendPoint
import com.foldledger.app.core.model.PeriodComparison
import com.foldledger.app.core.model.PrimaryCategoryRankItem
import com.foldledger.app.core.model.StatsPeriodMode
import com.foldledger.app.core.model.StatsUiState
import com.foldledger.app.core.model.SubCategoryRankItem
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.core.model.TrendGranularity
import com.foldledger.app.core.model.YearMonthKey
import com.foldledger.app.core.model.YearlyStatsSnapshot
import com.foldledger.app.ui.designpreview.PreviewDayGroup
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

data class ComparisonDateRanges(
    val isMonthToDate: Boolean,
    val currentStartEpochMs: Long,
    val currentEndEpochMs: Long,
    val previousStartEpochMs: Long,
    val previousEndEpochMs: Long,
    val currentRangeLabel: String,
    val previousRangeLabel: String
)

/**
 * 纯本地整数分统计聚合引擎：
 * - 所有金额运算均以 Long（分）执行，避免浮点精度误差；
 * - 严格过滤 isDeleted == false 的有效账单；
 * - 正确处理跨月、跨年、闰年 2 月（29 天）、空账单、零收入、零支出场景；
 * - 为后续生命周期、消费预测等特色统计提供统一聚合基础。
 */
object StatisticsAggregator {

    fun resolveComparisonRanges(
        yearMonth: YearMonth,
        today: LocalDate,
        zoneId: ZoneId,
        firstDay: Int = 1
    ): ComparisonDateRanges {
        val clamped = com.foldledger.app.core.model.BillingMonthCycle.clampFirstDay(firstDay)
        val (curStart, curEndExclusive) = com.foldledger.app.core.model.BillingMonthCycle.bounds(yearMonth, clamped)
        val prevYm = yearMonth.minusMonths(1)
        val (prevStart, prevEndExclusive) = com.foldledger.app.core.model.BillingMonthCycle.bounds(prevYm, clamped)
        val curTotalDays = java.time.temporal.ChronoUnit.DAYS.between(curStart, curEndExclusive).toInt()
        val prevTotalDays = java.time.temporal.ChronoUnit.DAYS.between(prevStart, prevEndExclusive).toInt()
        val isUnfinishedCurrentMonth = !today.isBefore(curStart) && today.isBefore(curEndExclusive.minusDays(1))

        return if (isUnfinishedCurrentMonth) {
            val elapsedDays = (java.time.temporal.ChronoUnit.DAYS.between(curStart, today).toInt() + 1).coerceAtLeast(1)
            val prevElapsedDays = minOf(elapsedDays, prevTotalDays)
            val curEndDate = curStart.plusDays(elapsedDays.toLong())
            val prevEndDate = prevStart.plusDays(prevElapsedDays.toLong())
            val currentStartMs = curStart.atStartOfDay(zoneId).toInstant().toEpochMilli()
            val currentEndMs = curEndDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
            val prevStartMs = prevStart.atStartOfDay(zoneId).toInstant().toEpochMilli()
            val prevEndMs = prevEndDate.atStartOfDay(zoneId).toInstant().toEpochMilli()

            val curLast = curEndDate.minusDays(1)
            val prevLast = prevEndDate.minusDays(1)
            val crossYear = yearMonth.year != prevYm.year
            val curLabel = if (clamped == 1) {
                if (crossYear) "${yearMonth.year}年${yearMonth.monthValue}月1日-${curLast.dayOfMonth}日"
                else "${yearMonth.monthValue}月1日-${yearMonth.monthValue}月${curLast.dayOfMonth}日"
            } else {
                "${curStart.monthValue}月${curStart.dayOfMonth}日-${curLast.monthValue}月${curLast.dayOfMonth}日"
            }
            val prevLabel = if (clamped == 1) {
                if (crossYear) "${prevYm.year}年${prevYm.monthValue}月1日-${prevLast.dayOfMonth}日"
                else "${prevYm.monthValue}月1日-${prevYm.monthValue}月${prevLast.dayOfMonth}日"
            } else {
                "${prevStart.monthValue}月${prevStart.dayOfMonth}日-${prevLast.monthValue}月${prevLast.dayOfMonth}日"
            }
            ComparisonDateRanges(
                isMonthToDate = true,
                currentStartEpochMs = currentStartMs,
                currentEndEpochMs = currentEndMs,
                previousStartEpochMs = prevStartMs,
                previousEndEpochMs = prevEndMs,
                currentRangeLabel = curLabel,
                previousRangeLabel = prevLabel
            )
        } else {
            val currentStartMs = curStart.atStartOfDay(zoneId).toInstant().toEpochMilli()
            val currentEndMs = curEndExclusive.atStartOfDay(zoneId).toInstant().toEpochMilli()
            val prevStartMs = prevStart.atStartOfDay(zoneId).toInstant().toEpochMilli()
            val prevEndMs = prevEndExclusive.atStartOfDay(zoneId).toInstant().toEpochMilli()

            val curLast = curEndExclusive.minusDays(1)
            val prevLast = prevEndExclusive.minusDays(1)
            val curLabel = if (clamped == 1) {
                "${yearMonth.year}年${yearMonth.monthValue}月(1日-${curTotalDays}日)"
            } else {
                "${curStart.monthValue}月${curStart.dayOfMonth}日-${curLast.monthValue}月${curLast.dayOfMonth}日"
            }
            val prevLabel = if (clamped == 1) {
                "${prevYm.year}年${prevYm.monthValue}月(1日-${prevTotalDays}日)"
            } else {
                "${prevStart.monthValue}月${prevStart.dayOfMonth}日-${prevLast.monthValue}月${prevLast.dayOfMonth}日"
            }
            ComparisonDateRanges(
                isMonthToDate = false,
                currentStartEpochMs = currentStartMs,
                currentEndEpochMs = currentEndMs,
                previousStartEpochMs = prevStartMs,
                previousEndEpochMs = prevEndMs,
                currentRangeLabel = curLabel,
                previousRangeLabel = prevLabel
            )
        }
    }

    fun buildMonthlyStats(
        yearMonth: YearMonth,
        monthTransactions: List<TransactionEntity>,
        previousMonthTotals: List<TypeTotalProjection>,
        focusType: TransactionType,
        categoryById: Map<Long, CategoryEntity>,
        today: LocalDate,
        zoneId: ZoneId
    ): MonthlyStatsSnapshot = buildMonthlyFromTotals(
        yearMonth, bucketTransactions(monthTransactions) {
            Instant.ofEpochMilli(it.occurredAtEpochMs).atZone(zoneId).dayOfMonth
        }, previousMonthTotals, focusType, categoryById, today, zoneId
    )


    fun buildYearlyStats(
        year: Int,
        yearTransactions: List<TransactionEntity>,
        focusType: TransactionType,
        categoryById: Map<Long, CategoryEntity>,
        today: LocalDate,
        zoneId: ZoneId
    ): YearlyStatsSnapshot = buildYearlyFromTotals(
        year, bucketTransactions(yearTransactions) {
            Instant.ofEpochMilli(it.occurredAtEpochMs).atZone(zoneId).monthValue
        }, focusType, categoryById, today
    )


    private fun bucketTransactions(
        transactions: List<TransactionEntity>,
        bucket: (TransactionEntity) -> Int
    ): List<StatsBucketTotal> = transactions.filterNot { it.isDeleted }
        .groupBy { StatsBucketTotal(bucket(it), it.type, it.primaryCategoryId, it.subCategoryId, 0, 0) }
        .map { (key, rows) -> key.copy(totalMinor = rows.sumMinorOf { it.amountMinor }, txCount = rows.size) }

    fun buildMonthlyFromTotals(
        yearMonth: YearMonth,
        totals: List<StatsBucketTotal>,
        previous: List<TypeTotalProjection>,
        focusType: TransactionType,
        categories: Map<Long, CategoryEntity>,
        today: LocalDate,
        zoneId: ZoneId,
        firstDay: Int = 1
    ): MonthlyStatsSnapshot {
        val clamped = com.foldledger.app.core.model.BillingMonthCycle.clampFirstDay(firstDay)
        val (curStart, curEndExclusive) = com.foldledger.app.core.model.BillingMonthCycle.bounds(yearMonth, clamped)
        val totalDays = java.time.temporal.ChronoUnit.DAYS.between(curStart, curEndExclusive).toInt()
        val days = when {
            !today.isBefore(curEndExclusive) -> totalDays
            !today.isBefore(curStart) -> java.time.temporal.ChronoUnit.DAYS.between(curStart, today).toInt() + 1
            else -> 0
        }
        val expense = totals.total(TransactionType.EXPENSE)
        val income = totals.total(TransactionType.INCOME)
        val ranges = resolveComparisonRanges(yearMonth, today, zoneId, clamped)
        val compared = if (ranges.isMonthToDate) totals.filter { it.bucket <= days } else totals
        val comparedExpense = compared.total(TransactionType.EXPENSE)
        val comparedIncome = compared.total(TransactionType.INCOME)
        val previousExpense = previous.firstOrNull { it.type == TransactionType.EXPENSE }?.totalMinor ?: 0
        val previousIncome = previous.firstOrNull { it.type == TransactionType.INCOME }?.totalMinor ?: 0
        val expenseDelta = comparedExpense - previousExpense
        val perDay = totals.groupBy { it.bucket }
        return MonthlyStatsSnapshot(
            yearMonth = YearMonthKey.from(yearMonth),
            totalIncomeMinor = income,
            totalExpenseMinor = expense,
            netBalanceMinor = income - expense,
            dailyAvgExpenseMinor = average(expense, days),
            averageDivisorDays = days,
            txCount = totals.filter { it.type == focusType }.sumOf { it.txCount },
            comparison = PeriodComparison(
                ranges.currentRangeLabel, ranges.previousRangeLabel, previousExpense, previousIncome,
                expenseDelta, previousExpense.takeIf { it > 0 }?.let { expenseDelta.toDouble() / it },
                comparedIncome - previousIncome, (comparedIncome - comparedExpense) - (previousIncome - previousExpense),
                ranges.isMonthToDate, comparedExpense, comparedIncome
            ),
            categoryRankings = rankingsFromTotals(totals, focusType, categories),
            dailyPoints = (1..totalDays).map { day ->
                val date = curStart.plusDays((day - 1).toLong())
                val rows = perDay[day].orEmpty()
                DailyTrendPoint(date, date.dayOfMonth, rows.total(TransactionType.EXPENSE),
                    rows.total(TransactionType.INCOME), rows.sumOf { it.txCount })
            }
        )
    }

    fun monthlyPoints(year: Int, totals: List<StatsBucketTotal>): List<MonthlyTrendPoint> {
        val perMonth = totals.groupBy { it.bucket }
        return (1..12).map { month ->
            val rows = perMonth[month].orEmpty()
            val expense = rows.total(TransactionType.EXPENSE)
            val income = rows.total(TransactionType.INCOME)
            MonthlyTrendPoint(YearMonth.of(year, month), month, expense, income, income - expense, rows.sumOf { it.txCount })
        }
    }

    fun buildYearlyFromTotals(
        year: Int,
        totals: List<StatsBucketTotal>,
        focusType: TransactionType,
        categories: Map<Long, CategoryEntity>,
        today: LocalDate
    ): YearlyStatsSnapshot {
        val months = when {
            year < today.year -> 12
            year == today.year -> today.monthValue
            else -> 0
        }
        val expense = totals.total(TransactionType.EXPENSE)
        val income = totals.total(TransactionType.INCOME)
        return YearlyStatsSnapshot(
            year, income, expense, income - expense, average(expense, months), months,
            totals.filter { it.type == focusType }.sumOf { it.txCount }, monthlyPoints(year, totals),
            rankingsFromTotals(totals, focusType, categories)
        )
    }

    internal fun average(amount: Long, divisor: Int): Long =
        if (divisor > 0 && amount > 0) amount / divisor + if (amount % divisor >= (divisor + 1L) / 2L) 1 else 0 else 0

    private fun List<StatsBucketTotal>.total(type: TransactionType): Long =
        sumMinorOf { if (it.type == type) it.totalMinor else 0L }

    fun buildCategoryRankings(
        transactions: List<TransactionEntity>,
        focusType: TransactionType,
        categoryById: Map<Long, CategoryEntity>
    ): List<PrimaryCategoryRankItem> =
        rankingsFromTotals(bucketTransactions(transactions) { 1 }, focusType, categoryById)

    internal fun rankingsFromTotals(
        totals: List<StatsBucketTotal>,
        focusType: TransactionType,
        categories: Map<Long, CategoryEntity>
    ): List<PrimaryCategoryRankItem> {
        val scoped = totals.filter { it.type == focusType }
        val grandTotal = scoped.sumMinorOf { it.totalMinor }
        if (grandTotal <= 0) return emptyList()
        return scoped.groupBy { it.primaryCategoryId }.map { (primaryId, rows) ->
            val primaryTotal = rows.sumMinorOf { it.totalMinor }
            val primaryName = categories[primaryId]?.name ?: "其他"
            val primaryIconKey = categories[primaryId]?.iconKey ?: "other"
            val children = rows.groupBy { it.subCategoryId }.map { (id, children) ->
                val category = id?.let(categories::get)
                val amount = children.sumMinorOf { it.totalMinor }
                SubCategoryRankItem(
                    id, category?.name ?: "直接归属（$primaryName）", category?.iconKey ?: primaryIconKey,
                    amount, children.sumOf { it.txCount },
                    if (primaryTotal > 0) (amount.toDouble() / primaryTotal).toFloat() else 0f
                )
            }.sortedWith(compareByDescending<SubCategoryRankItem> { it.amountMinor }.thenBy { it.subCategoryId })
            PrimaryCategoryRankItem(
                primaryId, primaryName, primaryIconKey, primaryTotal, rows.sumOf { it.txCount },
                (primaryTotal.toDouble() / grandTotal).toFloat(), children
            )
        }.sortedWith(compareByDescending<PrimaryCategoryRankItem> { it.amountMinor }.thenBy { it.primaryCategoryId })
    }

    fun buildStatsUiState(
        periodMode: StatsPeriodMode,
        focusType: TransactionType,
        selectedMonth: YearMonth,
        selectedYear: Int,
        trendGranularity: TrendGranularity,
        selectedPrimaryCategoryId: Long?,
        selectedSubCategoryId: Long?,
        selectedTrendDay: Int?,
        selectedTrendMonth: Int?,
        monthTransactions: List<TransactionEntity>,
        previousMonthTotals: List<TypeTotalProjection>,
        yearTransactions: List<TransactionEntity>,
        categoryById: Map<Long, CategoryEntity>,
        today: LocalDate,
        zoneId: ZoneId
    ): StatsUiState {
        val monthlyStats = buildMonthlyStats(
            yearMonth = selectedMonth,
            monthTransactions = monthTransactions,
            previousMonthTotals = previousMonthTotals,
            focusType = focusType,
            categoryById = categoryById,
            today = today,
            zoneId = zoneId
        )
        val yearlyStats = buildYearlyStats(
            year = selectedYear,
            yearTransactions = yearTransactions,
            focusType = focusType,
            categoryById = categoryById,
            today = today,
            zoneId = zoneId
        )

        val activeScopeTxs = when (periodMode) {
            StatsPeriodMode.MONTHLY -> monthTransactions
            StatsPeriodMode.YEARLY -> yearTransactions
            StatsPeriodMode.TREND -> if (trendGranularity == TrendGranularity.DAILY) {
                monthTransactions
            } else {
                yearTransactions
            }
        }.filter { !it.isDeleted }

        val activeRankings = if (periodMode == StatsPeriodMode.YEARLY ||
            (periodMode == StatsPeriodMode.TREND && trendGranularity == TrendGranularity.MONTHLY)
        ) {
            yearlyStats.categoryRankings
        } else {
            monthlyStats.categoryRankings
        }

        val effectivePrimaryId = selectedPrimaryCategoryId
            ?.takeIf { id -> activeRankings.any { it.primaryCategoryId == id } }
            ?: activeRankings.firstOrNull()?.primaryCategoryId

        val activePrimaryRank = effectivePrimaryId?.let { id ->
            activeRankings.firstOrNull { it.primaryCategoryId == id }
        }
        val effectiveSubId = selectedSubCategoryId?.takeIf { sid ->
            activePrimaryRank?.subItems?.any { it.subCategoryId == sid } == true
        }

        val drillTxs: List<PreviewDayGroup> = if (effectivePrimaryId == null) {
            emptyList()
        } else {
            val filtered = activeScopeTxs.filter { tx ->
                tx.type == focusType &&
                    tx.primaryCategoryId == effectivePrimaryId &&
                    (effectiveSubId == null || tx.subCategoryId == effectiveSubId)
            }
            LedgerDataMapper.mapTransactionsToDayGroups(filtered, categoryById, zoneId)
        }

        val pointTxs: List<PreviewDayGroup> = when {
            (periodMode == StatsPeriodMode.TREND && trendGranularity == TrendGranularity.DAILY) &&
                selectedTrendDay != null -> {
                val filtered = monthTransactions.filter { tx ->
                    !tx.isDeleted &&
                        tx.type == focusType &&
                        Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zoneId).dayOfMonth == selectedTrendDay
                }
                LedgerDataMapper.mapTransactionsToDayGroups(filtered, categoryById, zoneId)
            }
            ((periodMode == StatsPeriodMode.YEARLY) ||
                (periodMode == StatsPeriodMode.TREND && trendGranularity == TrendGranularity.MONTHLY)) &&
                selectedTrendMonth != null -> {
                val filtered = yearTransactions.filter { tx ->
                    !tx.isDeleted &&
                        tx.type == focusType &&
                        Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zoneId).monthValue == selectedTrendMonth
                }
                LedgerDataMapper.mapTransactionsToDayGroups(filtered, categoryById, zoneId)
            }
            else -> emptyList()
        }

        return StatsUiState(
            periodMode = periodMode,
            focusType = focusType,
            selectedYear = selectedYear,
            trendGranularity = trendGranularity,
            selectedPrimaryCategoryId = effectivePrimaryId,
            selectedSubCategoryId = effectiveSubId,
            selectedTrendDay = selectedTrendDay,
            selectedTrendMonth = selectedTrendMonth,
            monthlyStats = monthlyStats,
            yearlyStats = yearlyStats,
            drillDownTransactions = drillTxs,
            selectedPointTransactions = pointTxs
        )
    }
}

// Integer-cent totals never round through floating point. Keep displayable totals bounded even for
// historical imports with combined amounts outside the supported Long range.
internal inline fun <T> Iterable<T>.sumMinorOf(amount: (T) -> Long): Long =
    fold(0L) { sum, row ->
        val value = amount(row)
        try {
            Math.addExact(sum, value)
        } catch (_: ArithmeticException) {
            if (value < 0) Long.MIN_VALUE else Long.MAX_VALUE
        }
    }
