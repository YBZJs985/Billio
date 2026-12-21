package com.foldledger.app.core.designsystem

import androidx.compose.ui.graphics.luminance
import com.foldledger.app.core.data.AppThemeMode
import com.foldledger.app.core.data.BillRowDensity
import com.foldledger.app.core.data.FusionLayout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DarkModeAppearanceTest {

    @After
    fun resetTheme() {
        FoldLedgerColors.darkMode.value = false
    }

    @Test
    fun appThemeMode_wireRoundTripDefaultsToFollowSystem() {
        assertEquals(AppThemeMode.FOLLOW_SYSTEM, AppThemeMode.fromWire(null))
        assertEquals(AppThemeMode.FOLLOW_SYSTEM, AppThemeMode.fromWire("unknown"))
        assertEquals(AppThemeMode.DARK, AppThemeMode.fromWire("DARK"))
        assertEquals(AppThemeMode.LIGHT, AppThemeMode.fromWire("light"))

        val decoded = FusionLayout.decode(null, null, null, "CLASSIC_GOLD", "DARK", "WIDE")
        assertEquals(AppThemeMode.DARK, decoded.themeMode)
        assertEquals(BillRowDensity.WIDE, decoded.billRowDensity)

        // 折叠屏自动默认窄，直板机自动默认标准
        assertEquals(BillRowDensity.COMPACT, BillRowDensity.defaultForDevice(isFoldableHardware = true, isExpandedOrMediumForm = false))
        assertEquals(BillRowDensity.COMPACT, BillRowDensity.defaultForDevice(isFoldableHardware = false, isExpandedOrMediumForm = true))
        assertEquals(BillRowDensity.STANDARD, BillRowDensity.defaultForDevice(isFoldableHardware = false, isExpandedOrMediumForm = false))
    }

    @Test
    fun darkModePalette_keepsHeroCardDarkAndProvidesDistinctSurfaceHierarchy() {
        FoldLedgerColors.darkMode.value = false
        val lightCanvasLum = FoldLedgerColors.CanvasBg.luminance()
        val lightInkLum = FoldLedgerColors.InkPrimary.luminance()
        assertTrue(lightCanvasLum > 0.8f)
        assertTrue(lightInkLum < 0.05f)

        FoldLedgerColors.darkMode.value = true
        val darkCanvasLum = FoldLedgerColors.CanvasBg.luminance()
        val darkSheetLum = FoldLedgerColors.SheetSurface.luminance()
        val darkInkLum = FoldLedgerColors.InkPrimary.luminance()
        val darkHeroLum = FoldLedgerColors.HeroCardBg.luminance()
        val darkHeroInkLum = FoldLedgerColors.HeroCardInk.luminance()
        val darkSelectedWashLum = FoldLedgerColors.WarmSelectedWash.luminance()

        // 画布保持深色、卡片海拔高于画布、主文字清晰高亮
        assertTrue(darkCanvasLum < 0.03f)
        assertTrue(darkSheetLum > darkCanvasLum)
        assertTrue(darkInkLum > 0.8f)
        // 首页黑色卡片在深色模式下保持纯黑不反白，且内部文字仍为高对比亮白
        assertTrue(darkHeroLum < darkSheetLum)
        assertTrue(darkHeroInkLum > 0.9f)
        assertTrue(FoldLedgerColors.HeroCardBorder.alpha > 0.1f)
        // 深色下暖金选中底色转为暗金而非刺眼淡奶油白
        assertTrue(darkSelectedWashLum < 0.1f)
        // 图标主笔触在深色下提亮保证清晰可见
        assertTrue(FoldLedgerColors.IconStrokePrimary.luminance() > 0.7f)
    }
}
