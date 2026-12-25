package com.foldledger.app.ui.statistics
import androidx.compose.foundation.layout.widthIn
import com.foldledger.app.ui.components.VisibleCategories
import com.foldledger.app.ui.components.compositionSlices
import com.foldledger.app.ui.components.displayedShare
import com.foldledger.app.ui.components.FoldLedgerEmptyGraphic
import com.foldledger.app.ui.designpreview.SplitAmountText
import androidx.compose.ui.text.TextStyle

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.FoldingPosture
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.PrimaryCategoryRankItem
import com.foldledger.app.core.model.ReportPeriod
import com.foldledger.app.core.model.ReportPoint
import com.foldledger.app.core.model.ReportRange
import com.foldledger.app.core.model.StatisticsReport
import com.foldledger.app.core.model.StatsDetailScope
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.core.model.YearMonthKey
import com.foldledger.app.ui.components.FoldLedgerAmount
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerCardLevel
import com.foldledger.app.ui.components.FoldLedgerCompositionRing
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerMonthPickerAnchor
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerPanelActions
import com.foldledger.app.ui.components.FoldLedgerPickerField
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.FoldLedgerSegmentedPill
import com.foldledger.app.ui.components.sectionRule
import com.foldledger.app.ui.components.FoldLedgerStepMotion
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.FLTopChromeEdgeBackdrop
import com.foldledger.app.ui.components.FoldLedgerWorkArea
import com.foldledger.app.ui.components.LocalFLBottomBarHeight
import com.foldledger.app.ui.components.LocalFLHasBottomNavChrome
import com.foldledger.app.ui.components.flEffectiveBottomEdgeOcclusion
import com.foldledger.app.ui.components.flEffectiveTopEdgeOcclusion
import com.foldledger.app.ui.components.LocalMonthPickerSelection
import com.foldledger.app.ui.components.LocalMotionPlayback
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.MonthPickerSelection
import com.foldledger.app.ui.components.MotionTravel
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.PickerYears
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldSettleOnChange
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

