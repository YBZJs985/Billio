package com.foldledger.app.core.data.moneyflow

import com.foldledger.app.core.database.entity.MoneyFlowAllocationEntity
import com.foldledger.app.core.database.entity.MoneyFlowContactEntity
import com.foldledger.app.core.database.entity.MoneyFlowItemEntity
import com.foldledger.app.core.database.entity.MoneyFlowItemKind
import com.foldledger.app.core.database.entity.MoneyFlowProjectEntity
import com.foldledger.app.core.database.entity.MoneyFlowSettlementEntity
import com.foldledger.app.core.database.entity.SettlementEventType
import java.time.LocalDate

/**
 * 常用待收款项预设名称（同时支持用户完全自定义并记忆历史名称）。
 */
object MoneyFlowTitlePresets {
    val receivableDefaults: List<String> = listOf(
        "定金", "首款", "阶段款", "尾款", "项目款", "劳务费", "商单款", "稿费", "报销款"
    )
}

enum class MoneyFlowItemStatus(val personalLabel: String, val receivableLabel: String) {
    UNPAID("未归还", "未结款"),
    PARTIAL("部分归还", "部分结款"),
    SETTLED("已结清", "已结款"),
    OVERDUE("已逾期", "已逾期"),
    WAIVED("已免除", "已核销"),
    PARTIAL_WRITTEN_OFF("部分免除", "部分核销"),
    CANCELLED("已取消", "已取消");

    fun displayLabel(kind: MoneyFlowItemKind): String =
        if (kind == MoneyFlowItemKind.RECEIVABLE) receivableLabel else personalLabel

    val isClosed: Boolean get() = this == SETTLED || this == WAIVED || this == CANCELLED
}

enum class MoneyFlowScope(val label: String) {
    ALL("全部往来"),
    PERSONAL("个人借还"),
    COMMERCIAL("商业待收")
}

enum class MoneyFlowFilter(val label: String) {
    ALL("全部"),
    LENT_OUT("别人欠我"),
    RECEIVABLE("待收款项"),
    BORROWED_IN("我欠别人"),
    OVERDUE("已逾期"),
    SETTLED("已结清")
}

enum class MoneyFlowSort(val label: String) {
    AMOUNT_DESC("未结金额"),
    RECENT_ACTIVITY("最近往来"),
    DUE_DATE_ASC("到期优先")
}

data class MoneyFlowItemSummary(
    val item: MoneyFlowItemEntity,
    val contactName: String,
    val projectName: String?,
    val paidMinor: Long,
    val waivedMinor: Long,
    val remainingMinor: Long,
    val status: MoneyFlowItemStatus,
    val daysUntilDue: Long?,
    val allocations: List<MoneyFlowAllocationWithEvent>
) {
    val paidFraction: Float
        get() = if (item.principalMinor <= 0L) 0f else (paidMinor.toDouble() / item.principalMinor.toDouble()).toFloat().coerceIn(0f, 1f)

    val waivedFraction: Float
        get() = if (item.principalMinor <= 0L) 0f else (waivedMinor.toDouble() / item.principalMinor.toDouble()).toFloat().coerceIn(0f, 1f)

    val settledFraction: Float
        get() = (paidFraction + waivedFraction).coerceIn(0f, 1f)

    val isOverdue: Boolean get() = status == MoneyFlowItemStatus.OVERDUE
    val isDueSoon: Boolean get() = !status.isClosed && daysUntilDue != null && daysUntilDue in 0L..7L
    val isAdjustedPrincipal: Boolean get() = item.initialPrincipalMinor != item.principalMinor
}

data class MoneyFlowAllocationWithEvent(
    val allocation: MoneyFlowAllocationEntity,
    val settlement: MoneyFlowSettlementEntity
)

data class MoneyFlowProjectGroup(
    val project: MoneyFlowProjectEntity?,
    val items: List<MoneyFlowItemSummary>,
    val totalPrincipalMinor: Long,
    val totalCollectedMinor: Long,
    val totalWrittenOffMinor: Long,
    val totalRemainingMinor: Long,
    val overdueCount: Int
)

sealed interface MoneyFlowTimelineEntry {
    val sortEpochMs: Long
    val sortKey: String

