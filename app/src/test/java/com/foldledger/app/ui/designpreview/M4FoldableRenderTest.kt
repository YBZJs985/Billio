package com.foldledger.app.ui.designpreview

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.DisplayCutoutInfo
import com.foldledger.app.core.adaptive.LocalDisplayCutoutInfo
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.data.CategoryDeleteImpact
import com.foldledger.app.core.data.PersonalCategoryTemplateCatalog
import com.foldledger.app.core.data.importer.CategoryMappingDecision
import com.foldledger.app.core.data.importer.CategoryMappingGroup
import com.foldledger.app.core.data.importer.CategoryMappingKey
import com.foldledger.app.core.data.importer.DuplicateAction
import com.foldledger.app.core.data.importer.DuplicateStatus
import com.foldledger.app.core.data.importer.ImportAnalysisResult
import com.foldledger.app.core.data.importer.ImportColumnMapping
import com.foldledger.app.core.data.importer.ImportFileFormat
import com.foldledger.app.core.data.importer.ImportIssueType
import com.foldledger.app.core.data.importer.ImportRowIssue
import com.foldledger.app.core.data.importer.MappingConfidence
import com.foldledger.app.core.data.importer.ParsedRecordCandidate
import com.foldledger.app.core.database.entity.ImportBatchEntity
import com.foldledger.app.core.designsystem.CategoryIconCatalog
import com.foldledger.app.core.model.ImportBatchStatus
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.data.DataManagementOverlay
import com.foldledger.app.ui.data.DataManagementUiState
import com.foldledger.app.ui.data.ImportWizardOverlay
import com.foldledger.app.ui.data.ImportWizardStep
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import com.foldledger.app.ui.ledger.CategoryManagementSection
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