@Composable
internal fun StatisticsReportWorkspace(
    spec: AdaptiveLayoutSpec,
    topCutoutClearance: LocalizedCutoutClearance,
    model: StatisticsReportViewModel,
    onOpenDetails: (StatsDetailScope) -> Unit,
    livingCostModel: LivingCostViewModel? = null
) {
    val range by model.range.collectAsStateWithLifecycle()
    val monthStartDay by model.monthStartDay.collectAsStateWithLifecycle()
    var subMode by rememberSaveable { mutableStateOf(0) } // 0 = 收支报表, 1 = 生活成本
    val report = if (subMode == 0) {
        model.report.collectAsStateWithLifecycle().value?.takeIf { it.range == range }
    } else null
    var type by rememberSaveable { mutableStateOf(TransactionType.EXPENSE) }
    var primaryId by rememberSaveable(range.start.toString(), range.end.toString(), type) { mutableStateOf<Long?>(null) }
    var pointIndex by rememberSaveable(range.start.toString(), range.end.toString(), type) { mutableStateOf<Int?>(null) }
    var habitsOpen by rememberSaveable { mutableStateOf(false) }
    val showHabits = subMode == 0 && habitsOpen && type == TransactionType.EXPENSE
    val habits = if (showHabits) model.habits.collectAsStateWithLifecycle().value else null
    LaunchedEffect(range, showHabits) { model.showHabits(range.takeIf { showHabits }) }

    val mainScroll = rememberLazyListState()
    val sideScroll = rememberLazyListState()
    val columns = spec.isDualPane || spec.windowWidthDp >= 600
    val modeStateHolder = rememberSaveableStateHolder()
    val density = LocalDensity.current
    val initialTopChromeDp = (topCutoutClearance.topDp + if (subMode == 0) 96f else 56f).dp
    var topChromeDp by remember { mutableStateOf(initialTopChromeDp) }
    Box(Modifier.fillMaxSize().padding(horizontal = RedesignSpacing.OuterHorizontal).testTag("statistics_workspace")) {
        modeStateHolder.SaveableStateProvider(subMode) {
            if (subMode == 1 && livingCostModel != null) {
                LivingCostWorkspace(
                    spec = spec,
                    model = livingCostModel,
                    topChromePadding = topChromeDp,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (report == null) {
                Box(Modifier.fillMaxSize().padding(top = topChromeDp), contentAlignment = Alignment.Center) {
                    Text("读取统计…", color = RedesignTokens.InkSecondary)
                }
            } else {
                val rankings = report.rankings.getValue(type)
                val primary = rankings.firstOrNull { it.primaryCategoryId == primaryId }
                val overview: LazyListScope.() -> Unit = { item("overview") { ReportOverview(report, type) } }
                val trends: LazyListScope.() -> Unit = {
                    if (report.points.any { it.hasTrendData(range.mode, type) }) item("trend") {
                        Box(Modifier.sectionRule(top = true, inset = 4.dp)) {
                            ReportTrend(report, type, pointIndex, { pointIndex = it }, onOpenDetails, model::select, monthStartDay)
                        }
                    }
                }
                val categories: LazyListScope.() -> Unit = {
                    item("rankings") {
                        Box(Modifier.sectionRule(top = !columns, inset = 4.dp)) {
                            CategoryRanking(report, rankings, primary, type, { primaryId = it }, onOpenDetails)
                        }
                    }
                }
                val spending: LazyListScope.() -> Unit = {
                    if (type == TransactionType.EXPENSE && report.points.any { it.expenseCount > 0 }) item("habits") {
                        Box(Modifier.sectionRule(top = true, inset = 4.dp)) {
                            SpendingHabitsCard(habitsOpen, { habitsOpen = !habitsOpen }, habits?.takeIf { it.first == range }?.second)
                        }
                    }
                }
                val bottomOverlay = LocalFLBottomBarHeight.current
                val hasFloatingBottom = LocalFLHasBottomNavChrome.current
                val bottomEdgeOcclusion = flEffectiveBottomEdgeOcclusion(bottomOverlay, hasFloatingBottom)
                val topEdgeOcclusion = flEffectiveTopEdgeOcclusion(topChromeDp)
                val insets = PaddingValues(top = topChromeDp, bottom = RedesignSpacing.OuterVertical + bottomOverlay)
                val gap = Arrangement.spacedBy(6.dp)
                val book = spec.posture as? FoldingPosture.BookHalfOpened
                val separating = book?.takeIf { it.isSeparating }
                val edgeFadeDistance = if (hasFloatingBottom) FLScrollEdgeTokens.Default.bottomNavFadeDistance else FLScrollEdgeTokens.Default.topChromeFadeDistance
                FoldLedgerWorkArea(
                    dual = columns,
                    modifier = Modifier.fillMaxSize(),
                    split = 0.48f,
                    foldStart = separating?.leftDp?.dp,
                    foldEnd = separating?.leftDp?.let { it + separating.hingeWidthDp }?.dp,
                    minGap = separating?.hingeWidthDp?.dp ?: 0.dp,
                    leading = {
                        LazyColumn(
                            Modifier
                                .fillMaxSize()
                                .flScrollEdgeEffect(
                                    listState = mainScroll,
                                    sides = FLScrollEdgeSides.Vertical,
                                    fadeDistance = edgeFadeDistance,
                                    topOccludedPadding = topEdgeOcclusion,
                                    bottomOccludedPadding = bottomEdgeOcclusion
                                ),
                            state = mainScroll,
                            contentPadding = insets,
                            verticalArrangement = gap
                        ) {
                            overview()
                            trends()
                        }
                    },
                    trailing = {
                        LazyColumn(
                            Modifier
                                .fillMaxSize()
                                .flScrollEdgeEffect(
                                    listState = sideScroll,
                                    sides = FLScrollEdgeSides.Vertical,
                                    fadeDistance = edgeFadeDistance,
                                    topOccludedPadding = topEdgeOcclusion,
                                    bottomOccludedPadding = bottomEdgeOcclusion
                                ),
                            state = sideScroll,
                            contentPadding = insets,
                            verticalArrangement = gap
                        ) {
                            if (columns) {
                                categories()
                                spending()
                            } else {
                                overview()
                                categories()
                                trends()
                                spending()
                            }
                        }
                    }
                )
            }
        }
        Box(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
            if (topChromeDp > 0.dp) {
                FLTopChromeEdgeBackdrop(totalHeight = topChromeDp)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        val heightDp = with(density) { size.height.toDp() }
                        if (kotlin.math.abs(heightDp.value - topChromeDp.value) > 0.5f) {
                            topChromeDp = heightDp
                        }
                    }
            ) {
                ReportToolbar(
                    range = range,
                    type = type,
                    clearance = topCutoutClearance,
                    subMode = subMode,
                    showInsightTab = livingCostModel != null,
                    wide = columns,
                    onSubMode = { subMode = it },
                    onMode = model::selectMode,
                    onRange = model::select,
                    onType = { type = it }
                )
            }
        }
    }
}

@Composable
private fun ReportToolbar(
    range: ReportRange,
    type: TransactionType,
    clearance: LocalizedCutoutClearance,
    subMode: Int,
    showInsightTab: Boolean,
    wide: Boolean,
    onSubMode: (Int) -> Unit,
    onMode: (ReportPeriod) -> Unit,
    onRange: (ReportRange) -> Unit,
    onType: (TransactionType) -> Unit
) {
    var showYears by rememberSaveable { mutableStateOf(false) }
    var editDates by rememberSaveable { mutableStateOf(false) }
    val compactStepper = !wide && showInsightTab
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = clearance.startDp.dp, end = clearance.endDp.dp, top = (4f + clearance.topDp).dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val viewModeWidth = ((if (wide) 168.dp else 142.dp) * scale).coerceAtMost(maxWidth - 80.dp)
            // 优先将年月控件放到“收支报表”左侧与首行同行展示，充分利用标题与胶囊之间的空白，不再单独占一行
            val allowInlineStepper = subMode == 0 && maxWidth >=
                (if (range.mode == ReportPeriod.CUSTOM) 320.dp else 315.dp) * scale
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "统计",
                        modifier = Modifier.wrapContentWidth().testTag("report_title"),
                        fontWeight = FontWeight.Bold,
                        fontSize = if (wide) 24.sp else 20.sp,
                        color = RedesignTokens.InkPrimary,
                        maxLines = 1
                    )
                    if (showInsightTab) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (wide) 10.dp else 6.dp)
                        ) {
                            if (allowInlineStepper) {
                                ReportRangeStepperPill(
                                    range = range,
                                    compact = compactStepper,
                                    onRange = onRange,
                                    onShowYears = { showYears = true },
                                    onEditDates = { editDates = true }
                                )
                            }
                            FoldLedgerSegmentedPill(
                                liquid = true,
                                options = listOf("收支报表", "生活成本"),
                                selectedIndex = subMode,
                                onSelect = onSubMode,
                                modifier = Modifier.width(viewModeWidth).testTag("stats_sub_mode")
                            )
                        }
                    } else {
                        ReportRangeStepperPill(
                            range = range,
                            compact = false,
                            onRange = onRange,
                            onShowYears = { showYears = true },
                            onEditDates = { editDates = true }
                        )
                    }
                }
                if (subMode == 0) {
                    if (showInsightTab && !allowInlineStepper) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            ReportRangeStepperPill(
                                range = range,
                                compact = true,
                                onRange = onRange,
                                onShowYears = { showYears = true },
                                onEditDates = { editDates = true }
                            )
                        }
                    }
                    Row(
                        Modifier.widthIn(max = 380.dp * scale).fillMaxWidth().align(Alignment.CenterHorizontally),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FoldLedgerSegmentedPill(
                            liquid = true,
                            options = listOf("月度", "年度", "自定义"),
                            selectedIndex = range.mode.ordinal,
                            onSelect = { onMode(ReportPeriod.entries[it]) },
                            modifier = Modifier.weight(1.5f).testTag("report_period")
                        )
                        Box(Modifier.width(FoldLedgerWorkspaceTokens.DividerThickness).height(16.dp)
                            .background(FoldLedgerColors.InputBorderSubtle))
                        FoldLedgerSegmentedPill(
                            liquid = true,
                            options = listOf("支出", "收入"),
                            selectedIndex = if (type == TransactionType.EXPENSE) 0 else 1,
                            onSelect = { onType(if (it == 0) TransactionType.EXPENSE else TransactionType.INCOME) },
                            modifier = Modifier.weight(1f).testTag("report_type")
                        )
                    }
                }
            }
        }
    }

    FoldLedgerModalContainer({ showYears = false }, open = showYears && range.mode == ReportPeriod.YEAR) {
        FoldLedgerModalHeader("选择年份", onClose = { showYears = false })
        PickerYears(range.start.year) {
            if (showYears) {
                showYears = false
                onRange(ReportRange.year(it))
            }
        }
    }
    FoldLedgerRetainedOverlay(range.takeIf { editDates && range.mode == ReportPeriod.CUSTOM }) { current, open ->
        CustomRangeDialog(
            range = current,
            open = open,
            onClose = { editDates = false },
            onSelect = {
                onRange(it)
                editDates = false
            }
        )
    }
}

