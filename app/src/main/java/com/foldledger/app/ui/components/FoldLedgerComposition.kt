package com.foldledger.app.ui.components

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.designsystem.LocalFoldLedgerAppearance
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.PrimaryCategoryRankItem
import com.foldledger.app.ui.designpreview.SplitAmountText
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.atan2
import kotlin.math.hypot

internal enum class CompositionLayout { InSequence, Complementary }

internal data class CompositionSlice(
    val categoryId: Long?,
    val amountMinor: Long,
    val start: Float,
    val sweep: Float
)

internal const val VisibleCategories = 5

internal fun compositionSlices(
    totalMinor: Long,
    rankings: List<PrimaryCategoryRankItem>
): List<CompositionSlice> {
    if (totalMinor <= 0) return emptyList()
    val positive = rankings.filter { it.amountMinor > 0 }
    val visible = positive.take(VisibleCategories)
    val entries = visible.map { it.primaryCategoryId as Long? to it.amountMinor }
    val tail = positive.drop(VisibleCategories).sumOf { it.amountMinor }
    val groups = if (tail > 0) entries + (null to tail) else entries
    var cumulative = 0L
    var angle = 0f
    return groups.map { (id, minor) ->
        cumulative += minor
        val end = (cumulative.toDouble() / totalMinor * 360).toFloat().coerceIn(angle, 360f)
        CompositionSlice(id, minor, angle, end - angle).also { angle = end }
    }
}

internal fun displayedShare(minor: Long, total: Long): String {
    if (total <= 0 || minor <= 0) return "0%"
    val value = BigDecimal.valueOf(minor).movePointRight(2)
        .divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP)
    return if (value.signum() == 0) "<0.1%" else "${value.stripTrailingZeros().toPlainString()}%"
}

@Composable
internal fun FoldLedgerAmount(
    amountMinor: Long,
    modifier: Modifier = Modifier,
    display: Boolean = false,
    displayLimit: Int = Int.MAX_VALUE,
    color: Color = RedesignTokens.InkPrimary
) {
    val type = LocalFoldLedgerAppearance.current.type
    val integral = if (display) minOf(type?.amountSize ?: 34, displayLimit) else minOf(type?.bodySize ?: 14, displayLimit)
    val fractional = if (display) minOf(type?.fractionSize ?: 21, integral) else integral
    SplitAmountText(
        symbol = if (amountMinor < 0) "-¥" else "¥",
        amountText = MoneyFormatter.formatDisplay(amountMinor, includeSymbol = false).removePrefix("-"),
        intStyle = TextStyle(color = color, fontSize = integral.sp, fontWeight = FontWeight.SemiBold),
        decStyle = TextStyle(color = color, fontSize = fractional.sp, fontWeight = FontWeight.Medium),
        modifier = modifier,
        maxLines = 1,
        softWrap = false
    )
}

