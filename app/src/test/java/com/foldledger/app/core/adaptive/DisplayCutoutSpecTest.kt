package com.foldledger.app.core.adaptive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayCutoutSpecTest {

    @Test
    fun emptyCutout_producesZeroClearanceEverywhere() {
        val railClearance = calculateRailTopCutoutClearanceDp(
            cutoutInfo = DisplayCutoutInfo.Empty,
            windowWidthDp = 946f,
            railSide = NavRailSide.RIGHT,
            railWidthDp = 72f
        )
        val clusterClearance = calculateTopHeaderCutoutClearance(
            cutoutInfo = DisplayCutoutInfo.Empty,
            slotLeftDp = 400f,
            slotRightDp = 946f,
            slotTopDp = 0f,
            slotHeightDp = 52f
        )
        assertEquals(0f, railClearance, 0.01f)
        assertEquals(0f, clusterClearance.topDp, 0.01f)
        assertEquals(0f, clusterClearance.startDp, 0.01f)
        assertEquals(0f, clusterClearance.endDp, 0.01f)
    }

    @Test
    fun topRightCutout_insideRightRail_onlyShiftsRightRailLocallyAndLeavesContentUnaffected() {
        val topRightCutout = DisplayCutoutInfo(
            boundingRectsDp = listOf(
                CutoutBoundsDp(leftDp = 900f, topDp = 8f, rightDp = 928f, bottomDp = 36f)
            )
        )
        val railClearance = calculateRailTopCutoutClearanceDp(
            cutoutInfo = topRightCutout,
            windowWidthDp = 946f,
            railSide = NavRailSide.RIGHT,
            railWidthDp = 72f,
            baseTopInsetDp = 0f
        )
        val contentTopRightClearance = calculateTopHeaderCutoutClearance(
            cutoutInfo = topRightCutout,
            slotLeftDp = 430f,
            slotRightDp = 874f,
            slotTopDp = 0f,
            slotHeightDp = 52f
        )
        assertTrue("Expected positive rail top clearance, was $railClearance", railClearance >= 44f)
        assertEquals(0f, contentTopRightClearance.topDp, 0.01f)
        assertEquals(0f, contentTopRightClearance.endDp, 0.01f)
    }

    @Test
    fun topRightCutout_whenRailHiddenInImeMode_shiftsTopRightClusterEndInsteadOfWholePageTop() {
        val topRightCutout = DisplayCutoutInfo(
            boundingRectsDp = listOf(
                CutoutBoundsDp(leftDp = 900f, topDp = 8f, rightDp = 928f, bottomDp = 36f)
            )
        )
        val imeHeaderClearance = calculateTopHeaderCutoutClearance(
            cutoutInfo = topRightCutout,
            slotLeftDp = 500f,
            slotRightDp = 946f,
            slotTopDp = 0f,
            slotHeightDp = 52f
        )
        assertEquals(0f, imeHeaderClearance.topDp, 0.01f)
        assertTrue("Expected end clearance >= 54dp, was ${imeHeaderClearance.endDp}", imeHeaderClearance.endDp >= 54f)
    }

    @Test
    fun leftRailAndTopLeftOrCenterCutouts_computeStartAndTopFallbackCorrectly() {
        val topLeftCutout = DisplayCutoutInfo(
            boundingRectsDp = listOf(CutoutBoundsDp(leftDp = 16f, topDp = 6f, rightDp = 44f, bottomDp = 34f))
        )
        val leftRailClearance = calculateRailTopCutoutClearanceDp(
            cutoutInfo = topLeftCutout,
            windowWidthDp = 946f,
            railSide = NavRailSide.LEFT,
            railWidthDp = 72f
        )
        assertTrue(leftRailClearance >= 42f)

        val headerStartClearance = calculateTopHeaderCutoutClearance(
            cutoutInfo = topLeftCutout,
            slotLeftDp = 0f,
            slotRightDp = 389f,
            slotTopDp = 0f,
            slotHeightDp = 52f
        )
        assertTrue(headerStartClearance.startDp >= 52f)
        assertEquals(0f, headerStartClearance.topDp, 0.01f)

        val centerCutout = DisplayCutoutInfo(
            boundingRectsDp = listOf(CutoutBoundsDp(leftDp = 175f, topDp = 4f, rightDp = 215f, bottomDp = 32f))
        )
        val centerTopClearance = calculateTopHeaderCutoutClearance(
            cutoutInfo = centerCutout,
            slotLeftDp = 0f,
            slotRightDp = 389f,
            slotTopDp = 0f,
            slotHeightDp = 52f
        )
        assertTrue(centerTopClearance.topDp >= 40f)

        val shifted = centerCutout.offsetToLocalContainer(dxDp = 0f, dyDp = -40f)
        val shiftedClearance = calculateTopHeaderCutoutClearance(
            cutoutInfo = shifted,
            slotLeftDp = 0f,
            slotRightDp = 389f,
            slotTopDp = 0f,
            slotHeightDp = 52f
        )
        assertEquals(0f, shiftedClearance.topDp, 0.01f)

        // 当物理开孔已完全处于 statusBarsPadding 上方（例如 bottomDp = -4dp，在 8dp safetyMargin 之内），
        // 绝不能对下方内容容器头部误施加 startDp / endDp / topDp 缩进
        val clearedByStatusBar = DisplayCutoutInfo(
            boundingRectsDp = listOf(CutoutBoundsDp(leftDp = 24f, topDp = -28f, rightDp = 54f, bottomDp = -4f))
        )
        val headerAfterStatusBar = calculateTopHeaderCutoutClearance(
            cutoutInfo = clearedByStatusBar,
            slotLeftDp = 0f,
            slotRightDp = 528f,
            slotTopDp = 0f,
            slotHeightDp = 56f
        )
        assertEquals(0f, headerAfterStatusBar.startDp, 0.01f)
        assertEquals(0f, headerAfterStatusBar.endDp, 0.01f)
        assertEquals(0f, headerAfterStatusBar.topDp, 0.01f)
    }
}
