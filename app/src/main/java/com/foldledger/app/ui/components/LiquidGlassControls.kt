package com.foldledger.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.designsystem.FoldLedgerColors as Ink
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.core.designsystem.GlassPalette as Glass
import com.foldledger.app.ui.components.FoldLedgerMotion.LiquidMotionTokens as Motion
import kotlin.math.abs
import kotlin.math.roundToInt

// Keep the stretched lens inside the scroll viewport, including spring overshoot at both ends.
internal fun railOffset(position: Float, count: Int, height: Int, cell: Float, scale: Float): Float {
    if (count <= 1 || height <= 0) return 0f
    val range = (height - cell).coerceAtLeast(0f)
    val inset = ((scale - 1f) * cell / 2f).coerceIn(0f, range / 2f)
    return (position * range / (count - 1)).coerceIn(inset, range - inset)
}

// Draw the entire capsule on the track, without re-scaling a translucent layer.
// Both semicircles share their centres, even at fractional densities and in RTL.
internal fun segmentThumb(width: Float, height: Float, count: Int, index: Float, gap: Float): RoundRect {
    val cell = width / count
    val pad = gap.coerceIn(0f, minOf(height, cell) / 2f)
    val left = cell * index.coerceIn(0f, (count - 1).toFloat())
    return RoundRect(left + pad, pad, left + cell - pad, height - pad,
        CornerRadius(minOf(height, cell) / 2f - pad))
}

private fun Modifier.segmentLayer(count: Int, position: LiquidValue, rtl: Boolean) = drawWithCache {
    val thumb = Path()
    val inset = Workspace.SelectionCompactInset.toPx()
    val color = Glass.selectionFill.compositeOver(Glass.selectionFrame)
    onDrawBehind {
        val index = if (rtl) count - 1f - position.value else position.value
        thumb.reset()
        thumb.addRoundRect(segmentThumb(size.width, size.height, count, index, inset))
        drawPath(thumb, color)
    }
}

@Composable
internal fun LiquidGlassTrack(
    count: Int,
    index: Int,
    modifier: Modifier,
    vertical: Boolean = false,
    showSelection: Boolean = true,
    allowDrag: Boolean = true,
    navigation: Boolean = false,
    onSelect: (Int) -> Unit,
    item: @Composable (Int, Modifier, Modifier) -> Unit
) = key(count, vertical) {
    val trackHeight = remember { mutableIntStateOf(0) }
    val selected by rememberUpdatedState(index)
    val select by rememberUpdatedState(onSelect)
    val reduced = LocalReduceMotion.current
    val rtl = !vertical && LocalLayoutDirection.current == LayoutDirection.Rtl
    val position = rememberLiquidValue(index.toFloat())
    val stretch = rememberLiquidValue()
    val press = rememberLiquidPress()
    val tick = rememberPickerTick()
    val engagement = rememberLiquidValue()
    val axis = remember(position, tick, showSelection) {
        LiquidAxis(count, vertical, position, stretch, engagement, { selected }, tick, { select(it) }, showSelection)
    }
    LaunchedEffect(index, axis) {
        if (!axis.dragging) position.move(index.toFloat())
    }
    fun feedback(i: Int) = Modifier.graphicsLayer {
        val activity = engagement.value.coerceIn(0f, 1f)
        val coverage = axis.coverage(i)
        alpha = 1f - .14f * (1f - coverage) * activity
        if (!reduced) {
            scaleX = 1f + .055f * coverage * activity
            scaleY = scaleX
            translationY = if (axis.touched == i.toFloat()) press.depth.value * 1.4.dp.toPx() else 0f
        }
    }
    Box(modifier.reserveHorizontalSwipe().selectableGroup().then(if (allowDrag) Modifier.liquidGesture(press, axis) else Modifier)) {
        if (!navigation && !vertical && showSelection) {
            Box(Modifier.matchParentSize().segmentLayer(count, position, rtl))
        } else if (showSelection || vertical) {
            Box(Modifier.matchParentSize().then(
                if (vertical) Modifier.onSizeChanged { trackHeight.intValue = it.height } else Modifier
            )) {
                Box(Modifier.fillMaxWidth(if (vertical) 1f else 1f / count)
                    .fillMaxHeight(if (vertical) 1f / count else 1f)
                    .graphicsLayer {
                        alpha = if (showSelection || axis.dragging) 1f else 0f
                        val x = position.value
                        if (!vertical) translationX = x * size.width * (if (rtl) -1f else 1f)
                        if (!reduced) {
                            val squash = press.depth.value.coerceIn(0f, 1f)
                            val travel = if (axis.dragging) stretch.value else abs(index - x) * .055f
                            val extension = (travel + .067f * squash).coerceIn(0f, Motion.Stretch)
                            val normal = 1f / (1f + extension) - .021f * squash
                            scaleX = if (vertical) normal else 1f + extension
                            scaleY = if (vertical) 1f + extension else normal
                        }
                        if (vertical) {
                            translationY = railOffset(x, count, trackHeight.intValue, size.height, scaleY)
                        }
                    }.glassSelection(
                        compact = vertical,
                        navigation = navigation,
                        shape = if (vertical) Workspace.ControlShape else Workspace.PillShape
                    ))
            }
        }
        Box(Modifier.matchParentSize().touchLight(press, engagement))
        if (vertical) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                repeat(count) { i -> item(i, Modifier.fillMaxWidth().padding(vertical = 2.dp), feedback(i)) }
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                repeat(count) { i -> item(i, Modifier.weight(1f), feedback(i)) }
            }
        }
    }
}

