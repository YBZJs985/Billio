package com.foldledger.app.ui.data

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.data.importer.CategoryMappingDecision
import com.foldledger.app.core.data.importer.DuplicateAction
import com.foldledger.app.core.data.importer.StatementImportEngine
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.LedgerDataMapper
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.designpreview.redesign.RedesignTransactionRow
import com.foldledger.app.ui.ledger.BillSummary
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w1000dp-h1000dp-400dpi")
class ImportTotalsPresentationTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun mixedCsvPreviewSeparatesRetainedRecordsFromCountedTotalsInEveryLayout() {
        val csv = """
            日期,类型,金额,分类,计入收支,备注
            2026-12-01,支出,3.21,餐饮,是,午餐
            2026-12-02,支出,5.67,餐饮,否,代付
            2026-12-03,收入,2.34,其他,否,退回代付
            2026-12-04,支出,8.00,餐饮,否,跳过的重复单
            2026-12-05,收入,9.00,其他,否,跳过的映射单
        """.trimIndent()
        val analysis = StatementImportEngine.parseAndAnalyze(
            bytes = csv.toByteArray(),
            fileName = "mixed.csv",
            existingTransactions = emptyList(),
            existingCategories = emptyList(),
            committedFileSha256s = emptySet(),
            zoneId = ZoneOffset.UTC
        )
        val duplicate = analysis.candidates.single { it.note == "跳过的重复单" }
        val skipMapping = analysis.candidates.single { it.note == "跳过的映射单" }
        val state = DataManagementUiState(
            isDataManagementOpen = true,
            isImportWizardOpen = true,
            wizardStep = ImportWizardStep.PREVIEW_CONFIRM,
            selectedFileName = analysis.fileName,
            analysis = analysis,
            duplicateActions = mapOf(duplicate.rowIndex to DuplicateAction.SKIP),
            rowMappingOverrides = mapOf(skipMapping.rowIndex to CategoryMappingDecision.SkipRow)
        )
        var size by mutableStateOf(DpSize(360.dp, 640.dp))
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                ImportWizardOverlay(
                    spec = calculateAdaptiveLayoutSpec(size.width.value.toInt(), size.height.value.toInt()),
                    state = state,
                    expenseCategories = emptyList(),
                    incomeCategories = emptyList(),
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

        for (layout in listOf(DpSize(360.dp, 640.dp), DpSize(946.dp, 669.dp), DpSize(669.dp, 946.dp))) {
            composeRule.runOnIdle { size = layout }
            composeRule.onNodeWithText("计入收支").assertIsDisplayed()
            composeRule.onNodeWithText("总支出 ¥3.21").assertIsDisplayed()
            composeRule.onNodeWithText("总收入 ¥0.00").assertIsDisplayed()
            composeRule.onNodeWithText("收支结余 -¥3.21").assertIsDisplayed()
            composeRule.onNodeWithText("不计收支 2 笔 · 支出 ¥5.67 · 收入 ¥2.34").assertIsDisplayed()
            composeRule.onNodeWithText("确认写入 3 笔").assertIsDisplayed()
        }
    }

    @Test
    fun importedExclusionRemainsVisibleOnTheSharedBillRowAndDetail() {
        val excluded = TransactionEntity(
            id = 1L,
            type = TransactionType.EXPENSE,
            amountMinor = 567L,
            occurredAtEpochMs = 1L,
            primaryCategoryId = 1L,
            note = "代付",
            source = TransactionSource.IMPORT,
            includeInTotals = false,
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L
        )
        val counted = excluded.copy(id = 2L, amountMinor = 321L, note = "午餐", includeInTotals = true)
        val group = LedgerDataMapper.mapTransactionsToDayGroups(listOf(excluded, counted), emptyMap(), ZoneOffset.UTC).single()
        val excludedBill = group.items.single { it.id == excluded.id }
        val countedBill = group.items.single { it.id == counted.id }
        assertEquals(321L, group.dayExpenseMinor)

        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(320.dp, 640.dp)) then
                    DeviceConfigurationOverride.FontScale(1.3f)
            ) {
                Column {
                    RedesignTransactionRow(excludedBill)
                    RedesignTransactionRow(countedBill)
                    BillSummary(excludedBill, "2026年12月2日 08:00")
                }
            }
        }

        val labels = composeRule.onAllNodesWithText("不计收支", useUnmergedTree = true)
        labels.assertCountEquals(2)
        labels[0].assertIsDisplayed()
        labels[1].assertIsDisplayed()
        composeRule.onNodeWithText("-5.67", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("午餐", useUnmergedTree = true).assertIsDisplayed()
    }
}
