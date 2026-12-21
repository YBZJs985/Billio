package com.foldledger.app.ui.data

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import com.foldledger.app.ui.components.FoldLedgerConfirmDialog
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.flHorizontalScrollEdgeEffect
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldLedgerCard
import com.foldledger.app.ui.components.foldLedgerActionSurface
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.importer.CategoryMappingDecision
import com.foldledger.app.core.data.importer.CategoryMappingGroup
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.core.data.importer.CategoryMappingKey
import com.foldledger.app.core.data.importer.DuplicateAction
import com.foldledger.app.core.data.importer.DuplicateStatus
import com.foldledger.app.core.data.importer.ImportAnalysisResult
import com.foldledger.app.core.data.importer.MappingConfidence
import com.foldledger.app.core.data.importer.ParsedRecordCandidate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerPanelActions
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import com.foldledger.app.ui.ledger.CategoryIconPickerOverlay

internal fun ParsedRecordCandidate.mappingKey() = CategoryMappingKey(
    type, rawPrimaryCategory.trim().ifEmpty { "其他" }, rawSubCategory?.trim()?.takeIf(String::isNotEmpty)
)

internal fun CategoryMappingKey.stableId() =
    "${type}_${rawPrimaryCategory.length}_${rawPrimaryCategory}_${rawSubCategory.orEmpty()}"

