package com.foldledger.app.core.data

import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.dao.ReceiptCandidate
import com.foldledger.app.core.database.dao.joinMinorParts
import com.foldledger.app.core.model.ReportRange
import com.foldledger.app.core.model.TransactionType
import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

private const val RECEIPT_PAGE_SIZE = 40

internal data class InsightOverviewData(
    val today: LocalDate,
    val monthlyNet: List<Long>,
    val workMinutes: BigInteger?,
    val dailyWorkMinutes: Int?,
    val monthlyRefunds: Long,
    val refundCount: Int
) {
    val yearNet = monthlyNet.sumMinorOf { it }
}

internal data class RefundReceipt(
    val creditId: Long,
    val originalId: Long?,
    val title: String,
    val day: LocalDate,
    val amount: Long,
    val counted: Boolean
)

internal data class RefundPage(
    val rows: List<RefundReceipt>,
    val total: Long,
    val count: Int,
    val next: Pair<Long, Long>?
)

/** The annual cover only needs monthly buckets. No annual detail reports, attachments or raw bill list. */
internal class InsightOverviewRepository(private val db: FoldLedgerDatabase) {
    private val refunds = RefundRepository(db)

    fun observe(today: LocalDate, zone: ZoneId) = db.invalidationTracker.createFlow(
        "transactions", "refund_links", "claims", "claim_prefs", "consumption_time_profile"
    ).map {
        val through = today.plusDays(1)
        fun epoch(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val year = ReportRange.year(today.year).copy(end = through)
        val month = ReportRange.month(YearMonth.from(today))
        // Consumption time covers the full selected month, annual figures end on the current day.
        val ranges = (year.bins() + (month.start to month.end)).map { (a, b) -> epoch(a) to epoch(b) }
        db.withTransaction {
            val projection = refunds.read()
            val overrides = projection.overrides(ranges.first().first, ranges.last().second)
            val rows = db.transactionDao().readStatsBuckets(statsBucketQuery(ranges, countedOnly = true, refundOverrides = overrides))
                .filter { it.type == TransactionType.EXPENSE }.groupBy { it.bucket }
            fun total(bucket: Int) = rows[bucket].orEmpty().sumMinorOf { it.toTotal().totalMinor }
            val profile = db.consumptionTimeDao().profile()?.takeIf { it.isValid() }
            val current = total(ranges.size)
            val receipts = projection.markedIncome.filter {
                it.includeInTotals && it.occurredAtEpochMs in ranges.last().first until ranges.last().second
            }
            InsightOverviewData(today, (1 until ranges.size).map(::total),
                profile?.takeIf { current > 0 }?.minutesFor(current), profile?.dailyMinutes,
                receipts.sumMinorOf { it.amountMinor }, receipts.size)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    /** Keep unlinked credits visible. They are cash receipts even if the source was removed. */
    fun receipts(zone: ZoneId, before: Pair<Long, Long>?) = db.invalidationTracker.createFlow(
        "transactions", "refund_links", "claims", "claim_prefs"
    ).map {
        db.withTransaction { readReceipts(zone, before, System.currentTimeMillis() + 1L) }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    private suspend fun readReceipts(zone: ZoneId, before: Pair<Long, Long>?, end: Long): RefundPage {
        val dao = db.refundDao()
        val limit = RECEIPT_PAGE_SIZE + 1
        val page = ArrayList<ReceiptCandidate>(limit)
        var cursor = before
        // The SQL marker prefilter can match malformed or blank JSON. Continue past those
        // rows until a real next receipt is found, always advancing by the last scanned key.
        while (page.size < limit) {
            val batch = dao.receiptCandidates(end, cursor?.first ?: Long.MAX_VALUE, cursor?.second ?: Long.MAX_VALUE, limit)
            for (candidate in batch) {
                if (candidate.markerId != null || ImportedRefunds.hasRefundMarker(candidate.credit)) page.add(candidate)
                if (page.size == limit) break
            }
            if (batch.size < limit) break
            cursor = batch.last().credit.let { it.occurredAtEpochMs to it.id }
        }
        val visible = page.take(RECEIPT_PAGE_SIZE)
        val sources = refunds.receiptSources(visible)
        val receipts = visible.map { (row) ->
            val original = sources[row.id]
            val label = listOf(original?.note, original?.merchant, row.note, row.merchant)
                .firstOrNull { !it.isNullOrBlank() } ?: "退款到账"
            RefundReceipt(row.id, original?.id, label,
                Instant.ofEpochMilli(row.occurredAtEpochMs).atZone(zone).toLocalDate(), row.amountMinor, row.includeInTotals)
        }
        val manual = dao.explicitReceiptTotals(end)
        val imported = dao.importedReceiptAmounts(end).filter { ImportedRefunds.hasRefundMarkerJson(it.metadata) }
        val total = listOf(joinMinorParts(manual.totalHigh, manual.totalLow), imported.sumMinorOf { it.amountMinor })
            .sumMinorOf { it }
        val next = if (page.size > RECEIPT_PAGE_SIZE) visible.last().credit.let { it.occurredAtEpochMs to it.id } else null
        return RefundPage(receipts, total, manual.entries + imported.size, next)
    }
}
