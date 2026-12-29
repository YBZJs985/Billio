package com.foldledger.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.designsystem.LocalFoldLedgerTokens
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

internal val FirstPickerDate = LocalDate.of(1900, 1, 1)
internal val LastPickerDate = LocalDate.of(2200, 12, 31)

/**
 * 层层递进式极简日期选择器（已移除独立的年月灰框容器）：
 * - level 0（选日）：点击顶部的「YYYY年 M月」切换至选月；
 * - level 1（选月）：点击顶部的「YYYY年」切换至选年，选择某月回到选日；
 * - level 2（选年）：选择某年回到选月，再次点击顶部标题直接回到选日。
 */
@Composable
internal fun FoldLedgerDatePicker(
    title: String,
    initial: LocalDate,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
    open: Boolean = true
) {
    var selectedDay by rememberSaveable(initial) { mutableStateOf(initial.coerceIn(FirstPickerDate, LastPickerDate).toEpochDay()) }
    var year by rememberSaveable(initial) { mutableIntStateOf(initial.year.coerceIn(FirstPickerDate.year, LastPickerDate.year)) }
    var month by rememberSaveable(initial) { mutableIntStateOf(initial.monthValue) }
    var level by rememberSaveable { mutableIntStateOf(0) } // 0: 日, 1: 月, 2: 年
    val visibleMonth = YearMonth.of(year, month)
    val selected = LocalDate.ofEpochDay(selectedDay)

    FoldLedgerModalContainer(
        onDismiss,
        size = OverlaySize.DATE_PICKER,
        open = open,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        val clockTick = rememberPickerTick()
        val browse: (YearMonth) -> Unit = { value ->
            if (open && value.year in FirstPickerDate.year..LastPickerDate.year && value != visibleMonth) {
                clockTick()
                year = value.year
                month = value.monthValue
            }
        }
        val pick: (LocalDate) -> Unit = { value ->
            if (open) {
                if (selectedDay != value.toEpochDay()) clockTick()
                selectedDay = value.toEpochDay()
                year = value.year
                month = value.monthValue
                level = 0
            }
        }
        FoldLedgerModalHeader(title, subtitle = selected.toString(), onClose = onDismiss)
        HierarchicalCalendarBody(
            year = year,
            month = month,
            level = level,
            selected = selected,
            onLevelChange = { next -> clockTick(); level = next },
            onBrowseMonth = browse,
            onPickYear = { pickedYear ->
                browse(YearMonth.of(pickedYear, month))
                level = 1
            },
            onPickMonth = { pickedMonth ->
                browse(YearMonth.of(year, pickedMonth))
                level = 0
            },
            onPickDate = pick,
            modifier = Modifier.weight(1f, fill = false).fillMaxWidth()
        )
        FoldLedgerPanelActions {
            FoldLedgerSecondaryButton("今天", { pick(LocalDate.now().coerceIn(FirstPickerDate, LastPickerDate)) }, Modifier.weight(1f))
            FoldLedgerPrimaryButton("确定", { if (open) onPick(selected) }, modifier = Modifier.weight(1f))
        }
    }
}

/**
 * 记账专用一体化「日期 + 时分」选择器：
 * - 默认承载当前日期与时分，支持点击顶部年月数字层层递进（日 → 月 → 年）；
 * - 窄屏通过顶部精致的时分胶囊无缝切换 24h 双列惯性滚轮；宽屏左日历右时分滚轮同屏并排。
 */
