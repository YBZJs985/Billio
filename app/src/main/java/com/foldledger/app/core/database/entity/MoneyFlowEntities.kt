package com.foldledger.app.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

enum class MoneyFlowContactKind(val label: String) {
    PERSON("个人"),
    CLIENT("甲方 / 公司");

    companion object {
        fun fromWire(raw: String?): MoneyFlowContactKind =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PERSON
    }
}

enum class MoneyFlowItemKind(
    val directionStateLabel: String,
    val creationActionLabel: String,
    val settlementActionLabel: String,
    val waiverActionLabel: String
) {
    LENT_OUT(
        directionStateLabel = "别人欠我",
        creationActionLabel = "我借给对方",
        settlementActionLabel = "对方还我",
        waiverActionLabel = "免除对方欠款"
    ),
    BORROWED_IN(
        directionStateLabel = "我欠别人",
        creationActionLabel = "对方借给我",
        settlementActionLabel = "我还对方",
        waiverActionLabel = "对方免除欠款"
    ),
    RECEIVABLE(
        directionStateLabel = "待收款项",
        creationActionLabel = "对方应付给我",
        settlementActionLabel = "确认收到款项",
        waiverActionLabel = "核销剩余款项"
    );

    companion object {
        fun fromWire(raw: String?): MoneyFlowItemKind =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LENT_OUT
    }
}

enum class MoneyFlowSubType(
    val label: String,
    val defaultAutoIncome: Boolean
) {
    LOAN("普通借还", false),
    ADVANCE("聚餐/日常垫付", false),
    PROXY_PAY("代购/代付费用", false),
    OTHER_PERSONAL("其他往来", false),
    COMMERCIAL("商业项目款", true),
    LABOR("劳务/稿费", true),
    REIMBURSEMENT("报销款", false),
    ADVANCE_RETURN("代垫费用返还", false),
    OTHER_RECEIVABLE("其他待收", true);

    companion object {
        val personalSubTypes: List<MoneyFlowSubType> = listOf(LOAN, ADVANCE, PROXY_PAY, OTHER_PERSONAL)
        val receivableSubTypes: List<MoneyFlowSubType> = listOf(COMMERCIAL, LABOR, REIMBURSEMENT, ADVANCE_RETURN, OTHER_RECEIVABLE)

        fun fromWire(raw: String?, kind: MoneyFlowItemKind): MoneyFlowSubType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: if (kind == MoneyFlowItemKind.RECEIVABLE) COMMERCIAL else LOAN
    }
}

enum class SettlementEventType(val label: String) {
    REPAYMENT("归还记录"),
    WAIVER("欠款免除"),
    RECEIPT("收款到账"),
    WRITE_OFF("余款核销");

    val countsAsPaid: Boolean get() = this == REPAYMENT || this == RECEIPT
    val countsAsWaived: Boolean get() = this == WAIVER || this == WRITE_OFF

    companion object {
        fun fromWire(raw: String?): SettlementEventType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: REPAYMENT
    }
}

/**
 * 款项往来人物 / 付款方档案表。
 * 严格使用自增独立 ID 管理，同名人物互不合并。
 */
@Serializable
@Entity(
    tableName = "money_flow_contacts",
    indices = [
        Index(value = ["is_archived", "updated_at_epoch_ms"]),
        Index(value = ["contact_kind"])
    ]
)
data class MoneyFlowContactEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val nickname: String = "",
    @ColumnInfo(name = "contact_kind")
    val contactKind: String = MoneyFlowContactKind.PERSON.name,
    @ColumnInfo(name = "avatar_token")
    val avatarToken: String = "gold",
    @ColumnInfo(name = "avatar_image_id")
    val avatarImageId: String = "",
    val note: String = "",
    @ColumnInfo(name = "is_archived")
    val isArchived: Boolean = false,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long
) {
    val kindType: MoneyFlowContactKind get() = MoneyFlowContactKind.fromWire(contactKind)
}

/**
 * 付款方名下的可选合作项目表（用于组织商业/劳务多笔待收款项）。
 */
@Serializable
@Entity(
    tableName = "money_flow_projects",
    foreignKeys = [
        ForeignKey(
            entity = MoneyFlowContactEntity::class,
            parentColumns = ["id"],
            childColumns = ["contact_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["contact_id", "updated_at_epoch_ms"])
    ]
)
data class MoneyFlowProjectEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "contact_id")
    val contactId: Long,
    val name: String,
    val note: String = "",
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long
)

/**
 * 单笔往来款项主表（我借给对方 / 对方借给我 / 商业与个人待收款项）。
 * 金额严格以整数分（minor）存储，原始记录不随部分还款被覆盖。
 */
