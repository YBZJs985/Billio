package com.foldledger.app.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.foldledger.app.core.model.TransactionType
import kotlinx.serialization.Serializable

@Serializable
enum class ScheduleFrequency(val label: String) {
    DAILY("每天"),
    WEEKLY("每周"),
    MONTHLY("每月"),
    YEARLY("每年"),
    CUSTOM_DAYS("每隔 N 天");

    companion object {
        fun fromWire(raw: String): ScheduleFrequency =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MONTHLY
    }
}

@Serializable
enum class ScheduledRunStatus(val label: String) {
    POSTED("已自动入账"),
    PENDING_CONFIRM("待确认"),
    SKIPPED("已跳过");

    companion object {
        fun fromWire(raw: String): ScheduledRunStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: POSTED
    }
}

/**
 * 定时记账规则表（周期固定支出与周期收入均支持，例如房租、工资、定投、生活费）。
 * - 金额以 Long 分存储；时间以 epochDay + 当日分钟数存储。
 */
@Serializable
@Entity(
    tableName = "scheduled_transactions",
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
            entity = LedgerBookEntity::class,
            parentColumns = ["id"],
            childColumns = ["ledger_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = AssetAccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["asset_id"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["is_enabled", "next_run_day"]),
        Index(value = ["primary_category_id"]),
        Index(value = ["sub_category_id"]),
        Index(value = ["ledger_id"]),
        Index(value = ["asset_id"])
    ]
)
data class ScheduledTransactionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val type: TransactionType = TransactionType.EXPENSE,
    @ColumnInfo(name = "amount_minor")
    val amountMinor: Long,
    @ColumnInfo(name = "primary_category_id")
    val primaryCategoryId: Long,
    @ColumnInfo(name = "sub_category_id")
    val subCategoryId: Long? = null,
    @ColumnInfo(name = "ledger_id")
    val ledgerId: Long? = null,
    @ColumnInfo(name = "asset_id")
    val assetId: Long? = null,
    val note: String = "",
    val frequency: String = ScheduleFrequency.MONTHLY.name,
    @ColumnInfo(name = "interval_value")
    val intervalValue: Int = 1,
    @ColumnInfo(name = "day_of_month")
    val dayOfMonth: Int? = null,
    @ColumnInfo(name = "day_of_week")
    val dayOfWeek: Int? = null,
    @ColumnInfo(name = "month_of_year")
    val monthOfYear: Int? = null,
    @ColumnInfo(name = "execution_minute")
    val executionMinute: Int = 540,
    @ColumnInfo(name = "next_run_day")
    val nextRunDay: Long,
    @ColumnInfo(name = "auto_post")
    val autoPost: Boolean = true,
    @ColumnInfo(name = "is_enabled")
    val isEnabled: Boolean = true,
    @ColumnInfo(name = "last_run_day")
    val lastRunDay: Long? = null,
    @ColumnInfo(name = "last_transaction_id")
    val lastTransactionId: Long? = null,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long = 0L,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long = 0L
) {
    val frequencyType: ScheduleFrequency get() = ScheduleFrequency.fromWire(frequency)
}

/**
 * 定时记账幂等执行记录表。
 * - (rule_id, scheduled_day) 唯一约束保证重算/重启/切时区绝不重复入账。
 */
@Serializable
@Entity(
    tableName = "scheduled_runs",
    foreignKeys = [
        ForeignKey(
            entity = ScheduledTransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["rule_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transaction_id"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["rule_id", "scheduled_day"], unique = true),
        Index(value = ["transaction_id"]),
        Index(value = ["status"])
    ]
)
data class ScheduledRunEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "rule_id")
    val ruleId: Long,
    @ColumnInfo(name = "scheduled_day")
    val scheduledDay: Long,
    @ColumnInfo(name = "transaction_id")
    val transactionId: Long? = null,
    @ColumnInfo(name = "executed_at_epoch_ms")
    val executedAtEpochMs: Long = 0L,
    val status: String = ScheduledRunStatus.POSTED.name
) {
    val statusType: ScheduledRunStatus get() = ScheduledRunStatus.fromWire(status)
}
