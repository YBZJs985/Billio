package com.foldledger.app.ui.designpreview

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.CutoutBoundsDp
import com.foldledger.app.core.adaptive.DisplayCutoutInfo
import com.foldledger.app.core.adaptive.InputSessionMode
import com.foldledger.app.core.adaptive.LocalDisplayCutoutInfo
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.calculateImeAdaptiveSpec
import com.foldledger.app.ui.designpreview.redesign.RedesignAdaptiveLedgerScreen
import com.foldledger.app.ui.designpreview.redesign.RedesignImeNoteScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private fun renderM11RScreenshot(
    composeRule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>,
    outputFileName: String,
    requiredTag: String,
    minWidthPx: Int,
    minHeightPx: Int,
    cutoutInfo: DisplayCutoutInfo = DisplayCutoutInfo.Empty,
    outputSubDir: String = "design-review/M1.1R",
    content: @androidx.compose.runtime.Composable () -> Unit
) {
    val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
    composeRule.setContent {
        CompositionLocalProvider(
            LocalPreviewFontSet provides fonts,
            LocalDisplayCutoutInfo provides cutoutInfo
        ) {
            content()
        }
    }
    composeRule.onNodeWithTag(requiredTag).assertIsDisplayed()
    val outDir = PreviewScreenshotHelper.resolveOutputDir(outputSubDir)
    val file = PreviewScreenshotHelper.captureActivityContentScreenshot(
        composeRule = composeRule,
        activity = composeRule.activity,
        outputFileName = outputFileName,
        targetDir = outDir
    )
    assertTrue("Missing $outputFileName", file.exists())
    val (w, h) = PreviewScreenshotHelper.verifyBitmapNotBlank(file)
    assertTrue("Expected >=${minWidthPx}x${minHeightPx}, got ${w}x${h}", w >= minWidthPx && h >= minHeightPx)
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w389dp-h571dp-480dpi")
class M11ROuterRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun renderRedesignP0OuterHome() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "redesign_p0_outer_home.png",
        requiredTag = "redesign_add_btn",
        minWidthPx = 1100,
        minHeightPx = 1700
    ) {
        val spec = calculateAdaptiveLayoutSpec(389, 571)
        RedesignAdaptiveLedgerScreen(spec = spec, isEntryActive = false)
    }

    @Test
    fun renderRedesignP0OuterEntry() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "redesign_p0_outer_entry.png",
        requiredTag = "redesign_save_btn",
        minWidthPx = 1100,
        minHeightPx = 1700
    ) {
        val spec = calculateAdaptiveLayoutSpec(389, 571)
        RedesignAdaptiveLedgerScreen(spec = spec, isEntryActive = true)
    }

    @Test
    fun renderRedesignP0OuterImeNote() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "redesign_p0_outer_ime_note.png",
        requiredTag = "ime_note_done_btn",
        minWidthPx = 1100,
        minHeightPx = 1700
    ) {
        val base = calculateAdaptiveLayoutSpec(389, 571)
        val imeSpec = calculateImeAdaptiveSpec(base, InputSessionMode.NOTE_IME_INPUT, imeBottomDp = 260)
        RedesignImeNoteScreen(imeSpec = imeSpec, showSimulatedImeRegion = true)
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w946dp-h669dp-400dpi")
class M11RInnerLandRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val topRightCornerCutout = DisplayCutoutInfo(
        boundingRectsDp = listOf(CutoutBoundsDp(leftDp = 900f, topDp = 8f, rightDp = 928f, bottomDp = 36f))
    )

    @Test
    fun renderRedesignP1InnerLandHome() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "redesign_p1_inner_land_home.png",
        requiredTag = "redesign_dual_pane",
        minWidthPx = 2300,
        minHeightPx = 1600,
        cutoutInfo = topRightCornerCutout
    ) {
        val spec = calculateAdaptiveLayoutSpec(946, 669)
        RedesignAdaptiveLedgerScreen(spec = spec, isEntryActive = false)
    }

    @Test
    fun renderRedesignP1InnerLandEntry() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "redesign_p1_inner_land_entry.png",
        requiredTag = "redesign_save_btn",
        minWidthPx = 2300,
        minHeightPx = 1600,
        cutoutInfo = topRightCornerCutout
    ) {
        val spec = calculateAdaptiveLayoutSpec(946, 669)
        RedesignAdaptiveLedgerScreen(spec = spec, isEntryActive = true)
    }

    @Test
    fun renderRedesignP1InnerLandImeNote() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "redesign_p1_inner_land_ime_note.png",
        requiredTag = "ime_horizontal_split",
        minWidthPx = 2300,
        minHeightPx = 1600,
        cutoutInfo = topRightCornerCutout
    ) {
        val base = calculateAdaptiveLayoutSpec(946, 669)
        val imeSpec = calculateImeAdaptiveSpec(base, InputSessionMode.NOTE_IME_INPUT, imeBottomDp = 308)
        RedesignImeNoteScreen(imeSpec = imeSpec, showSimulatedImeRegion = true)
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w669dp-h946dp-400dpi")
class M11RInnerPortRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun renderRedesignP2InnerPortHome() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "redesign_p2_inner_port_home.png",
        requiredTag = "redesign_p2_reorganized_summary",
        minWidthPx = 1600,
        minHeightPx = 2300
    ) {
        val spec = calculateAdaptiveLayoutSpec(669, 946)
        RedesignAdaptiveLedgerScreen(spec = spec, isEntryActive = false)
    }

    @Test
    fun renderRedesignP2InnerPortEntry() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "redesign_p2_inner_port_entry.png",
        requiredTag = "redesign_save_btn",
        minWidthPx = 1600,
        minHeightPx = 2300
    ) {
        val spec = calculateAdaptiveLayoutSpec(669, 946)
        RedesignAdaptiveLedgerScreen(spec = spec, isEntryActive = true)
    }

    @Test
    fun renderRedesignP2InnerPortImeNote() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "redesign_p2_inner_port_ime_note.png",
        requiredTag = "ime_note_done_btn",
        minWidthPx = 1600,
        minHeightPx = 2300
    ) {
        val base = calculateAdaptiveLayoutSpec(669, 946)
        val imeSpec = calculateImeAdaptiveSpec(base, InputSessionMode.NOTE_IME_INPUT, imeBottomDp = 397)
        RedesignImeNoteScreen(imeSpec = imeSpec, showSimulatedImeRegion = true)
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w425dp-h623dp-440dpi")
class M11RRealOuter425x623RenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun renderRealP0OuterHome425x623() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "real_p0_425x623_home.png",
        requiredTag = "redesign_add_btn",
        minWidthPx = 1100,
        minHeightPx = 1600,
        outputSubDir = "design-review/M1.1R/real-dp"
    ) {
        RedesignAdaptiveLedgerScreen(spec = calculateAdaptiveLayoutSpec(425, 623), isEntryActive = false)
    }

    @Test
    fun renderRealP0OuterEntry425x623() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "real_p0_425x623_entry.png",
        requiredTag = "redesign_save_btn",
        minWidthPx = 1100,
        minHeightPx = 1600,
        outputSubDir = "design-review/M1.1R/real-dp"
    ) {
        RedesignAdaptiveLedgerScreen(spec = calculateAdaptiveLayoutSpec(425, 623), isEntryActive = true)
    }

    @Test
    fun renderRealP0OuterIme425x623() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "real_p0_425x623_ime.png",
        requiredTag = "ime_note_done_btn",
        minWidthPx = 1100,
        minHeightPx = 1600,
        outputSubDir = "design-review/M1.1R/real-dp"
    ) {
        val base = calculateAdaptiveLayoutSpec(425, 623)
        val imeSpec = calculateImeAdaptiveSpec(base, InputSessionMode.NOTE_IME_INPUT, imeBottomDp = 280)
        RedesignImeNoteScreen(imeSpec = imeSpec, showSimulatedImeRegion = true)
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w860dp-h608dp-440dpi")
class M11RRealInnerLand860x608RenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val simulatedTopRightCutout = DisplayCutoutInfo(
        boundingRectsDp = listOf(CutoutBoundsDp(810f, 6f, 838f, 34f))
    )

    @Test
    fun renderRealP1InnerLandHome860x608() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "real_p1_860x608_home.png",
        requiredTag = "redesign_rail_add_btn",
        minWidthPx = 2200,
        minHeightPx = 1600,
        cutoutInfo = simulatedTopRightCutout,
        outputSubDir = "design-review/M1.1R/real-dp"
    ) {
        RedesignAdaptiveLedgerScreen(spec = calculateAdaptiveLayoutSpec(860, 608), isEntryActive = false)
    }

    @Test
    fun renderRealP1InnerLandEntry860x608() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "real_p1_860x608_entry.png",
        requiredTag = "redesign_save_btn",
        minWidthPx = 2200,
        minHeightPx = 1600,
        cutoutInfo = simulatedTopRightCutout,
        outputSubDir = "design-review/M1.1R/real-dp"
    ) {
        RedesignAdaptiveLedgerScreen(spec = calculateAdaptiveLayoutSpec(860, 608), isEntryActive = true)
    }

    @Test
    fun renderRealP1InnerLandIme860x608() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "real_p1_860x608_ime.png",
        requiredTag = "ime_note_done_btn",
        minWidthPx = 2200,
        minHeightPx = 1600,
        cutoutInfo = simulatedTopRightCutout,
        outputSubDir = "design-review/M1.1R/real-dp"
    ) {
        val base = calculateAdaptiveLayoutSpec(860, 608)
        val imeSpec = calculateImeAdaptiveSpec(base, InputSessionMode.NOTE_IME_INPUT, imeBottomDp = 274)
        RedesignImeNoteScreen(imeSpec = imeSpec, showSimulatedImeRegion = true)
    }

    @Test
    fun renderRealP1InnerLandStats860x608() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "real_p1_860x608_stats.png",
        requiredTag = "redesign_stats_workspace",
        minWidthPx = 2200,
        minHeightPx = 1600,
        cutoutInfo = simulatedTopRightCutout,
        outputSubDir = "design-review/M1.1R/real-dp"
    ) {
        RedesignAdaptiveLedgerScreen(
            spec = calculateAdaptiveLayoutSpec(860, 608),
            isEntryActive = false,
            selectedTabIndex = 1
        )
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w608dp-h860dp-440dpi")
class M11RRealInnerPort608x860RenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun renderRealP2InnerPortHome608x860() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "real_p2_608x860_home.png",
        requiredTag = "redesign_rail_add_btn",
        minWidthPx = 1600,
        minHeightPx = 2200,
        outputSubDir = "design-review/M1.1R/real-dp"
    ) {
        RedesignAdaptiveLedgerScreen(spec = calculateAdaptiveLayoutSpec(608, 860), isEntryActive = false)
    }

    @Test
    fun renderRealP2InnerPortEntry608x860() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "real_p2_608x860_entry.png",
        requiredTag = "redesign_save_btn",
        minWidthPx = 1600,
        minHeightPx = 2200,
        outputSubDir = "design-review/M1.1R/real-dp"
    ) {
        RedesignAdaptiveLedgerScreen(spec = calculateAdaptiveLayoutSpec(608, 860), isEntryActive = true)
    }

    @Test
    fun renderRealP2InnerPortIme608x860() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "real_p2_608x860_ime.png",
        requiredTag = "ime_note_done_btn",
        minWidthPx = 1600,
        minHeightPx = 2200,
        outputSubDir = "design-review/M1.1R/real-dp"
    ) {
        val base = calculateAdaptiveLayoutSpec(608, 860)
        val imeSpec = calculateImeAdaptiveSpec(base, InputSessionMode.NOTE_IME_INPUT, imeBottomDp = 387)
        RedesignImeNoteScreen(imeSpec = imeSpec, showSimulatedImeRegion = true)
    }

    @Test
    fun renderRealP2InnerPortStats608x860() = renderM11RScreenshot(
        composeRule = composeRule,
        outputFileName = "real_p2_608x860_stats.png",
        requiredTag = "redesign_stats_workspace",
        minWidthPx = 1600,
        minHeightPx = 2200,
        outputSubDir = "design-review/M1.1R/real-dp"
    ) {
        RedesignAdaptiveLedgerScreen(
            spec = calculateAdaptiveLayoutSpec(608, 860),
            isEntryActive = false,
            selectedTabIndex = 1
        )
    }
}