@Serializable
@Entity(
    tableName = "money_flow_items",
    foreignKeys = [
        ForeignKey(
            entity = MoneyFlowContactEntity::class,
            parentColumns = ["id"],
            childColumns = ["contact_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = MoneyFlowProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["project_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["income_primary_category_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["income_sub_category_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = AssetAccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["default_asset_id"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = LedgerBookEntity::class,
            parentColumns = ["id"],
            childColumns = ["default_ledger_id"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["contact_id", "kind", "occurred_at_epoch_ms"]),
        Index(value = ["project_id"]),
        Index(value = ["due_day"]),
        Index(value = ["income_primary_category_id"]),
        Index(value = ["income_sub_category_id"]),
        Index(value = ["default_asset_id"]),
        Index(value = ["default_ledger_id"]),
        Index(value = ["notification_key"], unique = true),
        Index(value = ["request_key"], unique = true)
    ]
)
data class MoneyFlowItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "contact_id")
    val contactId: Long,
    @ColumnInfo(name = "project_id")
    val projectId: Long? = null,
    val kind: String,
    @ColumnInfo(name = "record_sub_type")
    val recordSubType: String = MoneyFlowSubType.LOAN.name,
    val title: String = "",
    @ColumnInfo(name = "principal_minor")
    val principalMinor: Long,
    @ColumnInfo(name = "initial_principal_minor")
    val initialPrincipalMinor: Long = principalMinor,
    @ColumnInfo(name = "occurred_at_epoch_ms")
    val occurredAtEpochMs: Long,
    @ColumnInfo(name = "due_day")
    val dueDay: Long? = null,
    @ColumnInfo(name = "reminder_enabled")
    val reminderEnabled: Boolean = false,
    @ColumnInfo(name = "reminder_days")
    val reminderDays: String = "1,0",
    @ColumnInfo(name = "reminder_minute")
    val reminderMinute: Int = 9 * 60,
    @ColumnInfo(name = "notification_key")
    val notificationKey: String,
    @ColumnInfo(name = "auto_record_income")
    val autoRecordIncome: Boolean = false,
    @ColumnInfo(name = "income_primary_category_id")
    val incomePrimaryCategoryId: Long? = null,
    @ColumnInfo(name = "income_sub_category_id")
    val incomeSubCategoryId: Long? = null,
    @ColumnInfo(name = "default_asset_id")
    val defaultAssetId: Long? = null,
    @ColumnInfo(name = "default_ledger_id")
    val defaultLedgerId: Long? = null,
    @ColumnInfo(name = "is_cancelled")
    val isCancelled: Boolean = false,
    val note: String = "",
    @ColumnInfo(name = "voucher_image_id")
    val voucherImageId: String = "",
    @ColumnInfo(name = "request_key")
    val requestKey: String? = null,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long
) {
    val kindType: MoneyFlowItemKind get() = MoneyFlowItemKind.fromWire(kind)
    val subType: MoneyFlowSubType get() = MoneyFlowSubType.fromWire(recordSubType, kindType)
}

/**
 * 独立归还 / 收款 / 免除 / 核销事件记录表。
 * - 不直接修改原借款金额，保留完整审计时间轴；
 * - linkedTransactionId 唯一关联自动生成的收入账单，防止重复入账并支持同步编辑与撤销。
 */
@Serializable
@Entity(
    tableName = "money_flow_settlements",
    foreignKeys = [
        ForeignKey(
            entity = MoneyFlowContactEntity::class,
            parentColumns = ["id"],
            childColumns = ["contact_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["linked_transaction_id"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["contact_id", "direction", "occurred_at_epoch_ms"]),
        Index(value = ["linked_transaction_id"], unique = true),
        Index(value = ["request_key"], unique = true)
    ]
)
data class MoneyFlowSettlementEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "contact_id")
    val contactId: Long,
    val direction: String,
    @ColumnInfo(name = "event_type")
    val eventType: String,
    @ColumnInfo(name = "amount_minor")
    val amountMinor: Long,
    @ColumnInfo(name = "occurred_at_epoch_ms")
    val occurredAtEpochMs: Long,
    @ColumnInfo(name = "record_as_income")
    val recordAsIncome: Boolean = false,
    @ColumnInfo(name = "linked_transaction_id")
    val linkedTransactionId: Long? = null,
    @ColumnInfo(name = "income_primary_category_id")
    val incomePrimaryCategoryId: Long? = null,
    @ColumnInfo(name = "income_sub_category_id")
    val incomeSubCategoryId: Long? = null,
    @ColumnInfo(name = "asset_id")
    val assetId: Long? = null,
    @ColumnInfo(name = "ledger_id")
    val ledgerId: Long? = null,
    val note: String = "",
    @ColumnInfo(name = "voucher_image_id")
    val voucherImageId: String = "",
    @ColumnInfo(name = "request_key")
    val requestKey: String? = null,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long
) {
    val directionType: MoneyFlowItemKind get() = MoneyFlowItemKind.fromWire(direction)
    val eventKind: SettlementEventType get() = SettlementEventType.fromWire(eventType)
}

/**
 * 结算事件与单笔/多笔往来款项的精确分配桥表。
 * 支持指定归还单笔，或一次还款/收款按 FIFO 或自定义比例分配至多笔未结款项。
 */
@Serializable
@Entity(
    tableName = "money_flow_allocations",
    foreignKeys = [
        ForeignKey(
            entity = MoneyFlowSettlementEntity::class,
            parentColumns = ["id"],
            childColumns = ["settlement_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = MoneyFlowItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["item_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["settlement_id", "item_id"], unique = true),
        Index(value = ["item_id"])
    ]
)
data class MoneyFlowAllocationEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "settlement_id")
    val settlementId: Long,
    @ColumnInfo(name = "item_id")
    val itemId: Long,
    @ColumnInfo(name = "amount_minor")
    val amountMinor: Long
)

/**
 * 商业/个人待收款项自定义名称的历史使用记忆表。
 */
@Serializable
@Entity(
    tableName = "money_flow_title_history",
    indices = [
        Index(value = ["last_used_at_epoch_ms"])
    ]
)
data class MoneyFlowTitleHistoryEntity(
    @PrimaryKey
    val title: String,
    @ColumnInfo(name = "use_count")
    val useCount: Int = 1,
    @ColumnInfo(name = "last_used_at_epoch_ms")
    val lastUsedAtEpochMs: Long
)
