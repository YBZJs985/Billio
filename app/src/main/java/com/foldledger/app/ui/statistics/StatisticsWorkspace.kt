package com.foldledger.app.ui.statistics

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import java.time.LocalDate
import com.foldledger.app.core.model.StatsDetailScope
import com.foldledger.app.core.model.StatsDetailPage
import com.foldledger.app.core.model.MonthlyTrendPoint
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerCardLevel
import com.foldledger.app.ui.components.FoldLedgerToolbarAction
import com.foldledger.app.ui.components.FoldLedgerPanelActions
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.OverlaySize

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.semantics.Role
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import com.foldledger.app.ui.components.foldLedgerCard
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.AppLayoutMode
import com.foldledger.app.core.adaptive.LocalDisplayCutoutInfo
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.adaptive.NavigationChromeType
import com.foldledger.app.core.adaptive.calculateTopHeaderCutoutClearance
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.model.MonthlyStatsSnapshot
import com.foldledger.app.core.model.PeriodComparison
import com.foldledger.app.core.model.PrimaryCategoryRankItem
import com.foldledger.app.core.model.StatsPeriodMode
import com.foldledger.app.core.model.StatsUiState
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.core.model.TrendGranularity
import com.foldledger.app.core.model.YearlyStatsSnapshot
import com.foldledger.app.ui.components.EdgeAwareVerticalScrollCard
import com.foldledger.app.ui.components.FoldLedgerSegmentedPill
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewDayGroup
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.PreviewSampleData
import com.foldledger.app.ui.designpreview.PreviewTransaction
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignDayGroupPill
import com.foldledger.app.ui.designpreview.redesign.RedesignMonthPill
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing
import com.foldledger.app.ui.designpreview.redesign.RedesignTabletPageHeader
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import com.foldledger.app.ui.designpreview.redesign.RedesignTransactionRow
import com.foldledger.app.ui.designpreview.redesign.RedesignTypeSegmentedPill
import com.foldledger.app.ui.designpreview.redesign.softFloatingShadow
import kotlin.math.abs

