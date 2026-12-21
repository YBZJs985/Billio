package com.foldledger.app.ui.moneyflow

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.moneyflow.MoneyFlowContactSummary
import com.foldledger.app.core.data.moneyflow.MoneyFlowImageStore
import com.foldledger.app.core.data.moneyflow.MoneyFlowItemSummary
import com.foldledger.app.core.data.moneyflow.MoneyFlowProjectGroup
import com.foldledger.app.core.data.moneyflow.MoneyFlowTimelineEntry
import com.foldledger.app.core.database.entity.MoneyFlowContactKind
import com.foldledger.app.core.database.entity.MoneyFlowItemKind
import com.foldledger.app.core.database.entity.MoneyFlowSettlementEntity
import com.foldledger.app.core.database.entity.SettlementEventType
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.BillioSectionLabel
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerCardLevel
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.foldLedgerCard

internal enum class DetailViewTab(val label: String) {
    ITEMS("往来款项"),
    TIMELINE("时间轴")
}

internal data class ContactDetailCallbacks(
    val onEditContact: () -> Unit,
    val onDeleteContact: () -> Unit,
    val onAddPersonalItem: () -> Unit,
    val onAddReceivableItem: () -> Unit,
    val onAddProject: () -> Unit,
    val onEditProject: (Long) -> Unit,
    val onSettleDirection: (MoneyFlowItemKind, Long?) -> Unit,
    val onWaiveItem: (MoneyFlowItemSummary) -> Unit,
    val onEditItem: (MoneyFlowItemSummary) -> Unit,
    val onAdjustReceivable: (MoneyFlowItemSummary) -> Unit,
    val onDeleteItem: (MoneyFlowItemSummary) -> Unit,
    val onEditSettlement: (MoneyFlowSettlementEntity) -> Unit,
    val onDeleteSettlement: (MoneyFlowSettlementEntity) -> Unit,
    val onPreviewVoucher: (String) -> Unit
)

