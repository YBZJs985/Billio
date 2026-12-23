package com.foldledger.app.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

internal const val XIAOXING_ACCOUNT_NOTE = "小星记账历史流水 · "
internal const val QIANJI_ACCOUNT_NOTE = "钱迹历史流水 · "

@Serializable enum class AccountGroup { FUND, CREDIT, PREPAID, SAVINGS_POCKET }
@Serializable enum class AutoRepayMode { FULL_BALANCE, FIXED_AMOUNT, REMINDER_ONLY }
@Serializable enum class TransferKind { TRANSFER, CREDIT_REPAYMENT }

@Serializable
@Entity(tableName = "asset_preferences")
data class AssetPreferences(
    @PrimaryKey val id: Int = 1,
    val hidden: Boolean = false,
    val includeClaims: Boolean = false,
    val includeInstallments: Boolean = true
)

@Serializable
enum class AssetAccountKind(
    val label: String,
    val defaultIconKey: String,
    val defaultColorToken: String,
    val isLiability: Boolean = false
) {
    WECHAT("微信", "cash", "green"),
    ALIPAY("支付宝", "finance", "blue"),
    BANK_CARD("银行卡", "savings", "slate"),
    CREDIT_CARD("信用卡", "credit_card", "coral", isLiability = true),
    CASH("现金", "cash", "gold"),
    INVESTMENT("理财投资", "fund", "violet"),
    OTHER("其他账户", "finance", "slate");

    companion object {
        fun fromWire(raw: String): AssetAccountKind =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OTHER
    }
}

/**
 * 资产账户主表（微信、支付宝、银行卡、信用卡、现金、理财等）。
 * - 所有金额统一以 Long 分存储，严禁浮点运算。
 * - initialBalanceMinor 可为负（如信用卡当前待还余额）。
 */
@Serializable
@Entity(
    tableName = "asset_accounts",
    indices = [
        Index(value = ["is_archived", "sort_order"]),
        Index(value = ["kind"])
    ]
)
data class AssetAccountEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val kind: String = AssetAccountKind.BANK_CARD.name,
    @ColumnInfo(name = "icon_key")
    val iconKey: String = "savings",
    @ColumnInfo(name = "color_token")
    val colorToken: String = "slate",
    @ColumnInfo(name = "initial_balance_minor")
    val initialBalanceMinor: Long = 0L,
    @ColumnInfo(name = "credit_limit_minor")
    val creditLimitMinor: Long? = null,
    @ColumnInfo(name = "billing_day")
    val billingDay: Int? = null,
    @ColumnInfo(name = "repayment_day")
    val repaymentDay: Int? = null,
    @ColumnInfo(name = "last_four")
    val lastFour: String = "",
    @ColumnInfo(name = "include_in_net_worth")
    val includeInNetWorth: Boolean = true,
    @ColumnInfo(name = "is_default")
    val isDefault: Boolean = false,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int = 0,
    @ColumnInfo(name = "is_archived")
    val isArchived: Boolean = false,
    val note: String = "",
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long = 0L,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long = 0L,
    @ColumnInfo(defaultValue = "'FUND'")
    val accountGroup: AccountGroup = if (kind == "CREDIT_CARD") AccountGroup.CREDIT else AccountGroup.FUND,
    val brandIconKey: String? = null,
    val autoMatchKeywords: String? = null,
    @ColumnInfo(defaultValue = "0") val installmentRemainingMinor: Long = 0,
    @ColumnInfo(defaultValue = "0") val autoRepayEnabled: Boolean = false,
    val autoRepaySourceAccountId: Long? = null,
    @ColumnInfo(defaultValue = "'REMINDER_ONLY'") val autoRepayMode: AutoRepayMode = AutoRepayMode.REMINDER_ONLY,
    val autoRepayFixedAmountMinor: Long? = null,
    @ColumnInfo(defaultValue = "3") val remindDaysBefore: Int = 3,
    val lastSettledCycleKey: String? = null,
    val lastExecutedCycleKey: String? = null,
    val lastReminderKey: String? = null,
    @field:androidx.room.TypeConverters(PocketCodec::class)
    val pocket: PocketRule? = null
) {
    val kindType: AssetAccountKind get() = AssetAccountKind.fromWire(kind)
}

/**
 * 账单关联资产账户映射表。
 */
@Serializable
@Entity(
    tableName = "transaction_assets",
    foreignKeys = [
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transaction_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = AssetAccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["asset_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["asset_id"])
    ]
)
data class TransactionAssetEntity(
    @PrimaryKey
    @ColumnInfo(name = "transaction_id")
    val transactionId: Long,
    @ColumnInfo(name = "asset_id")
    val assetId: Long
)

/**
 * 账户间内部转账/还款记录（调整双边资产余额，不计入日常收支）。
 */
@Serializable
@Entity(
    tableName = "asset_transfers",
    foreignKeys = [
        ForeignKey(
            entity = AssetAccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["from_asset_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = AssetAccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["to_asset_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["from_asset_id"]),
        Index(value = ["to_asset_id"]),
        Index(value = ["occurred_at_epoch_ms"])
    ]
)
data class AssetTransferEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "from_asset_id")
    val fromAssetId: Long,
    @ColumnInfo(name = "to_asset_id")
    val toAssetId: Long,
    @ColumnInfo(name = "amount_minor")
    val amountMinor: Long,
    @ColumnInfo(name = "fee_minor")
    val feeMinor: Long = 0L,
    @ColumnInfo(name = "occurred_at_epoch_ms")
    val occurredAtEpochMs: Long,
    val note: String = "",
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long = 0L,
    @ColumnInfo(defaultValue = "'TRANSFER'") val transferKind: TransferKind = TransferKind.TRANSFER,
    val cycleKey: String? = null,
    val originKey: String? = null,
    @ColumnInfo(defaultValue = "0") val isRecurringTransfer: Boolean = false
)
