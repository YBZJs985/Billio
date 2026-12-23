package com.foldledger.app.ui.ledger

import com.foldledger.app.ui.components.previewPress
import com.foldledger.app.ui.components.neutralControl
import com.foldledger.app.ui.components.liquidPreview
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.ui.components.FoldLedgerEmptyGraphic
import com.foldledger.app.ui.components.sectionRule
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.foldledger.app.ui.components.foldLedgerCard
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.adaptive.LocalDisplayCutoutInfo
import com.foldledger.app.core.adaptive.calculateTopHeaderCutoutClearance
import com.foldledger.app.ui.components.FoldLedgerPickerField
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.model.DateRangePreset
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionFilter
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.EdgeAwareLazyListCard
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.flHorizontalScrollEdgeEffect
import com.foldledger.app.ui.components.FoldLedgerDangerDialog
import com.foldledger.app.ui.components.FoldLedgerDisclosure
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerPanelActions
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewDayGroup
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.PreviewTransaction
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.RedesignCircleIconButton
import com.foldledger.app.ui.designpreview.redesign.RedesignDayGroupPill
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import com.foldledger.app.ui.designpreview.redesign.RedesignTransactionRow
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HistoryFilterBatchOverlay(
    filter: TransactionFilter,
    results: List<PreviewDayGroup>,
    expenseCategories: List<PreviewCategory>,
    incomeCategories: List<PreviewCategory>,
    isBatchMode: Boolean,
    selectedBatchIds: Set<Long>,
    onQueryChange: (String) -> Unit,
    onUpdateFilter: ((TransactionFilter) -> TransactionFilter) -> Unit,
    onResetFilter: () -> Unit,
    onSelectTx: (PreviewTransaction) -> Unit,
    onEnterBatchMode: (Long?) -> Unit,
    onExitBatchMode: () -> Unit,
    onToggleBatchSelect: (Long) -> Unit,
    onSelectAllBatch: (Collection<Long>) -> Unit,
    onBatchSoftDelete: () -> Unit,
    onBatchUpdateCategory: (Long, Long?) -> Unit,
    onClose: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    val cutoutInfo = LocalDisplayCutoutInfo.current
    var showFilterPanel by rememberSaveable { mutableStateOf(false) }
    var filterResetEpoch by rememberSaveable { mutableIntStateOf(0) }
    var showBatchDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var showBatchCategoryDialog by rememberSaveable { mutableStateOf(false) }

    val allVisibleTxs = remember(results) { results.flatMap { it.items } }
    val filteredTotals = remember(allVisibleTxs) {
        var exp = 0L
        var inc = 0L
        allVisibleTxs.forEach { tx ->
            if (!tx.includeInTotals) return@forEach
            if (tx.type == TransactionType.EXPENSE) exp += tx.amountMinor
            else if (!tx.isRefundCredit) inc += tx.amountMinor
        }
        exp to inc
    }
    val activeFilterCount = remember(filter) {
        listOf(
            filter.datePreset != DateRangePreset.ALL,
            filter.type != null,
            filter.primaryCategoryId != null,
            filter.subCategoryId != null,
            filter.minAmountMinor != null || filter.maxAmountMinor != null
        ).count { it }
    }
    val effectiveSelectedIds = remember(allVisibleTxs, selectedBatchIds) {
        val visibleIds = allVisibleTxs.mapTo(HashSet()) { it.id }
        selectedBatchIds.intersect(visibleIds)
    }
    val selectedTxs = remember(allVisibleTxs, effectiveSelectedIds) {
        allVisibleTxs.filter { it.id in effectiveSelectedIds }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(RedesignTokens.CanvasBg)
    ) {
        val headerClearance = calculateTopHeaderCutoutClearance(
            cutoutInfo = cutoutInfo,
            slotLeftDp = 0f,
            slotRightDp = maxWidth.value,
            slotTopDp = 0f,
            slotHeightDp = 54f
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .navigationBarsPadding()
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp + headerClearance.topDp.dp,
                    bottom = 0.dp
                )
                .testTag("history_filter_overlay"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = headerClearance.startDp.dp, end = headerClearance.endDp.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BasicTextField(
                value = filter.keyword,
                onValueChange = onQueryChange,
                singleLine = true,
                cursorBrush = SolidColor(RedesignTokens.InkPrimary),
                textStyle = TextStyle(fontFamily = fonts.sans, fontSize = 15.sp, color = RedesignTokens.InkPrimary),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    .then(if (liquidPreview) Modifier.neutralControl(FoldLedgerWorkspaceTokens.ControlShape)
                        else Modifier.sectionRule(bottom = true)).semantics { contentDescription = "搜索账单" },
                decorationBox = { field ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(previewIcon(PreviewIconKey.SEARCH), null, tint = RedesignTokens.InkSecondary, modifier = Modifier.size(18.dp))
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (filter.keyword.isEmpty()) {
                                Text("搜索备注、商户或分类", fontFamily = fonts.sans, fontSize = 14.sp, color = RedesignTokens.InkSecondary)
                            }
                            field()
                        }
                        if (filter.keyword.isNotEmpty()) {
                            val clearSrc = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier.size(48.dp).clip(CircleShape)
                                    .foldInteractionLayer(clearSrc, outline = CircleShape)
                                    .clickable(clearSrc, indication = null) { onQueryChange("") }
                                    .testTag("search_clear_keyword_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(previewIcon(PreviewIconKey.CLOSE), "清空搜索词", tint = RedesignTokens.InkSecondary,
                                    modifier = Modifier.size(22.dp).background(RedesignTokens.SoftRecessedBg, CircleShape).padding(5.dp))
                            }
                        }
                    }
                }
            )
            RedesignCircleIconButton(
                iconKey = PreviewIconKey.CLOSE,
                contentDescription = "关闭筛选搜索",
                onClick = onClose,
                visualSize = 36.dp,
                hitSize = 48.dp
            )
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterActionPill(
                    label = if (activeFilterCount > 0) "筛选 · $activeFilterCount" else "筛选",
                    icon = PreviewIconKey.FILTER,
                    active = showFilterPanel || filter.isActive,
                    onClick = { showFilterPanel = !showFilterPanel }
                )
                if (filter.isActive) {
                    FilterActionPill(
                        label = "重置",
                        active = false,
                        onClick = {
                            filterResetEpoch++
                            onResetFilter()
                        }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isBatchMode && allVisibleTxs.isNotEmpty()) {
                    val allSelected = allVisibleTxs.all { it.id in effectiveSelectedIds }
                    FilterActionPill(
                        label = if (allSelected) "取消全选" else "全选",
                        active = allSelected,
                        onClick = {
                            if (allSelected) {
                                onSelectAllBatch(emptyList())
                            } else {
                                onSelectAllBatch(allVisibleTxs.map { it.id })
                            }
                        }
                    )
                }
                FilterActionPill(
                    label = if (isBatchMode) "退出多选" else "多选",
                    active = isBatchMode,
                    onClick = {
                        if (isBatchMode) onExitBatchMode() else onEnterBatchMode(null)
                    }
                )
            }
        }

        // The parent has already applied actual IME and navigation insets. Reserve
        // space for results below the scrollable filter and keep batch actions fixed.
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
        val filterLimit = maxHeight * .70f
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FoldLedgerDisclosure(visible = showFilterPanel) {
            Box(Modifier.heightIn(max = filterLimit)) {
                HistoryFilterPanel(
                    filter = filter,
                    resetEpoch = filterResetEpoch,
                    expenseCategories = expenseCategories,
                    incomeCategories = incomeCategories,
                    onUpdateFilter = onUpdateFilter
                )
            }
        }

        if (allVisibleTxs.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("共 ${allVisibleTxs.size} 笔", fontSize = 12.sp, color = RedesignTokens.InkSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (filteredTotals.first > 0L) {
                        Text(
                            text = "支 ${MoneyFormatter.formatDisplay(filteredTotals.first)}",
                            fontFamily = fonts.numeric,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = RedesignTokens.InkPrimary
                        )
                    }
                    if (filteredTotals.second > 0L) {
                        Text(
                            text = "收 ${MoneyFormatter.formatDisplay(filteredTotals.second)}",
                            fontFamily = fonts.numeric,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = RedesignTokens.IncomeGreen
                        )
                    }
                }
            }
        }

        if (results.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(bottom = if (isBatchMode) 10.dp else 12.dp)
                    .foldLedgerCard(),
                contentAlignment = Alignment.Center
            ) {
                FoldLedgerEmptyGraphic(
                    iconKey = PreviewIconKey.SEARCH,
                    title = if (filter.isActive) "未找到符合条件的账单" else "暂无账单记录",
                    tint = FoldLedgerTint.SLATE
                )
            }
        } else {
            val resultListState = rememberLazyListState()
            EdgeAwareLazyListCard(
                listState = resultListState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("history_result_list_card"),
                bottomOuterMargin = if (isBatchMode) 10.dp else 12.dp,
                innerHorizontalPadding = 14.dp,
                innerTopPadding = 10.dp,
                innerBottomPadding = 12.dp,
                edgeSides = if (isBatchMode) FLScrollEdgeSides.BottomOnly else FLScrollEdgeSides.None,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                results.forEachIndexed { index, group ->
                    val hdrKey = group.dateKey.ifEmpty { "${index}_${group.dateLabel}" }
                    item(key = "filter_hdr_$hdrKey") {
                        RedesignDayGroupPill(
                            group = group,
                            compact = true,
                            modifier = Modifier.animateItem()
                        )
                    }
                    items(group.items, key = { "filter_${it.id}" }) { tx ->
                        val checked = tx.id in effectiveSelectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isBatchMode) {
                                val check = remember(tx.id) { MutableInteractionSource() }
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .foldInteractionLayer(check)
                                        .clickable(check, indication = null) { onToggleBatchSelect(tx.id) }
                                        .testTag("batch_checkbox_${tx.id}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(if (checked) RedesignTokens.AccentYellow else RedesignTokens.SoftRecessedBg)
                                            .border(
                                                width = 1.5.dp,
                                                color = if (checked) RedesignTokens.AccentYellow else RedesignTokens.InkMuted,
                                                shape = CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (checked) {
                                            Icon(
                                                imageVector = previewIcon(PreviewIconKey.CHECK),
                                                contentDescription = "已选中",
                                                tint = RedesignTokens.OnAccentYellow,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            RedesignTransactionRow(
                                item = tx,
                                isSelected = isBatchMode && checked,
                                compact = true,
                                onClick = {
                                    if (isBatchMode) {
                                        onToggleBatchSelect(tx.id)
                                    } else {
                                        onSelectTx(tx)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        }
        }
        val reduceMotion = LocalReduceMotion.current
        AnimatedVisibility(
            visible = isBatchMode,
            enter = if (reduceMotion) EnterTransition.None
            else slideInVertically(FoldLedgerMotion.settle(FoldLedgerMotion.MICRO_MS)) { it / 2 } +
                fadeIn(FoldLedgerMotion.settle(FoldLedgerMotion.MICRO_MS)),
            exit = if (reduceMotion) ExitTransition.None
            else slideOutVertically(FoldLedgerMotion.depart(FoldLedgerMotion.PANEL_EXIT_MS)) { it / 2 } +
                fadeOut(FoldLedgerMotion.depart(FoldLedgerMotion.PANEL_EXIT_MS))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (liquidPreview) Modifier.neutralControl(FoldLedgerWorkspaceTokens.NavContainerShape)
                        else Modifier.foldLedgerCard())
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "已选 ${effectiveSelectedIds.size} 笔",
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = RedesignTokens.InkPrimary,
                            fontFeatureSettings = "tnum"
                        )
                    )
                    if (effectiveSelectedIds.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .clip(FoldLedgerWorkspaceTokens.PillShape)
                                .then(if (liquidPreview) Modifier.neutralControl(FoldLedgerWorkspaceTokens.PillShape)
                                    else Modifier.background(RedesignTokens.SoftRecessedBg))
                                .historyAction { onSelectAllBatch(emptyList()) }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                                .testTag("batch_clear_selection_btn")
                        ) {
                            Text(
                                text = "清空",
                                style = TextStyle(
                                    fontFamily = fonts.sans,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.5.sp,
                                    color = RedesignTokens.InkSecondary
                                )
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .clip(FoldLedgerWorkspaceTokens.PillShape)
                            .then(if (liquidPreview) Modifier.neutralControl(FoldLedgerWorkspaceTokens.PillShape)
                                else Modifier.background(RedesignTokens.SoftRecessedBg))
                            .historyAction(enabled = effectiveSelectedIds.isNotEmpty()) {
                                showBatchCategoryDialog = true
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            previewIcon(PreviewIconKey.EDIT),
                            contentDescription = null,
                            tint = if (effectiveSelectedIds.isNotEmpty()) RedesignTokens.InkPrimary else RedesignTokens.InkMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "改分类",
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp,
                                color = if (effectiveSelectedIds.isNotEmpty()) RedesignTokens.InkPrimary else RedesignTokens.InkMuted
                            )
                        )
                    }
                    val batchDeleteSource = remember { MutableInteractionSource() }
                    val deleteEnabled = effectiveSelectedIds.isNotEmpty()
                    Row(
                        modifier = Modifier
                            .foldTactilePress(batchDeleteSource, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE, enabled = deleteEnabled)
                            .clip(CircleShape)
                            .background(if (deleteEnabled) FoldLedgerColors.DangerSurfaceSoft else RedesignTokens.SoftRecessedBg)
                            .then(
                                if (deleteEnabled) Modifier.border(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.DangerRed.copy(alpha = 0.25f), CircleShape)
                                else Modifier
                            )
                            .foldInteractionLayer(batchDeleteSource, deleteEnabled)
                            .clickable(batchDeleteSource, indication = null, enabled = deleteEnabled) {
                                showBatchDeleteConfirm = true
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            previewIcon(PreviewIconKey.TRASH),
                            contentDescription = null,
                            tint = if (deleteEnabled) RedesignTokens.DangerRed else RedesignTokens.InkMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "批量删除",
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp,
                                color = if (deleteEnabled) RedesignTokens.DangerRed else RedesignTokens.InkMuted
                            )
                        )
                    }
                }
            }
        }
        }
    }

    FoldLedgerRetainedOverlay(Unit.takeIf { showBatchDeleteConfirm && isBatchMode && selectedTxs.isNotEmpty() }) { _, open ->
        FoldLedgerDangerDialog(
            title = "删除已选 ${effectiveSelectedIds.size} 笔账单",
            message = if (com.foldledger.app.ui.reimbursement.LocalClaims.current.lines.any { it.id in effectiveSelectedIds })
                "将同时取消相关报销并撤回回款，撤销删除仅恢复原账单。" else "删除后可通过底部提示条撤销恢复，统计汇总将同步更新。",
            confirmText = "确认删除",
            cancelText = "取消",
            onConfirm = {
                showBatchDeleteConfirm = false
                onBatchSoftDelete()
            },
            onDismiss = { showBatchDeleteConfirm = false },
            open = open
        )
    }

    FoldLedgerRetainedOverlay(Unit.takeIf { showBatchCategoryDialog && isBatchMode && selectedTxs.isNotEmpty() }) { _, open ->
        BatchCategoryPickerDialog(
            selectedTransactions = selectedTxs,
            expenseCategories = expenseCategories,
            incomeCategories = incomeCategories,
            onConfirm = { primaryId, subId ->
                showBatchCategoryDialog = false
                onBatchUpdateCategory(primaryId, subId)
            },
            onDismiss = { showBatchCategoryDialog = false },
            open = open
        )
    }
}

