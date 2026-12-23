package com.foldledger.app.ui.data

import com.foldledger.app.ui.components.foldChoiceSurface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.foldledger.app.core.data.backup.SafetyBackups
import com.foldledger.app.ui.components.FoldLedgerBody
import com.foldledger.app.ui.components.SettingsCard
import com.foldledger.app.ui.components.FoldLedgerHeading
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerSelectionKind
import com.foldledger.app.ui.components.FoldLedgerSelectionOption
import com.foldledger.app.ui.components.FoldLedgerSelectionRow
import com.foldledger.app.ui.components.FoldLedgerSelectionSheetOrDialog
import com.foldledger.app.ui.components.FoldLedgerTextAction
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.foldledger.app.ui.components.FoldLedgerPickerField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.FoldLedgerEmptyGraphic
import com.foldledger.app.ui.components.FoldLedgerIconBadge
import com.foldledger.app.ui.components.FoldLedgerMetricTile
import com.foldledger.app.ui.components.FoldLedgerSegmentedPill
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.settingsSurface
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
import com.foldledger.app.core.data.backup.BackupPreview
import com.foldledger.app.core.data.importer.BatchRollbackPreview
import com.foldledger.app.core.database.entity.ImportBatchEntity
import com.foldledger.app.core.model.ImportBatchStatus
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.EdgeAwareVerticalScrollCard
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.FoldLedgerDangerDialog
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.redesign.RedesignCircleIconButton
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun DataManagementEntryCard(
    batchCount: Int,
    onOpenDataManagement: () -> Unit,
    onStartQuickImport: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().testTag("data_management_entry_card"),
        verticalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.CardGap)
    ) {
        SettingsCard {
            FoldLedgerPrimaryButton("备份、恢复与导出", onOpenDataManagement,
                Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("entry_backup_manage_btn"))
            FoldLedgerBody("小星记账、钱迹、微信、支付宝及银行流水自动去重导入" + if (batchCount > 0) " · $batchCount 个批次" else "", secondary = true)
            FoldLedgerSecondaryButton("导入历史账单", onStartQuickImport,
                Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("entry_import_bills_btn"))
        }
    }
}

