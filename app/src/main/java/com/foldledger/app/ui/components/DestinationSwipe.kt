package com.foldledger.app.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import kotlin.math.abs

// Local to a single main content pane. A child can reserve a stream before the
// parent sees its down, even when the child recognizes taps but does not drag.
internal class DestinationGestures {
    var reservedDown = Long.MIN_VALUE
}

internal val LocalDestinationGestures = compositionLocalOf<DestinationGestures?> { null }

internal fun Modifier.reserveHorizontalSwipe(): Modifier = if (!liquidPreview) this else composed {
    val owner = LocalDestinationGestures.current ?: return@composed this
    pointerInput(owner) {
        awaitEachGesture {
            owner.reservedDown = awaitFirstDown(false, PointerEventPass.Initial).uptimeMillis
        }
    }
}

internal fun adjacentPage(pages: List<Int>, current: Int, dx: Float, dy: Float, threshold: Float): Int? {
    val index = pages.indexOf(current)
    if (index < 0 || abs(dx) < threshold || abs(dx) < abs(dy) * 1.5f) return null
    return pages.getOrNull(index + if (dx < 0f) 1 else -1)
}

@Composable
internal fun Modifier.destinationSwipe(
    enabled: Boolean,
    pages: List<Int>,
    current: Int,
    onSelect: (Int) -> Unit
): Modifier {
    val owner = LocalDestinationGestures.current ?: return this
    val density = LocalDensity.current
    if (!enabled || current !in pages || WindowInsets.ime.getBottom(density) > 0 ||
        !LocalWindowInfo.current.isWindowFocused) return this
    val layout = LocalLayoutDirection.current
    val gestures = WindowInsets.systemGestures
    val guard = with(density) { 24.dp.roundToPx() }
    val left = maxOf(guard, gestures.getLeft(density, layout))
    val right = maxOf(guard, gestures.getRight(density, layout))
    val select by rememberUpdatedState(onSelect)
    val offset = rememberLiquidValue()
    val reduced = LocalReduceMotion.current
    return pointerInput(owner, current, pages, left, right, offset) {
        val maxShift = 14.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val bounds = size
            if (owner.reservedDown == down.uptimeMillis || down.position.x < left ||
                down.position.x >= bounds.width - right) return@awaitEachGesture
            val threshold = (bounds.width * .16f).coerceIn(48.dp.toPx(), 88.dp.toPx())
            val slop = viewConfiguration.touchSlop
            var locked = false
            try {
                while (true) {
                    // Main pass runs after children: an existing scroll, chart or
                    // selection always takes priority. A consumed up includes ACTION_CANCEL.
                    val change = awaitPointerEvent().changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed || size != bounds) break
                    val delta = change.position - down.position
                    val x = abs(delta.x)
                    val y = abs(delta.y)
                    if (!change.pressed) {
                        if (locked && change.changedToUp()) {
                            change.consume()
                            adjacentPage(pages, current, delta.x, delta.y, threshold)?.let(select)
                        }
                        break
                    }
                    if (!locked) {
                        if (maxOf(x, y) <= slop) continue
                        if (x < y * 1.5f) break
                        locked = true
                    }
                    change.consume()
                    if (!reduced) {
                        val available = adjacentPage(pages, current, delta.x, 0f, 1f) != null
                        offset.snap(if (available) (delta.x / threshold).coerceIn(-1f, 1f) * maxShift else 0f)
                    }
                }
            } finally {
                if (locked) offset.move(0f)
            }
        }
    }.graphicsLayer { translationX = offset.value }
}
