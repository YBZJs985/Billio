package com.foldledger.app.core.data

import androidx.room.withTransaction
import com.foldledger.app.core.data.annual.AnnualSemanticAnalyzer
import com.foldledger.app.core.data.annual.AnnualSemanticProfile
import com.foldledger.app.core.data.annual.AnnualTagEngine
import com.foldledger.app.core.data.annual.AnnualTagEvaluation
import com.foldledger.app.core.data.cost.LivingCostPeriod
import com.foldledger.app.core.data.cost.LivingCostReport
import com.foldledger.app.core.data.cost.LivingCostRepository
import com.foldledger.app.core.data.lifecycle.LifecycleRecord
import com.foldledger.app.core.data.lifecycle.LifecycleRepository
import com.foldledger.app.core.data.subscriptions.RadarPayment
import com.foldledger.app.core.data.subscriptions.SubscriptionRadarRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.ConsumptionTimeProfile
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.ReportRange
import com.foldledger.app.core.model.StatisticsReport
import com.foldledger.app.core.model.TransactionType
import java.math.BigInteger
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

internal data class AnnualItems(
    val acquisitions: Int,
    val dispositions: Int,
    val linkedExpenses: BigInteger?,
    val recovered: BigInteger?,
    val sampledItems: Int
)

internal data class AnnualHistory(
    val visibleBills: Int,
    val grossCashExpense: Long,
    val cashRefunds: Long,
    val refundTxCount: Int,
    val workProfile: ConsumptionTimeProfile?,
    val subscriptions: List<RadarPayment>,
    val subscriptionsById: Map<Long, SubscriptionEntity>,
    val prices: List<ProductPrices>,
    val netExpenseTransactions: List<TransactionEntity>,
    val prevYearNetExpenseTransactions: List<TransactionEntity>,
    val categoriesById: Map<Long, CategoryEntity>
)

internal data class AnnualReport(
    val year: Int,
    val through: LocalDate,
    val ledger: StatisticsReport,
    val costs: LivingCostReport,
    val items: AnnualItems,
    val history: AnnualHistory,
    val semantic: AnnualSemanticProfile,
    val tags: AnnualTagEvaluation
) {
    val hasData get() = history.visibleBills > 0 || items.sampledItems > 0 || history.subscriptions.isNotEmpty() ||
        history.prices.any { it.eligible.isNotEmpty() }
    val comparablePrices get() = history.prices.filter { it.comparison != null }
    val paidSubscriptionMinor get() = history.subscriptions.sumMinorOf { it.paid }
    val workMinutes get() = history.workProfile?.minutesFor(ledger.totals.expense)
}

internal class AnnualReportRepository(private val db: FoldLedgerDatabase, preferences: UserPreferencesStore) {
    private val statistics = StatisticsReportRepository(db)
    private val cost = LivingCostRepository(db, preferences)
    private val refunds = RefundRepository(db)
    private val prices = PriceTrackingRepository(db)
    private val subscriptions = SubscriptionRadarRepository(db)
    private val lifecycle = LifecycleRepository(db)

