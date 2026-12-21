package com.foldledger.app.core.database.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import androidx.room.Upsert
import com.foldledger.app.core.database.entity.RefundLinkEntity
import com.foldledger.app.core.database.entity.TransactionEntity

data class ReceiptCandidate(@Embedded val credit: TransactionEntity, val markerId: Long?, val originalId: Long?)
data class ReceiptTotals(val entries: Int, val totalHigh: Long, val totalLow: Long)
data class ImportedReceiptAmount(val amountMinor: Long, val metadata: String?)

// A left row with a null original is an explicit marker too. It must suppress import matching.
private const val IMPORTED_MARKER = """
    r.refund_id IS NULL AND t.include_in_totals = 1 AND t.currency_code = 'CNY'
    AND t.extra_metadata_json LIKE '%"refund_of_ref"%'
"""

@Dao
interface RefundDao {
    @Query("SELECT * FROM refund_links ORDER BY refund_id")
    suspend fun links(): List<RefundLinkEntity>

    @Query("SELECT * FROM refund_links WHERE refund_id = :id")
    suspend fun link(id: Long): RefundLinkEntity?

    @Query("SELECT refund_id FROM refund_links WHERE refund_id IN (:ids) AND original_id IS NOT NULL")
    suspend fun linkedCreditIds(ids: List<Long>): List<Long>

    @Query("SELECT refund_id FROM refund_links WHERE request_key = :key")
    suspend fun priorRequest(key: String): Long?

    @Upsert
    suspend fun save(link: RefundLinkEntity)

    @Upsert
    suspend fun restore(links: List<RefundLinkEntity>)

    @Query("DELETE FROM refund_links")
    suspend fun clear()

    @Query("""
        SELECT t.*, r.refund_id AS markerId, r.original_id AS originalId
        FROM transactions t LEFT JOIN refund_links r ON r.refund_id = t.id
        WHERE t.is_deleted = 0 AND t.type = 'INCOME' AND t.occurred_at_epoch_ms < :end
          AND t.occurred_at_epoch_ms <= :cursorTime
          AND (t.occurred_at_epoch_ms < :cursorTime OR t.id < :cursorId)
          AND ((r.refund_id IS NOT NULL AND t.amount_minor > 0) OR ($IMPORTED_MARKER))
        ORDER BY t.occurred_at_epoch_ms DESC, t.id DESC LIMIT :limit
    """)
    suspend fun receiptCandidates(end: Long, cursorTime: Long, cursorId: Long, limit: Int): List<ReceiptCandidate>

    @Query("""
        SELECT COUNT(*) AS entries, COALESCE(SUM(t.amount_minor / 4294967296), 0) AS totalHigh,
            COALESCE(SUM(t.amount_minor % 4294967296), 0) AS totalLow
        FROM refund_links r JOIN transactions t ON t.id = r.refund_id
        WHERE t.is_deleted = 0 AND t.type = 'INCOME' AND t.occurred_at_epoch_ms < :end
          AND t.include_in_totals = 1 AND t.amount_minor > 0
    """)
    suspend fun explicitReceiptTotals(end: Long): ReceiptTotals

    // Strict marker validation remains in Kotlin for devices without SQLite JSON functions.
    @Query("""
        SELECT t.amount_minor AS amountMinor, t.extra_metadata_json AS metadata
        FROM transactions t LEFT JOIN refund_links r ON r.refund_id = t.id
        WHERE t.is_deleted = 0 AND t.type = 'INCOME' AND t.occurred_at_epoch_ms < :end
          AND $IMPORTED_MARKER
    """)
    suspend fun importedReceiptAmounts(end: Long): List<ImportedReceiptAmount>

    @Query("""
        SELECT t.* FROM transactions t LEFT JOIN refund_links r ON r.refund_id = t.id
        WHERE t.is_deleted = 0 AND t.type = 'INCOME' AND t.currency_code = :currency
          AND t.amount_minor > 0 AND t.occurred_at_epoch_ms >= :start AND t.occurred_at_epoch_ms < :end
          AND r.original_id IS NULL AND (r.refund_id IS NULL OR r.created_credit = 0)
          AND NOT EXISTS (SELECT 1 FROM lifecycle_links l WHERE l.bill_id = t.id AND l.bill_created_at = t.created_at_epoch_ms)
          AND (:keyword = '' OR INSTR(t.note, :keyword) > 0 OR INSTR(COALESCE(t.merchant,''), :keyword) > 0)
          AND (t.occurred_at_epoch_ms < :cursorTime OR (t.occurred_at_epoch_ms = :cursorTime AND t.id < :cursorId))
        ORDER BY t.occurred_at_epoch_ms DESC, t.id DESC LIMIT 40
    """)
    suspend fun incoming(currency: String, start: Long, end: Long, keyword: String, cursorTime: Long, cursorId: Long): List<TransactionEntity>
}
