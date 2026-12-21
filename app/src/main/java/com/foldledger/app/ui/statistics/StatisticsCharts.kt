package com.foldledger.app.ui.statistics

import com.foldledger.app.ui.components.reserveHorizontalSwipe
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.foldledger.app.ui.components.FoldLedgerCardLevel
import com.foldledger.app.ui.components.foldLedgerCard
import com.foldledger.app.ui.components.foldLedgerActionSurface
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.model.DailyTrendPoint
import com.foldledger.app.core.model.MonthlyTrendPoint
import com.foldledger.app.core.model.PrimaryCategoryRankItem
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewSampleData
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import kotlin.math.max
import kotlin.math.roundToInt

internal val StatsChartPalette get() = RedesignTokens.StatsChartColors

@Composable
internal fun CategoryDonutShareCard(
    rankings: List<PrimaryCategoryRankItem>,
    totalMinor: Long,
    focusType: TransactionType,
    selectedPrimaryId: Long?,
    onSelectPrimary: (Long) -> Unit,
    modifier: Modifier = Modifier,
    stackLegend: Boolean = false
) {
    val fonts = LocalPreviewFontSet.current
    val typeLabel = if (focusType == TransactionType.EXPENSE) "支出" else "收入"
    val slices = rankings.take(6)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .foldLedgerCard()
            .padding(RedesignSpacing.CardPadding)
            .testTag("stats_donut_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${typeLabel}分类占比",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = RedesignTokens.InkSecondary
                )
            )
            Text(
                text = "共 ¥${PreviewSampleData.formatAmount(totalMinor)}",
                style = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    color = RedesignTokens.InkMuted,
                    fontFeatureSettings = "tnum"
                )
            )
        }

        if (slices.isEmpty() || totalMinor <= 0L) {
            StatsEmptyBlock(message = "当前周期暂无${typeLabel}记录")
            return@Column
        }

        val reduceMotion = LocalReduceMotion.current
        val donutProgress = remember { Animatable(1f) }
        var hasAnimatedDonutInit by remember { mutableStateOf(false) }
        LaunchedEffect(focusType, totalMinor, slices.size, reduceMotion) {
            if (reduceMotion) {
                donutProgress.snapTo(1f)
            } else if (!hasAnimatedDonutInit) {
                hasAnimatedDonutInit = true
                donutProgress.snapTo(1f)
            } else {
                donutProgress.snapTo(0.18f)
                donutProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(FoldLedgerMotion.CHART_MS, easing = FoldLedgerMotion.StandardEasing)
                )
            }
        }

        val plot: @Composable () -> Unit = {
            Box(
                modifier = Modifier.size(116.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(112.dp)) {
                    val strokePx = 15.dp.toPx()
                    val diameter = size.minDimension - strokePx
                    val topLeft = Offset(strokePx / 2f, strokePx / 2f)
                    val arcSize = Size(diameter, diameter)
                    var startAngle = -90f
                    val progress = donutProgress.value
                    slices.forEachIndexed { idx, item ->
                        val sweep = (item.ratio * 360f * progress).coerceAtLeast(3f * progress)
                        val isSelected = item.primaryCategoryId == selectedPrimaryId
                        val color = StatsChartPalette[idx % StatsChartPalette.size]
                        drawArc(
                            color = if (selectedPrimaryId == null || isSelected) color else color.copy(alpha = 0.45f),
                            startAngle = startAngle,
                            sweepAngle = (sweep - 2.2f).coerceAtLeast(1.5f),
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = if (isSelected) strokePx * 1.12f else strokePx, cap = StrokeCap.Butt)
                        )
                        startAngle += sweep
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val activeSlice = slices.firstOrNull { it.primaryCategoryId == selectedPrimaryId } ?: slices.first()
                    Text(
                        text = activeSlice.name,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            color = RedesignTokens.InkPrimary
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${(activeSlice.ratio * 100f).roundToInt()}%",
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = RedesignTokens.InkPrimary,
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
            }

        }

        val legend: @Composable (Modifier) -> Unit = { legendModifier ->
            Column(
                modifier = legendModifier,
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                slices.take(5).forEachIndexed { idx, item ->
                    val selected = item.primaryCategoryId == selectedPrimaryId
                    val color = StatsChartPalette[idx % StatsChartPalette.size]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) RedesignTokens.AccentYellowSoft else Color.Transparent)
                            .clickable { onSelectPrimary(item.primaryCategoryId) }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(color)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = item.name,
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 12.sp,
                                color = RedesignTokens.InkPrimary
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = String.format(java.util.Locale.ROOT, "%.1f%%", item.ratio * 100f),
                            style = TextStyle(
                                fontFamily = fonts.numeric,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.5.sp,
                                color = RedesignTokens.InkMuted,
                                fontFeatureSettings = "tnum"
                            )
                        )
                    }
                }
            }
        }
        if (stackLegend) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { plot() }
            legend(Modifier.fillMaxWidth())
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                plot()
                legend(Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun YearlyBarChartCard(
    year: Int,
    points: List<MonthlyTrendPoint>,
    focusType: TransactionType,
    selectedMonth: Int?,
    onSelectMonth: (Int) -> Unit,
    onDrillIntoMonth: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compactLabels: Boolean = false
) {
    val fonts = LocalPreviewFontSet.current
    val rawMaxMinor = points.maxOfOrNull { max(it.expenseMinor, it.incomeMinor) }?.coerceAtLeast(1L) ?: 1L
    val yAxisScale = computeFriendlyYAxisScale(rawMaxMinor)
    val axisMaxMinor = yAxisScale.axisMaxMinor
    val activePoint = selectedMonth?.let { m -> points.firstOrNull { it.monthValue == m } }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .foldLedgerCard()
            .padding(RedesignSpacing.CardPadding)
            .testTag("stats_yearly_bar_chart"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${year}年 12 个月收支",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = RedesignTokens.InkSecondary
                )
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                LegendDot(color = Color(0xFF2E3747), label = "支出")
                LegendDot(color = RedesignTokens.IncomeGreen, label = "收入")
            }
        }

        if (points.all { it.expenseMinor == 0L && it.incomeMinor == 0L }) {
            StatsEmptyBlock(message = "${year}年暂无收支数据")
            return@Column
        }

        val reduceMotion = LocalReduceMotion.current
        val barScale = remember { Animatable(1f) }
        var hasAnimatedBarsInit by remember { mutableStateOf(false) }
        LaunchedEffect(year, focusType, points.hashCode(), reduceMotion) {
            if (reduceMotion) {
                barScale.snapTo(1f)
            } else if (!hasAnimatedBarsInit) {
                hasAnimatedBarsInit = true
                barScale.snapTo(1f)
            } else {
                barScale.snapTo(0.22f)
                barScale.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(FoldLedgerMotion.CHART_MS, easing = FoldLedgerMotion.StandardEasing)
                )
            }
        }

        val yAxisWidth = 40.dp
        val yAxisGap = 6.dp
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp),
            horizontalArrangement = Arrangement.spacedBy(yAxisGap)
        ) {
            Column(
                modifier = Modifier
                    .width(yAxisWidth)
                    .fillMaxHeight()
                    .padding(top = 4.dp, bottom = 2.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                listOf(yAxisScale.topLabel, yAxisScale.midLabel, "0").forEach { tick ->
                    Text(
                        text = tick,
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.Medium,
                            fontSize = 9.5.sp,
                            color = RedesignTokens.InkMuted,
                            fontFeatureSettings = "tnum",
                            textAlign = TextAlign.End
                        ),
                        maxLines = 1
                    )
                }
            }

            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .reserveHorizontalSwipe().pointerInput(points) {
                        detectTapGestures { offset ->
                            val colW = size.width / 12f
                            val idx = (offset.x / colW).toInt().coerceIn(0, 11)
                            onSelectMonth(idx + 1)
                        }
                    }
            ) {
                val colW = size.width / 12f
                val chartTop = 10.dp.toPx()
                val chartBottom = size.height - 6.dp.toPx()
                val chartH = (chartBottom - chartTop).coerceAtLeast(16f)

                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                drawLine(
                    color = RedesignTokens.SubtleDivider,
                    start = Offset(0f, chartTop),
                    end = Offset(size.width, chartTop),
                    strokeWidth = 1f,
                    pathEffect = dashEffect
                )
                drawLine(
                    color = RedesignTokens.SubtleDivider,
                    start = Offset(0f, chartTop + chartH * 0.5f),
                    end = Offset(size.width, chartTop + chartH * 0.5f),
                    strokeWidth = 1f,
                    pathEffect = dashEffect
                )
                drawLine(
                    color = RedesignTokens.SubtleDivider,
                    start = Offset(0f, chartBottom),
                    end = Offset(size.width, chartBottom),
                    strokeWidth = 1f
                )

                val progress = barScale.value
                points.forEachIndexed { idx, pt ->
                    val centerX = colW * (idx + 0.5f)
                    val barW = (colW * 0.28f).coerceIn(4.dp.toPx(), 10.dp.toPx())
                    val isSelected = selectedMonth == pt.monthValue

                    if (isSelected) {
                        drawRoundRect(
                            color = RedesignTokens.AccentYellowSoft,
                            topLeft = Offset(colW * idx + 2.dp.toPx(), 0f),
                            size = Size((colW - 4.dp.toPx()).coerceAtLeast(8f), size.height),
                            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                        )
                    }

                    val expH = ((pt.expenseMinor.toFloat() / axisMaxMinor.toFloat()) * chartH * progress)
                        .let { if (pt.expenseMinor > 0L) it.coerceAtLeast(4.dp.toPx()) else 0f }
                    val incH = ((pt.incomeMinor.toFloat() / axisMaxMinor.toFloat()) * chartH * progress)
                        .let { if (pt.incomeMinor > 0L) it.coerceAtLeast(4.dp.toPx()) else 0f }

                    val expAlpha = if (focusType == TransactionType.EXPENSE || selectedMonth == pt.monthValue) 1f else 0.45f
                    val incAlpha = if (focusType == TransactionType.INCOME || selectedMonth == pt.monthValue) 1f else 0.45f

                    if (expH > 0f) {
                        drawRoundRect(
                            color = Color(0xFF2E3747).copy(alpha = expAlpha),
                            topLeft = Offset(centerX - barW - 1.5.dp.toPx(), chartBottom - expH),
                            size = Size(barW, expH),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        )
                    }
                    if (incH > 0f) {
                        drawRoundRect(
                            color = RedesignTokens.IncomeGreen.copy(alpha = incAlpha),
                            topLeft = Offset(centerX + 1.5.dp.toPx(), chartBottom - incH),
                            size = Size(barW, incH),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(yAxisGap)
        ) {
            Spacer(modifier = Modifier.width(yAxisWidth))
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                (1..12).forEach { m ->
                    val active = selectedMonth == m
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onSelectMonth(m) }
                            .padding(vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (compactLabels) m.toString() else "${m}月",
                            style = TextStyle(
                                fontFamily = fonts.numeric,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 10.sp,
                                color = if (active) RedesignTokens.InkPrimary else RedesignTokens.InkMuted,
                                fontFeatureSettings = "tnum"
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (activePoint != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(RedesignTokens.SoftRecessedBg)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${year}年${activePoint.monthValue}月 · 支出 ¥${PreviewSampleData.formatAmount(activePoint.expenseMinor)} · 收入 ¥${PreviewSampleData.formatAmount(activePoint.incomeMinor)}",
                    style = TextStyle(
                        fontFamily = fonts.numeric,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = RedesignTokens.InkPrimary,
                        fontFeatureSettings = "tnum"
                    ),
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .foldLedgerActionSurface(
                            onClick = { onDrillIntoMonth(activePoint.monthValue) },
                            shape = RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "查看该月",
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            color = RedesignTokens.OnAccentYellow
                        )
                    )
                }
            }
        }
    }
}

@Composable
internal fun DailyTrendLineChartCard(
    title: String,
    points: List<DailyTrendPoint>,
    focusType: TransactionType,
    selectedDay: Int?,
    onSelectDay: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val values = points.map { if (focusType == TransactionType.EXPENSE) it.expenseMinor else it.incomeMinor }
    val labels = points.map { it.dayOfMonth.toString() }
    val selectedIndex = selectedDay?.let { d -> points.indexOfFirst { it.dayOfMonth == d }.takeIf { it >= 0 } }
    val selectedDetail = selectedIndex?.let { idx ->
        val pt = points[idx]
        val v = values[idx]
        "${pt.date.monthValue}月${pt.dayOfMonth}日 · ¥${PreviewSampleData.formatAmount(v)} (${pt.txCount}笔)"
    }
    TrendAreaLineChartCard(
        title = title,
        values = values,
        xAxisLabels = labels,
        focusType = focusType,
        selectedIndex = selectedIndex,
        selectedDetailText = selectedDetail,
        onSelectIndex = { idx -> points.getOrNull(idx)?.let { onSelectDay(it.dayOfMonth) } },
        modifier = modifier.testTag("stats_daily_trend_chart")
    )
}

@Composable
internal fun MonthlyTrendLineChartCard(
    title: String,
    points: List<MonthlyTrendPoint>,
    focusType: TransactionType,
    selectedMonth: Int?,
    onSelectMonth: (Int) -> Unit,
    modifier: Modifier = Modifier,
    cardLevel: FoldLedgerCardLevel = FoldLedgerCardLevel.Main
) {
    val values = points.map { if (focusType == TransactionType.EXPENSE) it.expenseMinor else it.incomeMinor }
    val labels = points.map { "${it.monthValue}月" }
    val selectedIndex = selectedMonth?.let { m -> points.indexOfFirst { it.monthValue == m }.takeIf { it >= 0 } }
    val selectedDetail = selectedIndex?.let { idx ->
        val pt = points[idx]
        val v = values[idx]
        "${pt.yearMonth.year}年${pt.monthValue}月 · ¥${PreviewSampleData.formatAmount(v)} (${pt.txCount}笔)"
    }
    TrendAreaLineChartCard(
        title = title,
        values = values,
        xAxisLabels = labels,
        focusType = focusType,
        selectedIndex = selectedIndex,
        selectedDetailText = selectedDetail,
        onSelectIndex = { idx -> points.getOrNull(idx)?.let { onSelectMonth(it.monthValue) } },
        modifier = modifier.testTag("stats_monthly_trend_chart"),
        cardLevel = cardLevel
    )
}

@Composable
private fun TrendAreaLineChartCard(
    title: String,
    values: List<Long>,
    xAxisLabels: List<String>,
    focusType: TransactionType,
    selectedIndex: Int?,
    selectedDetailText: String?,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
    cardLevel: FoldLedgerCardLevel = FoldLedgerCardLevel.Main
) {
    val fonts = LocalPreviewFontSet.current
    val maxVal = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val lineColor = if (focusType == TransactionType.EXPENSE) Color(0xFF1F2633) else RedesignTokens.IncomeGreen
    val dotAccent = if (focusType == TransactionType.EXPENSE) RedesignTokens.AccentYellow else RedesignTokens.IncomeGreen

    Column(
        modifier = modifier
            .fillMaxWidth()
            .foldLedgerCard(cardLevel)
            .padding(RedesignSpacing.CardPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = RedesignTokens.InkSecondary
                )
            )
            Text(
                text = "峰值 ¥${PreviewSampleData.formatAmount(values.maxOrNull() ?: 0L)}",
                style = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    color = RedesignTokens.InkMuted,
                    fontFeatureSettings = "tnum"
                )
            )
        }

        if (values.isEmpty() || values.all { it == 0L }) {
            StatsEmptyBlock(message = "当前周期暂无趋势数据")
            return@Column
        }

        val reduceMotion = LocalReduceMotion.current
        val trendProgress = remember { Animatable(1f) }
        var hasAnimatedTrendInit by remember { mutableStateOf(false) }
        LaunchedEffect(focusType, values.hashCode(), reduceMotion) {
            if (reduceMotion) {
                trendProgress.snapTo(1f)
            } else if (!hasAnimatedTrendInit) {
                hasAnimatedTrendInit = true
                trendProgress.snapTo(1f)
            } else {
                trendProgress.snapTo(0.12f)
                trendProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(FoldLedgerMotion.CHART_MS, easing = FoldLedgerMotion.StandardEasing)
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(142.dp)
                .reserveHorizontalSwipe().pointerInput(values) {
                    detectTapGestures { offset ->
                        if (values.size <= 1) {
                            onSelectIndex(0)
                            return@detectTapGestures
                        }
                        val pad = 8.dp.toPx()
                        val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
                        val ratio = ((offset.x - pad) / usableW).coerceIn(0f, 1f)
                        val idx = (ratio * (values.size - 1)).roundToInt().coerceIn(0, values.lastIndex)
                        onSelectIndex(idx)
                    }
                }
        ) {
            val padX = 8.dp.toPx()
            val padTop = 12.dp.toPx()
            val padBottom = 10.dp.toPx()
            val chartW = (size.width - padX * 2f).coerceAtLeast(1f)
            val chartH = (size.height - padTop - padBottom).coerceAtLeast(16f)

            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            drawLine(
                color = RedesignTokens.SubtleDivider,
                start = Offset(padX, padTop + chartH * 0.5f),
                end = Offset(size.width - padX, padTop + chartH * 0.5f),
                strokeWidth = 1f,
                pathEffect = dash
            )

            val coords = values.mapIndexed { idx, v ->
                val x = if (values.size == 1) padX + chartW * 0.5f else padX + (idx.toFloat() / (values.size - 1)) * chartW
                val y = padTop + chartH - (v.toFloat() / maxVal.toFloat()) * chartH
                Offset(x, y)
            }

            val linePath = Path().apply {
                coords.forEachIndexed { idx, pt ->
                    if (idx == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                }
            }
            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(coords.last().x, padTop + chartH)
                lineTo(coords.first().x, padTop + chartH)
                close()
            }

            clipRect(right = size.width * trendProgress.value) {
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(lineColor.copy(alpha = 0.16f), Color.Transparent),
                        startY = padTop,
                        endY = padTop + chartH
                    )
                )
                drawPath(
                    path = linePath,
                    color = lineColor,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            if (selectedIndex != null && selectedIndex in coords.indices) {
                val active = coords[selectedIndex]
                drawLine(
                    color = dotAccent,
                    start = Offset(active.x, padTop),
                    end = Offset(active.x, padTop + chartH),
                    strokeWidth = 1.4.dp.toPx()
                )
                drawCircle(color = Color.White, radius = 5.dp.toPx(), center = active)
                drawCircle(color = dotAccent, radius = 3.5.dp.toPx(), center = active)
            }
        }

        if (xAxisLabels.isNotEmpty()) {
            val step = max(1, (xAxisLabels.size / 6))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                xAxisLabels.forEachIndexed { idx, lbl ->
                    if (idx == 0 || idx == xAxisLabels.lastIndex || idx % step == 0) {
                        Text(
                            text = lbl,
                            style = TextStyle(
                                fontFamily = fonts.numeric,
                                fontSize = 10.sp,
                                color = RedesignTokens.InkMuted,
                                fontFeatureSettings = "tnum"
                            )
                        )
                    }
                }
            }
        }

        if (!selectedDetailText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(RedesignTokens.SoftRecessedBg)
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                Text(
                    text = selectedDetailText,
                    style = TextStyle(
                        fontFamily = fonts.numeric,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = RedesignTokens.InkPrimary,
                        fontFeatureSettings = "tnum"
                    )
                )
            }
        }
    }
}

