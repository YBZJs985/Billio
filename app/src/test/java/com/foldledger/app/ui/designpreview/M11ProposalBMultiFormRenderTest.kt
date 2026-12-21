package com.foldledger.app.ui.designpreview

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.InputSessionMode
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.calculateImeAdaptiveSpec
import com.foldledger.app.ui.designpreview.proposalB.ProposalBAdaptiveLedgerScreen
import com.foldledger.app.ui.designpreview.proposalB.ProposalBImeNoteScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

internal fun renderFormFactorScreenshot(
    composeRule: androidx.compose.ui.test.junit4.AndroidComposeTestRule<
        androidx.test.ext.junit.rules.ActivityScenarioRule<ComponentActivity>,
        ComponentActivity
        >,
    outputFileName: String,
    requiredTag: String,
    minWidthPx: Int,
    minHeightPx: Int,
    content: @androidx.compose.runtime.Composable () -> Unit
) {
    val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
    composeRule.setContent {
        CompositionLocalProvider(LocalPreviewFontSet provides fonts) {
            content()
        }
    }
    composeRule.onNodeWithTag(requiredTag).assertIsDisplayed()
    val file = PreviewScreenshotHelper.captureActivityContentScreenshot(
        composeRule = composeRule,
        activity = composeRule.activity,
        outputFileName = outputFileName
    )
    assertTrue("Missing $outputFileName", file.exists())
    val (w, h) = PreviewScreenshotHelper.verifyBitmapNotBlank(file)
    assertTrue("Expected >=${minWidthPx}x${minHeightPx}, got ${w}x${h}", w >= minWidthPx && h >= minHeightPx)
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w389dp-h571dp-480dpi")
class M11OuterImeRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun renderProposalB_outerImeNote() = renderFormFactorScreenshot(
        composeRule = composeRule,
        outputFileName = "proposal_b_outer_ime_note.png",
        requiredTag = "ime_note_done_btn",
        minWidthPx = 1100,
        minHeightPx = 1700
    ) {
        val base = calculateAdaptiveLayoutSpec(389, 571)
        val imeSpec = calculateImeAdaptiveSpec(base, InputSessionMode.NOTE_IME_INPUT, imeBottomDp = 263)
        ProposalBImeNoteScreen(imeSpec = imeSpec, showSimulatedImeRegion = true)
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w946dp-h669dp-400dpi")
class M11InnerLandRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun renderProposalB_innerLandHome() = renderFormFactorScreenshot(
        composeRule = composeRule,
        outputFileName = "proposal_b_inner_land_home.png",
        requiredTag = "proposal_b_dual_pane",
        minWidthPx = 2300,
        minHeightPx = 1600
    ) {
        val spec = calculateAdaptiveLayoutSpec(946, 669)
        ProposalBAdaptiveLedgerScreen(spec = spec, isEntryActive = false)
    }

    @Test
    fun renderProposalB_innerLandEntry() = renderFormFactorScreenshot(
        composeRule = composeRule,
        outputFileName = "proposal_b_inner_land_entry.png",
        requiredTag = "proposal_b_save_btn",
        minWidthPx = 2300,
        minHeightPx = 1600
    ) {
        val spec = calculateAdaptiveLayoutSpec(946, 669)
        ProposalBAdaptiveLedgerScreen(spec = spec, isEntryActive = true)
    }

    @Test
    fun renderProposalB_innerLandImeNote() = renderFormFactorScreenshot(
        composeRule = composeRule,
        outputFileName = "proposal_b_inner_land_ime_note.png",
        requiredTag = "ime_horizontal_split",
        minWidthPx = 2300,
        minHeightPx = 1600
    ) {
        val base = calculateAdaptiveLayoutSpec(946, 669)
        val imeSpec = calculateImeAdaptiveSpec(base, InputSessionMode.NOTE_IME_INPUT, imeBottomDp = 308)
        ProposalBImeNoteScreen(imeSpec = imeSpec, showSimulatedImeRegion = true)
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w669dp-h946dp-400dpi")
class M11InnerPortRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun renderProposalB_innerPortHome() = renderFormFactorScreenshot(
        composeRule = composeRule,
        outputFileName = "proposal_b_inner_port_home.png",
        requiredTag = "proposal_b_nav_rail",
        minWidthPx = 1600,
        minHeightPx = 2300
    ) {
        val spec = calculateAdaptiveLayoutSpec(669, 946)
        ProposalBAdaptiveLedgerScreen(spec = spec, isEntryActive = false)
    }

    @Test
    fun renderProposalB_innerPortHomeBottomNavCompare() = renderFormFactorScreenshot(
        composeRule = composeRule,
        outputFileName = "proposal_b_inner_port_home_bottom_nav_compare.png",
        requiredTag = "proposal_b_add_btn",
        minWidthPx = 1600,
        minHeightPx = 2300
    ) {
        val spec = calculateAdaptiveLayoutSpec(669, 946)
        ProposalBAdaptiveLedgerScreen(
            spec = spec,
            isEntryActive = false,
            forceBottomBarOverrideForCompare = true
        )
    }

    @Test
    fun renderProposalB_innerPortEntry() = renderFormFactorScreenshot(
        composeRule = composeRule,
        outputFileName = "proposal_b_inner_port_entry.png",
        requiredTag = "proposal_b_save_btn",
        minWidthPx = 1600,
        minHeightPx = 2300
    ) {
        val spec = calculateAdaptiveLayoutSpec(669, 946)
        ProposalBAdaptiveLedgerScreen(spec = spec, isEntryActive = true)
    }

    @Test
    fun renderProposalB_innerPortImeNote() = renderFormFactorScreenshot(
        composeRule = composeRule,
        outputFileName = "proposal_b_inner_port_ime_note.png",
        requiredTag = "ime_note_done_btn",
        minWidthPx = 1600,
        minHeightPx = 2300
    ) {
        val base = calculateAdaptiveLayoutSpec(669, 946)
        val imeSpec = calculateImeAdaptiveSpec(base, InputSessionMode.NOTE_IME_INPUT, imeBottomDp = 397)
        ProposalBImeNoteScreen(imeSpec = imeSpec, showSimulatedImeRegion = true)
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-480dpi")
class M11PhoneRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun renderProposalB_phoneHome() = renderFormFactorScreenshot(
        composeRule = composeRule,
        outputFileName = "proposal_b_phone_home.png",
        requiredTag = "proposal_b_add_btn",
        minWidthPx = 1100,
        minHeightPx = 2400
    ) {
        val spec = calculateAdaptiveLayoutSpec(390, 844)
        ProposalBAdaptiveLedgerScreen(spec = spec, isEntryActive = false)
    }

    @Test
    fun renderProposalB_phoneEntry() = renderFormFactorScreenshot(
        composeRule = composeRule,
        outputFileName = "proposal_b_phone_entry.png",
        requiredTag = "proposal_b_save_btn",
        minWidthPx = 1100,
        minHeightPx = 2400
    ) {
        val spec = calculateAdaptiveLayoutSpec(390, 844)
        ProposalBAdaptiveLedgerScreen(spec = spec, isEntryActive = true)
    }

    @Test
    fun renderProposalB_phoneImeNote() = renderFormFactorScreenshot(
        composeRule = composeRule,
        outputFileName = "proposal_b_phone_ime_note.png",
        requiredTag = "ime_note_done_btn",
        minWidthPx = 1100,
        minHeightPx = 2400
    ) {
        val base = calculateAdaptiveLayoutSpec(390, 844)
        val imeSpec = calculateImeAdaptiveSpec(base, InputSessionMode.NOTE_IME_INPUT, imeBottomDp = 354)
        ProposalBImeNoteScreen(imeSpec = imeSpec, showSimulatedImeRegion = true)
    }
}
