package com.foldledger.app.core.database.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.RawQuery
import androidx.room.RoomRawQuery
import androidx.room.Query
import androidx.room.Update
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.Flow

data class TypeTotalProjection(
    val type: TransactionType,
    @ColumnInfo(name = "total_minor") val totalMinor: Long,
    @ColumnInfo(name = "tx_count") val txCount: Int
)

data class PrimaryCategoryTotalProjection(
    @ColumnInfo(name = "primary_category_id") val primaryCategoryId: Long,
    @ColumnInfo(name = "total_minor") val totalMinor: Long,
    @ColumnInfo(name = "tx_count") val txCount: Int
)

data class SubCategoryTotalProjection(
    @ColumnInfo(name = "sub_category_id") val subCategoryId: Long?,
    @ColumnInfo(name = "total_minor") val totalMinor: Long,
    @ColumnInfo(name = "tx_count") val txCount: Int
)

data class CategoryTxCountProjection(
    @ColumnInfo(name = "category_id") val categoryId: Long,
    @ColumnInfo(name = "tx_count") val txCount: Int
)

data class DedupTxProjection(
    val type: TransactionType,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    @ColumnInfo(name = "occurred_at_epoch_ms") val occurredAtEpochMs: Long,
    val note: String,
    @ColumnInfo(name = "dedup_fingerprint") val dedupFingerprint: String?,
    @ColumnInfo(name = "external_ref") val externalRef: String?,
    @ColumnInfo(name = "source_app") val sourceApp: String? = null
)

data class HabitGroup(val groupId: Int, val entries: Int, val totalHigh: Long, val totalLow: Long) {
    val amount: Long get() = joinMinorParts(totalHigh, totalLow)
}

internal fun joinMinorParts(high: Long, low: Long): Long = try {
    Math.addExact(Math.multiplyExact(high, 4_294_967_296L), low)
} catch (_: ArithmeticException) {
    if (high < 0) Long.MIN_VALUE else Long.MAX_VALUE
}

data class StatsBucketTotal(
    val bucket: Int,
    val type: TransactionType,
    @ColumnInfo(name = "primary_category_id") val primaryCategoryId: Long,
    @ColumnInfo(name = "sub_category_id") val subCategoryId: Long?,
    @ColumnInfo(name = "total_minor") val totalMinor: Long,
    @ColumnInfo(name = "tx_count") val txCount: Int,
    @ColumnInfo(name = "sample_count") val sampleCount: Int = txCount
)

data class StatsBucketProjection(
    val bucket: Int,
    val type: TransactionType,
    @ColumnInfo(name = "primary_category_id") val primaryCategoryId: Long,
    @ColumnInfo(name = "sub_category_id") val subCategoryId: Long?,
    @ColumnInfo(name = "total_high") val totalHigh: Long,
    @ColumnInfo(name = "total_low") val totalLow: Long,
    @ColumnInfo(name = "tx_count") val txCount: Int,
    @ColumnInfo(name = "sample_count") val sampleCount: Int = txCount
) {
    fun toTotal() = StatsBucketTotal(bucket, type, primaryCategoryId, subCategoryId,
        try {
            Math.addExact(Math.multiplyExact(totalHigh, 4_294_967_296L), totalLow)
        } catch (_: ArithmeticException) {
            // Historical imports may contain integer-cent values whose combined total exceeds Long.
            if (totalHigh < 0) Long.MIN_VALUE else Long.MAX_VALUE
        }, txCount, sampleCount)
}

@Dao
interface TransactionDao {
    @Query("SELECT DISTINCT date(occurred_at_epoch_ms / 1000.0, 'unixepoch', 'localtime') FROM transactions WHERE is_deleted = 0 AND occurred_at_epoch_ms BETWEEN -2208988800000 AND 253402214399999")
    fun observeBookingDates(): Flow<List<String>>


    @RawQuery(observedEntities = [TransactionEntity::class])
    fun observeStatsBuckets(query: RoomRawQuery): Flow<List<StatsBucketProjection>>

