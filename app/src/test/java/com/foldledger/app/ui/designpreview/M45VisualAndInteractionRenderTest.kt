package com.foldledger.app.ui.designpreview

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.DisplayCutoutInfo
import com.foldledger.app.core.adaptive.LocalAdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.LocalDisplayCutoutInfo
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.data.CategoryDeleteImpact
import com.foldledger.app.core.data.CategoryOperationPreview
import com.foldledger.app.core.data.PersonalCategoryTemplateCatalog
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.designsystem.CategoryIconCatalog
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.EdgeAwareLazyListCard
import com.foldledger.app.ui.components.FoldLedgerConfirmDialog
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import com.foldledger.app.ui.ledger.CategoryManagementSection
import com.foldledger.app.ui.ledger.CategoryOrganizationSheet
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private object M45RenderFixtures {
    private val built by lazy {
        var nextId = 1L
        val exp = mutableListOf<PreviewCategory>()
        val inc = mutableListOf<PreviewCategory>()
        val entities = mutableListOf<CategoryEntity>()
        val now = 1796342400000L
        for (p in PersonalCategoryTemplateCatalog.xiaoheiPersonalTemplate) {
            val pid = nextId++
            entities.add(
                CategoryEntity(
                    id = pid,
                    parentId = null,
                    type = p.type,
                    name = p.name,
                    iconKey = p.iconKey,
                    colorToken = "default",
                    sortOrder = p.sortOrder,
                    isArchived = false,
                    isSystemDefault = false,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now
                )
            )
            val subNames = p.subCategories.map { it.name }
            val subIds = linkedMapOf<String, Long>()
            val subIcons = linkedMapOf<String, String>()
            for (s in p.subCategories) {
                val sid = nextId++
                subIds[s.name] = sid
                subIcons[s.name] = s.iconKey
                entities.add(
                    CategoryEntity(
                        id = sid,
                        parentId = pid,
                        type = p.type,
                        name = s.name,
                        iconKey = s.iconKey,
                        colorToken = "default",
                        sortOrder = s.sortOrder,
                        isArchived = false,
                        isSystemDefault = false,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now
                    )
                )
            }
            val item = PreviewCategory(
                id = pid,
                name = p.name,
                icon = PreviewIconKey.OTHER,
                subCategories = subNames,
                iconKeyOverride = p.iconKey,
                subCategoryIds = subIds,
                subCategoryIconKeys = subIcons
            )
            if (p.type == TransactionType.EXPENSE) exp.add(item) else inc.add(item)
        }
        Triple(exp.toList(), inc.toList(), entities.toList())
    }

    val expenseCategories: List<PreviewCategory> get() = built.first
    val incomeCategories: List<PreviewCategory> get() = built.second
    val allEntities: List<CategoryEntity> get() = built.third
}

