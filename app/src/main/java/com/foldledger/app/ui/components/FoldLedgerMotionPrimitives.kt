package com.foldledger.app.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import kotlinx.coroutines.delay

internal val LocalMotionPlayback = compositionLocalOf { 1 }

internal enum class MotionTravel(val distance: Dp, val duration: Int) {
    Destination(10.dp, 175),
    Amount(3.dp, 105),
    Posture(6.dp, 185)
}

/** Synchronous-offset settling so frame 1 never flashes at 0 before jumping back. */
internal fun Modifier.foldSettleOnChange(
    target: Any,
    travel: MotionTravel,
    horizontal: Boolean = false,
    direction: Int = 1,
    fadeOnly: Boolean = false
): Modifier = composed {
    val reduced = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    val previous = remember { arrayOf(target) }
    // Give each change its own initial offset. A cancelled animation must never leave a
    // captured "pending" flag in the layer or displace the next destination indefinitely.
    val offset = remember(target, reduced) {
        Animatable(if (!reduced && previous[0] != target) direction.toFloat() else 0f)
    }
    androidx.compose.runtime.SideEffect { previous[0] = target }
    if (reduced) return@composed this
    LaunchedEffect(offset) {
        if (offset.value != 0f) offset.animateTo(0f, FoldLedgerMotion.settle(travel.duration * playback))
    }
    graphicsLayer {
        val displacement = offset.value * travel.distance.toPx()
        if (fadeOnly) alpha = 1f - kotlin.math.abs(offset.value)
        else if (horizontal) translationX = displacement else translationY = displacement
    }
}

private fun destinationVisualOrder(tab: Int): Int = when (tab) {
    0 -> 0 // 账单
    com.foldledger.app.ui.ledger.INSIGHTS_TAB -> 1 // 洞察
    com.foldledger.app.ui.subscriptions.SUBSCRIPTIONS_TAB -> 1 // 订阅（归属洞察）
    1 -> 2 // 统计
    2 -> 3 // 管理
    else -> tab
}

@Composable
internal fun FoldLedgerDestinationMotion(
    destination: Int,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
    fadeOnly: Boolean = false,
    content: @Composable (Int) -> Unit
) {
    val order = destinationVisualOrder(destination)
    val last = remember { intArrayOf(order) }
    val direction = remember(order) { if (order < last[0]) -1 else 1 }
    androidx.compose.runtime.SideEffect { last[0] = order }
    // Keep only the current destination subscribed and accessible, including during rapid taps.
    Box(modifier.clipToBounds().foldSettleOnChange(destination, MotionTravel.Destination, !vertical, direction, fadeOnly)) {
        androidx.compose.runtime.key(destination) { content(destination) }
    }
}

@Composable
internal fun FoldLedgerStepMotion(
    step: Int,
    modifier: Modifier = Modifier,
    content: @Composable (Int) -> Unit
) {
    val reduced = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    if (reduced) {
        Box(modifier.clipToBounds()) { content(step) }
    } else {
        AnimatedContent(
            targetState = step,
            modifier = modifier.clipToBounds(),
            transitionSpec = {
                val dir = if (targetState >= initialState) 1 else -1
                val enterMs = FoldLedgerMotion.STEP_ENTER_MS * playback
                val exitMs = FoldLedgerMotion.STEP_EXIT_MS * playback
                val enterSlide = FoldLedgerMotion.settle<IntOffset>(enterMs)
                val exitSlide = FoldLedgerMotion.depart<IntOffset>(exitMs)
                val enter = slideInHorizontally(enterSlide) { dir * (it / FoldLedgerMotion.STEP_OFFSET_DIVISOR) } +
                    fadeIn(FoldLedgerMotion.settle(enterMs))
                val exit = slideOutHorizontally(exitSlide) { -dir * (it / FoldLedgerMotion.STEP_OFFSET_DIVISOR) } +
                    fadeOut(FoldLedgerMotion.depart(exitMs))
                (enter togetherWith exit).using(SizeTransform(clip = false))
            },
            label = "step motion"
        ) { target ->
            content(target)
        }
    }
}

@Composable
internal fun FoldLedgerDisclosure(visible: Boolean, content: @Composable () -> Unit) {
    val reduced = LocalReduceMotion.current
    val speed = LocalMotionPlayback.current
    if (reduced) {
        if (visible) content()
    } else {
        AnimatedVisibility(
            visible = visible,
            enter = FoldLedgerMotion.discloseEnter(speed),
            exit = FoldLedgerMotion.discloseExit(speed),
            content = { content() }
        )
    }
}

/** Keep a closing overlay's presentation briefly, after the owner has already cleared its state. */
@Composable
internal fun <T : Any> FoldLedgerRetainedOverlay(value: T?, content: @Composable (T, Boolean) -> Unit) {
    val previous = remember { mutableStateOf(value) }
    val reduced = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    LaunchedEffect(value, reduced, playback) {
        if (value != null) {
            previous.value = value
        } else if (previous.value != null) {
            if (!reduced) delay((FoldLedgerMotion.PANEL_EXIT_MS * playback + 32).toLong())
            previous.value = null
        }
    }
    val current = value ?: if (reduced) null else previous.value
    if (current != null) content(current, value != null)
}

/**
 * 从指定角落（如内屏横屏右下角 `+` 按钮）以缩放 + 动态模糊弹出的面板过渡容器：
 * 弹出时由模糊缩放聚焦清晰，收回时向锚角缩回并逐渐模糊淡出。
 */
