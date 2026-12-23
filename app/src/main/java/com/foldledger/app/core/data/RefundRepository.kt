package com.foldledger.app.core.data

import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.dao.ReceiptCandidate
import com.foldledger.app.core.database.entity.RefundLinkEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

internal fun saturatedCashBalance(income: Long, refund: Long, expense: Long): Long =
    listOf(income, refund, -expense).sumMinorOf { it }

internal data class EffectiveRefund(val credit: TransactionEntity, val original: TransactionEntity, val applied: Long) {
    val counted get() = original.includeInTotals && credit.includeInTotals
}

internal class RefundProjection(
    val refunds: List<EffectiveRefund>,
    val markedIncome: List<TransactionEntity>,
    private val claims: Map<Long, com.foldledger.app.core.reimbursement.ClaimCost> = emptyMap()
) {
    private val byOriginal = refunds.groupBy { it.original.id }
    fun creditsFor(originalId: Long) = byOriginal[originalId].orEmpty()
    fun netFor(original: TransactionEntity): Long {
        val personal = claims[original.id]?.let { (it.amount - (it.actual ?: it.amount)).coerceAtLeast(0L) }
            ?: original.amountMinor
        return (personal - creditsFor(original.id).filter(EffectiveRefund::counted)
            .sumOf(EffectiveRefund::applied)).coerceAtLeast(0L)
    }

    fun personal(start: Long, end: Long) = claims.values.filter { it.time in start until end }
        .associate { it.id to (it.amount - (it.actual ?: it.amount)).coerceAtLeast(0L) }

    fun netExpenses(rows: List<TransactionEntity>) = rows.map { row ->
        val netAmount = netFor(row)
        if (netAmount == row.amountMinor) row else row.copy(amountMinor = netAmount)
    }

    fun overrides(start: Long, end: Long, includeExpenses: Boolean = true): Map<Long, Long> = buildMap {
        if (includeExpenses) putAll(personal(start, end))
        if (includeExpenses) for ((id, events) in byOriginal) {
            val source = events.first().original
            if (source.occurredAtEpochMs in start until end) {
                val net = netFor(source)
                if (net != source.amountMinor) put(id, net)
            }
        }
        for (credit in markedIncome) if (credit.occurredAtEpochMs in start until end) put(credit.id, 0L)
    }
}

/** IDs and amounts are typed Longs from the current Room snapshot. The CTE keeps wide sums in SQLite. */
internal class RefundSql(overrides: Map<Long, Long>) {
    val cte = if (overrides.isEmpty()) "" else overrides.entries.joinToString(",", "refund_net(bill_id, net_minor) AS (VALUES ", "),") {
        "(${it.key},${it.value})"
    }
    val join = if (cte.isEmpty()) "" else "LEFT JOIN refund_net ON refund_net.bill_id = transactions.id"
    val amount = if (cte.isEmpty()) "amount_minor" else "COALESCE(refund_net.net_minor, amount_minor)"
    val filter = if (cte.isEmpty()) "" else "AND COALESCE(refund_net.net_minor, 1) > 0"
}

internal data class RefundHistory(val original: TransactionEntity?, val credit: TransactionEntity?,
    val refunds: List<EffectiveRefund>, val available: Long)

internal data class RefundCreditPage(val rows: List<TransactionEntity>, val next: Pair<Long, Long>?)

