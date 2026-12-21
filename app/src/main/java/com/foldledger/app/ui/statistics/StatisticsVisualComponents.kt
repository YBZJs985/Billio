package com.foldledger.app.ui.statistics
import com.foldledger.app.ui.components.reserveHorizontalSwipe
import com.foldledger.app.ui.components.neutralControl
import com.foldledger.app.ui.components.softGlass
import com.foldledger.app.ui.components.liquidPreview
import androidx.compose.runtime.rememberUpdatedState
import com.foldledger.app.ui.components.rememberPickerTick
import com.foldledger.app.ui.components.trendArea
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.gestures.detectHorizontalDragGestures

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.database.dao.HabitGroup
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.model.ReportPoint
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerCardLevel
import com.foldledger.app.ui.components.FoldLedgerDisclosure
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerPeriodMotion
import com.foldledger.app.ui.components.LocalMotionPlayback
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import java.time.LocalDate
import java.util.Locale

private const val AXIS_DIVISIONS = 3
private const val BAR_MIN_HEIGHT_DP = 4f
private const val DASH_LENGTH_PX = 8f
private const val DASH_GAP_PX = 6f
private const val DIMMED_BAR_ALPHA = 0.40f
private const val HOURS_IN_DAY = 24
private val HOUR_LABEL_TICKS = listOf("00", "06", "12", "18", "23")

@Composable
internal fun PeriodStepperPill(
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    center: @Composable () -> Unit
) {
    val arrowWidth = if (compact) 24 else 32
    Row(
        modifier = modifier
            .height(FoldLedgerWorkspaceTokens.ToolbarHeight)
            .then(if (liquidPreview) Modifier.softGlass(CircleShape) else Modifier.clip(FoldLedgerWorkspaceTokens.ControlShape)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StepperArrowButton(
            icon = previewIcon(PreviewIconKey.CHEVRON_LEFT),
            description = "上一周期",
            onClick = onPrevious,
            widthDp = arrowWidth
        )
        StepperDivider()
        Box(
            modifier = Modifier
                .height(FoldLedgerWorkspaceTokens.ToolbarHeight)
                .testTag("report_date_anchor"),
            contentAlignment = Alignment.Center
        ) {
            center()
        }
        StepperDivider()
        StepperArrowButton(
            icon = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
            description = "下一周期",
            onClick = onNext,
            widthDp = arrowWidth
        )
    }
}

@Composable
internal fun <T : Comparable<T>> PeriodStepperLabel(
    periodKey: T,
    textForKey: (T) -> String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val source = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxHeight()
            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .clip(CircleShape)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (compact) 5.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
    ) {
        FoldLedgerPeriodMotion(periodKey) { shown ->
            Text(
                text = textForKey(shown),
                fontSize = if (compact) 12.sp else 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = RedesignTokens.InkPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = previewIcon(PreviewIconKey.CHEVRON_DOWN),
            contentDescription = null,
            tint = RedesignTokens.InkSecondary,
            modifier = Modifier.size(if (compact) 12.dp else 14.dp)
        )
    }
}

@Composable
internal fun ReportPillAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    trailingFlipped: Boolean = false
) {
    val source = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .heightIn(min = FoldLedgerWorkspaceTokens.CompactActionHeight)
            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .clip(CircleShape)
            .then(when {
                liquidPreview -> Modifier.neutralControl(CircleShape, emphasized)
                emphasized -> Modifier.background(FoldLedgerColors.AccentYellowSoft)
                else -> Modifier
            })
            .foldInteractionLayer(source)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, tint = RedesignTokens.InkPrimary, modifier = Modifier.size(14.dp))
        }
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = RedesignTokens.InkPrimary,
            maxLines = 1,
            softWrap = false
        )
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = RedesignTokens.InkSecondary,
                modifier = Modifier
                    .size(14.dp)
                    .graphicsLayer { if (trailingFlipped) rotationZ = 180f }
            )
        }
    }
}

