package com.foldledger.app.ui.runway

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.foldledger.app.core.data.cost.FeatureCard
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Space
import com.foldledger.app.core.designsystem.GlassPalette
import com.foldledger.app.ui.components.*
import kotlin.math.roundToInt

// The finger stays in viewport coordinates while the content scrolls under it.
private class InsightDrag(val card: FeatureCard, val start: Int, top: Float) {
    var screenTop by mutableFloatStateOf(top)
    fun position(scroll: Int, pitch: Float, last: Int) =
        ((screenTop + scroll) / pitch).coerceIn(0f, last.toFloat())
}

@Composable
internal fun InsightOrderList(controls: FusionControls) {
    val layout = controls.layout
    val current by rememberUpdatedState(controls)
    val scroll = rememberScrollState()
    val reduced = LocalReduceMotion.current
    val tick = rememberPickerTick()
    val height = 58.dp
    val pitch = with(LocalDensity.current) { height.roundToPx().toFloat() }
    var drag by remember(pitch) { mutableStateOf<InsightDrag?>(null) }
    val entries = layout.order.filterNot { it == FeatureCard.SUBSCRIPTIONS || it == FeatureCard.REFUNDS || it == FeatureCard.PRICE }
    val latest by rememberUpdatedState(entries)
    val target by remember(pitch) { derivedStateOf {
        drag?.position(scroll.value, pitch, latest.lastIndex)?.roundToInt() ?: -1
    } }
    fun move(card: FeatureCard, to: Int) {
        val destination = latest.getOrNull(to) ?: return
        if (destination != card) current.update { before ->
            before.move(card, before.order.indexOf(destination) - before.order.indexOf(card))
        }
    }
    LaunchedEffect(drag) {
        val item = drag ?: return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (drag === item) {
            val frame = withFrameNanos { it }
            val seconds = ((frame - previous) / 1_000_000_000f).coerceAtMost(.05f)
            previous = frame
            val edge = pitch * .65f
            val distance = when {
                item.screenTop < edge -> item.screenTop - edge
                else -> (item.screenTop + pitch + edge - scroll.viewportSize).coerceAtLeast(0f)
            }
            if (distance != 0f) scroll.scrollBy(distance.coerceIn(-pitch, pitch) * 9f * seconds)
        }
    }
    LaunchedEffect(target) { if (target >= 0) tick() }
    Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(vertical = 6.dp)) {
        entries.forEachIndexed { index, card ->
            key(card) {
                val active = drag?.takeIf { it.card == card }
                val start = drag?.start ?: -1
                val slot = when {
                    active != null -> target
                    index > start && index <= target -> index - 1
                    index < start && index >= target -> index + 1
                    else -> index
                }
                // Absolute positions survive keyed row moves. Only the drop writes the saved order.
                val position = remember { Animatable(index.toFloat()) }
                LaunchedEffect(active, slot, reduced) {
                    if (active != null) {
                        snapshotFlow { active.position(scroll.value, pitch, latest.lastIndex) }
                            .collect { position.snapTo(it) }
                    } else if (reduced) position.snapTo(slot.toFloat())
                    else position.animateTo(slot.toFloat(), FoldLedgerMotion.emphasizedSpring())
                }
                val lift by animateFloatAsState(if (active != null) 1f else 0f,
                    if (reduced) snap() else FoldLedgerMotion.snappySpring(), label = "insight_lift")
                val hidden = card in layout.hidden
                Box(Modifier.fillMaxWidth().height(height)
                    .zIndex(if (active != null) 2f else lift)
                    .graphicsLayer {
                        val top = active?.position(scroll.value, pitch, latest.lastIndex) ?: position.value
                        translationY = (top - index) * pitch
                        shape = Space.ControlShape
                        shadowElevation = 9.dp.toPx() * lift
                        scaleX = 1f - .018f * lift
                        scaleY = 1f + .04f * lift
                    }
                    .background(GlassPalette.panel.copy(alpha = lift.coerceIn(0f,1f)), Space.ControlShape)
                    .testTag("insight_row_" + card.key)) {
                    Row(Modifier.fillMaxSize().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        FeatureGlyph(card, 22.dp, monochrome = hidden)
                        Text(card.label, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Medium,
                            color = if (hidden) Colors.WarmMutedInk else Colors.WarmInk)
                        PinActionButton(card.label, layout.pinned == card) { current.update { it.pin(card) } }
                        VisibilityActionButton(card.label, !hidden) { current.update { it.toggle(card) } }
                        Box(Modifier.size(48.dp).testTag("insight_drag_" + card.key)
                            .semantics {
                                contentDescription = "拖动排序，" + card.label
                                stateDescription = "第${index + 1}项，共${entries.size}项"
                                customActions = buildList {
                                    if (index > 0) add(CustomAccessibilityAction("上移") { move(card,index - 1); true })
                                    if (index < entries.lastIndex) add(CustomAccessibilityAction("下移") { move(card,index + 1); true })
                                }
                            }
                            .pointerInput(card, pitch) {
                                detectDragGestures(
                                    onDragStart = {
                                        val i = latest.indexOf(card)
                                        if (drag == null && i >= 0) drag = InsightDrag(card,i,i * pitch - scroll.value)
                                    },
                                    onDragEnd = {
                                        if (drag?.card == card) {
                                            move(card, target)
                                            drag = null
                                        }
                                    },
                                    onDragCancel = { if (drag?.card == card) drag = null }
                                ) { change, delta ->
                                    if (drag?.card == card) {
                                        change.consume()
                                        drag?.let { it.screenTop += delta.y }
                                    }
                                }
                            }, contentAlignment = Alignment.Center) {
                            val ink = if (active == null) Colors.WarmMutedInk else Colors.TintGoldInk
                            Canvas(Modifier.size(20.dp)) {
                                for (x in 0..1) for (y in 0..2)
                                    drawCircle(ink, 1.45.dp.toPx(), Offset(size.width * (.35f + x * .3f),size.height * (.2f + y * .3f)))
                            }
                        }
                    }
                    if (index < entries.lastIndex && active == null) HorizontalDivider(Modifier.align(Alignment.BottomCenter),
                        color = Colors.WarmLine, thickness = Space.DividerThickness)
                }
            }
        }
    }
}
