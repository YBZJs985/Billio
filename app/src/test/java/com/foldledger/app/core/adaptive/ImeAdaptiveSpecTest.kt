package com.foldledger.app.core.adaptive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class ImeAdaptiveSpecTest {

    private val formFactors = listOf(
        "OuterPortrait" to Pair(389, 571),
        "InnerLandscape" to Pair(946, 669),
        "InnerPortrait" to Pair(669, 946),
        "PhonePortrait" to Pair(390, 844)
    )

    private val imeRatios = listOf(0.30f, 0.40f, 0.50f, 0.60f)

    @Test
    fun wideNoteKeepsEditorInSamePaneWhileImeOpensAndCloses() {
        val wide = calculateAdaptiveLayoutSpec(860, 608)
        for (bottom in listOf(0, 16, 64, 285, 45, 0)) {
            val result = calculateImeAdaptiveSpec(wide, InputSessionMode.NOTE_IME_INPUT, bottom)
            assertTrue(result.shouldUseHorizontalImeSplit)
            assertEquals(608 - bottom, result.availableHeightDp)
        }
    }

    @Test
    fun noteImeInput_acrossAllFormFactorsAndImeRatios_neverDowngradesLayoutModeAndCollapsesKeypad() {
        formFactors.forEach { (name, dims) ->
            val (widthDp, heightDp) = dims
            val base = calculateAdaptiveLayoutSpec(widthDp, heightDp)

            imeRatios.forEach { ratio ->
                val imeDp = (heightDp * ratio).roundToInt()
                val spec = calculateImeAdaptiveSpec(
                    baseLayoutSpec = base,
                    inputMode = InputSessionMode.NOTE_IME_INPUT,
                    imeBottomDp = imeDp
                )

                assertEquals("$name ratio=$ratio baseMode", base.layoutMode, spec.baseLayoutSpec.layoutMode)
                assertTrue("$name ratio=$ratio imeVisible", spec.isImeVisible)
                assertEquals("$name ratio=$ratio availHeight", heightDp - imeDp, spec.availableHeightDp)
                assertTrue("$name ratio=$ratio hideCustomKeypad", spec.shouldHideCustomKeypad)
                assertTrue("$name ratio=$ratio collapseCategory", spec.shouldCollapseCategoryPicker)

                if (widthDp >= 720) {
                    assertTrue("$name ratio=$ratio horizontalImeSplit", spec.shouldUseHorizontalImeSplit)
                } else {
                    assertFalse("$name ratio=$ratio horizontalImeSplit", spec.shouldUseHorizontalImeSplit)
                }
            }
        }
    }

    @Test
    fun innerLandscapeWithHalfHeightIme_preservesDualPaneSemanticsAndHidesChrome() {
        val base = calculateAdaptiveLayoutSpec(946, 669)
        val ime50 = calculateImeAdaptiveSpec(base, InputSessionMode.NOTE_IME_INPUT, imeBottomDp = 335)

        assertEquals(AppLayoutMode.EXPANDED_DUAL_PANE, ime50.baseLayoutSpec.layoutMode)
        assertEquals(334, ime50.availableHeightDp)
        assertTrue(ime50.shouldUseHorizontalImeSplit)
        assertTrue(ime50.shouldTemporarilyHideChrome)
        assertTrue(ime50.isTightVerticalSpace)
        assertFalse(ime50.isUltraTightVerticalSpace)
    }

    @Test
    fun outerPortraitWith60PercentIme_entersUltraTightSpaceAndSingleRowChips() {
        val base = calculateAdaptiveLayoutSpec(389, 571)
        val ime60 = calculateImeAdaptiveSpec(base, InputSessionMode.NOTE_IME_INPUT, imeBottomDp = 343)

        assertEquals(228, ime60.availableHeightDp)
        assertTrue(ime60.isUltraTightVerticalSpace)
        assertTrue(ime60.shouldTemporarilyHideChrome)
        assertEquals(1, ime60.maxNoteChipRows)
    }

    @Test
    fun quickEntryKeypadMode_keepsCategoryAndKeypadVisibleWithoutIme() {
        val base = calculateAdaptiveLayoutSpec(389, 571)
        val keypadSpec = calculateImeAdaptiveSpec(base, InputSessionMode.QUICK_ENTRY_KEYPAD, imeBottomDp = 0)

        assertFalse(keypadSpec.isImeVisible)
        assertFalse(keypadSpec.shouldHideCustomKeypad)
        assertFalse(keypadSpec.shouldCollapseCategoryPicker)
        assertFalse(keypadSpec.shouldTemporarilyHideChrome)
    }
}
