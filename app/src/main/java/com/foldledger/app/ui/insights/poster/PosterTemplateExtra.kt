package com.foldledger.app.ui.insights.poster

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.foldledger.app.core.data.annual.AnnualDecorStyle
import com.foldledger.app.core.data.annual.AnnualPersonaTag
import com.foldledger.app.core.data.annual.AnnualPosterConfig
import com.foldledger.app.core.data.annual.AnnualPosterDataBlock
import com.foldledger.app.core.data.annual.AnnualSampleTier
import com.foldledger.app.core.data.annual.AnnualSemanticProfile
import com.foldledger.app.core.designsystem.AnnualPosterPalette
import com.foldledger.app.core.designsystem.AnnualPosterPalettes
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.ReportPoint
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * 模板四：《极简画廊 · Minimal Zen》
 * 大量呼吸留白 + 居中雕塑感年度数字 + 精致单行分类与极简性格标签。
 */
internal object PosterTemplateMinimalZen {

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
        val showCats = AnnualPosterDataBlock.TOP_CATEGORIES in config.enabledBlocks && profile.topByAmount.isNotEmpty()
        val showQuote = AnnualPosterDataBlock.EDITORIAL_QUOTE in config.enabledBlocks

        var estHeight = 960
        if (selectedTags.isNotEmpty()) estHeight += 150
        if (showCats) estHeight += 310
        if (showQuote) estHeight += 160
        estHeight = (estHeight + 140).coerceAtLeast(1500)