internal fun LazyListScope.moneyFlowContactDetailItems(
    summary: MoneyFlowContactSummary,
    activeTab: DetailViewTab,
    onSelectTab: (DetailViewTab) -> Unit,
    imageStore: MoneyFlowImageStore?,
    callbacks: ContactDetailCallbacks
) {
    item(key = "detail_header_${summary.contact.id}") {
        ContactDetailHeaderCard(summary, imageStore, callbacks)
    }

    item(key = "detail_tabs_${summary.contact.id}") {
        DetailTabBar(
            activeTab = activeTab,
            itemCount = summary.items.size,
            timelineCount = summary.timeline.size,
            onSelectTab = onSelectTab
        )
    }

    if (activeTab == DetailViewTab.ITEMS) {
        val personalItems = summary.items.filter { it.item.kindType != MoneyFlowItemKind.RECEIVABLE }
        val projectGroups = summary.projectGroups

        if (personalItems.isEmpty() && projectGroups.isEmpty()) {
            item(key = "detail_items_empty_${summary.contact.id}") {
                FoldLedgerCard {
                    Text(
                        text = "还没有与「${summary.contact.name}」的款项记录",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = Colors.InkSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FoldLedgerPrimaryButton(
                            text = "记个人借还",
                            onClick = callbacks.onAddPersonalItem,
                            modifier = Modifier.weight(1f),
                            height = 42.dp
                        )
                        FoldLedgerSecondaryButton(
                            text = "记待收款",
                            onClick = callbacks.onAddReceivableItem,
                            modifier = Modifier.weight(1f),
                            height = 42.dp
                        )
                    }
                }
            }
        }

        if (projectGroups.isNotEmpty()) {
            item(key = "detail_section_commercial_${summary.contact.id}") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    BillioSectionLabel("待收项目")
                    DetailTextLink(text = "+ 新建项目", color = Colors.MoneyFlowReceivableInk, onClick = callbacks.onAddProject)
                }
            }
            projectGroups.forEach { group ->
                item(key = "project_group_${summary.contact.id}_${group.project?.id ?: "direct"}") {
                    ProjectGroupCard(group, imageStore, callbacks)
                }
            }
        }

        if (personalItems.isNotEmpty()) {
            val lentList = personalItems.filter { it.item.kindType == MoneyFlowItemKind.LENT_OUT }
            val borrowedList = personalItems.filter { it.item.kindType == MoneyFlowItemKind.BORROWED_IN }
            if (lentList.isNotEmpty()) {
                item(key = "detail_section_lent_${summary.contact.id}") {
                    BillioSectionLabel("对方欠我")
                }
                item(key = "personal_lent_group_${summary.contact.id}") {
                    MoneyFlowItemsGroupCard(lentList, MoneyFlowItemKind.LENT_OUT, imageStore, callbacks)
                }
            }
            if (borrowedList.isNotEmpty()) {
                item(key = "detail_section_borrowed_${summary.contact.id}") {
                    BillioSectionLabel("我欠对方")
                }
                item(key = "personal_borrowed_group_${summary.contact.id}") {
                    MoneyFlowItemsGroupCard(borrowedList, MoneyFlowItemKind.BORROWED_IN, imageStore, callbacks)
                }
            }
        }
    } else {
        if (summary.timeline.isEmpty()) {
            item(key = "timeline_empty_${summary.contact.id}") {
                FoldLedgerCard {
                    Text(
                        text = "暂无时间轴记录",
                        fontSize = 13.5.sp,
                        color = Colors.InkSecondary
                    )
                }
            }
        } else {
            item(key = "timeline_card_${summary.contact.id}") {
                FoldLedgerCard {
                    summary.timeline.forEachIndexed { idx, entry ->
                        TimelineRow(
                            entry = entry,
                            contactName = summary.contact.name,
                            isLast = idx == summary.timeline.lastIndex,
                            imageStore = imageStore,
                            callbacks = callbacks
                        )
                        if (idx < summary.timeline.lastIndex) {
                            HorizontalDivider(
                                color = Colors.WarmLine,
                                thickness = Workspace.DividerThickness,
                                modifier = Modifier.padding(start = 22.dp, top = 8.dp, bottom = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContactDetailHeaderCard(
    summary: MoneyFlowContactSummary,
    imageStore: MoneyFlowImageStore?,
    callbacks: ContactDetailCallbacks
) {
    val contact = summary.contact
    val primaryKind: MoneyFlowItemKind? = when {
        !summary.hasAnyOpenBalance -> null
        summary.borrowedInRemainingMinor > 0L && summary.lentOutRemainingMinor == 0L && summary.receivableRemainingMinor == 0L -> MoneyFlowItemKind.BORROWED_IN
        summary.receivableRemainingMinor > 0L && summary.lentOutRemainingMinor == 0L && summary.borrowedInRemainingMinor == 0L -> MoneyFlowItemKind.RECEIVABLE
        summary.lentOutRemainingMinor > 0L -> MoneyFlowItemKind.LENT_OUT
        summary.receivableRemainingMinor > 0L -> MoneyFlowItemKind.RECEIVABLE
        else -> MoneyFlowItemKind.BORROWED_IN
    }

    val lanes = buildList {
        if (summary.lentOutTotalMinor > 0L) {
            add(
                DirectionLaneMetrics(
                    kind = MoneyFlowItemKind.LENT_OUT,
                    title = "对方欠我",
                    totalMinor = summary.lentOutTotalMinor,
                    paidMinor = summary.lentOutRepaidMinor,
                    waivedMinor = summary.lentOutWaivedMinor,
                    remainingMinor = summary.lentOutRemainingMinor,
                    ink = Colors.MoneyFlowLentInk,
                    paidLabel = "已还",
                    waivedLabel = "免除",
                    actionLabel = "对方还我",
                    actionTag = "detail_action_repay_lent"
                )
            )
        }
        if (summary.receivableTotalMinor > 0L) {
            add(
                DirectionLaneMetrics(
                    kind = MoneyFlowItemKind.RECEIVABLE,
                    title = "待收款项",
                    totalMinor = summary.receivableTotalMinor,
                    paidMinor = summary.receivableCollectedMinor,
                    waivedMinor = summary.receivableWrittenOffMinor,
                    remainingMinor = summary.receivableRemainingMinor,
                    ink = Colors.MoneyFlowReceivableInk,
                    paidLabel = "已收",
                    waivedLabel = "核销",
                    actionLabel = "确认收款",
                    actionTag = "detail_action_collect_rec"
                )
            )
        }
        if (summary.borrowedInTotalMinor > 0L) {
            add(
                DirectionLaneMetrics(
                    kind = MoneyFlowItemKind.BORROWED_IN,
                    title = "我欠对方",
                    totalMinor = summary.borrowedInTotalMinor,
                    paidMinor = summary.borrowedInRepaidMinor,
                    waivedMinor = summary.borrowedInWaivedMinor,
                    remainingMinor = summary.borrowedInRemainingMinor,
                    ink = Colors.MoneyFlowBorrowedInk,
                    paidLabel = "已还",
                    waivedLabel = "免除",
                    actionLabel = "我还对方",
                    actionTag = "detail_action_repay_borrowed"
                )
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .foldLedgerCard(FoldLedgerCardLevel.Main)
            .moneyFlowCardGlow(primaryKind)
            .padding(Workspace.CardPadding)
            .testTag("contact_detail_header"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 人物信息头：极简排版，无多余胶囊
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MoneyFlowAvatar(
                name = contact.name,
                kind = contact.kindType,
                avatarToken = contact.avatarToken,
                avatarImageId = contact.avatarImageId,
                imageStore = imageStore,
                size = 46.dp
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = contact.name,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Colors.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    if (contact.kindType == MoneyFlowContactKind.CLIENT) add("甲方")
                    if (contact.nickname.isNotBlank()) add(contact.nickname)
                    if (contact.note.isNotBlank()) add(contact.note)
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        fontSize = 12.sp,
                        color = Colors.InkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DetailTextLink(text = "编辑", color = Colors.InkSecondary, onClick = callbacks.onEditContact)
                DetailTextLink(text = "删除", color = Colors.MoneyFlowBorrowedInk, onClick = callbacks.onDeleteContact)
            }
        }

        // 统一余额总览：无嵌套灰盒，仅部分还款时右上角展示圆环
        if (lanes.isNotEmpty()) {
            HorizontalDivider(color = Colors.WarmLine, thickness = Workspace.DividerThickness)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                lanes.forEachIndexed { idx, lane ->
                    if (idx > 0) {
                        HorizontalDivider(color = Colors.WarmLine, thickness = Workspace.DividerThickness)
                    }
                    val settled = lane.paidMinor + lane.waivedMinor
                    val isPartial = lane.totalMinor > 0L && settled > 0L && settled < lane.totalMinor
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(Modifier.size(6.dp).clip(CircleShape).background(lane.ink))
                                Text(
                                    text = lane.title,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Colors.InkSecondary
                                )
                            }
                            Text(
                                text = MoneyFormatter.formatDisplay(lane.remainingMinor),
                                style = TextStyle(
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (lane.remainingMinor > 0L) Colors.InkPrimary else Colors.InkMuted,
                                    fontFeatureSettings = "tnum"
                                )
                            )
                            if (lane.paidMinor > 0L || lane.waivedMinor > 0L) {
                                val detailLine = buildList {
                                    add("总额 ${formatCompactMoney(lane.totalMinor)}")
                                    if (lane.paidMinor > 0L) add("${lane.paidLabel} ${formatCompactMoney(lane.paidMinor)}")
                                    if (lane.waivedMinor > 0L) add("${lane.waivedLabel} ${formatCompactMoney(lane.waivedMinor)}")
                                }.joinToString(" · ")
                                Text(
                                    text = detailLine,
                                    fontSize = 11.5.sp,
                                    color = Colors.InkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (isPartial) {
                                MoneyFlowProgressRing(
                                    paidFraction = (lane.paidMinor.toDouble() / lane.totalMinor).toFloat(),
                                    waivedFraction = (lane.waivedMinor.toDouble() / lane.totalMinor).toFloat(),
                                    paidColor = lane.ink,
                                    size = 36.dp
                                )
                            }
                            if (lane.remainingMinor > 0L) {
                                CompactPrimaryPill(
                                    text = lane.actionLabel,
                                    onClick = { callbacks.onSettleDirection(lane.kind, null) },
                                    testTag = lane.actionTag
                                )
                            } else {
                                Text(
                                    text = "已结清",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Colors.MoneyFlowLentInk
                                )
                            }
                        }
                    }
                }
            }
        }

        // 精简新增入口：两个轻量文字按钮，杜绝满屏椭圆容器
        HorizontalDivider(color = Colors.WarmLine, thickness = Workspace.DividerThickness)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DetailTextLink(text = "+ 记借还", color = Colors.InkPrimary, onClick = callbacks.onAddPersonalItem)
            DetailTextLink(text = "+ 记待收款", color = Colors.MoneyFlowReceivableInk, onClick = callbacks.onAddReceivableItem)
        }
    }
}

private data class DirectionLaneMetrics(
    val kind: MoneyFlowItemKind,
    val title: String,
    val totalMinor: Long,
    val paidMinor: Long,
    val waivedMinor: Long,
    val remainingMinor: Long,
    val ink: Color,
    val paidLabel: String,
    val waivedLabel: String,
    val actionLabel: String,
    val actionTag: String
)

@Composable
private fun DetailTabBar(
    activeTab: DetailViewTab,
    itemCount: Int,
    timelineCount: Int,
    onSelectTab: (DetailViewTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DetailViewTab.entries.forEach { tab ->
            val selected = tab == activeTab
            val count = if (tab == DetailViewTab.ITEMS) itemCount else timelineCount
            val source = remember(tab) { MutableInteractionSource() }
            Column(
                modifier = Modifier
                    .clickable(source, null, role = Role.Tab) { onSelectTab(tab) }
                    .padding(vertical = 4.dp)
                    .testTag("detail_tab_${tab.name.lowercase()}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = "${tab.label} $count",
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) Colors.InkPrimary else Colors.InkMuted
                )
                Box(
                    modifier = Modifier
                        .width(22.dp)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(if (selected) Colors.InkPrimary else Colors.CanvasBg)
                )
            }
        }
    }
}

@Composable
private fun ProjectGroupCard(
    group: MoneyFlowProjectGroup,
    imageStore: MoneyFlowImageStore?,
    callbacks: ContactDetailCallbacks
) {
    val hasOpen = group.totalRemainingMinor > 0L
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .foldLedgerCard(FoldLedgerCardLevel.Main)
            .moneyFlowCardGlow(if (hasOpen) MoneyFlowItemKind.RECEIVABLE else null)
            .padding(Workspace.CardPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = group.project?.name ?: "直接待收款",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Colors.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "剩 ${formatCompactMoney(group.totalRemainingMinor)} / 共 ${formatCompactMoney(group.totalPrincipalMinor)}",
                    fontSize = 12.sp,
                    color = Colors.InkSecondary
                )
            }
            if (group.project != null) {
                DetailTextLink(
                    text = "改名",
                    color = Colors.InkSecondary,
                    onClick = { callbacks.onEditProject(group.project.id) }
                )
            }
        }

        group.items.forEachIndexed { idx, summary ->
            HorizontalDivider(color = Colors.WarmLine, thickness = Workspace.DividerThickness)
            ItemInnerContent(summary, imageStore, callbacks)
        }
    }
}

@Composable
private fun MoneyFlowItemsGroupCard(
    items: List<MoneyFlowItemSummary>,
    kind: MoneyFlowItemKind,
    imageStore: MoneyFlowImageStore?,
    callbacks: ContactDetailCallbacks
) {
    val hasOpen = items.any { it.remainingMinor > 0L && !it.status.isClosed }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .foldLedgerCard(FoldLedgerCardLevel.Main)
            .moneyFlowCardGlow(if (hasOpen) kind else null)
            .padding(Workspace.CardPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items.forEachIndexed { idx, summary ->
            if (idx > 0) {
                HorizontalDivider(color = Colors.WarmLine, thickness = Workspace.DividerThickness)
            }
            ItemInnerContent(summary, imageStore, callbacks)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemInnerContent(
    summary: MoneyFlowItemSummary,
    imageStore: MoneyFlowImageStore?,
    callbacks: ContactDetailCallbacks
) {
    val item = summary.item
    val kind = item.kindType
    val barInk = when (kind) {
        MoneyFlowItemKind.LENT_OUT -> Colors.MoneyFlowLentInk
        MoneyFlowItemKind.BORROWED_IN -> Colors.MoneyFlowBorrowedInk
        MoneyFlowItemKind.RECEIVABLE -> Colors.MoneyFlowReceivableInk
    }
    val titleText = item.title.ifBlank { item.subType.label }
    val dueText = formatDueCountdown(item.dueDay, summary.daysUntilDue)
    val settledSum = summary.paidMinor + summary.waivedMinor
    val isPartial = !item.isCancelled && item.principalMinor > 0L && settledSum > 0L && settledSum < item.principalMinor

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("mf_item_card_${item.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = titleText,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Colors.InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = summary.status.displayLabel(kind),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = statusSemanticInk(summary.status),
                        maxLines = 1
                    )
                }
                val metaLine = buildList {
                    add(formatEpochDateShort(item.occurredAtEpochMs))
                    if (dueText != null && !summary.status.isClosed) add(dueText)
                    if (isPartial) add("原 ${formatCompactMoney(item.principalMinor)}")
                }.joinToString(" · ")
                Text(
                    text = metaLine,
                    fontSize = 11.5.sp,
                    color = Colors.InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (summary.remainingMinor > 0L) {
                        MoneyFormatter.formatDisplay(summary.remainingMinor)
                    } else {
                        MoneyFormatter.formatDisplay(item.principalMinor)
                    },
                    style = TextStyle(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (summary.remainingMinor > 0L) Colors.InkPrimary else Colors.InkMuted,
                        fontFeatureSettings = "tnum"
                    )
                )
                if (isPartial) {
                    MoneyFlowProgressRing(
                        paidFraction = summary.paidFraction,
                        waivedFraction = summary.waivedFraction,
                        paidColor = barInk,
                        size = 32.dp
                    )
                }
            }
        }

        if (item.note.isNotBlank() || item.voucherImageId.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (item.note.isNotBlank()) {
                    Text(
                        text = item.note,
                        fontSize = 12.sp,
                        color = Colors.InkSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (item.voucherImageId.isNotBlank()) {
                    MoneyFlowVoucherThumbnail(
                        imageId = item.voucherImageId,
                        imageStore = imageStore,
                        onClick = { callbacks.onPreviewVoucher(item.voucherImageId) },
                        size = 40.dp
                    )
                }
            }
        }

        // 极简文字操作行，无多余边框椭圆胶囊
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (!summary.status.isClosed && summary.remainingMinor > 0L) {
                DetailTextLink(
                    text = kind.settlementActionLabel,
                    color = barInk,
                    bold = true,
                    onClick = { callbacks.onSettleDirection(kind, item.id) },
                    testTag = "item_settle_${item.id}"
                )
                DetailTextLink(
                    text = if (kind == MoneyFlowItemKind.RECEIVABLE) "核销" else "免除",
                    color = Colors.InkSecondary,
                    onClick = { callbacks.onWaiveItem(summary) }
                )
            }
            if (kind == MoneyFlowItemKind.RECEIVABLE) {
                DetailTextLink(
                    text = if (item.isCancelled) "恢复" else "调额",
                    color = Colors.InkSecondary,
                    onClick = { callbacks.onAdjustReceivable(summary) }
                )
            }
            DetailTextLink(text = "编辑", color = Colors.InkSecondary, onClick = { callbacks.onEditItem(summary) })
            DetailTextLink(text = "删除", color = Colors.MoneyFlowBorrowedInk, onClick = { callbacks.onDeleteItem(summary) })
        }
    }
}

@Composable
private fun TimelineRow(
    entry: MoneyFlowTimelineEntry,
    contactName: String,
    isLast: Boolean,
    imageStore: MoneyFlowImageStore?,
    callbacks: ContactDetailCallbacks
) {
    val dotColor = when (entry) {
        is MoneyFlowTimelineEntry.ItemCreated -> when (entry.summary.item.kindType) {
            MoneyFlowItemKind.LENT_OUT -> Colors.MoneyFlowLentInk
            MoneyFlowItemKind.BORROWED_IN -> Colors.MoneyFlowBorrowedInk
            MoneyFlowItemKind.RECEIVABLE -> Colors.MoneyFlowReceivableInk
        }
        is MoneyFlowTimelineEntry.SettlementRecorded -> when (entry.settlement.eventKind) {
            SettlementEventType.WAIVER, SettlementEventType.WRITE_OFF -> Colors.MoneyFlowWaivedInk
            SettlementEventType.RECEIPT -> Colors.MoneyFlowReceivableInk
            SettlementEventType.REPAYMENT -> if (entry.settlement.directionType == MoneyFlowItemKind.LENT_OUT) Colors.MoneyFlowLentInk else Colors.MoneyFlowBorrowedInk
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 5.dp)
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
            if (!isLast) {
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .width(1.5.dp)
                        .height(30.dp)
                        .background(Colors.WarmLine)
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            when (entry) {
                is MoneyFlowTimelineEntry.ItemCreated -> {
                    val item = entry.summary.item
                    val headline = when (item.kindType) {
                        MoneyFlowItemKind.LENT_OUT -> "借给 $contactName ${MoneyFormatter.formatDisplay(item.principalMinor)}"
                        MoneyFlowItemKind.BORROWED_IN -> "$contactName 借给我 ${MoneyFormatter.formatDisplay(item.principalMinor)}"
                        MoneyFlowItemKind.RECEIVABLE -> {
                            val t = item.title.ifBlank { item.subType.label }
                            "待收「$t」${MoneyFormatter.formatDisplay(item.principalMinor)}"
                        }
                    }
                    Text(headline, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Colors.InkPrimary)
                    Text(
                        text = buildList {
                            add(formatEpochDateTime(item.occurredAtEpochMs))
                            entry.summary.projectName?.let { add(it) }
                            if (item.isCancelled) add("已取消")
                        }.joinToString(" · "),
                        fontSize = 11.5.sp,
                        color = Colors.InkMuted
                    )
                    if (item.note.isNotBlank()) {
                        Text(item.note, fontSize = 12.sp, color = Colors.InkSecondary)
                    }
                    if (item.voucherImageId.isNotBlank()) {
                        MoneyFlowVoucherThumbnail(
                            imageId = item.voucherImageId,
                            imageStore = imageStore,
                            onClick = { callbacks.onPreviewVoucher(item.voucherImageId) },
                            size = 40.dp
                        )
                    }
                }
                is MoneyFlowTimelineEntry.SettlementRecorded -> {
                    val s = entry.settlement
                    val headline = when (s.eventKind) {
                        SettlementEventType.WAIVER -> if (s.directionType == MoneyFlowItemKind.LENT_OUT) {
                            "免除 $contactName ${MoneyFormatter.formatDisplay(s.amountMinor)}"
                        } else {
                            "$contactName 免除 ${MoneyFormatter.formatDisplay(s.amountMinor)}"
                        }
                        SettlementEventType.WRITE_OFF -> "核销 ${MoneyFormatter.formatDisplay(s.amountMinor)}"
                        SettlementEventType.RECEIPT -> "收到 ${MoneyFormatter.formatDisplay(s.amountMinor)}"
                        SettlementEventType.REPAYMENT -> if (s.directionType == MoneyFlowItemKind.LENT_OUT) {
                            "$contactName 还我 ${MoneyFormatter.formatDisplay(s.amountMinor)}"
                        } else {
                            "我还 $contactName ${MoneyFormatter.formatDisplay(s.amountMinor)}"
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = headline,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Colors.InkPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        if (s.linkedTransactionId != null) {
                            Text("已入账", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Colors.MoneyFlowLentInk)
                        }
                    }
                    Text(
                        text = formatEpochDateTime(s.occurredAtEpochMs),
                        fontSize = 11.5.sp,
                        color = Colors.InkMuted
                    )
                    if (s.note.isNotBlank()) {
                        Text(s.note, fontSize = 12.sp, color = Colors.InkSecondary)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (s.voucherImageId.isNotBlank()) {
                            MoneyFlowVoucherThumbnail(
                                imageId = s.voucherImageId,
                                imageStore = imageStore,
                                onClick = { callbacks.onPreviewVoucher(s.voucherImageId) },
                                size = 38.dp
                            )
                        }
                        DetailTextLink(text = "编辑", color = Colors.InkSecondary, onClick = { callbacks.onEditSettlement(s) })
                        DetailTextLink(text = "删除", color = Colors.MoneyFlowBorrowedInk, onClick = { callbacks.onDeleteSettlement(s) })
                    }
                }
            }
        }
    }
}

@Composable
internal fun DetailTextLink(
    text: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    bold: Boolean = false,
    testTag: String? = null
) {
    val source = remember(text) { MutableInteractionSource() }
    Text(
        text = text,
        fontSize = 12.5.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
        color = color,
        modifier = modifier
            .clickable(source, null, role = Role.Button, onClick = onClick)
            .padding(vertical = 3.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    )
}

@Composable
internal fun CompactPrimaryPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    val source = remember(text) { MutableInteractionSource() }
    Box(
        modifier = modifier
            .heightIn(min = 32.dp)
            .clip(Workspace.PillShape)
            .background(Colors.InkPrimary)
            .clickable(source, null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 6.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = Colors.SheetSurface
        )
    }
}

@Composable
internal fun CompactOutlineAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    danger: Boolean = false
) {
    val source = remember(text) { MutableInteractionSource() }
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = if (danger) Colors.MoneyFlowBorrowedInk else Colors.InkSecondary,
        modifier = modifier
            .clickable(source, null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp)
    )
}
