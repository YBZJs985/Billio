package com.foldledger.app.core.data

import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

@kotlinx.serialization.Serializable
data class MonthlyBudget(val amount: Long = 0, val firstDay: Int = 1) {
    init {
        require(amount >= 0 && firstDay in 1..31)
    }

    internal fun period(today: LocalDate, spent: Long = 0): BudgetPeriod {
        fun anchor(month: YearMonth) = month.atDay(minOf(firstDay, month.lengthOfMonth()))
        val month = YearMonth.from(today)
        val startMonth = if (today < anchor(month)) month.minusMonths(1) else month
        // Anchor each month independently: a short February must not move March's payday.
        return BudgetPeriod(this, today, anchor(startMonth), anchor(startMonth.plusMonths(1)), spent)
    }

    internal fun observe(db: FoldLedgerDatabase, today: LocalDate, zone: ZoneId): Flow<BudgetPeriod> {
        val cycle = period(today)
        if (amount == 0L) return flowOf(cycle)
        val start = cycle.start.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return db.invalidationTracker.createFlow("transactions", "refund_links", "claims", "claim_prefs").map {
            db.withTransaction {
                val refunds = RefundRepository(db).read(end)
                val query = statsBucketQuery(listOf(start to end), budgetOnly = true,
                    refundOverrides = refunds.overrides(start, end))
                val spent = db.transactionDao().readStatsBuckets(query).sumMinorOf { it.toTotal().totalMinor }
                cycle.copy(spent = spent)
            }
        }.distinctUntilChanged().flowOn(Dispatchers.IO)
    }
}

internal data class BudgetPeriod(
    val budget: MonthlyBudget,
    val today: LocalDate,
    val start: LocalDate,
    val next: LocalDate,
    val spent: Long
) {
    val daysLeft = ChronoUnit.DAYS.between(today, next)
    val balance = budget.amount - spent
    val daily = balance.coerceAtLeast(0) / daysLeft
    val usageLabel: String get() {
        if (budget.amount == 0L || spent <= 0L) return "0%"
        val percent = spent.toBigDecimal().movePointRight(2)
            .divide(budget.amount.toBigDecimal(), 1, java.math.RoundingMode.DOWN)
        return if (percent.signum() == 0) "<0.1%" else percent.stripTrailingZeros().toPlainString() + "%"
    }
    val label: String get() {
        val end = next.minusDays(1)
        return "${start.monthValue}月${start.dayOfMonth}日 – ${end.monthValue}月${end.dayOfMonth}日"
    }
}