@Composable
internal fun ReportTrendCanvas(
    points: List<ReportPoint>,
    yearly: Boolean,
    drawExpense: Boolean,
    drawIncome: Boolean,
    selection: Int?,
    onSelect: (Int?) -> Unit,
    observedUntil: java.time.LocalDate,
    modifier: Modifier = Modifier
) {
    val maxAmount = remember(points, drawExpense, drawIncome) {
        points.maxOfOrNull {
            maxOf(if (drawExpense) it.expense else 0L, if (drawIncome) it.income else 0L)
        }?.coerceAtLeast(0L) ?: 0L
    }
    val reduceMotion = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    val played = rememberSaveable(points.firstOrNull()?.start, points.size, yearly, drawExpense, drawIncome) { mutableStateOf(false) }
    val progress = remember { Animatable(if (reduceMotion || played.value) 1f else 0f) }
    LaunchedEffect(points.firstOrNull()?.start, points.size, yearly, drawExpense, drawIncome, reduceMotion) {
        if (reduceMotion || played.value) {
            progress.snapTo(1f)
        } else {
            played.value = true
            progress.snapTo(0.08f)
            progress.animateTo(1f, FoldLedgerMotion.settle(FoldLedgerMotion.CHART_MS * playback))
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth()) {
            Text(
                text = compactAxisAmount(maxAmount),
                fontSize = 10.sp,
                color = RedesignTokens.InkMuted,
                modifier = Modifier.align(Alignment.TopEnd)
            )
        }
        val tick = rememberPickerTick()
        val currentSelection = rememberUpdatedState(selection)
        val select = rememberUpdatedState(onSelect)
        val barCorner = FoldLedgerWorkspaceTokens.BarCornerRadius
        val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(DASH_LENGTH_PX, DASH_GAP_PX), 0f) }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(FoldLedgerWorkspaceTokens.ChartHeight)
                .reserveHorizontalSwipe().pointerInput(points) {
                    var last = currentSelection.value
                    detectHorizontalDragGestures(onDragStart = { last = currentSelection.value }) { change, _ ->
                        if (points.isNotEmpty()) {
                            val index = (change.position.x / size.width * points.size).toInt().coerceIn(points.indices)
                            if (index != last) {
                                last = index
                                tick()
                                select.value(index)
                            }
                        }
                    }
                }
                .reserveHorizontalSwipe().pointerInput(points) {
                    detectTapGestures { hit ->
                        if (points.isNotEmpty()) {
                            val index = (hit.x / size.width * points.size).toInt().coerceIn(points.indices)
                            select.value(index)
                        }
                    }
                }
        ) {
            val basePad = 6.dp.toPx()
            val chartBottom = size.height - basePad
            val chartHeight = (chartBottom - 4.dp.toPx()).coerceAtLeast(1f)
            for (step in 0 until AXIS_DIVISIONS step 2) {
                val y = 4.dp.toPx() + chartHeight * step / AXIS_DIVISIONS
                drawLine(FoldLedgerColors.ChartGridLine, Offset(0f, y), Offset(size.width, y), pathEffect = dashEffect)
            }
            drawLine(FoldLedgerColors.SubtleDivider, Offset(0f, chartBottom), Offset(size.width, chartBottom), strokeWidth = 1.dp.toPx())

            val cell = size.width / points.size.coerceAtLeast(1)
            val cornerPx = barCorner.toPx()
            val minBarPx = BAR_MIN_HEIGHT_DP.dp.toPx()
            val anim = progress.value
            val singleBarW = (cell * 0.66f).coerceAtMost(18.dp.toPx())
            val pairBarW = (cell * 0.30f).coerceIn(3.dp.toPx(), 11.dp.toPx())
            val pairGap = (cell * 0.08f).coerceAtLeast(2.dp.toPx())

            points.forEachIndexed { index, point ->
                val isSelected = selection == index
                val dimmed = (selection != null && !isSelected) || point.start >= observedUntil
                val cellLeft = index * cell
                if (isSelected) {
                    drawRoundRect(
                        color = FoldLedgerColors.ChartSelectionHalo,
                        topLeft = Offset(cellLeft + 1.dp.toPx(), 0f),
                        size = Size((cell - 2.dp.toPx()).coerceAtLeast(2f), chartBottom),
                        cornerRadius = CornerRadius(cornerPx, cornerPx)
                    )
                }
                fun drawSeriesBar(amount: Long, baseColor: androidx.compose.ui.graphics.Color, leftX: Float, width: Float) {
                    if (amount <= 0L) {
                        drawCircle(FoldLedgerColors.ChartZeroDot, radius = 1.5.dp.toPx(), center = Offset(leftX + width / 2f, chartBottom - 2.dp.toPx()))
                        return
                    }
                    val rawH = (chartHeight * amount.toBigDecimal().divide(maxAmount.coerceAtLeast(1L).toBigDecimal(), 7, java.math.RoundingMode.HALF_UP).toFloat()).coerceAtLeast(minBarPx) * anim
                    val color = if (dimmed) baseColor.copy(alpha = DIMMED_BAR_ALPHA) else baseColor
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(leftX, chartBottom - rawH),
                        size = Size(width, rawH),
                        cornerRadius = CornerRadius(cornerPx, cornerPx)
                    )
                    if (isSelected) {
                        drawCircle(color = baseColor, radius = 2.5.dp.toPx(), center = Offset(leftX + width / 2f, (chartBottom - rawH - 4.dp.toPx()).coerceAtLeast(3.dp.toPx())))
                    }
                }

                if (drawExpense && drawIncome) {
                    val groupW = pairBarW * 2f + pairGap
                    val startX = cellLeft + (cell - groupW) / 2f
                    drawSeriesBar(point.expense, RedesignTokens.AccentYellow, startX, pairBarW)
                    drawSeriesBar(point.income, RedesignTokens.IncomeGreen, startX + pairBarW + pairGap, pairBarW)
                } else if (drawExpense) {
                    drawSeriesBar(point.expense, RedesignTokens.AccentYellow, cellLeft + (cell - singleBarW) / 2f, singleBarW)
                } else if (drawIncome) {
                    drawSeriesBar(point.income, RedesignTokens.IncomeGreen, cellLeft + (cell - singleBarW) / 2f, singleBarW)
                }
            }
        }
        TrendAxisRow(points, yearly)
    }
}

