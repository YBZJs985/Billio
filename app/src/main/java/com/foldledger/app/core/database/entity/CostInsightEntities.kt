package com.foldledger.app.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** 消费必要属性：必要 / 弹性 / 未归类。 */
enum class CostNecessity {
    ESSENTIAL,
    DISCRETIONARY,
    UNCLASSIFIED;

    companion object {
        fun fromWire(raw: String?): CostNecessity = when (raw?.trim()?.uppercase()) {
            "ESSENTIAL" -> ESSENTIAL
            "DISCRETIONARY" -> DISCRETIONARY
            else -> UNCLASSIFIED
        }
    }
}

/** 支出性质：固定周期 / 常规日常 / 一次性大额。 */
enum class CostNature {
    RECURRING,
    REGULAR,
    ONE_OFF;

    companion object {
        fun fromWireOrNull(raw: String?): CostNature? = when (raw?.trim()?.uppercase()) {
            "RECURRING" -> RECURRING
            "REGULAR" -> REGULAR
            "ONE_OFF" -> ONE_OFF
            else -> null
        }
    }
}

/**
 * 分类成本画像表（供 M6.1–M6.3 共享）。
 * 新库不武断锁定任何分类为必要/弹性，默认 UNCLASSIFIED，由用户随时切换持久化。
 */
@Serializable
@Entity(
    tableName = "category_cost_profiles",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class CategoryCostProfileEntity(
    @PrimaryKey
    @ColumnInfo(name = "category_id")
    val categoryId: Long,
    @ColumnInfo(name = "necessity", defaultValue = "'UNCLASSIFIED'")
    val necessity: String = CostNecessity.UNCLASSIFIED.name,
    @ColumnInfo(name = "default_recurring", defaultValue = "0")
    val defaultRecurring: Boolean = false,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long
)

/**
 * 单笔账单成本标签覆写表（优先级高于分类配置与自动大额识别）。
 * includeInLivingCost == null 表示跟随全局「含一次性大额」开关策略。
 */
@Serializable
@Entity(
    tableName = "transaction_cost_tags",
    foreignKeys = [
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transaction_id"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class TransactionCostTagEntity(
    @PrimaryKey
    @ColumnInfo(name = "transaction_id")
    val transactionId: Long,
    @ColumnInfo(name = "necessity_override")
    val necessityOverride: String? = null,
    @ColumnInfo(name = "nature_override")
    val natureOverride: String? = null,
    @ColumnInfo(name = "include_in_living_cost")
    val includeInLivingCost: Boolean? = null,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long
)
