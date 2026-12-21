package com.foldledger.app.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * 多账本主表。
 * - 默认账本（isDefault = true）承接历史全部未显式指定账本的账单，升级零丢失。
 * - useAllCategories = true 时显示全部活跃分类；false 时按 ledger_book_categories 专属分类过滤。
 */
@Serializable
@Entity(
    tableName = "ledger_books",
    indices = [
        Index(value = ["is_archived", "sort_order"]),
        Index(value = ["is_default"])
    ]
)
data class LedgerBookEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    @ColumnInfo(name = "icon_key")
    val iconKey: String = "home",
    @ColumnInfo(name = "color_token")
    val colorToken: String = "gold",
    @ColumnInfo(name = "use_all_categories")
    val useAllCategories: Boolean = true,
    @ColumnInfo(name = "default_asset_id")
    val defaultAssetId: Long? = null,
    @ColumnInfo(name = "is_default")
    val isDefault: Boolean = false,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int = 0,
    @ColumnInfo(name = "is_archived")
    val isArchived: Boolean = false,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long = 0L,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long = 0L
)

/**
 * 账本与一级分类的多对多专属绑定。
 */
@Serializable
@Entity(
    tableName = "ledger_book_categories",
    primaryKeys = ["ledger_id", "category_id"],
    foreignKeys = [
        ForeignKey(
            entity = LedgerBookEntity::class,
            parentColumns = ["id"],
            childColumns = ["ledger_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["ledger_id"]),
        Index(value = ["category_id"])
    ]
)
data class LedgerBookCategoryEntity(
    @ColumnInfo(name = "ledger_id")
    val ledgerId: Long,
    @ColumnInfo(name = "category_id")
    val categoryId: Long
)

/**
 * 账单归属账本映射表（未映射的存量账单自动归入默认账本）。
 */
@Serializable
@Entity(
    tableName = "transaction_ledgers",
    foreignKeys = [
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transaction_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = LedgerBookEntity::class,
            parentColumns = ["id"],
            childColumns = ["ledger_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["ledger_id"])
    ]
)
data class TransactionLedgerEntity(
    @PrimaryKey
    @ColumnInfo(name = "transaction_id")
    val transactionId: Long,
    @ColumnInfo(name = "ledger_id")
    val ledgerId: Long
)
