package com.foldledger.app.core.data.moneyflow

import com.foldledger.app.core.data.sumMinorOf
import com.foldledger.app.core.database.entity.MoneyFlowAllocationEntity
import com.foldledger.app.core.database.entity.MoneyFlowContactEntity
import com.foldledger.app.core.database.entity.MoneyFlowItemEntity
import com.foldledger.app.core.database.entity.MoneyFlowItemKind
import com.foldledger.app.core.database.entity.MoneyFlowProjectEntity
import com.foldledger.app.core.database.entity.MoneyFlowSettlementEntity
import com.foldledger.app.core.database.entity.MoneyFlowSubType
import com.foldledger.app.core.database.entity.MoneyFlowTitleHistoryEntity
import com.foldledger.app.core.database.entity.SettlementEventType
import com.foldledger.app.core.model.MoneyFormatter
import java.time.LocalDate

/**
 * 纯本地、确定性的「款项往来」计算引擎：
 * - 所有金额运算严格基于 Long 最小货币单位（分）与溢出安全累加（sumMinorOf）；
 * - 同人双向借还严格分列汇总，绝不自动抵消；
 * - 免除/核销与实际归还/到账独立核算，绝不虚增已归还或实际收入；
 * - 内置第一视角「我」动态确认语句生成器，消除借贷方向歧义。
 */
object MoneyFlowEngine {