@Composable
internal fun CategoryMappingStep(
    isDualPane: Boolean,
    groups: List<CategoryMappingGroup>,
    decisions: Map<CategoryMappingKey, CategoryMappingDecision>,
    selectedKey: CategoryMappingKey?,
    expenseCategories: List<PreviewCategory>,
    incomeCategories: List<PreviewCategory>,
    onSelectKey: (CategoryMappingKey) -> Unit,
    onUpdateDecision: (CategoryMappingKey, CategoryMappingDecision) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    candidates: List<ParsedRecordCandidate> = emptyList(),
    rowOverrides: Map<Int, CategoryMappingDecision> = emptyMap(),
    onUpdateRowDecision: (Int, CategoryMappingDecision) -> Unit = { _, _ -> },
    onClearRowDecision: (Int) -> Unit = {},
    showPersonalTemplateBanner: Boolean = false,
    isBusy: Boolean = false,
    onApplyPersonalTemplate: () -> Unit = {}
) {
    val fonts = LocalPreviewFontSet.current
    val groupSaver = remember(groups) {
        Saver<CategoryMappingGroup?, String>(
            save = { it?.key?.stableId() },
            restore = { id -> groups.firstOrNull { it.key.stableId() == id } }
        )
    }
    var compactEditingGroup by rememberSaveable(stateSaver = groupSaver) { mutableStateOf<CategoryMappingGroup?>(null) }
    var rowAdjustGroup by rememberSaveable(stateSaver = groupSaver) { mutableStateOf<CategoryMappingGroup?>(null) }
    var confirmTemplate by rememberSaveable { mutableStateOf(false) }
    val activeGroup = groups.firstOrNull { it.key == selectedKey } ?: groups.firstOrNull()
    val byCategory = remember(candidates) { candidates.groupBy { it.mappingKey() } }
    fun candidatesForGroup(group: CategoryMappingGroup) = byCategory[group.key].orEmpty()

    FoldLedgerConfirmDialog(
        title = "应用个人分类模板？",
        message = "缺少的分类会立即保存，退出导入也会保留。重新匹配将重置本次分类调整和去重选择。",
        confirmText = "保存并匹配",
        onConfirm = { confirmTemplate = false; onApplyPersonalTemplate() },
        onDismiss = { confirmTemplate = false },
        confirmEnabled = !isBusy,
        open = confirmTemplate
    )

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showPersonalTemplateBanner) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(RedesignTokens.AccentYellowSoft)
                    .border(1.dp, RedesignTokens.AccentYellow, RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "小黑记账个人分类模板",
                    style = TextStyle(fontFamily = fonts.sans, fontSize = 11.5.sp, color = RedesignTokens.InkPrimary),
                    modifier = Modifier.weight(1f).padding(end = 10.dp)
                )
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .foldLedgerActionSurface({ confirmTemplate = true }, shape = FoldLedgerWorkspaceTokens.PillShape, enabled = !isBusy)
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                        .testTag("wizard_apply_personal_template_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isBusy) "应用中..." else "应用个人模板",
                        style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, color = RedesignTokens.OnAccentYellow)
                    )
                }
            }
        }

        if (isDualPane) {
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val dualListState = rememberLazyListState()
                LazyColumn(
                    state = dualListState,
                    modifier = Modifier
                        .weight(0.46f)
                        .fillMaxHeight()
                        .foldLedgerCard()
                        .padding(12.dp)
                        .testTag("category_mapping_source_list"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(groups, key = { it.key.stableId() }) { group ->
                        val dec = decisions[group.key] ?: group.recommendedDecision
                        val groupRows = candidatesForGroup(group)
                        val rowOverrideCount = groupRows.count { it.rowIndex in rowOverrides }
                        SourceCategoryMappingRow(
                            group = group,
                            decision = dec,
                            selected = activeGroup?.key == group.key,
                            rowOverrideCount = rowOverrideCount,
                            expenseCategories = expenseCategories,
                            incomeCategories = incomeCategories,
                            onClick = { onSelectKey(group.key) }
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(0.54f)
                        .fillMaxHeight()
                        .foldLedgerCard()
                        .padding(14.dp)
                        .testTag("category_mapping_target_pane")
                ) {
                    if (activeGroup != null) {
                        val dec = decisions[activeGroup.key] ?: activeGroup.recommendedDecision
                        val groupRows = candidatesForGroup(activeGroup)
                        val rowOverrideCount = groupRows.count { it.rowIndex in rowOverrides }
                        CategoryMappingTargetEditor(
                            group = activeGroup,
                            currentDecision = dec,
                            expenseCategories = expenseCategories,
                            incomeCategories = incomeCategories,
                            groupRowCount = groupRows.size,
                            rowOverrideCount = rowOverrideCount,
                            onOpenRowAdjust = { rowAdjustGroup = activeGroup },
                            onDecisionChange = { next -> onUpdateDecision(activeGroup.key, next) }
                        )
                    }
                }
            }
        } else {
            val singleListState = rememberLazyListState()
            LazyColumn(
                state = singleListState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .foldLedgerCard()
                    .padding(12.dp)
                    .testTag("category_mapping_source_list"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(groups, key = { it.key.stableId() }) { group ->
                    val dec = decisions[group.key] ?: group.recommendedDecision
                    val groupRows = candidatesForGroup(group)
                    val rowOverrideCount = groupRows.count { it.rowIndex in rowOverrides }
                    SourceCategoryMappingRow(
                        group = group,
                        decision = dec,
                        selected = false,
                        rowOverrideCount = rowOverrideCount,
                        expenseCategories = expenseCategories,
                        incomeCategories = incomeCategories,
                        onClick = { compactEditingGroup = group }
                    )
                }
            }
        }

        WizardStepBottomButtons(
            leftLabel = "上一步",
            rightLabel = "下一步：重复与异常",
            leftEnabled = !isBusy,
            rightEnabled = !isBusy,
            onLeftClick = onPrev,
            onRightClick = onNext
        )
    }

    FoldLedgerRetainedOverlay(compactEditingGroup) { group, open ->
        val currentDec = decisions[group.key] ?: group.recommendedDecision
        val groupRows = candidatesForGroup(group)
        val rowOverrideCount = groupRows.count { it.rowIndex in rowOverrides }
        FoldLedgerModalContainer(onDismissRequest = { compactEditingGroup = null }, open = open) {
            FoldLedgerModalHeader(
                title = "映射分类「${group.key.rawPrimaryCategory}」",
                subtitle = "共 ${groupRows.size} 笔 · 选择目标分类",
                onClose = { compactEditingGroup = null }
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
            ) {
                CategoryMappingTargetEditor(
                    group = group,
                    currentDecision = currentDec,
                    expenseCategories = expenseCategories,
                    incomeCategories = incomeCategories,
                    groupRowCount = groupRows.size,
                    rowOverrideCount = rowOverrideCount,
                    onOpenRowAdjust = { rowAdjustGroup = group },
                    onDecisionChange = { next -> onUpdateDecision(group.key, next) }
                )
            }
            FoldLedgerPanelActions {
                FoldLedgerPrimaryButton(text = "确定", onClick = { compactEditingGroup = null }, modifier = Modifier.weight(1f))
            }
        }
    }

    rowAdjustGroup?.let { group ->
        val groupRows = candidatesForGroup(group)
        val groupDefault = decisions[group.key] ?: group.recommendedDecision
        RowLevelCategoryOverrideDialog(
            group = group,
            rows = groupRows,
            groupDefaultDecision = groupDefault,
            rowOverrides = rowOverrides,
            expenseCategories = expenseCategories,
            incomeCategories = incomeCategories,
            onSetRowDecision = onUpdateRowDecision,
            onClearRowDecision = onClearRowDecision,
            onDismiss = { rowAdjustGroup = null }
        )
    }
}

@Composable
private fun SourceCategoryMappingRow(
    group: CategoryMappingGroup,
    decision: CategoryMappingDecision,
    selected: Boolean,
    rowOverrideCount: Int,
    expenseCategories: List<PreviewCategory>,
    incomeCategories: List<PreviewCategory>,
    onClick: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    val rawLabel = if (group.key.rawSubCategory != null) {
        "${group.key.rawPrimaryCategory} · ${group.key.rawSubCategory}"
    } else {
        group.key.rawPrimaryCategory
    }
    val typeTag = if (group.key.type == TransactionType.EXPENSE) "支出" else "收入"
    val targetLabel = describeDecision(group.key.type, decision, expenseCategories, incomeCategories)
    val isConflict = group.confidence == MappingConfidence.AMBIGUOUS_CONFLICT

    val rowSource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FoldLedgerWorkspaceTokens.ControlShape)
            .background(
                when {
                    selected -> RedesignTokens.AccentYellowSoft
                    isConflict -> FoldLedgerColors.TintAmberSoft
                    else -> FoldLedgerColors.SubtleRowSurface
                }
            )
            .then(
                when {
                    selected -> Modifier.border(FoldLedgerWorkspaceTokens.BorderHairline, RedesignTokens.AccentYellow, FoldLedgerWorkspaceTokens.ControlShape)
                    isConflict -> Modifier.border(FoldLedgerWorkspaceTokens.BorderHairline, RedesignTokens.ConflictBorderAmber, FoldLedgerWorkspaceTokens.ControlShape)
                    else -> Modifier.border(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.CardBorderLight, FoldLedgerWorkspaceTokens.ControlShape)
                }
            )
            .foldInteractionLayer(rowSource)
            .clickable(rowSource, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FoldLedgerStatusPill(
                    text = typeTag,
                    tint = if (group.key.type == TransactionType.EXPENSE) FoldLedgerTint.SLATE else FoldLedgerTint.GREEN
                )
                Text(
                    text = rawLabel,
                    style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = RedesignTokens.InkPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isConflict) {
                    FoldLedgerStatusPill(text = "需确认", tint = FoldLedgerTint.AMBER)
                }
                if (rowOverrideCount > 0) {
                    FoldLedgerStatusPill(text = "逐笔$rowOverrideCount", tint = FoldLedgerTint.AMBER)
                }
            }
            Text(
                text = "${group.rowCount} 笔 · ${MoneyFormatter.formatDisplay(group.totalAmountMinor)}",
                style = TextStyle(fontFamily = fonts.numeric, fontSize = 11.sp, color = RedesignTokens.InkMuted)
            )
        }
        Text(
            text = targetLabel,
            style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, color = RedesignTokens.InkSecondary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CategoryMappingTargetEditor(
    group: CategoryMappingGroup,
    currentDecision: CategoryMappingDecision,
    expenseCategories: List<PreviewCategory>,
    incomeCategories: List<PreviewCategory>,
    groupRowCount: Int,
    rowOverrideCount: Int,
    onOpenRowAdjust: () -> Unit,
    onDecisionChange: (CategoryMappingDecision) -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    val sameTypeCategories = if (group.key.type == TransactionType.EXPENSE) expenseCategories else incomeCategories
    val adjustSource = remember { MutableInteractionSource() }
    val iconSource = remember { MutableInteractionSource() }
    var showIconPicker by rememberSaveable(group.key) { mutableStateOf(false) }

    val pickedIconKey = when (currentDecision) {
        is CategoryMappingDecision.CreateNewPrimary -> currentDecision.iconKey
        is CategoryMappingDecision.CreateNewSub -> currentDecision.iconKey
        else -> "other"
    }

    val targetEditorScroll = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .flScrollEdgeEffect(
                scrollState = targetEditorScroll,
                sides = FLScrollEdgeSides.BottomOnly,
                fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
            )
            .verticalScroll(targetEditorScroll),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "${if (group.key.type == TransactionType.EXPENSE) "支出" else "收入"} · ${group.key.rawPrimaryCategory} (${group.rowCount} 笔)",
            style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = RedesignTokens.InkPrimary)
        )
        Text(
            text = group.suggestionReason,
            style = TextStyle(
                fontFamily = fonts.sans,
                fontSize = 11.5.sp,
                color = if (group.confidence == MappingConfidence.AMBIGUOUS_CONFLICT) Color(0xFF9A5B00) else RedesignTokens.InkMuted
            )
        )

        if (group.ambiguousCandidates.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFFFF4DC))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "同名候选快速切换（二选一或逐笔拆分）",
                    style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, color = Color(0xFF7D4B00))
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(group.ambiguousCandidates, key = { "amb_${it.primaryCategoryId}_${it.subCategoryId}" }) { cand ->
                        val candLabel = describeDecision(group.key.type, cand, expenseCategories, incomeCategories)
                        val isPicked = currentDecision == cand
                        FilterPillChip(label = candLabel, selected = isPicked) {
                            onDecisionChange(cand)
                        }
                    }
                }
            }
        }

        if (groupRowCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(RedesignTokens.SoftRecessedBg)
                    .heightIn(min = 48.dp)
                    .foldInteractionLayer(adjustSource)
                    .clickable(adjustSource, indication = null, role = Role.Button, onClick = onOpenRowAdjust)
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .testTag("open_row_mapping_adjust_btn"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (rowOverrideCount > 0) "已单独指定 $rowOverrideCount/$groupRowCount 笔目标分类" else "逐笔核对与调整（共 $groupRowCount 笔）",
                    style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = RedesignTokens.InkPrimary)
                )
                Text(
                    text = "逐笔调整 ›",
                    style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Color(0xFF9A5B00))
                )
            }
        }

        // 模式快速切换
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item(key = "mode_existing") {
                FilterPillChip(
                    label = "映射现有分类",
                    selected = currentDecision is CategoryMappingDecision.MapToExisting
                ) {
                    val first = sameTypeCategories.firstOrNull()
                    if (first != null) {
                        onDecisionChange(CategoryMappingDecision.MapToExisting(first.id, null))
                    }
                }
            }
            item(key = "mode_new_primary") {
                FilterPillChip(
                    label = "新建一级分类",
                    selected = currentDecision is CategoryMappingDecision.CreateNewPrimary
                ) {
                    onDecisionChange(
                        CategoryMappingDecision.CreateNewPrimary(
                            name = group.key.rawPrimaryCategory,
                            iconKey = pickedIconKey
                        )
                    )
                }
            }
            item(key = "mode_new_sub") {
                FilterPillChip(
                    label = "新建为二级分类",
                    selected = currentDecision is CategoryMappingDecision.CreateNewSub
                ) {
                    val first = sameTypeCategories.firstOrNull()
                    if (first != null) {
                        onDecisionChange(
                            CategoryMappingDecision.CreateNewSub(
                                parentPrimaryId = first.id,
                                parentPrimaryName = first.name,
                                name = group.key.rawSubCategory ?: group.key.rawPrimaryCategory,
                                iconKey = first.iconKeyOverride ?: "other"
                            )
                        )
                    }
                }
            }
            item(key = "mode_skip") {
                FilterPillChip(
                    label = "跳过此类",
                    selected = currentDecision is CategoryMappingDecision.SkipRow
                ) {
                    onDecisionChange(CategoryMappingDecision.SkipRow)
                }
            }
        }

        when (currentDecision) {
            is CategoryMappingDecision.MapToExisting -> {
                Text("选择目标一级分类", style = TextStyle(fontFamily = fonts.sans, fontSize = 12.sp, color = RedesignTokens.InkSecondary))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(sameTypeCategories, key = { "map_p_${it.id}" }) { cat ->
                        FilterPillChip(
                            label = cat.name,
                            selected = cat.id == currentDecision.primaryCategoryId
                        ) {
                            onDecisionChange(CategoryMappingDecision.MapToExisting(cat.id, null))
                        }
                    }
                }
                val selectedParent = sameTypeCategories.firstOrNull { it.id == currentDecision.primaryCategoryId }
                if (selectedParent != null && selectedParent.subCategories.isNotEmpty()) {
                    Text("二级分类（可选）", style = TextStyle(fontFamily = fonts.sans, fontSize = 12.sp, color = RedesignTokens.InkSecondary))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item(key = "map_sub_none") {
                            FilterPillChip(label = "不设二级", selected = currentDecision.subCategoryId == null) {
                                onDecisionChange(CategoryMappingDecision.MapToExisting(selectedParent.id, null))
                            }
                        }
                        items(selectedParent.subCategories, key = { "map_s_$it" }) { subName ->
                            val subId = selectedParent.subCategoryIds[subName] ?: return@items
                            FilterPillChip(label = subName, selected = currentDecision.subCategoryId == subId) {
                                onDecisionChange(CategoryMappingDecision.MapToExisting(selectedParent.id, subId))
                            }
                        }
                    }
                }
            }

            is CategoryMappingDecision.CreateNewPrimary -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(RedesignTokens.SoftRecessedBg)
                        .foldInteractionLayer(iconSource)
                        .clickable(iconSource, indication = null, role = Role.Button) { showIconPicker = true }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(RedesignTokens.SheetSurface)
                            .border(1.5.dp, RedesignTokens.AccentYellow, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        CategoryIconView(
                            iconKey = currentDecision.iconKey,
                            slot = CategoryIconSlot.SUB_CATEGORY,
                            categoryLabel = currentDecision.name
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "新建一级「${currentDecision.name}」",
                            style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = RedesignTokens.InkPrimary)
                        )
                        Text(
                            text = "点击更换分类图标",
                            style = TextStyle(fontFamily = fonts.sans, fontSize = 11.5.sp, color = RedesignTokens.InkMuted)
                        )
                    }
                }
            }

            is CategoryMappingDecision.CreateNewSub -> {
                Text("选择归属的一级分类", style = TextStyle(fontFamily = fonts.sans, fontSize = 12.sp, color = RedesignTokens.InkSecondary))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(sameTypeCategories, key = { "newsub_p_${it.id}" }) { cat ->
                        FilterPillChip(
                            label = cat.name,
                            selected = cat.id == currentDecision.parentPrimaryId
                        ) {
                            onDecisionChange(
                                currentDecision.copy(
                                    parentPrimaryId = cat.id,
                                    parentPrimaryName = cat.name
                                )
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(RedesignTokens.SoftRecessedBg)
                        .foldInteractionLayer(iconSource)
                        .clickable(iconSource, indication = null, role = Role.Button) { showIconPicker = true }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(RedesignTokens.SheetSurface)
                            .border(1.5.dp, RedesignTokens.AccentYellow, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        CategoryIconView(
                            iconKey = currentDecision.iconKey,
                            slot = CategoryIconSlot.SUB_CATEGORY,
                            categoryLabel = currentDecision.name
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "新建「${currentDecision.parentPrimaryName} · ${currentDecision.name}」",
                            style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = RedesignTokens.InkPrimary)
                        )
                        Text(
                            text = "点击更换分类图标",
                            style = TextStyle(fontFamily = fonts.sans, fontSize = 11.5.sp, color = RedesignTokens.InkMuted)
                        )
                    }
                }
            }

            is CategoryMappingDecision.CreateNew -> {
                Text(
                    text = "将按原始名称新建「${currentDecision.primaryName}${currentDecision.subName?.let { " · $it" }.orEmpty()}」",
                    style = TextStyle(fontFamily = fonts.sans, fontSize = 12.5.sp, color = RedesignTokens.InkSecondary)
                )
            }

            CategoryMappingDecision.SkipRow -> {
                Text(
                    text = "该分类下的 ${group.rowCount} 笔账单本次将跳过不导入。",
                    style = TextStyle(fontFamily = fonts.sans, fontSize = 12.5.sp, color = RedesignTokens.DangerRed)
                )
            }
        }
    }

    FoldLedgerRetainedOverlay(Unit.takeIf { showIconPicker }) { _, open ->
        CategoryIconPickerOverlay(
            selectedIconKey = pickedIconKey,
            onSelectIconKey = { picked ->
                when (currentDecision) {
                    is CategoryMappingDecision.CreateNewPrimary ->
                        onDecisionChange(currentDecision.copy(iconKey = picked))
                    is CategoryMappingDecision.CreateNewSub ->
                        onDecisionChange(currentDecision.copy(iconKey = picked))
                    else -> Unit
                }
                showIconPicker = false
            },
            onDismiss = { showIconPicker = false },
            open = open
        )
    }
}

