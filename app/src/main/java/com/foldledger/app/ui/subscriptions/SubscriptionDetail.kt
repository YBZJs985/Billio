package com.foldledger.app.ui.subscriptions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.data.subscriptions.SubscriptionCycle
import com.foldledger.app.core.data.subscriptions.SubscriptionStatus
import com.foldledger.app.core.data.subscriptions.cycleType
import com.foldledger.app.core.data.subscriptions.dueDate
import com.foldledger.app.core.data.subscriptions.parseReminderDays
import com.foldledger.app.core.data.subscriptions.statusType
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.SubscriptionRenewalEntity
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.core.designsystem.SubscriptionStatusTokens
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.BillioEditorialKeyValueRow
import com.foldledger.app.ui.components.BillioEditorialMoney
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.FoldLedgerConfirmDialog
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerPanelActions
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerTextAction
import com.foldledger.app.ui.components.FoldLedgerVisualBar
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewIconKey
import java.time.LocalDate

@Composable
internal fun SubscriptionDetail(
    row: SubscriptionEntity,
    today: LocalDate,
    model: SubscriptionViewModel,
    events: List<SubscriptionRenewalEntity>,
    categories: List<PreviewCategory>,
    open: Boolean = true
) {
    val issue by model.issue.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    var action by rememberSaveable(row.id) { mutableStateOf("") }

    val kind = resolveDueKind(row, today)
    val days = row.dueDate.toEpochDay() - today.toEpochDay()
    val spanDays = remember(row.cycle, row.customDays) {
        when (row.cycleType) {
            SubscriptionCycle.WEEK -> 7L
            SubscriptionCycle.MONTH -> 30L
            SubscriptionCycle.QUARTER -> 91L
            SubscriptionCycle.HALF_YEAR -> 182L
            SubscriptionCycle.YEAR -> 365L
            SubscriptionCycle.CUSTOM -> (row.customDays ?: 30).toLong().coerceAtLeast(1L)
        }
    }
    val progress = if (!row.statusType.scheduled) 0f
    else ((spanDays - days.coerceAtLeast(0L)).toFloat() / spanDays.toFloat()).coerceIn(0f, 1f)

    val paidEvents = remember(events) { events.filter { !it.skipped && it.paidMinor != null } }
    val totalPaid = remember(paidEvents) { paidEvents.sumOf { it.paidMinor ?: 0L } }
    val lastPaidDate = remember(paidEvents) { paidEvents.firstOrNull()?.paidDay?.let { LocalDate.ofEpochDay(it) } }
    val catName = remember(row.primaryCategoryId, categories) {
        categories.firstOrNull { it.id == row.primaryCategoryId }?.name ?: "未分类"
    }
    val remindLabel = remember(row.reminderDays) {
        val offsets = parseReminderDays(row.reminderDays).orEmpty().sortedDescending()
        when {
            offsets.isEmpty() -> "关闭提醒"
            offsets == listOf(0) -> "当天提醒"
            else -> {
                val nonZero = offsets.filter { it > 0 }
                val hasZero = 0 in offsets
                val parts = buildList {
                    if (nonZero.isNotEmpty()) add("提前 ${nonZero.joinToString("、")} 天")
                    if (hasZero) add("当天")
                }
                parts.joinToString(" / ")
            }
        }
    }
    val progressColor = when (kind) {
        SubscriptionDueKind.OVERDUE -> Colors.WarmDangerInk
        SubscriptionDueKind.TODAY, SubscriptionDueKind.SOON -> Colors.AccentYellow
        else -> Colors.WarmInk
    }
    val cycleUnit = cycleDisplayLabel(row.cycleType, row.customDays)
    val monthlyEq = remember(row.expectedMinor, row.cycle, row.customDays) {
        if (row.cycleType == SubscriptionCycle.MONTH) null
        else "折合 ${MoneyFormatter.formatDisplay(subscriptionMonthlyEquivalentMinor(row))}/月"
    }

    val heroAndCycleSection: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SubscriptionBadge(
                    iconSourceType = row.iconSourceType,
                    brandId = row.brandId,
                    customImageId = row.customImageId,
                    fallbackIconKey = row.iconKey,
                    label = row.name,
                    brandRegistry = model.brandRegistry,
                    customImageStore = model.customImageStore,
                    size = 54.dp
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = row.name,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = Colors.WarmInk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SubscriptionStatusPill(duePillText(row, today), kind.toPillTone())
                        SubscriptionStatusPill(
                            if (row.autoRenew) "自动续费" else "手动续费",
                            SubscriptionPillTone.AUTO_TAG
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BillioEditorialMoney(
                    amountMinor = row.expectedMinor,
                    color = Colors.WarmInk,
                    decimalColor = Colors.WarmInk.copy(alpha = 0.85f),
                    integerSize = 34.sp,
                    decimalSize = 20.sp,
                    symbolSize = 21.sp,
                    unitSuffix = cycleUnit,
                    unitColor = Colors.WarmMutedInk,
                    unitSize = 13.5.sp
                )
                if (monthlyEq != null) {
                    Text(
                        text = monthlyEq,
                        style = TextStyle(
                            fontSize = 12.sp,
                            color = Colors.WarmMutedInk,
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
            }

            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                FoldLedgerVisualBar(
                    segments = listOf(
                        progress to progressColor,
                        (1f - progress).coerceAtLeast(0f) to SubscriptionStatusTokens.progressTrack
                    ),
                    height = 7.dp,
                    animationKey = row.id to progress
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = lastPaidDate?.let { "上次续费 ${formatMd(it)}" } ?: "起始 ${formatMd(LocalDate.ofEpochDay(row.startDay))}",
                        style = TextStyle(fontSize = 11.5.sp, color = Colors.WarmMutedInk, fontFeatureSettings = "tnum")
                    )
                    Text(
                        text = if (row.statusType.scheduled) "到期 ${formatYmdCn(row.dueDate)}" else "未排期",
                        style = TextStyle(fontSize = 11.5.sp, color = Colors.WarmMutedInk, fontFeatureSettings = "tnum")
                    )
                }
                val statusHint = when {
                    !row.statusType.scheduled -> if (row.statusType == SubscriptionStatus.PAUSED) "已暂停跟踪（服务商仍可能扣费）" else "已停止"
                    kind == SubscriptionDueKind.OVERDUE -> "尚未确认扣款"
                    kind == SubscriptionDueKind.TODAY -> "今日到期 · 确认后记账"
                    else -> null
                }
                if (statusHint != null) {
                    Text(
                        text = statusHint,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (kind == SubscriptionDueKind.OVERDUE) Colors.WarmSecondaryInk else Colors.WarmInk
                    )
                }
            }

            if (row.statusType.scheduled) {
                FoldLedgerPrimaryButton(
                    text = "确认续费",
                    onClick = { model.clearError(); action = "renew" },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    val metricsAndConfigSection: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("累计实付", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = Colors.WarmInk)
                Text(
                    text = "${paidEvents.size} 次",
                    style = TextStyle(fontSize = 12.sp, color = Colors.WarmMutedInk, fontFeatureSettings = "tnum")
                )
            }
            BillioEditorialMoney(
                amountMinor = totalPaid,
                color = Colors.WarmInk,
                decimalColor = Colors.WarmInk.copy(alpha = 0.8f),
                integerSize = 24.sp,
                decimalSize = 15.sp,
                symbolSize = 16.sp
            )
            Spacer(Modifier.height(4.dp))
            HorizontalDivider(thickness = Workspace.DividerThickness, color = Colors.WarmLine)
            BillioEditorialKeyValueRow(
                label = "记账分类",
                value = catName,
                iconKey = PreviewIconKey.GRID,
                showBottomDivider = true
            )
            BillioEditorialKeyValueRow(
                label = "续费提醒",
                value = remindLabel,
                iconKey = PreviewIconKey.BELL,
                showBottomDivider = false
            )
            if (row.note.isNotBlank()) {
                Text(
                    text = row.note,
                    fontSize = 13.sp,
                    color = Colors.WarmSecondaryInk,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .clip(Workspace.ControlShape)
                        .background(Colors.WarmSoftSurface)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }
    }

    val historyAndActionsSection: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("历史续费", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = Colors.WarmInk)
                if (events.isNotEmpty()) {
                    Text(
                        text = "${events.size} 条",
                        style = TextStyle(fontSize = 12.sp, color = Colors.WarmMutedInk, fontFeatureSettings = "tnum")
                    )
                }
            }
            if (events.isEmpty()) {
                Text(
                    text = "暂无续费记录",
                    fontSize = 13.sp,
                    color = Colors.WarmMutedInk,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    events.forEachIndexed { idx, event ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (idx == 0) Colors.AccentYellow else SubscriptionStatusTokens.axisLaterDot)
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                val dateText = if (event.skipped) formatYmdCn(LocalDate.ofEpochDay(event.dueDay))
                                else formatYmdCn(LocalDate.ofEpochDay(requireNotNull(event.paidDay)))
                                val tagText = when {
                                    event.skipped -> "已跳过"
                                    event.transactionId != null -> "已记账"
                                    else -> "未关联账单"
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = dateText,
                                        style = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Colors.WarmInk, fontFeatureSettings = "tnum")
                                    )
                                    SubscriptionStatusPill(tagText, SubscriptionPillTone.AUTO_TAG)
                                }
                                if (!event.skipped && event.paidMinor != null && event.paidMinor != event.expectedMinor) {
                                    Text(
                                        text = "原预计 ${MoneyFormatter.formatDisplay(event.expectedMinor)}",
                                        style = TextStyle(fontSize = 11.5.sp, color = Colors.WarmMutedInk, fontFeatureSettings = "tnum")
                                    )
                                }
                            }
                            if (!event.skipped && event.paidMinor != null) {
                                Text(
                                    text = MoneyFormatter.formatDisplay(event.paidMinor),
                                    style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Colors.WarmInk, fontFeatureSettings = "tnum")
                                )
                            }
                        }
                        if (idx < events.lastIndex) {
                            HorizontalDivider(thickness = Workspace.DividerThickness, color = Colors.WarmLine)
                        }
                    }
                }
            }

            HorizontalDivider(thickness = Workspace.DividerThickness, color = Colors.WarmLine)

            FoldLedgerPanelActions {
                FoldLedgerSecondaryButton("编辑", { model.edit(row) }, enabled = !busy, modifier = Modifier.weight(1f))
                if (row.statusType.scheduled) {
                    FoldLedgerSecondaryButton("暂停跟踪", { model.updateStatus(row, SubscriptionStatus.PAUSED) }, enabled = !busy, modifier = Modifier.weight(1f))
                } else {
                    FoldLedgerSecondaryButton("恢复", { model.updateStatus(row, SubscriptionStatus.ACTIVE) }, enabled = !busy, modifier = Modifier.weight(1f))
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                if (row.statusType.scheduled) {
                    FoldLedgerTextAction("跳过一期", { model.clearError(); action = "skip" }, enabled = !busy)
                } else {
                    Spacer(Modifier.size(1.dp))
                }
                FoldLedgerTextAction("删除订阅", { model.clearError(); action = "delete" }, enabled = !busy, danger = true)
            }
        }
    }

    FoldLedgerModalContainer(
        onDismissRequest = { if (!busy) model.select(null) },
        size = OverlaySize.SUBSCRIPTION_EDITOR,
        open = open,
        showDragHandle = true,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
    ) {
        FoldLedgerModalHeader(title = "订阅详情", onClose = { if (!busy) model.select(null) })
        if (issue != null && action.isEmpty()) {
            Text(issue.orEmpty(), color = Colors.WarmDangerInk, fontSize = 13.sp)
        }
        BoxWithConstraints(Modifier.weight(1f, fill = false).fillMaxWidth()) {
            if (maxWidth >= 560.dp) {
                val leftScroll = rememberScrollState()
                val rightScroll = rememberScrollState()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        Modifier
                            .weight(1.04f)
                            .flScrollEdgeEffect(
                                scrollState = leftScroll,
                                sides = FLScrollEdgeSides.BottomOnly,
                                fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                                blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                            )
                            .verticalScroll(leftScroll)
                            .padding(top = 6.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        heroAndCycleSection()
                    }
                    VerticalDivider(
                        thickness = Workspace.DividerThickness,
                        color = Colors.WarmLine,
                        modifier = Modifier.heightIn(min = 240.dp)
                    )
                    Column(
                        Modifier
                            .weight(1f)
                            .flScrollEdgeEffect(
                                scrollState = rightScroll,
                                sides = FLScrollEdgeSides.BottomOnly,
                                fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                                blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                            )
                            .verticalScroll(rightScroll)
                            .padding(top = 6.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        metricsAndConfigSection()
                        HorizontalDivider(thickness = Workspace.DividerThickness, color = Colors.WarmLine)
                        historyAndActionsSection()
                    }
                }
            } else {
                val singleScroll = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .flScrollEdgeEffect(
                            scrollState = singleScroll,
                            sides = FLScrollEdgeSides.BottomOnly,
                            fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                            blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                        )
                        .verticalScroll(singleScroll)
                        .padding(top = 8.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    heroAndCycleSection()
                    HorizontalDivider(thickness = Workspace.DividerThickness, color = Colors.WarmLine)
                    metricsAndConfigSection()
                    HorizontalDivider(thickness = Workspace.DividerThickness, color = Colors.WarmLine)
                    historyAndActionsSection()
                }
            }
        }
    }

    FoldLedgerRetainedOverlay(if (open && action == "renew") Unit else null) { _, renewOpen ->
        val closeRenew = {
            if (!busy) {
                action = ""
                model.clearError()
            }
        }
        SubscriptionRenewalSheet(
            row = row,
            today = today,
            categories = categories,
            model = model,
            busy = busy,
            issue = issue,
            open = renewOpen,
            onBack = closeRenew,
            dismiss = closeRenew
        )
    }

    FoldLedgerRetainedOverlay(if (open && (action == "delete" || action == "skip")) action else null) { mode, dialogOpen ->
        val deleting = mode == "delete"
        FoldLedgerConfirmDialog(
            title = if (deleting) "删除订阅" else "跳过一期",
            message = if (deleting) "只从 Billio 移除订阅、续费历史和提醒。保留已记账的消费，服务商仍可能扣费。"
            else "到期日将推进一个周期，当前这期不会生成账单。",
            confirmText = if (deleting) "删除" else "确认跳过",
            open = dialogOpen,
            onDismiss = { if (!busy) action = "" },
            confirmEnabled = !busy,
            destructive = deleting,
            onConfirm = {
                if (deleting) model.delete(row) { action = "" }
                else model.skip(row) { action = "" }
            },
            previewContent = if (issue == null) null else ({ Text(issue.orEmpty(), color = Colors.WarmDangerInk, fontSize = 13.sp) })
        )
    }
}