@Composable
private fun Modifier.historyAction(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    return previewPress(source, enabled).foldInteractionLayer(source, enabled)
        .clickable(source, indication = null, enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
}

@Composable
private fun FilterActionPill(
    label: String,
    active: Boolean,
    icon: PreviewIconKey? = null,
    onClick: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .then(if (liquidPreview) Modifier.neutralControl(FoldLedgerWorkspaceTokens.PillShape, active)
                else Modifier.foldChoiceSurface(active, idle = Color.Transparent))
            .historyAction(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = previewIcon(icon),
                contentDescription = null,
                tint = RedesignTokens.InkPrimary,
                modifier = Modifier.size(13.dp)
            )
        }
        Text(
            text = label,
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 12.sp,
                color = RedesignTokens.InkPrimary
            )
        )
    }
}

@Composable
private fun HistoryFilterPanel(
    filter: TransactionFilter,
    resetEpoch: Int,
    expenseCategories: List<PreviewCategory>,
    incomeCategories: List<PreviewCategory>,
    onUpdateFilter: ((TransactionFilter) -> TransactionFilter) -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    var minText by rememberSaveable(resetEpoch) {
        mutableStateOf(filter.minAmountMinor?.let { MoneyFormatter.formatEdit(it) } ?: "")
    }
    var maxText by rememberSaveable(resetEpoch) {
        mutableStateOf(filter.maxAmountMinor?.let { MoneyFormatter.formatEdit(it) } ?: "")
    }
    var startDateText by rememberSaveable(resetEpoch) {
        mutableStateOf(filter.customStartDate?.toString() ?: "")
    }
    var endDateText by rememberSaveable(resetEpoch) {
        mutableStateOf(filter.customEndDate?.toString() ?: "")
    }

    val categoryOptions = when (filter.type) {
        TransactionType.EXPENSE -> expenseCategories
        TransactionType.INCOME -> incomeCategories
        null -> expenseCategories + incomeCategories
    }
    val selectedPrimary = categoryOptions.firstOrNull { it.id == filter.primaryCategoryId }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .sectionRule(top = true, bottom = true)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 时间范围
        val presetRowState = rememberLazyListState()
        LazyRow(
            state = presetRowState,
            modifier = Modifier
                .fillMaxWidth()
                .flHorizontalScrollEdgeEffect(presetRowState),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(DateRangePreset.entries, key = { it.name }) { preset ->
                FilterChoiceChip(
                    label = preset.label,
                    selected = filter.datePreset == preset,
                    onClick = { onUpdateFilter { it.copy(datePreset = preset) } }
                )
            }
        }

        if (filter.datePreset == DateRangePreset.CUSTOM) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FoldLedgerPickerField(
                    value = startDateText,
                    label = "开始日期",
                    allowDateTyping = true,
                    onValueChange = { raw ->
                        startDateText = raw.take(10)
                        val parsed = runCatching { LocalDate.parse(startDateText.trim()) }.getOrNull()
                        if (parsed != null || startDateText.isBlank()) onUpdateFilter { it.copy(customStartDate = parsed) }
                    },
                    modifier = Modifier.weight(1f)
                )
                FoldLedgerPickerField(
                    value = endDateText,
                    label = "结束日期",
                    allowDateTyping = true,
                    onValueChange = { raw ->
                        endDateText = raw.take(10)
                        val parsed = runCatching { LocalDate.parse(endDateText.trim()) }.getOrNull()
                        if (parsed != null || endDateText.isBlank()) onUpdateFilter { it.copy(customEndDate = parsed) }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 收支类型
        val typeRowState = rememberLazyListState()
        LazyRow(
            state = typeRowState,
            modifier = Modifier
                .fillMaxWidth()
                .flHorizontalScrollEdgeEffect(typeRowState),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item(key = "all_type") {
                FilterChoiceChip(
                    label = "全部收支",
                    selected = filter.type == null,
                    onClick = { onUpdateFilter { it.copy(type = null, primaryCategoryId = null, subCategoryId = null) } }
                )
            }
            item(key = "exp_type") {
                FilterChoiceChip(
                    label = "支出",
                    selected = filter.type == TransactionType.EXPENSE,
                    onClick = { onUpdateFilter { it.copy(type = TransactionType.EXPENSE, primaryCategoryId = null, subCategoryId = null) } }
                )
            }
            item(key = "inc_type") {
                FilterChoiceChip(
                    label = "收入",
                    selected = filter.type == TransactionType.INCOME,
                    onClick = { onUpdateFilter { it.copy(type = TransactionType.INCOME, primaryCategoryId = null, subCategoryId = null) } }
                )
            }
        }

        // 一级分类
        val primaryRowState = rememberLazyListState()
        LazyRow(
            state = primaryRowState,
            modifier = Modifier
                .fillMaxWidth()
                .flHorizontalScrollEdgeEffect(primaryRowState),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item(key = "all_primary") {
                FilterChoiceChip(
                    label = "全部分类",
                    selected = filter.primaryCategoryId == null,
                    onClick = { onUpdateFilter { it.copy(primaryCategoryId = null, subCategoryId = null) } }
                )
            }
            items(categoryOptions, key = { "fp_${it.id}" }) { cat ->
                FilterChoiceChip(
                    label = cat.name,
                    selected = filter.primaryCategoryId == cat.id,
                    iconKey = cat.iconKeyOverride ?: cat.icon.name.lowercase(),
                    onClick = { onUpdateFilter { it.copy(primaryCategoryId = cat.id, subCategoryId = null) } }
                )
            }
        }

        // 二级分类（当选定一级且存在二级时）
        if (selectedPrimary != null && selectedPrimary.subCategories.isNotEmpty()) {
            val subRowState = rememberLazyListState()
            LazyRow(
                state = subRowState,
                modifier = Modifier
                    .fillMaxWidth()
                    .flHorizontalScrollEdgeEffect(subRowState),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item(key = "all_sub") {
                    FilterChoiceChip(
                        label = "全部子类",
                        selected = filter.subCategoryId == null,
                        onClick = { onUpdateFilter { it.copy(subCategoryId = null) } }
                    )
                }
                items(selectedPrimary.subCategories, key = { "fs_$it" }) { subName ->
                    val subId = selectedPrimary.subCategoryIds[subName] ?: return@items
                    FilterChoiceChip(
                        label = subName,
                        selected = filter.subCategoryId == subId,
                        onClick = { onUpdateFilter { it.copy(subCategoryId = subId) } }
                    )
                }
            }
        }

        // 金额区间
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactInputBox(
                value = minText,
                placeholder = "最低金额(元)",
                keyboardType = KeyboardType.Decimal,
                onValueChange = { raw ->
                    minText = raw
                    val parsed = MoneyFormatter.parseYuanToMinorOrNull(minText.trim())
                    if (parsed != null || minText.isBlank()) onUpdateFilter { it.copy(minAmountMinor = parsed) }
                },
                modifier = Modifier.weight(1f)
            )
            Text("—", style = TextStyle(fontFamily = fonts.sans, color = RedesignTokens.InkMuted))
            CompactInputBox(
                value = maxText,
                placeholder = "最高金额(元)",
                keyboardType = KeyboardType.Decimal,
                onValueChange = { raw ->
                    maxText = raw
                    val parsed = MoneyFormatter.parseYuanToMinorOrNull(maxText.trim())
                    if (parsed != null || maxText.isBlank()) onUpdateFilter { it.copy(maxAmountMinor = parsed) }
                },
                modifier = Modifier.weight(1f)
            )
        }
        val problem = when {
            filter.datePreset == DateRangePreset.CUSTOM && listOf(startDateText, endDateText).any {
                it.isNotBlank() && runCatching { LocalDate.parse(it.trim()) }.isFailure
            } -> "请输入有效日期"
            filter.datePreset == DateRangePreset.CUSTOM && filter.customStartDate != null &&
                filter.customEndDate != null && filter.customStartDate > filter.customEndDate -> "开始日期不能晚于结束日期"
            listOf(minText, maxText).any { it.isNotBlank() && MoneyFormatter.parseYuanToMinorOrNull(it) == null } ->
                "请输入有效金额，最多两位小数"
            filter.minAmountMinor != null && filter.maxAmountMinor != null &&
                filter.minAmountMinor > filter.maxAmountMinor -> "最低金额不能超过最高金额"
            else -> null
        }
        if (problem != null) Text(problem, fontSize = 12.sp, color = RedesignTokens.DangerRed)
    }
}