@Composable
internal fun DuplicatesAndIssuesStep(
    analysis: ImportAnalysisResult,
    duplicateActions: Map<Int, DuplicateAction>,
    onSetDuplicateAction: (Int, DuplicateAction) -> Unit,
    onSetAllSuspectedAction: (DuplicateAction) -> Unit,
    onSetAllExactAction: (DuplicateAction) -> Unit = {},
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    val dupRows = analysis.candidates.filter { it.duplicateStatus != DuplicateStatus.NONE }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val dupListState = rememberLazyListState()
        LazyColumn(
            state = dupListState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .foldLedgerCard()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "dup_hdr") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "重复检测（确定 ${analysis.exactDuplicateCount} · 疑似 ${analysis.suspectedDuplicateCount}）",
                        style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = RedesignTokens.InkPrimary)
                    )
                    if (analysis.exactDuplicateCount > 0 || analysis.suspectedDuplicateCount > 0) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (analysis.suspectedDuplicateCount > 0) {
                                item(key = "keep_suspected") {
                                    FilterPillChip(label = "全留疑似", selected = false) {
                                        onSetAllSuspectedAction(DuplicateAction.KEEP)
                                    }
                                }
                                item(key = "skip_suspected") {
                                    FilterPillChip(label = "全跳疑似", selected = false) {
                                        onSetAllSuspectedAction(DuplicateAction.SKIP)
                                    }
                                }
                            }
                            if (analysis.exactDuplicateCount > 0) {
                                item(key = "skip_exact") {
                                    FilterPillChip(label = "全跳确定", selected = false) {
                                        onSetAllExactAction(DuplicateAction.SKIP)
                                    }
                                }
                                item(key = "keep_exact") {
                                    FilterPillChip(label = "全留确定", selected = false) {
                                        onSetAllExactAction(DuplicateAction.KEEP)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (dupRows.isEmpty()) {
                item(key = "no_dup") {
                    Text("无重复账单", style = TextStyle(fontFamily = fonts.sans, fontSize = 12.5.sp, color = RedesignTokens.InkMuted))
                }
            } else {
                items(dupRows, key = { "dup_${it.rowIndex}" }) { cand ->
                    val action = duplicateActions[cand.rowIndex] ?: cand.defaultAction
                    val isKeep = action == DuplicateAction.KEEP
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(RedesignTokens.SoftRecessedBg)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "第${cand.rowIndex}行 · ${cand.rawPrimaryCategory} · ${MoneyFormatter.formatDisplay(cand.amountMinor)}",
                                style = TextStyle(fontFamily = fonts.numeric, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = RedesignTokens.InkPrimary)
                            )
                            Text(
                                text = cand.duplicateReason ?: "疑似重复",
                                style = TextStyle(fontFamily = fonts.sans, fontSize = 11.sp, color = RedesignTokens.InkMuted)
                            )
                        }
                        FilterPillChip(
                            label = if (isKeep) "保留导入" else "跳过",
                            selected = isKeep
                        ) {
                            onSetDuplicateAction(cand.rowIndex, if (isKeep) DuplicateAction.SKIP else DuplicateAction.KEEP)
                        }
                    }
                }
            }

            item(key = "issue_hdr") {
                Text(
                    text = "异常记录（${analysis.issues.size} 笔）",
                    style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = RedesignTokens.InkPrimary),
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            if (analysis.issues.isEmpty()) {
                item(key = "no_issues") {
                    Text("无异常行", style = TextStyle(fontFamily = fonts.sans, fontSize = 12.5.sp, color = RedesignTokens.InkMuted))
                }
            } else {
                items(analysis.issues, key = { "iss_${it.rowIndex}_${it.issueType}" }) { iss ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFFFF5F3))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "第${iss.rowIndex}行 · ${iss.reason}",
                            style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = RedesignTokens.DangerRed)
                        )
                        Text(
                            text = "${iss.rawSummary} · ${iss.suggestedHandling}",
                            style = TextStyle(fontFamily = fonts.sans, fontSize = 11.sp, color = RedesignTokens.InkSecondary)
                        )
                    }
                }
            }
        }

        WizardStepBottomButtons(
            leftLabel = "上一步",
            rightLabel = "下一步：导入预览",
            onLeftClick = onPrev,
            onRightClick = onNext
        )
    }
}