@Composable
internal fun TrendSelectionBar(
    selected: ReportPoint?,
    yearly: Boolean,
    type: TransactionType,
    onPrevPoint: () -> Unit,
    onNextPoint: () -> Unit,
    onOpenDetail: () -> Unit
) {
    val summaryText = selected?.let {
        val end = it.end.minusDays(1)
        val dates = if (yearly) {
            "${it.start.year}年${it.start.monthValue}月"
        } else if (it.start == end) {
            shortMonthDay(it.start)
        } else {
            "${shortMonthDay(it.start)} – ${shortMonthDay(end)}"
        }
        "$dates · ${if (yearly) it.count else it.count(type)}笔"
    } ?: if (yearly) "选择月份" else "选择日期"

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StepperArrowButton(previewIcon(PreviewIconKey.CHEVRON_LEFT), "上一时段", onPrevPoint, widthDp = 48, heightDp = 48)
        Column(Modifier.weight(1f).heightIn(min = 48.dp)
            .clickable(enabled = selected != null, role = Role.Button,
                onClickLabel = if (yearly) "查看月报" else "查看账单", onClick = onOpenDetail),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (selected == null) summaryText else "$summaryText  ›", fontSize = 13.sp, color = RedesignTokens.InkPrimary)
            if (selected != null) Text(if (yearly) "支 ${currency(selected.expense)}   收 ${currency(selected.income)}"
                else (if (type == TransactionType.EXPENSE) "支出 ${currency(selected.expense)}" else "收入 ${currency(selected.income)}"),
                fontSize = 12.sp, color = RedesignTokens.InkSecondary)
        }
        StepperArrowButton(previewIcon(PreviewIconKey.CHEVRON_RIGHT), "下一时段", onNextPoint, widthDp = 48, heightDp = 48)
    }
}

