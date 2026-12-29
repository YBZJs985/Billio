package com.foldledger.app.ui.ai

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import com.foldledger.app.core.designsystem.BloubAvatarTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors

/**
 * Native Compose static vector frame mirroring the unified Bloub 3.0 identity
 * (`squircle` + `sticker` + Billio gold). Used for:
 * 1) Graceful fallback when WebGL 2 is unavailable / not ready / errored.
 * 2) Static historical AI bubble avatars (keeping strictly 1 WebGL instance on screen).
 * 3) Compact 24~32dp entry/send icons without spinning up WebGL.
 */
@Composable
internal fun AgentAvatarStaticFrame(
    state: AgentAvatarState,
    size: Dp,
    modifier: Modifier = Modifier,
    themeDark: Boolean = FoldLedgerColors.isDark,
    simplified: Boolean = false,
) {
    Canvas(
        modifier = modifier
            .size(size)
            .testTag("agent_avatar_static_${state.wireName}")
    ) {
        drawBloubStaticFrame(
            state = state,
            isDark = themeDark,
            simplified = simplified,
        )
    }
}

/**
 * Compact static icon (24~32dp) for bookkeeping entry and send controls.
 * Shares the exact squircle + Billio gold identity without WebGL overhead.
 */
@Composable
internal fun AgentAvatarIcon(
    size: Dp = BloubAvatarTokens.actionIconSize,
    modifier: Modifier = Modifier,
    themeDark: Boolean = FoldLedgerColors.isDark,
    state: AgentAvatarState = AgentAvatarState.IDLE,
    sendIndicator: Boolean = false,
    tintOverride: Color? = null,
) {
    Canvas(modifier = modifier.size(size)) {
        drawBloubCompactIcon(
            isDark = themeDark,
            state = state,
            sendIndicator = sendIndicator,
            tintOverride = tintOverride,
        )
    }
}

internal fun DrawScope.drawBloubStaticFrame(
    state: AgentAvatarState = AgentAvatarState.IDLE,
    isDark: Boolean = FoldLedgerColors.isDark,
    simplified: Boolean = false,
) {
    val side = minOf(size.width, size.height)
    if (side <= 0f) return
    // Match Bloub 3.0's internal animation travel padding (~78% visible body diameter in the canvas).
    val visualRatio = if (simplified) 1f else 0.78f
    val drawSide = side * visualRatio
    val scaleFactor = drawSide / 240f
    val dx = (size.width - drawSide) / 2f
    val dy = (size.height - drawSide) / 2f
    val bodyColor = BloubAvatarTokens.body(isDark)
    val paperColor = BloubAvatarTokens.paper(isDark)
    val rimColor = BloubAvatarTokens.rim(isDark)
    val inkColor = BloubAvatarTokens.eyesInk

    withTransform({
        translate(dx, dy)
        scale(scaleFactor, scaleFactor, Offset.Zero)
    }) {
        if (!simplified) {
            // Subtle sticker cast shadow
            drawRoundRect(
                color = BloubAvatarTokens.stickerFoldShadow,
                topLeft = Offset(22f, 28f),
                size = Size(196f, 196f),
                cornerRadius = CornerRadius(64f, 64f),
            )
            // White die-cut sticker stock
            drawRoundRect(
                color = paperColor,
                topLeft = Offset(18f, 18f),
                size = Size(204f, 204f),
                cornerRadius = CornerRadius(68f, 68f),
            )
            drawRoundRect(
                color = rimColor,
                topLeft = Offset(18f, 18f),
                size = Size(204f, 204f),
                cornerRadius = CornerRadius(68f, 68f),
                style = Stroke(width = 3f),
            )
        }

        // Main squircle body matching Bloub 3.0 `squircle` proportions
        val bodyInset = if (simplified) 16f else 31f
        val bodySize = 240f - bodyInset * 2f
        val bodyRadius = if (simplified) 66f else 56f
        drawRoundRect(
            color = bodyColor,
            topLeft = Offset(bodyInset, bodyInset),
            size = Size(bodySize, bodySize),
            cornerRadius = CornerRadius(bodyRadius, bodyRadius),
        )

        if (!simplified) {
            // Soft top-left sticker sheen
            drawRoundRect(
                color = BloubAvatarTokens.stickerHighlight,
                topLeft = Offset(bodyInset + 10f, bodyInset + 10f),
                size = Size(bodySize * 0.42f, bodySize * 0.14f),
                cornerRadius = CornerRadius(18f, 18f),
            )
            // Signature 35-degree folded sticker corner at bottom-right
            val fold = Path().apply {
                moveTo(166f, 208f)
                lineTo(208f, 166f)
                quadraticTo(206f, 198f, 166f, 208f)
                close()
            }
            drawPath(fold, BloubAvatarTokens.stickerFoldShadow)
            val flap = Path().apply {
                moveTo(164f, 204f)
                quadraticTo(176f, 174f, 204f, 164f)
                quadraticTo(192f, 192f, 164f, 204f)
                close()
            }
            drawPath(flap, paperColor)
            drawPath(flap, rimColor, style = Stroke(width = 2.4f, join = StrokeJoin.Round))
        }

        drawBloubFace(state = state, ink = inkColor, simplified = simplified)
    }
}

