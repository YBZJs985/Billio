package com.foldledger.app.ui.calendar
import com.foldledger.app.ui.components.foldConcentricSelection

import androidx.compose.ui.semantics.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import com.foldledger.app.core.model.LedgerDataMapper
import com.foldledger.app.ui.components.FoldLedgerEmptyGraphic
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.FoldLedgerDisclosure
import com.foldledger.app.ui.components.FoldLedgerPeriodMotion
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldLedgerCard
import com.foldledger.app.ui.components.foldTactilePress
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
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
import com.foldledger.app.core.adaptive.calculateTopHeaderCutoutClearance
import com.foldledger.app.core.data.CalendarAggregator
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.model.CalendarDayCell
import com.foldledger.app.core.model.MonthCalendarSnapshot
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.foldLedgerControlShadow
import com.foldledger.app.ui.components.softGlass
import com.foldledger.app.ui.components.FoldLedgerMonthPickerAnchor
import com.foldledger.app.ui.components.LocalMonthPickerSelection
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.PreviewSampleData
import com.foldledger.app.ui.designpreview.PreviewTransaction
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignCircleIconButton
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import com.foldledger.app.ui.designpreview.redesign.RedesignTransactionRow
import com.foldledger.app.ui.designpreview.redesign.softFloatingShadow
import java.time.LocalDate

private val WeekDayHeaders = listOf("一", "二", "三", "四", "五", "六", "日")

/**
 * M3.3 月历账单视图（含自然日「主消费事件」展示）：
 * - 每个自然日格始终在顶部保留日期数字（几号），绝不被金额或图标覆盖；
 * - 若当日存在支出，则展示当日总支出金额与当日最大单笔支出对应分类图标（二级优先→一级回退→默认兜底）；
 * - 完整适配 P0 外屏竖屏、P1 内屏横屏（左月历+右日详情联动）与 P2 内屏竖屏（双卡摘要+舒展网格+底部明细）。
 */