@Composable
private fun ReportRangeStepperPill(
    range: ReportRange,
    compact: Boolean,
    onRange: (ReportRange) -> Unit,
    onShowYears: () -> Unit,
    onEditDates: () -> Unit
) {
    PeriodStepperPill(
        onPrevious = { onRange(range.shift(-1)) },
        onNext = { onRange(range.shift(1)) },
        compact = compact
    ) {
        when (range.mode) {
            ReportPeriod.MONTH -> {
                val billingMonth = range.billingMonth
                val currentBillingMonth = com.foldledger.app.core.model.BillingMonthCycle.monthOf(LocalDate.now(), range.firstDay)
                val span = com.foldledger.app.core.model.BillingMonthCycle.compactSpanLabel(billingMonth, range.firstDay)
                CompositionLocalProvider(
                    LocalMonthPickerSelection provides MonthPickerSelection(
                        YearMonthKey.from(billingMonth),
                        { onRange(ReportRange.month(it.toJavaYearMonth(), range.firstDay)) },
                        {
                            val freshMonth = com.foldledger.app.core.model.BillingMonthCycle.monthOf(LocalDate.now(), range.firstDay)
                            onRange(ReportRange.month(freshMonth, range.firstDay))
                        },
                        currentMonth = YearMonthKey.from(currentBillingMonth)
                    )
                ) {
                    FoldLedgerMonthPickerAnchor(onClick = {}) { open ->
                        PeriodStepperLabel(
                            periodKey = range.start,
                            textForKey = {
                                if (span == null) "${billingMonth.year}年${billingMonth.monthValue}月"
                                else if (compact) span
                                else "${billingMonth.year}年${billingMonth.monthValue}月 · $span"
                            },
                            onClick = open,
                            compact = compact
                        )
                    }
                }
            }
            ReportPeriod.YEAR -> {
                PeriodStepperLabel(
                    periodKey = range.start.year,
                    textForKey = { "${it}年" },
                    onClick = onShowYears,
                    compact = compact
                )
            }
            ReportPeriod.CUSTOM -> {
                PeriodStepperLabel(
                    periodKey = range.start,
                    textForKey = { s ->
                        val e = range.end.minusDays(1)
                        "${shortMonthDay(s)}–${shortMonthDay(e)}"
                    },
                    onClick = onEditDates,
                    compact = compact
                )
            }
        }
    }
}