@Composable
private fun FilterChoiceChip(
    label: String,
    selected: Boolean,
    iconKey: String? = null,
    onClick: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .heightIn(min = 38.dp)
            .then(if (liquidPreview) Modifier.neutralControl(FoldLedgerWorkspaceTokens.PillShape, selected)
                else Modifier.foldChoiceSurface(selected, idle = Color.Transparent))
            .historyAction(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!iconKey.isNullOrBlank()) {
            CategoryIconView(
                iconKey = iconKey,
                slot = CategoryIconSlot.COMPACT_CONTEXT,
                iconSizeOverride = 15.dp,
                categoryLabel = label
            )
        }
        Text(
            text = label,
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 11.5.sp,
                color = RedesignTokens.InkPrimary
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun CompactInputBox(
    value: String,
    placeholder: String,
    keyboardType: KeyboardType,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    Box(
        modifier = modifier
            .then(if (liquidPreview) Modifier.neutralControl(FoldLedgerWorkspaceTokens.InsetShape)
                else Modifier.clip(FoldLedgerWorkspaceTokens.ChipShape).background(RedesignTokens.SoftRecessedBg))
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = TextStyle(fontFamily = fonts.sans, fontSize = 11.5.sp, color = RedesignTokens.InkMuted)
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            cursorBrush = SolidColor(RedesignTokens.AccentYellow),
            textStyle = TextStyle(
                fontFamily = fonts.numeric,
                fontSize = 12.sp,
                color = RedesignTokens.InkPrimary,
                fontFeatureSettings = "tnum"
            ),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = placeholder }
        )
    }
}

