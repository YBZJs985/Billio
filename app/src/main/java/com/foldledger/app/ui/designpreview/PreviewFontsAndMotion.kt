package com.foldledger.app.ui.designpreview

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily

@Immutable
data class PreviewFontSet(
    val sans: FontFamily = FontFamily.SansSerif,
    val serif: FontFamily = FontFamily.Serif,
    val numeric: FontFamily = FontFamily.SansSerif
)

val LocalPreviewFontSet = staticCompositionLocalOf { PreviewFontSet() }

/**
 * M1.1 统一动效语言参数契约：
 * 快速、克制、不阻塞连续记账输入（无拖沓弹跳）。
 */
object FoldLedgerMotionTokens {
    const val KEY_PRESS_MS = 90
    const val SELECTION_MS = 150
    const val PANEL_TRANSITION_MS = 220
    const val POSTURE_REORG_MS = 280
    const val PRESS_SCALE_TARGET = 0.965f
}

/**
 * 轻量按压缩放触感反馈，适配数字按键与分类格。
 */
fun Modifier.tactilePressScale(
    interactionSource: MutableInteractionSource,
    targetScale: Float = FoldLedgerMotionTokens.PRESS_SCALE_TARGET
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) targetScale else 1f,
        animationSpec = tween(durationMillis = FoldLedgerMotionTokens.KEY_PRESS_MS),
        label = "tactile_press_scale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