    @RawQuery
    suspend fun readStatsBuckets(query: RoomRawQuery): List<StatsBucketProjection>

    @RawQuery
    suspend fun readHabitGroups(query: RoomRawQuery): List<HabitGroup>

    @RawQuery
    suspend fun readRows(query: RoomRawQuery): List<TransactionEntity>

    @Query("""
        SELECT * FROM transactions
        WHERE is_deleted = 0 AND include_in_totals = 1 AND type = 'EXPENSE'
          AND occurred_at_epoch_ms >= :start AND occurred_at_epoch_ms < :end
        ORDER BY amount_minor DESC, occurred_at_epoch_ms DESC, id DESC
        LIMIT 5
    """)
    suspend fun readLargestExpenses(start: Long, end: Long): List<TransactionEntity>

    @Query("""
        SELECT * FROM transactions
        WHERE is_deleted = 0 AND occurred_at_epoch_ms >= :start AND occurred_at_epoch_ms < :end
        ORDER BY occurred_at_epoch_ms DESC, id DESC
    """)
    suspend fun readMonthRows(start: Long, end: Long): List<TransactionEntity>


    @Query("""
        SELECT * FROM transactions
        WHERE is_deleted = 0 AND occurred_at_epoch_ms >= :start AND occurred_at_epoch_ms < :end
          AND include_in_totals = 1 AND (:type IS NULL OR type = :type)
          AND (:primaryId IS NULL OR primary_category_id = :primaryId)
          AND (:subId IS NULL OR sub_category_id = :subId)
          AND (:directOnly = 0 OR sub_category_id IS NULL)
          AND (:beforeMs IS NULL OR occurred_at_epoch_ms < :beforeMs
               OR (occurred_at_epoch_ms = :beforeMs AND id < :beforeId))
        ORDER BY occurred_at_epoch_ms DESC, id DESC
        LIMIT :limit
    """)
    fun observeStatsDetails(
        start: Long, end: Long, type: TransactionType?, primaryId: Long?, subId: Long?,
        limit: Int, beforeMs: Long?, beforeId: Long?, directOnly: Boolean
    ): Flow<List<TransactionEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(transaction: TransactionEntity): Long

    @Query("SELECT EXISTS(SELECT 1 FROM transactions WHERE dedup_fingerprint = :key AND source = 'AUTO_ACCESSIBILITY')")
    suspend fun hasAutomaticPayment(key: String): Boolean

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(transactions: List<TransactionEntity>): List<Long>

    @Update
    suspend fun update(transaction: TransactionEntity)

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TransactionEntity?

    @Query(
        """
        SELECT * FROM transactions
        WHERE is_deleted = 0
        ORDER BY occurred_at_epoch_ms DESC, id DESC
        LIMIT :limit
        """
    )
    fun observeRecent(limit: Int = 50): Flow<List<TransactionEntity>>

    @Query(
        """
        SELECT * FROM transactions
        WHERE is_deleted = 0
          AND occurred_at_epoch_ms >= :startEpochMs
          AND occurred_at_epoch_ms < :endEpochMs
        ORDER BY occurred_at_epoch_ms DESC, id DESC
        """
    )
    fun observeByDateRange(startEpochMs: Long, endEpochMs: Long): Flow<List<TransactionEntity>>

    @Query(
        """
        SELECT DISTINCT t.* FROM transactions t
        LEFT JOIN categories p ON p.id = t.primary_category_id
        LEFT JOIN categories s ON s.id = t.sub_category_id
        WHERE t.is_deleted = 0
          AND (
            INSTR(LOWER(t.note), LOWER(:keyword)) > 0
            OR INSTR(LOWER(COALESCE(t.merchant, '')), LOWER(:keyword)) > 0
            OR INSTR(LOWER(COALESCE(p.name, '')), LOWER(:keyword)) > 0
            OR INSTR(LOWER(COALESCE(s.name, '')), LOWER(:keyword)) > 0
          )
        ORDER BY t.occurred_at_epoch_ms DESC, t.id DESC
        LIMIT :limit
        """
    )
    fun observeSearch(keyword: String, limit: Int = 100): Flow<List<TransactionEntity>>