@Composable
internal fun HourlyHistogram(
    hours: List<HabitGroup>,
    modifier: Modifier = Modifier
) {
    var selectedHour by rememberSaveable { mutableStateOf<Int?>(null) }
    val buckets = remember(hours) {
        (0 until HOURS_IN_DAY).map { h ->
            hours.firstOrNull { it.groupId == h + 10 }
        }
    }
    val maxEntries = remember(buckets) { buckets.maxOfOrNull { it?.entries ?: 0 }?.coerceAtLeast(1) ?: 1 }
    val peakHour = remember(buckets) {
        buckets.withIndex().maxByOrNull { it.value?.entries ?: 0 }?.takeIf { (it.value?.entries ?: 0) > 0 }?.index
    }
    val activeHour = selectedHour ?: peakHour
    val activeGroup = activeHour?.let { buckets.getOrNull(it) }
    val reduceMotion = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    val played = rememberSaveable(hours) { mutableStateOf(false) }
    val animProgress = remember { Animatable(if (reduceMotion || played.value) 1f else 0f) }
    LaunchedEffect(hours, reduceMotion) {
        if (reduceMotion || played.value) {
            animProgress.snapTo(1f)
        } else {
            played.value = true
            animProgress.snapTo(0.1f)
            animProgress.animateTo(1f, FoldLedgerMotion.settle(FoldLedgerMotion.CHART_MS * playback))
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val status = if (activeHour != null && activeGroup != null && activeGroup.entries > 0) {
            val prefix = if (selectedHour == null) "高峰 " else ""
            val hStr = String.format(Locale.ROOT, "%02d:00–%02d:00", activeHour, (activeHour + 1) % 24)
            "$prefix$hStr · ${activeGroup.entries}笔 · ${currency(activeGroup.amount)}"
        } else {
            "暂无精确时段记录"
        }
        Text(status, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = RedesignTokens.InkSecondary)

        val barCorner = FoldLedgerWorkspaceTokens.BarCornerRadius
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(FoldLedgerWorkspaceTokens.MiniChartHeight)
                .reserveHorizontalSwipe().pointerInput(buckets) {
                    detectTapGestures { hit ->
                        val h = (hit.x / size.width * HOURS_IN_DAY).toInt().coerceIn(0, HOURS_IN_DAY - 1)
                        selectedHour = if (selectedHour == h) null else h
                    }
                }
        ) {
            val chartBottom = size.height - 4.dp.toPx()
            drawLine(FoldLedgerColors.SubtleDivider, Offset(0f, chartBottom), Offset(size.width, chartBottom), strokeWidth = 1.dp.toPx())
            val slotW = size.width / HOURS_IN_DAY
            val barW = (slotW * 0.62f).coerceAtLeast(3.dp.toPx())
            val cornerPx = barCorner.toPx()
            val anim = animProgress.value
            buckets.forEachIndexed { h, group ->
                val count = group?.entries ?: 0
                val left = h * slotW + (slotW - barW) / 2f
                if (count <= 0) {
                    drawCircle(FoldLedgerColors.ChartZeroDot, radius = 1.2.dp.toPx(), center = Offset(left + barW / 2f, chartBottom - 2.dp.toPx()))
                } else {
                    val hPx = ((chartBottom - 4.dp.toPx()) * count.toFloat() / maxEntries).coerceAtLeast(BAR_MIN_HEIGHT_DP.dp.toPx()) * anim
                    val focused = activeHour == h
                    val color = if (focused) RedesignTokens.AccentYellow else RedesignTokens.AccentYellow.copy(alpha = 0.42f)
                    drawRoundRect(color, Offset(left, chartBottom - hPx), Size(barW, hPx), CornerRadius(cornerPx, cornerPx))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            HOUR_LABEL_TICKS.forEach { tick ->
                Text(tick, fontSize = 10.sp, color = RedesignTokens.InkMuted)
            }
        }
    }
}

@Composable
private fun CompactStepCapsule(onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(
        modifier = Modifier
            .height(30.dp)
            .clip(CircleShape)
            .background(FoldLedgerColors.SheetSurface)
            .border(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.InputBorder, CircleShape),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StepperArrowButton(previewIcon(PreviewIconKey.CHEVRON_LEFT), "上一时段", onPrevious, widthDp = 32, heightDp = 30)
        StepperDivider(heightDp = 14)
        StepperArrowButton(previewIcon(PreviewIconKey.CHEVRON_RIGHT), "下一时段", onNext, widthDp = 32, heightDp = 30)
    }
}

@Composable
private fun StepperArrowButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    widthDp: Int,
    heightDp: Int = 38
) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(width = widthDp.dp, height = heightDp.dp)
            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .clip(CircleShape)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = RedesignTokens.InkPrimary, modifier = Modifier.size(15.dp))
    }
}

@Composable
private fun StepperDivider(heightDp: Int = 18) {
    Box(Modifier.width(FoldLedgerWorkspaceTokens.DividerThickness).height(heightDp.dp).background(FoldLedgerColors.SubtleDivider))
}

@Composable
private fun TrendAxisRow(points: List<ReportPoint>, yearly: Boolean) {
    if (points.isEmpty()) return
    val fmt: (LocalDate) -> String = { d ->
        if (yearly) "${d.monthValue}月" else String.format(Locale.ROOT, "%d/%02d", d.monthValue, d.dayOfMonth)
    }
    val first = fmt(points.first().start)
    val last = fmt(points.last().end.minusDays(1))
    val mid = if (points.size >= 3) fmt(points[points.size / 2].start) else null
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(first, fontSize = 11.sp, color = RedesignTokens.InkMuted)
        if (mid != null && mid != first && mid != last) Text(mid, fontSize = 11.sp, color = RedesignTokens.InkMuted)
        Text(last, fontSize = 11.sp, color = RedesignTokens.InkMuted)
    }
}

internal fun shortMonthDay(date: LocalDate): String = "${date.monthValue}月${date.dayOfMonth}日"

private fun compactAxisAmount(minor: Long): String {
    if (minor < 1_000_000L) return com.foldledger.app.core.model.MoneyFormatter.formatDisplay(minor)
    val scale = if (minor >= 10_000_000_000L) 10 else 6
    val unit = if (scale == 10) "亿" else "万"
    val value = minor.toBigDecimal().movePointLeft(scale)
        .setScale(2, java.math.RoundingMode.CEILING).stripTrailingZeros()
    return "¥${value.toPlainString()}$unit"
}