private fun renderM45Screenshot(
    composeRule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>,
    outputFileName: String,
    captureAllWindows: Boolean = false,
    beforeCapture: () -> Unit = {},
    content: @Composable () -> Unit
) {
    CategoryIconCatalog.preload(composeRule.activity)
    val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
    composeRule.setContent {
        CompositionLocalProvider(
            LocalPreviewFontSet provides fonts,
            LocalDisplayCutoutInfo provides DisplayCutoutInfo.Empty,
            LocalReduceMotion provides true
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(RedesignTokens.CanvasBg)
            ) {
                content()
            }
        }
    }
    beforeCapture()
    composeRule.waitForIdle()
    Thread.sleep(650L)
    composeRule.waitForIdle()
    Thread.sleep(150L)
    composeRule.waitForIdle()
    val outDir = PreviewScreenshotHelper.resolveOutputDir("design-review/M4.5")
    val file = if (captureAllWindows) {
        PreviewScreenshotHelper.captureAllWindowsScreenshot(composeRule, composeRule.activity, outputFileName, outDir)
    } else {
        PreviewScreenshotHelper.captureActivityContentScreenshot(composeRule, composeRule.activity, outputFileName, outDir)
    }
    assertTrue("Missing $outputFileName", file.exists())
    val (w, h) = PreviewScreenshotHelper.verifyBitmapNotBlank(file)
    assertTrue("Image too small: ${w}x${h}", w >= 800 && h >= 800)
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w389dp-h571dp-480dpi")
class M45P0OuterRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun renderEdgeScrollMidAndBottom() {
        val listState = LazyListState()
        val rows = (1..24).map { "合成历史消费条目 #$it" }
        renderM45Screenshot(
            composeRule = composeRule,
            outputFileName = "m45_p0_edge_scroll_mid.png"
        ) {
            val spec = calculateAdaptiveLayoutSpec(389, 571)
            CompositionLocalProvider(LocalAdaptiveLayoutSpec provides spec) {
                Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Text(
                        text = "账单列表",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = RedesignTokens.InkPrimary,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    EdgeAwareLazyListCard(
                        listState = listState,
                        modifier = Modifier.fillMaxSize(),
                        bottomOuterMargin = 14.dp,
                        listTestTag = "m45_p0_edge_list"
                    ) {
                        items(rows) { label ->
                            Row(
                                modifier = Modifier.fillMaxWidth().height(42.dp).padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(label, fontSize = 14.sp, color = RedesignTokens.InkPrimary)
                                Text("-28.00", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = RedesignTokens.InkPrimary)
                            }
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithTag("m45_p0_edge_list").performScrollToIndex(rows.lastIndex)
        composeRule.waitForIdle()
        val bottomFile = PreviewScreenshotHelper.captureActivityContentScreenshot(
            composeRule,
            composeRule.activity,
            "m45_p0_edge_scroll_bottom.png",
            PreviewScreenshotHelper.resolveOutputDir("design-review/M4.5")
        )
        PreviewScreenshotHelper.verifyBitmapNotBlank(bottomFile)
    }

    @Test
    fun renderLightNeumorphicConfirmDialog() {
        renderM45Screenshot(
            composeRule = composeRule,
            outputFileName = "m45_p0_overlay_action_and_confirm.png",
            captureAllWindows = true
        ) {
            val spec = calculateAdaptiveLayoutSpec(389, 571)
            CompositionLocalProvider(LocalAdaptiveLayoutSpec provides spec) {
                Box(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                    CategoryManagementSection(
                        expenseCategories = M45RenderFixtures.expenseCategories,
                        incomeCategories = M45RenderFixtures.incomeCategories,
                        onCreateCategory = { _, _, _, _ -> },
                        onUpdateCategory = { _, _, _ -> },
                        onReorderCategories = {},
                        onQueryDeleteImpact = { CategoryDeleteImpact(0, 0, 0) },
                        onDeleteCategory = { _, _, _ -> },
                        spec = spec,
                        onOpenOrganizeSheet = {},
                        onImportPersonalTemplate = {}
                    )
                }
                FoldLedgerConfirmDialog(
                    title = "迁移「洗护」至「购物」",
                    message = "仅调整所属一级分类，保留原有账单金额、日期与备注。",
                    confirmText = "确认迁移",
                    onConfirm = {},
                    onDismiss = {}
                ) {
                    Text("关联活跃账单：12 笔", fontSize = 13.sp, color = RedesignTokens.InkPrimary)
                    Text("预计总收支变动：0.00 元", fontSize = 12.5.sp, color = RedesignTokens.InkSecondary)
                }
            }
        }
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w946dp-h669dp-480dpi")
class M45P1InnerLandscapeRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun renderDualPaneBottomSelected() {
        val spec = calculateAdaptiveLayoutSpec(946, 669, navRailSide = NavRailSide.RIGHT)
        renderM45Screenshot(
            composeRule = composeRule,
            outputFileName = "m45_p1_dual_pane_bottom_selected.png",
            beforeCapture = {
                composeRule.onNodeWithTag("category_dual_left_list").performScrollToIndex(M45RenderFixtures.expenseCategories.lastIndex)
                composeRule.onNodeWithText("学习办公").performSemanticsAction(SemanticsActions.OnClick)
            }
        ) {
            CompositionLocalProvider(LocalAdaptiveLayoutSpec provides spec) {
                Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    CategoryManagementSection(
                        expenseCategories = M45RenderFixtures.expenseCategories,
                        incomeCategories = M45RenderFixtures.incomeCategories,
                        onCreateCategory = { _, _, _, _ -> },
                        onUpdateCategory = { _, _, _ -> },
                        onReorderCategories = {},
                        onQueryDeleteImpact = { CategoryDeleteImpact(0, 0, 0) },
                        onDeleteCategory = { _, _, _ -> },
                        spec = spec,
                        fillViewportHeight = true,
                        onOpenOrganizeSheet = {},
                        archivedCount = 2,
                        onImportPersonalTemplate = {}
                    )
                }
            }
        }
    }

    @Test
    fun renderP1OrganizeDialog() {
        val spec = calculateAdaptiveLayoutSpec(946, 669, navRailSide = NavRailSide.RIGHT)
        renderM45Screenshot(
            composeRule = composeRule,
            outputFileName = "m45_p1_organize_sheet.png",
            captureAllWindows = true
        ) {
            CompositionLocalProvider(LocalAdaptiveLayoutSpec provides spec) {
                Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    CategoryManagementSection(
                        expenseCategories = M45RenderFixtures.expenseCategories,
                        incomeCategories = M45RenderFixtures.incomeCategories,
                        onCreateCategory = { _, _, _, _ -> },
                        onUpdateCategory = { _, _, _ -> },
                        onReorderCategories = {},
                        onQueryDeleteImpact = { CategoryDeleteImpact(0, 0, 0) },
                        onDeleteCategory = { _, _, _ -> },
                        spec = spec,
                        fillViewportHeight = true,
                        onOpenOrganizeSheet = {},
                        onImportPersonalTemplate = {}
                    )
                }
                CategoryOrganizationSheet(
                    allCategories = M45RenderFixtures.allEntities,
                    onLoadTxCounts = { M45RenderFixtures.allEntities.associate { it.id to (it.id.toInt() % 9) } },
                    onPreviewHideCategory = { CategoryOperationPreview("隐藏分类", 3, 2, emptyList(), "仅隐藏显示，历史账单与统计完整保留") },
                    onSetCategoryArchived = { _, _ -> Result.success(Unit) },
                    onPreviewMoveSubCategory = { _, _ -> CategoryOperationPreview("迁移", 2, 0, emptyList(), "不改金额与备注") },
                    onMoveSubCategoryToPrimary = { _, _ -> Result.success(Unit) },
                    onPreviewMergeCategories = { _, _ -> CategoryOperationPreview("合并", 5, 2, emptyList(), "安全归并") },
                    onMergeCategoriesSafely = { _, _ -> Result.success(Unit) },
                    onNotify = {},
                    onDismiss = {}
                )
            }
        }
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w669dp-h946dp-480dpi")
class M45P2InnerPortraitRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun renderP2NewIconsAndRoundedFinish() {
        val spec = calculateAdaptiveLayoutSpec(669, 946, navRailSide = NavRailSide.RIGHT)
        renderM45Screenshot(
            composeRule = composeRule,
            outputFileName = "m45_p2_manage_and_new_icons.png"
        ) {
            val scrollState = rememberScrollState()
            CompositionLocalProvider(
                LocalAdaptiveLayoutSpec provides spec
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 0.dp)
                ) {
                    CategoryManagementSection(
                        expenseCategories = M45RenderFixtures.expenseCategories,
                        incomeCategories = M45RenderFixtures.incomeCategories,
                        onCreateCategory = { _, _, _, _ -> },
                        onUpdateCategory = { _, _, _ -> },
                        onReorderCategories = {},
                        onQueryDeleteImpact = { CategoryDeleteImpact(0, 0, 0) },
                        onDeleteCategory = { _, _, _ -> },
                        spec = spec,
                        onOpenOrganizeSheet = {},
                        onImportPersonalTemplate = {},
                        initialExpandedPrimaryId = M45RenderFixtures.expenseCategories.first { it.name == "Agent" }.id
                    )
                }
            }
        }
    }
}
