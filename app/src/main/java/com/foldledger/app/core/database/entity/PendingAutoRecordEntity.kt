package com.foldledger.app.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.foldledger.app.core.model.PendingAutoRecordStatus
import com.foldledger.app.core.model.TransactionType

/**
 * 自动记账待确认草稿队列表（M5 启用）。
 * 无障碍服务仅负责识别并写入待确认队列，经用户确认后再事务化转正写入 transactions。
 */
@Entity(
    tableName = "pending_auto_records",
    foreignKeys = [
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["confirmed_transaction_id"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["status", "detected_at_epoch_ms"]),
        Index(value = ["dedup_key"]),
        Index(value = ["trade_key"], unique = true),
        Index(value = ["session_key"]),
        Index(value = ["confirmed_transaction_id"])
    ]
)
data class PendingAutoRecordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "source_package")
    val sourcePackage: String,
    @ColumnInfo(name = "rule_id")
    val ruleId: String,
    @ColumnInfo(name = "detected_type")
    val detectedType: TransactionType,
    @ColumnInfo(name = "amount_minor")
    val amountMinor: Long,
    val merchant: String? = null,
    @ColumnInfo(name = "display_name")
    val displayName: String? = null,
    @ColumnInfo(name = "suggested_primary_category_id")
    val suggestedPrimaryCategoryId: Long? = null,
    @ColumnInfo(name = "suggested_sub_category_id")
    val suggestedSubCategoryId: Long? = null,
    @ColumnInfo(name = "suggested_note")
    val suggestedNote: String = "",
    @ColumnInfo(name = "dedup_key")
    val dedupKey: String,
    @ColumnInfo(name = "trade_key")
    val tradeKey: String? = null,
    @ColumnInfo(name = "session_key")
    val sessionKey: String? = null,
    @ColumnInfo(name = "account_key")
    val accountKey: String? = null,
    @ColumnInfo(name = "via_package")
    val viaPackage: String? = null,
    @ColumnInfo(name = "original_minor")
    val originalMinor: Long? = null,
    @ColumnInfo(name = "possible_id")
    val possibleId: Long? = null,
    @ColumnInfo(name = "possible_count")
    val possibleCount: Long? = null,
    @ColumnInfo(name = "linked_id")
    val linkedId: Long? = null,
    val status: PendingAutoRecordStatus = PendingAutoRecordStatus.PENDING,
    @ColumnInfo(name = "confirmed_transaction_id")
    val confirmedTransactionId: Long? = null,
    @ColumnInfo(name = "detected_at_epoch_ms")
    val detectedAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long,
    @ColumnInfo(name = "payment_channel") val paymentChannel: String? = null
)
