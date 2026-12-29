package com.foldledger.app.ui.statistics
import com.foldledger.app.ui.components.foldConcentricSelection

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.cost.LivingCostEngine
import com.foldledger.app.core.data.cost.LivingCostPeriod
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.FirstPickerDate
import com.foldledger.app.ui.components.FoldLedgerBody
import com.foldledger.app.ui.components.FoldLedgerIconAction
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerPanelActions
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerSegmentedPill
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.PickerYears
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import java.time.LocalDate
import java.time.YearMonth

private val WEEK_SHORT_LABELS = listOf("一", "二", "三", "四", "五", "六", "日")

@Composable
internal fun LivingCostPeriodPickerModal(
    initialPeriod: LivingCostPeriod,
    initialStart: LocalDate,
    initialEnd: LocalDate,
    anchorToday: LocalDate,
    open: Boolean,
    onSelectPreset: (LivingCostPeriod) -> Unit,
    onApplyCustom: (LocalDate, LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    var draftPeriod by rememberSaveable(initialPeriod) { mutableStateOf(initialPeriod) }
    var startDate by rememberSaveable(initialStart) { mutableStateOf(initialStart) }
    var endDate by rememberSaveable(initialEnd) { mutableStateOf(if (initialEnd.isBefore(initialStart)) initialStart else initialEnd) }
    var activeSlot by rememberSaveable { mutableIntStateOf(0) } // 0 = start, 1 = end
    var viewYear by rememberSaveable(initialStart) {
        mutableIntStateOf(initialStart.year.coerceIn(FirstPickerDate.year, maxOf(FirstPickerDate.year, anchorToday.year)))
    }
    var viewMonth by rememberSaveable(initialStart) { mutableIntStateOf(initialStart.monthValue) }
    var jumpMode by rememberSaveable { mutableIntStateOf(0) } // 0 = calendar, 1 = years, 2 = months

    LaunchedEffect(open, initialPeriod, initialStart, initialEnd) {
        if (open) {
            draftPeriod = initialPeriod
            startDate = initialStart
            endDate = if (initialEnd.isBefore(initialStart)) initialStart else initialEnd
            activeSlot = 0
            viewYear = initialStart.year.coerceIn(FirstPickerDate.year, maxOf(FirstPickerDate.year, anchorToday.year))
            viewMonth = initialStart.monthValue
            jumpMode = 0
        }
    }

    val visibleYm = YearMonth.of(viewYear, viewMonth)
    val maxYm = YearMonth.from(anchorToday)
    val minYm = YearMonth.from(FirstPickerDate)

    FoldLedgerModalContainer(
        onDismissRequest = onDismiss,
        size = OverlaySize.DATE_PICKER,
        open = open
    ) {
        FoldLedgerModalHeader(title = "选择统计周期", onClose = onDismiss)
        FoldLedgerSegmentedPill(
            liquid = true,
            options = LivingCostPeriod.entries.map { it.label },
            selectedIndex = draftPeriod.ordinal,
            onSelect = { idx ->
                val chosen = LivingCostPeriod.entries[idx]
                if (chosen != LivingCostPeriod.CUSTOM) {
                    onSelectPreset(chosen)
                } else {
                    draftPeriod = LivingCostPeriod.CUSTOM
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("period_modal_presets")
        )

        if (draftPeriod == LivingCostPeriod.CUSTOM) {
            val totalDays = LivingCostEngine.daysBetweenInclusive(startDate, endDate)
            val dateSlotsBlock: @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RangeSlotCard(
                        label = "开始日期",
                        value = startDate.toString(),
                        selected = activeSlot == 0,
                        onClick = {
                            activeSlot = 0
                            viewYear = startDate.year
                            viewMonth = startDate.monthValue
                            jumpMode = 0
                        },
                        modifier = Modifier.weight(1f)
                    )
                    RangeSlotCard(
                        label = "结束日期（${totalDays}天）",
                        value = endDate.toString(),
                        selected = activeSlot == 1,
                        onClick = {
                            activeSlot = 1
                            viewYear = endDate.year
                            viewMonth = endDate.monthValue
                            jumpMode = 0
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            val quickChipsBlock: @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuickRangeChip("最近 14 天") {
                        startDate = anchorToday.minusDays(13L)
                        endDate = anchorToday
                        activeSlot = 1
                        viewYear = endDate.year
                        viewMonth = endDate.monthValue
                        jumpMode = 0
                    }
                    QuickRangeChip("本月至今") {
                        startDate = anchorToday.withDayOfMonth(1)
                        endDate = anchorToday
                        activeSlot = 1
                        viewYear = endDate.year
                        viewMonth = endDate.monthValue
                        jumpMode = 0
                    }
                    QuickRangeChip("上个月") {
                        val prev = YearMonth.from(anchorToday).minusMonths(1L)
                        startDate = prev.atDay(1)
                        endDate = prev.atEndOfMonth()
                        activeSlot = 1
                        viewYear = endDate.year
                        viewMonth = endDate.monthValue
                        jumpMode = 0
                    }
                }
            }
            val calendarBlock: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        FoldLedgerIconAction(
                            icon = previewIcon(PreviewIconKey.CHEVRON_LEFT),
                            label = "上个月",
                            onClick = {
                                val prev = visibleYm.minusMonths(1L)
                                if (prev >= minYm) {
                                    viewYear = prev.year
                                    viewMonth = prev.monthValue
                                }
                            },
                            enabled = visibleYm > minYm && jumpMode == 0
                        )
                        QuickRangeChip("${viewYear}年${viewMonth}月 ▾", emphasized = jumpMode != 0) {
                            jumpMode = if (jumpMode == 0) 1 else 0
                        }
                        FoldLedgerIconAction(
                            icon = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
                            label = "下个月",
                            onClick = {
                                val next = visibleYm.plusMonths(1L)
                                if (next <= maxYm) {
                                    viewYear = next.year
                                    viewMonth = next.monthValue
                                }
                            },
                            enabled = visibleYm < maxYm && jumpMode == 0
                        )
                    }
                    when (jumpMode) {
                        1 -> PickerYears(viewYear) { picked ->
                            viewYear = picked.coerceIn(FirstPickerDate.year, anchorToday.year)
                            jumpMode = 2
                        }
                        2 -> MonthJumpGrid(viewMonth) { picked ->
                            val targetYm = YearMonth.of(viewYear, picked)
                            val clamped = if (targetYm > maxYm) maxYm else targetYm
                            viewYear = clamped.year
                            viewMonth = clamped.monthValue
                            jumpMode = 0
                        }
                        else -> RangeCalendarGrid(
                            month = visibleYm,
                            startDate = startDate,
                            endDate = endDate,
                            today = anchorToday,
                            onPickDay = { picked ->
                                if (activeSlot == 0) {
                                    startDate = picked
                                    if (picked.isAfter(endDate)) endDate = picked
                                    activeSlot = 1
                                } else {
                                    if (picked.isBefore(startDate)) {
                                        endDate = startDate
                                        startDate = picked
                                    } else {
                                        endDate = picked
                                    }
                                }
                            }
                        )
                    }
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
            ) {
                val widePicker = maxWidth >= 480.dp
                if (widePicker) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        val leftScroll = rememberScrollState()
                        val rightScroll = rememberScrollState()
                        Column(
                            modifier = Modifier
                                .weight(0.45f)
                                .flScrollEdgeEffect(
                                    scrollState = leftScroll,
                                    sides = FLScrollEdgeSides.BottomOnly,
                                    fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                                    blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                                )
                                .verticalScroll(leftScroll),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            dateSlotsBlock()
                            quickChipsBlock()
                        }
                        Column(
                            modifier = Modifier
                                .weight(0.55f)
                                .flScrollEdgeEffect(
                                    scrollState = rightScroll,
                                    sides = FLScrollEdgeSides.BottomOnly,
                                    fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                                    blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                                )
                                .verticalScroll(rightScroll),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            calendarBlock()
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
                            .verticalScroll(singleScroll),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        dateSlotsBlock()
                        quickChipsBlock()
                        calendarBlock()
                    }
                }
            }

            FoldLedgerPanelActions {
                FoldLedgerSecondaryButton("取消", onDismiss)
                FoldLedgerPrimaryButton(
                    text = "应用周期",
                    onClick = { if (open) onApplyCustom(startDate, endDate) },
                    modifier = Modifier.weight(1f).testTag("period_apply_btn")
                )
            }
        }
    }
}