@Composable
internal fun CalendarBillOverlay(
    spec: AdaptiveLayoutSpec,
    snapshot: MonthCalendarSnapshot,
    monthlyExpenseMinor: Long = snapshot.monthExpenseMinor,
    monthlyIncomeMinor: Long = snapshot.monthIncomeMinor,
    topCutoutClearance: LocalizedCutoutClearance,
    onShiftMonth: (Long) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onSelectTransaction: (PreviewTransaction) -> Unit,
    onClose: () -> Unit,
    onOpenStartDay: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDual = spec.isDualPane
    val isMediumPortrait = spec.layoutMode == AppLayoutMode.MEDIUM_PORTRAIT
    val rowCount = (snapshot.cells.size / 7).coerceAtLeast(5)
    val cycleSpan = com.foldledger.app.core.model.BillingMonthCycle.compactSpanLabel(
        snapshot.yearMonth.toJavaYearMonth(),
        snapshot.cycleStartDay
    )
    val stripMonthLabel = if (cycleSpan == null) snapshot.yearMonth.monthText else "${snapshot.yearMonth.monthText} · $cycleSpan"

    if (isDual) {
        val cutoutInfo = LocalDisplayCutoutInfo.current
        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .background(RedesignTokens.CanvasBg)
                .navigationBarsPadding()
                .padding(
                    start = RedesignSpacing.OuterHorizontal,
                    end = RedesignSpacing.OuterHorizontal,
                    top = RedesignSpacing.OuterVertical,
                    bottom = RedesignSpacing.OuterVertical
                )
        ) {
            val gutterDp = if (spec.hingeGapDp > 0) spec.hingeGapDp.toFloat() else RedesignSpacing.PaneGutter.value
            val leftW = (maxWidth.value - gutterDp) * 0.60f
            val leftClearance = calculateTopHeaderCutoutClearance(
                cutoutInfo = cutoutInfo,
                slotLeftDp = 0f,
                slotRightDp = leftW,
                slotTopDp = 0f,
                slotHeightDp = 56f
            )
            val rightClearance = calculateTopHeaderCutoutClearance(
                cutoutInfo = cutoutInfo,
                slotLeftDp = leftW + gutterDp,
                slotRightDp = maxWidth.value,
                slotTopDp = 0f,
                slotHeightDp = 56f
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("calendar_dual_pane"),
                horizontalArrangement = Arrangement.spacedBy(gutterDp.dp)
            ) {
                val leftPaneScroll = rememberScrollState()
                Column(
                    modifier = Modifier
                        .weight(0.60f)
                        .fillMaxHeight()
                        .flScrollEdgeEffect(leftPaneScroll, sides = FLScrollEdgeSides.BottomOnly)
                        .verticalScroll(leftPaneScroll)
                        .padding(top = leftClearance.topDp.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CalendarHeaderBar(
                        monthTitle = snapshot.yearMonth.displayCn,
                        headerClearance = leftClearance,
                        showTodayJump = snapshot.selectedDate != LocalDate.now(),
                        onJumpToday = { onSelectDate(LocalDate.now()) },
                        cycleStartDay = snapshot.cycleStartDay,
                        onOpenStartDay = onOpenStartDay,
                        onPrevMonth = { onShiftMonth(-1) },
                        onNextMonth = { onShiftMonth(1) },
                        onClose = onClose
                    )
                    CalendarCompactMonthStrip(
                        monthLabel = stripMonthLabel,
                        expenseMinor = monthlyExpenseMinor,
                        incomeMinor = monthlyIncomeMinor
                    )
                    CalendarMonthGridCard(
                        snapshot = snapshot,
                        compactCell = false,
                        rowCount = rowCount,
                        onSelectDate = onSelectDate
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(0.40f)
                        .fillMaxHeight()
                        .foldLedgerCard()
                        .padding(
                            start = 14.dp,
                            end = 14.dp,
                            top = 14.dp + rightClearance.topDp.dp,
                            bottom = 14.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier.padding(
                            start = rightClearance.startDp.dp,
                            end = rightClearance.endDp.dp
                        )
                    ) {
                        SelectedDayDetailHeader(snapshot = snapshot)
                    }
                    SelectedDayTransactionList(
                        snapshot = snapshot,
                        onSelectTransaction = onSelectTransaction,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        return
    }

    val isCompactPortrait = !isMediumPortrait
    var weekCollapsed by rememberSaveable(isCompactPortrait) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(RedesignTokens.CanvasBg)
            .navigationBarsPadding(),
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
                    start = if (isMediumPortrait) RedesignSpacing.OuterHorizontal else 14.dp,
                    end = if (isMediumPortrait) RedesignSpacing.OuterHorizontal else 14.dp,
                    top = (if (isCompactPortrait) 6.dp else 10.dp) + topCutoutClearance.topDp.dp,
                    bottom = if (isCompactPortrait) 8.dp else 10.dp
                )
                .testTag(if (isMediumPortrait) "calendar_medium_portrait" else "calendar_compact_portrait"),
            verticalArrangement = Arrangement.spacedBy(if (isCompactPortrait) 6.dp else 10.dp)
        ) {
            CalendarHeaderBar(
                monthTitle = snapshot.yearMonth.displayCn,
                headerClearance = topCutoutClearance,
                showTodayJump = snapshot.selectedDate != LocalDate.now(),
                onJumpToday = { onSelectDate(LocalDate.now()) },
                cycleStartDay = snapshot.cycleStartDay,
                onOpenStartDay = onOpenStartDay,
                onPrevMonth = { onShiftMonth(-1) },
                onNextMonth = { onShiftMonth(1) },
                onClose = onClose
            )

            if (isMediumPortrait) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RedesignSpacing.PaneGutter)
                ) {
                    CalendarSummaryPillCard(
                        title = if (com.foldledger.app.ui.ledger.LocalMonthNetExpense.current != null) "${stripMonthLabel}净收支" else "${stripMonthLabel}收支",
                        expenseMinor = monthlyExpenseMinor,
                        incomeMinor = monthlyIncomeMinor,
                        modifier = Modifier.weight(1f)
                    )
                    CalendarSummaryPillCard(
                        title = "${snapshot.selectedDate.monthValue}月${snapshot.selectedDate.dayOfMonth}日",
                        expenseMinor = snapshot.selectedDayExpenseMinor,
                        incomeMinor = snapshot.selectedDayIncomeMinor,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                CalendarCompactMonthStrip(
                    monthLabel = stripMonthLabel,
                    expenseMinor = monthlyExpenseMinor,
                    incomeMinor = monthlyIncomeMinor
                )
            }

            CalendarMonthGridCard(
                snapshot = snapshot,
                compactCell = isCompactPortrait,
                rowCount = rowCount,
                collapsedWeek = isCompactPortrait && weekCollapsed,
                onSelectDate = onSelectDate,
                onShiftMonth = onShiftMonth,
                onCollapseChange = if (isCompactPortrait) {
                    { targetCollapsed -> weekCollapsed = targetCollapsed }
                } else null
            )

            val detailDensity = LocalDensity.current
            val headerGestureThresholdPx = remember(detailDensity) { with(detailDensity) { 26.dp.toPx() } }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .foldLedgerCard()
                    .then(
                        if (isCompactPortrait) {
                            Modifier.pointerInput(weekCollapsed) {
                                var dragDy = 0f
                                detectVerticalDragGestures(
                                    onDragStart = { dragDy = 0f },
                                    onVerticalDrag = { _, dragAmount ->
                                        dragDy += dragAmount
                                        if (!weekCollapsed && dragDy <= -headerGestureThresholdPx) {
                                            dragDy = 0f
                                            weekCollapsed = true
                                        } else if (weekCollapsed && dragDy >= headerGestureThresholdPx) {
                                            dragDy = 0f
                                            weekCollapsed = false
                                        }
                                    }
                                )
                            }
                        } else Modifier
                    )
                    .padding(horizontal = 14.dp, vertical = if (isCompactPortrait) 10.dp else 12.dp),
                verticalArrangement = Arrangement.spacedBy(if (isCompactPortrait) 6.dp else 8.dp)
            ) {
                SelectedDayDetailHeader(
                    snapshot = snapshot,
                    weekCollapsed = if (isCompactPortrait) weekCollapsed else null,
                    onToggleWeekCollapsed = if (isCompactPortrait) {
                        { weekCollapsed = !weekCollapsed }
                    } else {
                        null
                    }
                )
                SelectedDayTransactionList(
                    snapshot = snapshot,
                    onSelectTransaction = onSelectTransaction,
                    onAutoCollapseWeek = if (isCompactPortrait && !weekCollapsed) {
                        { weekCollapsed = true }
                    } else {
                        null
                    },
                    onAutoExpandWeek = if (isCompactPortrait && weekCollapsed) {
                        { weekCollapsed = false }
                    } else {
                        null
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun CalendarHeaderBar(
    monthTitle: String,
    headerClearance: LocalizedCutoutClearance,
    showTodayJump: Boolean = false,
    onJumpToday: () -> Unit = {},
    cycleStartDay: Int = 1,
    onOpenStartDay: (() -> Unit)? = null,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onClose: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = headerClearance.startDp.dp, end = headerClearance.endDp.dp)
    ) {
        val compactBar = maxWidth < 370.dp
        val arrowSize = if (compactBar) 30.dp else 36.dp
        val arrowPad = if (compactBar) 6.dp else 9.dp
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compactBar) 4.dp else 8.dp)
            ) {
                RedesignCircleIconButton(
                    iconKey = PreviewIconKey.CHEVRON_LEFT,
                    contentDescription = "返回账单",
                    onClick = onClose,
                    visualSize = if (compactBar) 32.dp else 34.dp,
                    hitSize = if (compactBar) 38.dp else 44.dp
                )
                Text(
                    text = "日历",
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (compactBar) 16.sp else 18.sp,
                        color = RedesignTokens.InkPrimary
                    )
                )
                if (showTodayJump) {
                    val todaySrc = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .foldTactilePress(todaySrc)
                            .clip(CircleShape)
                            .background(FoldLedgerColors.AccentYellowSoft)
                            .border(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.AccentYellow, CircleShape)
                            .foldInteractionLayer(todaySrc, outline = CircleShape)
                            .clickable(todaySrc, indication = null, role = Role.Button, onClick = onJumpToday)
                            .padding(horizontal = if (compactBar) 7.dp else 9.dp, vertical = 4.dp)
                            .testTag("calendar_jump_today")
                    ) {
                        Text("今", maxLines = 1, softWrap = false, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = RedesignTokens.InkPrimary)
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compactBar) 4.dp else 6.dp)
            ) {
                if (onOpenStartDay != null) {
                    val startDaySrc = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .foldTactilePress(startDaySrc)
                            .foldLedgerControlShadow(18.dp)
                            .softGlass(CircleShape)
                            .clip(CircleShape)
                            .foldInteractionLayer(startDaySrc, outline = CircleShape)
                            .clickable(
                                interactionSource = startDaySrc,
                                indication = null,
                                role = Role.Button,
                                onClick = onOpenStartDay
                            )
                            .semantics { contentDescription = "每月起始日，当前每月${cycleStartDay}日" }
                            .padding(horizontal = if (compactBar) 7.dp else 10.dp, vertical = if (compactBar) 7.dp else 9.dp)
                            .testTag("calendar_start_day_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${cycleStartDay}日起",
                            style = TextStyle(
                                fontFamily = fonts.numeric,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = if (compactBar) 11.5.sp else 12.sp,
                                color = RedesignTokens.InkPrimary,
                                fontFeatureSettings = "tnum"
                            ),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .foldLedgerControlShadow(22.dp)
                        .softGlass(CircleShape)
                        .padding(horizontal = if (compactBar) 4.dp else 6.dp, vertical = if (compactBar) 3.dp else 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compactBar) 2.dp else 4.dp)
                ) {
                    val prevMonthSource = remember { MutableInteractionSource() }
                    Icon(
                        imageVector = previewIcon(PreviewIconKey.CHEVRON_LEFT),
                        contentDescription = "上个月",
                        tint = RedesignTokens.InkPrimary,
                        modifier = Modifier
                            .size(arrowSize)
                            .foldTactilePress(prevMonthSource, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
                            .clip(CircleShape)
                            .foldInteractionLayer(prevMonthSource)
                            .clickable(prevMonthSource, indication = null, role = Role.Button, onClick = onPrevMonth)
                            .padding(arrowPad)
                    )
                    val pickerAvailable = LocalMonthPickerSelection.current != null
                    val monthSource = remember { MutableInteractionSource() }
                    FoldLedgerMonthPickerAnchor(onClick = {}) { openPicker ->
                        Text(
                            text = monthTitle,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .foldTactilePress(monthSource, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE, enabled = pickerAvailable)
                                .clip(RoundedCornerShape(FoldLedgerWorkspaceTokens.ControlRadius))
                                .foldInteractionLayer(monthSource, pickerAvailable)
                                .clickable(monthSource, indication = null, enabled = pickerAvailable, onClickLabel = "切换月份", role = Role.Button, onClick = openPicker)
                                .padding(horizontal = if (compactBar) 3.dp else 6.dp, vertical = if (compactBar) 6.dp else 8.dp),
                            style = TextStyle(
                                fontFamily = fonts.numeric,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = if (compactBar) 12.sp else 13.sp,
                                color = RedesignTokens.InkPrimary,
                                fontFeatureSettings = "tnum"
                            )
                        )
                    }
                    val nextMonthSource = remember { MutableInteractionSource() }
                    Icon(
                        imageVector = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
                        contentDescription = "下个月",
                        tint = RedesignTokens.InkPrimary,
                        modifier = Modifier
                            .size(arrowSize)
                            .foldTactilePress(nextMonthSource, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
                            .clip(CircleShape)
                            .foldInteractionLayer(nextMonthSource)
                            .clickable(nextMonthSource, indication = null, role = Role.Button, onClick = onNextMonth)
                            .padding(arrowPad)
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarCompactMonthStrip(
    monthLabel: String,
    expenseMinor: Long,
    incomeMinor: Long
) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .foldLedgerCard()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f, fill = false),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FoldLedgerStatusPill(monthLabel, FoldLedgerTint.GOLD)
            Text(
                text = "支 ¥${PreviewSampleData.formatAmount(expenseMinor)}",
                style = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = RedesignTokens.InkPrimary,
                    fontFeatureSettings = "tnum"
                )
            )
        }
        if (incomeMinor > 0L) {
            Text(
                text = "收 ¥${PreviewSampleData.formatAmount(incomeMinor)}",
                style = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = RedesignTokens.IncomeGreen,
                    fontFeatureSettings = "tnum"
                )
            )
        }
    }
}

