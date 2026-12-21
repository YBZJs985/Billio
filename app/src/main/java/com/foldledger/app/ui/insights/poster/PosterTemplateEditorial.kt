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
import com.foldledger.app.core.model.ReportPoint
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * 模板一：《年刊画报 · Editorial》
 * 瑞士国际主义特刊网格、大数字基线排版、12 个月节奏光谱柱图与代表流向标尺。
 */
internal object PosterTemplateEditorial {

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
        val showCategories = AnnualPosterDataBlock.TOP_CATEGORIES in config.enabledBlocks &&
            profile.topByAmount.isNotEmpty()
        val showFreqOrMilestones = (AnnualPosterDataBlock.KEY_MILESTONES in config.enabledBlocks ||
            AnnualPosterDataBlock.HIGH_FREQ_ITEMS in config.enabledBlocks) &&
            profile.sampleTier != AnnualSampleTier.EMPTY
        val showQuote = AnnualPosterDataBlock.EDITORIAL_QUOTE in config.enabledBlocks

        var estHeight = 640 // 刊头 + 主数值区
        if (selectedTags.isNotEmpty()) estHeight += 126
        if (showMonthly) estHeight += 288
        if (showCategories) estHeight += 108 + profile.topByAmount.take(4).size * 82
        if (showFreqOrMilestones) estHeight += 196
        if (showQuote) estHeight += 174
        estHeight = (estHeight + 188).coerceAtLeast(1500)

