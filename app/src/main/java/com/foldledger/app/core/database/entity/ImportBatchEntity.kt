package com.foldledger.app.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.foldledger.app.core.model.ImportBatchStatus

/**
 * 历史账单导入批次记录表，用于审计、去重追踪及事务回滚标识。
 */
@Entity(
    tableName = "import_batches",
    indices = [
        Index(value = ["created_at_epoch_ms"]),
        Index(value = ["file_sha256"])
    ]
)
data class ImportBatchEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "source_app")
    val sourceApp: String,
    @ColumnInfo(name = "file_name")
    val fileName: String,
    @ColumnInfo(name = "file_sha256")
    val fileSha256: String,
    val status: ImportBatchStatus,
    @ColumnInfo(name = "total_rows")
    val totalRows: Int = 0,
    @ColumnInfo(name = "imported_rows")
    val importedRows: Int = 0,
    @ColumnInfo(name = "skipped_duplicate_rows")
    val skippedDuplicateRows: Int = 0,
    @ColumnInfo(name = "failed_rows")
    val failedRows: Int = 0,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "rolled_back_at_epoch_ms")
    val rolledBackAtEpochMs: Long? = null,
    val notes: String? = null
)