@Composable
private fun CalendarSummaryPillCard(
    title: String,
    expenseMinor: Long,
    incomeMinor: Long,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    Column(
        modifier = modifier
            .foldLedgerCard()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = title,
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = RedesignTokens.InkSecondary
            )
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "支 ¥${PreviewSampleData.formatAmount(expenseMinor)}",
                style = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = RedesignTokens.InkPrimary,
                    fontFeatureSettings = "tnum"
                )
            )
            Text(
                text = "收 ¥${PreviewSampleData.formatAmount(incomeMinor)}",
                style = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.5.sp,
                    color = RedesignTokens.IncomeGreen,
                    fontFeatureSettings = "tnum"
                )
            )
        }
    }
}

@Composable
private fun CalendarMonthGridCard(
    snapshot: MonthCalendarSnapshot,
    compactCell: Boolean,
    rowCount: Int,
    collapsedWeek: Boolean = false,
    onSelectDate: (LocalDate) -> Unit,
    onShiftMonth: ((Long) -> Unit)? = null,
    onCollapseChange: ((Boolean) -> Unit)? = null
) {
    val fonts = LocalPreviewFontSet.current
    val density = LocalDensity.current
    val horizontalThresholdPx = remember(density) { with(density) { 36.dp.toPx() } }
    val verticalThresholdPx = remember(density) { with(density) { 26.dp.toPx() } }
    val verticalGap = when {
        compactCell && rowCount >= 6 -> 2.dp
        compactCell -> 3.dp
        rowCount >= 6 -> 5.dp
        else -> 6.dp
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .foldLedgerCard()
            .pointerInput(
                collapsedWeek,
                snapshot.selectedDate,
                snapshot.yearMonth,
                onShiftMonth != null,
                onCollapseChange != null
            ) {
                var sumDx = 0f
                var sumDy = 0f
                var acted = false
                detectDragGestures(
                    onDragStart = {
                        sumDx = 0f
                        sumDy = 0f
                        acted = false
                    },
                    onDrag = { change, dragAmount ->
                        if (acted) return@detectDragGestures
                        sumDx += dragAmount.x
                        sumDy += dragAmount.y
                        val absX = kotlin.math.abs(sumDx)
                        val absY = kotlin.math.abs(sumDy)
                        if (absX > absY * 1.15f && absX >= horizontalThresholdPx) {
                            acted = true
                            change.consume()
                            val forward = sumDx < 0f
                            if (collapsedWeek) {
                                onSelectDate(snapshot.selectedDate.plusWeeks(if (forward) 1L else -1L))
                            } else if (onShiftMonth != null) {
                                onShiftMonth(if (forward) 1L else -1L)
                            } else {
                                onSelectDate(snapshot.selectedDate.plusMonths(if (forward) 1L else -1L))
                            }
                        } else if (onCollapseChange != null && absY > absX * 1.15f && absY >= verticalThresholdPx) {
                            if (sumDy < 0f && !collapsedWeek) {
                                acted = true
                                change.consume()
                                onCollapseChange(true)
                            } else if (sumDy > 0f && collapsedWeek) {
                                acted = true
                                change.consume()
                                onCollapseChange(false)
                            }
                        }
                    }
                )
            }
            .padding(
                horizontal = if (compactCell) 8.dp else 12.dp,
                vertical = if (compactCell) (if (collapsedWeek) 7.dp else 8.dp) else 12.dp
            )
            .testTag("calendar_month_grid"),
        verticalArrangement = Arrangement.spacedBy(if (collapsedWeek) 4.dp else verticalGap)
    ) {
        val dates = bookingDates()
        val now = LocalDate.now()
        val habit = remember(dates, now) { summarizeDays(dates, now) }
        val count = remember(habit, snapshot.periodStart, snapshot.periodEnd) { habit.days.count {
            !it.isBefore(snapshot.periodStart) && !it.isAfter(snapshot.periodEnd)
        } }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            listOf("本月打卡" to count, "当前连续" to habit.current, "最长连续" to habit.longest).forEach { (label, value) ->
                Text("$label $value 天", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = RedesignTokens.InkSecondary)
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            WeekDayHeaders.forEach { label ->
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        text = label,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                            color = RedesignTokens.InkMuted
                        )
                    )
                }
            }
        }

        val motionKey = if (collapsedWeek) {
            (snapshot.selectedDate.toEpochDay() + 3L) / 7L
        } else {
            (snapshot.yearMonth.year * 12 + snapshot.yearMonth.month).toLong()
        }
        FoldLedgerPeriodMotion(motionKey) { _ ->
            val monthRows = snapshot.cells.chunked(7)
            val monthRowCount = (snapshot.cells.size / 7).coerceAtLeast(5)
            val maxDayExpense = remember(snapshot.cells) {
                snapshot.cells.filter { it.inCurrentMonth }.maxOfOrNull { it.totalExpenseMinor } ?: 0L
            }
            val today = now
            val selectedWeekIndex = monthRows
                .indexOfFirst { week -> week.any { it.inCurrentMonth && it.date == snapshot.selectedDate } }
                .coerceAtLeast(0)
            Column {
                monthRows.forEachIndexed { weekIdx, week ->
                    val visible = !collapsedWeek || weekIdx == selectedWeekIndex
                    val topGap = if (!collapsedWeek && weekIdx > 0) verticalGap else 0.dp
                    FoldLedgerDisclosure(visible = visible) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = topGap),
                            horizontalArrangement = Arrangement.spacedBy(if (compactCell) 3.dp else 6.dp)
                        ) {
                            week.forEach { cell ->
                                val showMonthTag = snapshot.cycleStartDay > 1 &&
                                    (cell.date == snapshot.periodStart || cell.date.dayOfMonth == 1)
                                CalendarDayGridCell(
                                    cell = cell,
                                    selected = cell.inCurrentMonth && cell.date == snapshot.selectedDate,
                                    isToday = cell.inCurrentMonth && cell.date == today,
                                    showMonthTag = showMonthTag,
                                    intensityRatio = if (maxDayExpense > 0L && cell.totalExpenseMinor > 0L) {
                                        (cell.totalExpenseMinor.toFloat() / maxDayExpense.toFloat()).coerceIn(0f, 1f)
                                    } else 0f,
                                    compact = compactCell,
                                    rowCount = monthRowCount,
                                    onClick = { if (cell.inCurrentMonth) onSelectDate(cell.date) },
                                    modifier = Modifier.weight(1f)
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
private fun CalendarDayGridCell(
    cell: CalendarDayCell,
    selected: Boolean,
    isToday: Boolean = false,
    showMonthTag: Boolean = false,
    intensityRatio: Float = 0f,
    compact: Boolean,
    rowCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val cellHeight = when {
        compact && rowCount >= 6 -> 44.dp
        compact -> 48.dp
        rowCount >= 6 -> 64.dp
        else -> 72.dp
    }

    if (!cell.inCurrentMonth) {
        Spacer(modifier = modifier.height(cellHeight))
        return
    }

    val primaryEvent = cell.primaryExpenseEvent
    val amountText = CalendarAggregator.formatCalendarCellAmount(cell.totalExpenseMinor, compact = compact)
    val cellShape = if (compact) FoldLedgerWorkspaceTokens.BadgeShape else FoldLedgerWorkspaceTokens.InsetShape

    val reduceMotion = LocalReduceMotion.current
    val animMs = if (reduceMotion) 0 else FoldLedgerMotion.MICRO_MS
    val bgColor by animateColorAsState(
        targetValue = when {
            selected -> RedesignTokens.AccentYellowSoft
            primaryEvent != null && intensityRatio >= 0.65f -> FoldLedgerColors.TintGoldSoft
            primaryEvent != null -> FoldLedgerColors.SubtleRowSurface
            else -> Color.Transparent
        },
        animationSpec = FoldLedgerMotion.settle(animMs),
        label = "calendar_cell_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            selected -> RedesignTokens.AccentYellow
            isToday -> FoldLedgerColors.AccentYellow.copy(alpha = 0.65f)
            else -> Color.Transparent
        },
        animationSpec = FoldLedgerMotion.settle(animMs),
        label = "calendar_cell_border"
    )
    val cellSource = remember(cell.date) { MutableInteractionSource() }

    BoxWithConstraints(
        modifier = modifier
            .heightIn(min = cellHeight)
            .foldTactilePress(interactionSource = cellSource, targetScale = 0.95f)
            .then(
                if (selected) {
                    Modifier.foldConcentricSelection(
                        selected = true,
                        shape = cellShape,
                        idle = Color.Transparent,
                        compact = true
                    )
                } else {
                    Modifier
                        .clip(cellShape)
                        .background(bgColor)
                        .then(
                            if (isToday) Modifier.border(FoldLedgerWorkspaceTokens.BorderHairline, borderColor, cellShape)
                            else Modifier
                        )
                }
            )
            .clickable(
                interactionSource = cellSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = if (compact) 3.dp else 5.dp, vertical = if (compact) 3.dp else 4.dp)
            .testTag("calendar_day_${cell.date}")
    ) {
        // 1. 左上角：日期数字（跨自然月账单月时在首日和自然月 1 日标出 月/日）
        Text(
            text = if (showMonthTag) "${cell.date.monthValue}/${cell.date.dayOfMonth}" else cell.date.dayOfMonth.toString(),
            style = TextStyle(
                fontFamily = fonts.numeric,
                fontWeight = if (selected || isToday) FontWeight.Bold else FontWeight.Normal,
                fontSize = if (compact) 9.5.sp else 10.5.sp,
                color = when {
                    isToday -> FoldLedgerColors.TintGoldInk
                    selected || primaryEvent != null -> RedesignTokens.InkSecondary
                    else -> RedesignTokens.InkMuted
                },
                fontFeatureSettings = "tnum"
            ),
            maxLines = 1,
            modifier = Modifier.align(Alignment.TopStart)
        )

        // 右上角：当日存在收入时展示轻量绿点提示
        if (cell.totalIncomeMinor > 0L) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 1.dp)
                    .size(4.5.dp)
                    .clip(CircleShape)
                    .background(RedesignTokens.IncomeGreen)
            )
        }

        // 2. 居中：放大 30%–50% 的 3D 主消费图标（动态按格宽自适应，不硬编码物理像素）
        if (primaryEvent != null) {
            val baseIconDp = when {
                compact && rowCount >= 6 -> 20f
                compact -> 22f
                rowCount >= 6 -> 32f
                else -> 36f
            }
            val dynamicIconDp = minOf(baseIconDp, maxWidth.value * 0.54f).coerceAtLeast(18f).dp
            CategoryIconView(
                iconKey = primaryEvent.iconKey,
                slot = if (compact) CategoryIconSlot.COMPACT_CONTEXT else CategoryIconSlot.SUB_CATEGORY,
                categoryLabel = primaryEvent.label,
                parentIconKey = primaryEvent.parentIconKey,
                iconSizeOverride = dynamicIconDp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(top = if (compact) 3.dp else 5.dp, bottom = if (amountText.isNotEmpty()) (if (compact) 8.dp else 11.dp) else 0.dp)
            )

            // 3. 底部居中：高对比度、较高字重支出金额
            if (amountText.isNotEmpty()) {
                Text(
                    text = amountText,
                    style = TextStyle(
                        fontFamily = fonts.numeric,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (compact) 9.5.sp else 11.sp,
                        color = RedesignTokens.InkPrimary,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}

@Composable
private fun SelectedDayDetailHeader(
    snapshot: MonthCalendarSnapshot,
    weekCollapsed: Boolean? = null,
    onToggleWeekCollapsed: (() -> Unit)? = null
) {
    val fonts = LocalPreviewFontSet.current
    val date = snapshot.selectedDate
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "${date.monthValue}月${date.dayOfMonth}日 ${LedgerDataMapper.formatWeekdayCn(date.dayOfWeek)}",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    color = RedesignTokens.InkPrimary
                )
            )
            if (weekCollapsed != null && onToggleWeekCollapsed != null) {
                val interaction = remember { MutableInteractionSource() }
                val reduceMotion = LocalReduceMotion.current
                val angle by animateFloatAsState(
                    targetValue = if (weekCollapsed) 0f else 180f,
                    animationSpec = FoldLedgerMotion.settle(if (reduceMotion) 0 else FoldLedgerMotion.MICRO_MS),
                    label = "calendar_week_chevron"
                )
                Box(
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .foldTactilePress(interaction, targetScale = 0.94f)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Button,
                            onClick = onToggleWeekCollapsed
                        )
                        .testTag("calendar_week_toggle"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .clip(FoldLedgerWorkspaceTokens.PillShape)
                            .background(if (weekCollapsed) RedesignTokens.AccentYellowSoft else RedesignTokens.SoftRecessedBg)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = if (weekCollapsed) "展开" else "收起",
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                color = RedesignTokens.InkPrimary
                            )
                        )
                        Icon(
                            imageVector = previewIcon(PreviewIconKey.CHEVRON_DOWN),
                            contentDescription = null,
                            tint = RedesignTokens.InkSecondary,
                            modifier = Modifier.size(11.dp).graphicsLayer { rotationZ = angle }
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "支 ¥${PreviewSampleData.formatAmount(snapshot.selectedDayExpenseMinor)}",
                style = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = RedesignTokens.InkSecondary,
                    fontFeatureSettings = "tnum"
                )
            )
            if (snapshot.selectedDayIncomeMinor > 0L) {
                Text(
                    text = "收 ¥${PreviewSampleData.formatAmount(snapshot.selectedDayIncomeMinor)}",
                    style = TextStyle(
                        fontFamily = fonts.numeric,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = RedesignTokens.IncomeGreen,
                        fontFeatureSettings = "tnum"
                    )
                )
            }
        }
    }
}

