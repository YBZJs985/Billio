package com.foldledger.app.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.BuildConfig
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.FoldingPosture
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.data.CategoryDeleteImpact
import com.foldledger.app.ui.components.FeedbackController
import com.foldledger.app.ui.components.KeySoundStyle
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.SaveSoundStyle
import com.foldledger.app.ui.designpreview.PreviewSampleData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class SettingsWorkspaceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun buildCallbacks(
        spec: AdaptiveLayoutSpec,
        feedback: FeedbackController,
        onRailChange: (NavRailSide) -> Unit = {}
    ) = SettingsWorkspaceCallbacks(
        spec = spec,
        feedbackController = feedback,
        expenseCategories = PreviewSampleData.expenseCategories,
        incomeCategories = PreviewSampleData.incomeCategories,
        archivedCategoryCount = 2,
        importBatchCount = 1,
        notificationAvailable = false,
        onNavRailSideChange = onRailChange,
        onCreateCategory = { _, _, _, _ -> },
        onUpdateCategory = { _, _, _ -> },
        onReorderCategories = {},
        onQueryDeleteImpact = { CategoryDeleteImpact(0, 0, 0) },
        onDeleteCategory = { _, _, _ -> },
        onOpenOrganizeSheet = {},
        onImportPersonalTemplate = {},
        onOpenDataManagement = {},
        onStartQuickImport = {},
        onEnableNotifications = {}
    )

    @Test
    fun p0Portrait_navigatesDirectoryToFeedbackAndAboutAndBack() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val feedback = FeedbackController(context)
        val p0Spec = calculateAdaptiveLayoutSpec(425, 623, FoldingPosture.Flat, NavRailSide.RIGHT)

        composeRule.setContent {
            CompositionLocalProvider(LocalReduceMotion provides true) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(425.dp, 623.dp))) {
                    Box(Modifier.fillMaxSize()) {
                        SettingsWorkspace(
                            callbacks = buildCallbacks(p0Spec, feedback),
                            topCutoutClearance = LocalizedCutoutClearance()
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("settings_directory_root").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_entry_feedback").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_detail_feedback").assertIsDisplayed()
        composeRule.onNodeWithText("键盘按键音").assertIsDisplayed()
        composeRule.onNodeWithText("记账成功音效").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_back_btn").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_directory_root").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_entry_about").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Billio 折叠记账").assertCountEquals(1)
        composeRule.onNodeWithText(BuildConfig.VERSION_NAME).assertIsDisplayed()
        composeRule.onAllNodesWithText("包名").assertCountEquals(0)
        composeRule.onAllNodesWithText(BuildConfig.APPLICATION_ID).assertCountEquals(0)
        composeRule.onNodeWithText("意见反馈").assertIsDisplayed()
        composeRule.onAllNodesWithText("Apache-2.0").assertCountEquals(0)
        composeRule.onNodeWithText("开源组件").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText("Apache-2.0").assertExists()
        composeRule.onNodeWithText("Jetpack Compose", substring = true).assertExists()
        composeRule.onNodeWithText("开源组件").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onAllNodesWithText("Apache-2.0").assertCountEquals(0)
        composeRule.onNodeWithTag("settings_back_btn").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("settings_directory_root").assertIsDisplayed()
        feedback.close()
    }

    @Test
    fun p1DualPane_showsDirectoryAndDetailSideBySide_andSwitchesNavRailSide() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val feedback = FeedbackController(context)
        val p1Spec = calculateAdaptiveLayoutSpec(860, 608, FoldingPosture.Flat, NavRailSide.RIGHT)
        var railSide = NavRailSide.RIGHT

        composeRule.setContent {
            CompositionLocalProvider(LocalReduceMotion provides true) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(860.dp, 608.dp))) {
                    Box(Modifier.fillMaxSize()) {
                        SettingsWorkspace(
                            callbacks = buildCallbacks(p1Spec, feedback) { railSide = it },
                            topCutoutClearance = LocalizedCutoutClearance()
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("settings_dual_directory").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_dual_detail").assertIsDisplayed()
        composeRule.onNodeWithTag("category_management_section").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_entry_appearance").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_detail_appearance").assertIsDisplayed()
        composeRule.onNodeWithText("居左").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(NavRailSide.LEFT, railSide)
        feedback.close()
    }

    @Test
    fun p0Portrait_soundStyleChipsAndSideBySideFeedbackStatusWork() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val feedback = FeedbackController(context)
        val p0Spec = calculateAdaptiveLayoutSpec(425, 623, FoldingPosture.Flat, NavRailSide.RIGHT)

        composeRule.setContent {
            CompositionLocalProvider(LocalReduceMotion provides true) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(425.dp, 623.dp))) {
                    Box(Modifier.fillMaxSize()) {
                        SettingsWorkspace(
                            callbacks = buildCallbacks(p0Spec, feedback),
                            topCutoutClearance = LocalizedCutoutClearance()
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("settings_entry_feedback").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sound_key_style_wooden").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("sound_save_style_coin").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(KeySoundStyle.WOODEN, feedback.keySoundStyle)
        assertEquals(SaveSoundStyle.COIN, feedback.saveSoundStyle)
        composeRule.onNodeWithText("试听与音频状态").assertIsDisplayed()
        feedback.close()
    }
}