    @Query("SELECT COUNT(*) FROM transactions WHERE is_deleted = 0")
    fun observeActiveCount(): Flow<Int>

    @Query("""
        SELECT COUNT(*) FROM transactions WHERE is_deleted = 0 AND include_in_totals = 1
        AND occurred_at_epoch_ms >= :start AND occurred_at_epoch_ms < :end
    """)
    suspend fun countCountedBetween(start: Long, end: Long): Int

    @Query(
        """
        UPDATE transactions
        SET is_deleted = 1,
            updated_at_epoch_ms = :updatedAtEpochMs
        WHERE id = :id AND is_deleted = 0
        """
    )
    suspend fun softDelete(id: Long, updatedAtEpochMs: Long): Int

    @Query(
        """
        UPDATE transactions
        SET is_deleted = 0,
            updated_at_epoch_ms = :updatedAtEpochMs
        WHERE id = :id AND is_deleted = 1
        """
    )
    suspend fun restoreDeleted(id: Long, updatedAtEpochMs: Long): Int

    @Query(
        """
        UPDATE transactions
        SET primary_category_id = :targetPrimaryId,
            updated_at_epoch_ms = :updatedAtEpochMs
        WHERE primary_category_id = :sourcePrimaryId
        """
    )
    suspend fun migratePrimaryCategoryPreservingSub(
        sourcePrimaryId: Long,
        targetPrimaryId: Long,
        updatedAtEpochMs: Long
    ): Int

    @Query(
        """
        UPDATE transactions
        SET primary_category_id = :targetPrimaryId,
            sub_category_id = :targetSubId,
            updated_at_epoch_ms = :updatedAtEpochMs
        WHERE primary_category_id = :sourcePrimaryId
        """
    )
    suspend fun reassignPrimaryCategory(
        sourcePrimaryId: Long,
        targetPrimaryId: Long,
        targetSubId: Long?,
        updatedAtEpochMs: Long
    ): Int

    @Query(
        """
        UPDATE transactions
        SET sub_category_id = :targetSubId,
            updated_at_epoch_ms = :updatedAtEpochMs
        WHERE sub_category_id = :sourceSubId
        """
    )
    suspend fun reassignSubCategory(
        sourceSubId: Long,
        targetSubId: Long?,
        updatedAtEpochMs: Long
    ): Int

    @Query(
        """
        UPDATE transactions
        SET primary_category_id = :targetPrimaryId,
            sub_category_id = :targetSubId,
            updated_at_epoch_ms = :updatedAtEpochMs
        WHERE sub_category_id = :sourceSubId
        """
    )
    suspend fun reassignSubCategoryWithPrimary(
        sourceSubId: Long,
        targetPrimaryId: Long,
        targetSubId: Long?,
        updatedAtEpochMs: Long
    ): Int

    @Query(
        """
        UPDATE transactions
        SET primary_category_id = :targetPrimaryId,
            updated_at_epoch_ms = :updatedAtEpochMs
        WHERE sub_category_id = :subCategoryId
        """
    )
    suspend fun updatePrimaryCategoryForSubCategory(
        subCategoryId: Long,
        targetPrimaryId: Long,
        updatedAtEpochMs: Long
    ): Int

    @Query(
        """
        SELECT primary_category_id AS category_id, COUNT(*) AS tx_count
        FROM transactions
        WHERE is_deleted = 0
        GROUP BY primary_category_id
        """
    )
    suspend fun countActiveTransactionsByPrimary(): List<CategoryTxCountProjection>

    @Query(
        """
        SELECT sub_category_id AS category_id, COUNT(*) AS tx_count
        FROM transactions
        WHERE is_deleted = 0 AND sub_category_id IS NOT NULL
        GROUP BY sub_category_id
        """
    )
    suspend fun countActiveTransactionsBySub(): List<CategoryTxCountProjection>

