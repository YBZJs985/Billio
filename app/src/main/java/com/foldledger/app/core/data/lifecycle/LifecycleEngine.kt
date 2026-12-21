package com.foldledger.app.core.data.lifecycle

import com.foldledger.app.core.data.ImportedRefunds
import com.foldledger.app.core.database.dao.LifecycleBill
import com.foldledger.app.core.database.entity.LifecycleItemEntity
import com.foldledger.app.core.database.entity.LifecycleLinkEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionType
import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal enum class ItemEnd(val key: String, val label: String, val status: String) {
    SALE("sale", "出售", "已出售"), GIFT("gift", "赠送", "已赠送"), SCRAP("scrap", "报废", "已报废")
}

internal enum class ItemCost(val key: String, val label: String, val type: TransactionType = TransactionType.EXPENSE) {
    PURCHASE("purchase", "购买"), ACCESSORY("accessory", "配件"), CARE("care", "维护"), REPAIR("repair", "维修"),
    INTEREST("interest", "融资利息"), DISPOSAL("disposal", "处置费用"), SALE("sale", "出售所得", TransactionType.INCOME)
}

internal enum class LifecycleIssue(val label: String) {
    BILL_MISSING("原账单已删除或找不到"), BILL_TYPE("账单收支方向或币种已变更"), REFUND_AS_SALE("退款由原支出带入"),
    AMOUNT("分摊合计超过账单金额"), LOAN("车贷或房贷账单只计入已确认的利息"),
    INVALID_DATE("账单日期待核对"), BEFORE_START("账单早于开始持有"), AFTER_END("账单晚于结束持有"),
    BEFORE_END("账单早于结束持有"), SALE_STATUS("物品尚未标记出售"), PURCHASE_MISSING("缺少购入成本"),
    SALE_MISSING("出售所得待关联"), DATE("取得或结束日期待核对"), REFUND_CAP("退款超过原支出，超额部分未计入")
}

internal data class LifecycleEvent(val key: String, val day: Long, val label: String, val note: String = "", val amount: Long? = null, val order: Int = 1)
internal data class LifecycleLink(val source: LifecycleLinkEntity, val bill: LifecycleBill?, val issue: LifecycleIssue?)
internal data class LifecycleRecord(
    val item: LifecycleItemEntity,
    val gross: BigInteger,
    val refunds: BigInteger,
    val proceeds: BigInteger,
    val days: Long?,
    val daily: BigInteger?,
    val issues: List<LifecycleIssue>,
    val events: List<LifecycleEvent>,
    val links: List<LifecycleLink>,
    val hasPhoto: Boolean
) {
    val net: BigInteger get() = gross - refunds - proceeds
    val complete: Boolean get() = daily != null
    val active: Boolean get() = item.endKind == null
    val status: String get() = ItemEnd.entries.firstOrNull { it.key == item.endKind }?.status ?: "持有中"
}

internal fun thumbnailRows(rows: List<LifecycleRecord>, limit: Int): List<LifecycleRecord> =
    (rows.asSequence().filter { it.hasPhoto } +
        rows.asSequence().filterNot { it.hasPhoto }.distinctBy { it.item.icon }).take(limit).toList()

internal data class LifecycleSnapshot(val today: Long, val zone: ZoneId, val records: List<LifecycleRecord>) {
    val confirmedActive = records.filter { it.active && it.complete }
    val homeDaily: BigInteger? = confirmedActive.takeIf(List<*>::isNotEmpty)?.fold(BigInteger.ZERO) { sum, record -> sum + requireNotNull(record.daily) }
}

internal class LifecycleEngine(private val today: Long, private val zone: ZoneId) {
    private val minDay = LocalDate.of(1900, 1, 1).toEpochDay()
    private val maxDay = LocalDate.of(2200, 12, 31).toEpochDay()

    fun day(row: TransactionEntity): Long = Instant.ofEpochMilli(row.occurredAtEpochMs).atZone(zone).toLocalDate().toEpochDay()

