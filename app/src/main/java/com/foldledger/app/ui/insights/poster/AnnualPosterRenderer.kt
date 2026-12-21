package com.foldledger.app.ui.insights.poster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.foldledger.app.R
import com.foldledger.app.core.data.annual.AnnualPersonaTag
import com.foldledger.app.core.data.annual.AnnualPosterConfig
import com.foldledger.app.core.data.annual.AnnualPosterTemplate
import com.foldledger.app.core.data.annual.AnnualPosterThemeMode
import com.foldledger.app.core.data.annual.AnnualSemanticProfile
import com.foldledger.app.core.designsystem.AnnualPosterPalettes
import com.foldledger.app.core.model.ReportPoint
import java.time.LocalDate

/**
 * V53 年度报告海报统一渲染引擎。
 * - 预览与导出共用同一离屏 Canvas 管线，确保 100% 所见即所得。
 * - 导出宽度恒定为 1080px 高清规格，独立于当前折叠屏展开/折叠窗口尺寸。
 * - 支持独立于应用深色模式的主题选择（浅色纸感 / 曜石深色 / 跟随系统）。
 */
internal object AnnualPosterRenderer {

    fun resolveDarkTheme(mode: AnnualPosterThemeMode, currentAppIsDark: Boolean): Boolean = when (mode) {
        AnnualPosterThemeMode.LIGHT -> false
        AnnualPosterThemeMode.DARK -> true
        AnnualPosterThemeMode.SYSTEM -> currentAppIsDark
    }

    fun render(
        context: Context,
        profile: AnnualSemanticProfile,
        monthlyPoints: List<ReportPoint>,
        through: LocalDate,
        eligibleTags: List<AnnualPersonaTag>,
        config: AnnualPosterConfig,
        currentAppIsDark: Boolean
    ): Bitmap {
        val isDark = resolveDarkTheme(config.themeMode, currentAppIsDark)
        val palette = AnnualPosterPalettes.forMode(isDark)
        val typefaces = AnnualPosterFontProvider.load()
        val iconLoader = AnnualPosterIconLoader(context)
        val logo = runCatching { BitmapFactory.decodeResource(context.resources, R.drawable.ic_app_logo) }.getOrNull()

        val tagById = eligibleTags.associateBy { it.id }
        val selectedTags = config.selectedTagIds.mapNotNull(tagById::get).take(5)

        return try {
            when (config.template) {
                AnnualPosterTemplate.EDITORIAL -> PosterTemplateEditorial.render(
                    profile = profile,
                    monthlyPoints = monthlyPoints,
                    through = through,
                    selectedTags = selectedTags,
                    config = config,
                    palette = palette,
                    typefaces = typefaces,
                    icons = iconLoader,
                    logoBitmap = logo
                )
                AnnualPosterTemplate.PERSONA -> PosterTemplatePersona.render(
                    profile = profile,
                    through = through,
                    selectedTags = selectedTags,
                    config = config,
                    palette = palette,
                    typefaces = typefaces,
                    icons = iconLoader,
                    logoBitmap = logo
                )
                AnnualPosterTemplate.STICKERS -> PosterTemplateStickers.render(
                    profile = profile,
                    through = through,
                    selectedTags = selectedTags,
                    config = config,
                    palette = palette,
                    typefaces = typefaces,
                    icons = iconLoader,
                    logoBitmap = logo
                )
                AnnualPosterTemplate.MINIMAL_ZEN -> PosterTemplateMinimalZen.render(
                    profile = profile,
                    through = through,
                    selectedTags = selectedTags,
                    config = config,
                    palette = palette,
                    typefaces = typefaces,
                    icons = iconLoader,
                    logoBitmap = logo
                )
                AnnualPosterTemplate.BENTO_GRID -> PosterTemplateBentoGrid.render(
                    profile = profile,
                    monthlyPoints = monthlyPoints,
                    through = through,
                    selectedTags = selectedTags,
                    config = config,
                    palette = palette,
                    typefaces = typefaces,
                    icons = iconLoader,
                    logoBitmap = logo
                )
                AnnualPosterTemplate.RECEIPT_TAPE -> PosterTemplateReceiptTape.render(
                    profile = profile,
                    through = through,
                    selectedTags = selectedTags,
                    config = config,
                    palette = palette,
                    typefaces = typefaces,
                    icons = iconLoader,
                    logoBitmap = logo
                )
            }
        } finally {
            iconLoader.clear()
            if (logo != null && !logo.isRecycled) {
                logo.recycle()
            }
        }
    }
}
