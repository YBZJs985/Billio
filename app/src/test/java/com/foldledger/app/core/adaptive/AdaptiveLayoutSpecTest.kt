package com.foldledger.app.core.adaptive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLayoutSpecTest {

    @Test
    fun outerScreenPortrait_usesCompactPortraitBottomBarAndShortHeightGuard() {
        // 小米 18 Fold 外屏竖屏常见 dp 映射范围（不硬编码物理像素）
        val spec = calculateAdaptiveLayoutSpec(windowWidthDp = 390, windowHeightDp = 571)

        assertEquals(AppLayoutMode.COMPACT_PORTRAIT, spec.layoutMode)
        assertEquals(NavigationChromeType.BOTTOM_BAR, spec.navigationChrome)
        assertEquals(QuickEntryPresentation.BOTTOM_SHEET, spec.quickEntryPresentation)
        assertFalse(spec.isDualPane)
        assertTrue(spec.isShortHeight)
        assertEquals(4, spec.categoryGridColumns)
        assertEquals(1, spec.summaryGridColumns)
    }

    @Test
    fun innerScreenLandscape_defaultsToRightNavRailAndDualPane() {
        val spec = calculateAdaptiveLayoutSpec(windowWidthDp = 946, windowHeightDp = 669)

        assertEquals(AppLayoutMode.EXPANDED_DUAL_PANE, spec.layoutMode)
        assertEquals(NavigationChromeType.NAVIGATION_RAIL, spec.navigationChrome)
        assertEquals(NavRailSide.RIGHT, spec.navRailSide)
        assertEquals(QuickEntryPresentation.SIDE_PANE, spec.quickEntryPresentation)
        assertTrue(spec.isDualPane)
        assertEquals(2, spec.summaryGridColumns)
        assertEquals(16, spec.hingeGapDp)
    }

    @Test
    fun innerScreenPortrait_reorganizesDensityWithMaxWidthAndRail() {
        val spec = calculateAdaptiveLayoutSpec(
            windowWidthDp = 669,
            windowHeightDp = 946,
            navRailSide = NavRailSide.LEFT
        )

        assertEquals(AppLayoutMode.MEDIUM_PORTRAIT, spec.layoutMode)
        assertEquals(NavigationChromeType.NAVIGATION_RAIL, spec.navigationChrome)
        assertEquals(NavRailSide.LEFT, spec.navRailSide)
        assertEquals(QuickEntryPresentation.CENTERED_SHEET, spec.quickEntryPresentation)
        assertFalse(spec.isDualPane)
        assertEquals(6, spec.categoryGridColumns)
        assertEquals(2, spec.summaryGridColumns)
        assertEquals(680, spec.contentMaxWidthDp)
    }

    @Test
    fun standardCandybarPhonePortrait_andLandscape_areSupported() {
        val portrait = calculateAdaptiveLayoutSpec(windowWidthDp = 360, windowHeightDp = 640)
        assertEquals(AppLayoutMode.COMPACT_PORTRAIT, portrait.layoutMode)
        assertEquals(NavigationChromeType.BOTTOM_BAR, portrait.navigationChrome)
        assertTrue(portrait.isShortHeight)
        assertNull(portrait.contentMaxWidthDp)

        val tallPhone = calculateAdaptiveLayoutSpec(windowWidthDp = 412, windowHeightDp = 915)
        assertEquals(AppLayoutMode.COMPACT_PORTRAIT, tallPhone.layoutMode)
        assertFalse(tallPhone.isShortHeight)

        val phoneLandscape = calculateAdaptiveLayoutSpec(windowWidthDp = 800, windowHeightDp = 360)
        assertEquals(AppLayoutMode.COMPACT_LANDSCAPE, phoneLandscape.layoutMode)
        assertEquals(NavigationChromeType.NAVIGATION_RAIL, phoneLandscape.navigationChrome)
        assertTrue(phoneLandscape.isShortHeight)
    }

    @Test
    fun bookHalfOpenedPosture_triggersDualPaneAndHingeAvoidance() {
        val spec = calculateAdaptiveLayoutSpec(
            windowWidthDp = 720,
            windowHeightDp = 880,
            posture = FoldingPosture.BookHalfOpened(hingeWidthDp = 28, isSeparating = true)
        )

        assertEquals(AppLayoutMode.EXPANDED_DUAL_PANE, spec.layoutMode)
        assertTrue(spec.isDualPane)
        assertEquals(28, spec.hingeGapDp)
    }
}