    fun linkIssue(item: LifecycleItemEntity, link: LifecycleLinkEntity, bill: LifecycleBill?, shares: List<LifecycleLinkEntity>): LifecycleIssue? {
        val row = bill?.transaction ?: return LifecycleIssue.BILL_MISSING
        if (row.isDeleted || row.createdAtEpochMs != link.billCreatedAt) return LifecycleIssue.BILL_MISSING
        val kind = ItemCost.entries.firstOrNull { it.key == link.kind } ?: return LifecycleIssue.BILL_TYPE
        if (row.type != kind.type || row.currencyCode != "CNY") return LifecycleIssue.BILL_TYPE
        if (kind == ItemCost.SALE && ImportedRefunds.hasRefundMarker(row)) return LifecycleIssue.REFUND_AS_SALE
        if (link.amountMinor <= 0L || shares.asSequence().filter { it.billCreatedAt == row.createdAtEpochMs }
                .fold(BigInteger.ZERO) { sum, share -> sum + share.amountMinor.toBigInteger() } > row.amountMinor.toBigInteger()) return LifecycleIssue.AMOUNT
        val billDay = day(row)
        if (billDay !in minDay..minOf(today, maxDay)) return LifecycleIssue.INVALID_DATE
        val end = item.endDay
        return when {
            kind == ItemCost.SALE && item.endKind != ItemEnd.SALE.key -> LifecycleIssue.SALE_STATUS
            kind != ItemCost.PURCHASE && billDay < item.acquiredDay -> LifecycleIssue.BEFORE_START
            end != null && (kind == ItemCost.SALE || kind == ItemCost.DISPOSAL) && billDay < end -> LifecycleIssue.BEFORE_END
            end != null && kind != ItemCost.SALE && kind != ItemCost.DISPOSAL && billDay > end -> LifecycleIssue.AFTER_END
            else -> null
        }
    }

