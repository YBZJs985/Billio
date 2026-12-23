package com.foldledger.app.ui.data

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.foldledger.app.core.data.backup.BackupInspectionResult
import com.foldledger.app.core.data.backup.BackupRestoreRepository
import com.foldledger.app.core.data.backup.SafetyBackups
import com.foldledger.app.core.data.importer.CategoryMappingDecision
import com.foldledger.app.core.data.importer.CategoryMappingKey
import com.foldledger.app.core.data.importer.DuplicateAction
import com.foldledger.app.core.data.importer.DuplicateStatus
import com.foldledger.app.core.data.importer.ImportColumnMapping
import com.foldledger.app.core.data.importer.ImportExecutionPlan
import com.foldledger.app.core.data.importer.ImportExecutionRepository
import com.foldledger.app.core.data.importer.ImportAnalysisResult
import com.foldledger.app.core.data.importer.ledgerImportSources
import com.foldledger.app.core.data.importer.automaticImportSources
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

class DataManagementViewModel(
    private val importRepository: ImportExecutionRepository,
    private val backupRepository: BackupRestoreRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val zoneId: ZoneId = ZoneId.systemDefault()
) : ViewModel() {

    private val _uiState = MutableStateFlow(DataManagementUiState())
    val uiState: StateFlow<DataManagementUiState> = _uiState.asStateFlow()

    private var rawFileBytes: ByteArray? = null
    private var pendingRestoreBytes: ByteArray? = null
    private var activeImportJob: Job? = null
    private var activeAnalyzeJob: Job? = null

    init {
        viewModelScope.launch {
            importRepository.observeImportBatches().collect { batches ->
                _uiState.update { it.copy(importBatches = batches) }
            }
        }
    }

    fun openDataManagement() {
        _uiState.update { it.copy(isDataManagementOpen = true, errorMessage = null) }
    }

    fun closeDataManagement() {
        if (_uiState.value.isBusy || _uiState.value.wizardStep == ImportWizardStep.IMPORTING) return
        _uiState.update {
            it.copy(
                isDataManagementOpen = false,
                isImportWizardOpen = false,
                pendingRollbackPreview = null,
                pendingRestorePreview = null
            )
        }
        pendingRestoreBytes = null
    }

    fun openImportWizard() = startWizard(true)

    fun openPaymentImport() = startWizard(false)

    private fun startWizard(returnToData: Boolean) {
        val state = _uiState.value
        if (state.isBusy || state.isImportWizardOpen || state.pendingRestorePreview != null ||
            state.pendingRollbackPreview != null) return
        rawFileBytes = null
        _uiState.update {
            it.copy(
                isDataManagementOpen = returnToData,
                isImportWizardOpen = true,
                wizardStep = ImportWizardStep.SELECT_FILE,
                selectedFileName = null,
                analysis = null,
                columnMapping = null,
                mappingDecisions = emptyMap(),
                rowMappingOverrides = emptyMap(),
                duplicateActions = emptyMap(),
                importProgress = null,
                commitReport = null,
                errorMessage = null
            )
        }
    }

    fun closeImportWizard() {
        val state = _uiState.value
        if (!state.isImportWizardOpen || state.wizardStep == ImportWizardStep.IMPORTING) return
        // Applying a category template is a separate, confirmed write.
        if (state.isBusy && state.wizardStep == ImportWizardStep.CATEGORY_MAPPING) return
        activeAnalyzeJob?.cancel()
        rawFileBytes = null
        _uiState.update {
            it.copy(
                isBusy = false,
                isImportWizardOpen = false,
                wizardStep = ImportWizardStep.SELECT_FILE,
                selectedFileName = null,
                analysis = null,
                columnMapping = null,
                mappingDecisions = emptyMap(),
                rowMappingOverrides = emptyMap(),
                duplicateActions = emptyMap(),
                importProgress = null,
                commitReport = null
            )
        }
    }

    fun onImportFileLoaded(fileName: String, bytes: ByteArray) {
        val state = _uiState.value
        if (!state.isImportWizardOpen || state.isBusy ||
            (state.wizardStep != ImportWizardStep.SELECT_FILE && state.wizardStep != ImportWizardStep.COLUMN_MAPPING)) return
        if (bytes.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "所选文件为空，请重新选择") }
            return
        }
        activeAnalyzeJob?.cancel()
        rawFileBytes = bytes
        _uiState.update {
            it.copy(
                isBusy = true,
                wizardStep = ImportWizardStep.SELECT_FILE,
                selectedFileName = fileName,
                analysis = null,
                columnMapping = null,
                mappingDecisions = emptyMap(),
                rowMappingOverrides = emptyMap(),
                duplicateActions = emptyMap(),
                errorMessage = null
            )
        }
        activeAnalyzeJob = viewModelScope.launch {
            runCatching {
                withContext(ioDispatcher) {
                    importRepository.analyzeBytes(bytes, fileName, overrideMapping = null, zoneId = zoneId)
                }
            }.onSuccess { analysis ->
                if (analysis.sourceApp in automaticImportSources) {
                    autoImport(bytes,analysis)
                    return@onSuccess
                }
                val defaultMappings = analysis.categoryMappings.associate { it.key to it.recommendedDecision }
                val defaultDupActions = analysis.candidates.associate { it.rowIndex to it.defaultAction }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        isImportWizardOpen = true,
                        wizardStep = ImportWizardStep.COLUMN_MAPPING,
                        analysis = analysis,
                        columnMapping = analysis.columnMapping,
                        mappingDecisions = defaultMappings,
                        rowMappingOverrides = emptyMap(),
                        duplicateActions = defaultDupActions
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = "文件解析失败：${err.message ?: "格式不支持"}")
                }
            }
        }
    }

    private fun autoImport(bytes: ByteArray, selected: ImportAnalysisResult) {
        rawFileBytes = null
        _uiState.update { it.copy(isBusy=false,wizardStep=ImportWizardStep.IMPORTING,analysis=selected) }
        activeImportJob = viewModelScope.launch {
            runCatching {
                withContext(ioDispatcher) {
                    importRepository.importRecognizedStatement(bytes,selected,zoneId) { progress ->
                        _uiState.update { it.copy(importProgress=progress) }
                    }
                }
            }.onSuccess { (analysis,report) ->
                val showReport = analysis.issues.isNotEmpty() || analysis.suspectedDuplicateCount > 0 ||
                    (analysis.sourceApp in ledgerImportSources && report.importedCount > 0)
                val message = when {
                    analysis.isSameFilePreviouslyImported && report.importedCount==0 -> "这份账单已导入，没有重复记账"
                    analysis.totalDataRows==0 -> "没有找到交易记录"
                    else -> "已导入 ${report.importedCount} 笔" +
                        if (report.skippedDuplicateCount>0) "，跳过重复 ${report.skippedDuplicateCount} 笔" else ""
                }
                _uiState.update {
                    it.copy(isBusy=false,isImportWizardOpen=showReport,
                        wizardStep=if (showReport) ImportWizardStep.RESULT_REPORT else ImportWizardStep.SELECT_FILE,
                        analysis=analysis.takeIf { showReport },commitReport=report.takeIf { showReport },
                        selectedFileName=selected.fileName.takeIf { showReport }, importProgress=null,
                        statusMessage=message.takeUnless { showReport })
                }
            }.onFailure { error ->
                val message = if (error is CancellationException) "已取消，请在导入批次中核对结果"
                    else "未能导入，已回滚。请检查文件格式或重试。"
                _uiState.update { it.copy(isBusy=false,wizardStep=ImportWizardStep.SELECT_FILE,
                    analysis=null,importProgress=null,errorMessage=message) }
            }
        }
    }

    fun updateColumnMapping(newMapping: ImportColumnMapping) {
        if (_uiState.value.wizardStep != ImportWizardStep.COLUMN_MAPPING || _uiState.value.isBusy) return
        val bytes = rawFileBytes ?: return
        val fileName = _uiState.value.selectedFileName ?: return
        activeAnalyzeJob?.cancel()
        _uiState.update { it.copy(isBusy = true, errorMessage = null) }
        activeAnalyzeJob = viewModelScope.launch {
            runCatching {
                withContext(ioDispatcher) {
                    importRepository.analyzeBytes(bytes, fileName, overrideMapping = newMapping, zoneId = zoneId)
                }
            }.onSuccess { analysis ->
                val defaultMappings = analysis.categoryMappings.associate { it.key to it.recommendedDecision }
                val defaultDupActions = analysis.candidates.associate { it.rowIndex to it.defaultAction }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        analysis = analysis,
                        columnMapping = newMapping,
                        mappingDecisions = defaultMappings,
                        rowMappingOverrides = emptyMap(),
                        duplicateActions = defaultDupActions
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = "按新字段重新解析失败：${err.message ?: "未知错误"}")
                }
            }
        }
    }

    fun goToStep(step: ImportWizardStep) {
        val state = _uiState.value
        if (!state.isImportWizardOpen || state.isBusy || state.analysis == null ||
            state.wizardStep !in ImportWizardStep.COLUMN_MAPPING..ImportWizardStep.PREVIEW_CONFIRM ||
            step !in ImportWizardStep.COLUMN_MAPPING..ImportWizardStep.PREVIEW_CONFIRM) return
        _uiState.update { it.copy(wizardStep = step, errorMessage = null) }
    }

    fun updateCategoryDecision(key: CategoryMappingKey, decision: CategoryMappingDecision) {
        _uiState.update { state ->
            state.copy(mappingDecisions = state.mappingDecisions + (key to decision))
        }
    }

    fun updateRowCategoryDecision(rowIndex: Int, decision: CategoryMappingDecision) {
        _uiState.update { state ->
            state.copy(rowMappingOverrides = state.rowMappingOverrides + (rowIndex to decision))
        }
    }

    fun clearRowCategoryDecision(rowIndex: Int) {
        _uiState.update { state ->
            state.copy(rowMappingOverrides = state.rowMappingOverrides - rowIndex)
        }
    }

    fun applyPersonalTemplateAndReanalyze() {
        if (_uiState.value.isBusy) return
        activeAnalyzeJob?.cancel()
        _uiState.update { it.copy(isBusy = true, errorMessage = null) }
        activeAnalyzeJob = viewModelScope.launch {
            runCatching {
                withContext(ioDispatcher) {
                    val templateResult = importRepository.applyPersonalCategoryTemplate()
                    val bytes = rawFileBytes
                    val fileName = _uiState.value.selectedFileName
                    val reanalyzed = if (bytes != null && fileName != null) {
                        importRepository.analyzeBytes(
                            bytes = bytes,
                            fileName = fileName,
                            overrideMapping = _uiState.value.columnMapping,
                            zoneId = zoneId
                        )
                    } else {
                        null
                    }
                    templateResult to reanalyzed
                }
            }.onSuccess { (tplRes, newAnalysis) ->
                _uiState.update { state ->
                    if (newAnalysis != null) {
                        state.copy(
                            isBusy = false,
                            analysis = newAnalysis,
                            columnMapping = newAnalysis.columnMapping,
                            mappingDecisions = newAnalysis.categoryMappings.associate { it.key to it.recommendedDecision },
                            rowMappingOverrides = emptyMap(),
                            duplicateActions = newAnalysis.candidates.associate { it.rowIndex to it.defaultAction },
                            statusMessage = "已导入小黑个人模板（新建一级 ${tplRes.createdPrimaries}、二级 ${tplRes.createdSubs}）并刷新映射"
                        )
                    } else {
                        state.copy(
                            isBusy = false,
                            statusMessage = "已导入小黑个人模板（新建一级 ${tplRes.createdPrimaries}、二级 ${tplRes.createdSubs}）"
                        )
                    }
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = "导入个人模板失败：${err.message ?: "未知错误"}")
                }
            }
        }
    }

    fun setDuplicateAction(rowIndex: Int, action: DuplicateAction) {
        _uiState.update { state ->
            state.copy(duplicateActions = state.duplicateActions + (rowIndex to action))
        }
    }

    fun setAllSuspectedDuplicatesAction(action: DuplicateAction) {
        setDuplicatesActionByStatus(DuplicateStatus.SUSPECTED_DUPLICATE, action)
    }

    fun setAllExactDuplicatesAction(action: DuplicateAction) {
        setDuplicatesActionByStatus(DuplicateStatus.EXACT_DUPLICATE, action)
    }

    private fun setDuplicatesActionByStatus(targetStatus: DuplicateStatus, action: DuplicateAction) {
        val analysis = _uiState.value.analysis ?: return
        val updated = _uiState.value.duplicateActions.toMutableMap()
        analysis.candidates
            .filter { it.duplicateStatus == targetStatus }
            .forEach { updated[it.rowIndex] = action }
        _uiState.update { it.copy(duplicateActions = updated) }
    }

    fun confirmAndRunImport() {
        val state = _uiState.value
        val analysis = state.analysis ?: return
        if (!state.isImportWizardOpen || state.isBusy || state.wizardStep != ImportWizardStep.PREVIEW_CONFIRM) return

        val plan = ImportExecutionPlan(
            analysis = analysis,
            mappingDecisions = state.mappingDecisions,
            duplicateActions = state.duplicateActions,
            rowMappingOverrides = state.rowMappingOverrides
        )
        _uiState.update {
            it.copy(
                wizardStep = ImportWizardStep.IMPORTING,
                importProgress = null,
                errorMessage = null
            )
        }
        activeImportJob = viewModelScope.launch {
            runCatching {
                withContext(ioDispatcher) {
                    importRepository.commitImport(plan) { progress ->
                        _uiState.update { it.copy(importProgress = progress) }
                    }
                }
            }.onSuccess { report ->
                rawFileBytes = null
                _uiState.update {
                    it.copy(
                        wizardStep = ImportWizardStep.RESULT_REPORT,
                        commitReport = report,
                        statusMessage = "已成功导入 ${report.importedCount} 笔账单"
                    )
                }
            }.onFailure { err ->
                val message = if (err is CancellationException) {
                    "已请求取消，可在导入批次中核对结果"
                } else {
                    "导入失败，已安全回滚：${err.message ?: "未知错误"}"
                }
                _uiState.update {
                    it.copy(
                        wizardStep = ImportWizardStep.PREVIEW_CONFIRM,
                        importProgress = null,
                        errorMessage = message
                    )
                }
            }
        }
    }

    fun cancelActiveImport() {
        activeImportJob?.cancel()
    }

    fun requestBatchRollback(batchId: Long) {
        val state = _uiState.value
        if (state.isBusy || state.pendingRestorePreview != null || state.pendingRollbackPreview != null ||
            state.wizardStep == ImportWizardStep.IMPORTING) return
        _uiState.update { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            runCatching {
                withContext(ioDispatcher) { importRepository.inspectBatchRollback(batchId) }
            }.onSuccess { preview ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        pendingRollbackPreview = preview,
                        errorMessage = if (preview == null) "未找到对应导入批次" else null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = "检查撤销影响失败：${err.message}")
                }
            }
        }
    }

    fun dismissBatchRollbackPreview() {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(pendingRollbackPreview = null) }
    }

    fun confirmBatchRollback(batchId: Long, includeEdited: Boolean) {
        if (_uiState.value.isBusy || _uiState.value.pendingRollbackPreview?.batch?.id != batchId) return
        _uiState.update { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            runCatching {
                withContext(ioDispatcher) { importRepository.rollbackImportBatch(batchId, includeEdited) }
            }.onSuccess { res ->
                val tip = if (res.preservedEditedCount > 0) {
                    "已撤销 ${res.rolledBackCount} 笔未修改账单，保留 ${res.preservedEditedCount} 笔已编辑账单"
                } else {
                    "已安全撤销该批次 ${res.rolledBackCount} 笔账单"
                }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        pendingRollbackPreview = null,
                        statusMessage = tip
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, pendingRollbackPreview = null, errorMessage = "撤销批次失败：${err.message}")
                }
            }
        }
    }

    suspend fun generateBackupBytes(appVersionName: String = "0.1.0"): ByteArray =
        withContext(ioDispatcher) {
            backupRepository.createBackupBytes(appVersionName)
        }

    fun inspectRestoreFile(bytes: ByteArray) = inspectRestore { bytes }

    internal fun inspectSafetyBackup(file: File) = inspectRestore { SafetyBackups.read(file) }

    private fun inspectRestore(read: () -> ByteArray) {
        val state = _uiState.value
        if (state.isBusy || !state.isDataManagementOpen || state.isImportWizardOpen ||
            state.pendingRollbackPreview != null || state.pendingRestorePreview != null) return
        pendingRestoreBytes = null
        _uiState.update { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val (bytes, result) = withContext(ioDispatcher) {
                    val content = read()
                    content to backupRepository.inspectBackup(content)
                }
                when (result) {
                    is BackupInspectionResult.Valid -> {
                        pendingRestoreBytes = bytes
                        _uiState.update { it.copy(isBusy = false, pendingRestorePreview = result.preview) }
                    }
                    is BackupInspectionResult.Invalid ->
                        _uiState.update { it.copy(isBusy = false, errorMessage = result.reason) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update { it.copy(isBusy = false, errorMessage = "无法读取备份，请重新选择") }
            }
        }
    }

    fun dismissRestorePreview() {
        if (_uiState.value.isBusy) return
        pendingRestoreBytes = null
        _uiState.update { it.copy(pendingRestorePreview = null) }
    }

    fun confirmRestoreBackup(safetyBackupDir: File? = null, appVersionName: String = "0.1.0") {
        if (_uiState.value.isBusy || _uiState.value.pendingRestorePreview == null) return
        val bytes = pendingRestoreBytes ?: return
        pendingRestoreBytes = null
        _uiState.update { it.copy(isBusy = true, statusMessage = null, errorMessage = null, restoreWarning = null) }
        viewModelScope.launch {
            runCatching {
                withContext(ioDispatcher) {
                    backupRepository.restoreFromBackup(bytes, safetyBackupDir, appVersionName)
                }
            }.onSuccess { result ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        pendingRestorePreview = null,
                        restoreWarning = result.warning,
                        statusMessage = if (result.warning == null) {
                            "已恢复 ${result.restoredTransactions} 笔账单 · ${result.restoredCategories} 个分类"
                        } else null
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        pendingRestorePreview = null,
                        errorMessage = "恢复未完成，请核对账本和恢复前副本"
                    )
                }
            }
        }
    }

    fun setCsvUseCustomRange(useCustom: Boolean) {
        _uiState.update { state ->
            if (!useCustom) {
                state.copy(
                    csvUseCustomRange = false,
                    exportStartDate = null,
                    exportEndDate = null,
                    errorMessage = null
                )
            } else {
                state.copy(csvUseCustomRange = true, errorMessage = null)
            }
        }
    }

    fun updateCsvStartDateText(raw: String) {
        val clipped = raw.take(10)
        _uiState.update {
            it.copy(
                csvUseCustomRange = true,
                csvStartDateText = clipped,
                exportStartDate = runCatching { LocalDate.parse(clipped.trim()) }.getOrNull(),
                errorMessage = null
            )
        }
    }

    fun updateCsvEndDateText(raw: String) {
        val clipped = raw.take(10)
        _uiState.update {
            it.copy(
                csvUseCustomRange = true,
                csvEndDateText = clipped,
                exportEndDate = runCatching { LocalDate.parse(clipped.trim()) }.getOrNull(),
                errorMessage = null
            )
        }
    }

    fun validateAndPrepareCsvExportRange(): Result<Pair<LocalDate?, LocalDate?>> {
        val state = _uiState.value
        if (!state.csvUseCustomRange) {
            _uiState.update { it.copy(exportStartDate = null, exportEndDate = null, errorMessage = null) }
            return Result.success(null to null)
        }
        val startTrimmed = state.csvStartDateText.trim()
        val endTrimmed = state.csvEndDateText.trim()
        if (startTrimmed.isEmpty() && endTrimmed.isEmpty()) {
            val message = "请填写开始或结束日期，或选择全部账单"
            _uiState.update { it.copy(errorMessage = message) }
            return Result.failure(IllegalArgumentException(message))
        }
        val parsedStart = if (startTrimmed.isEmpty()) {
            null
        } else {
            runCatching { LocalDate.parse(startTrimmed) }.getOrElse {
                val msg = "开始日期格式无效，请使用 YYYY-MM-DD（例如 2026-01-01）"
                _uiState.update { s -> s.copy(errorMessage = msg) }
                return Result.failure(IllegalArgumentException(msg))
            }
        }
        val parsedEnd = if (endTrimmed.isEmpty()) {
            null
        } else {
            runCatching { LocalDate.parse(endTrimmed) }.getOrElse {
                val msg = "结束日期格式无效，请使用 YYYY-MM-DD（例如 2026-12-31）"
                _uiState.update { s -> s.copy(errorMessage = msg) }
                return Result.failure(IllegalArgumentException(msg))
            }
        }
        if (parsedStart != null && parsedEnd != null && parsedStart.isAfter(parsedEnd)) {
            val msg = "导出开始日期不能晚于结束日期"
            _uiState.update { it.copy(errorMessage = msg) }
            return Result.failure(IllegalArgumentException(msg))
        }
        _uiState.update {
            it.copy(exportStartDate = parsedStart, exportEndDate = parsedEnd, errorMessage = null)
        }
        return Result.success(parsedStart to parsedEnd)
    }

    fun currentPendingCsvRange(): Pair<LocalDate?, LocalDate?> {
        val state = _uiState.value
        return if (state.csvUseCustomRange) state.exportStartDate to state.exportEndDate else null to null
    }

    fun updateExportDateRange(startDate: LocalDate?, endDate: LocalDate?) {
        _uiState.update {
            it.copy(
                csvUseCustomRange = startDate != null || endDate != null,
                exportStartDate = startDate,
                exportEndDate = endDate,
                csvStartDateText = startDate?.toString().orEmpty(),
                csvEndDateText = endDate?.toString().orEmpty()
            )
        }
    }

    suspend fun generateCsvExportBytes(startDate: LocalDate?, endDate: LocalDate?): Pair<Int, ByteArray> =
        withContext(ioDispatcher) {
            backupRepository.exportBillsCsvBytes(startDate, endDate, zoneId)
        }

    fun notifyStatus(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun notifyError(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
    }

    fun clearStatus() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    companion object {
        fun provideFactory(
            importRepository: ImportExecutionRepository,
            backupRepository: BackupRestoreRepository
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                return DataManagementViewModel(
                    importRepository = importRepository,
                    backupRepository = backupRepository
                ) as T
            }
        }
    }
}