    fun buildSnapshot(
        today: LocalDate,
        contacts: List<MoneyFlowContactEntity>,
        projects: List<MoneyFlowProjectEntity>,
        items: List<MoneyFlowItemEntity>,
        settlements: List<MoneyFlowSettlementEntity>,
        allocations: List<MoneyFlowAllocationEntity>,
        titleHistory: List<MoneyFlowTitleHistoryEntity>
    ): MoneyFlowOverviewSnapshot {
        val todayEpochDay = today.toEpochDay()
        val contactById = contacts.associateBy { it.id }
        val projectById = projects.associateBy { it.id }
        val settlementById = settlements.associateBy { it.id }
        val itemById = items.associateBy { it.id }

        val allocationsByItem = allocations.groupBy { it.itemId }
        val allocationsBySettlement = allocations.groupBy { it.settlementId }

        val itemSummaries = items.map { item ->
            val rawAllocations = allocationsByItem[item.id].orEmpty()
            val paired = rawAllocations.mapNotNull { alloc ->
                settlementById[alloc.settlementId]?.let { settlement ->
                    MoneyFlowAllocationWithEvent(alloc, settlement)
                }
            }.sortedByDescending { it.settlement.occurredAtEpochMs }

            val paidMinor = paired
                .filter { it.settlement.eventKind.countsAsPaid }
                .sumMinorOf { it.allocation.amountMinor }
            val waivedMinor = paired
                .filter { it.settlement.eventKind.countsAsWaived }
                .sumMinorOf { it.allocation.amountMinor }
            val remainingMinor = if (item.isCancelled) {
                0L
            } else {
                (item.principalMinor - paidMinor - waivedMinor).coerceAtLeast(0L)
            }
            val daysUntilDue = item.dueDay?.let { it - todayEpochDay }
            val status = resolveItemStatus(
                item = item,
                paidMinor = paidMinor,
                waivedMinor = waivedMinor,
                remainingMinor = remainingMinor,
                daysUntilDue = daysUntilDue
            )
            MoneyFlowItemSummary(
                item = item,
                contactName = contactById[item.contactId]?.name.orEmpty(),
                projectName = item.projectId?.let { projectById[it]?.name },
                paidMinor = paidMinor,
                waivedMinor = waivedMinor,
                remainingMinor = remainingMinor,
                status = status,
                daysUntilDue = daysUntilDue,
                allocations = paired
            )
        }

        val itemsByContact = itemSummaries.groupBy { it.item.contactId }
        val projectsByContact = projects.groupBy { it.contactId }
        val settlementsByContact = settlements.groupBy { it.contactId }

        val contactSummaries = contacts.map { contact ->
            val contactItems = itemsByContact[contact.id].orEmpty()
                .sortedWith(compareByDescending<MoneyFlowItemSummary> { it.item.occurredAtEpochMs }.thenByDescending { it.item.id })
            val contactProjects = projectsByContact[contact.id].orEmpty()
            val contactSettlements = settlementsByContact[contact.id].orEmpty()
                .sortedWith(compareByDescending<MoneyFlowSettlementEntity> { it.occurredAtEpochMs }.thenByDescending { it.id })

            val lentItems = contactItems.filter { it.item.kindType == MoneyFlowItemKind.LENT_OUT && !it.item.isCancelled }
            val borrowedItems = contactItems.filter { it.item.kindType == MoneyFlowItemKind.BORROWED_IN && !it.item.isCancelled }
            val receivableItems = contactItems.filter { it.item.kindType == MoneyFlowItemKind.RECEIVABLE }
            val activeReceivables = receivableItems.filter { !it.item.isCancelled }

            val lentTotal = lentItems.sumMinorOf { it.item.principalMinor }
            val lentRepaid = lentItems.sumMinorOf { it.paidMinor }
            val lentWaived = lentItems.sumMinorOf { it.waivedMinor }
            val lentRemaining = lentItems.sumMinorOf { it.remainingMinor }

            val borrowedTotal = borrowedItems.sumMinorOf { it.item.principalMinor }
            val borrowedRepaid = borrowedItems.sumMinorOf { it.paidMinor }
            val borrowedWaived = borrowedItems.sumMinorOf { it.waivedMinor }
            val borrowedRemaining = borrowedItems.sumMinorOf { it.remainingMinor }

            val recTotal = activeReceivables.sumMinorOf { it.item.principalMinor }
            val recCollected = activeReceivables.sumMinorOf { it.paidMinor }
            val recWrittenOff = activeReceivables.sumMinorOf { it.waivedMinor }
            val recRemaining = activeReceivables.sumMinorOf { it.remainingMinor }

            val projectGroups = buildProjectGroups(contactProjects, receivableItems)

            val timeline = buildList<MoneyFlowTimelineEntry> {
                contactItems.forEach { add(MoneyFlowTimelineEntry.ItemCreated(it)) }
                contactSettlements.forEach { settlement ->
                    val targets = allocationsBySettlement[settlement.id].orEmpty().mapNotNull { alloc ->
                        itemById[alloc.itemId]?.let { targetItem -> targetItem to alloc.amountMinor }
                    }
                    add(MoneyFlowTimelineEntry.SettlementRecorded(settlement, targets))
                }
            }.sortedWith(
                compareByDescending<MoneyFlowTimelineEntry> { it.sortEpochMs }
                    .thenByDescending { it.sortKey }
            )

            val openItems = contactItems.filter { !it.status.isClosed && it.remainingMinor > 0L }
            val overdueCount = openItems.count { it.isOverdue }
            val dueSoonCount = openItems.count { it.isDueSoon }
            val nearestDue = openItems.mapNotNull { it.item.dueDay }.minOrNull()
            val lastActivity = listOfNotNull(
                contact.updatedAtEpochMs,
                contactItems.maxOfOrNull { it.item.occurredAtEpochMs },
                contactSettlements.maxOfOrNull { it.occurredAtEpochMs }
            ).maxOrNull() ?: contact.createdAtEpochMs

            MoneyFlowContactSummary(
                contact = contact,
                projects = contactProjects,
                items = contactItems,
                settlements = contactSettlements,
                projectGroups = projectGroups,
                timeline = timeline,
                lentOutTotalMinor = lentTotal,
                lentOutRepaidMinor = lentRepaid,
                lentOutWaivedMinor = lentWaived,
                lentOutRemainingMinor = lentRemaining,
                borrowedInTotalMinor = borrowedTotal,
                borrowedInRepaidMinor = borrowedRepaid,
                borrowedInWaivedMinor = borrowedWaived,
                borrowedInRemainingMinor = borrowedRemaining,
                receivableTotalMinor = recTotal,
                receivableCollectedMinor = recCollected,
                receivableWrittenOffMinor = recWrittenOff,
                receivableRemainingMinor = recRemaining,
                openItemCount = openItems.size,
                overdueItemCount = overdueCount,
                dueSoonItemCount = dueSoonCount,
                nearestOpenDueDay = nearestDue,
                lastActivityEpochMs = lastActivity
            )
        }

        val totalLent = contactSummaries.sumMinorOf { it.lentOutRemainingMinor }
        val totalBorrowed = contactSummaries.sumMinorOf { it.borrowedInRemainingMinor }
        val totalReceivable = contactSummaries.sumMinorOf { it.receivableRemainingMinor }

        val activeContacts = contactSummaries.filter { it.hasAnyOpenBalance }
        val settledContacts = contactSummaries.filter { it.isAllSettled }

        val historyTitles = titleHistory
            .sortedWith(compareByDescending<MoneyFlowTitleHistoryEntity> { it.useCount }.thenByDescending { it.lastUsedAtEpochMs })
            .map { it.title }
        val mergedTitles = (historyTitles + MoneyFlowTitlePresets.receivableDefaults).distinct()

        return MoneyFlowOverviewSnapshot(
            today = today,
            contacts = contactSummaries,
            allItems = itemSummaries,
            recentTitleSuggestions = mergedTitles,
            totalLentOutRemainingMinor = totalLent,
            totalBorrowedInRemainingMinor = totalBorrowed,
            totalReceivableRemainingMinor = totalReceivable,
            activeContactCount = activeContacts.size,
            lentOutPeopleCount = contactSummaries.count { it.lentOutRemainingMinor > 0L },
            borrowedInPeopleCount = contactSummaries.count { it.borrowedInRemainingMinor > 0L },
            receivablePayerCount = contactSummaries.count { it.receivableRemainingMinor > 0L },
            openItemCount = itemSummaries.count { !it.status.isClosed && it.remainingMinor > 0L },
            overdueItemCount = itemSummaries.count { it.isOverdue },
            dueSoonItemCount = itemSummaries.count { it.isDueSoon },
            settledContactCount = settledContacts.size
        )
    }