        val bitmap = Bitmap.createBitmap(w, estHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(palette.canvasBg)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.gridLine
            strokeWidth = 2f
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        // 顶部品牌黄金窄饰带
        fillPaint.color = palette.accentGold
        canvas.drawRect(0f, 0f, w.toFloat(), 14f, fillPaint)

        // 刊头精简留白（去除无意义英文小字）
        var y = 66f
        canvas.drawLine(64f, y, w - 64f, y, linePaint)

        // 年份超大刊号 + 右侧破格 3D 代表图标
        val heroIconKey = selectedTags.firstOrNull()?.iconKey
            ?: profile.topByAmount.firstOrNull()?.iconKey
            ?: "book"
        AnnualPosterPrimitives.drawFittedText(
            canvas, profile.year.toString(), 58f, y + 158f, 640f, 172f,
            color = palette.primaryInk, typeface = typefaces.numericBold, letterSpacing = -0.03f
        )
        AnnualPosterPrimitives.drawFittedText(
            canvas, profile.personaHeadline, 64f, y + 214f, 680f, 34f,
            color = palette.secondaryInk, typeface = typefaces.bold
        )

        // 右侧主视觉圆角底座与 3D 图标
        val badgeRect = RectF(w - 268f, y + 28f, w - 64f, y + 232f)
        AnnualPosterPrimitives.drawCard(canvas, badgeRect, 48f, palette.cardSurface, palette.cardBorder, 2f)
        if (config.decorStyle == AnnualDecorStyle.LIVELY) {
            AnnualPosterPrimitives.drawSparkle(canvas, badgeRect.left - 18f, badgeRect.top + 26f, 18f, palette.accentGold)
        }
        val iconRect = RectF(badgeRect.left + 26f, badgeRect.top + 26f, badgeRect.right - 26f, badgeRect.bottom - 26f)
        icons.drawIconOrBadge(canvas, heroIconKey, profile.personaHeadline, iconRect, palette, typefaces)

        y += 256f

        // 主数据卡片（非隐私 vs 隐私双模完整排版）
        val heroCardRect = RectF(64f, y, w - 64f, y + 264f)
        AnnualPosterPrimitives.drawCard(canvas, heroCardRect, 36f, palette.cardSurface, palette.cardBorder, 2f)

        if (profile.sampleTier == AnnualSampleTier.EMPTY) {
            AnnualPosterPrimitives.drawFittedText(
                canvas, "年度账本尚无记录", 104f, y + 116f, 800f, 48f,
                color = palette.primaryInk, typeface = typefaces.bold
            )
            AnnualPosterPrimitives.drawFittedText(
                canvas, "当第一笔真实生活开销落下，这里将自动生成你的年度数字特刊。", 104f, y + 172f, 860f, 26f,
                color = palette.secondaryInk, typeface = typefaces.regular
            )
        } else if (!hide) {
            // 金色小圆点 + 年度净消费
            fillPaint.color = palette.accentGold
            canvas.drawCircle(112f, y + 52f, 8f, fillPaint)
            AnnualPosterPrimitives.drawFittedText(
                canvas, "年度消费", 132f, y + 60f, 520f, 25f,
                color = palette.secondaryInk, typeface = typefaces.medium
            )
            AnnualPosterPrimitives.drawEditorialMoney(
                canvas = canvas,
                amountMinor = profile.totalNetExpenseMinor,
                x = 104f,
                baselineY = y + 156f,
                maxWidth = 860f,
                integerSize = 96f,
                mainColor = palette.primaryInk,
                decimalColor = palette.mutedInk,
                typefaces = typefaces
            )
            canvas.drawLine(104f, y + 186f, w - 104f, y + 186f, linePaint)
            val col1 = "日均开销  ${MoneyFormatter.formatDisplay(profile.dailyAverageMinor)}"
            val col2 = "计入账单  ${profile.expenseTxCount} 笔"
            val col3 = if (profile.yoyShift != null) {
                val sign = if (profile.yoyShift.deltaPercent >= 0) "+${profile.yoyShift.deltaPercent}%" else "${profile.yoyShift.deltaPercent}%"
                "同比上年  $sign"
            } else if (profile.totalRefundMinor > 0L) {
                "退款冲抵  ${MoneyFormatter.formatDisplay(profile.totalRefundMinor)}"
            } else {
                "活跃记录  ${profile.activeDays} 天"
            }
            drawThreeMetricsRow(canvas, y + 230f, col1, col2, col3, palette, typefaces)
        } else {
            // 隐私脱敏模式：不暴露任何金额或工时，以生活刻度笔数为主角
            fillPaint.color = palette.accentGold
            canvas.drawCircle(112f, y + 52f, 8f, fillPaint)
            AnnualPosterPrimitives.drawFittedText(
                canvas, "年度记录", 132f, y + 60f, 620f, 25f,
                color = palette.secondaryInk, typeface = typefaces.medium
            )
            val countWidth = AnnualPosterPrimitives.drawFittedText(
                canvas, profile.expenseTxCount.toString(), 104f, y + 158f, 460f, 102f,
                color = palette.primaryInk, typeface = typefaces.numericBold
            )
            AnnualPosterPrimitives.drawFittedText(
                canvas, "笔有效记录", 104f + countWidth + 18f, y + 152f, 320f, 36f,
                color = palette.secondaryInk, typeface = typefaces.bold
            )
            canvas.drawLine(104f, y + 186f, w - 104f, y + 186f, linePaint)
            drawThreeMetricsRow(
                canvas, y + 230f,
                "活跃天数  ${profile.activeDays} 天",
                "零消费留白  ${profile.quietDays} 天",
                "覆盖领域  ${profile.distinctPrimaryCategories} 类",
                palette, typefaces
            )
        }
        y += 288f

        // 选中标签印章横带
        if (selectedTags.isNotEmpty()) {
            val displayTags = selectedTags.take(3)
            val gap = 16f
            val totalW = w - 128f
            val itemW = (totalW - gap * (displayTags.size - 1)) / displayTags.size
            displayTags.forEachIndexed { idx, tag ->
                val left = 64f + idx * (itemW + gap)
                val rect = RectF(left, y, left + itemW, y + 96f)
                AnnualPosterPrimitives.drawVisualSticker(
                    canvas, tag, rect, angleDeg = 0f, palette, typefaces, icons, compact = true
                )
            }
            y += 122f
        }

        // 01 / 12 个月消费节奏光谱
        if (showMonthly) {
            val card = RectF(64f, y, w - 64f, y + 264f)
            AnnualPosterPrimitives.drawCard(canvas, card, 32f, palette.cardSurface, palette.cardBorder, 2f)
            AnnualPosterPrimitives.drawFittedText(
                canvas, "MONTHLY CADENCE  ·  月度消费节律", 100f, y + 52f, 520f, 23f,
                color = palette.mutedInk, typeface = typefaces.numericBold, letterSpacing = 0.06f
            )
            profile.peakMonth?.let { pm ->
                val peakBadge = if (hide) "峰值 · ${pm}月" else "峰值 ${pm}月 · ${MoneyFormatter.formatDisplay(profile.peakMonthMinor)}"
                AnnualPosterPrimitives.drawFittedText(
                    canvas, peakBadge, w - 100f, y + 52f, 360f, 22f,
                    color = if (palette.isDark) palette.accentGold else palette.primaryInk,
                    typeface = typefaces.bold, align = Paint.Align.RIGHT
                )
            }
            val maxExp = monthlyPoints.maxOfOrNull { it.expense }?.coerceAtLeast(1L) ?: 1L
            val chartLeft = 104f
            val chartRight = w - 104f
            val slotW = (chartRight - chartLeft) / 12f
            val barBottom = y + 206f
            val maxBarH = 114f

            for (m in 1..12) {
                val pt = monthlyPoints.firstOrNull { it.start.monthValue == m }
                val exp = pt?.expense ?: 0L
                val cx = chartLeft + (m - 0.5f) * slotW
                val barW = 32f
                // 背景轨道槽
                fillPaint.color = palette.cardElevated
                canvas.drawRoundRect(RectF(cx - barW / 2f, barBottom - maxBarH, cx + barW / 2f, barBottom), 10f, 10f, fillPaint)

                if (exp > 0L) {
                    val h = (maxBarH * (exp.toDouble() / maxExp)).toFloat().coerceIn(12f, maxBarH)
                    val isPeak = m == profile.peakMonth
                    fillPaint.color = if (isPeak) palette.accentGold else palette.primaryInk
                    canvas.drawRoundRect(RectF(cx - barW / 2f, barBottom - h, cx + barW / 2f, barBottom), 10f, 10f, fillPaint)
                }
                AnnualPosterPrimitives.drawFittedText(
                    canvas, "${m}月", cx, barBottom + 32f, slotW, 19f,
                    color = if (m == profile.peakMonth) palette.primaryInk else palette.mutedInk,
                    typeface = if (m == profile.peakMonth) typefaces.bold else typefaces.regular,
                    align = Paint.Align.CENTER
                )
            }
            y += 288f
        }

        // 02 / 代表性消费分类流向
        if (showCategories) {
            val topCats = profile.topByAmount.take(4)
            val cardH = 84f + topCats.size * 82f
            val card = RectF(64f, y, w - 64f, y + cardH)
            AnnualPosterPrimitives.drawCard(canvas, card, 32f, palette.cardSurface, palette.cardBorder, 2f)
            AnnualPosterPrimitives.drawFittedText(
                canvas, "TOP FLOWS  ·  年度代表消费流向", 100f, y + 52f, 600f, 23f,
                color = palette.mutedInk, typeface = typefaces.numericBold, letterSpacing = 0.06f
            )
            AnnualPosterPrimitives.drawFittedText(
                canvas, "${profile.concentrationKind.label}结构", w - 100f, y + 52f, 240f, 22f,
                color = palette.secondaryInk, typeface = typefaces.medium, align = Paint.Align.RIGHT
            )
            val maxShare = topCats.first().amountShare.coerceAtLeast(0.01f)
            topCats.forEachIndexed { idx, cat ->
                val rowTop = y + 82f + idx * 82f
                val iconR = RectF(100f, rowTop + 6f, 152f, rowTop + 58f)
                icons.drawIconOrBadge(canvas, cat.iconKey, cat.name, iconR, palette, typefaces)

                AnnualPosterPrimitives.drawFittedText(
                    canvas, "${cat.name}  ·  ${cat.txCount}笔", 170f, rowTop + 30f, 430f, 27f,
                    color = palette.primaryInk, typeface = typefaces.bold
                )
                val pct = (cat.amountShare * 100).roundToInt()
                val rightLabel = if (hide) "$pct%" else "${MoneyFormatter.formatDisplay(cat.netMinor)}  ($pct%)"
                AnnualPosterPrimitives.drawFittedText(
                    canvas, rightLabel, w - 100f, rowTop + 30f, 340f, 25f,
                    color = palette.primaryInk, typeface = typefaces.numericBold, align = Paint.Align.RIGHT
                )

                val trackLeft = 170f
                val trackRight = w - 100f
                val barTop = rowTop + 46f
                fillPaint.color = palette.cardElevated
                canvas.drawRoundRect(RectF(trackLeft, barTop, trackRight, barTop + 10f), 5f, 5f, fillPaint)
                val fillW = ((trackRight - trackLeft) * (cat.amountShare / maxShare)).coerceIn(16f, trackRight - trackLeft)
                fillPaint.color = if (idx == 0) palette.accentGold else palette.primaryInk
                canvas.drawRoundRect(RectF(trackLeft, barTop, trackLeft + fillW, barTop + 10f), 5f, 5f, fillPaint)
            }
            y += cardH + 24f
        }

        // 03 / 高频项目与关键里程碑双格
        if (showFreqOrMilestones) {
            val gap = 20f
            val boxW = (w - 128f - gap) / 2f
            val leftRect = RectF(64f, y, 64f + boxW, y + 172f)
            val rightRect = RectF(64f + boxW + gap, y, w - 64f, y + 172f)
            AnnualPosterPrimitives.drawCard(canvas, leftRect, 28f, palette.cardSurface, palette.cardBorder, 2f)
            AnnualPosterPrimitives.drawCard(canvas, rightRect, 28f, palette.cardSurface, palette.cardBorder, 2f)

            val topFreq = profile.frequentItems.firstOrNull()
            AnnualPosterPrimitives.drawFittedText(
                canvas, "年度高频印记", leftRect.left + 32f, y + 48f, boxW - 64f, 21f,
                color = palette.mutedInk, typeface = typefaces.medium
            )
            if (topFreq != null) {
                val r = RectF(leftRect.left + 32f, y + 72f, leftRect.left + 96f, y + 136f)
                icons.drawIconOrBadge(canvas, topFreq.iconKey, topFreq.title, r, palette, typefaces)
                AnnualPosterPrimitives.drawFittedText(
                    canvas, topFreq.title, leftRect.left + 114f, y + 100f, boxW - 146f, 30f,
                    color = palette.primaryInk, typeface = typefaces.bold
                )
                val sub = if (hide) "全年重复出现 ${topFreq.count} 次"
                else "${topFreq.count} 次  ·  ${MoneyFormatter.formatDisplay(topFreq.totalMinor)}"
                AnnualPosterPrimitives.drawFittedText(
                    canvas, sub, leftRect.left + 114f, y + 134f, boxW - 146f, 22f,
                    color = palette.secondaryInk, typeface = typefaces.regular
                )
            } else {
                AnnualPosterPrimitives.drawFittedText(
                    canvas, "最长连续记录 ${profile.longestStreakDays} 天", leftRect.left + 32f, y + 108f, boxW - 64f, 30f,
                    color = palette.primaryInk, typeface = typefaces.bold
                )
                AnnualPosterPrimitives.drawFittedText(
                    canvas, "横跨 ${profile.activeDays} 个活跃消费日", leftRect.left + 32f, y + 140f, boxW - 64f, 22f,
                    color = palette.secondaryInk, typeface = typefaces.regular
                )
            }

            AnnualPosterPrimitives.drawFittedText(
                canvas, if (!hide && profile.maxSingleTxMinor > 0L) "年度单笔峰值" else "消费时间与数字习惯",
                rightRect.left + 32f, y + 48f, boxW - 64f, 21f,
                color = palette.mutedInk, typeface = typefaces.medium
            )
            if (!hide && profile.maxSingleTxMinor > 0L) {
                AnnualPosterPrimitives.drawFittedText(
                    canvas, MoneyFormatter.formatDisplay(profile.maxSingleTxMinor),
                    rightRect.left + 32f, y + 102f, boxW - 64f, 34f,
                    color = palette.primaryInk, typeface = typefaces.numericBold
                )
                val desc = listOfNotNull(
                    profile.maxSingleTxLabel,
                    profile.maxSingleTxDate?.let { "${it.monthValue}月${it.dayOfMonth}日" }
                ).joinToString(" · ")
                AnnualPosterPrimitives.drawFittedText(
                    canvas, desc, rightRect.left + 32f, y + 136f, boxW - 64f, 22f,
                    color = palette.secondaryInk, typeface = typefaces.regular
                )
            } else {
                val slotTitle = profile.dominantTimeSlot?.label ?: "${(profile.microTxCountRatio * 100).roundToInt()}% 日常微消费"
                val slotSub = profile.dominantTimeSlot?.rangeLabel
                    ?: if (profile.subscriptionPaidCount > 0) "完成 ${profile.subscriptionPaidCount} 期订阅续费"
                    else "周末消费占比 ${(profile.weekendAmountShare * 100).roundToInt()}%"
                AnnualPosterPrimitives.drawFittedText(
                    canvas, slotTitle, rightRect.left + 32f, y + 102f, boxW - 64f, 30f,
                    color = palette.primaryInk, typeface = typefaces.bold
                )
                AnnualPosterPrimitives.drawFittedText(
                    canvas, slotSub, rightRect.left + 32f, y + 136f, boxW - 64f, 22f,
                    color = palette.secondaryInk, typeface = typefaces.regular
                )
            }
            y += 196f
        }

        // 04 / 编辑式年度注脚语录
        if (showQuote) {
            fillPaint.color = palette.accentGold
            canvas.drawRoundRect(RectF(64f, y + 12f, 74f, y + 126f), 5f, 5f, fillPaint)
            val quoteText = sanitizeQuoteForPrivacy(profile.editorialQuote, hide)
            AnnualPosterPrimitives.drawWrappedText(
                canvas = canvas,
                text = "“$quoteText”",
                x = 98f,
                firstBaselineY = y + 48f,
                maxWidth = w - 166f,
                lineHeight = 42f,
                maxLines = 3,
                textSize = 27f,
                color = palette.primaryInk,
                typeface = typefaces.medium
            )
            y += 156f
        }

        AnnualPosterPrimitives.drawBillioFooter(
            canvas = canvas,
            yTop = (estHeight - 134).toFloat().coerceAtLeast(y + 16f),
            year = profile.year,
            through = through,
            decorStyle = config.decorStyle,
            palette = palette,
            typefaces = typefaces,
            logoBitmap = logoBitmap
        )
        return bitmap
    }

