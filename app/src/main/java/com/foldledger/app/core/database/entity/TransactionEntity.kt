package com.foldledger.app.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType

/**
 * 账单主表。
 * - amountMinor 统一以最小货币单位（分）存储，杜绝浮点精度误差。
 * - primaryCategoryId 采用 RESTRICT 保护，防止误删已有账单的一级分类。
 * - subCategoryId 可为空（二级分类非必填），采用 SET_NULL。
 */
@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["primary_category_id"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["sub_category_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = ImportBatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["import_batch_id"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["is_deleted", "occurred_at_epoch_ms"]),
        Index(value = ["is_deleted", "type", "occurred_at_epoch_ms"]),
        Index(value = ["primary_category_id", "occurred_at_epoch_ms"]),
        Index(value = ["sub_category_id"]),
        Index(value = ["import_batch_id"]),
        Index(value = ["dedup_fingerprint"])
    ]
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val type: TransactionType,
    @ColumnInfo(name = "amount_minor")
    val amountMinor: Long,
    @ColumnInfo(name = "currency_code")
    val currencyCode: String = "CNY",
    @ColumnInfo(name = "occurred_at_epoch_ms")
    val occurredAtEpochMs: Long,
    @ColumnInfo(name = "primary_category_id")
    val primaryCategoryId: Long,
    @ColumnInfo(name = "sub_category_id")
    val subCategoryId: Long? = null,
    val note: String = "",
    val merchant: String? = null,
    val source: TransactionSource = TransactionSource.MANUAL,
    @ColumnInfo(name = "import_batch_id")
    val importBatchId: Long? = null,
    @ColumnInfo(name = "dedup_fingerprint")
    val dedupFingerprint: String? = null,
    @ColumnInfo(name = "external_ref")
    val externalRef: String? = null,
    @ColumnInfo(name = "include_in_totals", defaultValue = "1")
    val includeInTotals: Boolean = true,
    @ColumnInfo(name = "include_in_budget", defaultValue = "1")
    val includeInBudget: Boolean = true,
    @ColumnInfo(name = "extra_metadata_json")
    val extraMetadataJson: String? = null,
    @ColumnInfo(name = "imported_baseline_hash")
    val importedBaselineHash: String? = null,
    @ColumnInfo(name = "is_deleted")
    val isDeleted: Boolean = false,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long,
    @ColumnInfo(name = "custom_icon_type") val customIconType: String? = null,
    @ColumnInfo(name = "custom_icon_value") val customIconValue: String? = null,
    // Also distinguishes an explicit reset (locked null) from a pre-v18 bill.
    @ColumnInfo(name = "icon_locked", defaultValue = "0") val iconLocked: Boolean = false
)