@Composable
private fun BatchCategoryPickerDialog(
    selectedTransactions: List<PreviewTransaction>,
    expenseCategories: List<PreviewCategory>,
    incomeCategories: List<PreviewCategory>,
    onConfirm: (Long, Long?) -> Unit,
    onDismiss: () -> Unit,
    open: Boolean = true
) {
    val fonts = LocalPreviewFontSet.current
    val types = selectedTransactions.map { it.type }.distinct()
    val isMixedType = types.size > 1
    val targetType = types.firstOrNull() ?: TransactionType.EXPENSE
    val categories = if (targetType == TransactionType.EXPENSE) expenseCategories else incomeCategories
    var selectedPrimaryId by rememberSaveable(categories) { mutableStateOf(categories.firstOrNull()?.id) }
    var selectedSubId by rememberSaveable(selectedPrimaryId) { mutableStateOf<Long?>(null) }
    val selectedPrimary = categories.firstOrNull { it.id == selectedPrimaryId }

    FoldLedgerModalContainer(onDismissRequest = onDismiss, open = open) {
        FoldLedgerModalHeader(
            title = "批量修改分类 (${selectedTransactions.size} 笔)",
            onClose = onDismiss
        )
        if (isMixedType) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(FoldLedgerWorkspaceTokens.ControlRadius))
                    .background(FoldLedgerColors.DangerSurfaceSoft)
                    .padding(14.dp)
            ) {
                Text(
                    text = "同时选中了支出和收入账单，请仅勾选同一收支类型后再批量修改分类。",
                    style = TextStyle(fontFamily = fonts.sans, fontSize = 13.sp, color = RedesignTokens.DangerRed)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val batchPrimaryState = rememberLazyListState()
                LazyRow(
                    state = batchPrimaryState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .flHorizontalScrollEdgeEffect(batchPrimaryState),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(categories, key = { "bp_${it.id}" }) { cat ->
                        FilterChoiceChip(
                            label = cat.name,
                            selected = cat.id == selectedPrimaryId,
                            iconKey = cat.iconKeyOverride ?: cat.icon.name.lowercase(),
                            onClick = {
                                selectedPrimaryId = cat.id
                                selectedSubId = null
                            }
                        )
                    }
                }
                if (selectedPrimary != null && selectedPrimary.subCategories.isNotEmpty()) {
                    val batchSubState = rememberLazyListState()
                    LazyRow(
                        state = batchSubState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .flHorizontalScrollEdgeEffect(batchSubState),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item(key = "bs_none") {
                            FilterChoiceChip(
                                label = "不设二级",
                                selected = selectedSubId == null,
                                onClick = { selectedSubId = null }
                            )
                        }
                        items(selectedPrimary.subCategories, key = { "bs_$it" }) { subName ->
                            val subId = selectedPrimary.subCategoryIds[subName] ?: return@items
                            FilterChoiceChip(
                                label = subName,
                                selected = selectedSubId == subId,
                                onClick = { selectedSubId = subId }
                            )
                        }
                    }
                }
            }
        }
        FoldLedgerPanelActions {
            FoldLedgerSecondaryButton(text = "取消", onClick = { if (open) onDismiss() })
            if (!isMixedType && selectedPrimaryId != null) {
                FoldLedgerPrimaryButton(
                    text = "确认修改",
                    onClick = { if (open) onConfirm(selectedPrimaryId!!, selectedSubId) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
