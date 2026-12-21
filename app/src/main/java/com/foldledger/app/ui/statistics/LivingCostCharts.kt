package com.foldledger.app.ui.statistics

import com.foldledger.app.ui.components.reserveHorizontalSwipe
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.cost.CostStructureBucket
import com.foldledger.app.core.data.cost.LivingCostEngine
import com.foldledger.app.core.data.cost.LivingCostReport
import com.foldledger.app.core.data.cost.LivingCostTrendPoint
import com.foldledger.app.core.designsystem.BillioFeatureTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.LocalMotionPlayback
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

internal data class StructureBucketUi(
    val bucket: CostStructureBucket,
    val minor: Long,
    val color: Color,
    val share: Float
)

internal fun buildStructureBuckets(report: LivingCostReport): List<StructureBucketUi> {
    val total = report.totalDailyMinor.coerceAtLeast(1L).toFloat()
    return listOf(
        StructureBucketUi(CostStructureBucket.FIXED, report.fixedDailyMinor, FoldLedgerColors.CostFixedInk, report.fixedDailyMinor / total),
        StructureBucketUi(CostStructureBucket.ESSENTIAL, report.essentialVarDaily, FoldLedgerColors.CostEssentialYellow, report.essentialVarDaily / total),
        StructureBucketUi(CostStructureBucket.DISCRETIONARY, report.discretionaryVarDaily, FoldLedgerColors.CostDiscretionaryBlue, report.discretionaryVarDaily / total),
        StructureBucketUi(CostStructureBucket.UNCLASSIFIED, report.unclassifiedVarDaily, FoldLedgerColors.CostUnclassifiedGray, report.unclassifiedVarDaily / total)
    )
}