@Composable
private fun CustomRangeDialog(
    range: ReportRange,
    open: Boolean,
    onClose: () -> Unit,
    onSelect: (ReportRange) -> Unit
) {
    var from by rememberSaveable(range.start) { mutableStateOf(range.start.toString()) }
    var through by rememberSaveable(range.end) { mutableStateOf(range.end.minusDays(1).toString()) }
    val valid = runCatching {
        val start = LocalDate.parse(from.trim())
        val last = LocalDate.parse(through.trim())
        require(start.year in 1900..2200 && last.year in 1900..2200 && !last.isBefore(start))
        ReportRange(ReportPeriod.CUSTOM, start, last.plusDays(1))
    }.getOrNull()
    FoldLedgerModalContainer(onDismissRequest = onClose, size = OverlaySize.FORM, open = open) {
        FoldLedgerModalHeader(title = "自定义日期", onClose = onClose)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FoldLedgerPickerField("开始日期", from, { from = it }, Modifier.weight(1f))
            FoldLedgerPickerField("结束日期", through, { through = it }, Modifier.weight(1f))
        }
        if (valid == null) Text("结束日期不能早于开始日期", fontSize = 12.sp, color = RedesignTokens.DangerRed)
        FoldLedgerPanelActions {
            FoldLedgerPrimaryButton(
                text = "应用",
                onClick = { if (open) valid?.let(onSelect) },
                enabled = valid != null,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ReportOverview(report: StatisticsReport, type: TransactionType) {
    val tone = if (type == TransactionType.EXPENSE) RedesignTokens.InkPrimary else FoldLedgerColors.IncomeGreen
    val comparison = report.comparison
    val current = comparison.currentTotals.amount(type)
    val previous = comparison.previousTotals.amount(type)
    val comparable = comparison.canCompare(type) && previous > 0
    val deltaImproved = if (type == TransactionType.EXPENSE) current < previous else current > previous
    val deltaFg = when {
        !comparable || current == previous -> RedesignTokens.InkSecondary
        deltaImproved -> FoldLedgerColors.IncomeGreen
        else -> RedesignTokens.InkPrimary
    }

    FoldLedgerCard(Modifier.testTag("report_overview")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                com.foldledger.app.ui.runway.FeatureGlyph(com.foldledger.app.core.data.cost.FeatureCard.ANNUAL, 18.dp, true)
            Text(
                text = if (type == TransactionType.EXPENSE) "净支出" else "总收入",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = tone
            ) }
            val toDate = comparison.current.end < report.range.end && report.totals == comparison.currentTotals
            val span = if (toDate) comparison.current else report.range
            Text(
                overviewSpan(span, toDate), Modifier.weight(1f),
                fontSize = 12.sp, color = RedesignTokens.InkSecondary,
                textAlign = androidx.compose.ui.text.style.TextAlign.End
            )
        }
        val total = report.totals.amount(type)
        val amount = MoneyFormatter.formatDisplay(total, false)
        val large = amount.length * androidx.compose.ui.platform.LocalDensity.current.fontScale > 11
        val style = TextStyle(fontSize = if (large) 26.sp else 38.sp,
            fontWeight = FontWeight.Bold, color = tone)
        SplitAmountText("¥", amount, style, style.copy(fontSize = style.fontSize * .62f),
            style.copy(fontSize = style.fontSize * .52f, color = RedesignTokens.InkSecondary),
            modifier = Modifier.foldSettleOnChange(total, MotionTravel.Amount), softWrap = true, maxLines = 3)
        Column(Modifier.fillMaxWidth()) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val narrow = maxWidth < 302.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                val averageLabel = if (report.range.mode == ReportPeriod.YEAR) "月均支出" else "日均支出"
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryValue(
                            label = if (type == TransactionType.EXPENSE) "总收入" else "净支出",
                            amount = if (type == TransactionType.EXPENSE) report.totals.income else report.totals.expense,
                            modifier = Modifier.weight(1f)
                        )
                        SummaryValue("收支结余", report.totals.balance, Modifier.weight(1f))
                        if (!narrow) SummaryValue(averageLabel, report.averageExpense, Modifier.weight(1f))
                    }
                    if (narrow) SummaryValue(averageLabel, report.averageExpense, Modifier.fillMaxWidth())
                }
            }
        }
        if (comparable) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("上期 ${compactSpan(comparison.previous)}  ·  ${currency(previous)}", Modifier.weight(1f),
                    fontSize = 12.sp, color = RedesignTokens.InkSecondary)
                Text(changeLabel(current, previous), fontSize = 12.sp, color = deltaFg, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun SummaryValue(label: String, amount: Long, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, fontSize = 11.sp, color = RedesignTokens.InkSecondary)
        Text(currency(amount), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = when (label) { "总收入" -> FoldLedgerColors.IncomeGreen; "净支出" -> RedesignTokens.InkPrimary; else -> FoldLedgerColors.TintBlueInk })
    }
}

