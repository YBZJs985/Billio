package com.foldledger.app.ui.statistics

import androidx.compose.foundation.selection.toggleable
import com.foldledger.app.ui.components.neutralControl
import com.foldledger.app.ui.components.liquidPreview
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.cost.CostInsightTone
import com.foldledger.app.core.data.cost.CostReliability
import com.foldledger.app.core.data.cost.CostStructureBucket
import com.foldledger.app.core.data.cost.LivingCostCategorySummary
import com.foldledger.app.core.data.cost.LivingCostEngine
import com.foldledger.app.core.data.cost.LivingCostPeriod
import com.foldledger.app.core.data.cost.LivingCostReport
import com.foldledger.app.core.data.cost.TxCostBucket
import com.foldledger.app.core.database.entity.CostNecessity
import com.foldledger.app.core.designsystem.BillioFeatureTokens
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.BillioEditorialCapsule
import com.foldledger.app.ui.components.BillioEditorialMetaRow
import com.foldledger.app.ui.components.BillioEditorialMoney
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerCardLevel
import com.foldledger.app.ui.components.FoldLedgerDisclosure
import com.foldledger.app.ui.components.FoldLedgerIconBadge
import com.foldledger.app.ui.components.FoldLedgerMetricTile
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.FoldLedgerVisualBar
import com.foldledger.app.ui.components.LocalMotionPlayback
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.MotionTravel
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldSettleOnChange
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import java.time.LocalDate
import kotlin.math.abs

internal fun formatCompactPeriodDates(start: LocalDate, end: LocalDate): String {
    return if (start.year == end.year) {
        "${start.monthValue}/${start.dayOfMonth}–${end.monthValue}/${end.dayOfMonth}"
    } else {
        "${start.year % 100}/${start.monthValue}/${start.dayOfMonth}–${end.year % 100}/${end.monthValue}/${end.dayOfMonth}"
    }
}

