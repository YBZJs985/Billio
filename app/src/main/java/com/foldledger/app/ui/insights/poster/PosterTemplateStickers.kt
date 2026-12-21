package com.foldledger.app.ui.insights.poster

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.foldledger.app.core.data.annual.AnnualDecorStyle
import com.foldledger.app.core.data.annual.AnnualPersonaTag
import com.foldledger.app.core.data.annual.AnnualPosterConfig
import com.foldledger.app.core.data.annual.AnnualPosterDataBlock
import com.foldledger.app.core.data.annual.AnnualSampleTier
import com.foldledger.app.core.data.annual.AnnualSemanticProfile
import com.foldledger.app.core.designsystem.AnnualPosterPalette
import com.foldledger.app.core.model.MoneyFormatter
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * 模板三：《贴纸手账 · Stickers》
 * 微点阵手账画布 + 错落微倾角 3D 视觉贴纸墙 + 两侧半圆齿孔撕纸年度票根（Ticket Stub）。
 */
internal object PosterTemplateStickers {

    private val stickerAngles = floatArrayOf(-3.2f, 2.6f, -2.1f, 3.0f, -1.6f)

    fun render(
        profile: AnnualSemanticProfile,
        through: LocalDate,
        selectedTags: List<AnnualPersonaTag>,
        config: AnnualPosterConfig,
        palette: AnnualPosterPalette,
        typefaces: PosterTypefaces,
        icons: AnnualPosterIconLoader,
        logoBitmap: Bitmap?
    ): Bitmap {
        val w = AnnualPosterPrimitives.POSTER_WIDTH
        val hide = config.hideSensitiveAmounts
        val showQuote = AnnualPosterDataBlock.EDITORIAL_QUOTE in config.enabledBlocks
        val showCats = AnnualPosterDataBlock.TOP_CATEGORIES in config.enabledBlocks && profile.topByAmount.isNotEmpty()

        val boardRows = when {
            selectedTags.isEmpty() -> 1
            selectedTags.size <= 2 -> selectedTags.size
            selectedTags.size <= 4 -> 2
            else -> 3
        }
        val boardHeight = when (boardRows) {
            1 -> 240f
            2 -> 372f
            else -> 524f
        }
        var ticketHeight = 360f
        if (showCats) ticketHeight += 146f
        if (showQuote) ticketHeight += 150f

        val estHeight = (290f + boardHeight + 44f + ticketHeight + 148f).toInt().coerceAtLeast(1480)
        val bitmap = Bitmap.createBitmap(w, estHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(palette.canvasBg)

        // 手账微点阵背景（克制不抢戏）
        AnnualPosterPrimitives.drawDotMatrix(
            canvas = canvas,
            width = w,
            height = estHeight,
            color = palette.dotPattern,
            spacing = if (config.decorStyle == AnnualDecorStyle.LIVELY) 34f else 44f,
            radius = 2.0f
        )

        // 顶部手账贴带标题区
        var y = 68f
        canvas.save()
        canvas.rotate(-1.4f, 210f, y + 28f)
        val tapeRect = RectF(64f, y, 360f, y + 62f)
        AnnualPosterPrimitives.drawCard(canvas, tapeRect, 18f, palette.accentGold, palette.onAccentGold, 2.5f)
        AnnualPosterPrimitives.drawFittedText(
            canvas, "${profile.year} 年度贴纸", tapeRect.centerX(), y + 42f, 270f, 26f,
            color = palette.onAccentGold, typeface = typefaces.bold, align = Paint.Align.CENTER
        )
        canvas.restore()

        if (config.decorStyle == AnnualDecorStyle.LIVELY) {
            AnnualPosterPrimitives.drawSparkle(canvas, w - 104f, y + 26f, 22f, palette.accentGold)
            AnnualPosterPrimitives.drawSparkle(canvas, w - 148f, y + 52f, 12f, palette.primaryInk)
        }

        y += 126f
        AnnualPosterPrimitives.drawFittedText(
            canvas, "${profile.year} 年度生活贴纸", 64f, y, 760f, 64f,
            color = palette.primaryInk, typeface = typefaces.bold
        )
        AnnualPosterPrimitives.drawFittedText(
            canvas, profile.personaHeadline, 64f, y + 48f, 920f, 28f,
            color = palette.secondaryInk, typeface = typefaces.medium
        )
        y += 88f

        // 贴纸拼贴画板区
        drawStickerCollage(
            canvas = canvas,
            topY = y,
            boardHeight = boardHeight,
            tags = selectedTags,
            profile = profile,
            decorStyle = config.decorStyle,
            palette = palette,
            typefaces = typefaces,
            icons = icons
        )
        y += boardHeight + 36f

        // 下半部：带两侧半圆齿孔与虚线撕裂线的精致票根卡 (Ticket Stub)
        val ticketRect = RectF(64f, y, w - 64f, y + ticketHeight)
        AnnualPosterPrimitives.drawCard(canvas, ticketRect, 40f, palette.cardSurface, palette.cardBorder, 2.5f)

        val notchY = y + 216f
        // 撕裂虚线
        AnnualPosterPrimitives.drawDashedDivider(canvas, 98f, w - 98f, notchY, palette.gridLine)
        // 左右两侧半圆撕纸齿孔（用画布底色盖出真实凹口）
        val punchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.canvasBg }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.cardBorder
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        canvas.drawCircle(64f, notchY, 22f, punchPaint)
        canvas.drawCircle(w - 64f, notchY, 22f, punchPaint)
        canvas.drawArc(RectF(42f, notchY - 22f, 86f, notchY + 22f), -90f, 180f, false, borderPaint)
        canvas.drawArc(RectF(w - 86f, notchY - 22f, w - 42f, notchY + 22f), 90f, 180f, false, borderPaint)
        // 掩去外边缘多余弧线
        canvas.drawRect(36f, notchY - 26f, 63f, notchY + 26f, punchPaint)
        canvas.drawRect(w - 63f, notchY - 26f, w - 36f, notchY + 26f, punchPaint)

        // 票根上半部：三格浓缩关键读数
        AnnualPosterPrimitives.drawFittedText(
            canvas, "年度票根", 104f, y + 54f, 420f, 24f,
            color = palette.secondaryInk, typeface = typefaces.bold
        )

        if (profile.sampleTier == AnnualSampleTier.EMPTY) {
            AnnualPosterPrimitives.drawFittedText(
                canvas, "尚无消费账单记录 · 期待你的第一枚生活贴纸", 104f, y + 138f, 840f, 34f,
                color = palette.primaryInk, typeface = typefaces.bold
            )
        } else {
            val colW = (w - 208f) / 3f
            val m1Label = if (hide) "全年记录笔数" else "年度净消费"
            val m1Value = if (hide) "${profile.expenseTxCount} 笔" else MoneyFormatter.formatDisplay(profile.totalNetExpenseMinor)

            val m2Label = "活跃 / 留白"
            val m2Value = "${profile.activeDays} / ${profile.quietDays} 天"

            val topCat = profile.topByAmount.firstOrNull()
            val m3Label = if (topCat != null) "头号流向" else "峰值月份"
            val m3Value = if (topCat != null) {
                "${topCat.name} ${(topCat.amountShare * 100).roundToInt()}%"
            } else {
                profile.peakMonth?.let { "${it}月" } ?: "—"
            }

            listOf(m1Label to m1Value, m2Label to m2Value, m3Label to m3Value).forEachIndexed { idx, (lbl, v) ->
                val cx = 104f + idx * colW
                AnnualPosterPrimitives.drawFittedText(
                    canvas, lbl, cx, y + 106f, colW - 20f, 21f,
                    color = palette.secondaryInk, typeface = typefaces.medium
                )
                AnnualPosterPrimitives.drawFittedText(
                    canvas, v, cx, y + 162f, colW - 24f, 38f,
                    color = palette.primaryInk, typeface = typefaces.numericBold
                )
            }
        }

        // 票根下半部：代表分类图标列 + 年度语录 + 几何条码装饰
        var innerY = notchY + 52f
        if (showCats) {
            val cats = profile.topByAmount.take(3)
            val cW = (w - 208f) / cats.size.coerceAtLeast(1)
            cats.forEachIndexed { idx, cat ->
                val lx = 104f + idx * cW
                val ir = RectF(lx, innerY - 10f, lx + 56f, innerY + 46f)
                icons.drawIconOrBadge(canvas, cat.iconKey, cat.name, ir, palette, typefaces)
                AnnualPosterPrimitives.drawFittedText(
                    canvas, cat.name, lx + 70f, innerY + 14f, cW - 86f, 25f,
                    color = palette.primaryInk, typeface = typefaces.bold
                )
                val sub = if (hide) "${cat.txCount}笔 · ${(cat.amountShare * 100).roundToInt()}%"
                else MoneyFormatter.formatDisplay(cat.netMinor)
                AnnualPosterPrimitives.drawFittedText(
                    canvas, sub, lx + 70f, innerY + 44f, cW - 86f, 21f,
                    color = palette.secondaryInk, typeface = typefaces.numericBold
                )
            }
            innerY += 106f
            canvas.drawLine(104f, innerY - 22f, w - 104f, innerY - 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.gridLine
                strokeWidth = 1.8f
            })
        }

