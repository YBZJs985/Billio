package com.foldledger.app.core.data.subscriptions

import androidx.room.withTransaction
import com.foldledger.app.core.data.RefundRepository
import com.foldledger.app.core.data.sumMinorOf
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.dao.SubscriptionPayment
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.SubscriptionIconSource
import com.foldledger.app.core.database.entity.SubscriptionRenewalEntity
import com.foldledger.app.core.database.entity.SubscriptionUsageNote
import com.foldledger.app.core.model.TransactionType
import java.text.Normalizer
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

internal data class RadarDue(val subscription: SubscriptionEntity, val day: LocalDate, val pending: Boolean)
internal data class RadarPayment(val renewal: SubscriptionRenewalEntity, val paid: Long, val net: Long)
internal data class RadarPriceChange(val earlier: RadarPayment, val latest: RadarPayment)
internal data class RadarDuplicate(val evidence: String, val subscriptions: List<SubscriptionEntity>)
internal data class RadarEntry(val subscription: SubscriptionEntity, val history: List<RadarPayment>,
    val price: RadarPriceChange?, val usage: SubscriptionUsageNote?)
internal data class SubscriptionRadar(val costs: SubscriptionCosts, val due: List<RadarDue>,
    val peak: Pair<YearMonth, Long>?, val duplicates: List<RadarDuplicate>, val entries: List<RadarEntry>) {
    val futureMinor get() = due.filterNot { it.pending }.sumMinorOf { it.subscription.expectedMinor }
    val pendingMinor get() = due.filter { it.pending }.sumMinorOf { it.subscription.expectedMinor }
}

internal class SubscriptionRadarRepository(private val db: FoldLedgerDatabase) {
    private val dao = db.subscriptionDao()
    private val refunds = RefundRepository(db)

    fun observe(today: LocalDate) = db.invalidationTracker.createFlow(
        "subscriptions", "subscription_renewals", "subscription_usage_notes", "transactions", "refund_links", "claims", "claim_prefs"
    ).map {
        db.withTransaction {
            val subscriptions = dao.subscriptions()
            val eligible = paidRenewals(today)
            val history = eligible.groupBy { it.renewal.subscriptionId }
            val use = dao.usageNotes().associateBy { it.subscriptionId }
            val entries = subscriptions.map { subscription ->
                val paid = history[subscription.id].orEmpty().sortedBy { it.renewal.dueDay }
                RadarEntry(subscription, paid, compareRadarPrice(subscription, paid), use[subscription.id])
            }
            val costs = computeSubscriptionCosts(subscriptions, eligible.map {
                SubscriptionPayment(requireNotNull(it.renewal.paidDay), it.paid)
            }, today)
            val due = projectRadarSchedule(subscriptions, today)
            val peak = due.filterNot { it.pending }.groupBy { YearMonth.from(it.day) }
                .map { (month, entries) -> month to entries.sumMinorOf { it.subscription.expectedMinor } }
                .maxWithOrNull(compareBy<Pair<YearMonth, Long>> { it.second }.thenByDescending { it.first })
            SubscriptionRadar(costs, due, peak, radarDuplicates(subscriptions), entries)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    internal suspend fun paidRenewals(today: LocalDate): List<RadarPayment> {
        val posted = dao.renewals().filter { !it.skipped && (it.paidDay ?: Long.MAX_VALUE) <= today.toEpochDay() }
        if (posted.isEmpty()) return emptyList()
        val ids = posted.mapNotNull { it.transactionId }.distinct()
        val bills = ids.chunked(350).flatMap { db.transactionDao().getByIds(it) }.associateBy { it.id }
        val net = refunds.read()
        return posted.mapNotNull { renewal ->
            val id = renewal.transactionId
            if (id == null) {
                val amount = renewal.paidMinor?.takeIf { it > 0 } ?: return@mapNotNull null
                return@mapNotNull RadarPayment(renewal, amount, amount)
            }
            val row = bills[id]?.takeIf { !it.isDeleted && it.type == TransactionType.EXPENSE && it.currencyCode == "CNY" && it.amountMinor > 0 }
                ?: return@mapNotNull null
            RadarPayment(renewal, row.amountMinor, net.netFor(row))
        }
    }

    suspend fun saveUsage(note: SubscriptionUsageNote) = db.withTransaction {
        require(dao.get(note.subscriptionId) != null) { "订阅已不存在" }
        require(note.isValid()) { "填写有效的次数和观察天数，或清空次数并只保留手动标记" }
        if (note.count == null && !note.low) dao.removeUsageNote(note.subscriptionId) else dao.saveUsageNote(note)
    }
}

internal fun projectRadarSchedule(subscriptions: List<SubscriptionEntity>, today: LocalDate): List<RadarDue> {
    val end = today.plusDays(90)
    return buildList {
        for (subscription in subscriptions.filter { it.statusType.scheduled }) {
            var due = subscription.dueDate
            if (due <= today) {
                add(RadarDue(subscription, due, pending = true))
                due = subscription.defaultNextDate(today)
            }
            while (due < end) {
                add(RadarDue(subscription, due, pending = false))
                due = subscription.cycleType.advance(due, subscription.anchorDay, subscription.customDays)
            }
        }
    }.sortedWith(compareBy<RadarDue> { it.day }.thenBy { it.subscription.id })
}

internal fun compareRadarPrice(subscription: SubscriptionEntity, paid: List<RadarPayment>): RadarPriceChange? {
    val pairs = paid.takeLast(2)
    if (pairs.size != 2) return null
    val (earlier, latest) = pairs
    val cycle = subscription.cycleType
    val valid = pairs.all {
        val due = LocalDate.ofEpochDay(it.renewal.dueDay)
        cycle.advance(due, subscription.anchorDay, subscription.customDays).toEpochDay() == it.renewal.nextDueDay
    }
    return RadarPriceChange(earlier, latest).takeIf { valid && earlier.renewal.nextDueDay == latest.renewal.dueDay }
}

internal fun radarDuplicates(subscriptions: List<SubscriptionEntity>): List<RadarDuplicate> {
    val active = subscriptions.filter { it.statusType.scheduled }
    val names = active.groupBy {
        Normalizer.normalize(it.name, Normalizer.Form.NFKC).trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
    }.filter { (key, group) -> key.isNotEmpty() && group.size >= 2 }.values.map { RadarDuplicate("同名订阅", it) }
    val brands = active.filter { SubscriptionIconSource.fromWire(it.iconSourceType) == SubscriptionIconSource.BRAND && !it.brandId.isNullOrBlank() }
        .groupBy { it.brandId }.values.filter { it.size >= 2 }.map { RadarDuplicate("同品牌订阅", it) }
    return (names + brands).distinctBy { group -> group.subscriptions.map { it.id }.sorted() }
}