@Composable
internal fun StatsEmptyBlock(message: String) {
    val fonts = LocalPreviewFontSet.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(RedesignTokens.SoftRecessedBg)
            .padding(vertical = 22.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = TextStyle(
                fontFamily = fonts.sans,
                fontSize = 12.5.sp,
                color = RedesignTokens.InkMuted
            )
        )
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    val fonts = LocalPreviewFontSet.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = TextStyle(
                fontFamily = fonts.sans,
                fontSize = 11.sp,
                color = RedesignTokens.InkMuted
            )
        )
    }
}

internal data class ChartYAxisScale(
    val axisMaxMinor: Long,
    val topLabel: String,
    val midLabel: String
)

internal fun computeFriendlyYAxisScale(rawMaxMinor: Long): ChartYAxisScale {
    val maxYuan = (rawMaxMinor / 100.0).coerceAtLeast(10.0)
    val stepCandidates = listOf(
        10L, 20L, 50L, 100L, 200L, 500L, 1_000L, 2_000L, 3_000L, 4_000L,
        5_000L, 6_000L, 8_000L, 10_000L, 15_000L, 20_000L, 25_000L, 30_000L,
        40_000L, 50_000L, 60_000L, 80_000L, 100_000L, 150_000L, 200_000L, 500_000L
    )
    val chosenTopYuan = stepCandidates.firstOrNull { it.toDouble() >= maxYuan }
        ?: ((((maxYuan / 50_000.0).toLong() + 1L) * 50_000L))
    val axisMaxMinor = chosenTopYuan * 100L
    return ChartYAxisScale(
        axisMaxMinor = axisMaxMinor,
        topLabel = formatAxisYuan(chosenTopYuan),
        midLabel = formatAxisYuan(chosenTopYuan / 2L)
    )
}

private fun formatAxisYuan(yuan: Long): String {
    if (yuan <= 0L) return "0"
    if (yuan >= 10_000L) {
        val wan = yuan / 10_000.0
        val txt = String.format(java.util.Locale.ROOT, "%.1f", wan).removeSuffix(".0")
        return "${txt}万"
    }
    return yuan.toString()
}