@Composable
internal fun StatisticsWorkspace(
    spec: AdaptiveLayoutSpec,
    stats: StatsUiState,
    topCutoutClearance: LocalizedCutoutClearance,
    onMonthClick: () -> Unit = {},
    onSelectPeriodMode: (StatsPeriodMode) -> Unit,
    onSelectFocusType: (TransactionType) -> Unit,
    onShiftYear: (Int) -> Unit,
    onSelectTrendGranularity: (TrendGranularity) -> Unit,
    onSelectDrillPrimary: (Long?) -> Unit,
    onSelectDrillSub: (Long?) -> Unit,
    onSelectTrendDay: (Int?) -> Unit,
    onSelectTrendMonth: (Int?) -> Unit,
    onDrillIntoMonth: (Int, Int) -> Unit,
    onSelectTransaction: (PreviewTransaction) -> Unit,
    modifier: Modifier = Modifier,
    onOpenDetails: (StatsDetailScope) -> Unit = {},
    onToggleDirectSub: () -> Unit = {}
) {
    val useBottomBar = spec.navigationChrome == NavigationChromeType.BOTTOM_BAR
    val hPad = RedesignSpacing.OuterHorizontal
    val vPad = RedesignSpacing.OuterVertical

    if (spec.isDualPane) {
        val cutoutInfo = LocalDisplayCutoutInfo.current
        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(
                    start = RedesignSpacing.OuterHorizontal,
                    end = RedesignSpacing.OuterHorizontal,
                    top = RedesignSpacing.OuterVertical,
                    bottom = 0.dp
                )
        ) {
            val baseOffsetX = if (spec.navRailSide == NavRailSide.LEFT) 80f else 0f
            val gutterDp = if (spec.hingeGapDp > 0) spec.hingeGapDp.toFloat() else RedesignSpacing.PaneGutter.value
            val halfW = ((maxWidth.value - gutterDp) * 0.5f).coerceAtLeast(160f)
            val leftClearance = calculateTopHeaderCutoutClearance(
                cutoutInfo = cutoutInfo,
                slotLeftDp = baseOffsetX,
                slotRightDp = baseOffsetX + halfW,
                slotTopDp = 0f,
                slotHeightDp = 56f
            )
            val rightClearance = calculateTopHeaderCutoutClearance(
                cutoutInfo = cutoutInfo,
                slotLeftDp = baseOffsetX + halfW + gutterDp,
                slotRightDp = baseOffsetX + maxWidth.value,
                slotTopDp = 0f,
                slotHeightDp = 56f
            )
            val rightScrollState = rememberScrollState()
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("stats_dual_pane"),
                horizontalArrangement = Arrangement.spacedBy(gutterDp.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(top = leftClearance.topDp.dp),
                    verticalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)
                ) {
                    StatisticsHeaderRow(
                        useBottomBar = false,
                        stats = stats,
                        topCutoutClearance = leftClearance,
                        onMonthClick = onMonthClick,
                        onShiftYear = onShiftYear,
                        onSelectFocusType = onSelectFocusType
                    )
                    StatsPeriodSwitchRow(
                        periodMode = stats.periodMode,
                        trendGranularity = stats.trendGranularity,
                        onSelectPeriodMode = onSelectPeriodMode,
                        onSelectTrendGranularity = onSelectTrendGranularity
                    )
                    Column(
                        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                            .padding(bottom = RedesignSpacing.OuterVertical),
                        verticalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)
                    ) {
                        StatisticsOverviewAndCharts(
                            isMediumPortrait = false,
                            stats = stats,
                            onSelectDrillPrimary = onSelectDrillPrimary,
                            onSelectTrendDay = onSelectTrendDay,
                            onSelectTrendMonth = onSelectTrendMonth,
                            onDrillIntoMonth = onDrillIntoMonth
                        )
                    }
                }

                EdgeAwareVerticalScrollCard(
                    scrollState = rightScrollState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    bottomOuterMargin = RedesignSpacing.OuterVertical,
                    innerHorizontalPadding = 18.dp,
                    innerTopPadding = 16.dp + rightClearance.topDp.dp,
                    innerBottomPadding = 18.dp
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        StatisticsDetailAndDrillSection(
                            stats = stats,
                            headerClearance = rightClearance,
                            onSelectDrillPrimary = onSelectDrillPrimary,
                            onSelectDrillSub = onSelectDrillSub,
                            onSelectTrendMonth = onSelectTrendMonth,
                            onDrillIntoMonth = onDrillIntoMonth,
                            onOpenDetails = onOpenDetails,
                            onToggleDirectSub = onToggleDirectSub
                        )
                    }
                }
            }
        }
        return
    }

    val isMediumPortrait = spec.layoutMode == AppLayoutMode.MEDIUM_PORTRAIT
    val singleScrollState = rememberScrollState()
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (!useBottomBar) Modifier.navigationBarsPadding() else Modifier),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .then(
                    if (isMediumPortrait) {
                        Modifier.widthIn(max = (spec.contentMaxWidthDp ?: 680).dp)
                    } else {
                        Modifier
                    }
                )
                .fillMaxSize()
                .padding(
                    start = hPad,
                    end = hPad,
                    top = vPad + topCutoutClearance.topDp.dp,
                    bottom = vPad
                )
                .testTag("stats_single_pane"),
            verticalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)
        ) {
            StatisticsHeaderRow(
                useBottomBar = useBottomBar,
                stats = stats,
                topCutoutClearance = topCutoutClearance,
                onMonthClick = onMonthClick,
                onShiftYear = onShiftYear,
                onSelectFocusType = onSelectFocusType
            )
            StatsPeriodSwitchRow(
                periodMode = stats.periodMode,
                trendGranularity = stats.trendGranularity,
                onSelectPeriodMode = onSelectPeriodMode,
                onSelectTrendGranularity = onSelectTrendGranularity
            )
            Column(
                modifier = Modifier.weight(1f).verticalScroll(singleScrollState)
                    .padding(bottom = RedesignSpacing.OuterVertical),
                verticalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)
            ) {
                StatisticsOverviewAndCharts(
                    isMediumPortrait = isMediumPortrait,
                    stats = stats,
                    onSelectDrillPrimary = onSelectDrillPrimary,
                    onSelectTrendDay = onSelectTrendDay,
                    onSelectTrendMonth = onSelectTrendMonth,
                    onDrillIntoMonth = onDrillIntoMonth
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .foldLedgerCard()
                        .padding(RedesignSpacing.CardPadding),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatisticsDetailAndDrillSection(
                        stats = stats,
                        headerClearance = LocalizedCutoutClearance(),
                        onSelectDrillPrimary = onSelectDrillPrimary,
                        onSelectDrillSub = onSelectDrillSub,
                        onSelectTrendMonth = onSelectTrendMonth,
                        onDrillIntoMonth = onDrillIntoMonth,
                        onOpenDetails = onOpenDetails,
                        onToggleDirectSub = onToggleDirectSub
                    )
                }
            }
        }
    }
}