@Composable
private fun RangeSlotCard(
    label: String,
    value: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val source = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .foldConcentricSelection(
                selected = selected,
                shape = FoldLedgerWorkspaceTokens.InsetShape,
                idle = FoldLedgerColors.SoftRecessedBg,
                compact = true
            )
            .foldInteractionLayer(source)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = RedesignTokens.InkSecondary)
        Text(value, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = RedesignTokens.InkPrimary)
    }
}

@Composable
private fun QuickRangeChip(
    text: String,
    emphasized: Boolean = false,
    onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .heightIn(min = FoldLedgerWorkspaceTokens.CompactActionHeight)
            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .foldConcentricSelection(
                selected = emphasized,
                shape = FoldLedgerWorkspaceTokens.PillShape,
                idle = FoldLedgerColors.SoftRecessedBg,
                compact = true
            )
            .foldInteractionLayer(source)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = RedesignTokens.InkPrimary)
    }
}

@Composable
private fun MonthJumpGrid(selectedMonth: Int, onPick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        (1..12).chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { m ->
                    val sel = m == selectedMonth
                    val source = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .foldConcentricSelection(
                                selected = sel,
                                shape = FoldLedgerWorkspaceTokens.ControlShape,
                                idle = FoldLedgerColors.SoftRecessedBg,
                                compact = true
                            )
                            .foldInteractionLayer(source)
                            .clickable(source, indication = null, role = Role.Button) { onPick(m) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("${m}月", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = RedesignTokens.InkPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun RangeCalendarGrid(
    month: YearMonth,
    startDate: LocalDate,
    endDate: LocalDate,
    today: LocalDate,
    onPickDay: (LocalDate) -> Unit
) {
    Box(Modifier.fillMaxWidth()) {
        val firstOffset = month.atDay(1).dayOfWeek.value - 1
        val days = (1..month.lengthOfMonth()).map(month::atDay)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth()) {
                WEEK_SHORT_LABELS.forEach { w ->
                    Box(Modifier.weight(1f).padding(vertical = 2.dp), contentAlignment = Alignment.Center) {
                        FoldLedgerBody(w, secondary = true)
                    }
                }
            }
            (List<LocalDate?>(firstOffset) { null } + days).chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (col in 0..6) {
                        val day = week.getOrNull(col)
                        if (day == null) {
                            Spacer(Modifier.weight(1f))
                        } else {
                            val isFuture = day.isAfter(today)
                            val isEdge = day == startDate || day == endDate
                            val inRange = day.isAfter(startDate) && day.isBefore(endDate)
                            val isToday = day == today
                            val source = remember { MutableInteractionSource() }
                            val bg = when {
                                isEdge -> FoldLedgerColors.AccentYellow
                                inRange -> FoldLedgerColors.AccentYellowSoft
                                else -> Color.Transparent
                            }
                            val textColor = when {
                                isFuture -> RedesignTokens.InkMuted
                                else -> RedesignTokens.InkPrimary
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .clip(FoldLedgerWorkspaceTokens.ControlShape)
                                    .background(bg)
                                    .then(
                                        if (!isFuture) {
                                            Modifier
                                                .foldInteractionLayer(source)
                                                .clickable(source, indication = null, role = Role.Button) { onPickDay(day) }
                                        } else Modifier
                                    )
                                    .semantics {
                                        contentDescription = "${day.year}年${day.monthValue}月${day.dayOfMonth}日"
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = day.dayOfMonth.toString(),
                                    fontSize = 13.5.sp,
                                    fontWeight = if (isEdge || isToday) FontWeight.Bold else FontWeight.Medium,
                                    color = textColor
                                )
                                if (isToday) {
                                    Box(
                                        Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(bottom = 3.dp)
                                            .size(4.dp)
                                            .clip(CircleShape)
                                            .background(if (isEdge) RedesignTokens.InkPrimary else FoldLedgerColors.AccentYellow)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