private fun describeDecision(
    type: TransactionType,
    decision: CategoryMappingDecision,
    expenseCategories: List<PreviewCategory>,
    incomeCategories: List<PreviewCategory>
): String {
    val tree = if (type == TransactionType.EXPENSE) expenseCategories else incomeCategories
    return when (decision) {
        is CategoryMappingDecision.MapToExisting -> {
            val p = tree.firstOrNull { it.id == decision.primaryCategoryId }
            val s = decision.subCategoryId?.let { sid ->
                p?.subCategoryIds?.entries?.firstOrNull { it.value == sid }?.key
            }
            if (p != null && s != null) "→ ${p.name}·$s" else if (p != null) "→ ${p.name}" else "→ 已有分类"
        }
        is CategoryMappingDecision.CreateNewPrimary -> "+ 新建「${decision.name}」"
        is CategoryMappingDecision.CreateNewSub -> "+ ${decision.parentPrimaryName}·${decision.name}"
        is CategoryMappingDecision.CreateNew -> "+ ${decision.primaryName}${decision.subName?.let { "·$it" }.orEmpty()}"
        CategoryMappingDecision.SkipRow -> "跳过"
    }
}

@Composable
private fun RowLevelCategoryOverrideDialog(
    group: CategoryMappingGroup,
    rows: List<ParsedRecordCandidate>,
    groupDefaultDecision: CategoryMappingDecision,
    rowOverrides: Map<Int, CategoryMappingDecision>,
    expenseCategories: List<PreviewCategory>,
    incomeCategories: List<PreviewCategory>,
    onSetRowDecision: (Int, CategoryMappingDecision) -> Unit,
    onClearRowDecision: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    val timeFmt = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault()) }
    val sameTypeCategories = if (group.key.type == TransactionType.EXPENSE) expenseCategories else incomeCategories
    val rowSaver = remember(rows) {
        Saver<ParsedRecordCandidate?, Int>(
            save = { it?.rowIndex },
            restore = { index -> rows.firstOrNull { it.rowIndex == index } }
        )
    }
    var editingRow by rememberSaveable(group.key, stateSaver = rowSaver) { mutableStateOf<ParsedRecordCandidate?>(null) }

    FoldLedgerModalContainer(
        onDismissRequest = onDismiss,
        size = OverlaySize.WORKSPACE,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)
    ) {
        FoldLedgerModalHeader(
            title = "逐笔调整「${group.key.rawPrimaryCategory}」（${rows.size} 笔）",
            subtitle = "默认目标：${describeDecision(group.key.type, groupDefaultDecision, expenseCategories, incomeCategories)}",
            onClose = onDismiss
        )
        Spacer(modifier = Modifier.height(10.dp))

        val rowAdjustState = rememberLazyListState()
        LazyColumn(
            state = rowAdjustState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .heightIn(max = 420.dp)
                .flScrollEdgeEffect(
                    listState = rowAdjustState,
                    sides = FLScrollEdgeSides.BottomOnly,
                    fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                    blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(rows, key = { "row_adj_${it.rowIndex}" }) { cand ->
                val overrideDec = rowOverrides[cand.rowIndex]
                val activeDec = overrideDec ?: groupDefaultDecision
                val targetText = describeDecision(cand.type, activeDec, expenseCategories, incomeCategories)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (overrideDec != null) RedesignTokens.AccentYellowSoft else RedesignTokens.SoftRecessedBg)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "第${cand.rowIndex}行 · ${timeFmt.format(Instant.ofEpochMilli(cand.occurredAtEpochMs))} · ${MoneyFormatter.formatDisplay(cand.amountMinor)}",
                            style = TextStyle(fontFamily = fonts.numeric, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = RedesignTokens.InkPrimary)
                        )
                        Text(
                            text = targetText,
                            style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, color = Color(0xFF9A5B00))
                        )
                    }
                    if (cand.note.isNotBlank()) {
                        Text(
                            text = cand.note,
                            style = TextStyle(fontFamily = fonts.sans, fontSize = 11.5.sp, color = RedesignTokens.InkSecondary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(group.ambiguousCandidates, key = { "rc_${cand.rowIndex}_${it.primaryCategoryId}_${it.subCategoryId}" }) { c ->
                            val cLabel = describeDecision(cand.type, c, expenseCategories, incomeCategories).removePrefix("→ ")
                            FilterPillChip(label = cLabel, selected = activeDec == c) {
                                onSetRowDecision(cand.rowIndex, c)
                            }
                        }
                        item(key = "row_pick_${cand.rowIndex}") {
                            FilterPillChip(label = "其他分类...", selected = false) {
                                editingRow = cand
                            }
                        }
                        if (overrideDec != null) {
                            item(key = "row_reset_${cand.rowIndex}") {
                                FilterPillChip(label = "恢复默认", selected = false) {
                                    onClearRowDecision(cand.rowIndex)
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        FoldLedgerPanelActions {
            FoldLedgerPrimaryButton(text = "完成", onClick = onDismiss)
        }
    }

    editingRow?.let { cand ->
        val currentDec = rowOverrides[cand.rowIndex] ?: groupDefaultDecision
        FoldLedgerModalContainer(onDismissRequest = { editingRow = null }) {
            FoldLedgerModalHeader(
                title = "第${cand.rowIndex}行指定分类",
                subtitle = "点击目标一级或二级分类立即应用",
                onClose = { editingRow = null }
            )
            Spacer(modifier = Modifier.height(12.dp))
            val rowCatScroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 380.dp)
                    .flScrollEdgeEffect(
                        scrollState = rowCatScroll,
                        sides = FLScrollEdgeSides.BottomOnly,
                        fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                        blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                    )
                    .verticalScroll(rowCatScroll),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                sameTypeCategories.forEach { cat ->
                    val isPrimarySelected = currentDec is CategoryMappingDecision.MapToExisting &&
                        currentDec.primaryCategoryId == cat.id && currentDec.subCategoryId == null
                    FilterPillChip(label = "一级：${cat.name}", selected = isPrimarySelected) {
                        onSetRowDecision(cand.rowIndex, CategoryMappingDecision.MapToExisting(cat.id, null))
                        editingRow = null
                    }
                    if (cat.subCategories.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(cat.subCategories, key = { "sub_${cat.id}_$it" }) { subName ->
                                val subId = cat.subCategoryIds[subName] ?: return@items
                                val isSubSel = currentDec is CategoryMappingDecision.MapToExisting &&
                                    currentDec.primaryCategoryId == cat.id && currentDec.subCategoryId == subId
                                FilterPillChip(label = "${cat.name}·$subName", selected = isSubSel) {
                                    onSetRowDecision(cand.rowIndex, CategoryMappingDecision.MapToExisting(cat.id, subId))
                                    editingRow = null
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            FoldLedgerSecondaryButton(
                text = "关闭",
                onClick = { editingRow = null },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