@Composable
private fun StatisticsHeaderRow(
    useBottomBar: Boolean,
    stats: StatsUiState,
    topCutoutClearance: LocalizedCutoutClearance,
    onMonthClick: () -> Unit,
    onShiftYear: (Int) -> Unit,
    onSelectFocusType: (TransactionType) -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    val isYearScoped = stats.periodMode == StatsPeriodMode.YEARLY ||
        (stats.periodMode == StatsPeriodMode.TREND && stats.trendGranularity == TrendGranularity.MONTHLY)

    val headerMod = Modifier.padding(start = topCutoutClearance.startDp.dp, end = topCutoutClearance.endDp.dp)

    if (!useBottomBar) {
        RedesignTabletPageHeader(
            title = "统计",
            monthLabel = if (isYearScoped) null else stats.monthlyStats.yearMonth.displayCn,
            onMonthClick = onMonthClick,
            modifier = headerMod
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isYearScoped) {
                    YearStepperPill(year = stats.selectedYear, onShiftYear = onShiftYear)
                }
                RedesignTypeSegmentedPill(selectedType = stats.focusType, onSelectType = onSelectFocusType)
            }
        }
    } else {
        Column(modifier = headerMod.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isYearScoped) {
                    YearStepperPill(year = stats.selectedYear, onShiftYear = onShiftYear)
                } else {
                    RedesignMonthPill(
                        yearText = stats.monthlyStats.yearMonth.yearText,
                        monthText = stats.monthlyStats.yearMonth.monthText,
                        compact = true,
                        onClick = onMonthClick
                    )
                }
                RedesignTypeSegmentedPill(selectedType = stats.focusType, onSelectType = onSelectFocusType)
            }
            Text(
                text = if (isYearScoped) "${stats.selectedYear}年度统计" else "${stats.monthlyStats.yearMonth.displayCn}统计",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = RedesignTokens.InkPrimary
                )
            )
        }
    }
}

@Composable
private fun YearStepperPill(
    year: Int,
    onShiftYear: (Int) -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .softFloatingShadow(cornerRadius = 999.dp, backgroundColor = RedesignTokens.PillSurface, elevationDp = 1.5.dp, blurDp = 5.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(RedesignTokens.PillSurface)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = previewIcon(PreviewIconKey.CHEVRON_LEFT),
            contentDescription = "上一年",
            tint = RedesignTokens.InkPrimary,
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(999.dp))
                .clickable { onShiftYear(-1) }
                .padding(8.dp)
        )
        Text(
            text = "${year}年",
            style = TextStyle(
                fontFamily = fonts.numeric,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = RedesignTokens.InkPrimary,
                fontFeatureSettings = "tnum"
            )
        )
        Icon(
            imageVector = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
            contentDescription = "下一年",
            tint = RedesignTokens.InkPrimary,
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(999.dp))
                .clickable { onShiftYear(1) }
                .padding(8.dp)
        )
    }
}