    @Query(
        """
        SELECT COUNT(*) FROM transactions
        WHERE is_deleted = 0
          AND (primary_category_id = :categoryId OR sub_category_id = :categoryId)
        """
    )
    suspend fun countActiveReferencesToCategory(categoryId: Long): Int

    @Query("SELECT COUNT(*) FROM transactions WHERE primary_category_id = :categoryId OR sub_category_id = :categoryId")
    suspend fun countReferencesToCategory(categoryId: Long): Int

    @Query(
        """
        SELECT type,
               COALESCE(SUM(amount_minor), 0) AS total_minor,
               COUNT(*) AS tx_count
        FROM transactions
        WHERE is_deleted = 0
          AND occurred_at_epoch_ms >= :startEpochMs
          AND occurred_at_epoch_ms < :endEpochMs
        GROUP BY type
        """
    )
    fun observeTypeTotalsByDateRange(startEpochMs: Long, endEpochMs: Long): Flow<List<TypeTotalProjection>>

    @Query(
        """
        SELECT primary_category_id,
               COALESCE(SUM(amount_minor), 0) AS total_minor,
               COUNT(*) AS tx_count
        FROM transactions
        WHERE is_deleted = 0
          AND type = :type
          AND occurred_at_epoch_ms >= :startEpochMs
          AND occurred_at_epoch_ms < :endEpochMs
        GROUP BY primary_category_id
        ORDER BY total_minor DESC, primary_category_id ASC
        """
    )
    fun observePrimaryCategoryTotals(
        type: TransactionType,
        startEpochMs: Long,
        endEpochMs: Long
    ): Flow<List<PrimaryCategoryTotalProjection>>

    @Query(
        """
        SELECT sub_category_id,
               COALESCE(SUM(amount_minor), 0) AS total_minor,
               COUNT(*) AS tx_count
        FROM transactions
        WHERE is_deleted = 0
          AND type = :type
          AND primary_category_id = :primaryCategoryId
          AND occurred_at_epoch_ms >= :startEpochMs
          AND occurred_at_epoch_ms < :endEpochMs
        GROUP BY sub_category_id
        ORDER BY total_minor DESC
        """
    )
    fun observeSubCategoryTotals(
        type: TransactionType,
        primaryCategoryId: Long,
        startEpochMs: Long,
        endEpochMs: Long
    ): Flow<List<SubCategoryTotalProjection>>

    @Query(
        """
        SELECT * FROM transactions
        WHERE is_deleted = 0
          AND type = :type
          AND primary_category_id = :primaryCategoryId
          AND occurred_at_epoch_ms >= :startEpochMs
          AND occurred_at_epoch_ms < :endEpochMs
        ORDER BY occurred_at_epoch_ms DESC, id DESC
        """
    )
    fun observeByCategoryAndDateRange(
        type: TransactionType,
        primaryCategoryId: Long,
        startEpochMs: Long,
        endEpochMs: Long
    ): Flow<List<TransactionEntity>>

