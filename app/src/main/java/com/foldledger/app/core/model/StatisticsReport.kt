package com.foldledger.app.core.model

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

internal enum class ReportPeriod { MONTH, YEAR, CUSTOM }

internal data class ReportRange(
    val mode: ReportPeriod,
    val start: LocalDate,
    val end: LocalDate,
    val firstDay: Int = 1
) {
    init {
        require(start < end)
        require(ChronoUnit.DAYS.between(start, end) <= 3660)
        require(firstDay in 1..31)
    }

    val days: Long get() = ChronoUnit.DAYS.between(start, end)

    val billingMonth: YearMonth get() = BillingMonthCycle.monthOf(start, firstDay)

    fun shift(delta: Long): ReportRange = when (mode) {
        ReportPeriod.MONTH -> month(billingMonth.plusMonths(delta), firstDay)
        ReportPeriod.YEAR -> year(start.plusYears(delta).year)
        ReportPeriod.CUSTOM -> copy(start = start.plusDays(days * delta), end = end.plusDays(days * delta))
    }

    fun comparison(today: LocalDate): Pair<ReportRange, ReportRange> {
        val current = if (today >= start && today < end.minusDays(1)) copy(end = today.plusDays(1)) else this
        val previous = when (mode) {
            ReportPeriod.YEAR -> {
                val lastYear = year(start.year - 1)
                if (current == this) lastYear else lastYear.copy(end = today.minusYears(1).plusDays(1))
            }
            ReportPeriod.MONTH -> {
                val lastMonth = month(billingMonth.minusMonths(1), firstDay)
                if (current == this) lastMonth else lastMonth.copy(end = minOf(lastMonth.start.plusDays(current.days), lastMonth.end))
            }
            ReportPeriod.CUSTOM -> copy(start = start.minusDays(current.days), end = start)
        }
        return current to previous
    }

    fun bins(): List<Pair<LocalDate, LocalDate>> {
        val dates = mutableListOf(start)
        while (dates.last() < end) {
            val date = dates.last()
            val next = when {
                mode == ReportPeriod.YEAR -> date.plusMonths(1)
                days <= 31 -> date.plusDays(1)
                days <= 366 -> YearMonth.from(date).plusMonths(1).atDay(1)
                else -> LocalDate.of(date.year + 1, 1, 1)
            }
            dates += minOf(end, next)
        }
        return dates.zipWithNext()
    }

    companion object {
        fun month(month: YearMonth, firstDay: Int = 1): ReportRange {
            val clamped = BillingMonthCycle.clampFirstDay(firstDay)
            val (start, end) = BillingMonthCycle.bounds(month, clamped)
            return ReportRange(ReportPeriod.MONTH, start, end, clamped)
        }
        fun year(year: Int) = ReportRange(ReportPeriod.YEAR, LocalDate.of(year, 1, 1), LocalDate.of(year + 1, 1, 1))
    }
}

internal data class ReportPoint(
    val start: LocalDate,
    val end: LocalDate,
    val expense: Long,
    val income: Long,
    val expenseCount: Int,
    val incomeCount: Int
) {
    val count get() = expenseCount + incomeCount
    fun count(type: TransactionType) = if (type == TransactionType.EXPENSE) expenseCount else incomeCount
}

internal data class ReportTotals(val expense: Long, val income: Long) {
    val balance get() = income - expense
    fun amount(type: TransactionType) = if (type == TransactionType.EXPENSE) expense else income
}

internal data class ReportComparison(
    val current: ReportRange,
    val previous: ReportRange,
    val currentTotals: ReportTotals,
    val previousTotals: ReportTotals,
    val currentCategories: Map<Pair<TransactionType, Long>, Long>,
    val previousCategories: Map<Pair<TransactionType, Long>, Long>,
    val currentSamples: Map<Pair<TransactionType, Long>, Int> = emptyMap(),
    val previousSamples: Map<Pair<TransactionType, Long>, Int> = emptyMap()
) {
    /** Avoid a percentage anchored to a single isolated purchase or an empty period. */
    fun canCompare(type: TransactionType, category: Long? = null): Boolean {
        fun Map<Pair<TransactionType, Long>, Int>.sampled(): Boolean {
            val observations = if (category != null) get(type to category) ?: 0
                else entries.sumOf { if (it.key.first == type) it.value else 0 }
            return observations >= 3
        }
        return currentSamples.sampled() && previousSamples.sampled()
    }
}

internal data class StatisticsReport(
    val range: ReportRange,
    val totals: ReportTotals,
    val averageExpense: Long,
    val rankings: Map<TransactionType, List<PrimaryCategoryRankItem>>,
    val points: List<ReportPoint>,
    val comparison: ReportComparison
)