@Composable
private fun StatsPeriodSwitchRow(
    periodMode: StatsPeriodMode,
    trendGranularity: TrendGranularity,
    onSelectPeriodMode: (StatsPeriodMode) -> Unit,
    onSelectTrendGranularity: (TrendGranularity) -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    val modes = listOf(StatsPeriodMode.MONTHLY, StatsPeriodMode.YEARLY, StatsPeriodMode.TREND)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        FoldLedgerSegmentedPill(
            liquid = true,
            options = listOf("月度", "年度", "趋势"),
            selectedIndex = modes.indexOf(periodMode).coerceAtLeast(0),
            onSelect = { idx -> onSelectPeriodMode(modes[idx]) },
            modifier = Modifier.width(196.dp),
            height = 34.dp
        )

        if (periodMode == StatsPeriodMode.TREND) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(RedesignTokens.SoftRecessedBg)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                listOf(
                    TrendGranularity.DAILY to "每日",
                    TrendGranularity.MONTHLY to "每月"
                ).forEach { (gran, label) ->
                    val selected = trendGranularity == gran
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) RedesignTokens.AccentYellow else Color.Transparent)
                            .clickable { onSelectTrendGranularity(gran) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = label,
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                color = if (selected) RedesignTokens.OnAccentYellow else RedesignTokens.InkSecondary
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatisticsOverviewAndCharts(
    isMediumPortrait: Boolean,
    stats: StatsUiState,
    onSelectDrillPrimary: (Long?) -> Unit,
    onSelectTrendDay: (Int?) -> Unit,
    onSelectTrendMonth: (Int?) -> Unit,
    onDrillIntoMonth: (Int, Int) -> Unit
) {
    val waitingForYear = stats.yearPending &&
        (stats.periodMode == StatsPeriodMode.YEARLY ||
            stats.periodMode == StatsPeriodMode.TREND && stats.trendGranularity == TrendGranularity.MONTHLY)
    if (waitingForYear) {
        FoldLedgerCard { Text("读取年度汇总…", color = RedesignTokens.InkSecondary) }
        return
    }
    key(stats.periodMode) {
        val mode = stats.periodMode
        when (mode) {
            StatsPeriodMode.MONTHLY -> {
                val m = stats.monthlyStats
                val avgLabel = if (m.averageDivisorDays > 0) "日均支出(${m.averageDivisorDays}天)" else "日均支出"
                if (isMediumPortrait) {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val leftInnerW = ((maxWidth.value - RedesignSpacing.PaneGutter.value) * 0.5f -
                            RedesignSpacing.CardPadding.value * 2f).coerceAtLeast(100f)
                        val stackSub = leftInnerW < 290f
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(RedesignSpacing.PaneGutter)
                        ) {
                            PeriodHeroSummaryCard(
                                expenseMinor = m.totalExpenseMinor,
                                incomeMinor = m.totalIncomeMinor,
                                balanceMinor = m.netBalanceMinor,
                                avgLabel = avgLabel,
                                avgMinor = m.dailyAvgExpenseMinor,
                                stackSubMetrics = stackSub,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                            m.comparison?.let { comp ->
                                MonthComparisonCard(
                                    comparison = comp,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                        }
                    }
                } else {
                    PeriodHeroSummaryCard(
                        expenseMinor = m.totalExpenseMinor,
                        incomeMinor = m.totalIncomeMinor,
                        balanceMinor = m.netBalanceMinor,
                        avgLabel = avgLabel,
                        avgMinor = m.dailyAvgExpenseMinor
                    )
                    m.comparison?.let { MonthComparisonCard(comparison = it) }
                }

                CategoryDonutShareCard(
                    rankings = m.categoryRankings,
                    totalMinor = if (stats.focusType == TransactionType.EXPENSE) m.totalExpenseMinor else m.totalIncomeMinor,
                    focusType = stats.focusType,
                    selectedPrimaryId = stats.selectedPrimaryCategoryId,
                    onSelectPrimary = onSelectDrillPrimary
                )
                DailyTrendLineChartCard(
                    title = "日收支趋势",
                    points = m.dailyPoints,
                    focusType = stats.focusType,
                    selectedDay = stats.selectedTrendDay,
                    onSelectDay = onSelectTrendDay
                )
            }

            StatsPeriodMode.YEARLY -> {
                val y = stats.yearlyStats
                PeriodHeroSummaryCard(
                    expenseMinor = y.totalExpenseMinor,
                    incomeMinor = y.totalIncomeMinor,
                    balanceMinor = y.netBalanceMinor,
                    avgLabel = "月均支出",
                    avgMinor = y.monthlyAvgExpenseMinor
                )
                val trend: @Composable (Modifier) -> Unit = { chartModifier ->
                    YearlyBarChartCard(
                        modifier = chartModifier,
                        compactLabels = isMediumPortrait,
                        year = y.year,
                        points = y.monthlyPoints,
                        focusType = stats.focusType,
                        selectedMonth = stats.selectedTrendMonth,
                        onSelectMonth = { onSelectTrendMonth(it) },
                        onDrillIntoMonth = { month -> onDrillIntoMonth(y.year, month) }
                    )
                }
                val categories: @Composable (Modifier) -> Unit = { chartModifier ->
                    CategoryDonutShareCard(
                        modifier = chartModifier,
                        stackLegend = isMediumPortrait,
                        rankings = y.categoryRankings,
                        totalMinor = if (stats.focusType == TransactionType.EXPENSE) y.totalExpenseMinor else y.totalIncomeMinor,
                        focusType = stats.focusType,
                        selectedPrimaryId = stats.selectedPrimaryCategoryId,
                        onSelectPrimary = onSelectDrillPrimary
                    )
                }
                if (isMediumPortrait) {
                    Row(horizontalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)) {
                        trend(Modifier.weight(1.2f))
                        categories(Modifier.weight(1f))
                    }
                } else {
                    trend(Modifier)
                    categories(Modifier)
                }
            }

            StatsPeriodMode.TREND -> {
                if (stats.trendGranularity == TrendGranularity.DAILY) {
                    val m = stats.monthlyStats
                    DailyTrendLineChartCard(
                        title = "${m.yearMonth.displayCn} 每日${if (stats.focusType == TransactionType.EXPENSE) "支出" else "收入"}趋势",
                        points = m.dailyPoints,
                        focusType = stats.focusType,
                        selectedDay = stats.selectedTrendDay,
                        onSelectDay = { onSelectTrendDay(it) }
                    )
                    val avgLabel = if (m.averageDivisorDays > 0) "日均支出(${m.averageDivisorDays}天)" else "日均支出"
                    PeriodHeroSummaryCard(
                        expenseMinor = m.totalExpenseMinor,
                        incomeMinor = m.totalIncomeMinor,
                        balanceMinor = m.netBalanceMinor,
                        avgLabel = avgLabel,
                        avgMinor = m.dailyAvgExpenseMinor
                    )
                } else {
                    val y = stats.yearlyStats
                    MonthlyTrendLineChartCard(
                        title = "${y.year}年 每月${if (stats.focusType == TransactionType.EXPENSE) "支出" else "收入"}趋势",
                        points = y.monthlyPoints,
                        focusType = stats.focusType,
                        selectedMonth = stats.selectedTrendMonth,
                        onSelectMonth = { onSelectTrendMonth(it) }
                    )
                    PeriodHeroSummaryCard(
                        expenseMinor = y.totalExpenseMinor,
                        incomeMinor = y.totalIncomeMinor,
                        balanceMinor = y.netBalanceMinor,
                        avgLabel = "月均支出",
                        avgMinor = y.monthlyAvgExpenseMinor
                    )
                }
            }
        }
    }
}

@Composable
private fun PeriodHeroSummaryCard(
    expenseMinor: Long,
    incomeMinor: Long,
    balanceMinor: Long,
    avgLabel: String,
    avgMinor: Long,
    stackSubMetrics: Boolean = false,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val balancePrefix = if (balanceMinor >= 0L) "+" else ""
    Column(
        modifier = modifier
            .fillMaxWidth()
            .foldLedgerCard()
            .padding(RedesignSpacing.CardPadding)
            .testTag("stats_hero_summary"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "总支出",
                    style = TextStyle(fontFamily = fonts.sans, fontSize = 12.sp, color = RedesignTokens.InkSecondary)
                )
                Text(
                    text = "¥${PreviewSampleData.formatAmount(expenseMinor)}",
                    style = TextStyle(
                        fontFamily = fonts.numeric,
                        fontWeight = FontWeight.Bold,
                        fontSize = 25.sp,
                        color = RedesignTokens.InkPrimary,
                        fontFeatureSettings = "tnum"
                    )
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = avgLabel,
                    style = TextStyle(fontFamily = fonts.sans, fontSize = 11.5.sp, color = RedesignTokens.InkMuted)
                )
                Text(
                    text = "¥${PreviewSampleData.formatAmount(avgMinor)}",
                    style = TextStyle(
                        fontFamily = fonts.numeric,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = RedesignTokens.InkPrimary,
                        fontFeatureSettings = "tnum"
                    )
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(RedesignTokens.SoftRecessedBg)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            if (stackSubMetrics) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "总收入 ¥${PreviewSampleData.formatAmount(incomeMinor)}",
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.5.sp,
                            color = RedesignTokens.IncomeGreen,
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "收支结余 $balancePrefix¥${PreviewSampleData.formatAmount(balanceMinor)}",
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            color = RedesignTokens.InkPrimary,
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "总收入 ¥${PreviewSampleData.formatAmount(incomeMinor)}",
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = RedesignTokens.IncomeGreen,
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1
                    )
                    Text(
                        text = "收支结余 $balancePrefix¥${PreviewSampleData.formatAmount(balanceMinor)}",
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = RedesignTokens.InkPrimary,
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthComparisonCard(
    comparison: PeriodComparison,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val delta = comparison.expenseDeltaMinor
    val deltaLabel = when {
        delta > 0L -> "增加 ¥${PreviewSampleData.formatAmount(delta)}"
        delta < 0L -> "减少 ¥${PreviewSampleData.formatAmount(abs(delta))}"
        else -> "持平"
    }
    val scopePrefix = if (comparison.isMonthToDate) "较上月同期支出" else "较上月支出"
    val prevScopePrefix = if (comparison.isMonthToDate) "上月同期" else "上月"
    val pctLabel = comparison.expenseChangeRatio?.let { r ->
        val sign = if (r >= 0) "+" else ""
        String.format(java.util.Locale.ROOT, "%s%.1f%%", sign, r * 100.0)
    } ?: if (comparison.isMonthToDate) "上月同期无支出" else "上月无支出"
    val deltaColor = when {
        delta > 0L -> RedesignTokens.DangerRed
        delta < 0L -> RedesignTokens.IncomeGreen
        else -> RedesignTokens.InkSecondary
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .foldLedgerCard()
            .padding(RedesignSpacing.CardPadding)
            .testTag("stats_month_comparison"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "${comparison.currentRangeLabel} vs ${comparison.previousRangeLabel}",
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = RedesignTokens.InkSecondary
            )
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$scopePrefix$deltaLabel",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = deltaColor
                ),
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(RedesignTokens.SoftRecessedBg)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = pctLabel,
                    style = TextStyle(
                        fontFamily = fonts.numeric,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = deltaColor,
                        fontFeatureSettings = "tnum"
                    )
                )
            }
        }
        Text(
            text = "${prevScopePrefix}支出 ¥${PreviewSampleData.formatAmount(comparison.previousExpenseMinor)} · ${prevScopePrefix}收入 ¥${PreviewSampleData.formatAmount(comparison.previousIncomeMinor)}",
            style = TextStyle(
                fontFamily = fonts.numeric,
                fontSize = 11.5.sp,
                color = RedesignTokens.InkMuted,
                fontFeatureSettings = "tnum"
            )
        )
    }
}