internal fun DrawScope.drawBloubCompactIcon(
    isDark: Boolean = FoldLedgerColors.isDark,
    state: AgentAvatarState = AgentAvatarState.IDLE,
    sendIndicator: Boolean = false,
    tintOverride: Color? = null,
) {
    val side = minOf(size.width, size.height)
    if (side <= 0f) return
    val scaleFactor = side / 240f
    val dx = (size.width - side) / 2f
    val dy = (size.height - side) / 2f
    val bodyColor = tintOverride ?: BloubAvatarTokens.body(isDark)
    val inkColor = BloubAvatarTokens.eyesInk

    withTransform({
        translate(dx, dy)
        scale(scaleFactor, scaleFactor, Offset.Zero)
    }) {
        drawRoundRect(
            color = bodyColor,
            topLeft = Offset(20f, 20f),
            size = Size(200f, 200f),
            cornerRadius = CornerRadius(66f, 66f),
        )
        if (sendIndicator) {
            // Compact eyes slightly lifted + crisp upward send chevron below
            drawCapsuleEye(centerX = 92f, centerY = 92f, halfW = 11f, halfH = 18f, color = inkColor)
            drawCapsuleEye(centerX = 148f, centerY = 92f, halfW = 11f, halfH = 18f, color = inkColor)
            val arrow = Path().apply {
                moveTo(120f, 174f)
                lineTo(120f, 126f)
                moveTo(96f, 146f)
                lineTo(120f, 124f)
                lineTo(144f, 146f)
            }
            drawPath(
                path = arrow,
                color = inkColor,
                style = Stroke(width = 16f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        } else {
            drawBloubFace(state = state, ink = inkColor, simplified = true)
        }
    }
}

private fun DrawScope.drawBloubFace(
    state: AgentAvatarState,
    ink: Color,
    simplified: Boolean,
) {
    when (state) {
        AgentAvatarState.IDLE -> {
            val h = if (simplified) 25f else 22f
            val w = if (simplified) 13.5f else 12f
            drawCapsuleEye(92f, 118f, w, h, ink)
            drawCapsuleEye(148f, 118f, w, h, ink)
        }

        AgentAvatarState.THINK -> {
            // Looking up-right as in Bloub `think` representative pose
            drawCapsuleEye(102f, 100f, 11.5f, 20f, ink)
            drawCapsuleEye(154f, 96f, 11.5f, 18f, ink)
        }

        AgentAvatarState.SPEAK -> {
            // Expressive open eyes slightly wider and taller
            drawCapsuleEye(90f, 114f, 13f, 25f, ink)
            drawCapsuleEye(150f, 114f, 13f, 25f, ink)
        }

        AgentAvatarState.WORK -> {
            // Focused scanning eyes narrowed horizontally
            drawCapsuleEye(92f, 118f, 16f, 10f, ink)
            drawCapsuleEye(148f, 118f, 16f, 10f, ink)
        }

        AgentAvatarState.SLEEP -> {
            // Closed resting arcs
            val leftArc = Path().apply {
                moveTo(74f, 122f)
                quadraticTo(92f, 136f, 110f, 122f)
            }
            val rightArc = Path().apply {
                moveTo(130f, 122f)
                quadraticTo(148f, 136f, 166f, 122f)
            }
            val stroke = Stroke(width = 13f, cap = StrokeCap.Round)
            drawPath(leftArc, ink, style = stroke)
            drawPath(rightArc, ink, style = stroke)
        }
    }
}

private fun DrawScope.drawCapsuleEye(
    centerX: Float,
    centerY: Float,
    halfW: Float,
    halfH: Float,
    color: Color,
) {
    val radius = minOf(halfW, halfH)
    val path = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(centerX - halfW, centerY - halfH, centerX + halfW, centerY + halfH),
                cornerRadius = CornerRadius(radius, radius),
            )
        )
    }
    drawPath(path, color)
}