@Composable
internal fun FoldLedgerEntryDateTimePicker(
    title: String,
    initialDateTime: LocalDateTime,
    onPick: (LocalDateTime) -> Unit,
    onDismiss: () -> Unit,
    open: Boolean = true
) {
    val safeInitialDate = initialDateTime.toLocalDate().coerceIn(FirstPickerDate, LastPickerDate)
    var selectedDay by rememberSaveable(safeInitialDate) { mutableStateOf(safeInitialDate.toEpochDay()) }
    var year by rememberSaveable(safeInitialDate) { mutableIntStateOf(safeInitialDate.year) }
    var month by rememberSaveable(safeInitialDate) { mutableIntStateOf(safeInitialDate.monthValue) }
    var hour by rememberSaveable(initialDateTime) { mutableIntStateOf(initialDateTime.hour.coerceIn(0, 23)) }
    var minute by rememberSaveable(initialDateTime) { mutableIntStateOf(initialDateTime.minute.coerceIn(0, 59)) }
    var level by rememberSaveable { mutableIntStateOf(0) } // 0: 日, 1: 月, 2: 年
    var editingTime by rememberSaveable { mutableStateOf(false) }

    val visibleMonth = YearMonth.of(year, month)
    val selectedDate = LocalDate.ofEpochDay(selectedDay)
    val timeText = remember(hour, minute) {
        "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
    }
    val dateSubtitle = remember(selectedDate) {
        "${selectedDate.year}年${selectedDate.monthValue}月${selectedDate.dayOfMonth}日 · 周${weekdays[selectedDate.dayOfWeek.value - 1]}"
    }

    FoldLedgerModalContainer(
        onDismiss,
        size = OverlaySize.DATE_PICKER,
        open = open,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        val clockTick = rememberPickerTick()
        val browse: (YearMonth) -> Unit = { value ->
            if (open && value.year in FirstPickerDate.year..LastPickerDate.year && value != visibleMonth) {
                clockTick()
                year = value.year
                month = value.monthValue
            }
        }
        val pickDate: (LocalDate) -> Unit = { value ->
            if (open) {
                if (selectedDay != value.toEpochDay()) clockTick()
                selectedDay = value.toEpochDay()
                year = value.year
                month = value.monthValue
                level = 0
            }
        }

        FoldLedgerModalHeader(title, onClose = onDismiss)

        BoxWithConstraints(Modifier.weight(1f, fill = false).fillMaxWidth()) {
            val sideBySide = maxWidth >= 520.dp
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // 顶部日期与时分状态切换胶囊栏
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val dateTabSrc = remember { MutableInteractionSource() }
                    val dateActive = sideBySide || !editingTime
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 38.dp)
                            .clip(FoldLedgerWorkspaceTokens.PillShape)
                            .previewPress(dateTabSrc)
                            .then(if (liquidPreview) Modifier.timePickerGlass(FoldLedgerWorkspaceTokens.PillShape, dateActive)
                                else Modifier.background(if (dateActive) FoldLedgerColors.WarmSelectedWash else FoldLedgerColors.WarmSoftSurface))
                            .then(
                                if (!liquidPreview && dateActive) Modifier.border(
                                    FoldLedgerWorkspaceTokens.DividerThickness,
                                    FoldLedgerColors.WarmSelectedBorder,
                                    FoldLedgerWorkspaceTokens.PillShape
                                ) else Modifier
                            )
                            .foldInteractionLayer(dateTabSrc, outline = FoldLedgerWorkspaceTokens.PillShape)
                            .clickable(dateTabSrc, indication = null, role = Role.Tab) {
                                if (editingTime) {
                                    clockTick()
                                    editingTime = false
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                            .testTag("entry_picker_date_tab"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = previewIcon(PreviewIconKey.CALENDAR),
                            contentDescription = null,
                            tint = if (dateActive) FoldLedgerColors.TintGoldInk else FoldLedgerColors.InkSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = dateSubtitle,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = FoldLedgerColors.InkPrimary,
                            maxLines = 1
                        )
                    }

                    val timeTabSrc = remember { MutableInteractionSource() }
                    val timeActive = !sideBySide && editingTime
                    Row(
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .clip(FoldLedgerWorkspaceTokens.PillShape)
                            .previewPress(timeTabSrc)
                            .then(if (liquidPreview) Modifier.timePickerGlass(FoldLedgerWorkspaceTokens.PillShape, timeActive)
                                else Modifier.background(if (timeActive) FoldLedgerColors.WarmSelectedWash else FoldLedgerColors.WarmSoftSurface))
                            .then(
                                if (!liquidPreview && timeActive) Modifier.border(
                                    FoldLedgerWorkspaceTokens.DividerThickness,
                                    FoldLedgerColors.WarmSelectedBorder,
                                    FoldLedgerWorkspaceTokens.PillShape
                                ) else Modifier
                            )
                            .foldInteractionLayer(timeTabSrc, outline = FoldLedgerWorkspaceTokens.PillShape)
                            .clickable(timeTabSrc, indication = null, role = Role.Tab) {
                                if (!sideBySide) {
                                    clockTick()
                                    editingTime = !editingTime
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                            .testTag("entry_picker_time_tab"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val clockTint = if (timeActive) {
                            FoldLedgerColors.TintGoldInk
                        } else {
                            FoldLedgerColors.InkSecondary
                        }
                        Canvas(modifier = Modifier.size(14.dp)) {
                            val strokeW = 1.5.dp.toPx()
                            val r = size.minDimension / 2f - strokeW / 2f
                            val c = center
                            drawCircle(color = clockTint, radius = r, center = c, style = Stroke(width = strokeW))
                            drawLine(
                                color = clockTint,
                                start = c,
                                end = Offset(c.x, c.y - r * 0.56f),
                                strokeWidth = strokeW,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = clockTint,
                                start = c,
                                end = Offset(c.x + r * 0.44f, c.y + r * 0.14f),
                                strokeWidth = strokeW,
                                cap = StrokeCap.Round
                            )
                        }
                        Text(
                            text = timeText,
                            style = TextStyle(
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = FoldLedgerColors.InkPrimary,
                                fontFeatureSettings = "tnum"
                            )
                        )
                    }
                }

                HorizontalDivider(thickness = FoldLedgerWorkspaceTokens.DividerThickness, color = FoldLedgerColors.SubtleDivider)

                if (sideBySide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HierarchicalCalendarBody(
                            year = year,
                            month = month,
                            level = level,
                            selected = selectedDate,
                            onLevelChange = { next -> clockTick(); level = next },
                            onBrowseMonth = browse,
                            onPickYear = { y -> browse(YearMonth.of(y, month)); level = 1 },
                            onPickMonth = { m -> browse(YearMonth.of(year, m)); level = 0 },
                            onPickDate = pickDate,
                            modifier = Modifier.weight(1.25f)
                        )
                        Column(
                            modifier = Modifier.weight(0.85f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BillioWheelTimePickerContent(
                                hour = hour,
                                minute = minute,
                                onTimeChange = { h, m -> hour = h; minute = m },
                                visibleCount = 3
                            )
                            QuickTimePresetsRow(onSelect = { h, m -> clockTick(); hour = h; minute = m })
                        }
                    }
                } else {
                    FoldLedgerStepMotion(step = if (editingTime) 1 else 0) { tabStep ->
                        if (tabStep == 1) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                BillioWheelTimePickerContent(
                                    hour = hour,
                                    minute = minute,
                                    onTimeChange = { h, m -> hour = h; minute = m },
                                    visibleCount = 3
                                )
                                QuickTimePresetsRow(onSelect = { h, m -> clockTick(); hour = h; minute = m })
                            }
                        } else {
                            HierarchicalCalendarBody(
                                year = year,
                                month = month,
                                level = level,
                                selected = selectedDate,
                                onLevelChange = { next -> clockTick(); level = next },
                                onBrowseMonth = browse,
                                onPickYear = { y -> browse(YearMonth.of(y, month)); level = 1 },
                                onPickMonth = { m -> browse(YearMonth.of(year, m)); level = 0 },
                                onPickDate = pickDate,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }

        FoldLedgerPanelActions {
            FoldLedgerSecondaryButton("此刻", {
                val now = LocalDateTime.now()
                pickDate(now.toLocalDate().coerceIn(FirstPickerDate, LastPickerDate))
                hour = now.hour
                minute = now.minute
            }, Modifier.weight(1f))
            FoldLedgerPrimaryButton(
                text = "确定",
                onClick = {
                    if (open) {
                        onPick(LocalDateTime.of(selectedDate, LocalTime.of(hour, minute)))
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun QuickTimePresetsRow(onSelect: (Int, Int) -> Unit) {
    val presets = listOf("08:30" to (8 to 30), "12:30" to (12 to 30), "18:30" to (18 to 30), "22:00" to (22 to 0))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        presets.forEach { (label, hm) ->
            val src = remember(label) { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .clip(FoldLedgerWorkspaceTokens.PillShape)
                    .background(FoldLedgerColors.WarmSoftSurface)
                    .foldInteractionLayer(src, outline = FoldLedgerWorkspaceTokens.PillShape)
                    .clickable(src, indication = null, role = Role.Button) { onSelect(hm.first, hm.second) }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = label,
                    style = TextStyle(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = FoldLedgerColors.InkSecondary,
                        fontFeatureSettings = "tnum"
                    )
                )
            }
        }
    }
}

@Composable
private fun HierarchicalCalendarBody(
    year: Int,
    month: Int,
    level: Int,
    selected: LocalDate,
    onLevelChange: (Int) -> Unit,
    onBrowseMonth: (YearMonth) -> Unit,
    onPickYear: (Int) -> Unit,
    onPickMonth: (Int) -> Unit,
    onPickDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val visibleMonth = YearMonth.of(year, month)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // 合并式顶部可下钻标题栏：点击数字依次由「选日 -> 选月 -> 选年 -> 选日」循环递进
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val canStepPrev = when (level) {
                0 -> visibleMonth > YearMonth.from(FirstPickerDate)
                1 -> year > FirstPickerDate.year
                else -> false
            }
            val canStepNext = when (level) {
                0 -> visibleMonth < YearMonth.from(LastPickerDate)
                1 -> year < LastPickerDate.year
                else -> false
            }
            if (level < 2) {
                FoldLedgerIconAction(
                    icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    label = if (level == 0) "上个月" else "上一年",
                    onClick = {
                        if (level == 0) onBrowseMonth(visibleMonth.minusMonths(1))
                        else onBrowseMonth(YearMonth.of((year - 1).coerceAtLeast(FirstPickerDate.year), month))
                    },
                    enabled = canStepPrev
                )
            } else {
                Spacer(Modifier.width(40.dp))
            }

            val titleSrc = remember { MutableInteractionSource() }
            val headerTitle = when (level) {
                0 -> "${year}年 ${month}月"
                1 -> "${year}年"
                else -> "选择年份 · ${year}年"
            }
            val nextLevelDesc = when (level) {
                0 -> "切换为选择月份"
                1 -> "切换为选择年份"
                else -> "返回选择日期"
            }
            Row(
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .foldConcentricSelection(
                        selected = level > 0,
                        shape = FoldLedgerWorkspaceTokens.PillShape,
                        idle = FoldLedgerColors.WarmSoftSurface,
                        compact = true
                    )
                    .foldInteractionLayer(titleSrc, outline = FoldLedgerWorkspaceTokens.PillShape)
                    .clickable(titleSrc, indication = null, role = Role.Button) {
                        onLevelChange((level + 1) % 3)
                    }
                    .semantics { contentDescription = nextLevelDesc }
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .testTag("hierarchical_date_header_btn"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                FoldLedgerPeriodMotion(year * 12 + month) { _ ->
                    Text(
                        text = headerTitle,
                        style = TextStyle(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = FoldLedgerColors.InkPrimary,
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
                Icon(
                    imageVector = previewIcon(PreviewIconKey.CHEVRON_DOWN),
                    contentDescription = null,
                    tint = FoldLedgerColors.InkSecondary,
                    modifier = Modifier
                        .size(13.dp)
                        .graphicsLayer { rotationZ = if (level == 2) 180f else 0f }
                )
            }

            if (level < 2) {
                FoldLedgerIconAction(
                    icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    label = if (level == 0) "下个月" else "下一年",
                    onClick = {
                        if (level == 0) onBrowseMonth(visibleMonth.plusMonths(1))
                        else onBrowseMonth(YearMonth.of((year + 1).coerceAtMost(LastPickerDate.year), month))
                    },
                    enabled = canStepNext
                )
            } else {
                Spacer(Modifier.width(40.dp))
            }
        }

        FoldLedgerStepMotion(step = level) { activeLevel ->
            when (activeLevel) {
                0 -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    CalendarDays(visibleMonth, selected, onPickDate)
                }
                1 -> PickerMonths(month, onPickMonth)
                else -> PickerYears(year, onPickYear)
            }
        }
    }
}

@Composable
private fun CalendarDays(month: YearMonth, selected: LocalDate, onPick: (LocalDate) -> Unit) {
    val today = remember { LocalDate.now() }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val narrow = maxWidth < 240.dp
        val first = month.atDay(1).dayOfWeek.value - 1
        val days = (1..month.lengthOfMonth()).map(month::atDay)
        Column(Modifier.fillMaxWidth()) {
            if (narrow) {
                days.forEach { date ->
                    PickerCell(
                        "${date.monthValue}月${date.dayOfMonth}日 · 周${weekdays[date.dayOfWeek.value - 1]}",
                        date == selected,
                        { onPick(date) },
                        Modifier.fillMaxWidth(),
                        isToday = date == today
                    )
                }
            } else {
                Row(Modifier.fillMaxWidth()) {
                    weekdays.forEach { label ->
                        Box(Modifier.weight(1f).padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = FoldLedgerColors.InkMuted)
                        }
                    }
                }
                (List<LocalDate?>(first) { null } + days).chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        (0..6).forEach { column ->
                            val day = week.getOrNull(column)
                            if (day == null) Spacer(Modifier.weight(1f))
                            else PickerCell(
                                day.dayOfMonth.toString(),
                                day == selected,
                                { onPick(day) },
                                Modifier.weight(1f),
                                "${day.year}年${day.monthValue}月${day.dayOfMonth}日",
                                isToday = day == today
                            )
                        }
                    }
                }
            }
        }
    }
}

private val weekdays = listOf("一", "二", "三", "四", "五", "六", "日")

@Composable
internal fun PickerYears(selected: Int, onPick: (Int) -> Unit) {
    val years = remember { (FirstPickerDate.year..LastPickerDate.year).chunked(3) }
    val state = rememberLazyListState(((selected - FirstPickerDate.year) / 3 - 1).coerceAtLeast(0))
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 236.dp), state = state, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items(years, key = { it.first() }) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { year ->
                    PickerCell(year.toString(), year == selected, { onPick(year) }, Modifier.weight(1f), "${year}年")
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
internal fun PickerMonths(selected: Int, onPick: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        (1..12).chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { month ->
                    PickerCell("${month}月", month == selected, { onPick(month) }, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun FoldLedgerTimePicker(
    title: String,
    initial: LocalTime,
    onPick: (LocalTime) -> Unit,
    onDismiss: () -> Unit,
    open: Boolean = true
) {
    BillioWheelTimePickerDialog(
        title = title,
        initial = initial,
        onConfirm = onPick,
        onDismiss = onDismiss,
        open = open
    )
}

@Composable
internal fun rememberPickerTick(): () -> Unit {
    val controller = LocalFeedbackController.current
    val view = LocalView.current
    return remember(controller, view) { { controller?.perform(view, FeedbackCue.Tick); Unit } }
}

@Composable
internal fun PickerCell(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String = text,
    multiSelect: Boolean = false,
    outlined: Boolean = false,
    isToday: Boolean = false
) {
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(LocalFoldLedgerTokens.current.radius.sm)
    val idleBg = if (outlined) FoldLedgerColors.WarmSoftSurface else Color.Transparent
    val textColor = FoldLedgerColors.InkPrimary
    val borderMod = when {
        selected -> Modifier
        outlined -> Modifier.border(BorderStroke(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.WarmLine), shape)
        isToday -> Modifier.border(BorderStroke(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.WarmSelectedBorder), shape)
        else -> Modifier
    }
    val action = if (multiSelect) {
        Modifier.toggleable(selected, source, indication = null, role = Role.Checkbox) { onClick() }
    } else {
        Modifier.selectable(selected, source, indication = null, role = Role.RadioButton, onClick = onClick)
    }
    Box(
        modifier
            .heightIn(min = 44.dp)
            .previewPress(source)
            .foldConcentricSelection(selected = selected, shape = shape, idle = idleBg, compact = true)
            .then(borderMod)
            .foldInteractionLayer(source, outline = shape)
            .then(action)
            .semantics { if (description != text) contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = TextStyle(
                color = textColor,
                fontSize = 14.sp,
                fontWeight = if (selected || isToday) FontWeight.Bold else FontWeight.Medium,
                fontFeatureSettings = "tnum"
            )
        )
    }
}