    fun project(items: List<LifecycleItemEntity>, links: List<LifecycleLinkEntity>, bills: List<LifecycleBill>,
        credits: List<Pair<TransactionEntity, TransactionEntity>>, photoIds: Set<String>): LifecycleSnapshot {
        val byItem = items.associateBy { it.id }
        val byBill = bills.associateBy { it.transaction.id }
        val grouped = links.groupBy { it.billId }
        val bound = links.mapNotNull { link ->
            val item = byItem[link.itemId] ?: return@mapNotNull null
            val source = byBill[link.billId]
            LifecycleLink(link, source, linkIssue(item, link, source, grouped.getValue(link.billId)))
        }
        val byCredit = credits.groupBy({ it.second.id }, { it.first })
        val allocations = mutableMapOf<String, MutableList<LifecycleEvent>>()
        val excess = mutableSetOf<Long>()
        for ((billId, rows) in bound.filter { it.issue == null }.groupBy { it.source.billId }) {
            val bill = requireNotNull(byBill[billId]?.transaction)
            if (bill.type != TransactionType.EXPENSE) continue
            val refunds = byCredit[billId].orEmpty().sortedWith(compareBy({ day(it) }, { it.id }))
            if (refunds.isEmpty()) continue
            val shares = rows.map(LifecycleLink::source).sortedBy(LifecycleLinkEntity::id)
            val remaining = shares.map(LifecycleLinkEntity::amountMinor).toMutableList()
            remaining += bill.amountMinor - remaining.sum()
            for (refund in refunds) {
                val capacity = remaining.sum()
                if (refund.amountMinor > capacity) excess += billId
                if (capacity == 0L) continue
                val applied = minOf(refund.amountMinor, capacity)
                for ((slot, amount) in distributeRefund(applied, remaining).withIndex()) {
                    remaining[slot] -= amount
                    if (amount == 0L || slot == shares.size) continue
                    val link = shares[slot]
                    val label = byBill[billId]?.title.orEmpty()
                    allocations.getOrPut(link.id, ::mutableListOf) += LifecycleEvent("refund-${link.id}-${refund.id}", day(refund),
                        "退款", "原账单 $label", -amount, order = 3)
                }
            }
        }
        val attached = bound.groupBy { it.source.itemId }
        return LifecycleSnapshot(today, zone, items.map { item ->
            val rows = attached[item.id].orEmpty()
            val issues = rows.mapNotNull { it.issue }.toMutableList()
            val end = item.endDay ?: today
            val days = if (item.acquiredDay in minDay..maxDay && end in item.acquiredDay..minOf(today, maxDay)) end - item.acquiredDay + 1 else null
            if (days == null) issues += LifecycleIssue.DATE
            val events = mutableListOf(LifecycleEvent("start", item.acquiredDay, "开始持有", if (item.zeroCost) "零成本取得" else "", order = 0))
            item.endDay?.let { events += LifecycleEvent("end", it, "结束持有 · ${ItemEnd.entries.firstOrNull { kind -> kind.key == item.endKind }?.label.orEmpty()}", order = 2) }
            var gross = BigInteger.ZERO
            var refunds = BigInteger.ZERO
            var proceeds = BigInteger.ZERO
            var purchased = item.zeroCost
            // Linked bills take precedence. Unlinking restores the original valuation.
            if (!item.zeroCost && item.importCostMinor != null && rows.none { it.source.kind == ItemCost.PURCHASE.key }) {
                gross = item.importCostMinor.toBigInteger()
                purchased = true
                events += LifecycleEvent("import-purchase", item.acquiredDay, "导入购价", "仅计物品成本", item.importCostMinor)
            }
            if (item.endKind == ItemEnd.SALE.key && !item.noProceeds && item.importSaleMinor != null &&
                rows.none { it.source.kind == ItemCost.SALE.key }) {
                proceeds = item.importSaleMinor.toBigInteger()
                events += LifecycleEvent("import-sale", end, "导入售价", "仅计物品回收", -item.importSaleMinor)
            }
            for (row in rows.filter { it.issue == null }) {
                val bill = requireNotNull(row.bill)
                val link = row.source
                val kind = ItemCost.entries.first { it.key == link.kind }
                val amount = link.amountMinor
                val sale = kind == ItemCost.SALE
                val note = listOfNotNull(bill.title, "部分金额".takeIf { amount < bill.transaction.amountMinor },
                    "不计入账本收支".takeUnless { bill.transaction.includeInTotals }).joinToString(" · ")
                events += LifecycleEvent(link.id, day(bill.transaction), kind.label, note, if (sale) -amount else amount)
                if (sale) proceeds += amount.toBigInteger() else gross += amount.toBigInteger()
                purchased = purchased || kind == ItemCost.PURCHASE
                val returned = allocations[link.id].orEmpty()
                events += returned
                refunds -= returned.fold(BigInteger.ZERO) { sum, event -> sum + requireNotNull(event.amount).toBigInteger() }
                if (link.billId in excess) issues += LifecycleIssue.REFUND_CAP
            }
            if (!purchased) issues += LifecycleIssue.PURCHASE_MISSING
            if (item.endKind == ItemEnd.SALE.key && proceeds == BigInteger.ZERO && !item.noProceeds) issues += LifecycleIssue.SALE_MISSING
            val daily = days?.takeIf { issues.all { it == LifecycleIssue.REFUND_CAP } }?.let { roundedDaily(gross - refunds - proceeds, it) }
            LifecycleRecord(item, gross, refunds, proceeds, days, daily, issues.distinct(),
                events.sortedWith(compareBy<LifecycleEvent> { it.day }.thenBy { it.order }.thenBy { it.key }), rows, item.id in photoIds)
        })
    }
}

internal fun roundedDaily(amount: BigInteger, days: Long): BigInteger {
    val divisor = days.toBigInteger()
    val rounded = (amount.abs() + divisor / 2.toBigInteger()) / divisor
    return if (amount.signum() < 0) rounded.negate() else rounded
}

/** Input is ordered by link ID, then the unallocated share. Remaining capacities sum to the source balance. */
internal fun distributeRefund(amount: Long, capacities: List<Long>): List<Long> {
    val divisor = capacities.sum().toBigInteger()
    if (amount == 0L || divisor.signum() == 0) return capacities.map { 0L }
    val parts = capacities.map { (amount.toBigInteger() * it.toBigInteger()).divideAndRemainder(divisor) }
    val allocated = parts.map { it[0].toLong() }.toMutableList()
    val remainder = amount - allocated.sum()
    for (index in parts.indices.sortedWith(compareByDescending<Int> { parts[it][1] }.thenBy { it }).take(remainder.toInt())) {
        allocated[index]++
    }
    return allocated
}