    private fun drawThreeMetricsRow(
        canvas: Canvas,
        baselineY: Float,
        col1: String,
        col2: String,
        col3: String,
        palette: AnnualPosterPalette,
        typefaces: PosterTypefaces
    ) {
        val w = AnnualPosterPrimitives.POSTER_WIDTH
        AnnualPosterPrimitives.drawFittedText(
            canvas, col1, 104f, baselineY, 270f, 23f, color = palette.secondaryInk, typeface = typefaces.medium
        )
        AnnualPosterPrimitives.drawFittedText(
            canvas, col2, w / 2f, baselineY, 240f, 23f,
            color = palette.secondaryInk, typeface = typefaces.medium, align = Paint.Align.CENTER
        )
        AnnualPosterPrimitives.drawFittedText(
            canvas, col3, w - 104f, baselineY, 280f, 23f,
            color = palette.secondaryInk, typeface = typefaces.medium, align = Paint.Align.RIGHT
        )
    }

    private val currencyAmountRegex = Regex("[¥￥$€£]\\s*[0-9,]+(\\.[0-9]+)?")

    internal fun sanitizeQuoteForPrivacy(quote: String, hide: Boolean): String {
        if (!hide || !currencyAmountRegex.containsMatchIn(quote)) return quote
        return "在轻装简行的节奏里，每一笔记录都指向你真正珍视的生活日常。"
    }
}
