package com.foldledger.app.ui.ledger

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.FoldingPosture
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.data.CategoryDeleteImpact
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewIconKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class CategoryDualPaneAndOverlayTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun buildRichCategories(): List<PreviewCategory> {
        val diningSubs = (1..24).map { "餐饮子项$it" }
        val diningIds = diningSubs.mapIndexed { idx, name -> name to (1000L + idx) }.toMap()
        val diningIcons = diningSubs.associateWith { "dining" }

        val first = PreviewCategory(
            id = 1L,
            name = "餐饮",
            icon = PreviewIconKey.DINING,
            subCategories = diningSubs,
            iconKeyOverride = "dining",
            subCategoryIds = diningIds,
            subCategoryIconKeys = diningIcons
        )
        val others = (2L..16L).map { id ->
            val subName = "分类${id}子项1"
            PreviewCategory(
                id = id,
                name = if (id == 16L) "学习末项" else "一级分类$id",
                icon = PreviewIconKey.STUDY,
                subCategories = listOf(subName),
                iconKeyOverride = "study",
                subCategoryIds = mapOf(subName to (2000L + id)),
                subCategoryIconKeys = mapOf(subName to "study")
            )
        }
        return listOf(first) + others
    }

    @Test
    fun p1DualPane_scrollsIndependently_keepsRightVisibleOnBottomSelection_andResetsRightTopOnSwitch() {
        val categories = buildRichCategories()
        val p1Spec = calculateAdaptiveLayoutSpec(860, 608, FoldingPosture.Flat, NavRailSide.RIGHT)

        composeRule.setContent {
            CompositionLocalProvider(LocalReduceMotion provides true) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(860.dp, 608.dp))
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        CategoryManagementSection(
                            expenseCategories = categories,
                            incomeCategories = emptyList(),
                            onCreateCategory = { _, _, _, _ -> },
                            onUpdateCategory = { _, _, _ -> },
                            onReorderCategories = {},
                            onQueryDeleteImpact = { CategoryDeleteImpact(0, 0, 0) },
                            onDeleteCategory = { _, _, _ -> },
                            spec = p1Spec,
                            fillViewportHeight = true,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        // 1. 餐饮（24个二级分类）右侧可独立滚动到最后一个子项
        composeRule.onNodeWithTag("category_dual_right_list").assertIsDisplayed()
        composeRule.onNodeWithTag("category_dual_right_list").performScrollToIndex(6)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("餐饮子项24").assertIsDisplayed()

        // 2. 左侧滚至最底部，选中最后一个分类「学习末项」，右侧内容立即在可见区域且自动归顶
        composeRule.onNodeWithTag("category_dual_left_list").performScrollToIndex(15)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("category_dual_primary_16")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("category_dual_sub_pane").assertIsDisplayed()
        composeRule.onNodeWithText("分类16子项1").assertIsDisplayed()
        // 左侧保留在底部位置，没有被拉回顶部
        composeRule.onNodeWithTag("category_dual_primary_16").assertIsDisplayed()

        // 3. 快速连续切换一级分类，确保最终状态一致无空白或竞争
        composeRule.onNodeWithTag("category_dual_left_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("category_dual_primary_2").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("category_dual_primary_1").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("24 个二级分类").assertIsDisplayed()
        composeRule.onNodeWithText("餐饮子项1").assertIsDisplayed()
    }

    @Test
    fun categoryOverlays_menuTemplateAndDeleteRequireExplicitMigrationTarget() {
        val categories = buildRichCategories().take(3)
        val p1Spec = calculateAdaptiveLayoutSpec(860, 608, FoldingPosture.Flat, NavRailSide.RIGHT)
        var templateImported = false
        var deletedId: Long? = null
        var targetId: Long? = null

        composeRule.setContent {
            CompositionLocalProvider(LocalReduceMotion provides true) {
                Box(modifier = Modifier.size(860.dp, 608.dp)) {
                    CategoryManagementSection(
                        expenseCategories = categories,
                        incomeCategories = emptyList(),
                        onCreateCategory = { _, _, _, _ -> },
                        onUpdateCategory = { _, _, _ -> },
                        onReorderCategories = {},
                        onQueryDeleteImpact = { CategoryDeleteImpact(activeTxCount = 3, totalTxCount = 3, subCategoryCount = 1) },
                        onDeleteCategory = { id, migratePrimary, _ ->
                            deletedId = id
                            targetId = migratePrimary
                        },
                        spec = p1Spec,
                        onImportPersonalTemplate = { templateImported = true },
                        fillViewportHeight = true,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // 打开模板确认弹窗并确认
        composeRule.onNodeWithTag("category_import_template_btn").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("导入个人分类模板").assertIsDisplayed()
        composeRule.onNodeWithText("确认导入").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertTrue(templateImported)

        // 打开三点菜单并进入删除迁移弹窗（验证默认不自动预选首项餐饮）
        composeRule.onAllNodes(hasTestTag("primary_more_menu_btn")).onFirst()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("删除与迁移").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("删除「餐饮」").assertIsDisplayed()
        // 未选目标前点击确认删除不应触发
        composeRule.onNodeWithText("确认删除").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(null, deletedId)

        // 显式选择迁移目标后才可删除迁移
        composeRule.onNodeWithTag("migration_target_2").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("确认删除").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(1L, deletedId)
        assertEquals(2L, targetId)
    }
}
