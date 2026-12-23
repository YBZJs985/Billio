package com.foldledger.app.ui.data

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.flHorizontalScrollEdgeEffect
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.core.data.importer.ImportDirection
import com.foldledger.app.core.data.importer.ledgerImportSources
import com.foldledger.app.core.data.importer.automaticImportSources
import com.foldledger.app.core.data.importer.DuplicateStatus
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import com.foldledger.app.ui.components.foldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerDetailRow
import com.foldledger.app.ui.components.FoldLedgerIconBadge
import com.foldledger.app.ui.components.FoldLedgerMetricTile
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.core.data.sumMinorOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.AppLayoutMode
import com.foldledger.app.core.adaptive.LocalDisplayCutoutInfo
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.adaptive.calculateTopHeaderCutoutClearance
import com.foldledger.app.core.data.PersonalCategoryTemplateCatalog
import com.foldledger.app.core.data.importer.CategoryMappingDecision
import com.foldledger.app.core.data.importer.CategoryMappingKey
import com.foldledger.app.core.data.importer.DuplicateAction
import com.foldledger.app.core.data.importer.ImportAnalysisResult
import com.foldledger.app.core.data.importer.ImportColumnMapping
import com.foldledger.app.core.data.importer.ImportCommitReport
import com.foldledger.app.core.data.importer.ImportProgress
import com.foldledger.app.core.data.importer.ParsedRecordCandidate
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.redesign.RedesignCircleIconButton
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun ImportWizardOverlay(
    spec: AdaptiveLayoutSpec,
    state: DataManagementUiState,
    expenseCategories: List<PreviewCategory>,
    incomeCategories: List<PreviewCategory>,
    topCutoutClearance: LocalizedCutoutClearance,
    onPickFileClick: () -> Unit,
    onUpdateColumnMapping: (ImportColumnMapping) -> Unit,
    onUpdateCategoryDecision: (CategoryMappingKey, CategoryMappingDecision) -> Unit,
    onUpdateRowDecision: (Int, CategoryMappingDecision) -> Unit = { _, _ -> },
    onClearRowDecision: (Int) -> Unit = {},
    onApplyPersonalTemplate: () -> Unit = {},
    onSetDuplicateAction: (Int, DuplicateAction) -> Unit,
    onSetAllSuspectedAction: (DuplicateAction) -> Unit,
    onSetAllExactAction: (DuplicateAction) -> Unit = {},
    onGoToStep: (ImportWizardStep) -> Unit,
    onConfirmImport: () -> Unit,
    onCancelImport: () -> Unit,
    onCloseWizard: () -> Unit,
    initialSelectedCategoryKey: CategoryMappingKey? = null,
    modifier: Modifier = Modifier
) {
    val isDual = spec.isDualPane
    val isMediumPortrait = spec.layoutMode == AppLayoutMode.MEDIUM_PORTRAIT
    val cutoutInfo = LocalDisplayCutoutInfo.current

    var selectedCategoryId by rememberSaveable(state.analysis?.fileSha256) {
        mutableStateOf(initialSelectedCategoryKey?.stableId())
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(RedesignTokens.CanvasBg)
            .imePadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .then(if (isMediumPortrait) Modifier.widthIn(max = (spec.contentMaxWidthDp ?: 680).dp) else Modifier)
                .fillMaxSize()
                .padding(
                    start = if (isDual) RedesignSpacing.OuterHorizontal else 14.dp,
                    end = if (isDual) RedesignSpacing.OuterHorizontal else 14.dp,
                    top = 10.dp + topCutoutClearance.topDp.dp,
                    bottom = 12.dp
                )
                .testTag(
                    when {
                        isDual -> "import_wizard_dual_pane"
                        isMediumPortrait -> "import_wizard_medium_portrait"
                        else -> "import_wizard_compact_portrait"
                    }
                )
        ) {
            val headerClearance = if (isDual) {
                calculateTopHeaderCutoutClearance(cutoutInfo, 0f, maxWidth.value, 0f, 52f)
            } else {
                topCutoutClearance
            }

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ImportWizardHeader(
                    step = state.wizardStep,
                    showSteps = state.analysis?.let { it.sourceApp !in automaticImportSources } == true,
                    fileName = state.selectedFileName,
                    clearance = headerClearance,
                    onClose = onCloseWizard
                )

                if (state.analysis!=null && state.analysis.sourceApp !in automaticImportSources)
                    ImportStepIndicatorBar(currentStep = state.wizardStep)

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (state.wizardStep) {
                        ImportWizardStep.SELECT_FILE -> SelectFileStep(
                            isBusy = state.isBusy,
                            onPickFileClick = onPickFileClick
                        )
                        ImportWizardStep.COLUMN_MAPPING -> state.analysis?.let { analysis ->
                            ColumnMappingStep(
                                isBusy = state.isBusy,
                                analysis = analysis,
                                mapping = state.columnMapping ?: analysis.columnMapping,
                                onUpdateMapping = onUpdateColumnMapping,
                                onNext = { onGoToStep(ImportWizardStep.CATEGORY_MAPPING) },
                                onBackPickFile = onPickFileClick
                            )
                        }
                        ImportWizardStep.CATEGORY_MAPPING -> state.analysis?.let { analysis ->
                            val existingExpNames = expenseCategories.map { it.name.trim().lowercase() }.toHashSet()
                            val existingIncNames = incomeCategories.map { it.name.trim().lowercase() }.toHashSet()
                            val hasFullTemplate = PersonalCategoryTemplateCatalog.xiaoheiPersonalTemplate.all { tpl ->
                                val set = if (tpl.type == TransactionType.EXPENSE) existingExpNames else existingIncNames
                                tpl.name.trim().lowercase() in set
                            }
                            CategoryMappingStep(
                                isDualPane = isDual,
                                groups = analysis.categoryMappings,
                                decisions = state.mappingDecisions,
                                selectedKey = analysis.categoryMappings.firstOrNull { it.key.stableId() == selectedCategoryId }?.key,
                                expenseCategories = expenseCategories,
                                incomeCategories = incomeCategories,
                                onSelectKey = { selectedCategoryId = it.stableId() },
                                onUpdateDecision = onUpdateCategoryDecision,
                                onPrev = { onGoToStep(ImportWizardStep.COLUMN_MAPPING) },
                                onNext = { onGoToStep(ImportWizardStep.DUPLICATES_AND_ISSUES) },
                                candidates = analysis.candidates,
                                rowOverrides = state.rowMappingOverrides,
                                onUpdateRowDecision = onUpdateRowDecision,
                                onClearRowDecision = onClearRowDecision,
                                showPersonalTemplateBanner = !hasFullTemplate,
                                isBusy = state.isBusy,
                                onApplyPersonalTemplate = onApplyPersonalTemplate
                            )
                        }
                        ImportWizardStep.DUPLICATES_AND_ISSUES -> state.analysis?.let { analysis ->
                            DuplicatesAndIssuesStep(
                                analysis = analysis,
                                duplicateActions = state.duplicateActions,
                                onSetDuplicateAction = onSetDuplicateAction,
                                onSetAllSuspectedAction = onSetAllSuspectedAction,
                                onSetAllExactAction = onSetAllExactAction,
                                onPrev = { onGoToStep(ImportWizardStep.CATEGORY_MAPPING) },
                                onNext = { onGoToStep(ImportWizardStep.PREVIEW_CONFIRM) }
                            )
                        }
                        ImportWizardStep.PREVIEW_CONFIRM -> state.analysis?.let { analysis ->
                            PreviewConfirmStep(
                                isDualPane = isDual,
                                analysis = analysis,
                                mappingDecisions = state.mappingDecisions,
                                rowMappingOverrides = state.rowMappingOverrides,
                                duplicateActions = state.duplicateActions,
                                expenseCategories = expenseCategories,
                                incomeCategories = incomeCategories,
                                onPrev = { onGoToStep(ImportWizardStep.DUPLICATES_AND_ISSUES) },
                                onConfirmImport = onConfirmImport
                            )
                        }
                        ImportWizardStep.IMPORTING -> ImportingProgressStep(
                            progress = state.importProgress,
                            onCancel = onCancelImport
                        )
                        ImportWizardStep.RESULT_REPORT -> state.commitReport?.let { report ->
                            ImportResultStep(
                                analysis = state.analysis?.takeIf { it.sourceApp in automaticImportSources },
                                report = report,
                                onDone = onCloseWizard
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportWizardHeader(
    step: ImportWizardStep,
    showSteps: Boolean,
    fileName: String?,
    clearance: LocalizedCutoutClearance,
    onClose: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = clearance.startDp.dp, end = clearance.endDp.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (step != ImportWizardStep.IMPORTING) {
                RedesignCircleIconButton(
                    iconKey = PreviewIconKey.CHEVRON_LEFT,
                    contentDescription = "关闭导入向导",
                    onClick = onClose,
                    visualSize = 34.dp,
                    hitSize = 48.dp
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = "历史账单导入",
                    style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.Bold, fontSize = 17.5.sp, color = RedesignTokens.InkPrimary)
                )
                if (!fileName.isNullOrBlank()) {
                    Text(
                        text = fileName,
                        style = TextStyle(fontFamily = fonts.sans, fontSize = 11.5.sp, color = RedesignTokens.InkMuted),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (showSteps) Text(
            text = "${step.stepNumber}/7 · ${step.title}",
            style = TextStyle(fontFamily = fonts.numeric, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = RedesignTokens.InkSecondary)
        )
    }
}

@Composable
private fun ImportStepIndicatorBar(currentStep: ImportWizardStep) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        ImportWizardStep.entries.forEach { step ->
            Spacer(
                Modifier.weight(1f).height(5.dp)
                    .clip(FoldLedgerWorkspaceTokens.PillShape)
                    .background(if (step <= currentStep) RedesignTokens.AccentYellow else RedesignTokens.SubtleDivider)
            )
        }
    }
}

@Composable
private fun SelectFileStep(
    isBusy: Boolean,
    onPickFileClick: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .foldLedgerCard()
            .padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "小星记账、钱迹、微信、支付宝、银行及记账表格",
            style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = RedesignTokens.InkPrimary)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "支付流水选取后自动分类、去重并导入。支持 CSV、XLSX 和小星 XLS。",
            style = TextStyle(fontFamily = fonts.sans, fontSize = 12.5.sp, color = RedesignTokens.InkSecondary)
        )
        Spacer(modifier = Modifier.height(18.dp))
        FoldLedgerPrimaryButton(
            text = if (isBusy) "正在解析文件…" else "选择本地账单文件",
            onClick = onPickFileClick,
            modifier = Modifier.heightIn(min = 48.dp).testTag("wizard_pick_file_btn"),
            enabled = !isBusy
        )
    }
}

@Composable
private fun ColumnMappingStep(
    isBusy: Boolean,
    analysis: ImportAnalysisResult,
    mapping: ImportColumnMapping,
    onUpdateMapping: (ImportColumnMapping) -> Unit,
    onNext: () -> Unit,
    onBackPickFile: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val mappingScroll = rememberScrollState()
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .foldLedgerCard()
                .verticalScroll(mappingScroll)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "已识别来源：${analysis.sourceApp} · ${analysis.detectedEncoding} · 共 ${analysis.totalDataRows} 行",
                style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = RedesignTokens.InkPrimary)
            )
            ColumnMappingSelectorRow("日期列", analysis.headers, mapping.dateCol) { col ->
                onUpdateMapping(mapping.copy(dateCol = col))
            }
            if (analysis.sourceApp == "多工作表") {
                Text("收支方向 · 按支出、收入工作表区分", color = RedesignTokens.InkSecondary, fontSize = 12.sp)
            } else ColumnMappingSelectorRow("收支方向", analysis.headers, mapping.typeCol,
                direction = mapping.direction, onDirection = { onUpdateMapping(mapping.copy(typeCol = null, direction = it)) }) { col ->
                onUpdateMapping(mapping.copy(typeCol = col, direction = null))
            }
            if (!isBusy) {
                val message = when {
                    analysis.candidates.isNotEmpty() -> "支出 ${analysis.expenseCount} 笔 · 收入 ${analysis.incomeCount} 笔" +
                        if (analysis.issues.isEmpty()) "" else " · 待核对 ${analysis.issues.size} 笔"
                    mapping.typeCol == null && mapping.direction == null -> "同一张表有支出和收入时，请选择标有收支的列。"
                    else -> analysis.issues.firstOrNull()?.reason.orEmpty()
                }
                if (message.isNotBlank()) Text(message, fontSize = 12.sp, color = RedesignTokens.InkSecondary)
            }
            ColumnMappingSelectorRow("金额列", analysis.headers, mapping.amountCol) { col ->
                onUpdateMapping(mapping.copy(amountCol = col))
            }
            ColumnMappingSelectorRow("一级分类", analysis.headers, mapping.primaryCategoryCol) { col ->
                onUpdateMapping(mapping.copy(primaryCategoryCol = col))
            }
            ColumnMappingSelectorRow("二级分类", analysis.headers, mapping.subCategoryCol) { col ->
                onUpdateMapping(mapping.copy(subCategoryCol = col))
            }
            ColumnMappingSelectorRow("备注列", analysis.headers, mapping.noteCol) { col ->
                onUpdateMapping(mapping.copy(noteCol = col))
            }
            if (analysis.sampleRows.isNotEmpty()) {
                Text(
                    text = "首行样例（共 ${analysis.headers.size} 列）",
                    style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = RedesignTokens.InkSecondary)
                )
                val previewLine = analysis.headers.zip(analysis.sampleRows.first())
                    .filter { it.second.isNotBlank() }
                    .take(6)
                    .joinToString(" · ") { "${it.first}:${it.second}" }
                Text(
                    text = previewLine,
                    style = TextStyle(fontFamily = fonts.sans, fontSize = 11.5.sp, color = RedesignTokens.InkMuted)
                )
            }
        }
        WizardStepBottomButtons(
            leftLabel = "重选文件",
            rightLabel = "下一步：分类映射",
            leftEnabled = !isBusy,
            rightEnabled = !isBusy && mapping.isReadyForImport && analysis.candidates.isNotEmpty(),
            onLeftClick = onBackPickFile,
            onRightClick = onNext
        )
    }
}