        val bitmap = Bitmap.createBitmap(w, estHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(palette.canvasBg)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.gridLine
            strokeWidth = 2f
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        // 顶部居中年份与大留白
        var y = 112f
        AnnualPosterPrimitives.drawFittedText(
            canvas, "${profile.year}", w / 2f, y, 360f, 44f,
            color = palette.mutedInk, typeface = typefaces.numericBold,
            align = Paint.Align.CENTER, letterSpacing = 0.20f
        )
        y += 56f

        // 居中代表 3D 主徽章
        val heroIconKey = selectedTags.firstOrNull()?.iconKey
            ?: profile.topByAmount.firstOrNull()?.iconKey
            ?: "book"
        val badgeSize = 216f
        val badgeRect = RectF(w / 2f - badgeSize / 2f, y, w / 2f + badgeSize / 2f, y + badgeSize)
        AnnualPosterPrimitives.drawCard(canvas, badgeRect, 64f, palette.cardSurface, palette.cardBorder, 2f)
        if (config.decorStyle == AnnualDecorStyle.LIVELY) {
            AnnualPosterPrimitives.drawSparkle(canvas, badgeRect.right + 22f, badgeRect.top + 32f, 20f, palette.accentGold)
        }
        icons.drawIconOrBadge(
            canvas, heroIconKey, profile.personaHeadline,
            RectF(badgeRect.left + 32f, badgeRect.top + 32f, badgeRect.right - 32f, badgeRect.bottom - 32f),
            palette, typefaces
        )
        y += badgeSize + 72f

        // 居中大标题（主性格或主题）
        val heroTitle = selectedTags.firstOrNull()?.title ?: profile.personaHeadline
        AnnualPosterPrimitives.drawFittedText(
            canvas, heroTitle, w / 2f, y, 860f, 68f,
            color = palette.primaryInk, typeface = typefaces.bold, align = Paint.Align.CENTER
        )
        y += 52f
        AnnualPosterPrimitives.drawFittedText(
            canvas, profile.personaHeadline, w / 2f, y, 820f, 28f,
            color = palette.secondaryInk, typeface = typefaces.medium, align = Paint.Align.CENTER
        )
        y += 66f

        // 极简短金线分割
        fillPaint.color = palette.accentGold
        canvas.drawRoundRect(RectF(w / 2f - 42f, y, w / 2f + 42f, y + 6f), 3f, 3f, fillPaint)
        y += 78f

        // 居中雕塑感大金额（或隐私笔数）
        if (profile.sampleTier != AnnualSampleTier.EMPTY) {
            if (!hide) {
                AnnualPosterPrimitives.drawFittedText(
                    canvas, "年度支出", w / 2f, y, 360f, 24f,
                    color = palette.mutedInk, typeface = typefaces.medium, align = Paint.Align.CENTER
                )
                y += 108f
                AnnualPosterPrimitives.drawFittedText(
                    canvas, MoneyFormatter.formatDisplay(profile.totalNetExpenseMinor),
                    w / 2f, y, 900f, 108f,
                    color = palette.primaryInk, typeface = typefaces.numericBold, align = Paint.Align.CENTER
                )
                y += 56f
                AnnualPosterPrimitives.drawFittedText(
                    canvas, "日均 ${MoneyFormatter.formatDisplay(profile.dailyAverageMinor)}  ·  ${profile.expenseTxCount} 笔  ·  ${profile.activeDays} 天",
                    w / 2f, y, 860f, 26f,
                    color = palette.secondaryInk, typeface = typefaces.medium, align = Paint.Align.CENTER
                )
            } else {
                AnnualPosterPrimitives.drawFittedText(
                    canvas, "${profile.expenseTxCount} 笔", w / 2f, y + 92f, 820f, 104f,
                    color = palette.primaryInk, typeface = typefaces.numericBold, align = Paint.Align.CENTER
                )
                y += 146f
                AnnualPosterPrimitives.drawFittedText(
                    canvas, "${profile.activeDays} 个活跃日  ·  ${profile.distinctPrimaryCategories} 个领域",
                    w / 2f, y, 820f, 26f,
                    color = palette.secondaryInk, typeface = typefaces.medium, align = Paint.Align.CENTER
                )
            }
        }
        y += 72f

        // 居中性格标签胶囊
        if (selectedTags.isNotEmpty()) {
            val pills = selectedTags.take(4)
            val gap = 16f
            val pillH = 62f
            val pillW = ((w - 160f - gap * (pills.size - 1)) / pills.size).coerceAtMost(240f)
            val totalW = pills.size * pillW + (pills.size - 1) * gap
            var px = (w - totalW) / 2f
            pills.forEach { tag ->
                val tone = AnnualPosterPalettes.stickerTone(tag.tone.name, palette.isDark)
                val r = RectF(px, y, px + pillW, y + pillH)
                AnnualPosterPrimitives.drawCard(canvas, r, 31f, tone.fill, tone.stroke, 2f)
                AnnualPosterPrimitives.drawFittedText(
                    canvas, tag.title, r.centerX(), r.centerY() + 10f, pillW - 28f, 25f,
                    color = tone.titleInk, typeface = typefaces.bold, align = Paint.Align.CENTER
                )
                px += pillW + gap
            }
            y += pillH + 64f
        }

        // Top 3 极简水平行
        if (showCats) {
            canvas.drawLine(96f, y, w - 96f, y, linePaint)
            y += 44f
            profile.topByAmount.take(3).forEach { cat ->
                val share = "${(cat.amountShare * 100f).roundToInt()}%"
                val rightText = if (hide) share else "${MoneyFormatter.formatDisplay(cat.netMinor)}  $share"
                AnnualPosterPrimitives.drawFittedText(
                    canvas, cat.name, 96f, y + 32f, 440f, 30f,
                    color = palette.primaryInk, typeface = typefaces.bold
                )
                AnnualPosterPrimitives.drawFittedText(
                    canvas, rightText, w - 96f, y + 32f, 440f, 28f,
                    color = palette.secondaryInk, typeface = typefaces.numericBold, align = Paint.Align.RIGHT
                )
                y += 74f
            }
            y += 16f
        }

        if (showQuote) {
            val quoteText = PosterTemplateEditorial.sanitizeQuoteForPrivacy(profile.editorialQuote, hide)
            AnnualPosterPrimitives.drawWrappedText(
                canvas = canvas,
                text = "“$quoteText”",
                x = 96f,
                firstBaselineY = y + 34f,
                maxWidth = w - 192f,
                lineHeight = 42f,
                maxLines = 3,
                textSize = 27f,
                color = palette.secondaryInk,
                typeface = typefaces.medium
            )
            y += 136f
        }

        AnnualPosterPrimitives.drawBillioFooter(
            canvas = canvas,
            yTop = (estHeight - 122).toFloat().coerceAtLeast(y + 16f),
            year = profile.year,
            through = through,
            decorStyle = config.decorStyle,
            palette = palette,
            typefaces = typefaces,
            logoBitmap = logoBitmap
        )
        return bitmap
    }
}