@Composable
private fun StatisticsDetailAndDrillSection(
    stats: StatsUiState,
    headerClearance: LocalizedCutoutClearance,
    onSelectDrillPrimary: (Long?) -> Unit,
    onSelectDrillSub: (Long?) -> Unit,
    onSelectTrendMonth: (Int?) -> Unit,
    onDrillIntoMonth: (Int, Int) -> Unit,
    onOpenDetails: (StatsDetailScope) -> Unit,
    onToggleDirectSub: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    val yearScoped = stats.periodMode == StatsPeriodMode.YEARLY ||
        (stats.periodMode == StatsPeriodMode.TREND && stats.trendGranularity == TrendGranularity.MONTHLY)
    val rankings = if (yearScoped) stats.yearlyStats.categoryRankings else stats.monthlyStats.categoryRankings
    val primary = rankings.firstOrNull { it.primaryCategoryId == stats.selectedPrimaryCategoryId }
    if (yearScoped && stats.yearPending) return

    if (yearScoped && primary == null) {
        YearMonthSummaries(
            stats.yearlyStats.monthlyPoints,
            stats.selectedTrendMonth,
            onSelectTrendMonth,
            onDrillIntoMonth,
            onOpenDetails
        )
    }
    if (!yearScoped && stats.selectedTrendDay != null) {
        val day = stats.monthlyStats.dailyPoints.firstOrNull { it.dayOfMonth == stats.selectedTrendDay }
        if (day != null) {
            Text("${day.dayOfMonth}日 · ${day.txCount} 笔", color = RedesignTokens.InkPrimary, fontWeight = FontWeight.SemiBold)
            FoldLedgerToolbarAction("查看账单", {
                onOpenDetails(StatsDetailScope("${day.date} 账单", day.date, day.date.plusDays(1)))
            })
        }
    }
    if (primary != null) {
        val start = if (yearScoped) LocalDate.of(stats.selectedYear, 1, 1) else stats.monthlyStats.yearMonth.toJavaYearMonth().atDay(1)
        val end = if (yearScoped) start.plusYears(1) else start.plusMonths(1)
        val sub = primary.subItems.firstOrNull {
            if (it.subCategoryId == null) stats.selectedDirectSub else it.subCategoryId == stats.selectedSubCategoryId
        }
        val period = if (yearScoped) "${stats.selectedYear}年" else stats.monthlyStats.yearMonth.displayCn
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${primary.name}分析", modifier = Modifier.weight(1f), color = RedesignTokens.InkPrimary,
                fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            FoldLedgerToolbarAction("返回汇总", { onSelectDrillPrimary(null) })
        }
        if (yearScoped) {
            MonthlyTrendLineChartCard(
                title = "${primary.name} · 月度趋势",
                points = stats.categoryMonthlyPoints[primary.primaryCategoryId].orEmpty(),
                focusType = stats.focusType,
                selectedMonth = stats.selectedTrendMonth,
                onSelectMonth = onSelectTrendMonth,
                cardLevel = FoldLedgerCardLevel.Inset
            )
        }
        Text("二级分类汇总", color = RedesignTokens.InkSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        primary.subItems.forEach { item ->
            val selected = item == sub
            Row(
                modifier = Modifier.fillMaxWidth().foldLedgerCard(FoldLedgerCardLevel.Inset)
                    .clickable {
                        if (item.subCategoryId == null) onToggleDirectSub()
                        else onSelectDrillSub(item.subCategoryId)
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(item.name, Modifier.weight(1f), color = if (selected) RedesignTokens.InkPrimary else RedesignTokens.InkPrimary,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp)
                Text("${item.txCount}笔 · ${MoneyFormatter.formatDisplay(item.amountMinor)}", fontSize = 12.sp,
                    color = RedesignTokens.InkSecondary)
            }
        }
        val month = stats.selectedTrendMonth?.takeIf { yearScoped && it in 1..12 }
        val filterStart = month?.let { LocalDate.of(stats.selectedYear, it, 1) } ?: start
        val filterEnd = if (month != null) filterStart.plusMonths(1) else end
        val detailPeriod = if (month != null) "${stats.selectedYear}年${month}月" else period
        FoldLedgerToolbarAction("查看账单", {
            onOpenDetails(StatsDetailScope(
                "$detailPeriod · ${sub?.name ?: primary.name}", filterStart, filterEnd,
                stats.focusType, primary.primaryCategoryId, sub?.subCategoryId, stats.selectedDirectSub
            ))
        })
    }

    Text(
        text = if (stats.focusType == TransactionType.EXPENSE) "一级分类消费排行" else "一级分类收入排行",
        style = TextStyle(
            fontFamily = fonts.sans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.5.sp,
            color = RedesignTokens.InkSecondary
        ),
        modifier = Modifier.padding(start = headerClearance.startDp.dp, end = headerClearance.endDp.dp)
    )

    if (rankings.isEmpty()) {
        StatsEmptyBlock(message = "暂无分类排行数据")
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rankings.forEachIndexed { idx, item ->
            val selected = item.primaryCategoryId == stats.selectedPrimaryCategoryId
            val barColor = StatsChartPalette[idx % StatsChartPalette.size]
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) RedesignTokens.AccentYellowSoft else RedesignTokens.SoftRecessedBg)
                    .then(
                        if (selected) Modifier.border(1.2.dp, RedesignTokens.AccentYellow, RoundedCornerShape(14.dp))
                        else Modifier
                    )
                    .clickable { onSelectDrillPrimary(item.primaryCategoryId.takeUnless { selected }) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CategoryIconView(
                        iconKey = item.iconKey,
                        slot = CategoryIconSlot.SUB_CATEGORY,
                        categoryLabel = item.name
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = item.name,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = RedesignTokens.InkPrimary
                        ),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.txCount}笔 · ¥${PreviewSampleData.formatAmount(item.amountMinor)}",
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = RedesignTokens.InkPrimary,
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(RedesignTokens.SheetSurface)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(item.ratio.coerceIn(0.04f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(barColor)
                    )
                }
            }
        }
    }

}