@Composable
internal fun CategoryRanking(
    report: StatisticsReport,
    rankings: List<PrimaryCategoryRankItem>,
    selected: PrimaryCategoryRankItem?,
    type: TransactionType,
    onPrimary: (Long?) -> Unit,
    onDetails: (StatsDetailScope) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val range = report.range
    val totalAmount = report.totals.amount(type)
    val palette = RedesignTokens.BreakdownColors
    val slices = remember(totalAmount, rankings) { compositionSlices(totalAmount, rankings) }
    val labels = remember(slices) { legendShares(slices.map { it.amountMinor }) }
    FoldLedgerCard(Modifier.testTag("report_ranking")) {
        if (rankings.isEmpty()) {
            val subject = if (type == TransactionType.EXPENSE) "支出" else "收入"
            val message = if (report.points.any { it.count(type) > 0 }) "本期暂无可展示的${subject}构成"
                else "这段时间没有$subject"
            FoldLedgerEmptyGraphic(PreviewIconKey.STATS, message)
            return@FoldLedgerCard
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(selected?.name ?: if (type == TransactionType.EXPENSE) "消费构成" else "收入构成", Modifier.weight(1f))
            if (selected != null) {
                ReportPillAction(
                    text = "全部分类",
                    onClick = { onPrimary(null) },
                    leadingIcon = previewIcon(PreviewIconKey.CHEVRON_LEFT)
                )
            }
        }
        FoldLedgerStepMotion(step = if (selected == null) 0 else 1, modifier = Modifier.fillMaxWidth()) { targetStep ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (targetStep == 1 && selected != null) {
                    val share = labels.getOrNull(slices.indexOfFirst { it.categoryId == selected.primaryCategoryId })
                        ?: displayedShare(selected.amountMinor, totalAmount)
                    val change = categoryChange(report, type, selected.primaryCategoryId).takeUnless { it == "样本不足" }
                    Text(
                        text = listOfNotNull("占比 $share", change).joinToString(" · "),
                        color = RedesignTokens.InkSecondary,
                        fontSize = 12.sp
                    )
                    selected.subItems.forEach { sub ->
                        CategoryProgress(sub.name, sub.iconKey, sub.amountMinor, sub.ratioInPrimary,
                            selected.amountMinor, null, palette.first()) {
                            onDetails(
                                StatsDetailScope(
                                    sub.name, range.start, range.end, type,
                                    selected.primaryCategoryId, sub.subCategoryId,
                                    directOnly = sub.subCategoryId == null
                                )
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        ReportPillAction(
                            text = "查看分类账单",
                            onClick = { onDetails(StatsDetailScope(selected.name, range.start, range.end, type, selected.primaryCategoryId)) },
                            trailingIcon = previewIcon(PreviewIconKey.CHEVRON_RIGHT)
                        )
                    }
                } else {
                    if (slices.isNotEmpty()) {
                        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            val sideBySide = maxWidth >= 322.dp * LocalDensity.current.fontScale
                            val positive = rankings.filter { it.amountMinor > 0 }
                            val tail = positive.drop(VisibleCategories)
                            val legend: @Composable () -> Unit = {
                                slices.forEachIndexed { index, slice ->
                                    val item = positive.getOrNull(index).takeIf { slice.categoryId != null }
                                    CompactLegendChip(
                                        item?.name ?: "其余 ${tail.size} 类", labels[index], slice.amountMinor,
                                        if (item == null) FoldLedgerColors.ChartTailMuted else palette[index % palette.size]
                                    ) {
                                        if (item == null) expanded = !expanded else onPrimary(item.primaryCategoryId)
                                    }
                                }
                            }
                            val ringView: @Composable () -> Unit = {
                                FoldLedgerCompositionRing(
                                    totalMinor = totalAmount,
                                    rankings = rankings,
                                    selectedId = null,
                                    expandedTail = expanded,
                                    onSelect = { picked -> if (picked == null) expanded = !expanded else onPrimary(picked) },
                                    totalLabel = "${rankings.count { it.amountMinor > 0 }} 类",
                                    showTotal = false,
                                    maxRingSize = if (sideBySide) 142.dp else 156.dp,
                                    strokeWidthDp = 16.dp
                                )
                            }
                            if (sideBySide) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ringView()
                                    Column(Modifier.weight(1f)) { legend() }
                                }
                            } else {
                                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                    ringView()
                                    legend()
                                }
                            }
                        }
                        val visibleRows = if (expanded) rankings.filter { it.amountMinor > 0 }.drop(VisibleCategories)
                            else emptyList()
                        visibleRows.forEachIndexed { idx, item ->
                            val rowColor = palette[idx % palette.size]
                            CategoryProgress(
                                name = item.name,
                                icon = item.iconKey,
                                amount = item.amountMinor,
                                share = item.ratio,
                                total = totalAmount,
                                change = categoryChange(report, type, item.primaryCategoryId).takeUnless { it == "样本不足" },
                                barColor = rowColor
                            ) { onPrimary(item.primaryCategoryId) }
                        }
                        if (rankings.count { it.amountMinor > 0 } > VisibleCategories) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                                ReportPillAction(
                                    text = if (expanded) "收起分类" else "展开其余分类",
                                    onClick = { expanded = !expanded },
                                    trailingIcon = previewIcon(PreviewIconKey.CHEVRON_DOWN),
                                    trailingFlipped = expanded
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactLegendChip(name: String, share: String, amount: Long, color: Color, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(FoldLedgerWorkspaceTokens.ControlRadius)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .clip(shape)
            .foldInteractionLayer(source)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .heightIn(min = 46.dp)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = RedesignTokens.InkPrimary)
                Text(share, fontSize = 12.sp, color = RedesignTokens.InkSecondary)
            }
            Text(currency(amount), fontSize = 12.sp, color = RedesignTokens.InkSecondary)
        }
    }
}

