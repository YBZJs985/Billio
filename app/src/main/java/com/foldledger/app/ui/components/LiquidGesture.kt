package com.foldledger.app.ui.components

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.LayoutDirection
import com.foldledger.app.ui.components.FoldLedgerMotion.LiquidMotionTokens as Motion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun resisted(raw: Float, last: Int): Float {
    val edge = raw.coerceIn(0f, last.toFloat())
    val excess = raw - edge
    return edge + excess * Motion.Resistance / (1f + abs(excess) * .55f)
}

internal fun landing(position: Float, velocity: Float, last: Int) =
    (position + (velocity * .045f).coerceIn(-.32f, .32f)).roundToInt().coerceIn(0, last)

internal fun stretchFor(velocity: Float) = (abs(velocity) * .009f).coerceAtMost(Motion.Stretch)

// Retarget from the current value and velocity. Stop on the second crossing, even at large distances.
internal class LiquidValue(private val scope: CoroutineScope, initial: Float, private val reduced: Boolean) {
    var value by mutableFloatStateOf(initial)
        private set
    private var speed = 0f
    private var job: Job? = null

    fun snap(next: Float) {
        job?.cancel()
        value = next
        speed = 0f
    }

    fun move(to: Float, press: Boolean = false, velocity: Float = speed) {
        if (reduced || abs(value - to) < .001f) return snap(to)
        job?.cancel()
        val from = value
        val limit = abs(to - from) * 9f
        job = scope.launch {
            var crossed = false
            AnimationState(from, velocity.coerceIn(-limit, limit)).animateTo(
                to, if (press) Motion.press() else Motion.settle()
            ) {
                val beyond = (value - to) * (from - to) < 0f
                if (crossed && !beyond) cancelAnimation()
                crossed = crossed || beyond
                this@LiquidValue.value = value
                speed = this.velocity
            }
            value = to
            speed = 0f
        }
    }
}

@Composable
internal fun rememberLiquidValue(initial: Float = 0f): LiquidValue {
    val scope = rememberCoroutineScope()
    val reduced = LocalReduceMotion.current
    return remember(reduced) { LiquidValue(scope, initial, reduced) }
}

internal class LiquidPress(val depth: LiquidValue) {
    var point by mutableStateOf(Offset.Zero)
    fun down(at: Offset) {
        point = at
        depth.snap(maxOf(.28f, depth.value))
        depth.move(1f, press = true)
    }
    fun up() = depth.move(0f)
}

@Composable
internal fun rememberLiquidPress(): LiquidPress {
    val depth = rememberLiquidValue()
    return remember(depth) { LiquidPress(depth) }
}

internal class LiquidAxis(
    val count: Int,
    val vertical: Boolean,
    val position: LiquidValue,
    val stretch: LiquidValue,
    val engagement: LiquidValue,
    val selected: () -> Int,
    val tick: () -> Unit,
    val select: (Int) -> Unit,
    val showSelection: Boolean
) {
    var dragging by mutableStateOf(false)
    var touched by mutableFloatStateOf(-1f)
    fun coverage(index: Int) = (1f - abs(position.value - index)).coerceIn(0f, 1f)
}

// Observe down before nested selectables. They still own taps, keyboard and accessibility.
// Only an axis lock consumes motion. A cross-axis scroll stays with the enclosing list.
@Composable
internal fun Modifier.liquidGesture(press: LiquidPress, axis: LiquidAxis? = null): Modifier {
    val latest by rememberUpdatedState(axis)
    val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
    return pointerInput(press, axis, layoutDirection) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.isConsumed) return@awaitEachGesture
            val track = latest
            val vertical = track?.vertical == true
            fun Offset.along() = if (vertical) y else x
            fun Offset.across() = if (vertical) x else y
            val length = if (vertical) size.height else size.width
            val breadth = if (vertical) size.width else size.height
            val sign = if (!vertical && layoutDirection == LayoutDirection.Rtl) -1f else 1f
            val step = length.coerceAtLeast(1).toFloat() / (track?.count ?: 1)
            val start = if (sign > 0) down.position.along() else length - down.position.along()
            val hit = (start / step).toInt().coerceIn(0, (track?.count ?: 1) - 1)
            val tracker = track?.let { VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) } }
            val slop = viewConfiguration.touchSlop * .72f
            var lastTick = hit
            var release = -1
            var velocity = 0f
            press.down(down.position)
            if (track != null) {
                track.engagement.move(1f, press = true)
                track.touched = hit.toFloat()
                track.tick()
            }
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed || event.changes.size != 1) {
                        if (track != null) change.consume()
                        break
                    }
                    val point = change.position
                    if (track != null) press.point = point
                    val delta = point - down.position
                    val along = delta.along() * sign
                    val cross = abs(delta.across())
                    if (track == null) {
                        if (!change.pressed || point.x !in 0f..size.width.toFloat() ||
                            point.y !in 0f..size.height.toFloat()) break
                    } else {
                        tracker!!.addPosition(change.uptimeMillis, point)
                        if (!track.dragging && cross > slop && cross >= abs(along)) {
                            // Do not consume the scroll. Suppress only the trailing click if no parent took it.
                            press.up()
                            if (!change.pressed) { change.consume(); break }
                            while (true) {
                                val next = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                                if (!next.pressed) { next.consume(); break }
                            }
                            break
                        }
                        if (!track.dragging && abs(along) > slop) {
                            track.dragging = true
                            press.depth.move(0f)
                        }
                        if (track.dragging) {
                            change.consume()
                            if (point.across() !in -slop..(breadth + slop)) break
                            val raw = hit + along / step
                            val pos = resisted(raw, track.count - 1)
                            track.position.snap(pos)
                            val v = tracker.calculateVelocity()
                            velocity = (if (vertical) v.y else v.x) * sign / step
                            track.stretch.snap(maxOf(track.stretch.value, stretchFor(velocity), stretchFor((raw - pos) * 8)))
                            track.stretch.move(0f)
                            val nearest = pos.roundToInt().coerceIn(0, track.count - 1)
                            if (nearest != lastTick && abs(pos - lastTick) > .54f) {
                                track.tick()
                                lastTick = nearest
                            }
                            if (!change.pressed) {
                                release = landing(pos, velocity, track.count - 1)
                                break
                            }
                        } else if (!change.pressed) break
                    }
                    val final = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id }
                    if (track?.dragging != true && final?.isConsumed == true && delta.getDistance() > slop) break
                }
            } finally {
                press.up()
                if (track != null) {
                    track.engagement.move(0f)
                    track.touched = -1f
                    if (track.dragging) {
                        track.dragging = false
                        val target = if (release >= 0) release else track.selected()
                        track.position.move(target.toFloat(), velocity = if (release >= 0) velocity else 0f)
                        if (release >= 0 && (release != track.selected() || !track.showSelection)) {
                            if (lastTick != release) track.tick()
                            track.select(release)
                        }
                    }
                }
            }
        }
    }
}
