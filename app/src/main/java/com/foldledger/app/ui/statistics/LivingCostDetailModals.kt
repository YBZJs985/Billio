package com.foldledger.app.ui.statistics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.cost.LivingCostEngine
import com.foldledger.app.core.data.cost.LivingCostReport
import com.foldledger.app.core.data.cost.LivingCostSubscriptionRow
import com.foldledger.app.core.data.cost.TxCostBucket
import com.foldledger.app.core.database.entity.CostNecessity
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerCardLevel
import com.foldledger.app.ui.components.FoldLedgerDetailRow
import com.foldledger.app.ui.components.FoldLedgerMetricTile
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerSelectionRow
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTextAction
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.FoldLedgerVisualBar
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens

internal sealed interface LivingCostDetailTarget {
    data object Formula : LivingCostDetailTarget
    data object Recurring : LivingCostDetailTarget
    data object OneOff : LivingCostDetailTarget
    data class Category(val categoryId: Long) : LivingCostDetailTarget

    companion object {
        val Saver: Saver<LivingCostDetailTarget?, String> = Saver(
            save = { target ->
                when (target) {
                    null -> ""
                    Formula -> "F"
                    Recurring -> "R"
                    OneOff -> "O"
                    is Category -> "C:${target.categoryId}"
                }
            },
            restore = { saved ->
                when {
                    saved == "F" -> Formula
                    saved == "R" -> Recurring
                    saved == "O" -> OneOff
                    saved.startsWith("C:") -> saved.removePrefix("C:").toLongOrNull()?.let { Category(it) }
                    else -> null
                }
            }
        )
    }
}

