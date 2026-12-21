package com.foldledger.app.ui.statistics

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.FoldingPosture
import com.foldledger.app.core.data.cost.CostReliability
import com.foldledger.app.core.data.cost.CostStructureBucket
import com.foldledger.app.core.data.cost.LivingCostPeriod
import com.foldledger.app.core.data.cost.LivingCostReport
import com.foldledger.app.core.database.entity.CostNecessity
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.FoldLedgerWorkArea
import com.foldledger.app.ui.components.LocalFLBottomBarHeight
import com.foldledger.app.ui.components.LocalFLHasBottomNavChrome
import com.foldledger.app.ui.components.flEffectiveBottomEdgeOcclusion
import com.foldledger.app.ui.components.flEffectiveTopEdgeOcclusion
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import java.time.LocalDate

@Composable
internal fun LivingCostWorkspace(
    spec: AdaptiveLayoutSpec,
    model: LivingCostViewModel,
    modifier: Modifier = Modifier,
    topChromePadding: Dp = 0.dp,
    historicalHero: Boolean = false
) {
    val selection by model.selection.collectAsStateWithLifecycle()
    val report by model.report.collectAsStateWithLifecycle()

    LivingCostContent(
        spec = spec,
        selection = selection,
        report = report,
        onSelectPreset = model::selectPeriod,
        onApplyCustomRange = model::selectCustomRange,
        onToggleAllOneOff = { model.toggleAllOneOff(report) },
        onToggleSingleOneOff = model::toggleSingleOneOff,
        onCycleCategoryNecessity = model::cycleCategoryNecessity,
        onToggleCategoryRecurring = model::toggleCategoryRecurring,
        onCycleTransactionNecessity = model::cycleTransactionNecessity,
        modifier = modifier,
        topChromePadding = topChromePadding,
        historicalHero = historicalHero
    )
}

