package com.foldledger.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.foldledger.app.core.database.entity.ImportBatchEntity
import com.foldledger.app.core.model.ImportBatchStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface ImportBatchDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(batch: ImportBatchEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(batches: List<ImportBatchEntity>): List<Long>

    @Query("DELETE FROM import_batches")
    suspend fun deleteAll()

    @Query("SELECT * FROM import_batches WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ImportBatchEntity?

    @Query("SELECT * FROM import_batches ORDER BY created_at_epoch_ms DESC, id DESC")
    fun observeAll(): Flow<List<ImportBatchEntity>>

    @Query("SELECT * FROM import_batches ORDER BY created_at_epoch_ms DESC, id DESC")
    suspend fun getAllOnce(): List<ImportBatchEntity>

    @Query("SELECT * FROM import_batches WHERE file_sha256 = :sha256 AND status = 'COMMITTED'")
    suspend fun findCommittedByFileSha256(sha256: String): List<ImportBatchEntity>

    @Query(
        """
        UPDATE import_batches
        SET status = :status,
            imported_rows = :importedRows,
            skipped_duplicate_rows = :skippedDuplicateRows,
            failed_rows = :failedRows
        WHERE id = :id
        """
    )
    suspend fun updateSummary(
        id: Long,
        status: ImportBatchStatus,
        importedRows: Int,
        skippedDuplicateRows: Int,
        failedRows: Int
    )

    @Query(
        """
        UPDATE import_batches
        SET status = 'ROLLED_BACK',
            rolled_back_at_epoch_ms = :rolledBackAtEpochMs,
            notes = :notes
        WHERE id = :id
        """
    )
    suspend fun markRolledBack(
        id: Long,
        rolledBackAtEpochMs: Long,
        notes: String?
    )
}