    private fun buildProjectGroups(
        projects: List<MoneyFlowProjectEntity>,
        receivableItems: List<MoneyFlowItemSummary>
    ): List<MoneyFlowProjectGroup> {
        if (receivableItems.isEmpty() && projects.isEmpty()) return emptyList()
        val byProjectId = receivableItems.groupBy { it.item.projectId }
        val groups = mutableListOf<MoneyFlowProjectGroup>()
        for (project in projects) {
            val rows = byProjectId[project.id].orEmpty()
            val active = rows.filter { !it.item.isCancelled }
            groups += MoneyFlowProjectGroup(
                project = project,
                items = rows,
                totalPrincipalMinor = active.sumMinorOf { it.item.principalMinor },
                totalCollectedMinor = active.sumMinorOf { it.paidMinor },
                totalWrittenOffMinor = active.sumMinorOf { it.waivedMinor },
                totalRemainingMinor = active.sumMinorOf { it.remainingMinor },
                overdueCount = active.count { it.isOverdue }
            )
        }
        val directItems = byProjectId[null].orEmpty()
        if (directItems.isNotEmpty()) {
            val active = directItems.filter { !it.item.isCancelled }
            groups += MoneyFlowProjectGroup(
                project = null,
                items = directItems,
                totalPrincipalMinor = active.sumMinorOf { it.item.principalMinor },
                totalCollectedMinor = active.sumMinorOf { it.paidMinor },
                totalWrittenOffMinor = active.sumMinorOf { it.waivedMinor },
                totalRemainingMinor = active.sumMinorOf { it.remainingMinor },
                overdueCount = active.count { it.isOverdue }
            )
        }
        return groups.sortedWith(
            compareByDescending<MoneyFlowProjectGroup> { it.totalRemainingMinor }
                .thenByDescending { it.items.maxOfOrNull { item -> item.item.occurredAtEpochMs } ?: 0L }
        )
    }

    fun resolveItemStatus(
        item: MoneyFlowItemEntity,
        paidMinor: Long,
        waivedMinor: Long,
        remainingMinor: Long,
        daysUntilDue: Long?
    ): MoneyFlowItemStatus {
        if (item.isCancelled) return MoneyFlowItemStatus.CANCELLED
        if (remainingMinor <= 0L) {
            return if (waivedMinor > 0L && paidMinor == 0L) {
                MoneyFlowItemStatus.WAIVED
            } else if (waivedMinor > 0L && item.kindType == MoneyFlowItemKind.RECEIVABLE) {
                MoneyFlowItemStatus.WAIVED
            } else {
                MoneyFlowItemStatus.SETTLED
            }
        }
        if (daysUntilDue != null && daysUntilDue < 0L) {
            return MoneyFlowItemStatus.OVERDUE
        }
        if (waivedMinor > 0L && paidMinor == 0L) {
            return MoneyFlowItemStatus.PARTIAL_WRITTEN_OFF
        }
        if (paidMinor > 0L || waivedMinor > 0L) {
            return if (waivedMinor > 0L && item.kindType == MoneyFlowItemKind.RECEIVABLE) {
                MoneyFlowItemStatus.PARTIAL_WRITTEN_OFF
            } else {
                MoneyFlowItemStatus.PARTIAL
            }
        }
        return MoneyFlowItemStatus.UNPAID
    }