@Composable
private fun ColumnMappingSelectorRow(
    fieldName: String,
    headers: List<String>,
    selectedCol: Int?,
    direction: ImportDirection? = null,
    onDirection: ((ImportDirection) -> Unit)? = null,
    onSelect: (Int?) -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = if (onDirection != null && selectedCol != null)
                "收支方向 · 按「${headers.getOrNull(selectedCol).orEmpty()}」列区分" else fieldName,
            style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = RedesignTokens.InkSecondary)
        )
        if (onDirection != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ImportDirection.entries.forEach { value ->
                    FilterPillChip(label = value.label, selected = direction == value) { onDirection(value) }
                }
            }
        }
        val colRowState = rememberLazyListState()
        LazyRow(
            state = colRowState,
            modifier = Modifier
                .fillMaxWidth()
                .flHorizontalScrollEdgeEffect(colRowState),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (onDirection == null) {
                item(key = "none_$fieldName") {
                    FilterPillChip(label = "不绑定", selected = selectedCol == null) { onSelect(null) }
                }
            }
            items(headers.indices.toList(), key = { idx -> "${fieldName}_$idx" }) { idx ->
                val headerName = headers[idx].ifBlank { "列${idx + 1}" }
                FilterPillChip(label = headerName, selected = selectedCol == idx) { onSelect(idx) }
            }
        }
    }
}