private object M4RenderFixtures {
    private val templateBuilt by lazy {
        var nextId = 1L
        val expList = mutableListOf<PreviewCategory>()
        val incList = mutableListOf<PreviewCategory>()
        for (p in PersonalCategoryTemplateCatalog.xiaoheiPersonalTemplate) {
            val pid = nextId++
            val subNames = p.subCategories.map { it.name }
            val subIds = linkedMapOf<String, Long>()
            val subIcons = linkedMapOf<String, String>()
            for (s in p.subCategories) {
                subIds[s.name] = nextId++
                subIcons[s.name] = s.iconKey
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
            if (p.type == TransactionType.EXPENSE) expList.add(item) else incList.add(item)
        }
        expList to incList
    }

    val expenseCategories: List<PreviewCategory> get() = templateBuilt.first
    val incomeCategories: List<PreviewCategory> get() = templateBuilt.second

    private val diningPrimary get() = expenseCategories.first { it.name == "餐饮" }
    private val carPrimary get() = expenseCategories.first { it.name == "汽车" }
    private val carChargeSubId get() = carPrimary.subCategoryIds.getValue("充电")
    private val transportPrimary get() = expenseCategories.first { it.name == "交通" }
    private val transportCarSubId get() = transportPrimary.subCategoryIds.getValue("汽车")
    private val agentPrimary get() = expenseCategories.first { it.name == "Agent" }
    private val financeIncome get() = incomeCategories.first { it.name == "理财" }

    val batches: List<ImportBatchEntity> = listOf(
        ImportBatchEntity(
            id = 101L,
            sourceApp = "小黑记账",
            fileName = "合成演示账单_2026Q4.xlsx",
            fileSha256 = "demo_sha_01",
            status = ImportBatchStatus.COMMITTED,
            totalRows = 420,
            importedRows = 418,
            skippedDuplicateRows = 2,
            failedRows = 0,
            createdAtEpochMs = Instant.parse("2026-12-03T10:00:00Z").toEpochMilli()
        ),
        ImportBatchEntity(
            id = 102L,
            sourceApp = "通用CSV",
            fileName = "合成测试明细_202611.csv",
            fileSha256 = "demo_sha_02",
            status = ImportBatchStatus.ROLLED_BACK,
            totalRows = 36,
            importedRows = 36,
            skippedDuplicateRows = 0,
            failedRows = 0,
            createdAtEpochMs = Instant.parse("2026-11-28T08:30:00Z").toEpochMilli(),
            rolledBackAtEpochMs = Instant.parse("2026-11-29T09:00:00Z").toEpochMilli(),
            notes = "已撤销全部 36 笔合成演示账单"
        )
    )

    val dmState = DataManagementUiState(
        isDataManagementOpen = true,
        importBatches = batches
    )

    private val mappingGroups = listOf(
        CategoryMappingGroup(
            key = CategoryMappingKey(TransactionType.EXPENSE, "餐饮", null),
            rowCount = 958,
            totalAmountMinor = 4_258_000L,
            recommendedDecision = CategoryMappingDecision.MapToExisting(diningPrimary.id, null),
            confidence = MappingConfidence.EXACT,
            suggestionReason = "精确匹配现有一级分类「餐饮」（保留一级直记，不猜测二级）"
        ),
        CategoryMappingGroup(
            key = CategoryMappingKey(TransactionType.EXPENSE, "汽车", null),
            rowCount = 20,
            totalAmountMinor = 368_500L,
            recommendedDecision = CategoryMappingDecision.MapToExisting(carPrimary.id, null),
            confidence = MappingConfidence.AMBIGUOUS_CONFLICT,
            suggestionReason = "存在同名多义冲突（一级「汽车」 / 二级「交通·汽车」），请确认归属或逐笔调整",
            ambiguousCandidates = listOf(
                CategoryMappingDecision.MapToExisting(carPrimary.id, null),
                CategoryMappingDecision.MapToExisting(transportPrimary.id, transportCarSubId)
            )
        ),
        CategoryMappingGroup(
            key = CategoryMappingKey(TransactionType.EXPENSE, "充电", null),
            rowCount = 21,
            totalAmountMinor = 98_200L,
            recommendedDecision = CategoryMappingDecision.MapToExisting(carPrimary.id, carChargeSubId),
            confidence = MappingConfidence.EXACT,
            suggestionReason = "精确匹配二级分类「汽车 · 充电」（零跑 A10 专属图标）"
        ),
        CategoryMappingGroup(
            key = CategoryMappingKey(TransactionType.EXPENSE, "Agent", null),
            rowCount = 1,
            totalAmountMinor = 14_200L,
            recommendedDecision = CategoryMappingDecision.MapToExisting(agentPrimary.id, null),
            confidence = MappingConfidence.EXACT,
            suggestionReason = "精确匹配现有一级分类「Agent」"
        ),
        CategoryMappingGroup(
            key = CategoryMappingKey(TransactionType.INCOME, "分红", null),
            rowCount = 1,
            totalAmountMinor = 85_000L,
            recommendedDecision = CategoryMappingDecision.MapToExisting(financeIncome.id, null),
            confidence = MappingConfidence.ALIAS_SUGGESTION,
            suggestionReason = "推荐映射至收入「理财」（待您确认）"
        ),
        CategoryMappingGroup(
            key = CategoryMappingKey(TransactionType.INCOME, "经营", null),
            rowCount = 1,
            totalAmountMinor = 120_000L,
            recommendedDecision = CategoryMappingDecision.CreateNewPrimary("经营", "commission_income"),
            confidence = MappingConfidence.NEEDS_USER_CHOICE,
            suggestionReason = "可新建收入一级分类「经营」或手动映射至已有收入分类"
        )
    )

    private val syntheticCandidates = listOf(
        cand(1, TransactionType.EXPENSE, 4_258_000L, "餐饮", "合成午餐样本"),
        cand(2, TransactionType.EXPENSE, 180_000L, "汽车", "合成车险或高速费用样本A"),
        cand(3, TransactionType.EXPENSE, 188_500L, "汽车", "合成跨城通行样本B"),
        cand(4, TransactionType.EXPENSE, 98_200L, "充电", "合成补能样本"),
        cand(5, TransactionType.EXPENSE, 14_200L, "Agent", "合成算力订阅样本"),
        cand(6, TransactionType.INCOME, 85_000L, "分红", "合成理财收益样本"),
        cand(7, TransactionType.INCOME, 120_000L, "经营", "合成个人项目结算样本")
    )

    private val syntheticAnalysis = ImportAnalysisResult(
        sourceApp = "小黑记账",
        fileFormat = ImportFileFormat.XLSX,
        detectedEncoding = "XLSX-SharedStrings",
        fileName = "合成导入预览演示.xlsx",
        fileSha256 = "synthetic_sha_m4_preview",
        headers = listOf("账本", "日期", "分类", "类型", "金额", "备注"),
        sampleRows = emptyList(),
        columnMapping = ImportColumnMapping(dateCol = 1, primaryCategoryCol = 2, typeCol = 3, amountCol = 4, noteCol = 5),
        totalDataRows = 1004,
        candidates = syntheticCandidates,
        issues = listOf(
            ImportRowIssue(
                rowIndex = 88,
                issueType = ImportIssueType.UNSUPPORTED_TYPE,
                rawSummary = "类型=转账",
                reason = "特殊账单类型「转账」不自动计入普通收支"
            )
        ),
        categoryMappings = mappingGroups,
        expenseCount = 1000,
        incomeCount = 2,
        totalExpenseMinor = 4_738_900L,
        totalIncomeMinor = 205_000L,
        netBalanceMinor = -4_533_900L,
        earliestEpochMs = Instant.parse("2025-05-01T00:00:00Z").toEpochMilli(),
        latestEpochMs = Instant.parse("2026-12-03T18:00:00Z").toEpochMilli(),
        exactDuplicateCount = 1,
        suspectedDuplicateCount = 2,
        isSameFilePreviouslyImported = false
    )

    val mappingWizardState = DataManagementUiState(
        isDataManagementOpen = true,
        isImportWizardOpen = true,
        wizardStep = ImportWizardStep.CATEGORY_MAPPING,
        selectedFileName = syntheticAnalysis.fileName,
        analysis = syntheticAnalysis,
        columnMapping = syntheticAnalysis.columnMapping,
        mappingDecisions = mappingGroups.associate { it.key to it.recommendedDecision },
        rowMappingOverrides = mapOf(3 to CategoryMappingDecision.MapToExisting(transportPrimary.id, transportCarSubId)),
        duplicateActions = syntheticCandidates.associate { it.rowIndex to DuplicateAction.KEEP }
    )

    val previewWizardState = mappingWizardState.copy(wizardStep = ImportWizardStep.PREVIEW_CONFIRM)

    private fun cand(row: Int, type: TransactionType, minor: Long, cat: String, note: String) =
        ParsedRecordCandidate(
            rowIndex = row,
            type = type,
            amountMinor = minor,
            occurredAtEpochMs = Instant.parse("2026-11-15T10:00:00Z").toEpochMilli(),
            rawPrimaryCategory = cat,
            rawSubCategory = null,
            note = note,
            merchant = null,
            dedupFingerprint = "fp_$row",
            duplicateStatus = if (row == 7) DuplicateStatus.SUSPECTED_DUPLICATE else DuplicateStatus.NONE,
            defaultAction = DuplicateAction.KEEP
        )
}

private fun renderM4Screenshot(
    composeRule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>,
    outputFileName: String,
    requiredTag: String,
    minWidthPx: Int,
    minHeightPx: Int,
    content: @androidx.compose.runtime.Composable () -> Unit
) {
    CategoryIconCatalog.preload(composeRule.activity)
    val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
    composeRule.setContent {
        CompositionLocalProvider(
            LocalPreviewFontSet provides fonts,
            LocalDisplayCutoutInfo provides DisplayCutoutInfo.Empty
        ) {
            Box(modifier = Modifier.fillMaxSize().background(RedesignTokens.CanvasBg)) {
                content()
            }
        }
    }
    composeRule.onNodeWithTag(requiredTag).assertIsDisplayed()
    // 等待扩展 WebP 图标异步解码与重组完成
    Thread.sleep(250L)
    composeRule.waitForIdle()
    val outDir = PreviewScreenshotHelper.resolveOutputDir("design-review/M4")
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
class M4P0OuterRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun renderCategoryMgmtP0() = renderM4Screenshot(
        composeRule, "category_mgmt_p0_outer.png", "category_management_section", 1100, 1700
    ) {
        val spec = calculateAdaptiveLayoutSpec(389, 571)
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
            CategoryManagementSection(
                expenseCategories = M4RenderFixtures.expenseCategories,
                incomeCategories = M4RenderFixtures.incomeCategories,
                onCreateCategory = { _, _, _, _ -> },
                onUpdateCategory = { _, _, _ -> },
                onReorderCategories = {},
                onQueryDeleteImpact = { CategoryDeleteImpact(0, 0, 0) },
                onDeleteCategory = { _, _, _ -> },
                spec = spec,
                onImportPersonalTemplate = {},
                initialExpandedPrimaryId = M4RenderFixtures.expenseCategories.first().id
            )
        }
    }