    /**
     * 按最早发生优先（FIFO）自动分配一笔还款/收款/免除金额至同一人物的多笔未结清款项。
     */
    fun computeFifoAllocations(
        openItems: List<MoneyFlowItemSummary>,
        amountMinor: Long
    ): List<AllocationDraft> {
        require(amountMinor > 0L) { "金额必须大于 0" }
        val eligible = openItems
            .filter { !it.status.isClosed && it.remainingMinor > 0L }
            .sortedWith(compareBy<MoneyFlowItemSummary> { it.item.occurredAtEpochMs }.thenBy { it.item.id })
        val totalRemaining = eligible.sumMinorOf { it.remainingMinor }
        require(amountMinor <= totalRemaining) {
            "金额超出当前未结清总额（最多 ${MoneyFormatter.formatDisplay(totalRemaining)}）"
        }
        var left = amountMinor
        val result = mutableListOf<AllocationDraft>()
        for (item in eligible) {
            if (left <= 0L) break
            val take = minOf(left, item.remainingMinor)
            if (take > 0L) {
                result += AllocationDraft(itemId = item.item.id, amountMinor = take)
                left -= take
            }
        }
        return result
    }

    /**
     * 校验用户手动指定或调整后的分配明细，严禁超额还款与重复项。
     */
    fun validateAllocations(
        openItemsById: Map<Long, MoneyFlowItemSummary>,
        allocations: List<AllocationDraft>,
        expectedTotalMinor: Long
    ) {
        require(expectedTotalMinor > 0L) { "金额必须大于 0" }
        require(allocations.isNotEmpty()) { "请至少选择一笔要归还或结款的记录" }
        val seen = HashSet<Long>(allocations.size)
        var sum = 0L
        for (draft in allocations) {
            require(seen.add(draft.itemId)) { "同一笔往来记录不能重复分配" }
            require(draft.amountMinor > 0L) { "每笔分配金额必须大于 0" }
            val target = requireNotNull(openItemsById[draft.itemId]) { "所选往来记录不存在或已结清" }
            require(!target.status.isClosed) { "所选记录已结清或已取消，无法继续分配" }
            require(draft.amountMinor <= target.remainingMinor) {
                "分配金额不能超过该笔未结清余额（剩余 ${MoneyFormatter.formatDisplay(target.remainingMinor)}）"
            }
            sum += draft.amountMinor
        }
        require(sum == expectedTotalMinor) { "分笔分配合计必须等于本次记录总金额" }
    }

    /**
     * 按范围、筛选条件、搜索关键词与排序维度输出人物列表。
     */
    fun filterAndSortContacts(
        contacts: List<MoneyFlowContactSummary>,
        scope: MoneyFlowScope,
        filter: MoneyFlowFilter,
        query: String,
        sort: MoneyFlowSort
    ): List<MoneyFlowContactSummary> {
        val q = query.trim().lowercase()
        val scoped = contacts.filter { c ->
            when (scope) {
                MoneyFlowScope.ALL -> true
                MoneyFlowScope.PERSONAL -> c.hasPersonalItems || (c.items.isEmpty() && c.contact.kindType == com.foldledger.app.core.database.entity.MoneyFlowContactKind.PERSON)
                MoneyFlowScope.COMMERCIAL -> c.hasCommercialItems || (c.items.isEmpty() && c.contact.kindType == com.foldledger.app.core.database.entity.MoneyFlowContactKind.CLIENT)
            }
        }
        val filtered = scoped.filter { c ->
            val filterMatch = when (filter) {
                MoneyFlowFilter.ALL -> true
                MoneyFlowFilter.LENT_OUT -> c.lentOutRemainingMinor > 0L
                MoneyFlowFilter.RECEIVABLE -> c.receivableRemainingMinor > 0L
                MoneyFlowFilter.BORROWED_IN -> c.borrowedInRemainingMinor > 0L
                MoneyFlowFilter.OVERDUE -> c.overdueItemCount > 0
                MoneyFlowFilter.SETTLED -> c.isAllSettled
            }
            if (!filterMatch) return@filter false
            if (q.isEmpty()) return@filter true
            c.contact.name.lowercase().contains(q) ||
                c.contact.nickname.lowercase().contains(q) ||
                c.contact.note.lowercase().contains(q) ||
                c.projects.any { it.name.lowercase().contains(q) } ||
                c.items.any { it.item.title.lowercase().contains(q) || it.item.note.lowercase().contains(q) }
        }

        val comparator = when (sort) {
            MoneyFlowSort.AMOUNT_DESC -> compareByDescending<MoneyFlowContactSummary> { it.hasAnyOpenBalance }
                .thenByDescending { it.totalOpenMagnitudeMinor }
                .thenByDescending { it.lastActivityEpochMs }
            MoneyFlowSort.RECENT_ACTIVITY -> compareByDescending<MoneyFlowContactSummary> { it.lastActivityEpochMs }
                .thenByDescending { it.totalOpenMagnitudeMinor }
            MoneyFlowSort.DUE_DATE_ASC -> compareByDescending<MoneyFlowContactSummary> { it.overdueItemCount > 0 }
                .thenBy { it.nearestOpenDueDay ?: Long.MAX_VALUE }
                .thenByDescending { it.totalOpenMagnitudeMinor }
        }
        return filtered.sortedWith(comparator)
    }