@Composable
internal fun DataManagementOverlay(
    spec: AdaptiveLayoutSpec,
    state: DataManagementUiState,
    topCutoutClearance: LocalizedCutoutClearance,
    onOpenImportWizard: () -> Unit,
    onCreateBackupClick: () -> Unit,
    onSelectRestoreFileClick: () -> Unit,
    onConfirmRestore: () -> Unit,
    onDismissRestorePreview: () -> Unit,
    onExportCsvClick: () -> Unit,
    onCsvUseCustomRangeChange: (Boolean) -> Unit,
    onCsvStartDateTextChange: (String) -> Unit,
    onCsvEndDateTextChange: (String) -> Unit,
    onRequestRollback: (Long) -> Unit,
    onConfirmRollback: (Long, Boolean) -> Unit,
    onDismissRollback: () -> Unit,
    onClose: () -> Unit,
    onInspectSafetyBackup: ((File) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDual = spec.isDualPane
    val isMediumPortrait = spec.layoutMode == AppLayoutMode.MEDIUM_PORTRAIT
    val cutoutInfo = LocalDisplayCutoutInfo.current

    if (isDual) {
        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .background(RedesignTokens.CanvasBg)
                .imePadding()
                .navigationBarsPadding()
                .padding(
                    start = RedesignSpacing.OuterHorizontal,
                    end = RedesignSpacing.OuterHorizontal,
                    top = RedesignSpacing.OuterVertical,
                    bottom = 0.dp
                )
                .testTag("data_management_dual_pane")
        ) {
            val gutterDp = if (spec.hingeGapDp > 0) spec.hingeGapDp.toFloat() else RedesignSpacing.PaneGutter.value
            val leftW = (maxWidth.value - gutterDp) * 0.52f
            val leftClearance = calculateTopHeaderCutoutClearance(cutoutInfo, 0f, leftW, 0f, 56f)
            val rightClearance = calculateTopHeaderCutoutClearance(cutoutInfo, leftW + gutterDp, maxWidth.value, 0f, 56f)
            val leftScrollState = rememberScrollState()
            val rightScrollState = rememberScrollState()

            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(gutterDp.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.52f)
                        .fillMaxHeight()
                        .flScrollEdgeEffect(leftScrollState, sides = FLScrollEdgeSides.BottomOnly)
                        .verticalScroll(leftScrollState)
                        .padding(top = leftClearance.topDp.dp, bottom = RedesignSpacing.OuterVertical),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DataManagementHeader(clearance = leftClearance, onClose = onClose)
                    DataActionCardsColumn(
                        state = state,
                        onOpenImportWizard = onOpenImportWizard,
                        onCreateBackupClick = onCreateBackupClick,
                        onInspectSafetyBackup = onInspectSafetyBackup,
                        onSelectRestoreFileClick = onSelectRestoreFileClick,
                        onExportCsvClick = onExportCsvClick,
                        onCsvUseCustomRangeChange = onCsvUseCustomRangeChange,
                        onCsvStartDateTextChange = onCsvStartDateTextChange,
                        onCsvEndDateTextChange = onCsvEndDateTextChange
                    )
                    ClearSelection(!state.isBusy)
                }

                EdgeAwareVerticalScrollCard(
                    scrollState = rightScrollState,
                    modifier = Modifier
                        .weight(0.48f)
                        .fillMaxHeight(),
                    bottomOuterMargin = RedesignSpacing.OuterVertical,
                    innerHorizontalPadding = 16.dp + rightClearance.startDp.dp,
                    innerTopPadding = 16.dp + rightClearance.topDp.dp,
                    innerBottomPadding = 16.dp
                ) {
                    ImportBatchHistoryList(
                        batches = state.importBatches,
                        isBusy = state.isBusy,
                        onRequestRollback = onRequestRollback
                    )
                }
            }
        }
    } else {
        val scrollState = rememberScrollState()
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(RedesignTokens.CanvasBg)
                .imePadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .then(if (isMediumPortrait) Modifier.widthIn(max = (spec.contentMaxWidthDp ?: 680).dp) else Modifier)
                    .fillMaxSize()
                    .flScrollEdgeEffect(scrollState, sides = FLScrollEdgeSides.BottomOnly)
                    .verticalScroll(scrollState)
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 10.dp + topCutoutClearance.topDp.dp,
                        bottom = 16.dp
                    )
                    .testTag(if (isMediumPortrait) "data_management_medium_portrait" else "data_management_compact_portrait"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DataManagementHeader(clearance = topCutoutClearance, onClose = onClose)
                DataActionCardsColumn(
                    state = state,
                    onOpenImportWizard = onOpenImportWizard,
                    onCreateBackupClick = onCreateBackupClick,
                    onInspectSafetyBackup = onInspectSafetyBackup,
                    onSelectRestoreFileClick = onSelectRestoreFileClick,
                    onExportCsvClick = onExportCsvClick,
                    onCsvUseCustomRangeChange = onCsvUseCustomRangeChange,
                    onCsvStartDateTextChange = onCsvStartDateTextChange,
                    onCsvEndDateTextChange = onCsvEndDateTextChange
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .settingsSurface()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ImportBatchHistoryList(
                        batches = state.importBatches,
                        isBusy = state.isBusy,
                        onRequestRollback = onRequestRollback
                    )
                }
                ClearSelection(!state.isBusy)
            }
        }
    }

    FoldLedgerRetainedOverlay(state.pendingRestorePreview) { preview, open ->
        RestoreConfirmDialog(
            preview = preview,
            busy = state.isBusy,
            open = open,
            onConfirm = onConfirmRestore,
            onDismiss = onDismissRestorePreview
        )
    }

    FoldLedgerRetainedOverlay(state.pendingRollbackPreview) { preview, open ->
        BatchRollbackConfirmDialog(
            preview = preview,
            busy = state.isBusy,
            open = open,
            onConfirm = { includeEdited -> onConfirmRollback(preview.batch.id, includeEdited) },
            onDismiss = onDismissRollback
        )
    }
}

@Composable
private fun DataManagementHeader(
    clearance: LocalizedCutoutClearance,
    onClose: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = clearance.startDp.dp, end = clearance.endDp.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RedesignCircleIconButton(
            iconKey = PreviewIconKey.CHEVRON_LEFT,
            contentDescription = "返回管理",
            onClick = onClose,
            visualSize = 34.dp,
            hitSize = 48.dp
        )
        Text(
            text = "数据管理",
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = RedesignTokens.InkPrimary
            )
        )
    }
}