@Composable
private fun CategoryProgress(
    name: String,
    icon: String,
    amount: Long,
    share: Float,
    total: Long,
    change: String?,
    barColor: Color,
    onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(FoldLedgerWorkspaceTokens.ControlRadius)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .clip(shape)
            .foldInteractionLayer(source)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CategoryIconView(icon, CategoryIconSlot.LEDGER_LIST, name, contentDescription = null, iconSizeOverride = 28.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = RedesignTokens.InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(currency(amount), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = RedesignTokens.InkPrimary)
            }
            ProgressLine(share, barColor)
            Text(
                text = buildString {
                    append(displayedShare(amount, total))
                    if (change != null) append(" · $change")
                },
                fontSize = 11.sp,
                color = RedesignTokens.InkSecondary
            )
        }
        Icon(
            imageVector = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
            contentDescription = null,
            tint = RedesignTokens.InkMuted,
            modifier = Modifier.size(16.dp)
        )
    }
}

internal fun ReportPoint.hasTrendData(period: ReportPeriod, type: TransactionType): Boolean =
    if (period == ReportPeriod.YEAR) count > 0 else count(type) > 0

internal fun overviewSpan(range: ReportRange, toDate: Boolean): String {
    val start = range.start
    val last = range.end.minusDays(1)
    if (range.mode == ReportPeriod.CUSTOM) return compactSpan(range)
    val first = "${start.monthValue}月${start.dayOfMonth}日"
    return when {
        toDate -> "$first 至今"
        start == last -> first
        else -> "$first – ${last.monthValue}月${last.dayOfMonth}日"
    }
}

