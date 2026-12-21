package com.foldledger.app.ui.designpreview

import android.graphics.BlurMaskFilter
import android.graphics.Paint as AndroidPaint
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 轻拟态与精密材质绘制原语（用于 M1.1 三套视觉方案探索）。
 * 避免使用 Material3 默认厚重 shadowElevation 产生脏灰影，改用可控柔光、微高光边缘与细微内凹槽。
 */
fun Modifier.tactileRaised(
    cornerRadius: Dp,
    backgroundColor: Color,
    lightShadowColor: Color = Color.White.copy(alpha = 0.78f),
    darkShadowColor: Color = Color(0x223A2E24),
    topHighlightBorderColor: Color = Color.White.copy(alpha = 0.65f),
    borderColor: Color = Color(0x143A2E24),
    elevationDp: Dp = 3.dp,
    blurRadiusDp: Dp = 7.dp
): Modifier = this.drawBehind {
    val radiusPx = cornerRadius.toPx()
    val offsetPx = elevationDp.toPx()
    val blurPx = blurRadiusDp.toPx().coerceAtLeast(1f)

    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas

        val darkPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = darkShadowColor.toArgb()
            maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
        }
        native.drawRoundRect(
            offsetPx * 0.85f,
            offsetPx,
            size.width + offsetPx * 0.85f,
            size.height + offsetPx,
            radiusPx,
            radiusPx,
            darkPaint
        )

        val lightPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = lightShadowColor.toArgb()
            maskFilter = BlurMaskFilter(blurPx * 0.85f, BlurMaskFilter.Blur.NORMAL)
        }
        native.drawRoundRect(
            -offsetPx * 0.7f,
            -offsetPx * 0.75f,
            size.width - offsetPx * 0.7f,
            size.height - offsetPx * 0.75f,
            radiusPx,
            radiusPx,
            lightPaint
        )
    }

    drawRoundRect(
        color = backgroundColor,
        cornerRadius = CornerRadius(radiusPx, radiusPx)
    )

    val strokePx = 0.8.dp.toPx()
    drawRoundRect(
        color = borderColor,
        topLeft = Offset(strokePx / 2f, strokePx / 2f),
        size = Size(size.width - strokePx, size.height - strokePx),
        cornerRadius = CornerRadius(radiusPx, radiusPx),
        style = Stroke(width = strokePx)
    )

    val inset = (radiusPx * 0.45f).coerceAtMost(size.width * 0.18f)
    if (size.width > inset * 2f) {
        drawLine(
            color = topHighlightBorderColor,
            start = Offset(inset, strokePx),
            end = Offset(size.width - inset, strokePx),
            strokeWidth = 1.dp.toPx()
        )
    }
}

fun Modifier.tactileRecessed(
    cornerRadius: Dp,
    backgroundColor: Color,
    topInnerShadowColor: Color = Color(0x183A2E24),
    bottomInnerHighlightColor: Color = Color.White.copy(alpha = 0.72f),
    borderColor: Color = Color(0x163A2E24)
): Modifier = this.drawBehind {
    val radiusPx = cornerRadius.toPx()
    val roundRect = androidx.compose.ui.geometry.RoundRect(
        left = 0f,
        top = 0f,
        right = size.width,
        bottom = size.height,
        cornerRadius = CornerRadius(radiusPx, radiusPx)
    )
    val clipPath = androidx.compose.ui.graphics.Path().apply { addRoundRect(roundRect) }

    drawRoundRect(
        color = backgroundColor,
        cornerRadius = CornerRadius(radiusPx, radiusPx)
    )

    drawIntoCanvas { canvas ->
        canvas.save()
        canvas.clipPath(clipPath)
        val topShadowH = 6.dp.toPx().coerceAtMost(size.height * 0.35f)
        drawRect(
            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                colors = listOf(topInnerShadowColor, Color.Transparent),
                startY = 0f,
                endY = topShadowH
            ),
            size = Size(size.width, topShadowH)
        )
        val bottomHighlightH = 3.dp.toPx().coerceAtMost(size.height * 0.2f)
        drawRect(
            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                colors = listOf(Color.Transparent, bottomInnerHighlightColor),
                startY = size.height - bottomHighlightH,
                endY = size.height
            ),
            topLeft = Offset(0f, size.height - bottomHighlightH),
            size = Size(size.width, bottomHighlightH)
        )
        canvas.restore()
    }

    val strokePx = 0.8.dp.toPx()
    drawRoundRect(
        color = borderColor,
        topLeft = Offset(strokePx / 2f, strokePx / 2f),
        size = Size(size.width - strokePx, size.height - strokePx),
        cornerRadius = CornerRadius(radiusPx, radiusPx),
        style = Stroke(width = strokePx)
    )
}