@Composable
private fun PreviewConfirmStep(
    isDualPane: Boolean,
    analysis: ImportAnalysisResult,
    mappingDecisions: Map<CategoryMappingKey, CategoryMappingDecision>,
    rowMappingOverrides: Map<Int, CategoryMappingDecision> = emptyMap(),
    duplicateActions: Map<Int, DuplicateAction>,
    expenseCategories: List<PreviewCategory>,
    incomeCategories: List<PreviewCategory>,
    onPrev: () -> Unit,
    onConfirmImport: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    val fmt = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault()) }
    val activeCandidates = remember(analysis, duplicateActions, mappingDecisions, rowMappingOverrides) {
        analysis.candidates.filter { cand ->
            val action = duplicateActions[cand.rowIndex] ?: cand.defaultAction
            val decision = rowMappingOverrides[cand.rowIndex] ?: mappingDecisions[cand.mappingKey()]
            action == DuplicateAction.KEEP && decision !is CategoryMappingDecision.SkipRow
        }
    }
    val newCategoryCount = mappingDecisions.values.count {
        it is CategoryMappingDecision.CreateNewPrimary ||
            it is CategoryMappingDecision.CreateNewSub ||
            it is CategoryMappingDecision.CreateNew
    }
    val dateRangeText = if (activeCandidates.isNotEmpty()) {
        val start = activeCandidates.minOf { it.occurredAtEpochMs }
        val end = activeCandidates.maxOf { it.occurredAtEpochMs }
        "${fmt.format(Instant.ofEpochMilli(start))} 至 ${fmt.format(Instant.ofEpochMilli(end))}"
    } else {
        "无有效日期"
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (isDualPane) {
            val summaryScroll = rememberScrollState()
            val auditScroll = rememberScrollState()
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.5f)
                        .fillMaxHeight()
                        .foldLedgerCard()
                        .verticalScroll(summaryScroll)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PreviewSummaryCardContent(activeCandidates, dateRangeText)
                }
                Column(
                    modifier = Modifier
                        .weight(0.5f)
                        .fillMaxHeight()
                        .foldLedgerCard()
                        .verticalScroll(auditScroll)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PreviewAuditCardContent(
                        exactDupCount = analysis.exactDuplicateCount,
                        suspectedDupCount = analysis.suspectedDuplicateCount,
                        skippedCount = analysis.candidates.size - activeCandidates.size,
                        issueCount = analysis.issues.size,
                        newCategoryCount = newCategoryCount,
                        totalCategoryGroups = analysis.categoryMappings.size
                    )
                }
            }
        } else {
            val confirmScroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .foldLedgerCard()
                    .verticalScroll(confirmScroll)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PreviewSummaryCardContent(activeCandidates, dateRangeText)
                PreviewAuditCardContent(
                    exactDupCount = analysis.exactDuplicateCount,
                    suspectedDupCount = analysis.suspectedDuplicateCount,
                    skippedCount = analysis.candidates.size - activeCandidates.size,
                    issueCount = analysis.issues.size,
                    newCategoryCount = newCategoryCount,
                    totalCategoryGroups = analysis.categoryMappings.size
                )
            }
        }

        WizardStepBottomButtons(
            leftLabel = "上一步",
            rightLabel = "确认写入 ${activeCandidates.size} 笔",
            rightEnabled = activeCandidates.isNotEmpty(),
            onLeftClick = onPrev,
            onRightClick = onConfirmImport
        )
    }
}