@Composable
internal fun ReportTrend(
    report: StatisticsReport,
    type: TransactionType,
    selection: Int?,
    onPoint: (Int?) -> Unit,
    onDetails: (StatsDetailScope) -> Unit,
    onRange: (ReportRange) -> Unit,
    monthStartDay: Int = 1
) {
    val points = report.points
    val yearly = report.range.mode == ReportPeriod.YEAR
    val drawExpense = yearly || type == TransactionType.EXPENSE
    val drawIncome = yearly || type == TransactionType.INCOME
    FoldLedgerCard(Modifier.testTag("report_trend")) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(if (yearly) "月度收支" else if (drawExpense) "支出趋势" else "收入趋势")
            if (yearly) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TrendLegend("支出", RedesignTokens.AccentYellow)
                    TrendLegend("收入", RedesignTokens.IncomeGreen)
                }
            }
        }
        if (points.isNotEmpty()) {
            val defaultIndex = points.indexOfLast { it.hasTrendData(report.range.mode, type) }.coerceAtLeast(0)
            val active = selection?.takeIf { it in points.indices } ?: defaultIndex
            ReportTrendCanvas(points, yearly, drawExpense, drawIncome, active, onPoint,
                observedUntil = report.comparison.current.end)
            val selected = points[active]
            TrendSelectionBar(
                selected = selected,
                yearly = yearly,
                type = type,
                onPrevPoint = { onPoint(Math.floorMod(active - 1, points.size)) },
                onNextPoint = { onPoint((active + 1) % points.size) },
                onOpenDetail = {
                    if (yearly) onRange(ReportRange.month(YearMonth.from(selected.start), monthStartDay))
                    else onDetails(StatsDetailScope("区间账单", selected.start, selected.end, type))
                }
            )
        } else {
            Text("当前周期暂无趋势数据", fontSize = 13.sp, color = RedesignTokens.InkSecondary)
        }
    }
}

