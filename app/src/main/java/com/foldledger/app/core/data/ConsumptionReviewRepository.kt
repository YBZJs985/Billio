package com.foldledger.app.core.data

import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.ConsumptionReview
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionType
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

internal enum class ReviewMood(val label: String) {
    SATISFIED("满意"), NEUTRAL("一般"), RECONSIDER("想重新考虑")
}

internal data class ReviewBill(val bill: TransactionEntity, val review: ConsumptionReview?)
internal data class ReviewedExpense(val bill: TransactionEntity, val review: ConsumptionReview, val net: Long,
    val category: String, val month: YearMonth)
internal data class ReviewPeriod(val billCount: Int, val reviews: List<ReviewedExpense>) {
    val reconsidered = reviews.filter { it.review.mood == ReviewMood.RECONSIDER.name }
    val reconsideredMinor get() = reconsidered.sumMinorOf { it.net }
}

internal class ConsumptionReviewRepository(private val db: FoldLedgerDatabase) {
    private val dao = db.reviewDao()
    private val transactions = db.transactionDao()
    private val refunds = RefundRepository(db)

    fun observePeriod(start: LocalDate, end: LocalDate, zone: ZoneId) = db.invalidationTracker.createFlow(
        "consumption_reviews", "transactions", "categories", "refund_links", "claims", "claim_prefs"
    ).map { within(start, end, zone) }.distinctUntilChanged().flowOn(Dispatchers.IO)

    suspend fun within(start: LocalDate, end: LocalDate, zone: ZoneId) = db.withTransaction {
        val from = start.atStartOfDay(zone).toInstant().toEpochMilli()
        val until = end.atStartOfDay(zone).toInstant().toEpochMilli()
        val source = dao.inPeriod(from, until)
        val rows = source.map { it.billId }.chunked(350).flatMap { transactions.getByIds(it) }.associateBy { it.id }
        val categories = db.categoryDao().getAllOnce().associateBy { it.id }
        val net = refunds.read()
        val records = source.mapNotNull { review ->
            val bill = rows[review.billId] ?: return@mapNotNull null
            val whenOccurred = Instant.ofEpochMilli(bill.occurredAtEpochMs).atZone(zone)
            val countedNet = if (bill.includeInTotals) net.netFor(bill) else 0L
            ReviewedExpense(bill, review, countedNet, categories[bill.primaryCategoryId]?.name ?: "未归类", YearMonth.from(whenOccurred))
        }
        ReviewPeriod(dao.eligibleCount(from, until), records)
    }

    fun observeBill(id: Long) = db.invalidationTracker.createFlow("consumption_reviews", "transactions").map {
        db.withTransaction { transactions.getById(id)?.takeIf(::valid)?.let { ReviewBill(it, dao.review(id)) } }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    suspend fun save(id: Long, mood: ReviewMood, reason: String) = db.withTransaction {
        require(transactions.getById(id)?.let(::valid) == true) { "这笔支出暂不可用" }
        require(reason.trim().length <= 200) { "原因最多 200 字" }
        dao.save(ConsumptionReview(id, mood.name, reason.trim(), System.currentTimeMillis()))
    }

    suspend fun remove(id: Long) = dao.remove(id)

    private fun valid(bill: TransactionEntity) =
        bill.type == TransactionType.EXPENSE && !bill.isDeleted && bill.currencyCode == "CNY"
}