        if (showQuote) {
            val quoteText = PosterTemplateEditorial.sanitizeQuoteForPrivacy(profile.editorialQuote, hide)
            AnnualPosterPrimitives.drawWrappedText(
                canvas = canvas,
                text = "“$quoteText”",
                x = 104f,
                firstBaselineY = innerY + 26f,
                maxWidth = w - 208f,
                lineHeight = 40f,
                maxLines = 2,
                textSize = 26f,
                color = palette.primaryInk,
                typeface = typefaces.medium
            )
        }

        // 票根底端精致几何条形刻度
        drawBarcodeAccent(canvas, 104f, ticketRect.bottom - 52f, w - 208f, 22f, palette.mutedInk)

        AnnualPosterPrimitives.drawBillioFooter(
            canvas = canvas,
            yTop = (estHeight - 122).toFloat().coerceAtLeast(ticketRect.bottom + 18f),
            year = profile.year,
            through = through,
            decorStyle = config.decorStyle,
            palette = palette,
            typefaces = typefaces,
            logoBitmap = logoBitmap
        )
        return bitmap
    }

    private fun drawStickerCollage(
        canvas: Canvas,
        topY: Float,
        boardHeight: Float,
        tags: List<AnnualPersonaTag>,
        profile: AnnualSemanticProfile,
        decorStyle: AnnualDecorStyle,
        palette: AnnualPosterPalette,
        typefaces: PosterTypefaces,
        icons: AnnualPosterIconLoader
    ) {
        val w = AnnualPosterPrimitives.POSTER_WIDTH
        if (tags.isEmpty()) {
            // 空标签或用户手动全隐藏时：展示大型中心主题印章贴纸
            val fallbackRect = RectF(130f, topY + 34f, w - 130f, topY + boardHeight - 34f)
            val iconKey = profile.topByAmount.firstOrNull()?.iconKey ?: "book"
            val dummyTag = AnnualPersonaTag(
                id = "archive",
                title = if (profile.sampleTier == AnnualSampleTier.EMPTY) "${profile.year} 空白手账" else "${profile.year} 生活原片",
                badgeCode = "BILLIO ORIGINAL",
                group = com.foldledger.app.core.data.annual.AnnualTagGroup.TEMPORAL,
                iconKey = iconKey,
                tone = com.foldledger.app.core.data.annual.AnnualStickerTone.GOLD,
                priority = 100,
                confidence = 100,
                reasonTitle = "",
                reasonDetail = "",
                metricBadge = "${profile.expenseTxCount} RECORDS"
            )
            AnnualPosterPrimitives.drawVisualSticker(canvas, dummyTag, fallbackRect, -1.5f, palette, typefaces, icons)
            return
        }

        val list = tags.take(5)
        when (list.size) {
            1 -> {
                val r = RectF(110f, topY + 38f, w - 110f, topY + 196f)
                val angle = if (decorStyle == AnnualDecorStyle.LIVELY) -2.2f else 0f
                AnnualPosterPrimitives.drawVisualSticker(canvas, list[0], r, angle, palette, typefaces, icons)
            }
            2 -> {
                val r1 = RectF(76f, topY + 14f, w - 156f, topY + 158f)
                val r2 = RectF(156f, topY + 190f, w - 76f, topY + 334f)
                val a1 = if (decorStyle == AnnualDecorStyle.LIVELY) -2.5f else 0f
                val a2 = if (decorStyle == AnnualDecorStyle.LIVELY) 2.2f else 0f
                AnnualPosterPrimitives.drawVisualSticker(canvas, list[0], r1, a1, palette, typefaces, icons)
                AnnualPosterPrimitives.drawVisualSticker(canvas, list[1], r2, a2, palette, typefaces, icons)
            }
            3, 4 -> {
                val colW = (w - 128f - 28f) / 2f
                list.forEachIndexed { idx, tag ->
                    val col = idx % 2
                    val row = idx / 2
                    val isLastOdd = list.size == 3 && idx == 2
                    val left = if (isLastOdd) (w - (colW + 90f)) / 2f else 64f + col * (colW + 28f)
                    val right = if (isLastOdd) left + colW + 90f else left + colW
                    val top = topY + 16f + row * 176f
                    val angle = if (decorStyle == AnnualDecorStyle.LIVELY) stickerAngles[idx % stickerAngles.size] else 0f
                    AnnualPosterPrimitives.drawVisualSticker(
                        canvas, tag, RectF(left, top, right, top + 146f), angle, palette, typefaces, icons
                    )
                }
            }
            else -> {
                // 5 枚贴纸：2 + 2 + 1 居中压轴构图
                val colW = (w - 128f - 28f) / 2f
                list.forEachIndexed { idx, tag ->
                    val row = idx / 2
                    val col = idx % 2
                    val isFifth = idx == 4
                    val left = if (isFifth) (w - (colW + 110f)) / 2f else 64f + col * (colW + 28f)
                    val right = if (isFifth) left + colW + 110f else left + colW
                    val top = topY + 12f + row * 168f
                    val angle = if (decorStyle == AnnualDecorStyle.LIVELY) stickerAngles[idx % stickerAngles.size] else 0f
                    AnnualPosterPrimitives.drawVisualSticker(
                        canvas, tag, RectF(left, top, right, top + 142f), angle, palette, typefaces, icons
                    )
                }
            }
        }
    }

    private fun drawBarcodeAccent(canvas: Canvas, left: Float, top: Float, width: Float, height: Float, color: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            alpha = 95
        }
        val pattern = intArrayOf(4, 2, 6, 3, 2, 5, 2, 3, 6, 2, 4, 3, 5, 2, 2, 6)
        var x = left
        var i = 0
        while (x < left + width - 6f) {
            val barW = pattern[i % pattern.size].toFloat() * 2.2f
            val gapW = pattern[(i + 3) % pattern.size].toFloat() * 2.4f
            if (x + barW <= left + width) {
                canvas.drawRoundRect(RectF(x, top, x + barW, top + height), 2f, 2f, paint)
            }
            x += barW + gapW
            i++
        }
    }
}
