package com.foldledger.app.ui.components

import android.graphics.LinearGradient
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Dialog windows outlive individual panels. Keep the blur on the content that remains after dismissal. */
internal class DialogFocus {
    private var count by mutableIntStateOf(0)
    val active get() = count > 0
    fun acquire() { count++ }
    fun release() { count-- }
}

// Only the external payment window needs a dim layer behind its embedded panels.
internal val LocalPaymentWindow = staticCompositionLocalOf { false }

internal val LocalDialogFocus = staticCompositionLocalOf<DialogFocus?> { null }

internal val LocalDialogDepth = staticCompositionLocalOf { 0 }

@Composable
internal fun RequestDialogFocus(open: Boolean) {
    val owner = LocalDialogFocus.current
    DisposableEffect(owner, open) {
        if (open) owner?.acquire()
        onDispose { if (open) owner?.release() }
    }
}

// The first few pixels of defocus remove most text detail. Ease into that part of the ramp.
internal fun focusRadiusFraction(progress: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

internal fun featherWeight(position: Float) = 1f - focusRadiusFraction(position)

@Composable
private fun focusProgress(active: Boolean): State<Float> {
    return animateFloatAsState(
        if (active) 1f else 0f,
        FoldLedgerMotion.focusRamp(active, LocalReduceMotion.current, LocalMotionPlayback.current),
        label = "backdrop focus"
    )
}

// Both sides use one source. When detail opens the editor the left stays soft while the
// right catches up, instead of blurring an already blurred layer a second time.
@Composable
internal fun Modifier.focusBackdrop(active: Boolean, leftOnly: Boolean = false, railOffset: Dp? = null): Modifier {
    val full = focusProgress(active)
    val left = if (railOffset == null) full else focusProgress(active || leftOnly)
    val visible by remember(left, full) { derivedStateOf { left.value > 0f || full.value > 0f } }
    if (!visible || !LocalView.current.isHardwareAccelerated) return this
    if (Build.VERSION.SDK_INT < 31) return legacyBackdrop(left, full, railOffset)
    val filter = remember { PaneFilter() }
    return graphicsLayer {
        val radius = 10.dp.toPx()
        val globalRadius = radius * focusRadiusFraction(full.value)
        val localRadius = maxOf(globalRadius, radius * focusRadiusFraction(left.value))
        // Finish inside the empty gutter before the first insight. No scissor or hard boundary.
        val edge = railOffset?.let { (size.width + it.toPx()) / 2f + 10.dp.toPx() }
        renderEffect = if (localRadius < .1f) null
            else filter.effect(localRadius, globalRadius, edge, 44.dp.toPx())
    }
}

@RequiresApi(31)
private class PaneFilter {
    private var lastEdge = Float.NaN
    private var lastWidth = Float.NaN
    private lateinit var mask: RenderEffect
    private val sharp = RenderEffect.createOffsetEffect(0f, 0f)

    fun effect(radius: Float, globalRadius: Float, edge: Float?, width: Float): androidx.compose.ui.graphics.RenderEffect {
        val blur = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
        if (edge == null || radius == globalRadius) return blur.asComposeRenderEffect()
        if (lastEdge != edge || lastWidth != width) {
            val stops = IntArray(33) { (255f * featherWeight(it / 32f)).roundToInt() shl 24 }
            mask = RenderEffect.createShaderEffect(
                LinearGradient(edge - width, 0f, edge, 0f, stops, null, Shader.TileMode.CLAMP)
            )
            lastEdge = edge
            lastWidth = width
        }
        val soft = RenderEffect.createBlendModeEffect(blur, mask, android.graphics.BlendMode.DST_IN)
        val base = if (globalRadius < .1f) sharp
            else RenderEffect.createBlurEffect(globalRadius, globalRadius, Shader.TileMode.CLAMP)
        return RenderEffect.createBlendModeEffect(base, soft, android.graphics.BlendMode.SRC_OVER)
            .asComposeRenderEffect()
    }
}

/** Android 8–11: resample a small live layer on the GPU, without copying screen pixels to the CPU. */
@Composable
private fun Modifier.legacyBackdrop(left: State<Float>, full: State<Float>, railOffset: Dp?): Modifier {
    val source = rememberGraphicsLayer()
    val low = rememberGraphicsLayer()
    return drawWithContent {
        if (size.minDimension < 1f || !drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            drawContent()
            return@drawWithContent
        }
        source.record { this@drawWithContent.drawContent() }
        drawLayer(source)
        val width = size.width
        val edge = railOffset?.let { (width + it.toPx()) / 2f + 10.dp.toPx() }
        val w = (width / 5.dp.toPx()).roundToInt().coerceAtLeast(1)
        val h = (size.height / 5.dp.toPx()).roundToInt().coerceAtLeast(1)
        low.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
        val global = focusRadiusFraction(full.value)
        val local = maxOf(global, focusRadiusFraction(left.value))
        low.alpha = local
        val sx = w / width
        val sy = h / size.height
        low.record(size = IntSize(w, h)) {
            scale(sx, sy, Offset.Zero) { drawLayer(source) }
            if (edge != null && local > global) {
                val white = com.foldledger.app.core.designsystem.GlassPalette.light
                val fade = Brush.horizontalGradient(listOf(white, white.copy(alpha = global / local)),
                    startX = (edge - 44.dp.toPx()) * sx, endX = edge * sx)
                drawRect(fade, blendMode = BlendMode.DstIn)
            }
        }
        scale(1f / sx, 1f / sy, Offset.Zero) { drawLayer(low) }
    }
}