@Composable
internal fun FoldLedgerCompositionRing(
    totalMinor: Long,
    rankings: List<PrimaryCategoryRankItem>,
    selectedId: Long?,
    expandedTail: Boolean,
    onSelect: (Long?) -> Unit,
    modifier: Modifier = Modifier,
    totalLabel: String = "支出合计",
    maxRingSize: Dp = 246.dp,
    selectedLabel: String? = null,
    selectedAmountMinor: Long? = null,
    selectedShareText: String? = null,
    strokeWidthDp: Dp = 18.dp,
    showTotal: Boolean = true
) {
    val slices = remember(totalMinor, rankings) { compositionSlices(totalMinor, rankings) }
    val pick by rememberUpdatedState(onSelect)
    val palette = RedesignTokens.BreakdownColors
    val reduceMotion = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    val played = rememberSaveable(totalMinor, slices.size) { mutableStateOf(false) }
    val sweepProgress = remember { Animatable(if (reduceMotion || played.value) 1f else 0f) }
    LaunchedEffect(totalMinor, slices.size, reduceMotion) {
        if (reduceMotion || played.value) {
            sweepProgress.snapTo(1f)
        } else {
            played.value = true
            sweepProgress.snapTo(0.12f)
            sweepProgress.animateTo(
                targetValue = 1f,
                animationSpec = FoldLedgerMotion.settle(FoldLedgerMotion.CHART_MS * playback)
            )
        }
    }
    val hasSelection = selectedId != null || expandedTail || selectedLabel != null
    val activeAmount = selectedAmountMinor ?: totalMinor
    BoxWithConstraints(modifier.widthIn(max = maxRingSize), contentAlignment = Alignment.Center) {
        val amount = MoneyFormatter.formatDisplay(activeAmount)
        val availableSp = with(LocalDensity.current) { (maxWidth * .56f).toSp().value }
        val limit = (availableSp / (amount.length * .59f).coerceAtLeast(1f)).toInt()
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                Canvas(
                    Modifier.matchParentSize().reserveHorizontalSwipe().pointerInput(slices) {
                        detectTapGestures { position ->
                            val radius = minOf(size.width, size.height) / 2f
                            val x = position.x - size.width / 2f
                            val y = position.y - size.height / 2f
                            if (hypot(x, y) !in radius - 32.dp.toPx()..radius) return@detectTapGestures
                            val angle = ((Math.toDegrees(atan2(y.toDouble(), x.toDouble())) + 450) % 360).toFloat()
                            slices.firstOrNull { angle >= it.start && angle < it.start + it.sweep }
                                ?.let { pick(it.categoryId) }
                        }
                    }
                ) {
                    val stroke = strokeWidthDp.toPx()
                    val margin = 12.dp.toPx()
                    val bounds = Size(size.width - 2 * margin, size.height - 2 * margin)
                    if (bounds.minDimension <= 0f) return@Canvas
                    drawArc(RedesignTokens.SoftRecessedBg, -90f, 360f, false, Offset(margin, margin), bounds, style = Stroke(stroke))
                    val progress = sweepProgress.value
                    slices.forEachIndexed { index, slice ->
                        val tailSelected = if (selectedId == null) expandedTail else slices.none { it.categoryId == selectedId }
                        val active = if (slice.categoryId == null) tailSelected else slice.categoryId == selectedId
                        val baseColor = if (slice.categoryId == null) FoldLedgerColors.ChartTailMuted else palette[index % palette.size]
                        val drawColor = if (!hasSelection || active) baseColor else baseColor.copy(alpha = 0.32f)
                        val animatedSweep = slice.sweep * progress
                        val gap = if (slices.size == 1) 0f else minOf(2.4f, animatedSweep * .28f)
                        if (animatedSweep > 0.3f) {
                            drawArc(
                                color = drawColor,
                                startAngle = slice.start - 90f + gap / 2,
                                sweepAngle = (animatedSweep - gap).coerceAtLeast(0.4f),
                                useCenter = false,
                                topLeft = Offset(margin, margin),
                                size = bounds,
                                style = Stroke(
                                    width = if (active) stroke * 1.22f else stroke,
                                    cap = StrokeCap.Butt
                                )
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier.padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (selectedLabel != null) {
                        Text(
                            text = selectedLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = RedesignTokens.InkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!selectedShareText.isNullOrBlank()) {
                            Text(
                                text = selectedShareText,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = RedesignTokens.InkPrimary,
                                maxLines = 1
                            )
                        } else if (limit >= 14) {
                            FoldLedgerAmount(activeAmount, display = true, displayLimit = limit)
                        }
                    } else {
                        FoldLedgerBody(totalLabel, secondary = true)
                        if (showTotal && limit >= 14) FoldLedgerAmount(totalMinor, display = true, displayLimit = limit)
                    }
                }
            }
            if (showTotal && selectedLabel == null && limit < 14) FoldLedgerAmount(totalMinor)
        }
    }
}

@Composable
internal fun FoldLedgerCompositionLegend(
    totalMinor: Long,
    rankings: List<PrimaryCategoryRankItem>,
    selectedId: Long?,
    expandedTail: Boolean,
    onSelect: (Long?) -> Unit
) {
    val positive = remember(rankings) { rankings.filter { it.amountMinor > 0 } }
    Column {
        if (positive.isEmpty()) FoldLedgerStatus("当前周期暂无记录")
        positive.take(VisibleCategories).forEach { rank ->
            FoldLedgerCompositionRow(rank.name, rank.iconKey, rank.amountMinor, totalMinor,
                selectedId == rank.primaryCategoryId) { onSelect(rank.primaryCategoryId) }
        }
        if (positive.size > VisibleCategories) {
            val tail = positive.drop(VisibleCategories)
            FoldLedgerCompositionRow("其余 ${tail.size} 类", "other", tail.sumOf { it.amountMinor }, totalMinor,
                expandedTail) { onSelect(null) }
            if (expandedTail) tail.forEach { rank ->
                FoldLedgerCompositionRow(rank.name, rank.iconKey, rank.amountMinor, totalMinor,
                    selectedId == rank.primaryCategoryId,
                    modifier = Modifier.padding(start = 12.dp)) { onSelect(rank.primaryCategoryId) }
            }
        }
    }
}

@Composable
internal fun FoldLedgerCompositionRow(
    name: String,
    iconKey: String,
    amountMinor: Long,
    totalMinor: Long,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onSelect: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val type = LocalFoldLedgerAppearance.current.type
    val shape = RoundedCornerShape(FoldLedgerWorkspaceTokens.ControlRadius)
    Column(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape)
            .then(if (selected) Modifier.foldLedgerCard(FoldLedgerCardLevel.Inset, RedesignTokens.AccentYellowSoft) else Modifier)
            .foldInteractionLayer(source)
            .selectable(selected, source, indication = null, role = Role.Button, onClick = onSelect)
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val density = LocalDensity.current
            val digits = MoneyFormatter.formatDisplay(amountMinor).length
            val bodySize = type?.bodySize ?: 14
            val iconSize = (type?.iconSize ?: 36).dp
            val amountWidth = with(density) { (digits * bodySize * .59f).sp.toDp() }
            val stack = maxWidth < iconSize + 82.dp + amountWidth
            val categoryIcon: @Composable () -> Unit = {
                CategoryIconView(iconKey, CategoryIconSlot.LEDGER_LIST, name,
                    contentDescription = null, iconSizeOverride = iconSize)
            }
            if (stack) {
                Column(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        categoryIcon()
                        FoldLedgerBody(name, Modifier.weight(1f))
                    }
                    Column(Modifier.align(Alignment.End), horizontalAlignment = Alignment.End) {
                        FoldLedgerAmount(amountMinor)
                        FoldLedgerBody(displayedShare(amountMinor, totalMinor), secondary = true)
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    categoryIcon()
                    FoldLedgerBody(name, Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        FoldLedgerAmount(amountMinor)
                        FoldLedgerBody(displayedShare(amountMinor, totalMinor), secondary = true)
                    }
                }
            }
        }
    }
}