internal fun necessityLabel(n: CostNecessity): String = when (n) {
    CostNecessity.ESSENTIAL -> "必要"
    CostNecessity.DISCRETIONARY -> "弹性"
    CostNecessity.UNCLASSIFIED -> "未归类"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LivingCostHeroCard(
    report: LivingCostReport,
    onOpenPeriodPicker: () -> Unit,
    onToggleAllOneOff: () -> Unit,
    onOpenFormula: () -> Unit,
    modifier: Modifier = Modifier,
    tightHeader: Boolean = false,
    historicalHero: Boolean = false
) {
    val period = report.period
    val isInsufficient = report.reliability == CostReliability.INSUFFICIENT
    val compactDateSpan = formatCompactPeriodDates(report.startDate, report.endDate)
    val periodTxt = if (period == LivingCostPeriod.CUSTOM) {
        compactDateSpan
    } else {
        period.label
    }
    val subRangeTxt = if (period == LivingCostPeriod.CUSTOM) {
        "${report.periodDays} 天"
    } else {
        compactDateSpan
    }
    val hasOneOff = report.oneOffItems.isNotEmpty()
    val excludedCount = report.oneOffItems.count { !it.included }
    val includedCount = report.oneOffItems.size - excludedCount
    val themeAccent = BillioFeatureTokens.Historical

    FoldLedgerCard(modifier = modifier.testTag("living_cost_hero_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BillioEditorialCapsule(
                text = compactDateSpan,
                secondaryText = if (tightHeader) null else "${report.periodDays} 天",
                backgroundColor = FoldLedgerColors.SheetSurface,
                contentColor = FoldLedgerColors.WarmInk,
                borderColor = FoldLedgerColors.WarmLine,
                trailingIcon = PreviewIconKey.CHEVRON_DOWN,
                onClick = onOpenPeriodPicker,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(end = 6.dp)
                    .testTag("living_cost_period_trigger")
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (report.reliability == CostReliability.PRELIMINARY) {
                    BillioEditorialCapsule(
                        text = "初步估算",
                        backgroundColor = FoldLedgerColors.CostPrelimBg,
                        contentColor = FoldLedgerColors.CostPrelimText
                    )
                }
                if (hasOneOff && !isInsufficient) {
                    val label = if (includedCount > 0) "已计入 $includedCount 笔大额" else "已排除 $excludedCount 笔大额"
                    BillioEditorialCapsule(
                        text = label,
                        backgroundColor = if (includedCount > 0) FoldLedgerColors.TintVioletSoft else FoldLedgerColors.SheetSurface,
                        contentColor = if (includedCount > 0) themeAccent else FoldLedgerColors.WarmSecondaryInk,
                        borderColor = if (includedCount > 0) null else FoldLedgerColors.WarmLine,
                        trailingIcon = PreviewIconKey.EDIT,
                        onClick = onToggleAllOneOff,
                        modifier = Modifier.testTag("living_cost_oneoff_chip")
                    )
                }
            }
        }

        if (isInsufficient) {
            FoldLedgerCard(
                level = FoldLedgerCardLevel.Inset,
                modifier = Modifier.testTag("living_cost_insufficient_banner")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FoldLedgerIconBadge(PreviewIconKey.SPARKLE, FoldLedgerTint.VIOLET, size = 36.dp, iconSize = 18.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("样本积累中", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = FoldLedgerColors.WarmInk)
                        Text("满 14 天且 10 笔自动生成", fontSize = 11.5.sp, color = FoldLedgerColors.WarmMutedInk)
                    }
                    FoldLedgerStatusPill(MoneyFormatter.formatDisplay(report.actualTotalMinor), FoldLedgerTint.SLATE)
                }
                val dayProgress = (report.spanDays.coerceAtMost(14)).toFloat()
                val txProgress = (report.txCount.coerceAtMost(10)).toFloat()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("记录天数", fontSize = 11.5.sp, color = FoldLedgerColors.WarmSecondaryInk)
                        Text("${report.spanDays} / 14 天", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = FoldLedgerColors.WarmInk)
                    }
                    FoldLedgerVisualBar(
                        segments = listOf(dayProgress to themeAccent, (14f - dayProgress).coerceAtLeast(0f) to FoldLedgerColors.WarmLine),
                        height = 6.dp,
                        animationKey = report.spanDays
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("有效笔数", fontSize = 11.5.sp, color = FoldLedgerColors.WarmSecondaryInk)
                        Text("${report.txCount} / 10 笔", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = FoldLedgerColors.WarmInk)
                    }
                    FoldLedgerVisualBar(
                        segments = listOf(txProgress to FoldLedgerColors.TintBlueInk, (10f - txProgress).coerceAtLeast(0f) to FoldLedgerColors.WarmLine),
                        height = 6.dp,
                        animationKey = report.txCount
                    )
                }
            }
        } else {
            val deltaMinor = report.deltaDailyMinor
            val deltaTenths = report.deltaPctTenths
            val hasDelta = deltaMinor != null && deltaTenths != null
            val isFlat = hasDelta && (deltaMinor == 0L || abs(deltaTenths!!) == 0)
            val deltaBg = when {
                !hasDelta || isFlat -> FoldLedgerColors.WarmSoftSurface
                deltaMinor!! > 0L -> FoldLedgerColors.DangerSurfaceSoft
                else -> FoldLedgerColors.IncomeGreenSoft
            }
            val deltaFg = when {
                !hasDelta || isFlat -> FoldLedgerColors.WarmSecondaryInk
                deltaMinor!! > 0L -> FoldLedgerColors.WarmDangerInk
                else -> FoldLedgerColors.IncomeGreen
            }
            val deltaLabel = when {
                !hasDelta -> null
                isFlat -> "较上期持平"
                else -> {
                    val absT = abs(deltaTenths!!)
                    val pctStr = if (absT % 10 == 0) "${absT / 10}" else "${absT / 10}.${absT % 10}"
                    "较上期 ${if (deltaMinor!! > 0L) "↑" else "↓"} $pctStr%"
                }
            }

            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (historicalHero) "本期实际支出" else "本期实际支出",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = FoldLedgerColors.WarmSecondaryInk
                )
                BillioEditorialMoney(
                    amountMinor = report.actualTotalMinor,
                    color = themeAccent,
                    decimalColor = themeAccent.copy(alpha = 0.88f),
                    integerSize = 40.sp,
                    decimalSize = 22.sp,
                    symbolSize = 23.sp,
                    modifier = Modifier.foldSettleOnChange(report.actualTotalMinor, MotionTravel.Amount)
                )

                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("living_cost_insights"),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .testTag("living_cost_hero_daily")
                            .foldSettleOnChange(report.totalDailyMinor, MotionTravel.Amount),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "日均成本",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = FoldLedgerColors.WarmInk
                        )
                        Text(
                            text = MoneyFormatter.formatDisplay(report.totalDailyMinor),
                            style = androidx.compose.ui.text.TextStyle(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = FoldLedgerColors.WarmInk,
                                fontFeatureSettings = "tnum"
                            )
                        )
                    }
                    if (deltaLabel != null) {
                        StatusCapsule(text = deltaLabel, bg = deltaBg, fg = deltaFg, onClick = null)
                    }
                }

                BillioEditorialMetaRow(
                    label = "计算明细",
                    trailingText = "月均约 ${MoneyFormatter.formatDisplay(report.totalMonthlyMinor)}",
                    accentColor = themeAccent,
                    onClick = onOpenFormula,
                    modifier = Modifier.testTag("living_cost_formula_btn")
                )
            }
        }
    }
}