    /**
     * 第一视角「我」新增往来记录的动态自然语言确认文案，杜绝资金方向记反。
     */
    fun buildCreationConfirmationSentence(
        contactName: String,
        kind: MoneyFlowItemKind,
        subType: MoneyFlowSubType,
        amountMinor: Long?,
        title: String = "",
        projectName: String? = null,
        autoRecordIncome: Boolean = false
    ): String {
        val who = contactName.trim().ifEmpty { if (kind == MoneyFlowItemKind.RECEIVABLE) "对方甲方" else "对方" }
        val money = amountMinor?.takeIf { it > 0L }?.let { MoneyFormatter.formatDisplay(it) } ?: "¥0.00"
        return when (kind) {
            MoneyFlowItemKind.LENT_OUT -> when (subType) {
                MoneyFlowSubType.ADVANCE -> "我替 $who 垫付 $money，对方欠我 $money"
                MoneyFlowSubType.PROXY_PAY -> "我帮 $who 代付 $money，对方欠我 $money"
                else -> "我借给 $who $money"
            }
            MoneyFlowItemKind.BORROWED_IN -> when (subType) {
                MoneyFlowSubType.ADVANCE -> "$who 替我垫付 $money，我欠对方 $money"
                MoneyFlowSubType.PROXY_PAY -> "$who 帮我代付 $money，我欠对方 $money"
                else -> "$who 借给我 $money"
            }
            MoneyFlowItemKind.RECEIVABLE -> {
                val projPart = projectName?.trim()?.takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty()
                val titlePart = title.trim().ifEmpty { subType.label }
                val modePart = if (autoRecordIncome) "到账后计入收入" else "到账后不计入收入"
                "$who$projPart 应付给我「$titlePart」$money（$modePart）"
            }
        }
    }

    /**
     * 第一视角「我」还款 / 收款 / 免除 / 核销的动态自然语言确认文案。
     */
    fun buildSettlementConfirmationSentence(
        contactName: String,
        direction: MoneyFlowItemKind,
        eventType: SettlementEventType,
        amountMinor: Long?,
        remainingAfterMinor: Long?,
        recordAsIncome: Boolean
    ): String {
        val who = contactName.trim().ifEmpty { "对方" }
        val money = amountMinor?.takeIf { it > 0L }?.let { MoneyFormatter.formatDisplay(it) } ?: "¥0.00"
        val tail = when {
            remainingAfterMinor == null -> ""
            remainingAfterMinor <= 0L -> "，将全部结清"
            else -> "，剩余未结 ${MoneyFormatter.formatDisplay(remainingAfterMinor)}"
        }
        return when (direction) {
            MoneyFlowItemKind.LENT_OUT -> when (eventType) {
                SettlementEventType.WAIVER, SettlementEventType.WRITE_OFF ->
                    "我免除 $who 欠款 $money（独立记录，不计入已归还）$tail"
                else -> "$who 还我 $money$tail"
            }
            MoneyFlowItemKind.BORROWED_IN -> when (eventType) {
                SettlementEventType.WAIVER, SettlementEventType.WRITE_OFF ->
                    "$who 免除我欠款 $money（独立记录，不计入已归还）$tail"
                else -> "我还 $who $money$tail"
            }
            MoneyFlowItemKind.RECEIVABLE -> when (eventType) {
                SettlementEventType.WAIVER, SettlementEventType.WRITE_OFF ->
                    "核销 $who 待收款 $money（不虚构实际收入）$tail"
                else -> {
                    val incomeHint = if (recordAsIncome) "，将自动生成一笔 $money 收入账单" else "，仅更新状态不计入收入"
                    "收到 $who 付款 $money$incomeHint$tail"
                }
            }
        }
    }
}