/**
 * 模板五：《便当方格 · Bento Grid》
 * 模块化高对比色块构图：曜石黑主卡 + 品牌黄焦点块 + 12月柱图卡 + 性格贴纸卡。
 */
internal object PosterTemplateBentoGrid {

    fun render(
        profile: AnnualSemanticProfile,
        monthlyPoints: List<ReportPoint>,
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
        val showMonthly = AnnualPosterDataBlock.MONTHLY_RHYTHM in config.enabledBlocks &&
            monthlyPoints.any { it.expense > 0L } && profile.sampleTier != AnnualSampleTier.EMPTY
        val showCats = AnnualPosterDataBlock.TOP_CATEGORIES in config.enabledBlocks && profile.topByAmount.isNotEmpty()
        val showQuote = AnnualPosterDataBlock.EDITORIAL_QUOTE in config.enabledBlocks

        var estHeight = 820
        if (showMonthly) estHeight += 280
        if (showCats) estHeight += 320
        if (selectedTags.isNotEmpty()) estHeight += 200
        if (showQuote) estHeight += 150
        estHeight = (estHeight + 140).coerceAtLeast(1520)

        val bitmap = Bitmap.createBitmap(w, estHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(palette.canvasBg)

        val gap = 22f
        val left = 56f
        val right = w - 56f
        val innerW = right - left
        var y = 64f

        // Row 1: 左侧曜石黑主卡 (62%) + 右侧品牌黄年份/图标卡 (38%)
        val row1H = 356f
        val col1W = innerW * 0.62f - gap / 2f
        val col2X = left + col1W + gap
        val col2W = right - col2X

        val darkHeroRect = RectF(left, y, left + col1W, y + row1H)
        AnnualPosterPrimitives.drawCard(
            canvas, darkHeroRect, 40f, palette.heroBannerBg,
            strokeColor = if (palette.isDark) palette.cardBorder else null, strokeWidth = 2f
        )
        AnnualPosterPrimitives.drawFittedText(
            canvas, "${profile.year} 年度总览", left + 36f, y + 66f, col1W - 72f, 26f,
            color = palette.accentGold, typeface = typefaces.bold
        )
        if (!hide && profile.sampleTier != AnnualSampleTier.EMPTY) {
            AnnualPosterPrimitives.drawEditorialMoney(
                canvas = canvas,
                amountMinor = profile.totalNetExpenseMinor,
                x = left + 36f,
                baselineY = y + 178f,
                maxWidth = col1W - 72f,
                integerSize = 72f,
                mainColor = palette.heroBannerInk,
                decimalColor = 0xFF9AA3B5.toInt(),
                typefaces = typefaces
            )
            AnnualPosterPrimitives.drawFittedText(
                canvas, "日均 ${MoneyFormatter.formatDisplay(profile.dailyAverageMinor)}",
                left + 36f, y + 244f, col1W - 72f, 25f,
                color = 0xFFC5CCD9.toInt(), typeface = typefaces.medium
            )
        } else {
            AnnualPosterPrimitives.drawFittedText(
                canvas, "${profile.expenseTxCount} 笔", left + 36f, y + 186f, col1W - 72f, 82f,
                color = palette.heroBannerInk, typeface = typefaces.numericBold
            )
            AnnualPosterPrimitives.drawFittedText(
                canvas, "${profile.activeDays} 个活跃消费日",
                left + 36f, y + 244f, col1W - 72f, 25f,
                color = 0xFFC5CCD9.toInt(), typeface = typefaces.medium
            )
        }
        AnnualPosterPrimitives.drawFittedText(
            canvas, profile.personaHeadline, left + 36f, y + 312f, col1W - 72f, 28f,
            color = palette.heroBannerInk, typeface = typefaces.bold
        )

        val yellowCardRect = RectF(col2X, y, right, y + row1H)
        AnnualPosterPrimitives.drawCard(canvas, yellowCardRect, 40f, palette.accentGold)
        val topIconKey = selectedTags.firstOrNull()?.iconKey ?: profile.topByAmount.firstOrNull()?.iconKey ?: "book"
        val iconSide = 144f
        icons.drawIconOrBadge(
            canvas, topIconKey, profile.personaHeadline,
            RectF(yellowCardRect.centerX() - iconSide / 2f, y + 48f, yellowCardRect.centerX() + iconSide / 2f, y + 48f + iconSide),
            palette, typefaces
        )
        AnnualPosterPrimitives.drawFittedText(
            canvas, selectedTags.firstOrNull()?.title ?: "年度主角",
            yellowCardRect.centerX(), y + 258f, col2W - 36f, 34f,
            color = palette.onAccentGold, typeface = typefaces.bold, align = Paint.Align.CENTER
        )
        AnnualPosterPrimitives.drawFittedText(
            canvas, "${profile.activeDays} 天记录",
            yellowCardRect.centerX(), y + 306f, col2W - 36f, 24f,
            color = palette.onAccentGold, typeface = typefaces.medium, align = Paint.Align.CENTER
        )
        y += row1H + gap

        // Row 2: 三枚关键 Bento 指标小方块
        val row2H = 166f
        val tileW = (innerW - gap * 2f) / 3f
        val m1 = if (profile.peakMonth != null) "${profile.peakMonth}月" else "—"
        val m2 = "${profile.longestStreakDays}天"
        val m3 = profile.topByAmount.firstOrNull()?.name ?: "均衡"
        val tiles = listOf(
            Triple("峰值月份", m1, if (!hide && profile.peakMonthMinor > 0L) MoneyFormatter.formatDisplay(profile.peakMonthMinor) else "高活跃月"),
            Triple("最长连续", m2, "${profile.expenseTxCount} 笔账单"),
            Triple("头号流向", m3, profile.topByAmount.firstOrNull()?.let { "${(it.amountShare * 100f).roundToInt()}%" } ?: "")
        )
        tiles.forEachIndexed { idx, (label, value, sub) ->
            val tx = left + idx * (tileW + gap)
            val rect = RectF(tx, y, tx + tileW, y + row2H)
            AnnualPosterPrimitives.drawCard(canvas, rect, 32f, palette.cardSurface, palette.cardBorder, 2f)
            AnnualPosterPrimitives.drawFittedText(
                canvas, label, tx + 26f, y + 46f, tileW - 52f, 22f,
                color = palette.mutedInk, typeface = typefaces.medium
            )
            AnnualPosterPrimitives.drawFittedText(
                canvas, value, tx + 26f, y + 106f, tileW - 52f, 44f,
                color = palette.primaryInk, typeface = typefaces.numericBold
            )
            if (sub.isNotBlank()) {
                AnnualPosterPrimitives.drawFittedText(
                    canvas, sub, tx + 26f, y + 140f, tileW - 52f, 20f,
                    color = palette.secondaryInk, typeface = typefaces.medium
                )
            }
        }
        y += row2H + gap

        // Row 3: 12个月节奏柱图卡
        if (showMonthly) {
            val chartH = 252f
            val chartRect = RectF(left, y, right, y + chartH)
            AnnualPosterPrimitives.drawCard(canvas, chartRect, 36f, palette.cardSurface, palette.cardBorder, 2f)
            AnnualPosterPrimitives.drawFittedText(
                canvas, "月度节律", left + 34f, y + 52f, 300f, 26f,
                color = palette.primaryInk, typeface = typefaces.bold
            )
            val maxVal = monthlyPoints.maxOfOrNull { it.expense }?.coerceAtLeast(1L) ?: 1L
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val barAreaLeft = left + 34f
            val barAreaRight = right - 34f
            val barSlot = (barAreaRight - barAreaLeft) / 12f
            val barW = (barSlot * 0.54f).coerceIn(22f, 46f)
            val barBottom = y + chartH - 54f
            val barMaxH = 122f
            for (m in 1..12) {
                val pt = monthlyPoints.getOrNull(m - 1)?.expense ?: 0L
                val frac = (pt.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                val h = if (pt > 0L) (barMaxH * frac).coerceAtLeast(14f) else 8f
                val bx = barAreaLeft + (m - 1) * barSlot + (barSlot - barW) / 2f
                barPaint.color = if (m == profile.peakMonth) palette.accentGold else palette.gridLine
                canvas.drawRoundRect(RectF(bx, barBottom - h, bx + barW, barBottom), 10f, 10f, barPaint)
                AnnualPosterPrimitives.drawFittedText(
                    canvas, "${m}月", bx + barW / 2f, barBottom + 30f, barSlot, 19f,
                    color = if (m == profile.peakMonth) palette.primaryInk else palette.mutedInk,
                    typeface = typefaces.medium, align = Paint.Align.CENTER
                )
            }
            y += chartH + gap
        }

        // Row 4: 分类流向卡
        if (showCats) {
            val topCats = profile.topByAmount.take(4)
            val catCardH = 74f + topCats.size * 58f + 22f
            val catRect = RectF(left, y, right, y + catCardH)
            AnnualPosterPrimitives.drawCard(canvas, catRect, 36f, palette.cardSurface, palette.cardBorder, 2f)
            AnnualPosterPrimitives.drawFittedText(
                canvas, "消费流向", left + 34f, y + 52f, 300f, 26f,
                color = palette.primaryInk, typeface = typefaces.bold
            )
            var cy = y + 92f
            topCats.forEach { cat ->
                val pct = (cat.amountShare * 100f).roundToInt()
                val rightStr = if (hide) "$pct%" else "${MoneyFormatter.formatDisplay(cat.netMinor)}  ·  $pct%"
                AnnualPosterPrimitives.drawFittedText(
                    canvas, cat.name, left + 34f, cy + 20f, 380f, 27f,
                    color = palette.primaryInk, typeface = typefaces.bold
                )
                AnnualPosterPrimitives.drawFittedText(
                    canvas, rightStr, right - 34f, cy + 20f, 440f, 25f,
                    color = palette.secondaryInk, typeface = typefaces.numericBold, align = Paint.Align.RIGHT
                )
                cy += 58f
            }
            y += catCardH + gap
        }

        // Row 5: 性格标签卡
        if (selectedTags.isNotEmpty()) {
            val shown = selectedTags.take(4)
            val cols = 2
            val rows = (shown.size + 1) / 2
            val tagH = 84f
            val cellW = (innerW - gap) / cols
            shown.forEachIndexed { i, tag ->
                val r = i / cols
                val c = i % cols
                val rx = left + c * (cellW + gap)
                val ry = y + r * (tagH + 14f)
                AnnualPosterPrimitives.drawVisualSticker(
                    canvas = canvas,
                    tag = tag,
                    rect = RectF(rx, ry, rx + cellW, ry + tagH),
                    angleDeg = 0f,
                    palette = palette,
                    typefaces = typefaces,
                    icons = icons,
                    compact = true
                )
            }
            y += rows * (tagH + 14f) + gap
        }

        if (showQuote) {
            val quoteText = PosterTemplateEditorial.sanitizeQuoteForPrivacy(profile.editorialQuote, hide)
            AnnualPosterPrimitives.drawWrappedText(
                canvas = canvas,
                text = "“$quoteText”",
                x = left + 14f,
                firstBaselineY = y + 36f,
                maxWidth = innerW - 28f,
                lineHeight = 40f,
                maxLines = 2,
                textSize = 26f,
                color = palette.secondaryInk,
                typeface = typefaces.medium
            )
            y += 116f
        }

        AnnualPosterPrimitives.drawBillioFooter(
            canvas = canvas,
            yTop = (estHeight - 122).toFloat().coerceAtLeast(y + 16f),
            year = profile.year,
            through = through,
            decorStyle = config.decorStyle,
            palette = palette,
            typefaces = typefaces,
            logoBitmap = logoBitmap
        )
        return bitmap
    }
}

/**
 * 模板六：《复古小票 · Receipt Tape》
 * 锯齿边缘热敏小票风：清晰逐项分类清单 + 性格印章 + 底部大字合计。
 */
internal object PosterTemplateReceiptTape {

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
        val topCats = profile.topByAmount.take(6)
        val showQuote = AnnualPosterDataBlock.EDITORIAL_QUOTE in config.enabledBlocks

        var receiptH = 520f + topCats.size * 76f + 220f
        if (selectedTags.isNotEmpty()) receiptH += 140f
        if (showQuote) receiptH += 140f
        val estHeight = (receiptH + 220f).toInt().coerceAtLeast(1520)

        val bitmap = Bitmap.createBitmap(w, estHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(palette.canvasBg)

        val left = 84f
        val right = w - 84f
        val top = 76f
        val bottom = estHeight - 126f

        // 锯齿状热敏纸轮廓
        val paperPath = Path().apply {
            val toothW = 28f
            val toothH = 16f
            moveTo(left, top + toothH)
            var x = left
            while (x < right - 1f) {
                val next = (x + toothW).coerceAtMost(right)
                lineTo((x + next) / 2f, top)
                lineTo(next, top + toothH)
                x = next
            }
            lineTo(right, bottom - toothH)
            x = right
            while (x > left + 1f) {
                val prev = (x - toothW).coerceAtLeast(left)
                lineTo((x + prev) / 2f, bottom)
                lineTo(prev, bottom - toothH)
                x = prev
            }
            close()
        }
        val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.cardSurface
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.cardBorder
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        canvas.drawPath(paperPath, paperPaint)
        canvas.drawPath(paperPath, borderPaint)

        var y = top + 96f
        // 居中大标题
        AnnualPosterPrimitives.drawFittedText(
            canvas, "Billio · ${profile.year}", w / 2f, y, 760f, 52f,
            color = palette.primaryInk, typeface = typefaces.bold, align = Paint.Align.CENTER
        )
        y += 48f
        AnnualPosterPrimitives.drawFittedText(
            canvas, profile.personaHeadline, w / 2f, y, 760f, 28f,
            color = palette.secondaryInk, typeface = typefaces.medium, align = Paint.Align.CENTER
        )
        y += 44f
        AnnualPosterPrimitives.drawDashedDivider(canvas, left + 48f, right - 48f, y, palette.gridLine)
        y += 66f

        // 逐项分类明细
        val itemLeft = left + 56f
        val itemRight = right - 56f
        topCats.forEach { cat ->
            val pct = "${(cat.amountShare * 100f).roundToInt()}%"
            val rightVal = if (hide) "${cat.txCount} 笔  ($pct)" else MoneyFormatter.formatDisplay(cat.netMinor)
            AnnualPosterPrimitives.drawFittedText(
                canvas, "${cat.name}  ×${cat.txCount}", itemLeft, y, 440f, 30f,
                color = palette.primaryInk, typeface = typefaces.bold
            )
            AnnualPosterPrimitives.drawFittedText(
                canvas, rightVal, itemRight, y, 320f, 30f,
                color = palette.primaryInk, typeface = typefaces.numericBold, align = Paint.Align.RIGHT
            )
            y += 74f
        }

        AnnualPosterPrimitives.drawDashedDivider(canvas, left + 48f, right - 48f, y, palette.gridLine)
        y += 78f

        // 总计行
        val totalLabel = if (hide) "记录总笔数" else "年度总计"
        val totalVal = if (hide) "${profile.expenseTxCount} 笔" else MoneyFormatter.formatDisplay(profile.totalNetExpenseMinor)
        AnnualPosterPrimitives.drawFittedText(
            canvas, totalLabel, itemLeft, y, 300f, 32f,
            color = palette.secondaryInk, typeface = typefaces.bold
        )
        AnnualPosterPrimitives.drawFittedText(
            canvas, totalVal, itemRight, y + 6f, 520f, 54f,
            color = palette.primaryInk, typeface = typefaces.numericBold, align = Paint.Align.RIGHT
        )
        y += 64f
        AnnualPosterPrimitives.drawFittedText(
            canvas, "活跃 ${profile.activeDays} 天  ·  日均 ${if (hide) "已隐藏" else MoneyFormatter.formatDisplay(profile.dailyAverageMinor)}",
            itemLeft, y, itemRight - itemLeft, 24f,
            color = palette.mutedInk, typeface = typefaces.medium
        )
        y += 58f

        // 性格印章行
        if (selectedTags.isNotEmpty()) {
            AnnualPosterPrimitives.drawDashedDivider(canvas, left + 48f, right - 48f, y, palette.gridLine)
            y += 46f
            val pills = selectedTags.take(3)
            val gap = 16f
            val pillW = (itemRight - itemLeft - gap * (pills.size - 1)) / pills.size
            val pillH = 60f
            var px = itemLeft
            pills.forEach { tag ->
                val tone = AnnualPosterPalettes.stickerTone(tag.tone.name, palette.isDark)
                val rect = RectF(px, y, px + pillW, y + pillH)
                AnnualPosterPrimitives.drawCard(canvas, rect, 16f, tone.fill, tone.stroke, 2.2f)
                AnnualPosterPrimitives.drawFittedText(
                    canvas, tag.title, rect.centerX(), rect.centerY() + 10f, pillW - 22f, 24f,
                    color = tone.titleInk, typeface = typefaces.bold, align = Paint.Align.CENTER
                )
                px += pillW + gap
            }
            y += pillH + 46f
        }

        if (showQuote) {
            val quoteText = PosterTemplateEditorial.sanitizeQuoteForPrivacy(profile.editorialQuote, hide)
            AnnualPosterPrimitives.drawWrappedText(
                canvas = canvas,
                text = "“$quoteText”",
                x = itemLeft,
                firstBaselineY = y + 32f,
                maxWidth = itemRight - itemLeft,
                lineHeight = 40f,
                maxLines = 2,
                textSize = 25f,
                color = palette.secondaryInk,
                typeface = typefaces.medium
            )
        }

        // 底部条码风装饰线
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.primaryInk }
        val barY = bottom - 92f
        val barH = 44f
        val widths = floatArrayOf(6f, 3f, 10f, 4f, 8f, 3f, 12f, 5f, 4f, 9f, 3f, 7f, 10f, 4f, 6f, 3f, 11f, 5f, 8f, 4f, 6f, 10f, 3f, 7f)
        val totalBarW = widths.sum() + (widths.size - 1) * 7f
        var bx = (w - totalBarW) / 2f
        widths.forEach { bw ->
            canvas.drawRect(bx, barY, bx + bw, barY + barH, barPaint)
            bx += bw + 7f
        }

        return bitmap
    }
}
