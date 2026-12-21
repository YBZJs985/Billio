package com.foldledger.app.ui.data

import com.foldledger.app.core.data.backup.BackupPreview
import com.foldledger.app.core.data.importer.BatchRollbackPreview
import com.foldledger.app.core.data.importer.CategoryMappingDecision
import com.foldledger.app.core.data.importer.CategoryMappingKey
import com.foldledger.app.core.data.importer.DuplicateAction
import com.foldledger.app.core.data.importer.ImportAnalysisResult
import com.foldledger.app.core.data.importer.ImportColumnMapping
import com.foldledger.app.core.data.importer.ImportCommitReport
import com.foldledger.app.core.data.importer.ImportProgress
import com.foldledger.app.core.database.entity.ImportBatchEntity
import java.time.LocalDate

enum class ImportWizardStep(val stepNumber: Int, val title: String) {
    SELECT_FILE(1, "选择文件"),
    COLUMN_MAPPING(2, "字段确认"),
    CATEGORY_MAPPING(3, "分类映射"),
    DUPLICATES_AND_ISSUES(4, "重复与异常"),
    PREVIEW_CONFIRM(5, "导入预览"),
    IMPORTING(6, "正在导入"),
    RESULT_REPORT(7, "完成报告")
}

data class DataManagementUiState(
    val isDataManagementOpen: Boolean = false,
    val isImportWizardOpen: Boolean = false,
    val wizardStep: ImportWizardStep = ImportWizardStep.SELECT_FILE,
    val selectedFileName: String? = null,
    val analysis: ImportAnalysisResult? = null,
    val columnMapping: ImportColumnMapping? = null,
    val mappingDecisions: Map<CategoryMappingKey, CategoryMappingDecision> = emptyMap(),
    val rowMappingOverrides: Map<Int, CategoryMappingDecision> = emptyMap(),
    val duplicateActions: Map<Int, DuplicateAction> = emptyMap(),
    val importProgress: ImportProgress? = null,
    val commitReport: ImportCommitReport? = null,
    val importBatches: List<ImportBatchEntity> = emptyList(),
    val pendingRollbackPreview: BatchRollbackPreview? = null,
    val pendingRestorePreview: BackupPreview? = null,
    val restoreWarning: String? = null,
    val exportStartDate: LocalDate? = null,
    val exportEndDate: LocalDate? = null,
    val csvUseCustomRange: Boolean = false,
    val csvStartDateText: String = "",
    val csvEndDateText: String = "",
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)
