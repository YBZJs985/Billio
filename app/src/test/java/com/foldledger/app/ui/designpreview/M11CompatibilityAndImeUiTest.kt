package com.foldledger.app.ui.designpreview

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.InputSessionMode
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.calculateImeAdaptiveSpec
import com.foldledger.app.ui.designpreview.proposalB.ProposalBAdaptiveLedgerScreen
import com.foldledger.app.ui.designpreview.proposalB.ProposalBImeNoteScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class M11CompatibilityAndImeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun compact360x640WithFontScale130_keepsEntrySaveButtonReachable() {
        val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
        composeRule.setContent {
            CompositionLocalProvider(LocalPreviewFontSet provides fonts) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(360.dp, 640.dp)) then
                        DeviceConfigurationOverride.FontScale(1.3f)
                ) {
                    val spec = calculateAdaptiveLayoutSpec(360, 640)
                    ProposalBAdaptiveLedgerScreen(spec = spec, isEntryActive = true)
                }
            }
        }
        composeRule.onNodeWithTag("proposal_b_save_btn").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun compactLandscape640x360_keepsHomeAndEntryReachable() {
        val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
        var entryActive by mutableStateOf(false)
        composeRule.setContent {
            CompositionLocalProvider(LocalPreviewFontSet provides fonts) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(640.dp, 360.dp))
                ) {
                    val spec = calculateAdaptiveLayoutSpec(640, 360)
                    ProposalBAdaptiveLedgerScreen(spec = spec, isEntryActive = entryActive)
                }
            }
        }
        composeRule.onNodeWithTag("proposal_b_rail_add_btn").assertIsDisplayed()
        entryActive = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("proposal_b_save_btn").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun imeRatios30to60_acrossAllFormFactors_keepContextInputSuggestionsAndDoneButtonReachable() {
        val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
        val formFactors = listOf(
            389 to 571,
            946 to 669,
            669 to 946,
            390 to 844
        )
        val ratios = listOf(0.30f, 0.40f, 0.50f, 0.60f)

        var activeSize by mutableStateOf(389 to 571)
        var activeRatio by mutableStateOf(0.40f)
        var showIme by mutableStateOf(true)

        composeRule.setContent {
            val (w, h) = activeSize
            val imeDp = (h * activeRatio).roundToInt()
            val baseSpec = calculateAdaptiveLayoutSpec(w, h)
            val imeSpec = calculateImeAdaptiveSpec(baseSpec, InputSessionMode.NOTE_IME_INPUT, imeDp)

            CompositionLocalProvider(LocalPreviewFontSet provides fonts) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(w.dp, h.dp))
                ) {
                    Box(modifier = Modifier.size(w.dp, h.dp)) {
                        if (showIme) {
                            ProposalBImeNoteScreen(
                                imeSpec = imeSpec,
                                draft = PreviewSampleData.defaultDraft,
                                showSimulatedImeRegion = true
                            )
                        } else {
                            ProposalBAdaptiveLedgerScreen(
                                spec = baseSpec,
                                isEntryActive = true,
                                draft = PreviewSampleData.defaultDraft
                            )
                        }
                    }
                }
            }
        }

        formFactors.forEach { size ->
            ratios.forEach { ratio ->
                activeSize = size
                activeRatio = ratio
                showIme = true
                composeRule.waitForIdle()

                composeRule.onNodeWithTag("ime_note_summary").performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithTag("ime_note_input").performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithTag("ime_note_suggestions").performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithTag("ime_note_done_btn").performScrollTo().assertIsDisplayed()
            }
        }

        // 模拟收起键盘回到原记账页：草稿金额与备注完整保留，不意外提交
        showIme = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("proposal_b_save_btn").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("手冲咖啡", useUnmergedTree = true).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("38.50", substring = true, useUnmergedTree = true).onFirst().assertIsDisplayed()
    }
}