    @Query(
        """
        SELECT DISTINCT t.* FROM transactions t
        LEFT JOIN categories p ON p.id = t.primary_category_id
        LEFT JOIN categories s ON s.id = t.sub_category_id
        WHERE t.is_deleted = 0
          AND (:startEpochMs IS NULL OR t.occurred_at_epoch_ms >= :startEpochMs)
          AND (:endEpochMs IS NULL OR t.occurred_at_epoch_ms < :endEpochMs)
          AND (:type IS NULL OR t.type = :type)
          AND (:primaryCategoryId IS NULL OR t.primary_category_id = :primaryCategoryId)
          AND (:subCategoryId IS NULL OR t.sub_category_id = :subCategoryId)
          AND (:minAmountMinor IS NULL OR t.amount_minor >= :minAmountMinor)
          AND (:maxAmountMinor IS NULL OR t.amount_minor <= :maxAmountMinor)
          AND (
            :keyword IS NULL OR :keyword = '' OR
            INSTR(LOWER(t.note), LOWER(:keyword)) > 0 OR
            INSTR(LOWER(COALESCE(t.merchant, '')), LOWER(:keyword)) > 0 OR
            INSTR(LOWER(COALESCE(p.name, '')), LOWER(:keyword)) > 0 OR
            INSTR(LOWER(COALESCE(s.name, '')), LOWER(:keyword)) > 0
          )
        ORDER BY t.occurred_at_epoch_ms DESC, t.id DESC
        LIMIT :limit
        """
    )
    fun observeFiltered(
        startEpochMs: Long?,
        endEpochMs: Long?,
        type: TransactionType?,
        primaryCategoryId: Long?,
        subCategoryId: Long?,
        minAmountMinor: Long?,
        maxAmountMinor: Long?,
        keyword: String?,
        limit: Int = 500
    ): Flow<List<TransactionEntity>>

    @Query("SELECT id FROM transactions WHERE id IN (:ids) AND is_deleted = 0 ORDER BY id")
    suspend fun activeIds(ids: List<Long>): List<Long>

    @Query("SELECT * FROM transactions WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<TransactionEntity>

    @Query(
        """
        UPDATE transactions
        SET is_deleted = 1,
            updated_at_epoch_ms = :updatedAtEpochMs
        WHERE id IN (:ids) AND is_deleted = 0
        """
    )
    suspend fun softDeleteByIds(ids: List<Long>, updatedAtEpochMs: Long): Int

    @Query(
        """
        UPDATE transactions
        SET is_deleted = 0,
            updated_at_epoch_ms = :updatedAtEpochMs
        WHERE id IN (:ids) AND is_deleted = 1
        """
    )
    suspend fun restoreByIds(ids: List<Long>, updatedAtEpochMs: Long): Int

    @Query(
        """
        UPDATE transactions
        SET primary_category_id = :primaryCategoryId,
            sub_category_id = :subCategoryId,
            updated_at_epoch_ms = :updatedAtEpochMs
        WHERE id IN (:ids) AND is_deleted = 0
        """
    )
    suspend fun batchUpdateCategory(
        ids: List<Long>,
        primaryCategoryId: Long,
        subCategoryId: Long?,
        updatedAtEpochMs: Long
    ): Int

    @Query("SELECT * FROM transactions WHERE is_deleted = 0 ORDER BY occurred_at_epoch_ms DESC, id DESC")
    suspend fun getAllActiveForDedup(): List<TransactionEntity>

    @Query(
        """
        SELECT t.type, t.amount_minor, t.occurred_at_epoch_ms, t.note, t.dedup_fingerprint, t.external_ref, b.source_app
        FROM transactions t LEFT JOIN import_batches b ON b.id = t.import_batch_id
        WHERE t.is_deleted = 0
        """
    )
    suspend fun getAllActiveDedupProjections(): List<DedupTxProjection>

    @Query("SELECT external_ref FROM transactions WHERE is_deleted = 1 AND external_ref IS NOT NULL")
    suspend fun deletedExternalRefs(): List<String>

    @Query("SELECT * FROM transactions ORDER BY id ASC")
    suspend fun getAllIncludingDeleted(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE import_batch_id = :batchId ORDER BY occurred_at_epoch_ms DESC, id DESC")
    suspend fun getByImportBatchId(batchId: Long): List<TransactionEntity>

    @Query(
        """
        SELECT * FROM transactions
        WHERE is_deleted = 0
          AND (:startEpochMs IS NULL OR occurred_at_epoch_ms >= :startEpochMs)
          AND (:endEpochMs IS NULL OR occurred_at_epoch_ms < :endEpochMs)
        ORDER BY occurred_at_epoch_ms DESC, id DESC
        """
    )
    suspend fun getActiveByDateRangeOnce(startEpochMs: Long?, endEpochMs: Long?): List<TransactionEntity>

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()
}