@Composable
private fun PreviewSummaryCardContent(
    candidates: List<ParsedRecordCandidate>,
    dateRangeText: String
) {
    val fonts = LocalPreviewFontSet.current
    val (counted, excluded) = remember(candidates) { candidates.partition { it.includeInTotals } }
    val expCount = candidates.count { it.type == TransactionType.EXPENSE }
    val incCount = candidates.size - expCount
    val expMinor = counted.sumMinorOf { if (it.type == TransactionType.EXPENSE) it.amountMinor else 0L }
    val incMinor = counted.sumMinorOf { if (it.type == TransactionType.INCOME) it.amountMinor else 0L }
    val balanceMinor = incMinor - expMinor
    val sign = if (balanceMinor >= 0L) "+" else ""
    Text(
        text = "待写入账单",
        style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = RedesignTokens.InkPrimary)
    )
    Text(
        text = "预计写入 ${candidates.size} 笔（支出 $expCount 笔 · 收入 $incCount 笔）",
        style = TextStyle(fontFamily = fonts.numeric, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = RedesignTokens.InkPrimary)
    )
    Text(
        text = "日期范围：$dateRangeText",
        style = TextStyle(fontFamily = fonts.numeric, fontSize = 12.sp, color = RedesignTokens.InkSecondary)
    )
    val summaryShape = FoldLedgerWorkspaceTokens.TileShape
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(summaryShape)
            .background(FoldLedgerColors.SubtleRowSurface)
            .border(BorderStroke(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.CardBorderLight), summaryShape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (excluded.isNotEmpty()) {
            FoldLedgerStatusPill(text = "计入收支", tint = FoldLedgerTint.GREEN)
        }
        Text(
            text = "总支出 ${MoneyFormatter.formatDisplay(expMinor)}",
            style = TextStyle(fontFamily = fonts.numeric, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = RedesignTokens.InkPrimary)
        )
        Text(
            text = "总收入 ${MoneyFormatter.formatDisplay(incMinor)}",
            style = TextStyle(fontFamily = fonts.numeric, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = RedesignTokens.IncomeGreen)
        )
        Text(
            text = "收支结余 $sign${MoneyFormatter.formatDisplay(balanceMinor)}",
            style = TextStyle(fontFamily = fonts.numeric, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = RedesignTokens.InkSecondary)
        )
    }
    if (excluded.isNotEmpty()) {
        val amounts = remember(excluded) {
            val byType = excluded.groupBy { it.type }
            buildList {
                byType[TransactionType.EXPENSE]?.let { rows ->
                    add("支出 ${MoneyFormatter.formatDisplay(rows.sumMinorOf { it.amountMinor })}")
                }
                byType[TransactionType.INCOME]?.let { rows ->
                    add("收入 ${MoneyFormatter.formatDisplay(rows.sumMinorOf { it.amountMinor })}")
                }
            }.joinToString(" · ")
        }
        FoldLedgerStatusPill(
            text = "不计收支 ${excluded.size} 笔 · $amounts",
            tint = FoldLedgerTint.SLATE
        )
    }
}