fun Modifier.precisionSurface(
    cornerRadius: Dp,
    backgroundColor: Color,
    borderColor: Color = Color(0xFFD6DCE2),
    topBevelHighlightColor: Color = Color.White.copy(alpha = 0.85f),
    shadowColor: Color = Color(0x120F172A),
    elevationDp: Dp = 1.5.dp
): Modifier = this.drawBehind {
    val radiusPx = cornerRadius.toPx()
    val offsetPx = elevationDp.toPx()

    if (offsetPx > 0f && shadowColor.alpha > 0f) {
        drawIntoCanvas { canvas ->
            val shadowPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = shadowColor.toArgb()
                maskFilter = BlurMaskFilter(3.5.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.nativeCanvas.drawRoundRect(
                0f,
                offsetPx,
                size.width,
                size.height + offsetPx,
                radiusPx,
                radiusPx,
                shadowPaint
            )
        }
    }

    drawRoundRect(
        color = backgroundColor,
        cornerRadius = CornerRadius(radiusPx, radiusPx)
    )

    val strokePx = 0.75.dp.toPx()
    drawRoundRect(
        color = borderColor,
        topLeft = Offset(strokePx / 2f, strokePx / 2f),
        size = Size(size.width - strokePx, size.height - strokePx),
        cornerRadius = CornerRadius(radiusPx, radiusPx),
        style = Stroke(width = strokePx)
    )

    val inset = (radiusPx * 0.45f).coerceAtMost(size.width * 0.16f)
    if (size.width > inset * 2f) {
        drawLine(
            color = topBevelHighlightColor,
            start = Offset(inset, strokePx),
            end = Offset(size.width - inset, strokePx),
            strokeWidth = 0.8.dp.toPx()
        )
    }
}

fun Modifier.editorialCardSurface(
    cornerRadius: Dp,
    backgroundColor: Color,
    hairlineBorderColor: Color = Color(0xFFDFD9CE),
    subtleShadowColor: Color = Color(0x0F1C1917)
): Modifier = this.drawBehind {
    val radiusPx = cornerRadius.toPx()
    val offsetPx = 1.dp.toPx()

    drawIntoCanvas { canvas ->
        val shadowPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = subtleShadowColor.toArgb()
            maskFilter = BlurMaskFilter(3.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
        }
        canvas.nativeCanvas.drawRoundRect(
            0f,
            offsetPx,
            size.width,
            size.height + offsetPx,
            radiusPx,
            radiusPx,
            shadowPaint
        )
    }

    drawRoundRect(
        color = backgroundColor,
        cornerRadius = CornerRadius(radiusPx, radiusPx)
    )

    val strokePx = 0.75.dp.toPx()
    drawRoundRect(
        color = hairlineBorderColor,
        topLeft = Offset(strokePx / 2f, strokePx / 2f),
        size = Size(size.width - strokePx, size.height - strokePx),
        cornerRadius = CornerRadius(radiusPx, radiusPx),
        style = Stroke(width = strokePx)
    )
}