    @Test
    fun renderDataManagementP0() = renderM4Screenshot(
        composeRule, "data_management_p0_outer.png", "data_management_compact_portrait", 1100, 1700
    ) {
        val spec = calculateAdaptiveLayoutSpec(389, 571)
        DataManagementOverlay(
            spec = spec,
            state = M4RenderFixtures.dmState,
            topCutoutClearance = LocalizedCutoutClearance(),
            onOpenImportWizard = {},
            onCreateBackupClick = {},
            onSelectRestoreFileClick = {},
            onConfirmRestore = {},
            onDismissRestorePreview = {},
            onExportCsvClick = {},
            onCsvUseCustomRangeChange = {},
            onCsvStartDateTextChange = {},
            onCsvEndDateTextChange = {},
            onRequestRollback = {},
            onConfirmRollback = { _, _ -> },
            onDismissRollback = {},
            onClose = {}
        )
    }

    @Test
    fun renderImportMappingP0() = renderM4Screenshot(
        composeRule, "import_mapping_p0_outer.png", "import_wizard_compact_portrait", 1100, 1700
    ) {
        val spec = calculateAdaptiveLayoutSpec(389, 571)
        ImportWizardOverlay(
            spec = spec,
            state = M4RenderFixtures.mappingWizardState,
            expenseCategories = M4RenderFixtures.expenseCategories,
            incomeCategories = M4RenderFixtures.incomeCategories,
            topCutoutClearance = LocalizedCutoutClearance(),
            onPickFileClick = {},
            onUpdateColumnMapping = {},
            onUpdateCategoryDecision = { _, _ -> },
            onSetDuplicateAction = { _, _ -> },
            onSetAllSuspectedAction = {},
            onGoToStep = {},
            onConfirmImport = {},
            onCancelImport = {},
            onCloseWizard = {}
        )
    }