    fun observe(year: Int, today: LocalDate, zone: ZoneId) = run {
        require(year in 1900..today.year)
        val fullYear = ReportRange.year(year)
        val through = minOf(today, fullYear.end.minusDays(1))
        val range = fullYear.copy(end = through.plusDays(1))
        val start = range.start.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = range.end.atStartOfDay(zone).toInstant().toEpochMilli()

        val prevStart = range.start.minusYears(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val prevEnd = range.end.minusYears(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val supporting = db.invalidationTracker.createFlow(
            "transactions", "refund_links", "claims", "claim_prefs", "subscriptions", "subscription_renewals", "consumption_time_profile",
            "price_products", "price_observations", "categories"
        ).map {
            db.withTransaction {
                val refundSnapshot = refunds.read()
                val gross = db.transactionDao().readStatsBuckets(statsBucketQuery(listOf(start to end), countedOnly = true,
                    refundOverrides = refundSnapshot.personal(start, end)))
                    .filter { it.type == TransactionType.EXPENSE }.sumMinorOf { it.toTotal().totalMinor }
                val refundInWindow = refundSnapshot.markedIncome.filter {
                    it.includeInTotals && it.occurredAtEpochMs in start until end
                }
                val refunded = refundInWindow.sumMinorOf { it.amountMinor }
                val yearPaid = subscriptions.paidRenewals(today).filter {
                    LocalDate.ofEpochDay(requireNotNull(it.renewal.paidDay)) in range.start..through
                }
                val subsById = db.subscriptionDao().subscriptions().associateBy { it.id }
                val categoriesById = db.categoryDao().getAllOnce().associateBy { it.id }

                val rawCurrentExpenses = db.transactionDao().getActiveByDateRangeOnce(start, end)
                    .filter { it.type == TransactionType.EXPENSE && it.includeInTotals }
                val netCurrentExpenses = refundSnapshot.netExpenses(rawCurrentExpenses)
                    .filter { it.amountMinor > 0L }

                val rawPrevExpenses = db.transactionDao().getActiveByDateRangeOnce(prevStart, prevEnd)
                    .filter { it.type == TransactionType.EXPENSE && it.includeInTotals }
                val netPrevExpenses = refundSnapshot.netExpenses(rawPrevExpenses)
                    .filter { it.amountMinor > 0L }

                AnnualHistory(
                    visibleBills = db.transactionDao().countCountedBetween(start, end),
                    grossCashExpense = gross,
                    cashRefunds = refunded,
                    refundTxCount = refundInWindow.size,
                    workProfile = db.consumptionTimeDao().profile(),
                    subscriptions = yearPaid,
                    subscriptionsById = subsById,
                    prices = prices.within(start, end),
                    netExpenseTransactions = netCurrentExpenses,
                    prevYearNetExpenseTransactions = netPrevExpenses,
                    categoriesById = categoriesById
                )
            }
        }
        combine(
            statistics.observe(range, today, zone),
            cost.observeReport(LivingCostPeriod.CUSTOM, range.start, through, through, zone),
            lifecycle.observe(today, zone),
            supporting
        ) { ledger, livingCost, lifecycleData, history ->
            val itemsSummary = annualItems(lifecycleData.records, range.start, range.end)
            val semantic = AnnualSemanticAnalyzer.analyze(
                year = year,
                startDate = range.start,
                throughDate = through,
                zone = zone,
                netExpenseTransactions = history.netExpenseTransactions,
                totalIncomeMinor = ledger.totals.income,
                totalRefundMinor = history.cashRefunds,
                refundTxCount = history.refundTxCount,
                categoriesById = history.categoriesById,
                paidSubscriptions = history.subscriptions,
                subscriptionsById = history.subscriptionsById,
                trackedLifecycleItems = itemsSummary.sampledItems,
                previousYearNetExpenses = history.prevYearNetExpenseTransactions
            )
            val tagEval = AnnualTagEngine.evaluate(semantic)
            AnnualReport(year, through, ledger, livingCost, itemsSummary, history, semantic, tagEval)
        }.distinctUntilChanged().flowOn(Dispatchers.Default)
    }
}

internal fun annualItems(records: List<LifecycleRecord>, start: LocalDate, end: LocalDate): AnnualItems {
    val days = start.toEpochDay() until end.toEpochDay()
    val additions = records.count { it.item.acquiredDay in days }
    val disposals = records.count { it.item.endDay?.let { day -> day in days } == true }
    val events = records.flatMap { record -> record.events.filter { it.day in days }.mapNotNull { it.amount } }
    val spent = events.filter { it > 0L }.takeIf { it.isNotEmpty() }?.fold(BigInteger.ZERO) { total, value -> total + value.toBigInteger() }
    val recovered = events.filter { it < 0L }.takeIf { it.isNotEmpty() }?.fold(BigInteger.ZERO) { total, value -> total - value.toBigInteger() }
    val visible = records.count { record -> record.item.acquiredDay in days || record.item.endDay?.let { it in days } == true ||
        record.events.any { it.day in days && it.amount != null } }
    return AnnualItems(additions, disposals, spent, recovered, visible)
}