@Composable
internal fun LivingCostContent(
    spec: AdaptiveLayoutSpec,
    selection: LivingCostViewModel.PeriodSelection,
    report: LivingCostReport?,
    onSelectPreset: (LivingCostPeriod) -> Unit,
    onApplyCustomRange: (LocalDate, LocalDate) -> Unit,
    onToggleAllOneOff: () -> Unit,
    onToggleSingleOneOff: (Long, Boolean) -> Unit,
    onCycleCategoryNecessity: (Long, CostNecessity) -> Unit,
    onToggleCategoryRecurring: (Long, Boolean) -> Unit,
    onCycleTransactionNecessity: (Long, CostNecessity) -> Unit,
    modifier: Modifier = Modifier,
    topChromePadding: Dp = 0.dp,
    historicalHero: Boolean = false
) {
    if (report == null) {
        Box(modifier.fillMaxSize().testTag("living_cost_loading"), contentAlignment = Alignment.Center) {
            Text("计算生活成本…", color = RedesignTokens.InkSecondary)
        }
        return
    }

    var selectedBucket by rememberSaveable { mutableStateOf<CostStructureBucket?>(null) }
    var categoriesExpanded by rememberSaveable { mutableStateOf(false) }
    var selectedTrendIdx by rememberSaveable(report.startDate.toString(), report.endDate.toString()) {
        mutableIntStateOf((report.trendPoints.size - 1).coerceAtLeast(0))
    }
    var periodPickerOpen by rememberSaveable { mutableStateOf(false) }
    var detailTarget by rememberSaveable(stateSaver = LivingCostDetailTarget.Saver) {
        mutableStateOf<LivingCostDetailTarget?>(null)
    }

    BackHandler(enabled = periodPickerOpen || detailTarget != null) {
        if (periodPickerOpen) periodPickerOpen = false
        else detailTarget = null
    }

    val toggleBucket: (CostStructureBucket) -> Unit = { bucket ->
        selectedBucket = if (selectedBucket == bucket) null else bucket
    }

    val bottomOverlay = LocalFLBottomBarHeight.current
    val hasFloatingBottom = LocalFLHasBottomNavChrome.current
    val bottomEdgeOcclusion = flEffectiveBottomEdgeOcclusion(bottomOverlay, hasFloatingBottom)
    val topEdgeOcclusion = flEffectiveTopEdgeOcclusion(topChromePadding)
    val insets = PaddingValues(top = topChromePadding, bottom = RedesignSpacing.OuterVertical + bottomOverlay)
    val gap = Arrangement.spacedBy(RedesignSpacing.SectionGap)
    val edgeFadeDistance = if (hasFloatingBottom) FLScrollEdgeTokens.Default.bottomNavFadeDistance else FLScrollEdgeTokens.Default.topChromeFadeDistance
    val isDualPane = spec.isDualPane || spec.windowWidthDp >= 840
    val isTabletPortrait = !isDualPane && spec.windowWidthDp >= 600
    val isInsufficient = report.reliability == CostReliability.INSUFFICIENT
    val hasShock = !isInsufficient && report.oneOffItems.isNotEmpty()
    val singleScroll = rememberLazyListState()
    val leftScroll = rememberLazyListState()
    val rightScroll = rememberLazyListState()

    Box(modifier.fillMaxSize().testTag("living_cost_workspace")) {
        when {
            isDualPane -> {
                val book = spec.posture as? FoldingPosture.BookHalfOpened
                val separating = book?.takeIf { it.isSeparating }
                FoldLedgerWorkArea(
                    dual = true,
                    modifier = Modifier.fillMaxSize().testTag("living_cost_p1_dual"),
                    split = 0.47f,
                    foldStart = separating?.leftDp?.dp,
                    foldEnd = separating?.leftDp?.let { it + separating.hingeWidthDp }?.dp,
                    minGap = separating?.hingeWidthDp?.dp ?: 0.dp,
                    leading = {
                        // P1 左侧常驻核心概览（每日生活成本 + 消费结构环形图）
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .flScrollEdgeEffect(
                                    listState = leftScroll,
                                    sides = FLScrollEdgeSides.Vertical,
                                    fadeDistance = edgeFadeDistance,
                                    topOccludedPadding = topEdgeOcclusion,
                                    bottomOccludedPadding = bottomEdgeOcclusion
                                )
                                .testTag("living_cost_p1_left"),
                            state = leftScroll,
                            contentPadding = insets,
                            verticalArrangement = gap
                        ) {
                            item(key = "hero") {
                                LivingCostHeroCard(
                                    report = report,
                                    onOpenPeriodPicker = { periodPickerOpen = true },
                                    onToggleAllOneOff = onToggleAllOneOff,
                                    historicalHero = historicalHero,
                                    onOpenFormula = { detailTarget = LivingCostDetailTarget.Formula }
                                )
                            }
                            if (!isInsufficient) {
                                item(key = "structure") {
                                    LivingCostStructureCard(
                                        report = report,
                                        selectedBucket = selectedBucket,
                                        onToggleBucket = toggleBucket,
                                        stacked = false
                                    )
                                }
                            }
                        }
                    },
                    trailing = {
                        // P1 右侧独立滚动区域，默认不展开三级说明
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .flScrollEdgeEffect(
                                    listState = rightScroll,
                                    sides = FLScrollEdgeSides.Vertical,
                                    fadeDistance = edgeFadeDistance,
                                    topOccludedPadding = topEdgeOcclusion,
                                    bottomOccludedPadding = bottomEdgeOcclusion
                                )
                                .testTag("living_cost_p1_right"),
                            state = rightScroll,
                            contentPadding = insets,
                            verticalArrangement = gap
                        ) {
                            if (!isInsufficient) {
                                item(key = "trend") {
                                    LivingCostTrendCard(
                                        report = report,
                                        selectedIdx = selectedTrendIdx,
                                        onSelectPoint = { selectedTrendIdx = it }
                                    )
                                }
                                item(key = "categories") {
                                    LivingCostCategoryCard(
                                        report = report,
                                        selectedBucket = selectedBucket,
                                        expanded = categoriesExpanded,
                                        twoColumns = false,
                                        onClearFilter = { selectedBucket = null },
                                        onToggleExpand = { categoriesExpanded = !categoriesExpanded },
                                        onOpenCategory = { detailTarget = LivingCostDetailTarget.Category(it) },
                                        onCycleCategoryNecessity = onCycleCategoryNecessity
                                    )
                                }
                            }
                            item(key = "recurring") {
                                LivingCostRecurringSummaryCard(
                                    report = report,
                                    onClick = { detailTarget = LivingCostDetailTarget.Recurring }
                                )
                            }
                            if (hasShock) {
                                item(key = "oneoff") {
                                    LivingCostOneOffSummaryCard(
                                        report = report,
                                        onOpenDetail = { detailTarget = LivingCostDetailTarget.OneOff },
                                        onToggleAll = onToggleAllOneOff
                                    )
                                }
                            }
                        }
                    }
                )
            }

            isTabletPortrait -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .flScrollEdgeEffect(
                            listState = singleScroll,
                            sides = FLScrollEdgeSides.Vertical,
                            fadeDistance = edgeFadeDistance,
                            topOccludedPadding = topEdgeOcclusion,
                            bottomOccludedPadding = bottomEdgeOcclusion
                        )
                        .testTag("living_cost_p2_scroll"),
                    state = singleScroll,
                    contentPadding = insets,
                    verticalArrangement = gap
                ) {
                    if (isInsufficient) {
                        item(key = "hero") {
                            LivingCostHeroCard(
                                report = report,
                                onOpenPeriodPicker = { periodPickerOpen = true },
                                onToggleAllOneOff = onToggleAllOneOff,
                                historicalHero = historicalHero,
                                onOpenFormula = { detailTarget = LivingCostDetailTarget.Formula }
                            )
                        }
                        item(key = "recurring") {
                            LivingCostRecurringSummaryCard(
                                report = report,
                                onClick = { detailTarget = LivingCostDetailTarget.Recurring }
                            )
                        }
                    } else {
                        item(key = "p2_top_row") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(Modifier.weight(1f)) {
                                    LivingCostHeroCard(
                                        report = report,
                                        onOpenPeriodPicker = { periodPickerOpen = true },
                                        onToggleAllOneOff = onToggleAllOneOff,
                                        historicalHero = historicalHero,
                                        onOpenFormula = { detailTarget = LivingCostDetailTarget.Formula },
                                        tightHeader = true
                                    )
                                }
                                Box(Modifier.weight(1f)) {
                                    LivingCostStructureCard(
                                        report = report,
                                        selectedBucket = selectedBucket,
                                        onToggleBucket = toggleBucket,
                                        stacked = true
                                    )
                                }
                            }
                        }
                        item(key = "trend") {
                            LivingCostTrendCard(
                                report = report,
                                selectedIdx = selectedTrendIdx,
                                onSelectPoint = { selectedTrendIdx = it }
                            )
                        }
                        item(key = "categories") {
                            LivingCostCategoryCard(
                                report = report,
                                selectedBucket = selectedBucket,
                                expanded = categoriesExpanded,
                                twoColumns = true,
                                onClearFilter = { selectedBucket = null },
                                onToggleExpand = { categoriesExpanded = !categoriesExpanded },
                                onOpenCategory = { detailTarget = LivingCostDetailTarget.Category(it) },
                                onCycleCategoryNecessity = onCycleCategoryNecessity
                            )
                        }
                        item(key = "p2_bottom_row") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap),
                                verticalAlignment = Alignment.Top
                            ) {
                                LivingCostRecurringSummaryCard(
                                    report = report,
                                    onClick = { detailTarget = LivingCostDetailTarget.Recurring },
                                    modifier = Modifier.weight(1f)
                                )
                                if (hasShock) {
                                    LivingCostOneOffSummaryCard(
                                        report = report,
                                        onOpenDetail = { detailTarget = LivingCostDetailTarget.OneOff },
                                        onToggleAll = onToggleAllOneOff,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .flScrollEdgeEffect(
                            listState = singleScroll,
                            sides = FLScrollEdgeSides.Vertical,
                            fadeDistance = edgeFadeDistance,
                            topOccludedPadding = topEdgeOcclusion,
                            bottomOccludedPadding = bottomEdgeOcclusion
                        )
                        .testTag("living_cost_p0_scroll"),
                    state = singleScroll,
                    contentPadding = insets,
                    verticalArrangement = gap
                ) {
                    item(key = "hero") {
                        LivingCostHeroCard(
                            report = report,
                            onOpenPeriodPicker = { periodPickerOpen = true },
                            onToggleAllOneOff = onToggleAllOneOff,
                            historicalHero = historicalHero,
                            onOpenFormula = { detailTarget = LivingCostDetailTarget.Formula }
                        )
                    }
                    if (!isInsufficient) {
                        item(key = "structure") {
                            LivingCostStructureCard(
                                report = report,
                                selectedBucket = selectedBucket,
                                onToggleBucket = toggleBucket,
                                stacked = false
                            )
                        }
                        item(key = "trend") {
                            LivingCostTrendCard(
                                report = report,
                                selectedIdx = selectedTrendIdx,
                                onSelectPoint = { selectedTrendIdx = it }
                            )
                        }
                        item(key = "categories") {
                            LivingCostCategoryCard(
                                report = report,
                                selectedBucket = selectedBucket,
                                expanded = categoriesExpanded,
                                twoColumns = false,
                                onClearFilter = { selectedBucket = null },
                                onToggleExpand = { categoriesExpanded = !categoriesExpanded },
                                onOpenCategory = { detailTarget = LivingCostDetailTarget.Category(it) },
                                onCycleCategoryNecessity = onCycleCategoryNecessity
                            )
                        }
                    }
                    item(key = "recurring") {
                        LivingCostRecurringSummaryCard(
                            report = report,
                            onClick = { detailTarget = LivingCostDetailTarget.Recurring }
                        )
                    }
                    if (hasShock) {
                        item(key = "oneoff") {
                            LivingCostOneOffSummaryCard(
                                report = report,
                                onOpenDetail = { detailTarget = LivingCostDetailTarget.OneOff },
                                onToggleAll = onToggleAllOneOff
                            )
                        }
                    }
                }
            }
        }

        FoldLedgerRetainedOverlay(Unit.takeIf { periodPickerOpen }) { _, open ->
            LivingCostPeriodPickerModal(
                initialPeriod = selection.period,
                initialStart = selection.customStart,
                initialEnd = selection.customEnd,
                anchorToday = report.anchorToday,
                open = open,
                onSelectPreset = { preset ->
                    onSelectPreset(preset)
                    periodPickerOpen = false
                },
                onApplyCustom = { s, e ->
                    onApplyCustomRange(s, e)
                    periodPickerOpen = false
                },
                onDismiss = { periodPickerOpen = false }
            )
        }

        FoldLedgerRetainedOverlay(detailTarget) { target, open ->
            LivingCostDetailModal(
                target = target,
                report = report,
                open = open,
                onDismiss = { detailTarget = null },
                onToggleAllOneOff = onToggleAllOneOff,
                onToggleSingleOneOff = onToggleSingleOneOff,
                onCycleCategoryNecessity = onCycleCategoryNecessity,
                onToggleCategoryRecurring = onToggleCategoryRecurring,
                onCycleTransactionNecessity = onCycleTransactionNecessity
            )
        }
    }
}