@Composable
private fun DataActionCardsColumn(
    state: DataManagementUiState,
    onOpenImportWizard: () -> Unit,
    onCreateBackupClick: () -> Unit,
    onInspectSafetyBackup: ((File) -> Unit)?,
    onSelectRestoreFileClick: () -> Unit,
    onExportCsvClick: () -> Unit,
    onCsvUseCustomRangeChange: (Boolean) -> Unit,
    onCsvStartDateTextChange: (String) -> Unit,
    onCsvEndDateTextChange: (String) -> Unit
) {
    val enabled = !state.isBusy
    SettingsCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FoldLedgerIconBadge(PreviewIconKey.SHIELD, FoldLedgerTint.GREEN, size = 34.dp, iconSize = 17.dp)
            FoldLedgerHeading("完整备份", Modifier.weight(1f))
            FoldLedgerStatusPill(".flbak", FoldLedgerTint.GREEN)
        }
        FoldLedgerBody("含账本、资产、定时、账单、订阅与物品。", secondary = true)
        state.restoreWarning?.let { Text(it, color = RedesignTokens.DangerRed, fontSize = 13.5.sp) }
        Row(horizontalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.ToolbarGap)) {
            FoldLedgerPrimaryButton("生成备份", onCreateBackupClick,
                Modifier.weight(1f).heightIn(min = 48.dp).testTag("dm_create_backup_btn"), enabled)
            FoldLedgerSecondaryButton("从备份恢复", onSelectRestoreFileClick,
                Modifier.weight(1f).heightIn(min = 48.dp).testTag("dm_restore_backup_btn"), enabled)
        }
        if (onInspectSafetyBackup != null) SafetyBackupPicker(state.isBusy, onInspectSafetyBackup)
        if (state.isBusy) FoldLedgerBody("处理中…", secondary = true)
    }
    SettingsCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FoldLedgerIconBadge(PreviewIconKey.DATA, FoldLedgerTint.BLUE, size = 34.dp, iconSize = 17.dp)
            FoldLedgerHeading("导出表格", Modifier.weight(1f))
            FoldLedgerStatusPill("CSV", FoldLedgerTint.BLUE)
        }
        FoldLedgerSegmentedPill(
            liquid = true,
            options = listOf("全部账单", "指定日期"),
            selectedIndex = if (state.csvUseCustomRange) 1 else 0,
            onSelect = { onCsvUseCustomRangeChange(it == 1) },
            modifier = Modifier.fillMaxWidth()
        )
        if (state.csvUseCustomRange) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldLedgerPickerField(label = "开始日期", value = state.csvStartDateText, allowDateTyping = true,
                    onValueChange = onCsvStartDateTextChange, modifier = Modifier.weight(1f))
                FoldLedgerPickerField(label = "结束日期", value = state.csvEndDateText, allowDateTyping = true,
                    onValueChange = onCsvEndDateTextChange, modifier = Modifier.weight(1f))
            }
        }
        FoldLedgerSecondaryButton("导出 CSV 账单", onExportCsvClick,
            Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("dm_export_csv_btn"), enabled)
    }
    SettingsCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FoldLedgerIconBadge(PreviewIconKey.TRANSFER, FoldLedgerTint.GOLD, size = 34.dp, iconSize = 17.dp)
            Column(Modifier.weight(1f)) {
                FoldLedgerHeading("导入历史账单")
                Text("小星记账、钱迹、微信、支付宝及银行流水自动去重导入", fontSize = 11.5.sp, color = RedesignTokens.InkMuted)
            }
        }
        FoldLedgerSecondaryButton("选择账单文件", onOpenImportWizard,
            Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("dm_open_import_wizard_btn"), enabled)
    }
}

@Composable
private fun SafetyBackupPicker(busy: Boolean, onInspect: (File) -> Unit) {
    val context = LocalContext.current
    var show by rememberSaveable { mutableStateOf(false) }
    FoldLedgerTextAction("查看恢复前副本", { show = true }, Modifier.fillMaxWidth().testTag("dm_safety_backups"),
        enabled = !busy)
    FoldLedgerRetainedOverlay(Unit.takeIf { show }) { _, open ->
        val entries by produceState<List<SafetyBackups.Entry>?>(null, context) {
            value = withContext(Dispatchers.IO) { SafetyBackups.list(File(context.filesDir, "safety_backups")) }
        }
        val formatter = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault()) }
        val options = remember(entries) {
            entries.orEmpty().map { entry ->
                FoldLedgerSelectionOption(entry.file, formatter.format(Instant.ofEpochMilli(entry.createdAt)),
                    "${(entry.bytes + 1023) / 1024} KB")
            }
        }
        FoldLedgerSelectionSheetOrDialog(
            title = "恢复前副本", subtitle = "仅保存在本机。选择后先核对内容，再确认覆盖。",
            options = options, selectedValue = null, open = open,
            emptyText = if (entries == null) "正在读取…" else "暂无恢复前副本",
            onDismiss = { show = false },
            onSelect = { file ->
                if (show && !busy) {
                    show = false
                    onInspect(file)
                }
            }
        )
    }
}