@Composable
private fun SelectedDayTransactionList(
    snapshot: MonthCalendarSnapshot,
    onSelectTransaction: (PreviewTransaction) -> Unit,
    onAutoCollapseWeek: (() -> Unit)? = null,
    onAutoExpandWeek: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val items = snapshot.selectedDayGroups.flatMap { it.items }
    if (items.isEmpty()) {
        Box(
            modifier = modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            FoldLedgerEmptyGraphic(
                iconKey = PreviewIconKey.CALENDAR,
                title = "当日暂无记录",
                tint = FoldLedgerTint.SLATE
            )
        }
        return
    }
    val dayListState = rememberLazyListState()
    LaunchedEffect(snapshot.selectedDate) {
        dayListState.scrollToItem(0)
    }
    val density = LocalDensity.current
    val collapseThresholdPx = remember(density) { with(density) { 28.dp.toPx() } }
    val expandThresholdPx = remember(density) { with(density) { 26.dp.toPx() } }
    val currentCollapse by androidx.compose.runtime.rememberUpdatedState(onAutoCollapseWeek)
    val currentExpand by androidx.compose.runtime.rememberUpdatedState(onAutoExpandWeek)
    val hasCollapse = onAutoCollapseWeek != null
    val hasExpand = onAutoExpandWeek != null
    val scrollCollapseConnection = remember(hasCollapse, hasExpand, collapseThresholdPx, expandThresholdPx) {
        var accumulatedUpwardDrag = 0f
        var accumulatedDownwardPull = 0f
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    if (available.y < 0f) {
                        accumulatedDownwardPull = 0f
                        val collapse = currentCollapse
                        if (collapse != null) {
                            accumulatedUpwardDrag += -available.y
                            if (accumulatedUpwardDrag >= collapseThresholdPx) {
                                accumulatedUpwardDrag = 0f
                                collapse()
                            }
                        }
                    } else if (available.y > 0f) {
                        accumulatedUpwardDrag = 0f
                    }
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val expand = currentExpand ?: return Offset.Zero
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    accumulatedDownwardPull += available.y
                    if (accumulatedDownwardPull >= expandThresholdPx) {
                        accumulatedDownwardPull = 0f
                        expand()
                    }
                }
                return Offset.Zero
            }
        }
    }
    LazyColumn(
        state = dayListState,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onAutoCollapseWeek != null || onAutoExpandWeek != null) {
                    Modifier.nestedScroll(scrollCollapseConnection)
                } else Modifier
            )
            .flScrollEdgeEffect(dayListState, sides = FLScrollEdgeSides.BottomOnly),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        items(items, key = { "cal_tx_${it.id}" }) { tx ->
            RedesignTransactionRow(
                item = tx,
                compact = true,
                onClick = { onSelectTransaction(tx) }
            )
        }
    }
}
