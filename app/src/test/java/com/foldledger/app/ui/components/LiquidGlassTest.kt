package com.foldledger.app.ui.components

import com.foldledger.app.ui.runway.featureSnapTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassTest {
    private val pages = listOf(0, 4, 1, 2)

    @Test fun pillMaintainsConcentricInsetsIncludingAtFractionalOffsets() {
        val gap = 5.5f
        for (index in listOf(-.02f, 0f, .5f, 1f, 2f, 2.1f)) {
            val thumb = segmentThumb(917.25f, 104.5f, 3, index, gap)
            val left = index.coerceIn(0f, 2f) * 305.75f
            assertEquals(gap, thumb.top, .001f)
            assertEquals(gap, 104.5f - thumb.bottom, .001f)
            assertEquals(gap, thumb.left - left, .001f)
            assertEquals(gap, left + 305.75f - thumb.right, .001f)
            assertEquals(52.25f, gap + thumb.topLeftCornerRadius.x, .001f)
            assertEquals(52.25f, gap + thumb.bottomRightCornerRadius.x, .001f)
        }
    }

    @Test fun mainSwipesFollowNavigationOrderWithoutWrapping() {
        assertEquals(4, adjacentPage(pages, 0, -80f, 2f, 60f))
        assertEquals(1, adjacentPage(pages, 4, -80f, 0f, 60f))
        assertEquals(2, adjacentPage(pages, 1, -80f, 2f, 60f))
        assertEquals(1, adjacentPage(pages, 2, 80f, 2f, 60f))
        assertEquals(null, adjacentPage(pages, 0, 80f, 2f, 60f))
        assertEquals(null, adjacentPage(pages, 2, -80f, 2f, 60f))
    }

    @Test fun ignoreSubpagesShortAndDiagonalSwipes() {
        assertEquals(null, adjacentPage(pages, 3, 80f, 0f, 60f))
        assertEquals(null, adjacentPage(pages, 1, 59f, 0f, 60f))
        assertEquals(null, adjacentPage(pages, 1, 75f, -60f, 60f))
        assertEquals(null, adjacentPage(pages, 4, -60f, 100f, 60f))
    }

    @Test fun shortSwipesReturnAndLongSwipesSnapOnePage() {
        assertEquals(0, featureSnapTarget(0f, .18f, 0f, 420f))
        assertEquals(1, featureSnapTarget(0f, .19f, 0f, 420f))
        assertEquals(-1, featureSnapTarget(0f, -.6f, 0f, 420f))
        assertEquals(-2, featureSnapTarget(-1f, -1f, 0f, 420f))
    }

    @Test fun flingsRespectTravelDirectionAndIgnoreTapJitter() {
        assertEquals(3, featureSnapTarget(3f, .02f, -999f, 420f))
        assertEquals(4, featureSnapTarget(3f, .08f, -421f, 420f))
        assertEquals(2, featureSnapTarget(3f, -.08f, 421f, 420f))
        assertEquals(3, featureSnapTarget(2.8f, .02f, 0f, 420f))
    }

    @Test fun resistanceHasSoftSymmetricLimits() {
        assertEquals(1.25f, resisted(1.25f, 3), 0f)
        assertEquals(-.0022f, resisted(-.01f, 3), .00002f)
        assertEquals(3f - resisted(-.6f, 3), resisted(3.6f, 3), .00001f)
        assertTrue(resisted(100f, 3) < 3.41f)
    }

    @Test fun velocityProjectsOnlyToAdjacentStopAndCapsStretch() {
        assertEquals(1, landing(1.35f, 0f, 3))
        assertEquals(2, landing(1.35f, 8f, 3))
        assertEquals(1, landing(1.65f, -8f, 3))
        assertEquals(0, landing(-.2f, -50f, 3))
        assertEquals(3, landing(3.2f, 50f, 3))
        assertEquals(0f, stretchFor(0f), 0f)
        assertEquals(.12f, stretchFor(-100f), 0f)
    }

    @Test fun railLensStaysInsideViewportDuringDragAndSpringOvershoot() {
        for (height in listOf(319, 320, 321, 322)) {
            val cell = kotlin.math.round(height / 4f)
            for (scale in listOf(1f, 1.067f, 1.12f)) {
                val extra = (scale - 1f) * cell / 2f
                for (step in -10..70) {
                    val y = railOffset(step / 20f, 4, height, cell, scale)
                    assertTrue(y - extra >= -.001f)
                    assertTrue(y + cell + extra <= height + .001f)
                }
            }
        }
    }

    @Test fun railLensSettlesFlushAtBothEndsEvenWithFractionalCells() {
        assertEquals(0f, railOffset(0f, 4, 321, 80f, 1f), 0f)
        assertEquals(241f, railOffset(3f, 4, 321, 80f, 1f), 0f)
        assertEquals(80f, railOffset(1f, 4, 320, 80f, 1f), 0f)
        assertEquals(0f, railOffset(0f, 1, 0, 0f, 1f), 0f)
    }
}
