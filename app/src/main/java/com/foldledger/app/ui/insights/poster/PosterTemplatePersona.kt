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
 * 模板二：《消费画像 · Persona》
 * 以“人”而非纯账本为中心：顶部 3D 代表物星群舞台卡 + 四维生活光谱 2x2 Bento + 年度偏好志。
 */
internal object PosterTemplatePersona {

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
        val showCategories = AnnualPosterDataBlock.TOP_CATEGORIES in config.enabledBlocks && profile.topByAmount.isNotEmpty()
        val showHighFreq = AnnualPosterDataBlock.HIGH_FREQ_ITEMS in config.enabledBlocks && profile.frequentItems.isNotEmpty()
        val showQuote = AnnualPosterDataBlock.EDITORIAL_QUOTE in config.enabledBlocks

        var estHeight = 590 + 408 // 顶栏 + 主画像舞台 + 2x2四维生活光谱
        if (selectedTags.size > 1) estHeight += 126
        if (showCategories || showHighFreq) estHeight += 312
        if (showQuote) estHeight += 164
        estHeight = (estHeight + 148).coerceAtLeast(1520)

        val bitmap = Bitmap.createBitmap(w, estHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(palette.canvasBg)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // 顶部极简眉标
        var y = 74f
        AnnualPosterPrimitives.drawFittedText(
            canvas, "${profile.year} 消费画像", 64f, y, 620f, 30f,
            color = palette.primaryInk, typeface = typefaces.bold
        )
        y += 32f

        // 角色主舞台卡片（曜石深底焦点卡，浅色深色都极具冲击力）
        val heroRect = RectF(64f, y, w - 64f, y + 436f)
        AnnualPosterPrimitives.drawCard(
            canvas, heroRect, 44f, palette.heroBannerBg,
            strokeColor = if (palette.isDark) palette.cardBorder else null, strokeWidth = 2.5f
        )

        // 金色年份主胶囊
        val pillRect = RectF(104f, y + 44f, 326f, y + 92f)
        AnnualPosterPrimitives.drawCard(canvas, pillRect, 24f, palette.accentGold)
        AnnualPosterPrimitives.drawFittedText(
            canvas, "${profile.year} 画像主格调", pillRect.centerX(), y + 76f, 196f, 22f,
            color = palette.onAccentGold, typeface = typefaces.bold, align = Paint.Align.CENTER
        )

        val primaryPersonaTitle = selectedTags.firstOrNull()?.title ?: when (profile.sampleTier) {
            AnnualSampleTier.EMPTY -> "留白生活者"
            AnnualSampleTier.SPARSE -> "新篇起笔者"
            AnnualSampleTier.SUFFICIENT -> "清醒生活家"
        }
        AnnualPosterPrimitives.drawFittedText(
            canvas, primaryPersonaTitle, 104f, y + 186f, 520f, 68f,
            color = palette.heroBannerInk, typeface = typefaces.bold
        )
        AnnualPosterPrimitives.drawWrappedText(
            canvas = canvas,
            text = profile.personaHeadline,
            x = 104f,
            firstBaselineY = y + 242f,
            maxWidth = 500f,
            lineHeight = 38f,
            maxLines = 2,
            textSize = 28f,
            color = if (palette.isDark) palette.secondaryInk else 0xFFD0D6E2.toInt(),
            typeface = typefaces.medium
        )

        // 左下角关键主数值（金额或笔数）
        if (profile.sampleTier != AnnualSampleTier.EMPTY) {
            if (!hide) {
                AnnualPosterPrimitives.drawFittedText(
                    canvas, "年度净投入", 104f, y + 334f, 240f, 21f,
                    color = palette.accentGold, typeface = typefaces.medium
                )
                AnnualPosterPrimitives.drawEditorialMoney(
                    canvas = canvas,
                    amountMinor = profile.totalNetExpenseMinor,
                    x = 104f,
                    baselineY = y + 394f,
                    maxWidth = 510f,
                    integerSize = 62f,
                    mainColor = palette.heroBannerInk,
                    decimalColor = 0xFF9AA3B5.toInt(),
                    typefaces = typefaces
                )
            } else {
                AnnualPosterPrimitives.drawFittedText(
                    canvas, "年度生活足迹", 104f, y + 334f, 240f, 21f,
                    color = palette.accentGold, typeface = typefaces.medium
                )
                AnnualPosterPrimitives.drawFittedText(
                    canvas, "${profile.expenseTxCount} 笔  /  ${profile.distinctPrimaryCategories} 大领域",
                    104f, y + 392f, 510f, 48f,
                    color = palette.heroBannerInk, typeface = typefaces.bold
                )
            }
        }

        // 右侧 3D 图标星群构图（1 主 2 辅）
        val clusterIcons = collectClusterIcons(profile, selectedTags)
        val stageCx = w - 236f
        val stageCy = y + 220f
        // 柔和几何轨道环
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = 0x26FFFFFF
        canvas.drawCircle(stageCx, stageCy, 148f, paint)
        paint.style = Paint.Style.FILL
        paint.color = 0x16FFD21E
        canvas.drawCircle(stageCx, stageCy, 116f, paint)

        // 主 3D 图标
        val mainIconR = RectF(stageCx - 96f, stageCy - 96f, stageCx + 96f, stageCy + 96f)
        icons.drawIconOrBadge(canvas, clusterIcons[0], primaryPersonaTitle, mainIconR, palette, typefaces)

        // 辅图标 1（左上悬浮圆徽章）
        if (clusterIcons.size >= 2) {
            val sub1Bg = RectF(stageCx - 166f, stageCy - 156f, stageCx - 74f, stageCy - 64f)
            AnnualPosterPrimitives.drawCard(canvas, sub1Bg, 28f, 0xFF232938.toInt(), 0x40FFFFFF, 2f)
            val sub1R = RectF(sub1Bg.left + 14f, sub1Bg.top + 14f, sub1Bg.right - 14f, sub1Bg.bottom - 14f)
            icons.drawIconOrBadge(canvas, clusterIcons[1], "次代表", sub1R, palette, typefaces)
        }
        // 辅图标 2（右下悬浮圆徽章）
        if (clusterIcons.size >= 3) {
            val sub2Bg = RectF(stageCx + 68f, stageCy + 60f, stageCx + 158f, stageCy + 150f)
            AnnualPosterPrimitives.drawCard(canvas, sub2Bg, 28f, 0xFF232938.toInt(), 0x40FFFFFF, 2f)
            val sub2R = RectF(sub2Bg.left + 14f, sub2Bg.top + 14f, sub2Bg.right - 14f, sub2Bg.bottom - 14f)
            icons.drawIconOrBadge(canvas, clusterIcons[2], "三代表", sub2R, palette, typefaces)
        }
        if (config.decorStyle == AnnualDecorStyle.LIVELY) {
            AnnualPosterPrimitives.drawSparkle(canvas, stageCx + 124f, stageCy - 118f, 18f, palette.accentGold)
            AnnualPosterPrimitives.drawSparkle(canvas, stageCx - 134f, stageCy + 114f, 12f, palette.accentGold)
        }

        y += 462f

        // 副标签横向组合
        if (selectedTags.size > 1) {
            val subTags = selectedTags.drop(1).take(3)
            val gap = 16f
            val itemW = (w - 128f - gap * (subTags.size - 1)) / subTags.size
            subTags.forEachIndexed { idx, tag ->
                val left = 64f + idx * (itemW + gap)
                AnnualPosterPrimitives.drawVisualSticker(
                    canvas, tag, RectF(left, y, left + itemW, y + 96f), 0f, palette, typefaces, icons, compact = true
                )
            }
            y += 122f
        }

        // 2x2 四维语义生活光谱 Bento
        val gap = 20f
        val cellW = (w - 128f - gap) / 2f
        val cellH = 182f
        val topCatName = profile.topByAmount.firstOrNull()?.name ?: "均衡"
        val top1Pct = (profile.top1Share * 100).roundToInt()
        val microPct = (profile.microTxCountRatio * 100).roundToInt()
        val top3TxPct = (profile.top3TxShare * 100).roundToInt()
        val weekendPct = (profile.weekendAmountShare * 100).roundToInt()

        val cells = listOf(
            QuadMetric(
                "01 · 消费集中度",
                profile.concentrationKind.label,
                if (profile.sampleTier == AnnualSampleTier.EMPTY) "等待开启记录"
                else "榜首「$topCatName」占 $top1Pct% · 共跨 ${profile.distinctPrimaryCategories} 类",
                palette.accentGold,
                profile.top1Share.coerceIn(0.12f, 1f)
            ),
            QuadMetric(
                "02 · 时间生物钟",
                profile.dominantTimeSlot?.label ?: if (weekendPct >= 40) "周末释放型" else "全天候均衡",
                profile.dominantTimeSlot?.let { "${it.rangeLabel} 最活跃 · 周末占 $weekendPct%" }
                    ?: "周末消费权重 $weekendPct% · 节奏平稳",
                palette.skyInk,
                (profile.weekendAmountShare.coerceAtLeast(0.25f)).coerceAtMost(1f)
            ),
            QuadMetric(
                "03 · 决策颗粒度",
                if (profile.top3TxShare >= 0.45f) "关键重仓型" else if (microPct >= 65) "日常微确幸" else "大小兼顾型",
                "前3大单占 $top3TxPct%  ·  ≤35元小单占 $microPct%",
                palette.emeraldInk,
                profile.microTxCountRatio.coerceIn(0.15f, 1f)
            ),
            QuadMetric(
                "04 · 留白与耐力",
                "留白 ${profile.quietDays} 天",
                "最长连续消费 ${profile.longestStreakDays} 天  ·  活跃 ${profile.activeDays} 天",
                palette.violetInk,
                (profile.quietDays.toFloat() / profile.elapsedDays.coerceAtLeast(1)).coerceIn(0.12f, 1f)
            )
        )

        cells.forEachIndexed { i, m ->
            val col = i % 2
            val row = i / 2
            val left = 64f + col * (cellW + gap)
            val top = y + row * (cellH + gap)
            val rect = RectF(left, top, left + cellW, top + cellH)
            AnnualPosterPrimitives.drawCard(canvas, rect, 30f, palette.cardSurface, palette.cardBorder, 2f)

            AnnualPosterPrimitives.drawFittedText(
                canvas, m.kicker, left + 30f, top + 44f, cellW - 60f, 20f,
                color = palette.mutedInk, typeface = typefaces.numericBold
            )
            AnnualPosterPrimitives.drawFittedText(
                canvas, m.headline, left + 30f, top + 94f, cellW - 60f, 34f,
                color = palette.primaryInk, typeface = typefaces.bold
            )
            AnnualPosterPrimitives.drawFittedText(
                canvas, m.caption, left + 30f, top + 132f, cellW - 60f, 20f,
                color = palette.secondaryInk, typeface = typefaces.regular
            )
            // 底部语义光谱比例条
            val barL = left + 30f
            val barR = left + cellW - 30f
            paint.color = palette.cardElevated
            canvas.drawRoundRect(RectF(barL, top + 152f, barR, top + 162f), 5f, 5f, paint)
            paint.color = m.barColor
            canvas.drawRoundRect(RectF(barL, top + 152f, barL + (barR - barL) * m.ratio, top + 162f), 5f, 5f, paint)
        }
        y += cellH * 2 + gap + 26f

        // 年度偏好志（左：Top 3 分类，右：高频项目 / 数字订阅契约）
        if (showCategories || showHighFreq) {
            val card = RectF(64f, y, w - 64f, y + 286f)
            AnnualPosterPrimitives.drawCard(canvas, card, 32f, palette.cardSurface, palette.cardBorder, 2f)
            AnnualPosterPrimitives.drawFittedText(
                canvas, "SIGNATURE PREFERENCES  ·  年度偏好与反差切片", 100f, y + 50f, 760f, 22f,
                color = palette.mutedInk, typeface = typefaces.numericBold, letterSpacing = 0.06f
            )

            val itemsToShow = buildList {
                profile.topByAmount.firstOrNull()?.let { c ->
                    val v = if (hide) "占比 ${(c.amountShare * 100).roundToInt()}%" else MoneyFormatter.formatDisplay(c.netMinor)
                    add(Triple(c.iconKey, "金额榜首 · ${c.name}", "$v (${c.txCount}笔)"))
                }
                profile.topByFrequency?.takeIf { profile.amountVsFreqDiverged }?.let { f ->
                    add(Triple(f.iconKey, "频次榜首 · ${f.name}", "全年光顾 ${f.txCount} 次"))
                }
                profile.frequentItems.firstOrNull()?.let { fi ->
                    add(Triple(fi.iconKey, "高频常客 · ${fi.title}", "重复出现 ${fi.count} 次"))
                }
                if (size < 3 && profile.subscriptionPaidCount > 0) {
                    val v = if (hide) "${profile.distinctSubscriptionCount} 项活跃服务"
                    else MoneyFormatter.formatDisplay(profile.subscriptionPaidMinor)
                    add(Triple(profile.subscriptionRepresentativeIcon, "数字契约 · ${profile.subscriptionPaidCount}期续费", v))
                }
                if (size < 3 && profile.topByAmount.size >= 2) {
                    val c2 = profile.topByAmount[1]
                    val v = if (hide) "占比 ${(c2.amountShare * 100).roundToInt()}%" else MoneyFormatter.formatDisplay(c2.netMinor)
                    add(Triple(c2.iconKey, "第二重心 · ${c2.name}", "$v (${c2.txCount}笔)"))
                }
            }.take(3)

            val colW = (w - 200f) / itemsToShow.size.coerceAtLeast(1)
            itemsToShow.forEachIndexed { idx, (iconKey, title, sub) ->
                val cx = 100f + idx * colW
                val ir = RectF(cx, y + 84f, cx + 72f, y + 156f)
                icons.drawIconOrBadge(canvas, iconKey, title, ir, palette, typefaces)
                AnnualPosterPrimitives.drawFittedText(
                    canvas, title, cx, y + 204f, colW - 24f, 26f,
                    color = palette.primaryInk, typeface = typefaces.bold
                )
                AnnualPosterPrimitives.drawFittedText(
                    canvas, sub, cx, y + 240f, colW - 24f, 22f,
                    color = palette.secondaryInk, typeface = typefaces.medium
                )
            }
            y += 312f
        }

        if (showQuote) {
            val quoteText = PosterTemplateEditorial.sanitizeQuoteForPrivacy(profile.editorialQuote, hide)
            AnnualPosterPrimitives.drawWrappedText(
                canvas = canvas,
                text = "“$quoteText”",
                x = 76f,
                firstBaselineY = y + 42f,
                maxWidth = w - 152f,
                lineHeight = 42f,
                maxLines = 3,
                textSize = 26f,
                color = palette.secondaryInk,
                typeface = typefaces.medium
            )
            y += 148f
        }

        AnnualPosterPrimitives.drawBillioFooter(
            canvas = canvas,
            yTop = (estHeight - 122).toFloat().coerceAtLeast(y + 10f),
            year = profile.year,
            through = through,
            decorStyle = config.decorStyle,
            palette = palette,
            typefaces = typefaces,
            logoBitmap = logoBitmap
        )
        return bitmap
    }

    private data class QuadMetric(
        val kicker: String,
        val headline: String,
        val caption: String,
        val barColor: Int,
        val ratio: Float
    )

    private fun collectClusterIcons(profile: AnnualSemanticProfile, tags: List<AnnualPersonaTag>): List<String> {
        val pool = linkedSetOf<String>()
        tags.forEach { pool += it.iconKey }
        profile.topByAmount.forEach { pool += it.iconKey }
        profile.topByFrequency?.let { pool += it.iconKey }
        if (pool.isEmpty()) pool += "book"
        return pool.take(3)
    }
}