    @Test
    fun renderImportPreviewP0() = renderM4Screenshot(
        composeRule, "import_preview_p0_outer.png", "import_wizard_compact_portrait", 1100, 1700
    ) {
        val spec = calculateAdaptiveLayoutSpec(389, 571)
        ImportWizardOverlay(
            spec = spec,
            state = M4RenderFixtures.previewWizardState,
            expenseCategories = M4RenderFixtures.expenseCategories,
            incomeCategories = M4RenderFixtures.incomeCategories,
            topCutoutClearance = LocalizedCutoutClearance(),
            onPickFileClick = {},
            onUpdateColumnMapping = {},
            onUpdateCategoryDecision = { _, _ -> },
            onSetDuplicateAction = { _, _ -> },
            onSetAllSuspectedAction = {},
            onGoToStep = {},
            onConfirmImport = {},
            onCancelImport = {},
            onCloseWizard = {}
        )
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w946dp-h669dp-400dpi")
class M4P1InnerLandscapeRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun renderCategoryMgmtP1() = renderM4Screenshot(
        composeRule, "category_mgmt_p1_inner_landscape.png", "category_mgmt_dual_pane", 2300, 1600
    ) {
        val spec = calculateAdaptiveLayoutSpec(946, 669, navRailSide = NavRailSide.RIGHT)
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
            CategoryManagementSection(
                expenseCategories = M4RenderFixtures.expenseCategories,
                incomeCategories = M4RenderFixtures.incomeCategories,
                onCreateCategory = { _, _, _, _ -> },
                onUpdateCategory = { _, _, _ -> },
                onReorderCategories = {},
                onQueryDeleteImpact = { CategoryDeleteImpact(0, 0, 0) },
                onDeleteCategory = { _, _, _ -> },
                spec = spec,
                onImportPersonalTemplate = {},
                initialExpandedPrimaryId = M4RenderFixtures.expenseCategories[1].id
            )
        }
    }