    data class ItemCreated(
        val summary: MoneyFlowItemSummary
    ) : MoneyFlowTimelineEntry {
        override val sortEpochMs: Long get() = summary.item.occurredAtEpochMs
        override val sortKey: String get() = "item_${summary.item.id}"
    }

    data class SettlementRecorded(
        val settlement: MoneyFlowSettlementEntity,
        val allocatedTargets: List<Pair<MoneyFlowItemEntity, Long>>
    ) : MoneyFlowTimelineEntry {
        override val sortEpochMs: Long get() = settlement.occurredAtEpochMs
        override val sortKey: String get() = "settlement_${settlement.id}"
    }
}

/**
 * 单个联系人的完整聚合视图。
 * 严禁将「对方欠我」与「我欠对方」自动抵消，三个方向独立汇总。
 */
data class MoneyFlowContactSummary(
    val contact: MoneyFlowContactEntity,
    val projects: List<MoneyFlowProjectEntity>,
    val items: List<MoneyFlowItemSummary>,
    val settlements: List<MoneyFlowSettlementEntity>,
    val projectGroups: List<MoneyFlowProjectGroup>,
    val timeline: List<MoneyFlowTimelineEntry>,
    // 方向 1：别人欠我（个人债权）
    val lentOutTotalMinor: Long,
    val lentOutRepaidMinor: Long,
    val lentOutWaivedMinor: Long,
    val lentOutRemainingMinor: Long,
    // 方向 2：我欠别人（个人债务）
    val borrowedInTotalMinor: Long,
    val borrowedInRepaidMinor: Long,
    val borrowedInWaivedMinor: Long,
    val borrowedInRemainingMinor: Long,
    // 方向 3：待收款项（商业/劳务/报销等）
    val receivableTotalMinor: Long,
    val receivableCollectedMinor: Long,
    val receivableWrittenOffMinor: Long,
    val receivableRemainingMinor: Long,
    val openItemCount: Int,
    val overdueItemCount: Int,
    val dueSoonItemCount: Int,
    val nearestOpenDueDay: Long?,
    val lastActivityEpochMs: Long
) {
    val hasBidirectionalPersonalDebt: Boolean
        get() = lentOutRemainingMinor > 0L && borrowedInRemainingMinor > 0L

    val hasAnyOpenBalance: Boolean
        get() = lentOutRemainingMinor > 0L || borrowedInRemainingMinor > 0L || receivableRemainingMinor > 0L

    val isAllSettled: Boolean
        get() = items.isNotEmpty() && !hasAnyOpenBalance

    val totalOpenMagnitudeMinor: Long
        get() = lentOutRemainingMinor + borrowedInRemainingMinor + receivableRemainingMinor

    val hasCommercialItems: Boolean
        get() = items.any { it.item.kindType == MoneyFlowItemKind.RECEIVABLE }

    val hasPersonalItems: Boolean
        get() = items.any { it.item.kindType != MoneyFlowItemKind.RECEIVABLE }
}

data class MoneyFlowOverviewSnapshot(
    val today: LocalDate,
    val contacts: List<MoneyFlowContactSummary>,
    val allItems: List<MoneyFlowItemSummary>,
    val recentTitleSuggestions: List<String>,
    val totalLentOutRemainingMinor: Long,
    val totalBorrowedInRemainingMinor: Long,
    val totalReceivableRemainingMinor: Long,
    val activeContactCount: Int,
    val lentOutPeopleCount: Int,
    val borrowedInPeopleCount: Int,
    val receivablePayerCount: Int,
    val openItemCount: Int,
    val overdueItemCount: Int,
    val dueSoonItemCount: Int,
    val settledContactCount: Int
) {
    val totalIncomingRemainingMinor: Long
        get() = totalLentOutRemainingMinor + totalReceivableRemainingMinor

    val isEmpty: Boolean
        get() = contacts.isEmpty() && allItems.isEmpty()
}

data class MoneyFlowDeleteImpact(
    val targetLabel: String,
    val itemCount: Int,
    val settlementCount: Int,
    val linkedIncomeBillCount: Int,
    val linkedIncomeTotalMinor: Long
)

data class AllocationDraft(
    val itemId: Long,
    val amountMinor: Long
)