@Composable
internal fun LivingCostDetailModal(
    target: LivingCostDetailTarget,
    report: LivingCostReport,
    open: Boolean,
    onDismiss: () -> Unit,
    onToggleAllOneOff: () -> Unit,
    onToggleSingleOneOff: (Long, Boolean) -> Unit,
    onCycleCategoryNecessity: (Long, CostNecessity) -> Unit,
    onToggleCategoryRecurring: (Long, Boolean) -> Unit,
    onCycleTransactionNecessity: (Long, CostNecessity) -> Unit
) {
    val category = if (target is LivingCostDetailTarget.Category) {
        report.categories.firstOrNull { it.categoryId == target.categoryId }
    } else null

    val title = when (target) {
        LivingCostDetailTarget.Formula -> "计算口径"
        LivingCostDetailTarget.Recurring -> "固定支出"
        LivingCostDetailTarget.OneOff -> "一次性大额"
        is LivingCostDetailTarget.Category -> "${category?.name ?: "分类"}明细"
    }

    FoldLedgerModalContainer(
        onDismissRequest = onDismiss,
        size = OverlaySize.WORKSPACE,
        open = open
    ) {
        FoldLedgerModalHeader(title = title, onClose = onDismiss)
        key(target) {
            val detailScroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .flScrollEdgeEffect(
                        scrollState = detailScroll,
                        sides = FLScrollEdgeSides.BottomOnly,
                        fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                        blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                    )
                    .verticalScroll(detailScroll)
                    .testTag("living_cost_detail_body"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (target) {
                    LivingCostDetailTarget.Formula -> FormulaDetailBody(report)
                    LivingCostDetailTarget.Recurring -> RecurringDetailBody(report)
                    LivingCostDetailTarget.OneOff -> OneOffDetailBody(
                        report = report,
                        onToggleAllOneOff = onToggleAllOneOff,
                        onToggleSingleOneOff = onToggleSingleOneOff
                    )
                    is LivingCostDetailTarget.Category -> {
                        if (category != null) {
                            CategoryDetailBody(
                                category = category,
                                totalDailyMinor = report.totalDailyMinor,
                                periodDays = report.periodDays,
                                onCycleCategoryNecessity = { onCycleCategoryNecessity(category.categoryId, category.necessity) },
                                onToggleCategoryRecurring = { onToggleCategoryRecurring(category.categoryId, category.isDefaultRecurring) },
                                onCycleTransactionNecessity = onCycleTransactionNecessity
                            )
                        } else {
                            Text("当前时间范围内暂无该分类记录", fontSize = 13.sp, color = RedesignTokens.InkSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormulaDetailBody(report: LivingCostReport) {
    val hasIncludedShock = report.oneOffItems.any { it.included }
    val totalOneOff = report.isolatedOneOffSumMinor + report.includedOneOffSumMinor

    // Visual equation card: Fixed + Variable = Daily
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FoldLedgerWorkspaceTokens.TileShape)
            .background(FoldLedgerColors.SubtleRowSurface)
            .border(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.CardBorderLight, FoldLedgerWorkspaceTokens.TileShape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FoldLedgerMetricTile(
                label = "固定/天",
                value = MoneyFormatter.formatDisplay(report.fixedDailyMinor),
                modifier = Modifier.weight(1f),
                dotColor = FoldLedgerColors.CostFixedInk
            )
            Text("+", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = RedesignTokens.InkMuted)
            FoldLedgerMetricTile(
                label = "日常/天",
                value = MoneyFormatter.formatDisplay(report.variableDailyMinor),
                modifier = Modifier.weight(1f),
                dotColor = FoldLedgerColors.AccentYellow
            )
            Text("=", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = RedesignTokens.InkMuted)
            FoldLedgerMetricTile(
                label = "总计/天",
                value = MoneyFormatter.formatDisplay(report.totalDailyMinor),
                modifier = Modifier.weight(1f),
                dotColor = FoldLedgerColors.TintBlueInk
            )
        }
        FoldLedgerVisualBar(
            segments = listOf(
                report.fixedDailyMinor.toFloat() to FoldLedgerColors.CostFixedInk,
                report.variableDailyMinor.toFloat() to FoldLedgerColors.AccentYellow
            ),
            height = 7.dp,
            animationKey = report.fixedDailyMinor to report.variableDailyMinor
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FoldLedgerWorkspaceTokens.TileShape)
            .background(FoldLedgerColors.SheetSurface)
            .border(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.CardBorderLight, FoldLedgerWorkspaceTokens.TileShape)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        FoldLedgerDetailRow(
            title = "统计区间",
            subtitle = "${report.startDate} 至 ${report.endDate}",
            value = "${report.periodDays}天 · ${report.txCount}笔",
            iconKey = PreviewIconKey.CALENDAR,
            tint = FoldLedgerTint.BLUE
        )
        HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
        FoldLedgerDetailRow(
            title = "折合月均",
            subtitle = "日均 × 365 ÷ 12",
            value = MoneyFormatter.formatDisplay(report.totalMonthlyMinor),
            iconKey = PreviewIconKey.STATS,
            tint = FoldLedgerTint.GOLD
        )
        HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
        FoldLedgerDetailRow(
            title = "订阅去重",
            subtitle = "已记账续费按周期折算不重计",
            value = "${report.deduplicatedSubCount}笔 · ${MoneyFormatter.formatDisplay(report.deduplicatedSubMinor)}",
            iconKey = PreviewIconKey.SUBSCRIPTIONS,
            tint = FoldLedgerTint.VIOLET
        )
        HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
        FoldLedgerDetailRow(
            title = "大额隔离门槛",
            subtitle = if (hasIncludedShock) "当前已计入大额" else "已自动排除大额干扰",
            value = "≥ ${MoneyFormatter.formatDisplay(report.oneOffThresholdMinor)}",
            pillText = if (report.oneOffItems.isNotEmpty()) "${report.oneOffItems.size}笔" else null,
            pillTint = FoldLedgerTint.AMBER,
            iconKey = PreviewIconKey.FILTER,
            tint = FoldLedgerTint.AMBER
        )
        if (totalOneOff > 0L) {
            HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
            FoldLedgerDetailRow(
                title = "大额合计",
                value = MoneyFormatter.formatDisplay(totalOneOff),
                iconKey = PreviewIconKey.SPARKLE,
                tint = FoldLedgerTint.CORAL
            )
        }
    }
}

@Composable
private fun RecurringDetailBody(report: LivingCostReport) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricInsetBox("每月固定支出", MoneyFormatter.formatDisplay(report.fixedMonthlyMinor), Modifier.weight(1f))
        MetricInsetBox("全年固定支出", MoneyFormatter.formatDisplay(report.fixedYearlyMinor), Modifier.weight(1f))
    }
    FoldLedgerCard(level = FoldLedgerCardLevel.Inset) {
        DetailMutedLine("已合并 ${report.deduplicatedSubCount} 笔已记账续费（${MoneyFormatter.formatDisplay(report.deduplicatedSubMinor)}），不重复计入。")
    }
    if (report.subRows.isNotEmpty()) {
        Text(
            "活跃订阅（${report.subRows.size} 项 · 当前 ${MoneyFormatter.formatDisplay(report.subMonthlyTotal)}/月）",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = RedesignTokens.InkSecondary
        )
        report.subRows.forEach { s ->
            TraceRowCard(
                title = s.name,
                subtitle = formatSubscriptionCostSubtitle(s, report.periodDays),
                amountText = "${MoneyFormatter.formatDisplay(s.monthlyMinor)}/月"
            )
        }
    }
    if (report.recurringTransactions.isNotEmpty()) {
        var showAllRecurring by rememberSaveable { mutableStateOf(false) }
        val limit = if (showAllRecurring) report.recurringTransactions.size else 24
        Text(
            "周期固定账单（${report.recurringTransactions.size} 笔 · 折算 ${MoneyFormatter.formatDisplay(report.recurringTxDailyMinor)}/天）",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = RedesignTokens.InkSecondary
        )
        report.recurringTransactions.take(limit).forEach { (catName, item) ->
            val subLabel = listOfNotNull(item.localDate.toString(), catName, item.subCategoryName).joinToString(" · ")
            TraceRowCard(
                title = item.transaction.note.ifBlank { item.subCategoryName ?: catName },
                subtitle = subLabel,
                amountText = MoneyFormatter.formatDisplay(item.transaction.amountMinor)
            )
        }
        if (!showAllRecurring && report.recurringTransactions.size > 24) {
            FoldLedgerTextAction(
                text = "查看全部剩余 ${report.recurringTransactions.size - 24} 笔",
                onClick = { showAllRecurring = true },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun OneOffDetailBody(
    report: LivingCostReport,
    onToggleAllOneOff: () -> Unit,
    onToggleSingleOneOff: (Long, Boolean) -> Unit
) {
    val allIncluded = report.oneOffItems.isNotEmpty() && report.oneOffItems.all { it.included }
    FoldLedgerCard(level = FoldLedgerCardLevel.Inset) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("全部计入日常估算", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = RedesignTokens.InkPrimary)
                Text("单笔 ≥ ${MoneyFormatter.formatDisplay(report.oneOffThresholdMinor)} 自动识别", fontSize = 11.5.sp, color = RedesignTokens.InkMuted)
            }
            LivingCostSwitch(checked = allIncluded, onToggle = onToggleAllOneOff)
        }
    }
    report.oneOffItems.forEach { item ->
        val tx = item.transaction
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(FoldLedgerWorkspaceTokens.InsetShape)
                .background(FoldLedgerColors.SoftRecessedBg)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(tx.note.ifBlank { "大额支出" }, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = RedesignTokens.InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${item.localDate} · 日均 +${MoneyFormatter.formatDisplay(item.dailyImpactMinor)}", fontSize = 11.5.sp, color = RedesignTokens.InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(MoneyFormatter.formatDisplay(tx.amountMinor), fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = RedesignTokens.InkPrimary)
            StatusCapsule(
                text = if (item.included) "已计入" else "不计入估算",
                bg = if (item.included) FoldLedgerColors.AccentYellowSoft else FoldLedgerColors.SheetSurface,
                fg = if (item.included) RedesignTokens.InkPrimary else RedesignTokens.InkSecondary,
                onClick = { onToggleSingleOneOff(tx.id, item.included) }
            )
        }
    }
}

@Composable
private fun CategoryDetailBody(
    category: com.foldledger.app.core.data.cost.LivingCostCategorySummary,
    totalDailyMinor: Long,
    periodDays: Int,
    onCycleCategoryNecessity: () -> Unit,
    onToggleCategoryRecurring: () -> Unit,
    onCycleTransactionNecessity: (Long, CostNecessity) -> Unit
) {
    val pctTenths = LivingCostEngine.percentTenths(category.dailyMinor, totalDailyMinor)
    FoldLedgerCard(level = FoldLedgerCardLevel.Inset) {
        if (!category.isPureFixed) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("默认分类归属（点击可切换）", fontSize = 12.5.sp, color = RedesignTokens.InkSecondary)
                StatusCapsule(
                    text = necessityLabel(category.necessity),
                    bg = when (category.necessity) {
                        CostNecessity.ESSENTIAL -> FoldLedgerColors.AccentYellowSoft
                        CostNecessity.DISCRETIONARY -> FoldLedgerColors.CostDiscretionarySoft
                        CostNecessity.UNCLASSIFIED -> FoldLedgerColors.SheetSurface
                    },
                    fg = if (category.necessity == CostNecessity.DISCRETIONARY) FoldLedgerColors.CostDiscretionaryText else RedesignTokens.InkPrimary,
                    onClick = onCycleCategoryNecessity
                )
            }
        }
        DetailMutedLine("日均 ${MoneyFormatter.formatDisplay(category.dailyMinor)}/天 · 月均 ${MoneyFormatter.formatDisplay(category.monthlyMinor)}（占 ${pctTenths / 10}.${pctTenths % 10}%）")
        if (category.categoryId > 0L) {
            FoldLedgerSelectionRow(
                label = "设为固定支出（如房租、水电）",
                checked = category.isDefaultRecurring,
                onCheckedChange = { onToggleCategoryRecurring() },
                horizontalPadding = 0.dp
            )
        }
    }

    if (category.subscriptions.isNotEmpty()) {
        Text("关联订阅", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = RedesignTokens.InkSecondary)
        category.subscriptions.forEach { s ->
            TraceRowCard(
                title = s.name,
                subtitle = formatSubscriptionCostSubtitle(s, periodDays),
                amountText = "${MoneyFormatter.formatDisplay(s.monthlyMinor)}/月"
            )
        }
    }

    if (category.transactions.isNotEmpty()) {
        var showAllTx by rememberSaveable(category.categoryId) { mutableStateOf(false) }
        val limit = if (showAllTx) category.transactions.size else 30
        Text("账单明细（共 ${category.transactions.size} 笔，点标签可单笔调整）", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = RedesignTokens.InkSecondary)
        category.transactions.take(limit).forEach { item ->
            val tx = item.transaction
            val bucketLabel = when (item.natureBucket) {
                TxCostBucket.RECURRING_TX -> "固定周期"
                TxCostBucket.ONE_OFF_INCLUDED -> "已计入大额"
                TxCostBucket.REGULAR -> "日常消费"
            }
            val subTitle = listOfNotNull(item.localDate.toString(), item.subCategoryName, bucketLabel).joinToString(" · ")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(FoldLedgerWorkspaceTokens.InsetShape)
                    .background(FoldLedgerColors.SoftRecessedBg)
                    .padding(horizontal = 11.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(tx.note.ifBlank { item.subCategoryName ?: category.name }, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = RedesignTokens.InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(subTitle, fontSize = 11.5.sp, color = RedesignTokens.InkMuted)
                }
                if (item.natureBucket != TxCostBucket.RECURRING_TX) {
                    StatusCapsule(
                        text = necessityLabel(item.resolvedNecessity),
                        bg = when (item.resolvedNecessity) {
                            CostNecessity.ESSENTIAL -> FoldLedgerColors.AccentYellowSoft
                            CostNecessity.DISCRETIONARY -> FoldLedgerColors.CostDiscretionarySoft
                            CostNecessity.UNCLASSIFIED -> FoldLedgerColors.SheetSurface
                        },
                        fg = if (item.resolvedNecessity == CostNecessity.DISCRETIONARY) FoldLedgerColors.CostDiscretionaryText else RedesignTokens.InkPrimary,
                        onClick = { onCycleTransactionNecessity(tx.id, item.resolvedNecessity) }
                    )
                }
                Text(MoneyFormatter.formatDisplay(tx.amountMinor), fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = RedesignTokens.InkPrimary)
            }
        }
        if (!showAllTx && category.transactions.size > 30) {
            FoldLedgerTextAction(
                text = "查看全部剩余 ${category.transactions.size - 30} 笔",
                onClick = { showAllTx = true },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun TraceRowCard(
    title: String,
    subtitle: String,
    amountText: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FoldLedgerWorkspaceTokens.InsetShape)
            .background(FoldLedgerColors.SubtleRowSurface)
            .border(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.CardBorderLight, FoldLedgerWorkspaceTokens.InsetShape)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = RedesignTokens.InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 11.5.sp, color = RedesignTokens.InkMuted)
        }
        Text(amountText, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = RedesignTokens.InkPrimary)
    }
}

@Composable
private fun DetailMutedLine(text: String) {
    Text(text = text, fontSize = 12.5.sp, lineHeight = 18.sp, color = RedesignTokens.InkSecondary)
}

private fun formatSubscriptionCostSubtitle(
    sub: LivingCostSubscriptionRow,
    periodDays: Int
): String = if (sub.activeDays in 1 until periodDays) {
    "${sub.cycleLabel} · 当前日均 ${MoneyFormatter.formatDisplay(sub.currentDailyMinor)}/天\n本期激活 ${sub.activeDays} 天 · 折算 ${MoneyFormatter.formatDisplay(sub.dailyMinor)}/天"
} else {
    "${sub.cycleLabel} · 当前日均 ${MoneyFormatter.formatDisplay(sub.currentDailyMinor)}/天"
}
