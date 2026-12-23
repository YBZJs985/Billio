package com.foldledger.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.model.PendingAutoRecordStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingAutoRecordDao {
    @Query("SELECT COUNT(*) FROM pending_auto_records WHERE status='PENDING'")
    suspend fun pendingCount(): Int


    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(record: PendingAutoRecordEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(records: List<PendingAutoRecordEntity>): List<Long>

    @Query("SELECT * FROM pending_auto_records ORDER BY id ASC")
    suspend fun getAllOnce(): List<PendingAutoRecordEntity>

    @Query("SELECT * FROM pending_auto_records WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PendingAutoRecordEntity?

    @Query("SELECT * FROM pending_auto_records WHERE id = :id")
    fun observeRow(id: Long): Flow<PendingAutoRecordEntity?>

    @Query("SELECT EXISTS(SELECT 1 FROM pending_auto_records WHERE dedup_key = :key)")
    suspend fun containsKey(key: String): Boolean

    @Query("""
        SELECT pending_auto_records.* FROM pending_auto_records
        INNER JOIN transactions ON transactions.id = confirmed_transaction_id
        WHERE source_package = :source AND pending_auto_records.merchant IS NOT NULL AND status = 'CONFIRMED'
          AND transactions.is_deleted = 0
        ORDER BY pending_auto_records.updated_at_epoch_ms DESC, pending_auto_records.id DESC LIMIT 300
    """)
    suspend fun recentMerchantHistory(source: String): List<PendingAutoRecordEntity>

    @Query("""
        UPDATE pending_auto_records SET display_name = '', suggested_note = :note,
            suggested_primary_category_id = :primaryId, suggested_sub_category_id = :subId,
            amount_minor = COALESCE(:amountMinor, amount_minor)
        WHERE id = :id AND status = 'PENDING'
    """)
    suspend fun saveDraft(id: Long, note: String, primaryId: Long?, subId: Long?, amountMinor: Long?)

    @Query("SELECT EXISTS(SELECT 1 FROM pending_auto_records WHERE linked_id = :id AND rule_id = :rule)")
    suspend fun alreadyLinked(id: Long, rule: String): Boolean

    @androidx.room.Update
    suspend fun updateEvidence(record: PendingAutoRecordEntity)

    @Query("SELECT * FROM pending_auto_records WHERE trade_key = :key LIMIT 1")
    suspend fun byTrade(key: String): PendingAutoRecordEntity?

    @Query("SELECT * FROM pending_auto_records WHERE session_key = :key")
    suspend fun bySession(key: String): List<PendingAutoRecordEntity>

    @Query("""SELECT * FROM pending_auto_records
        WHERE status IN ('PENDING','CONFIRMED','DISMISSED')
        AND detected_at_epoch_ms BETWEEN :start AND :end
        ORDER BY detected_at_epoch_ms DESC, id DESC""")
    suspend fun candidates(start: Long, end: Long): List<PendingAutoRecordEntity>

    @Query("SELECT * FROM pending_auto_records WHERE status='PENDING' AND amount_minor > 0")
    suspend fun pendingWithAmount(): List<PendingAutoRecordEntity>

    @Query("DELETE FROM pending_auto_records")
    suspend fun deleteAll()

    @Query(
        """
        SELECT * FROM pending_auto_records
        WHERE status = :status
        ORDER BY id ASC
        """
    )
    fun observeByStatus(status: PendingAutoRecordStatus): Flow<List<PendingAutoRecordEntity>>

    @Query(
        """
        SELECT COUNT(*) FROM pending_auto_records
        WHERE dedup_key = :dedupKey AND detected_at_epoch_ms >= :sinceEpochMs
        """
    )
    suspend fun countRecentByDedupKey(dedupKey: String, sinceEpochMs: Long): Int

    @Query(
        """
        UPDATE pending_auto_records
        SET status = :status,
            confirmed_transaction_id = :transactionId,
            updated_at_epoch_ms = :updatedAtEpochMs
        WHERE id = :id
        """
    )
    suspend fun markResolved(
        id: Long,
        status: PendingAutoRecordStatus,
        transactionId: Long?,
        updatedAtEpochMs: Long
    )
}