@Composable
internal fun FoldLedgerCornerBlurReveal(
    visible: Boolean,
    origin: TransformOrigin,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val reduced = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    val density = LocalDensity.current
    val target = if (visible) 1f else 0f
    val progressState = animateFloatAsState(
        targetValue = target,
        animationSpec = FoldLedgerMotion.cornerRevealSpec(
            opening = visible,
            reduced = reduced,
            playback = playback
        ),
        label = "corner_blur_reveal"
    )
    val shouldRender by remember(visible, reduced, progressState) {
        androidx.compose.runtime.derivedStateOf {
            visible || (!reduced && progressState.value > 0.002f)
        }
    }
    if (!shouldRender) return
    val maxBlurPx = with(density) { 14.dp.toPx() }
    val shiftXPx = with(density) { 26.dp.toPx() } * (if (origin.pivotFractionX >= 0.5f) 1f else -1f)
    val shiftYPx = with(density) { 30.dp.toPx() }
    Box(
        modifier = modifier
            .graphicsLayer {
                val p = if (reduced) 1f else progressState.value.coerceIn(0f, 1f)
                val scale = 0.78f + 0.22f * p
                transformOrigin = origin
                scaleX = scale
                scaleY = scale
                translationX = (1f - p) * shiftXPx
                translationY = (1f - p) * shiftYPx
                alpha = (p * 1.32f).coerceIn(0f, 1f)
                clip = false
                if (!reduced && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val blurRadius = (1f - p) * maxBlurPx
                    renderEffect = if (blurRadius >= 0.5f) {
                        BlurEffect(blurRadius, blurRadius, TileMode.Clamp)
                    } else {
                        null
                    }
                }
            }
    ) {
        content()
    }
}

/**
 * 内屏横屏右栏记账工作台展开/收起时，底下账单详情面板向指定角落（默认右下角）联动缩小退居幕后：
 * - 记账展开（shrunk = true）时，向右下角缩小、微下沉并柔和淡出；动画完成后跳过内部组合以节省双栏重绘；
 * - 记账收起（shrunk = false）时，从右下角平滑放大还原清晰。
 */
@Composable
internal fun FoldLedgerDetailShrinkBehind(
    shrunk: Boolean,
    origin: TransformOrigin = TransformOrigin(1f, 1f),
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val reduced = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    val density = LocalDensity.current
    val target = if (shrunk) 1f else 0f
    val progress by animateFloatAsState(
        targetValue = target,
        animationSpec = FoldLedgerMotion.cornerRevealSpec(
            opening = !shrunk,
            reduced = reduced,
            playback = playback
        ),
        label = "detail_shrink_behind"
    )
    if (shrunk && (reduced || progress >= 0.998f)) return
    val p = if (reduced) target else progress.coerceIn(0f, 1f)
    val shiftXPx = with(density) { 22.dp.toPx() } * (if (origin.pivotFractionX >= 0.5f) 1f else -1f)
    val shiftYPx = with(density) { 24.dp.toPx() } * (if (origin.pivotFractionY >= 0.5f) 1f else -1f)
    val maxBlurPx = with(density) { 10.dp.toPx() }
    Box(
        modifier = modifier
            .graphicsLayer {
                val scale = 1f - 0.20f * p
                transformOrigin = origin
                scaleX = scale
                scaleY = scale
                translationX = p * shiftXPx
                translationY = p * shiftYPx
                alpha = (1f - p * 1.15f).coerceIn(0f, 1f)
                clip = false
                if (!reduced && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val blurRadius = p * maxBlurPx
                    renderEffect = if (blurRadius >= 0.5f) {
                        BlurEffect(blurRadius, blurRadius, TileMode.Clamp)
                    } else {
                        null
                    }
                }
            }
    ) {
        content()
    }
}

/** Only the period label slides; the new range and its query are selected immediately. */
@Composable
internal fun <T : Comparable<T>> FoldLedgerPeriodMotion(value: T, content: @Composable (T) -> Unit) {
    val speed = LocalMotionPlayback.current
    if (LocalReduceMotion.current) {
        content(value)
    } else {
        AnimatedContent(
            targetState = value,
            transitionSpec = {
                val direction = if (targetState > initialState) 1 else -1
                val duration = FoldLedgerMotion.PeriodMs * speed
                val spec = FoldLedgerMotion.settle<androidx.compose.ui.unit.IntOffset>(duration)
                (slideInHorizontally(spec) { direction * it / 4 } +
                    fadeIn(FoldLedgerMotion.settle(duration)) togetherWith
                    slideOutHorizontally(spec) { -direction * it / 4 } +
                    fadeOut(FoldLedgerMotion.settle(duration)))
                    .using(SizeTransform(clip = true))
            },
            label = "period direction",
            content = { displayed -> content(displayed) }
        )
    }
}

@Composable
internal fun Modifier.foldNavigationGlyph(selected: Boolean): Modifier {
    val reduced = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    val lift = animateFloatAsState(
        if (selected) -1f else 0f,
        animationSpec = FoldLedgerMotion.settle(if (reduced) FoldLedgerMotion.InstantMs else FoldLedgerMotion.SelectionMs * playback),
        label = "navigation glyph"
    )
    return graphicsLayer { translationY = lift.value.dp.toPx() }
}

@Composable
internal fun FoldLedgerDisclosureGlyph(open: Boolean) {
    val reduced = LocalReduceMotion.current
    val duration = FoldLedgerMotion.SelectionMs * LocalMotionPlayback.current
    val rotation = animateFloatAsState(
        if (open) 180f else 0f,
        FoldLedgerMotion.settle(if (reduced) FoldLedgerMotion.InstantMs else duration),
        label = "disclosure arrow"
    )
    Icon(previewIcon(PreviewIconKey.CHEVRON_DOWN), null, tint = FoldLedgerColors.InkSecondary,
        modifier = Modifier.size(17.dp).graphicsLayer { rotationZ = rotation.value })
}