@Composable
private fun TrendLegend(label: String, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).background(color, CircleShape))
        Text(label, fontSize = 12.sp, color = RedesignTokens.InkSecondary)
    }
}

@Composable
internal fun SectionTitle(label: String, modifier: Modifier = Modifier) {
    Text(label, modifier, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = RedesignTokens.InkPrimary)
}

@Composable
internal fun ProgressLine(fraction: Float, color: Color = RedesignTokens.AccentYellow) {
    val target = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)
    val reduceMotion = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    val anim = remember { Animatable(if (reduceMotion) target else 0f) }
    LaunchedEffect(target, reduceMotion) {
        if (reduceMotion) {
            anim.snapTo(target)
        } else {
            anim.animateTo(target, FoldLedgerMotion.settle(FoldLedgerMotion.CHART_MS * playback))
        }
    }
    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(RedesignTokens.SoftRecessedBg)) {
        Box(Modifier.fillMaxWidth(anim.value).fillMaxHeight().clip(CircleShape).background(color))
    }
}

internal fun currency(amount: Long) = MoneyFormatter.formatDisplay(amount)

private fun compactSpan(range: ReportRange): String {
    val last = range.end.minusDays(1)
    return if (range.start.year == last.year) {
        String.format(java.util.Locale.ROOT, "%s – %02d-%02d", range.start.toString(), last.monthValue, last.dayOfMonth)
    } else {
        "${range.start} – $last"
    }
}

private fun categoryChange(report: StatisticsReport, type: TransactionType, id: Long): String {
    val key = type to id
    if (!report.comparison.canCompare(type, id)) return "样本不足"
    return changeLabel(report.comparison.currentCategories[key] ?: 0, report.comparison.previousCategories[key] ?: 0)
}

private fun changeLabel(current: Long, previous: Long): String {
    val delta = BigDecimal.valueOf(current).subtract(BigDecimal.valueOf(previous))
    if (previous == 0L) return if (current == 0L) "持平" else "新增 ${currency(current)}"
    val percent = delta.movePointRight(2).divide(BigDecimal.valueOf(previous), 1, RoundingMode.HALF_UP)
    return "较上期 ${if (percent.signum() > 0) "+" else ""}${percent.toPlainString()}%"
}

// Allocate the final tenth-points by largest remainder. Never round the underlying amounts.
internal fun legendShares(amounts: List<Long>): List<String> {
    val total = amounts.fold(java.math.BigInteger.ZERO) { acc, n -> acc + n.toBigInteger() }
    if (total.signum() <= 0) return amounts.map { "0%" }
    val parts = amounts.map { (it.toBigInteger() * 1000.toBigInteger()).divideAndRemainder(total) }
    val units = parts.map { it[0].toInt() }.toMutableList()
    parts.indices.sortedByDescending { parts[it][1] }.take(1000 - units.sum()).forEach { units[it]++ }
    return units.mapIndexed { index, amount ->
        if (amount == 0 && amounts[index] > 0L) "<0.1%"
        else BigDecimal.valueOf(amount.toLong(), 1).stripTrailingZeros().toPlainString() + "%"
    }
}
