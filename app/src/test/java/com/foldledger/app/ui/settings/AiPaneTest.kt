package com.foldledger.app.ui.settings

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.ai.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w393dp-h820dp")
class AiPaneTest {
    @get:Rule val rule = createComposeRule()

    private fun awaitRules() {
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("ai_mode").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("仅本地规则").assertIsSelected()
    }

    private fun openCloudEditor() {
        awaitRules()
        rule.onNodeWithText("＋ 添加新配置").assertDoesNotExist()
        rule.onNodeWithText("云端 API").performClick()
        rule.onNodeWithText("当前使用本地规则").assertExists()
        rule.onNodeWithText("＋ 添加新配置").performClick()
    }

    @Test fun onlyConfigurationAndEditableModel() {
        rule.setContent { AiPane() }
        rule.onNodeWithText("记账与查账").assertDoesNotExist()
        openCloudEditor()
        rule.onNodeWithText("DeepSeek").assertIsSelected()
        rule.onNodeWithText("deepseek-flash").assertExists()
        rule.onNodeWithContentDescription("清除模型名称").assertDoesNotExist()
        rule.onNodeWithContentDescription("模型名称").performClick()
        rule.onNodeWithContentDescription("清除模型名称").performClick()
        rule.onNodeWithContentDescription("模型名称").performTextInput("fast-test")
        rule.onNodeWithText("fast-test").assertExists()
        rule.onNodeWithText("测试连接").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("请先填写 API Key。").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun switchingEndpointRemasksAndDropsDraftKey() {
        rule.setContent { AiPane() }
        openCloudEditor()
        rule.onNodeWithText("自定义").performClick()
        rule.onNodeWithContentDescription("Base URL").performTextInput("https://example.invalid/v1")
        rule.onNodeWithContentDescription("API Key").performTextInput("fake-secret")
        rule.onNodeWithContentDescription("显示密钥").performClick()
        rule.onNodeWithContentDescription("隐藏密钥").assertExists()
        rule.onNodeWithContentDescription("Base URL").performTextReplacement("https://other.invalid/v1")
        rule.onNodeWithContentDescription("显示密钥").assertIsNotEnabled()
        // Editing the cloud tab must not activate a different inference route.
        rule.onNodeWithText("云端 API").assertIsSelected()
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<com.foldledger.app.FoldLedgerApplication>()
        val container = app.appContainer
        assertEquals(AiSettingsMode.RULES, activeAiMode(container.localModels.selected.value, container.aiVault.profiles().auto))
    }

    @Test fun modelCatalogCanExpandWithoutStartingDownloads() {
        rule.setContent { AiPane() }
        awaitRules()
        rule.onNodeWithText("端侧模型包").assertDoesNotExist()
        rule.onNodeWithText("端侧离线模型").performClick()
        rule.onNodeWithText("Qwen3-0.6B").assertExists()
        rule.onNodeWithText("Qwen3-1.7B").assertExists()
        rule.onAllNodesWithText("下载").assertCountEquals(2)
        rule.onAllNodesWithText("导入本地文件").assertCountEquals(2)
        rule.onNodeWithText("端侧模型包").performClick()
        rule.onNodeWithText("Qwen3-0.6B").assertDoesNotExist()
        rule.onNodeWithText("端侧模型包").performClick()
        rule.onNodeWithText("Qwen3-0.6B").assertExists()
    }

    @Test fun samplePreviewCopySwitchAndClear() {
        val context=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val queue=DistillationQueue(context.noBackupFilesDir.resolve("isolated-diagnostic-test.json"))
        queue.add(OrthogonalTagger.tag(NaturalText("老陈付款123.45元")),IntentClass.UNKNOWN,1000)
        val preview=queue.read().preview()
        rule.setContent {
            androidx.compose.foundation.layout.Column { SampleDiagnostics(queue) }
        }
        rule.onNodeWithText("离线样本诊断与导出").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText(preview).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(preview).assertIsDisplayed()
        rule.onNodeWithText("复制 JSONL").performClick()
        rule.onNodeWithText("已复制脱敏样本").assertExists()
        val clip=context.getSystemService(android.content.ClipboardManager::class.java).primaryClip
        assertEquals(preview,clip?.getItemAt(0)?.text?.toString())
        assertTrue("老陈" !in preview && "123.45" !in preview)
        rule.onNode(isToggleable()).performClick()
        rule.waitUntil(5000) { !queue.read().enabled }
        rule.onNodeWithText("清空").performClick()
        rule.onNodeWithText("确认清空").performClick()
        rule.waitUntil(5000) { queue.read().rows.isEmpty() }
        rule.onNodeWithText(preview).assertDoesNotExist()
    }

    @Test fun modelSuggestionIsScopedToOfficialLegacyName() {
        assertTrue(connectionError(AiConfig(), 404).contains("deepseek-flash"))
        assertEquals(errorText(401), connectionError(AiConfig(), 401))
        assertEquals(errorText(404), connectionError(AiConfig(model = "other"), 404))
        assertEquals(errorText(404), connectionError(AiConfig(base = "https://example.invalid/v1"), 404))
    }
}