@Composable
private fun YearMonthSummaries(
    months: List<MonthlyTrendPoint>,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    onViewMonth: (Int, Int) -> Unit,
    onOpenDetails: (StatsDetailScope) -> Unit
) {
    val year = months.firstOrNull()?.yearMonth?.year
    var expanded by rememberSaveable(year) { mutableStateOf(false) }
    val showMonths = expanded || selected != null
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("月度汇总", modifier = Modifier.weight(1f), color = RedesignTokens.InkPrimary, fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold)
        FoldLedgerToolbarAction(if (showMonths) "收起" else "展开月份", {
            expanded = !showMonths
            if (showMonths) onSelect(null)
        })
    }
    if (!showMonths) return
    months.forEach { month ->
        val active = month.monthValue == selected
        FoldLedgerCard(level = FoldLedgerCardLevel.Inset) {
            Row(
                Modifier.fillMaxWidth().clickable { onSelect(month.monthValue.takeUnless { active }) }
                    .heightIn(min = 38.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${month.monthValue}月", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold,
                    color = RedesignTokens.InkPrimary, fontSize = 14.sp)
                Text("${month.txCount} 笔", color = RedesignTokens.InkSecondary, fontSize = 12.sp)
            }
            if (active) {
                Text("支出 ${MoneyFormatter.formatDisplay(month.expenseMinor)} · 收入 ${MoneyFormatter.formatDisplay(month.incomeMinor)}",
                    color = RedesignTokens.InkPrimary, fontSize = 13.sp)
                Text("结余 ${MoneyFormatter.formatDisplay(month.balanceMinor)}", color = RedesignTokens.InkSecondary, fontSize = 13.sp)
                FoldLedgerPanelActions {
                    FoldLedgerToolbarAction("查看账单", {
                        onOpenDetails(StatsDetailScope(
                            "${month.yearMonth.year}年${month.monthValue}月账单",
                            month.yearMonth.atDay(1), month.yearMonth.plusMonths(1).atDay(1)
                        ))
                    })
                    FoldLedgerToolbarAction("月度统计", { onViewMonth(month.yearMonth.year, month.monthValue) }, emphasized = true)
                }
            }
        }
    }
}