@Composable
private fun PreviewAuditCardContent(
    exactDupCount: Int,
    suspectedDupCount: Int,
    skippedCount: Int,
    issueCount: Int,
    newCategoryCount: Int,
    totalCategoryGroups: Int
) {
    val fonts = LocalPreviewFontSet.current
    Text(
        text = "分类与去重核查",
        style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = RedesignTokens.InkPrimary)
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FoldLedgerMetricTile(
            label = "分类组 / 新建",
            value = "$totalCategoryGroups / $newCategoryCount",
            dotColor = FoldLedgerColors.TintBlueInk,
            modifier = Modifier.weight(1f)
        )
        FoldLedgerMetricTile(
            label = "重复 / 跳过",
            value = "${exactDupCount + suspectedDupCount} / $skippedCount",
            dotColor = FoldLedgerColors.TintAmberInk,
            modifier = Modifier.weight(1f)
        )
    }
    FoldLedgerDetailRow(
        title = "异常隔离",
        value = "$issueCount 笔",
        iconKey = PreviewIconKey.ALERT,
        tint = if (issueCount > 0) FoldLedgerTint.DANGER else FoldLedgerTint.GREEN,
        valueTint = if (issueCount > 0) RedesignTokens.DangerRed else FoldLedgerColors.IncomeGreen
    )
}