@Composable
internal fun LivingCostStructureCard(
    report: LivingCostReport,
    selectedBucket: CostStructureBucket?,
    onToggleBucket: (CostStructureBucket) -> Unit,
    stacked: Boolean,
    modifier: Modifier = Modifier
) {
    FoldLedgerCard(modifier = modifier.testTag("living_cost_structure_card")) {
        SectionTitle("日均成本构成")
        LivingCostStructureSection(
            report = report,
            selectedBucket = selectedBucket,
            onToggleBucket = onToggleBucket,
            stacked = stacked,
            ringSize = if (stacked) 132.dp else 128.dp
        )
    }
}

@Composable
internal fun LivingCostTrendCard(
    report: LivingCostReport,
    selectedIdx: Int,
    onSelectPoint: (Int) -> Unit
) {
    FoldLedgerCard(Modifier.testTag("living_cost_trend_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionTitle("日均成本趋势")
            Text("虚线为本期均值", fontSize = 11.5.sp, color = FoldLedgerColors.WarmMutedInk)
        }
        LivingCostTrendCanvas(
            points = report.trendPoints,
            baselineDailyMinor = report.trendBaselineDailyMinor,
            selectedIdx = selectedIdx,
            onSelect = onSelectPoint
        )
    }
}

@Composable
internal fun LivingCostCategoryCard(
    report: LivingCostReport,
    selectedBucket: CostStructureBucket?,
    expanded: Boolean,
    twoColumns: Boolean,
    onClearFilter: () -> Unit,
    onToggleExpand: () -> Unit,
    onOpenCategory: (Long) -> Unit,
    onCycleCategoryNecessity: (Long, CostNecessity) -> Unit
) {
    val list = remember(report.categories, selectedBucket, report.periodDays) {
        report.categories.mapNotNull { c ->
            val displayDaily = when (selectedBucket) {
                CostStructureBucket.ESSENTIAL ->
                    if (c.varEssentialMinor > 0L) LivingCostEngine.divRoundHalfUp(c.varEssentialMinor, report.periodDays.toLong()) else null
                CostStructureBucket.DISCRETIONARY ->
                    if (c.varDiscretionaryMinor > 0L) LivingCostEngine.divRoundHalfUp(c.varDiscretionaryMinor, report.periodDays.toLong()) else null
                CostStructureBucket.UNCLASSIFIED ->
                    if (c.varUnclassifiedMinor > 0L) LivingCostEngine.divRoundHalfUp(c.varUnclassifiedMinor, report.periodDays.toLong()) else null
                CostStructureBucket.FIXED -> {
                    val fixedPeriod = c.subscriptions.sumOf { it.dailyMinor * report.periodDays.toLong() } +
                        c.transactions.filter { it.natureBucket == TxCostBucket.RECURRING_TX }.sumOf { it.transaction.amountMinor }
                    if (c.subscriptions.isNotEmpty() || c.transactions.any { it.natureBucket == TxCostBucket.RECURRING_TX }) {
                        LivingCostEngine.divRoundHalfUp(fixedPeriod, report.periodDays.toLong())
                    } else null
                }
                null -> c.dailyMinor
            }
            displayDaily?.let { c to it }
        }
    }
    val defaultLimit = if (twoColumns) 6 else 4
    val primaryRows = list.take(defaultLimit)
    val extraRows = if (list.size > defaultLimit) list.drop(defaultLimit) else emptyList()
    val maxDaily = remember(list) { list.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L }

    FoldLedgerCard(Modifier.testTag("living_cost_breakdown_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionTitle("分类日均")
            if (selectedBucket != null) {
                StatusCapsule(
                    text = "${selectedBucket.label} ×",
                    bg = FoldLedgerColors.AccentYellowSoft,
                    fg = RedesignTokens.InkPrimary,
                    onClick = onClearFilter
                )
            }
        }

        if (list.isEmpty()) {
            Text("该分组下暂无消费记录", fontSize = 12.5.sp, color = RedesignTokens.InkMuted)
        } else {
            CategoryRowsGrid(primaryRows, maxDaily, twoColumns, onOpenCategory, onCycleCategoryNecessity)
            if (extraRows.isNotEmpty()) {
                FoldLedgerDisclosure(visible = expanded) {
                    CategoryRowsGrid(extraRows, maxDaily, twoColumns, onOpenCategory, onCycleCategoryNecessity)
                }
                val expandSource = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 40.dp)
                        .testTag("living_cost_expand_cats")
                        .foldTactilePress(expandSource, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
                        .clip(FoldLedgerWorkspaceTokens.ControlShape)
                        .background(FoldLedgerColors.SoftRecessedBg)
                        .foldInteractionLayer(expandSource)
                        .clickable(expandSource, indication = null, role = Role.Button, onClick = onToggleExpand),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (expanded) "收起" else "展开其余 ${extraRows.size} 项",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = RedesignTokens.InkSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryRowsGrid(
    items: List<Pair<LivingCostCategorySummary, Long>>,
    maxDaily: Long,
    twoColumns: Boolean,
    onOpenCategory: (Long) -> Unit,
    onCycleNecessity: (Long, CostNecessity) -> Unit
) {
    if (twoColumns) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { (cat, displayDaily) ->
                        CategoryCostRow(
                            item = cat,
                            displayDailyMinor = displayDaily,
                            maxDaily = maxDaily,
                            onOpen = { onOpenCategory(cat.categoryId) },
                            onCycleNec = { onCycleNecessity(cat.categoryId, cat.necessity) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items.forEach { (cat, displayDaily) ->
                CategoryCostRow(
                    item = cat,
                    displayDailyMinor = displayDaily,
                    maxDaily = maxDaily,
                    onOpen = { onOpenCategory(cat.categoryId) },
                    onCycleNec = { onCycleNecessity(cat.categoryId, cat.necessity) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun CategoryCostRow(
    item: LivingCostCategorySummary,
    displayDailyMinor: Long,
    maxDaily: Long,
    onOpen: () -> Unit,
    onCycleNec: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rowSource = remember { MutableInteractionSource() }
    val isUnclassified = !item.isPureFixed && item.necessity == CostNecessity.UNCLASSIFIED
    val necBg = when {
        item.isPureFixed -> FoldLedgerColors.SoftRecessedBg
        item.necessity == CostNecessity.ESSENTIAL -> FoldLedgerColors.AccentYellowSoft
        item.necessity == CostNecessity.DISCRETIONARY -> FoldLedgerColors.CostDiscretionarySoft
        else -> Color.Transparent
    }
    val necFg = when {
        item.isPureFixed -> RedesignTokens.InkSecondary
        item.necessity == CostNecessity.ESSENTIAL -> RedesignTokens.InkPrimary
        item.necessity == CostNecessity.DISCRETIONARY -> FoldLedgerColors.CostDiscretionaryText
        else -> RedesignTokens.InkMuted
    }
    val tagText = if (item.isPureFixed) "固定" else necessityLabel(item.necessity)

    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("cost_cat_${item.categoryId}")
            .foldTactilePress(rowSource, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .clip(FoldLedgerWorkspaceTokens.ControlShape)
            .foldInteractionLayer(rowSource)
            .clickable(rowSource, indication = null, role = Role.Button, onClick = onOpen)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CategoryIconView(
            iconKey = item.iconKey,
            slot = CategoryIconSlot.LEDGER_LIST,
            categoryLabel = item.name,
            contentDescription = null,
            iconSizeOverride = 28.dp
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.name,
                    modifier = Modifier.weight(1f),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = RedesignTokens.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${MoneyFormatter.formatDisplay(displayDailyMinor)}/天",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = RedesignTokens.InkPrimary
                )
            }
            ProgressLine(
                fraction = displayDailyMinor.toFloat() / maxDaily.toFloat(),
                color = FoldLedgerColors.AccentYellow
            )
        }
        StatusCapsule(
            text = tagText,
            bg = necBg,
            fg = necFg,
            borderColor = if (isUnclassified) FoldLedgerColors.InputBorderSubtle else null,
            onClick = if (item.isPureFixed) null else onCycleNec
        )
    }
}

@Composable
internal fun LivingCostRecurringSummaryCard(
    report: LivingCostReport,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val source = remember { MutableInteractionSource() }
    val hasRecTx = report.recurringTxDailyMinor > 0L
    val desc = if (hasRecTx) "含 ${report.subRows.size} 项订阅与固定账单" else "含 ${report.subRows.size} 项活跃订阅"
    FoldLedgerCard(
        modifier = modifier
            .testTag("living_cost_recurring_card")
            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .clip(FoldLedgerWorkspaceTokens.CardShape)
            .foldInteractionLayer(source)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("固定支出")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (report.deduplicatedSubCount > 0) {
                    FoldLedgerStatusPill("去重 ${report.deduplicatedSubCount} 笔", FoldLedgerTint.SLATE)
                }
                Icon(previewIcon(PreviewIconKey.CHEVRON_RIGHT), null, tint = RedesignTokens.InkMuted, modifier = Modifier.size(15.dp))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(MoneyFormatter.formatDisplay(report.fixedMonthlyMinor), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = RedesignTokens.InkPrimary)
                Text(" /月", fontSize = 12.sp, color = RedesignTokens.InkMuted, modifier = Modifier.padding(bottom = 2.dp))
            }
            Text("全年 ${MoneyFormatter.formatDisplay(report.fixedYearlyMinor)}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = RedesignTokens.InkSecondary)
        }
        if (report.subDailyTotal > 0L || report.recurringTxDailyMinor > 0L) {
            FoldLedgerVisualBar(
                segments = listOf(
                    report.subDailyTotal.toFloat() to FoldLedgerColors.TintVioletInk,
                    report.recurringTxDailyMinor.toFloat() to FoldLedgerColors.CostFixedInk
                ),
                height = 5.dp,
                animationKey = report.subDailyTotal to report.recurringTxDailyMinor
            )
        }
        Text(desc, fontSize = 11.5.sp, color = RedesignTokens.InkMuted)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LivingCostOneOffSummaryCard(
    report: LivingCostReport,
    onOpenDetail: () -> Unit,
    onToggleAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (report.reliability == CostReliability.INSUFFICIENT || report.oneOffItems.isEmpty()) return
    val totalShockMinor = report.isolatedOneOffSumMinor + report.includedOneOffSumMinor
    val includedCount = report.oneOffItems.count { it.included }
    val allIncluded = includedCount == report.oneOffItems.size
    val badgeText = when {
        allIncluded -> "已计入估算"
        includedCount > 0 -> "已计入 $includedCount 笔"
        else -> "不计入估算"
    }
    val cardSource = remember { MutableInteractionSource() }

    FoldLedgerCard(
        modifier = modifier
            .testTag("living_cost_oneoff_card")
            .foldTactilePress(cardSource, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .clip(FoldLedgerWorkspaceTokens.CardShape)
            .foldInteractionLayer(cardSource)
            .clickable(cardSource, indication = null, role = Role.Button, onClick = onOpenDetail)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                SectionTitle("一次性大额消费")
                StatusCapsule(
                    text = badgeText,
                    bg = if (includedCount > 0) FoldLedgerColors.AccentYellowSoft else FoldLedgerColors.SoftRecessedBg,
                    fg = if (includedCount > 0) RedesignTokens.InkPrimary else RedesignTokens.InkSecondary,
                    onClick = null
                )
            }
            LivingCostSwitch(checked = allIncluded, onToggle = onToggleAll)
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = MoneyFormatter.formatDisplay(totalShockMinor),
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = RedesignTokens.InkPrimary,
                maxLines = 1,
                softWrap = false
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "共 ${report.oneOffItems.size} 笔",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = RedesignTokens.InkSecondary,
                    maxLines = 1,
                    softWrap = false
                )
                Icon(previewIcon(PreviewIconKey.CHEVRON_RIGHT), null, tint = RedesignTokens.InkMuted, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
internal fun LivingCostSwitch(
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clip(CircleShape)
            .toggleable(checked, source, indication = null, role = Role.Switch) { onToggle() }
            .semantics { contentDescription = if (checked) "已计入日常估算" else "不计入日常估算" },
        contentAlignment = Alignment.Center
    ) {
        com.foldledger.app.ui.components.BillioSwitch(checked)
    }
}

@Composable
internal fun StatusCapsule(
    text: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    onClick: (() -> Unit)?
) {
    val source = remember { MutableInteractionSource() }
    val borderMod = if (!liquidPreview && borderColor != null) {
        Modifier.border(BorderStroke(FoldLedgerWorkspaceTokens.BorderHairline, borderColor), FoldLedgerWorkspaceTokens.PillShape)
    } else Modifier
    val clickMod = if (onClick != null) {
        Modifier
            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .clip(FoldLedgerWorkspaceTokens.PillShape)
            .then(if (liquidPreview) Modifier.neutralControl(FoldLedgerWorkspaceTokens.PillShape)
                else Modifier.background(bg).then(borderMod))
            .foldInteractionLayer(source)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
    } else {
        Modifier
            .clip(FoldLedgerWorkspaceTokens.PillShape)
            .background(bg)
            .then(borderMod)
    }
    Box(
        modifier = modifier
            .then(clickMod)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun MetricInsetBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    surfaceColor: Color = FoldLedgerColors.SoftRecessedBg
) {
    Column(
        modifier = modifier
            .clip(FoldLedgerWorkspaceTokens.InsetShape)
            .background(surfaceColor)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, fontSize = 11.5.sp, color = RedesignTokens.InkMuted)
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = RedesignTokens.InkPrimary)
    }
}
