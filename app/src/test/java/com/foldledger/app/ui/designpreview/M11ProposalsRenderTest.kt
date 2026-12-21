package com.foldledger.app.ui.designpreview

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.ui.designpreview.proposalA.ProposalAOuterEntryScreen
import com.foldledger.app.ui.designpreview.proposalA.ProposalAOuterHomeScreen
import com.foldledger.app.ui.designpreview.proposalB.ProposalBOuterEntryScreen
import com.foldledger.app.ui.designpreview.proposalB.ProposalBOuterHomeScreen
import com.foldledger.app.ui.designpreview.proposalC.ProposalCOuterEntryScreen
import com.foldledger.app.ui.designpreview.proposalC.ProposalCOuterHomeScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w389dp-h571dp-480dpi")
class M11ProposalsRenderTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun renderAndVerify(
        outputFileName: String,
        requiredTag: String,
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
        assertTrue("Expected >=1100x1700, got ${w}x${h}", w >= 1100 && h >= 1700)
    }

    @Test
    fun renderProposalA_outerHome() = renderAndVerify(
        outputFileName = "proposal_a_outer_home.png",
        requiredTag = "proposal_a_add_btn"
    ) { ProposalAOuterHomeScreen() }

    @Test
    fun renderProposalA_outerEntry() = renderAndVerify(
        outputFileName = "proposal_a_outer_entry.png",
        requiredTag = "proposal_a_save_btn"
    ) { ProposalAOuterEntryScreen() }

    @Test
    fun renderProposalB_outerHome() = renderAndVerify(
        outputFileName = "proposal_b_outer_home.png",
        requiredTag = "proposal_b_add_btn"
    ) { ProposalBOuterHomeScreen() }

    @Test
    fun renderProposalB_outerEntry() = renderAndVerify(
        outputFileName = "proposal_b_outer_entry.png",
        requiredTag = "proposal_b_save_btn"
    ) { ProposalBOuterEntryScreen() }

    @Test
    fun renderProposalC_outerHome() = renderAndVerify(
        outputFileName = "proposal_c_outer_home.png",
        requiredTag = "proposal_c_add_btn"
    ) { ProposalCOuterHomeScreen() }

    @Test
    fun renderProposalC_outerEntry() = renderAndVerify(
        outputFileName = "proposal_c_outer_entry.png",
        requiredTag = "proposal_c_save_btn"
    ) { ProposalCOuterEntryScreen() }
}