    @Test
    fun renderDataManagementP1() = renderM4Screenshot(
        composeRule, "data_management_p1_inner_landscape.png", "data_management_dual_pane", 2300, 1600
    ) {
        val spec = calculateAdaptiveLayoutSpec(946, 669, navRailSide = NavRailSide.RIGHT)
        DataManagementOverlay(
            spec = spec,
            state = M4RenderFixtures.dmState,
            topCutoutClearance = LocalizedCutoutClearance(),
            onOpenImportWizard = {},
            onCreateBackupClick = {},
            onSelectRestoreFileClick = {},
            onConfirmRestore = {},
            onDismissRestorePreview = {},
            onExportCsvClick = {},
            onCsvUseCustomRangeChange = {},
            onCsvStartDateTextChange = {},
            onCsvEndDateTextChange = {},
            onRequestRollback = {},
            onConfirmRollback = { _, _ -> },
            onDismissRollback = {},
            onClose = {}
        )
    }

    @Test
    fun renderImportMappingP1() = renderM4Screenshot(
        composeRule, "import_mapping_p1_inner_landscape.png", "import_wizard_dual_pane", 2300, 1600
    ) {
        val spec = calculateAdaptiveLayoutSpec(946, 669, navRailSide = NavRailSide.RIGHT)
        val carKey = CategoryMappingKey(TransactionType.EXPENSE, "汽车", null)
        ImportWizardOverlay(
            spec = spec,
            state = M4RenderFixtures.mappingWizardState,
            expenseCategories = M4RenderFixtures.expenseCategories,
            incomeCategories = M4RenderFixtures.incomeCategories,
            topCutoutClearance = LocalizedCutoutClearance(),
            onPickFileClick = {},
            onUpdateColumnMapping = {},
            onUpdateCategoryDecision = { _, _ -> },
            onSetDuplicateAction = { _, _ -> },
            onSetAllSuspectedAction = {},
            onGoToStep = {},
            onConfirmImport = {},
            onCancelImport = {},
            onCloseWizard = {},
            initialSelectedCategoryKey = carKey
        )
    }