@Composable
internal fun StatisticsDetailDialog(
    page: StatsDetailPage,
    onPage: (Int) -> Unit,
    onSelectTransaction: ((PreviewTransaction) -> Unit)?,
    onDismiss: () -> Unit,
    open: Boolean = true,
    emptyLabel: String = "本页暂无账单"
) {
    val previous = remember(page.scope) { androidx.compose.runtime.mutableStateOf<StatsDetailPage?>(null) }
    androidx.compose.runtime.SideEffect { if (!page.loading) previous.value = page }
    val visible = if (page.loading) previous.value ?: page else page
    val needsPagination = visible.page > 0 || visible.hasNext
    FoldLedgerModalContainer(onDismissRequest = onDismiss, size = OverlaySize.WORKSPACE, open = open) {
        FoldLedgerModalHeader(title = page.scope.title, onClose = onDismiss)
        if (visible.groups.isEmpty()) {
            Text(
                if (page.loading) "读取账单…" else emptyLabel,
                color = RedesignTokens.InkSecondary,
                modifier = Modifier.padding(vertical = 12.dp)
            )
        } else {
            key(visible.scope, visible.page) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = needsPagination).testTag("stats_detail_list"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    visible.groups.forEach { group ->
                        item(key = "day_${group.dateKey}") { RedesignDayGroupPill(group = group, compact = true) }
                        items(group.items, key = { it.id }) { tx ->
                            if (group.items.first().id != tx.id) HorizontalDivider(thickness = FoldLedgerWorkspaceTokens.DividerThickness, color = FoldLedgerColors.InputBorderSubtle)
                            RedesignTransactionRow(item = tx, compact = true, onClick = onSelectTransaction?.let { select ->
                                { if (!page.loading) select(tx) }
                            })
                        }
                    }
                }
            }
        }
        if (needsPagination) {
            val prevEnabled = !page.loading && page.page > 0
            val nextEnabled = !page.loading && page.hasNext
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(
                    thickness = FoldLedgerWorkspaceTokens.DividerThickness,
                    color = FoldLedgerColors.InputBorderSubtle
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                enabled = prevEnabled,
                                role = Role.Button,
                                onClick = { onPage(-1) }
                            )
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                            .testTag("stats_detail_prev_page"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = previewIcon(PreviewIconKey.CHEVRON_LEFT),
                            contentDescription = null,
                            tint = if (prevEnabled) RedesignTokens.InkPrimary else RedesignTokens.InkMuted.copy(alpha = 0.45f),
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "上一页",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (prevEnabled) RedesignTokens.InkPrimary else RedesignTokens.InkMuted.copy(alpha = 0.45f)
                        )
                    }
                    Text(
                        text = "第 ${page.page + 1} 页",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = RedesignTokens.InkMuted
                    )
                    Row(
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                enabled = nextEnabled,
                                role = Role.Button,
                                onClick = { onPage(1) }
                            )
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                            .testTag("stats_detail_next_page"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "下一页",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (nextEnabled) RedesignTokens.InkPrimary else RedesignTokens.InkMuted.copy(alpha = 0.45f)
                        )
                        Icon(
                            imageVector = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
                            contentDescription = null,
                            tint = if (nextEnabled) RedesignTokens.InkPrimary else RedesignTokens.InkMuted.copy(alpha = 0.45f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}