@Composable
private fun ImportingProgressStep(
    progress: ImportProgress?,
    onCancel: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .foldLedgerCard()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val ratio = if (progress != null && progress.totalRows > 0) {
            (progress.processedRows.toFloat() / progress.totalRows.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        Text(
            text = progress?.stage ?: "正在写入账单…",
            style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = RedesignTokens.InkPrimary)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(CircleShape)
                .background(RedesignTokens.SoftRecessedBg)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(ratio)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(RedesignTokens.AccentYellow)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (progress != null) "${progress.processedRows} / ${progress.totalRows}" else "请稍候",
            style = TextStyle(fontFamily = fonts.numeric, fontSize = 12.5.sp, color = RedesignTokens.InkSecondary)
        )
        Spacer(modifier = Modifier.height(16.dp))
        val cancelSource = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .foldTactilePress(cancelSource, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
                .clip(CircleShape)
                .background(FoldLedgerColors.DangerSurfaceSoft)
                .border(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.DangerRed.copy(alpha = 0.25f), CircleShape)
                .foldInteractionLayer(cancelSource)
                .clickable(cancelSource, indication = null, onClick = onCancel)
                .heightIn(min = 48.dp)
                .padding(horizontal = 18.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("取消并回滚", style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = RedesignTokens.DangerRed))
        }
    }
}

