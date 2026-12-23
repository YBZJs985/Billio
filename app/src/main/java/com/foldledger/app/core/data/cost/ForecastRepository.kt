package com.foldledger.app.core.data.cost

import androidx.room.withTransaction
import com.foldledger.app.core.data.PreferencesRepository
import com.foldledger.app.core.data.RefundRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.CostNature
import com.foldledger.app.core.database.entity.ScheduledTransactionEntity
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

internal data class ForecastSnapshot(val result: ForecastResult, val categories: Map<Long, CategoryEntity>) {
    fun primaryName(id: Long?) = categories[id]?.name ?: "未归类"
    fun secondaryName(id: Long?) = categories[id]?.name ?: "未设二级分类"
}

internal class ForecastRepository(
    private val database: FoldLedgerDatabase,
    private val preferences: PreferencesRepository
) {
    private val refunds = RefundRepository(database)

    fun observe(today: LocalDate, zone: ZoneId) =
        database.invalidationTracker.createFlow(
            "transactions", "categories", "category_cost_profiles", "transaction_cost_tags",
            "subscriptions", "subscription_renewals", "refund_links", "claims", "claim_prefs", "scheduled_transactions"
        ).map { read(today, zone) }.combine(preferences.runwaySettings) { ledger, settings ->
            val plans = resolveRunwayPayments(today, settings, ledger.fixed, ledger.subscriptions, ledger.schedule)
            val subscriptions = ledger.subscriptions.associateBy { "sub:" + it.id }
            val scheduledBySource = ledger.scheduledRules.associateBy { "sched:" + it.id }
            val payments = plans.payments
                .filter { it.kind != PaymentKind.INCOME && YearMonth.from(it.day) == YearMonth.from(today) }
                .map { payment ->
                    val category = when (payment.kind) {
                        PaymentKind.SUBSCRIPTION -> subscriptions[payment.source]?.let { ForecastCategory(it.primaryCategoryId, it.subCategoryId) }
                        PaymentKind.FIXED -> scheduledBySource[payment.source]?.let {
                            ForecastCategory(it.primaryCategoryId, it.subCategoryId)
                        } ?: payment.source.removePrefix("fixed:").split('/', limit = 3).let { parts ->
                            ForecastCategory(parts.firstOrNull()?.toLongOrNull(), parts.getOrNull(1)?.toLongOrNull())
                        }
                        else -> null
                    } ?: ForecastCategory(null)
                    val kind = when (payment.kind) {
                        PaymentKind.SUBSCRIPTION -> ForecastKind.SUBSCRIPTION
                        PaymentKind.FIXED -> ForecastKind.FIXED
                        else -> ForecastKind.ONE_OFF
                    }
                    ForecastPayment(payment.source, payment.original, payment.day, payment.title, payment.amount, kind, category)
                }
            val input = ForecastInput(today, ledger.covered, ledger.rows, payments,
                completeThrough = today.minusDays(1), closed = false, unknownPlans = plans.missing.map(FixedGroup::title),
                gap = observedForecastGap(ledger.rows, today.minusDays(1)))
            ForecastSnapshot(ForecastEngine.calculate(input), ledger.categories)
        }.flowOn(Dispatchers.Default)

    private suspend fun read(today: LocalDate, zone: ZoneId): Ledger = database.withTransaction {
        val dao = database.costInsightDao()
        val from = YearMonth.from(today).minusMonths(3).atDay(1)
        val start = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = minOf(today.plusDays(1).atStartOfDay(zone).toInstant(), Instant.now().plusMillis(1)).toEpochMilli()
        val covered = dao.forecastEarliestExpense()?.takeIf { it < end }?.let {
            maxOf(from, Instant.ofEpochMilli(it).atZone(zone).toLocalDate())
        }
        val credits = refunds.read(end).refunds.filter { it.counted && it.applied > 0 && it.credit.occurredAtEpochMs >= start }
        val costs = refunds.read(end).personal(start, end)
        val purchases = dao.runwayExpenses(start, end).map { row -> costs[row.id]?.let { row.copy(amountMinor = it) } ?: row }.filter { it.amountMinor > 0 }
        val extraOriginals = credits.map { it.original }.filter { it.occurredAtEpochMs < start }.distinctBy(TransactionEntity::id)
        val transactions = purchases + extraOriginals
        val tags = (dao.runwayTags(start, end) + extraOriginals.mapNotNull { dao.getTransactionCostTag(it.id) })
            .associateBy { it.transactionId }
        val classification = CostClassification(dao.getCategoryCostProfilesOnce().associateBy { it.categoryId }, tags)
        val categories = dao.runwayCategories().associateBy(CategoryEntity::id)
        val renewals = (dao.runwayRenewals(start, end, today.toEpochDay()) + extraOriginals.map { it.id }
            .chunked(350).flatMap { dao.forecastRenewalLinks(it) }).distinctBy { it.id }
        val linked = renewals.mapNotNull { renewal -> renewal.transactionId?.let { it to renewal } }.toMap()
        val subscriptions = database.subscriptionDao().subscriptions()
        val scheduledRules = database.scheduledTransactionDao().getAllRulesOnce()
        val fixed = mutableListOf<TransactionEntity>()
        val rows = transactions.map { transaction ->
            val day = Instant.ofEpochMilli(transaction.occurredAtEpochMs).atZone(zone).toLocalDate()
            val renewal = linked[transaction.id]
            val nature = CostNature.fromWireOrNull(tags[transaction.id]?.natureOverride)
            val kind = when {
                renewal != null -> ForecastKind.SUBSCRIPTION
                classification.recurring(transaction) -> ForecastKind.FIXED
                nature == CostNature.ONE_OFF -> ForecastKind.ONE_OFF
                else -> ForecastKind.DAILY
            }
            if (kind == ForecastKind.FIXED && day >= today.minusDays(RunwayEngine.HISTORY)) fixed += transaction
            ForecastExpense(transaction.id.toString(), day, transaction.amountMinor,
                ForecastCategory(transaction.primaryCategoryId, transaction.subCategoryId), kind,
                explicitRegular = nature == CostNature.REGULAR,
                occurrence = renewal?.let { "sub:" + it.subscriptionId to LocalDate.ofEpochDay(it.dueDay) })
        }
        val refunds = credits.map { (refund, original, applied) ->
            val day = Instant.ofEpochMilli(refund.occurredAtEpochMs).atZone(zone).toLocalDate()
            ForecastExpense(refund.id.toString(), day, applied,
                ForecastCategory(original.primaryCategoryId, original.subCategoryId), refundOf = original.id.toString())
        }
        Ledger(
            rows + refunds,
            fixed.runwayFixedGroups(categories),
            subscriptions,
            subscriptionSchedules(subscriptions, renewals) + scheduledRuleSchedules(scheduledRules, categories),
            categories,
            covered,
            scheduledRules
        )
    }

    private data class Ledger(
        val rows: List<ForecastExpense>, val fixed: List<FixedGroup>, val subscriptions: List<SubscriptionEntity>,
        val schedule: List<RunwaySchedule>, val categories: Map<Long, CategoryEntity>, val covered: LocalDate?,
        val scheduledRules: List<ScheduledTransactionEntity>
    )
}


/** An interior hiatus bounded by observed purchases on both sides. Quiet tail days remain eligible. */
internal fun observedForecastGap(rows: List<ForecastExpense>, completeThrough: LocalDate): Boolean {
    val days = rows.asSequence().filter { it.refundOf == null && it.day in completeThrough.minusDays(55)..completeThrough }
        .map(ForecastExpense::day).distinct().sorted().toList()
    return days.zipWithNext().withIndex().any { (index, dates) ->
        index >= 6 && days.lastIndex - index >= 3 && dates.second.toEpochDay() - dates.first.toEpochDay() > 15
    }
}
