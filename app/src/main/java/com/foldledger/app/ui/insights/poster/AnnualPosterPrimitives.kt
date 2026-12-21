package com.foldledger.app.ui.insights.poster

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.foldledger.app.core.data.annual.AnnualDecorStyle
import com.foldledger.app.core.data.annual.AnnualPersonaTag
import com.foldledger.app.core.designsystem.AnnualPosterPalette
import com.foldledger.app.core.designsystem.AnnualPosterPalettes
import com.foldledger.app.core.model.MoneyFormatter
import java.time.LocalDate
import kotlin.math.cos
import kotlin.math.sin

internal object AnnualPosterPrimitives {
    const val POSTER_WIDTH = 1080

    fun drawFittedText(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        maxWidth: Float,
        textSize: Float,
        minTextSize: Float = textSize * 0.62f,
        color: Int,
        typeface: Typeface,
        align: Paint.Align = Paint.Align.LEFT,
        letterSpacing: Float = 0f
    ): Float {
        if (text.isEmpty() || maxWidth <= 4f) return 0f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.typeface = typeface
            this.textSize = textSize
            this.textAlign = align
            this.letterSpacing = letterSpacing
        }
        var measured = paint.measureText(text)
        if (measured > maxWidth) {
            val scaled = (textSize * (maxWidth / measured)).coerceAtLeast(minTextSize)
            paint.textSize = scaled
            measured = paint.measureText(text)
        }
        val finalStr = if (measured > maxWidth) ellipsize(text, paint, maxWidth) else text
        canvas.drawText(finalStr, x, y, paint)
        return paint.measureText(finalStr)
    }

    fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        val ellipsis = "…"
        val ellW = paint.measureText(ellipsis)
        if (ellW >= maxWidth) return ""
        var end = text.length
        while (end > 1 && paint.measureText(text, 0, end) + ellW > maxWidth) {
            end--
        }
        return text.substring(0, end) + ellipsis
    }

    fun drawEditorialMoney(
        canvas: Canvas,
        amountMinor: Long,
        x: Float,
        baselineY: Float,
        maxWidth: Float,
        integerSize: Float,
        mainColor: Int,
        decimalColor: Int,
        typefaces: PosterTypefaces
    ) {
        val formatted = MoneyFormatter.formatDisplay(amountMinor) // e.g. ¥12,345.67
        val symbol = if (formatted.startsWith("-¥")) "-¥" else "¥"
        val body = formatted.removePrefix("-¥").removePrefix("¥")
        val dotIdx = body.indexOf('.')
        val intPart = if (dotIdx >= 0) body.substring(0, dotIdx) else body
        val decPart = if (dotIdx >= 0) body.substring(dotIdx) else ""

        val symPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = typefaces.numericBold
            color = mainColor
        }
        val intPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = typefaces.numericBold
            color = mainColor
        }
        val decPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = typefaces.numericBold
            color = decimalColor
        }

        var scale = 1f
        fun applySizes(s: Float) {
            symPaint.textSize = integerSize * 0.54f * s
            intPaint.textSize = integerSize * s
            decPaint.textSize = integerSize * 0.54f * s
        }
        applySizes(1f)
        val totalW = symPaint.measureText(symbol) + 6f + intPaint.measureText(intPart) + decPaint.measureText(decPart)
        if (totalW > maxWidth && totalW > 1f) {
            scale = (maxWidth / totalW).coerceAtLeast(0.45f)
            applySizes(scale)
        }

        var curX = x
        canvas.drawText(symbol, curX, baselineY, symPaint)
        curX += symPaint.measureText(symbol) + 6f * scale
        canvas.drawText(intPart, curX, baselineY, intPaint)
        curX += intPaint.measureText(intPart)
        if (decPart.isNotEmpty()) {
            canvas.drawText(decPart, curX, baselineY, decPaint)
        }
    }

    fun wrapLines(text: String, paint: Paint, maxWidth: Float, maxLines: Int): List<String> {
        if (text.isBlank()) return emptyList()
        val lines = mutableListOf<String>()
        var start = 0
        val len = text.length
        while (start < len && lines.size < maxLines) {
            var end = start + 1
            while (end <= len && paint.measureText(text, start, end) <= maxWidth) {
                end++
            }
            var lineEnd = (end - 1).coerceAtLeast(start + 1)
            if (lines.size == maxLines - 1 && lineEnd < len) {
                lines += ellipsize(text.substring(start), paint, maxWidth)
                break
            } else {
                lines += text.substring(start, lineEnd)
                start = lineEnd
            }
        }
        return lines
    }

    fun drawWrappedText(
        canvas: Canvas,
        text: String,
        x: Float,
        firstBaselineY: Float,
        maxWidth: Float,
        lineHeight: Float,
        maxLines: Int,
        textSize: Float,
        color: Int,
        typeface: Typeface
    ): Float {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.typeface = typeface
            this.textSize = textSize
        }
        val lines = wrapLines(text, paint, maxWidth, maxLines)
        lines.forEachIndexed { idx, line ->
            canvas.drawText(line, x, firstBaselineY + idx * lineHeight, paint)
        }
        return firstBaselineY + (lines.size - 1).coerceAtLeast(0) * lineHeight
    }

    fun drawCard(
        canvas: Canvas,
        rect: RectF,
        radius: Float,
        fillColor: Int,
        strokeColor: Int? = null,
        strokeWidth: Float = 2f
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = fillColor
        }
        canvas.drawRoundRect(rect, radius, radius, paint)
        if (strokeColor != null && strokeWidth > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = strokeWidth
            paint.color = strokeColor
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }

    fun drawDotMatrix(canvas: Canvas, width: Int, height: Int, color: Int, spacing: Float = 36f, radius: Float = 2.1f) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        var y = spacing
        while (y < height - spacing) {
            var x = spacing
            while (x < width - spacing) {
                canvas.drawCircle(x, y, radius, paint)
                x += spacing
            }
            y += spacing
        }
    }

    fun drawSparkle(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int) {
        val path = Path()
        val inner = radius * 0.26f
        for (i in 0 until 8) {
            val r = if (i % 2 == 0) radius else inner
            val angle = Math.toRadians((i * 45.0) - 90.0)
            val px = cx + (r * cos(angle)).toFloat()
            val py = cy + (r * sin(angle)).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        canvas.drawPath(path, paint)
    }

    fun drawVisualSticker(
        canvas: Canvas,
        tag: AnnualPersonaTag,
        rect: RectF,
        angleDeg: Float,
        palette: AnnualPosterPalette,
        typefaces: PosterTypefaces,
        icons: AnnualPosterIconLoader,
        compact: Boolean = false
    ) {
        val tone = AnnualPosterPalettes.stickerTone(tag.tone.name, palette.isDark)
        val radius = if (compact) 28f else 36f
        canvas.save()
        if (angleDeg != 0f) {
            canvas.rotate(angleDeg, rect.centerX(), rect.centerY())
        }
        // 柔和贴纸阴影垫层
        val shadowRect = RectF(rect.left, rect.top + 6f, rect.right, rect.bottom + 6f)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.stickerShadow
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint)

        // 外白/暗边贴纸衬底
        val outerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.stickerBorder
            style = Paint.Style.FILL
        }
        val outerRect = RectF(rect.left - 4f, rect.top - 4f, rect.right + 4f, rect.bottom + 4f)
        canvas.drawRoundRect(outerRect, radius + 3f, radius + 3f, outerBorder)

        drawCard(canvas, rect, radius, tone.fill, tone.stroke, strokeWidth = if (compact) 2.5f else 3.2f)

        val iconSide = if (compact) (rect.height() * 0.62f) else (rect.height() * 0.64f)
        val padX = if (compact) 20f else 26f
        val iconRect = RectF(
            rect.left + padX,
            rect.centerY() - iconSide / 2f,
            rect.left + padX + iconSide,
            rect.centerY() + iconSide / 2f
        )
        // 图标柔和衬垫圆
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tone.badgeBg }
        canvas.drawRoundRect(
            RectF(iconRect.left - 6f, iconRect.top - 6f, iconRect.right + 6f, iconRect.bottom + 6f),
            22f, 22f, badgePaint
        )
        icons.drawIconOrBadge(canvas, tag.iconKey, tag.title, iconRect, palette, typefaces)

        val textLeft = iconRect.right + (if (compact) 18f else 24f)
        val maxTextW = (rect.right - padX - textLeft).coerceAtLeast(40f)
        val titleSize = if (compact) 31f else 38f
        drawFittedText(
            canvas = canvas,
            text = tag.title,
            x = textLeft,
            y = rect.centerY() + (titleSize * 0.34f),
            maxWidth = maxTextW,
            textSize = titleSize,
            color = tone.titleInk,
            typeface = typefaces.bold
        )
        canvas.restore()
    }

    fun drawDashedDivider(canvas: Canvas, left: Float, right: Float, y: Float, color: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
            pathEffect = DashPathEffect(floatArrayOf(12f, 10f), 0f)
        }
        val path = Path().apply {
            moveTo(left, y)
            lineTo(right, y)
        }
        canvas.drawPath(path, paint)
    }

    fun drawBillioFooter(
        canvas: Canvas,
        yTop: Float,
        year: Int,
        through: LocalDate,
        decorStyle: AnnualDecorStyle,
        palette: AnnualPosterPalette,
        typefaces: PosterTypefaces,
        logoBitmap: android.graphics.Bitmap?
    ) {
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.gridLine
            strokeWidth = 2f
        }
        canvas.drawLine(64f, yTop, POSTER_WIDTH - 64f, yTop, linePaint)

        val logoSize = 48f
        val cy = yTop + 50f
        if (logoBitmap != null && !logoBitmap.isRecycled) {
            val rect = RectF(64f, cy - logoSize / 2f, 64f + logoSize, cy + logoSize / 2f)
            canvas.drawBitmap(logoBitmap, null, rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }
        val textX = if (logoBitmap != null) 128f else 64f
        drawFittedText(
            canvas = canvas,
            text = "Billio · $year",
            x = textX,
            y = cy + 9f,
            maxWidth = 420f,
            textSize = 26f,
            color = palette.primaryInk,
            typeface = typefaces.bold
        )
        if (decorStyle == AnnualDecorStyle.LIVELY) {
            drawSparkle(canvas, POSTER_WIDTH - 88f, cy, 15f, palette.accentGold)
        }
    }
}
