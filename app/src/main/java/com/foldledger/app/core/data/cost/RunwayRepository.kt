package com.foldledger.app.core.data.cost

import androidx.room.withTransaction
import com.foldledger.app.core.data.PreferencesRepository
import com.foldledger.app.core.data.RefundRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.ScheduledTransactionEntity
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class RunwaySnapshot(
    val today: LocalDate,
    val settings: RunwaySettings,
    val history: RunwayHistory,
    val historicalSpend: Long,
    val topCategory: String?,
    val excludedLarge: Int,
    val payments: List<RunwayPayment>,
    val missing: List<FixedGroup>,
    val groups: List<FixedGroup>,
    val subscriptions: List<SubscriptionEntity>,
    val estimates: Map<RunwayMode, RunwayEstimate>,
    val topIcon: String? = null,
    val topMinor: Long = 0L,
    val scheduledRules: List<ScheduledTransactionEntity> = emptyList()
) {
    val subscriptionsDue = payments.filter { it.kind == PaymentKind.SUBSCRIPTION && it.day < today.plusDays(30) }
    val upcoming = payments.filter { it.day < today.plusDays(30) }
    val scale = RunwayEngine.scale(estimates.values)
}

internal class RunwayRepository(
    private val db: FoldLedgerDatabase,
    private val preferences: PreferencesRepository
) {
    private val refunds = RefundRepository(db)
    val settings = preferences.runwaySettings
    val feature = preferences.homeFeature
    suspend fun select(feature: FeatureCard) = preferences.setHomeFeature(feature)
    suspend fun update(change: (RunwaySettings) -> RunwaySettings) = preferences.updateRunwaySettings(change)

    fun observe(today: LocalDate, zone: ZoneId) =
        combine(observeLedger(today, zone), settings) { ledger, config ->
            val plan = resolveRunwayPayments(today, config, ledger.groups, ledger.subscriptions, ledger.schedule)
            val missing = plan.missing
            val actualPayments = plan.payments
            val income = config.income?.takeIf { it.day in today.toEpochDay() until today.plusDays(RunwayEngine.HORIZON.toLong()).toEpochDay() }
                ?.let { RunwayPayment("income", "模拟收入", it.amount, LocalDate.ofEpochDay(it.day),
                    LocalDate.ofEpochDay(it.day), PaymentKind.INCOME) }
            RunwaySnapshot(today, config, ledger.history, ledger.total, ledger.top, ledger.excludedLarge,
                (actualPayments + listOfNotNull(income)).sortedBy(RunwayPayment::day), missing, ledger.groups,
                ledger.subscriptions, RunwayEngine.calculate(today, ledger.history, actualPayments, config, missing.isNotEmpty()),
                ledger.topIcon, ledger.topMinor, ledger.scheduledRules)
        }.flowOn(Dispatchers.Default)

    private fun observeLedger(today: LocalDate, zone: ZoneId) = db.invalidationTracker.createFlow(
        "transactions", "categories", "category_cost_profiles", "transaction_cost_tags",
        "subscriptions", "subscription_renewals", "refund_links", "claims", "claim_prefs", "scheduled_transactions"
    ).map {
        val dao = db.costInsightDao()
        val start = today.minusDays(RunwayEngine.HISTORY).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val slice = db.withTransaction {
            LedgerSlice(
                refunds.read().netExpenses(dao.runwayExpenses(start, end)),
                dao.getCategoryCostProfilesOnce(),
                dao.runwayTags(start, end),
                dao.runwayCategories(),
                db.subscriptionDao().subscriptions(),
                dao.runwayRenewals(start, end, today.toEpochDay()),
                db.scheduledTransactionDao().getAllRulesOnce()
            )
        }
        val linked = slice.renewals.mapNotNull { it.transactionId }.toHashSet()
        val categories = slice.categories.associateBy { it.id }
        val classify = CostClassification(slice.profiles.associateBy { it.categoryId }, slice.tags.associateBy { it.transactionId })
        val eligible = slice.transactions.filter { it.amountMinor > 0 }
        val nonLinked = eligible.filterNot { it.id in linked }
        val (recurring, variable) = nonLinked.partition { classify.recurring(it) }
        val threshold = classify.oneOffThreshold(variable.map { it.amountMinor })
        val (large, regular) = variable.partition { classify.oneOff(it, threshold) }
        val history = RunwayEngine.history(today, regular.map {
            RunwayExpense(Instant.ofEpochMilli(it.occurredAtEpochMs).atZone(zone).toLocalDate(),
                it.amountMinor, classify.necessity(it))
        })
        val groups = recurring.runwayFixedGroups(categories)
        val totals = eligible.groupingBy { it.primaryCategoryId }.fold(BigInteger.ZERO) { sum, row -> sum + row.amountMinor.exact() }
        val activeScheduled = slice.scheduledRules.filter { it.isEnabled && it.type == TransactionType.EXPENSE && it.amountMinor > 0L }
        val schedule = subscriptionSchedules(slice.subscriptions, slice.renewals) +
            scheduledRuleSchedules(activeScheduled, categories)
        val leader = totals.maxByOrNull { it.value }
        val category = leader?.let { categories[it.key] }
        LedgerData(history, totals.values.fold(BigInteger.ZERO, BigInteger::add).asMinor(),
            category?.name, category?.iconKey, leader?.value?.asMinor() ?: 0L, large.size, groups,
            slice.subscriptions, schedule, activeScheduled)
    }

    private data class LedgerSlice(
        val transactions: List<com.foldledger.app.core.database.entity.TransactionEntity>,
        val profiles: List<com.foldledger.app.core.database.entity.CategoryCostProfileEntity>,
        val tags: List<com.foldledger.app.core.database.entity.TransactionCostTagEntity>,
        val categories: List<com.foldledger.app.core.database.entity.CategoryEntity>,
        val subscriptions: List<SubscriptionEntity>,
        val renewals: List<com.foldledger.app.core.database.entity.SubscriptionRenewalEntity>,
        val scheduledRules: List<ScheduledTransactionEntity>
    )

    private data class LedgerData(
        val history: RunwayHistory, val total: Long, val top: String?, val topIcon: String?, val topMinor: Long, val excludedLarge: Int,
        val groups: List<FixedGroup>, val subscriptions: List<SubscriptionEntity>, val schedule: List<RunwaySchedule>,
        val scheduledRules: List<ScheduledTransactionEntity>
    )
}

internal fun Iterable<RunwayPayment>.totalOutgoing(): Long =
    filterNot { it.kind == PaymentKind.INCOME }.fold(BigInteger.ZERO) { sum, row -> sum + row.amount.exact() }.asMinor()