@Composable
internal fun LivingCostStructureSection(
    report: LivingCostReport,
    selectedBucket: CostStructureBucket?,
    onToggleBucket: (CostStructureBucket) -> Unit,
    stacked: Boolean,
    ringSize: Dp = 128.dp
) {
    val isDark = FoldLedgerColors.isDark
    val accent = com.foldledger.app.core.designsystem.FoldLedgerActionTokens.accent.value
    val buckets = remember(report, isDark, accent) { buildStructureBuckets(report) }
    val stackedContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LivingCostDonutChart(
                report = report,
                buckets = buckets,
                selectedBucket = selectedBucket,
                onToggleBucket = onToggleBucket,
                ringSize = ringSize
            )
            LivingCostStructureLegend(
                report = report,
                buckets = buckets,
                selectedBucket = selectedBucket,
                onToggleBucket = onToggleBucket,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
    if (stacked) {
        stackedContent()
    } else {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 310.dp) {
                stackedContent()
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LivingCostDonutChart(
                        report = report,
                        buckets = buckets,
                        selectedBucket = selectedBucket,
                        onToggleBucket = onToggleBucket,
                        ringSize = ringSize
                    )
                    LivingCostStructureLegend(
                        report = report,
                        buckets = buckets,
                        selectedBucket = selectedBucket,
                        onToggleBucket = onToggleBucket,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

private data class DonutSliceGeom(
    val bucket: CostStructureBucket,
    val color: Color,
    val startDeg: Float,
    val sweepDeg: Float
)

@Composable
private fun LivingCostDonutChart(
    report: LivingCostReport,
    buckets: List<StructureBucketUi>,
    selectedBucket: CostStructureBucket?,
    onToggleBucket: (CostStructureBucket) -> Unit,
    ringSize: Dp
) {
    val positive = remember(buckets) { buckets.filter { it.minor > 0L } }
    val sumPositive = remember(positive) { positive.sumOf { it.minor }.coerceAtLeast(1L) }
    val onToggle by rememberUpdatedState(onToggleBucket)
    val currentSelected by rememberUpdatedState(selectedBucket)
    val reduceMotion = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    val sweepAnim = remember { Animatable(if (reduceMotion) 1f else 0f) }

    LaunchedEffect(report.startDate, report.endDate, positive.size, reduceMotion) {
        if (reduceMotion) {
            sweepAnim.snapTo(1f)
        } else {
            sweepAnim.snapTo(0.12f)
            sweepAnim.animateTo(1f, FoldLedgerMotion.settle(FoldLedgerMotion.CHART_MS * playback))
        }
    }

    val slices = remember(positive, sumPositive) {
        var accDeg = 0f
        positive.map { item ->
            val rawSweep = (item.minor.toFloat() / sumPositive.toFloat()) * 360f
            val s = DonutSliceGeom(item.bucket, item.color, accDeg, rawSweep)
            accDeg += rawSweep
            s
        }
    }

    val activeItem = buckets.firstOrNull { it.bucket == selectedBucket }
    val centerTitle = activeItem?.bucket?.label ?: "日均成本"
    val centerPct = if (activeItem != null) {
        LivingCostEngine.percentTenths(activeItem.minor, report.totalDailyMinor)
    } else 0
    val centerAmount = if (activeItem != null) {
        MoneyFormatter.formatDisplay(activeItem.minor)
    } else {
        MoneyFormatter.formatDisplay(report.totalDailyMinor)
    }
    val centerSub = if (activeItem != null) {
        "占 ${centerPct / 10}.${centerPct % 10}%"
    } else null

    val strokeBasePx = with(LocalDensity.current) { 13.dp.toPx() }
    val strokeSelectedPx = with(LocalDensity.current) { 16.dp.toPx() }

    Box(
        modifier = Modifier
            .size(ringSize)
            .testTag("living_cost_donut"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .reserveHorizontalSwipe().pointerInput(slices) {
                    detectTapGestures { offset ->
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val r = minOf(cx, cy)
                        val dx = offset.x - cx
                        val dy = offset.y - cy
                        val dist = hypot(dx, dy)
                        if (dist < r - strokeSelectedPx * 1.8f) {
                            currentSelected?.let { onToggle(it) }
                            return@detectTapGestures
                        }
                        if (dist > r + 8f) return@detectTapGestures
                        var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                        if (angle < 0f) angle += 360f
                        val hit = slices.firstOrNull { angle >= it.startDeg && angle <= it.startDeg + it.sweepDeg }
                        if (hit != null) onToggle(hit.bucket)
                    }
                }
        ) {
            val inset = strokeSelectedPx / 2f + 2f
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = FoldLedgerColors.SoftRecessedBg,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeBasePx)
            )
            val circumference = 2f * PI.toFloat() * (arcSize.width / 2f)
            val gapDeg = if (slices.size > 1 && circumference > 0f) {
                ((strokeBasePx + 4f) / circumference) * 360f
            } else 0f

            for (slice in slices) {
                val isSelected = selectedBucket == slice.bucket
                val isDim = selectedBucket != null && !isSelected
                val drawSweep = if (slice.sweepDeg > gapDeg + 2f) {
                    (slice.sweepDeg - gapDeg) * sweepAnim.value
                } else {
                    (slice.sweepDeg * 0.55f).coerceAtLeast(1.5f) * sweepAnim.value
                }
                val startOffset = if (slices.size > 1) slice.startDeg + gapDeg / 2f else slice.startDeg
                drawArc(
                    color = slice.color.copy(alpha = if (isDim) 0.35f else 1f),
                    startAngle = -90f + startOffset,
                    sweepAngle = drawSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(
                        width = if (isSelected) strokeSelectedPx else strokeBasePx,
                        cap = StrokeCap.Round
                    )
                )
            }
        }
        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = centerTitle,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = FoldLedgerColors.WarmMutedInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = centerAmount,
                style = androidx.compose.ui.text.TextStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = FoldLedgerColors.WarmInk,
                    fontFeatureSettings = "tnum"
                ),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (centerSub != null) {
                Text(
                    text = centerSub,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = FoldLedgerColors.WarmSecondaryInk,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun LivingCostStructureLegend(
    report: LivingCostReport,
    buckets: List<StructureBucketUi>,
    selectedBucket: CostStructureBucket?,
    onToggleBucket: (CostStructureBucket) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        buckets.forEach { item ->
            val isSelected = selectedBucket == item.bucket
            val isDim = selectedBucket != null && !isSelected
            val pctTenths = LivingCostEngine.percentTenths(item.minor, report.totalDailyMinor)
            val pctStr = when {
                item.minor <= 0L -> "0%"
                pctTenths % 10 == 0 -> "${pctTenths / 10}%"
                else -> "${pctTenths / 10}.${pctTenths % 10}%"
            }
            val source = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("legend_${item.bucket.name}")
                    .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
                    .clip(FoldLedgerWorkspaceTokens.ControlShape)
                    .background(if (isSelected) FoldLedgerColors.WarmSoftSurface else Color.Transparent)
                    .foldInteractionLayer(source)
                    .clickable(source, indication = null, role = Role.Button) { onToggleBucket(item.bucket) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(item.color.copy(alpha = if (isDim) 0.4f else 1f))
                )
                Text(
                    text = item.bucket.label,
                    modifier = Modifier.weight(1f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = FoldLedgerColors.WarmInk.copy(alpha = if (isDim) 0.45f else 1f),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = MoneyFormatter.formatDisplay(item.minor),
                    style = androidx.compose.ui.text.TextStyle(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = FoldLedgerColors.WarmInk.copy(alpha = if (isDim) 0.45f else 1f),
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1
                )
                Text(
                    text = pctStr,
                    style = androidx.compose.ui.text.TextStyle(
                        fontSize = 11.5.sp,
                        color = FoldLedgerColors.WarmMutedInk.copy(alpha = if (isDim) 0.45f else 1f),
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
internal fun LivingCostTrendCanvas(
    points: List<LivingCostTrendPoint>,
    baselineDailyMinor: Long,
    selectedIdx: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (points.isEmpty()) {
        Text("当前周期暂无趋势数据", fontSize = 12.5.sp, color = RedesignTokens.InkSecondary)
        return
    }
    val safeIdx = selectedIdx.coerceIn(points.indices)
    val activePoint = points[safeIdx]
    val maxVal = remember(points, baselineDailyMinor) {
        maxOf(
            (baselineDailyMinor * 1.35).toLong(),
            points.maxOfOrNull { it.dailyCostMinor } ?: 0L,
            100L
        )
    }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f) }
    val onPick by rememberUpdatedState(onSelect)
    val reduceMotion = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    val reveal = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(points.size, baselineDailyMinor, reduceMotion) {
        if (reduceMotion) {
            reveal.snapTo(1f)
        } else {
            reveal.snapTo(0.08f)
            reveal.animateTo(1f, FoldLedgerMotion.settle(FoldLedgerMotion.CHART_MS * playback))
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val subtitle = if (activePoint.hasShock) "${activePoint.label} · 含大额支出" else activePoint.label
            Text(
                text = subtitle,
                style = androidx.compose.ui.text.TextStyle(
                    fontSize = 12.sp,
                    color = FoldLedgerColors.WarmMutedInk,
                    fontFeatureSettings = "tnum"
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${MoneyFormatter.formatDisplay(activePoint.dailyCostMinor)}/天",
                style = androidx.compose.ui.text.TextStyle(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = FoldLedgerColors.WarmInk,
                    fontFeatureSettings = "tnum"
                )
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .semantics { contentDescription = "生活成本趋势折线图" }
                .reserveHorizontalSwipe().pointerInput(points) {
                    detectTapGestures { offset ->
                        val padX = 16.dp.toPx()
                        val plotW = (size.width - padX * 2f).coerceAtLeast(1f)
                        val nearest = if (points.size == 1) 0 else {
                            (((offset.x - padX) / plotW) * (points.size - 1)).let { Math.round(it) }.coerceIn(points.indices)
                        }
                        onPick(nearest)
                    }
                }
        ) {
            val padX = 16.dp.toPx()
            val padTop = 10.dp.toPx()
            val padBot = 10.dp.toPx()
            val plotW = (size.width - padX * 2f).coerceAtLeast(1f)
            val plotH = (size.height - padTop - padBot).coerceAtLeast(1f)

            val coords = points.mapIndexed { i, pt ->
                val x = if (points.size == 1) size.width / 2f else padX + (i.toFloat() / (points.size - 1).toFloat()) * plotW
                val rawH = (pt.dailyCostMinor.toFloat() / maxVal.toFloat()) * plotH
                val y = padTop + plotH - rawH * reveal.value
                Offset(x, y)
            }
            val baseY = padTop + plotH - (baselineDailyMinor.toFloat() / maxVal.toFloat()) * plotH

            drawLine(
                color = FoldLedgerColors.CostUnclassifiedGray,
                start = Offset(padX, baseY),
                end = Offset(size.width - padX, baseY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dashEffect
            )

            if (coords.size >= 2) {
                val fillPath = Path().apply {
                    moveTo(coords.first().x, padTop + plotH)
                    coords.forEach { lineTo(it.x, it.y) }
                    lineTo(coords.last().x, padTop + plotH)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            BillioFeatureTokens.Historical.copy(alpha = 0.16f),
                            BillioFeatureTokens.Historical.copy(alpha = 0.01f)
                        ),
                        startY = padTop,
                        endY = padTop + plotH
                    )
                )
                val linePath = Path().apply {
                    moveTo(coords.first().x, coords.first().y)
                    coords.drop(1).forEach { lineTo(it.x, it.y) }
                }
                drawPath(
                    path = linePath,
                    color = BillioFeatureTokens.Historical,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            coords.forEachIndexed { idx, pt ->
                val isSel = idx == safeIdx
                if (points[idx].hasShock) {
                    drawCircle(
                        color = BillioFeatureTokens.Historical.copy(alpha = 0.14f),
                        radius = 7.dp.toPx(),
                        center = pt
                    )
                }
                drawCircle(
                    color = if (isSel) BillioFeatureTokens.Historical else FoldLedgerColors.SheetSurface,
                    radius = if (isSel) 4.6.dp.toPx() else 3.2.dp.toPx(),
                    center = pt
                )
                drawCircle(
                    color = if (isSel) FoldLedgerColors.SheetSurface else BillioFeatureTokens.Historical,
                    radius = if (isSel) 4.6.dp.toPx() else 3.2.dp.toPx(),
                    center = pt,
                    style = Stroke(width = if (isSel) 2.dp.toPx() else 1.6.dp.toPx())
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = if (points.size == 1) Arrangement.Center else Arrangement.SpaceBetween
        ) {
            points.forEachIndexed { idx, pt ->
                val isSel = idx == safeIdx
                Text(
                    text = pt.shortLabel,
                    fontSize = 10.sp,
                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSel) RedesignTokens.InkPrimary else RedesignTokens.InkMuted
                )
            }
        }
    }
}