internal fun Modifier.neutralControl(
    shape: Shape,
    selected: Boolean = false,
    compact: Boolean = false
): Modifier = if (selected) {
    clip(shape)
        .background(Glass.selectionFrame, shape)
        .border(Workspace.BorderHairline, Glass.selectionRimLight, shape)
        .glassSelection(compact = compact, shape = shape)
} else {
    softGlass(shape)
}

// Share the existing interaction source with clickable/selectable. No additional pointer detector.
@Composable
internal fun Modifier.previewPress(source: MutableInteractionSource, enabled: Boolean = true): Modifier {
    if (!liquidPreview || !enabled || LocalReduceMotion.current) return this
    val pressed by rememberActionPressed(source, reduced = false)
    val depth = rememberLiquidValue()
    LaunchedEffect(pressed, depth) { depth.move(if (pressed) 1f else 0f, press = pressed) }
    return graphicsLayer {
        scaleX = 1f - .022f * depth.value
        scaleY = 1f - .045f * depth.value
    }
}

@Composable
internal fun LiquidGlassSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 38.dp,
    selectedWeight: FontWeight = FontWeight.Medium
) {
    if (options.isEmpty()) return
    val current = selectedIndex.coerceIn(options.indices)
    val shape = Workspace.PillShape
    LiquidGlassTrack(options.size, current,
        modifier.height(height).segmentSurface(height), onSelect = onSelect
    ) { i, cell, feedback ->
        val active = i == current
        val source = remember { MutableInteractionSource() }
        Box(cell.fillMaxHeight().foldInteractionLayer(source)
            .selectable(active, source, indication = null, role = Role.Tab) {
                if (!active) onSelect(i)
            }, contentAlignment = Alignment.Center) {
            Text(options[i], modifier = feedback, fontSize = 13.sp, maxLines = 1,
                fontWeight = if (active) maxOf(selectedWeight, FontWeight.SemiBold) else FontWeight.Normal,
                color = if (active) Ink.InkPrimary else Ink.InkSecondary, overflow = TextOverflow.Ellipsis)
        }
    }
}

// A single moving background. The grid and its hit boxes remain at the measured positions.
@Composable
internal fun BoxScope.CategoryLens(index: Int, columns: Int, rows: Int, gap: Dp) {
    if (index < 0 || rows == 0) return
    val x = rememberLiquidValue((index % columns).toFloat())
    val y = rememberLiquidValue((index / columns).toFloat())
    LaunchedEffect(index, columns) {
        x.move((index % columns).toFloat())
        y.move((index / columns).toFloat())
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(Modifier.matchParentSize().layout { measurable, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val cell = measurable.measure(Constraints.fixed(
            ((w + 4.dp.toPx()) / columns - 4.dp.toPx()).roundToInt().coerceAtLeast(0),
            ((h + gap.toPx()) / rows - gap.toPx()).roundToInt().coerceAtLeast(0)
        ))
        layout(w, h) { cell.placeRelative(0, 0) }
    }.graphicsLayer {
        translationX = (size.width + 4.dp.toPx()) * x.value * (if (rtl) -1f else 1f)
        translationY = (size.height + gap.toPx()) * y.value
    }.padding(Workspace.SelectionCompactInset)
        .background(com.foldledger.app.core.designsystem.GlassPalette.selectionWash, Workspace.CategoryLensInnerShape))
}

@Composable
internal fun Modifier.liquidKey(primary: Boolean, onClick: () -> Unit): Modifier {
    val press = rememberLiquidPress()
    val source = remember { MutableInteractionSource() }
    val reduced = LocalReduceMotion.current
    val shape = Workspace.InsetShape
    return liquidGesture(press).foldInteractionLayer(source, outline = shape)
        .clickable(source, indication = null, role = Role.Button, onClick = onClick)
        .graphicsLayer {
            if (!reduced) {
                scaleX = 1f + press.depth.value * .025f
                scaleY = 1f - press.depth.value * .085f
            }
        }.clip(shape).drawBehind {
            val strength = press.depth.value.coerceIn(0f, 1f)
            if (primary) drawRect(Glass.accent)
            if (strength > 0f) {
                val color = if (primary) Glass.light.copy(alpha = .36f) else Glass.touch
                drawRect(Brush.radialGradient(listOf(color, Color.Transparent), press.point,
                    (size.width * (.45f + .35f * strength)).coerceAtLeast(1f)), alpha = strength)
            }
        }
}