    @Test
    fun renderImportPreviewP1() = renderM4Screenshot(
        composeRule, "import_preview_p1_inner_landscape.png", "import_wizard_dual_pane", 2300, 1600
    ) {
        val spec = calculateAdaptiveLayoutSpec(946, 669, navRailSide = NavRailSide.RIGHT)
        ImportWizardOverlay(
            spec = spec,
            state = M4RenderFixtures.previewWizardState,
            expenseCategories = M4RenderFixtures.expenseCategories,
            incomeCategories = M4RenderFixtures.incomeCategories,
            topCutoutClearance = LocalizedCutoutClearance(),
            onPickFileClick = {},
            onUpdateColumnMapping = {},
            onUpdateCategoryDecision = { _, _ -> },
            onSetDuplicateAction = { _, _ -> },
            onSetAllSuspectedAction = {},
            onGoToStep = {},
            onConfirmImport = {},
            onCancelImport = {},
            onCloseWizard = {}
        )
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w669dp-h946dp-400dpi")
class M4P2InnerPortraitRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun renderCategoryMgmtP2() = renderM4Screenshot(
        composeRule, "category_mgmt_p2_inner_portrait.png", "category_management_section", 1600, 2300
    ) {
        val spec = calculateAdaptiveLayoutSpec(669, 946, navRailSide = NavRailSide.RIGHT)
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            CategoryManagementSection(
                expenseCategories = M4RenderFixtures.expenseCategories,
                incomeCategories = M4RenderFixtures.incomeCategories,
                onCreateCategory = { _, _, _, _ -> },
                onUpdateCategory = { _, _, _ -> },
                onReorderCategories = {},
                onQueryDeleteImpact = { CategoryDeleteImpact(0, 0, 0) },
                onDeleteCategory = { _, _, _ -> },
                spec = spec,
                onImportPersonalTemplate = {},
                initialExpandedPrimaryId = M4RenderFixtures.expenseCategories.first().id
            )
        }
    }

    @Test
    fun renderDataManagementP2() = renderM4Screenshot(
        composeRule, "data_management_p2_inner_portrait.png", "data_management_medium_portrait", 1600, 2300
    ) {
        val spec = calculateAdaptiveLayoutSpec(669, 946, navRailSide = NavRailSide.RIGHT)
        DataManagementOverlay(
            spec = spec,
            state = M4RenderFixtures.dmState,
            topCutoutClearance = LocalizedCutoutClearance(),
            onOpenImportWizard = {},
            onCreateBackupClick = {},
            onSelectRestoreFileClick = {},
            onConfirmRestore = {},
            onDismissRestorePreview = {},
            onExportCsvClick = {},
            onCsvUseCustomRangeChange = {},
            onCsvStartDateTextChange = {},
            onCsvEndDateTextChange = {},
            onRequestRollback = {},
            onConfirmRollback = { _, _ -> },
            onDismissRollback = {},
            onClose = {}
        )
    }

    @Test
    fun renderImportMappingP2() = renderM4Screenshot(
        composeRule, "import_mapping_p2_inner_portrait.png", "import_wizard_medium_portrait", 1600, 2300
    ) {
        val spec = calculateAdaptiveLayoutSpec(669, 946, navRailSide = NavRailSide.RIGHT)
        ImportWizardOverlay(
            spec = spec,
            state = M4RenderFixtures.mappingWizardState,
            expenseCategories = M4RenderFixtures.expenseCategories,
            incomeCategories = M4RenderFixtures.incomeCategories,
            topCutoutClearance = LocalizedCutoutClearance(),
            onPickFileClick = {},
            onUpdateColumnMapping = {},
            onUpdateCategoryDecision = { _, _ -> },
            onSetDuplicateAction = { _, _ -> },
            onSetAllSuspectedAction = {},
            onGoToStep = {},
            onConfirmImport = {},
            onCancelImport = {},
            onCloseWizard = {}
        )
    }

    @Test
    fun renderImportPreviewP2() = renderM4Screenshot(
        composeRule, "import_preview_p2_inner_portrait.png", "import_wizard_medium_portrait", 1600, 2300
    ) {
        val spec = calculateAdaptiveLayoutSpec(669, 946, navRailSide = NavRailSide.RIGHT)
        ImportWizardOverlay(
            spec = spec,
            state = M4RenderFixtures.previewWizardState,
            expenseCategories = M4RenderFixtures.expenseCategories,
            incomeCategories = M4RenderFixtures.incomeCategories,
            topCutoutClearance = LocalizedCutoutClearance(),
            onPickFileClick = {},
            onUpdateColumnMapping = {},
            onUpdateCategoryDecision = { _, _ -> },
            onSetDuplicateAction = { _, _ -> },
            onSetAllSuspectedAction = {},
            onGoToStep = {},
            onConfirmImport = {},
            onCancelImport = {},
            onCloseWizard = {}
        )
    }
}