@Composable
private fun ImportBatchHistoryList(
    batches: List<ImportBatchEntity>,
    isBusy: Boolean,
    onRequestRollback: (Long) -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    val timeFormatter = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault()) }
    Text(
        text = "导入批次记录",
        style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = RedesignTokens.InkPrimary)
    )
    if (batches.isEmpty()) {
        FoldLedgerEmptyGraphic(PreviewIconKey.DATA, "暂无导入批次", tint = FoldLedgerTint.SLATE)
        return
    }
    batches.forEach { batch ->
        val isCommitted = batch.status == ImportBatchStatus.COMMITTED
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(FoldLedgerWorkspaceTokens.InsetShape)
                .background(FoldLedgerColors.SubtleRowSurface)
                .border(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.CardBorderLight, FoldLedgerWorkspaceTokens.InsetShape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${batch.sourceApp} · ${batch.fileName}",
                    style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = RedesignTokens.InkPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${timeFormatter.format(Instant.ofEpochMilli(batch.createdAtEpochMs))} · 导入 ${batch.importedRows} · 跳过 ${batch.skippedDuplicateRows}",
                    style = TextStyle(fontFamily = fonts.numeric, fontSize = 11.sp, color = RedesignTokens.InkMuted, fontFeatureSettings = "tnum")
                )
                if (!batch.notes.isNullOrBlank()) {
                    Text(
                        text = batch.notes,
                        style = TextStyle(fontFamily = fonts.sans, fontSize = 11.sp, color = RedesignTokens.InkSecondary)
                    )
                }
            }
            if (isCommitted) {
                FoldLedgerTextAction("撤销", { onRequestRollback(batch.id) },
                    Modifier.testTag("batch_rollback_btn_${batch.id}"), enabled = !isBusy, danger = true)
            } else {
                FoldLedgerStatusPill(if (batch.status == ImportBatchStatus.ROLLED_BACK) "已撤销" else batch.status.name, FoldLedgerTint.SLATE)
            }
        }
    }
}

@Composable
private fun RestoreConfirmDialog(
    preview: BackupPreview,
    busy: Boolean,
    open: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    val fmt = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault()) }
    FoldLedgerDangerDialog(
        title = "替换当前账本？",
        message = "备份将覆盖当前全部账本数据。覆盖前会在本机保存一份副本。",
        confirmEnabled = !busy,
        open = open,
        confirmText = if (busy) "正在恢复…" else "确认覆盖恢复",
        cancelText = "取消",
        onConfirm = onConfirm,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FoldLedgerStatusPill(
                text = "备份于 ${fmt.format(Instant.ofEpochMilli(preview.createdAtEpochMs))}",
                tint = FoldLedgerTint.SLATE,
                iconKey = PreviewIconKey.CLOCK
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldLedgerMetricTile("有效账单", "${preview.activeTransactions} 笔", Modifier.weight(1f), dotColor = FoldLedgerColors.AccentYellow)
                FoldLedgerMetricTile("分类 / 批次", "${preview.categoryCount} / ${preview.importBatchCount}", Modifier.weight(1f), dotColor = FoldLedgerColors.TintBlueInk)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldLedgerMetricTile("支出总额", MoneyFormatter.formatDisplay(preview.activeExpenseMinor), Modifier.weight(1f), dotColor = FoldLedgerColors.InkPrimary)
                FoldLedgerMetricTile("收入总额", MoneyFormatter.formatDisplay(preview.activeIncomeMinor), Modifier.weight(1f), dotColor = FoldLedgerColors.IncomeGreen)
            }
        }
    }
}

@Composable
private fun BatchRollbackConfirmDialog(
    preview: BatchRollbackPreview,
    busy: Boolean,
    open: Boolean,
    onConfirm: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    var includeEdited by rememberSaveable(preview.batch.id) { mutableStateOf(false) }
    FoldLedgerDangerDialog(
        title = "撤销导入批次 #${preview.batch.id}",
        message = "批次内未修改账单 ${preview.untouchedCount} 笔；导入后曾被您编辑过的账单 ${preview.editedTransactions.size} 笔。",
        confirmText = if (busy) "正在撤销…" else "确认撤销",
        confirmEnabled = !busy,
        open = open,
        cancelText = "取消",
        onConfirm = { onConfirm(includeEdited) },
        onDismiss = onDismiss
    ) {
        if (preview.editedTransactions.isNotEmpty()) {
            FoldLedgerSelectionRow(
                "一并撤销已编辑的 ${preview.editedTransactions.size} 笔",
                includeEdited, { includeEdited = it }, kind = FoldLedgerSelectionKind.Checkbox, enabled = !busy
            )
        }
    }
}

@Composable
internal fun FilterPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    val chipSource = remember(label) { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .semantics { this.selected = selected }
            .foldChoiceSurface(selected)
            .foldInteractionLayer(chipSource)
            .clickable(chipSource, indication = null, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 12.sp,
                color = RedesignTokens.InkPrimary
            )
        )
    }
}