@Composable
private fun ImportResultStep(
    analysis: ImportAnalysisResult?,
    report: ImportCommitReport,
    onDone: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .foldLedgerCard()
            .padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FoldLedgerIconBadge(
                iconKey = PreviewIconKey.CHECK,
                tint = FoldLedgerTint.GREEN,
                size = 56.dp,
                iconSize = 26.dp
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (report.importedCount>0) "导入完成" else "没有新增账单",
                    style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = RedesignTokens.InkPrimary)
                )
                if (analysis==null && report.batchId>0) FoldLedgerStatusPill(text = "批次 #${report.batchId}", tint = FoldLedgerTint.SLATE)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FoldLedgerMetricTile(
                    label = "成功写入",
                    value = "${report.importedCount} 笔",
                    dotColor = FoldLedgerColors.IncomeGreen,
                    valueColor = FoldLedgerColors.IncomeGreen,
                    modifier = Modifier.weight(1f)
                )
                FoldLedgerMetricTile(
                    label = "跳过重复 / 异常",
                    value = "${report.skippedDuplicateCount} / ${report.skippedByMappingOrIssueCount}",
                    dotColor = FoldLedgerColors.TintAmberInk,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FoldLedgerMetricTile(
                    label = "导入支出",
                    value = MoneyFormatter.formatDisplay(report.importedExpenseMinor),
                    dotColor = FoldLedgerColors.TintAmberInk,
                    modifier = Modifier.weight(1f)
                )
                FoldLedgerMetricTile(
                    label = "导入收入",
                    value = MoneyFormatter.formatDisplay(report.importedIncomeMinor),
                    dotColor = FoldLedgerColors.IncomeGreen,
                    valueColor = FoldLedgerColors.IncomeGreen,
                    modifier = Modifier.weight(1f)
                )
            }
            if (analysis != null && analysis.sourceApp in ledgerImportSources && report.importedCount > 0) {
                val kept = analysis.candidates.filter { it.defaultAction == DuplicateAction.KEEP }
                val expenses = kept.count { it.type == com.foldledger.app.core.model.TransactionType.EXPENSE }
                Text("支出 $expenses 笔 · 收入 ${kept.size - expenses} 笔",
                    color = RedesignTokens.InkPrimary, fontSize = 13.sp)
                if (report.transferCount + report.repaymentCount > 0) {
                    Text("转账 ${report.transferCount} 笔 · 还款 ${report.repaymentCount} 笔，均不计收支",
                        color = RedesignTokens.InkPrimary, fontSize = 13.sp)
                }
                Text("导入账户默认不计入净资产，可在资产账户校准余额后开启。",
                    color = RedesignTokens.InkMuted, fontSize = 12.sp)
            }
            if (analysis!=null) {
                val groups = remember(analysis) {
                    val skipped = analysis.issues.map { it.rowIndex to it.reason.substringBefore("：") } +
                        analysis.candidates.filter { it.duplicateStatus == DuplicateStatus.SUSPECTED_DUPLICATE && it.defaultAction == DuplicateAction.SKIP }
                            .map { it.rowIndex to "与已有记录时间和金额相近，已跳过" }
                    skipped.groupBy({ it.second },{ it.first })
                }
                groups.forEach { (reason,lines) ->
                    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        Text("$reason · ${lines.size} 笔",fontSize=14.sp,color=RedesignTokens.InkPrimary)
                        Text("第 "+lines.sorted().joinToString("、",limit=40)+" 行",fontSize=12.sp,color=RedesignTokens.InkSecondary)
                    }
                }
            }
            if (report.createdPrimaryCategories > 0 || report.createdSubCategories > 0) {
                FoldLedgerDetailRow(
                    title = "新建分类",
                    value = "一级 ${report.createdPrimaryCategories} · 二级 ${report.createdSubCategories}",
                    iconKey = PreviewIconKey.PRICE_TAG,
                    tint = FoldLedgerTint.BLUE
                )
            }
        }
        FoldLedgerPrimaryButton(
            if (analysis==null) "完成并返回" else "关闭", onDone, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("wizard_finish_btn")
        )
    }
}

@Composable
internal fun WizardStepBottomButtons(
    leftLabel: String,
    rightLabel: String,
    leftEnabled: Boolean = true,
    rightEnabled: Boolean = true,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FoldLedgerSecondaryButton(
            leftLabel, onLeftClick, Modifier.weight(0.38f).heightIn(min = 48.dp), enabled = leftEnabled
        )
        FoldLedgerPrimaryButton(
            rightLabel, onRightClick,
            Modifier.weight(0.62f).heightIn(min = 48.dp).testTag("wizard_next_btn"),
            enabled = rightEnabled
        )
    }
}
