package com.foldledger.app.ui.designpreview.redesign

import android.graphics.BlurMaskFilter
import android.graphics.Paint as AndroidPaint
import com.foldledger.app.core.designsystem.FoldLedgerActionTokens
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * M1.1R 视觉规范 Token（以 NOD 概念为基准：浅灰画布 + 纯白连续内容区 + 亮暖黄交互焦点 + 局部克制轻拟态）。
 */
typealias RedesignTokens = com.foldledger.app.core.designsystem.FoldLedgerColors

/**
 * 极轻量的浮动胶囊投影，支持顶部双圆角或四角统一圆角，保证通透轻盈。
 */
fun Modifier.softFloatingShadow(
    cornerRadius: Dp,
    backgroundColor: Color,
    shadowColor: Color = Color(0x140E131D),
    elevationDp: Dp = 2.dp,
    blurDp: Dp = 8.dp,
    bottomCornerRadius: Dp = cornerRadius
): Modifier = drawWithCache {
    val top = cornerRadius.toPx()
    val bottom = bottomCornerRadius.toPx()
    val offset = elevationDp.toPx()
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = shadowColor.toArgb()
        maskFilter = BlurMaskFilter(blurDp.toPx().coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
    }
    val shadowPath = if (top == bottom) null else android.graphics.Path().apply {
        addRoundRect(0f, offset, size.width, size.height + offset,
            floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom), android.graphics.Path.Direction.CW)
    }
    val fillPath = if (top == bottom) null else Path().apply {
        addRoundRect(RoundRect(0f, 0f, size.width, size.height,
            CornerRadius(top), CornerRadius(top), CornerRadius(bottom), CornerRadius(bottom)))
    }
    onDrawBehind {
        drawIntoCanvas { canvas ->
            if (shadowPath == null) {
                canvas.nativeCanvas.drawRoundRect(0f, offset, size.width, size.height + offset, top, top, paint)
            } else {
                canvas.nativeCanvas.drawPath(shadowPath, paint)
            }
        }
        if (fillPath == null) drawRoundRect(color = backgroundColor, cornerRadius = CornerRadius(top))
        else drawPath(fillPath, color = backgroundColor)
    }
}