internal class RefundRepository(
    private val db: FoldLedgerDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault
) {
    private val links = db.refundDao()
    private val tx = db.transactionDao()
    private val cost = db.costInsightDao()

    suspend fun isMarked(id: Long): Boolean = links.link(id) != null || tx.getById(id)?.let(ImportedRefunds::hasRefundMarker) == true

    suspend fun createdCredit(id: Long): Boolean = links.link(id)?.createdCredit == true

    suspend fun hasActiveRefunds(id: Long) = db.withTransaction { read().creditsFor(id).isNotEmpty() }

    fun observe(id: Long) = db.invalidationTracker.createFlow("transactions", "refund_links", "claims", "claim_prefs").map {
        db.withTransaction {
            val row = tx.getById(id)?.takeUnless { it.isDeleted }
            val projection = read()
            val original = row?.takeIf { it.type == TransactionType.EXPENSE }
                ?: projection.refunds.firstOrNull { it.credit.id == id }?.original
            val credit = row?.takeIf { candidate -> projection.markedIncome.any { it.id == candidate.id } }
            val refunds = original?.let { projection.creditsFor(it.id) }.orEmpty()
            RefundHistory(original, credit, refunds, (original?.amountMinor ?: 0L) - refunds.sumOf(EffectiveRefund::applied))
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /** Reads only marked income and its candidate originals. Callers with other reads own the transaction. */
    suspend fun read(asOfExclusive: Long = clock() + 1L): RefundProjection {
        val associations = links.links().associateBy(RefundLinkEntity::refundId)
        val related = (associations.keys + associations.values.mapNotNull { it.originalId })
            .chunked(350).flatMap { tx.getByIds(it) }.associateBy(TransactionEntity::id)
        val imported = cost.forecastRefunds(Long.MIN_VALUE, asOfExclusive)
            .filter { it.id !in associations && ImportedRefunds.hasRefundMarker(it) }
        val creditEligible = { row: TransactionEntity -> row.type == TransactionType.INCOME && !row.isDeleted &&
            row.amountMinor > 0L && row.occurredAtEpochMs < asOfExclusive }
        val explicit = associations.values.mapNotNull { link ->
            val credit = related[link.refundId]?.takeIf(creditEligible) ?: return@mapNotNull null
            val original = related[link.originalId]?.takeIf { validPair(it, credit) } ?: return@mapNotNull null
            credit to original
        }
        val pairs = explicit + matchImported(imported)
        val totals = mutableMapOf<Long, Long>()
        val effective = pairs.sortedWith(compareBy({ it.first.occurredAtEpochMs }, { it.first.id })).map { (credit, original) ->
            val prior = totals.getOrDefault(original.id, 0L)
            val applied = minOf(original.amountMinor - prior, credit.amountMinor)
            totals[original.id] = prior + applied
            EffectiveRefund(credit, original, applied)
        }
        val marked = associations.keys.mapNotNull { related[it]?.takeIf(creditEligible) } + imported
        val dao = db.claimDao()
        val includeAdvances = dao.prefs().firstOrNull()?.personal == true
        val costs = dao.costs().filter { !includeAdvances || it.actual != null }.associateBy { it.id }
        return RefundProjection(effective, marked, costs)
    }

    private suspend fun matchImported(imported: List<TransactionEntity>): List<Pair<TransactionEntity, TransactionEntity>> {
        val candidates = imported.mapNotNull { ImportedRefunds.refundReference(it)?.externalRef }.distinct()
            .chunked(350).flatMap { cost.forecastRefundSources(it) }
        return ImportedRefunds.match(imported, candidates)
    }

    /** A receipt shows its cash amount, not the applied amount. Only resolve sources for the visible page. */
    suspend fun receiptSources(page: List<ReceiptCandidate>): Map<Long, TransactionEntity> {
        val ids = page.mapNotNull { it.originalId }.distinct()
        val originals = if (ids.isEmpty()) emptyMap() else tx.getByIds(ids).associateBy { it.id }
        val imported = page.filter { it.markerId == null }.map { it.credit }
        return buildMap {
            for (row in page) {
                val source = originals[row.originalId] ?: continue
                if (validPair(source, row.credit)) put(row.credit.id, source)
            }
            for ((credit, original) in matchImported(imported)) put(credit.id, original)
        }
    }

    suspend fun search(originalId: Long, query: String, cursor: Pair<Long, Long>?): RefundCreditPage = db.withTransaction {
        val original = requireOriginal(originalId)
        val start = day(original.occurredAtEpochMs).atStartOfDay(zone()).toInstant().toEpochMilli()
        val results = links.incoming(original.currencyCode, start, clock() + 1L, query.trim(),
            cursor?.first ?: Long.MAX_VALUE, cursor?.second ?: Long.MAX_VALUE)
        val occupied = read().refunds.mapTo(HashSet()) { it.credit.id }
        RefundCreditPage(results.filterNot { it.id in occupied }, results.lastOrNull()?.takeIf { results.size == 40 }
            ?.let { it.occurredAtEpochMs to it.id })
    }

    suspend fun record(originalId: Long, amount: Long, receivedDay: LocalDate, note: String, key: String): Long = db.withTransaction {
        require(key.isNotBlank())
        links.priorRequest(key)?.let { prior ->
            require(links.link(prior)?.originalId == originalId) { "这次操作已用于另一笔账单" }
            return@withTransaction prior
        }
        val original = requireOriginal(originalId)
        val now = clock()
        val receivedAt = receivedAt(original, receivedDay)
        val category = db.categoryDao().getAllOnce().asSequence()
            .filter { it.type == TransactionType.INCOME && it.parentId == null && !it.isArchived }
            .sortedByDescending { it.iconKey == "refund" || it.name == "退款" }.firstOrNull()
        requireNotNull(category) { "请先启用一个收入分类" }
        val credit = TransactionEntity(type = TransactionType.INCOME, amountMinor = amount, currencyCode = original.currencyCode,
            occurredAtEpochMs = receivedAt, primaryCategoryId = category.id, note = note.trim(), includeInBudget = false,
            createdAtEpochMs = now, updatedAtEpochMs = now)
        checkCapacity(original, credit)
        val id = tx.insert(credit)
        links.save(RefundLinkEntity(id, originalId, createdCredit = true, requestKey = key))
        id
    }

    suspend fun bind(originalId: Long, creditId: Long) = db.withTransaction {
        val original = requireOriginal(originalId)
        val credit = requireNotNull(tx.getById(creditId)) { "到账记录已不存在" }
        val prior = links.link(creditId)
        if (prior?.originalId == originalId) return@withTransaction
        require(prior?.originalId == null && prior?.createdCredit != true) { "这笔到账已有退款关联" }
        val projection = read()
        require(projection.refunds.none { it.credit.id == creditId }) { "这笔到账已有退款关联" }
        require(db.lifecycleDao().linksForBill(creditId).none { it.billCreatedAt == credit.createdAtEpochMs }) { "这笔到账已关联物品处置" }
        checkCapacity(original, credit, projection)
        links.save(RefundLinkEntity(creditId, originalId, createdCredit = false))
    }

    suspend fun edit(creditId: Long, amount: Long, receivedDay: LocalDate, note: String) = db.withTransaction {
        val projection = read()
        val refund = requireNotNull(projection.refunds.firstOrNull { it.credit.id == creditId }) { "退款已变更，请返回重试" }
        val revised = refund.credit.copy(amountMinor = amount, occurredAtEpochMs = receivedAt(refund.original, receivedDay),
            note = note.trim(), updatedAtEpochMs = clock())
        checkCapacity(refund.original, revised, projection)
        tx.update(revised)
        if (links.link(creditId) == null) links.save(RefundLinkEntity(creditId, refund.original.id, createdCredit = false))
    }

    suspend fun revoke(creditId: Long) = db.withTransaction {
        val prior = links.link(creditId)
        if (prior?.createdCredit == true) {
            tx.softDelete(creditId, clock())
        } else {
            require(prior != null || read().refunds.any { it.credit.id == creditId }) { "退款关联已失效" }
            links.save(RefundLinkEntity(creditId, null, createdCredit = false))
        }
    }

    suspend fun checkBillChange(before: TransactionEntity, after: TransactionEntity) {
        if (before.type == after.type && before.amountMinor == after.amountMinor && before.occurredAtEpochMs == after.occurredAtEpochMs) return
        val link = links.link(before.id)
        if (link != null) {
            require(after.type == TransactionType.INCOME && after.amountMinor > 0L) { "退款到账须保留为有效入账" }
            if (link.originalId != null) {
                val original = tx.getById(link.originalId)
                require(original != null && !original.isDeleted) { "请先恢复原支出，再修改关联退款" }
            }
        }
        val projection = read()
        projection.refunds.firstOrNull { it.credit.id == before.id }?.let { checkCapacity(it.original, after, projection) }
        val connected = projection.creditsFor(before.id)
        require(connected.all { validPair(after, it.credit) &&
            (links.link(it.credit.id) != null || after.occurredAtEpochMs <= it.credit.occurredAtEpochMs) } &&
            connected.sumOf(EffectiveRefund::applied) <= after.amountMinor) {
            "请先在退款管理中处理已关联的退款"
        }
    }

    suspend fun checkRestore(row: TransactionEntity) {
        val source = links.link(row.id)?.originalId?.let { tx.getById(it) } ?: return
        if (!source.isDeleted) checkCapacity(source, row.copy(isDeleted = false))
    }

    private suspend fun requireOriginal(id: Long): TransactionEntity = requireNotNull(tx.getById(id)?.takeIf {
        !it.isDeleted && it.type == TransactionType.EXPENSE && it.amountMinor > 0L && it.occurredAtEpochMs <= clock()
    }) { "原支出已删除或不符合退款条件" }

    private fun day(epoch: Long) = Instant.ofEpochMilli(epoch).atZone(zone()).toLocalDate()

    private fun validPair(original: TransactionEntity, credit: TransactionEntity) =
        original.id != credit.id && original.type == TransactionType.EXPENSE && credit.type == TransactionType.INCOME &&
            !original.isDeleted && !credit.isDeleted && original.amountMinor > 0L && credit.amountMinor > 0L &&
            original.currencyCode == credit.currencyCode && day(original.occurredAtEpochMs) <= day(credit.occurredAtEpochMs)

    private fun receivedAt(original: TransactionEntity, day: LocalDate): Long {
        require(day in day(original.occurredAtEpochMs)..day(clock())) { "到账日期须在原支出日至今天之间" }
        return maxOf(original.occurredAtEpochMs, day.atStartOfDay(zone()).toInstant().toEpochMilli())
    }

    private suspend fun checkCapacity(original: TransactionEntity, credit: TransactionEntity, projection: RefundProjection? = null) {
        require(validPair(original, credit) && credit.occurredAtEpochMs <= clock()) { "核对到账日期、币种和收支方向" }
        require(credit.note.length <= 500) { "备注最多 500 字" }
        val available = (projection ?: read()).creditsFor(original.id)
            .filterNot { it.credit.id == credit.id }.fold(original.amountMinor) { remaining, event ->
                remaining - minOf(remaining, event.credit.amountMinor)
            }
        require(credit.amountMinor <= available) { "退款金额超过原支出剩余额度" }
    }
}
