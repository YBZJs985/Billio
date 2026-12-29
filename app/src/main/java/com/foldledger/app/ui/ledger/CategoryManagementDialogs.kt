package com.foldledger.app.ui.ledger
import com.foldledger.app.ui.components.foldConcentricSelection

import com.foldledger.app.ui.components.previewPress
import com.foldledger.app.ui.components.liquidPreview
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.CategoryDeleteImpact
import com.foldledger.app.core.designsystem.CategoryIconCatalog
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.designsystem.IconGroupMeta
import com.foldledger.app.ui.components.BillioActionRow
import com.foldledger.app.ui.components.BillioFormFieldRow
import com.foldledger.app.ui.components.BillioOptionRow
import com.foldledger.app.ui.components.FoldLedgerConfirmDialog
import com.foldledger.app.ui.components.FoldLedgerDangerDialog
import com.foldledger.app.ui.components.FoldLedgerEmptyGraphic
import com.foldledger.app.ui.components.FoldLedgerFormSheetOrDialog
import com.foldledger.app.ui.components.FoldLedgerInputField
import com.foldledger.app.ui.components.FoldLedgerMetricTile
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.OverlayPlacement
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.selectionMark
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens

@Composable
internal fun SubCategoryQuickActionSheet(
    parentName: String,
    subName: String,
    subIconKey: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    FoldLedgerModalContainer(
        onDismissRequest = onDismiss,
        size = OverlaySize.CONFIRMATION,
        placement = OverlayPlacement.CENTER
    ) {
        FoldLedgerModalHeader(title = "分类", onClose = onDismiss)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(FoldLedgerWorkspaceTokens.InsetShape)
                    .background(FoldLedgerColors.WarmSoftSurface),
                contentAlignment = Alignment.Center
            ) {
                CategoryIconView(
                    iconKey = subIconKey,
                    slot = CategoryIconSlot.PRIMARY_GRID,
                    categoryLabel = subName,
                    iconSizeOverride = 40.dp
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = subName,
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = FoldLedgerColors.WarmInk
                    )
                )
                Text(
                    text = "$parentName / 二级分类",
                    fontSize = 12.sp,
                    color = FoldLedgerColors.WarmMutedInk
                )
            }
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            BillioActionRow(
                title = "编辑分类",
                leading = {
                    Icon(
                        imageVector = previewIcon(PreviewIconKey.EDIT),
                        contentDescription = null,
                        tint = FoldLedgerColors.WarmSecondaryInk,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = onEdit
            )
            BillioActionRow(
                title = "删除与迁移",
                leading = {
                    Icon(
                        imageVector = previewIcon(PreviewIconKey.TRASH),
                        contentDescription = null,
                        tint = FoldLedgerColors.WarmDangerInk,
                        modifier = Modifier.size(18.dp)
                    )
                },
                danger = true,
                onClick = onDelete
            )
        }
    }
}

@Composable
internal fun PersonalTemplateConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    FoldLedgerConfirmDialog(
        title = "导入个人分类模板",
        message = "补齐预设分类与 3D 图标，现有分类、自选图标与账单均不受影响。",
        confirmText = "确认导入",
        cancelText = "取消",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        previewContent = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FoldLedgerMetricTile(
                    label = "支出分类",
                    value = "14 大类 · 71 子类",
                    dotColor = FoldLedgerColors.TintAmberInk,
                    modifier = Modifier.weight(1f)
                )
                FoldLedgerMetricTile(
                    label = "收入分类",
                    value = "10 大类 · 4 子类",
                    dotColor = FoldLedgerColors.IncomeGreen,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    )
}

@Composable
internal fun CategoryEditorDialog(
    title: String,
    initialName: String,
    initialIconKey: String,
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var name by rememberSaveable(initialName) { mutableStateOf(initialName) }
    var iconKey by rememberSaveable(initialIconKey) { mutableStateOf(initialIconKey) }
    var userManuallyPickedIcon by rememberSaveable(initialName, initialIconKey) {
        mutableStateOf(initialName.isNotBlank())
    }
    var showIconPicker by rememberSaveable { mutableStateOf(false) }
    val recommendedIcons = remember(context, name) {
        CategoryIconCatalog.recommendForName(context, name, limit = 8)
    }

    LaunchedEffect(recommendedIcons, userManuallyPickedIcon) {
        if (!userManuallyPickedIcon && recommendedIcons.isNotEmpty()) {
            iconKey = recommendedIcons.first().iconKey
        }
    }

    FoldLedgerFormSheetOrDialog(
        title = title,
        confirmText = "保存",
        cancelText = "取消",
        confirmEnabled = name.trim().isNotEmpty(),
        onConfirm = {
            val trimmed = name.trim()
            if (trimmed.isNotEmpty()) {
                onConfirm(trimmed, iconKey)
            }
        },
        onDismiss = onDismiss
    ) {
        BillioActionRow(
            title = "更换图标",
            onClick = { showIconPicker = true },
            modifier = Modifier.testTag("category_editor_pick_icon"),
            showTopDivider = false,
            leading = {
                CategoryIconView(
                    iconKey = iconKey,
                    slot = CategoryIconSlot.PRIMARY_GRID,
                    categoryLabel = name.ifBlank { "分类图标" },
                    iconSizeOverride = 38.dp
                )
            }
        )

        BillioFormFieldRow(
            label = "分类名称",
            value = name,
            onValueChange = { name = it.take(12) },
            placeholder = "请输入分类名称（最多 12 字）",
            showBottomDivider = recommendedIcons.isNotEmpty()
        )

        if (recommendedIcons.isNotEmpty()) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .testTag("category_editor_recommended_icons"),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(recommendedIcons, key = { it.iconKey }) { entry ->
                    val selected = entry.iconKey.equals(iconKey, ignoreCase = true)
                    val recSource = remember(entry.iconKey) { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .previewPress(recSource)
                            .foldConcentricSelection(
                                selected = selected,
                                shape = FoldLedgerWorkspaceTokens.ControlShape,
                                idle = Color.Transparent,
                                compact = true
                            )
                            .foldInteractionLayer(recSource)
                            .selectable(selected, recSource, indication = null, role = Role.RadioButton) {
                                userManuallyPickedIcon = true
                                CategoryIconCatalog.recordSelection(context, entry.iconKey)
                                iconKey = entry.iconKey
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        CategoryIconView(
                            iconKey = entry.iconKey,
                            slot = CategoryIconSlot.PRIMARY_GRID,
                            categoryLabel = entry.nameZh,
                            iconSizeOverride = 30.dp
                        )
                    }
                }
            }
        }
        FoldLedgerRetainedOverlay(Unit.takeIf { showIconPicker }) { _, open ->
            CategoryIconPickerOverlay(
                selectedIconKey = iconKey,
                categoryNameHint = name,
                onSelectIconKey = { picked ->
                    userManuallyPickedIcon = true
                    iconKey = picked
                    showIconPicker = false
                },
                onDismiss = { showIconPicker = false },
                open = open
            )
        }
    }
}

@Composable
internal fun CategoryIconPickerOverlay(
    selectedIconKey: String,
    onSelectIconKey: (String) -> Unit,
    onDismiss: () -> Unit,
    open: Boolean = true,
    categoryNameHint: String = "",
    includeItems: Boolean = false
) {
    val context = LocalContext.current
    val fonts = LocalPreviewFontSet.current
    val groups = remember(context, includeItems) {
        val objects = if (includeItems) CategoryIconCatalog.itemIcons(context).groups else emptyList()
        listOf(
            IconGroupMeta(CategoryIconCatalog.GROUP_ALL, "全部"),
            IconGroupMeta(CategoryIconCatalog.GROUP_RECENT, "最近使用"),
            IconGroupMeta(CategoryIconCatalog.GROUP_DEFAULTS, "常用默认")
        ) + objects + CategoryIconCatalog.groups(context)
    }
    var selectedGroup by rememberSaveable { mutableStateOf(CategoryIconCatalog.GROUP_ALL) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val filteredIcons = remember(context, searchQuery, selectedGroup, categoryNameHint, includeItems) {
        val base = CategoryIconCatalog.search(context, searchQuery, selectedGroup, includeItems)
        if (searchQuery.isBlank() && selectedGroup == CategoryIconCatalog.GROUP_ALL && categoryNameHint.isNotBlank()) {
            val recommended = CategoryIconCatalog.recommendForName(context, categoryNameHint, limit = 12)
            if (recommended.isEmpty()) base
            else {
                val recKeys = recommended.map { it.iconKey.lowercase() }.toHashSet()
                recommended + base.filterNot { it.iconKey.lowercase() in recKeys }
            }
        } else {
            base
        }
    }

    FoldLedgerModalContainer(
        onDismissRequest = onDismiss,
        size = OverlaySize.WORKSPACE,
        modifier = Modifier.testTag("category_icon_picker_overlay"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        open = open
    ) {
        FoldLedgerModalHeader(
            title = "选择图标",
            onClose = onDismiss
        )
        FoldLedgerInputField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = "搜索图标",
            modifier = Modifier.testTag("icon_picker_search_input"),
            leadingContent = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = RedesignTokens.InkMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(groups, key = { it.id }) { group ->
                val selected = group.id == selectedGroup
                val groupSource = remember(group.id) { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .previewPress(groupSource)
                        .foldConcentricSelection(
                            selected = selected,
                            shape = FoldLedgerWorkspaceTokens.ControlShape,
                            idle = Color.Transparent,
                            compact = true
                        )
                        .foldInteractionLayer(groupSource)
                        .selectable(selected, groupSource, indication = null, role = Role.Tab) { selectedGroup = group.id }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = group.nameZh,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 12.sp,
                            color = if (selected) RedesignTokens.InkPrimary else RedesignTokens.InkSecondary
                        ),
                        maxLines = 1
                    )
                }
            }
        }
        val gridState = rememberLazyGridState()
        LaunchedEffect(searchQuery, selectedGroup) { gridState.scrollToItem(0) }
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = 54.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("icon_picker_grid"),
            contentPadding = PaddingValues(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (filteredIcons.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    FoldLedgerEmptyGraphic(
                        iconKey = PreviewIconKey.SEARCH,
                        title = "未找到匹配图标",
                        tint = FoldLedgerTint.SLATE,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                }
            } else {
                items(filteredIcons, key = { it.iconKey }) { entry ->
                    val isSelected = entry.iconKey.equals(selectedIconKey, ignoreCase = true)
                    val iconCellSource = remember(entry.iconKey) { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .previewPress(iconCellSource, open)
                            .foldConcentricSelection(
                                selected = isSelected,
                                shape = FoldLedgerWorkspaceTokens.ControlShape,
                                idle = Color.Transparent,
                                compact = true
                            )
                            .foldInteractionLayer(iconCellSource, enabled = open)
                            .selectable(isSelected, iconCellSource, indication = null, enabled = open, role = Role.RadioButton) {
                                CategoryIconCatalog.recordSelection(context, entry.iconKey)
                                onSelectIconKey(entry.iconKey)
                            }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier.size(46.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CategoryIconView(
                                iconKey = entry.iconKey,
                                slot = CategoryIconSlot.PRIMARY_GRID,
                                categoryLabel = entry.nameZh
                            )
                        }
                        Text(
                            text = entry.nameZh,
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = 11.sp,
                                color = RedesignTokens.InkPrimary
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DeletePrimaryMigrationDialog(
    target: PreviewCategory,
    candidates: List<PreviewCategory>,
    onQueryImpact: suspend (Long) -> CategoryDeleteImpact,
    onConfirmDelete: (Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    var impact by remember(target.id) { mutableStateOf<CategoryDeleteImpact?>(null) }
    var selectedTargetId by remember(target.id) { mutableStateOf<Long?>(null) }

    LaunchedEffect(target.id) {
        impact = onQueryImpact(target.id)
    }

    val currentImpact = impact
    val needsMigration = currentImpact == null || currentImpact.totalTxCount > 0 || currentImpact.subCategoryCount > 0
    val summary = if (currentImpact == null) {
        "正在统计受影响的账单与二级分类..."
    } else {
        "含 ${currentImpact.activeTxCount} 笔有效账单、${currentImpact.subCategoryCount} 个二级分类，删除不可撤销。"
    }
    val canConfirm = currentImpact != null && (!needsMigration || selectedTargetId != null)

    FoldLedgerDangerDialog(
        title = "删除「${target.name}」",
        message = summary,
        confirmText = "确认删除",
        cancelText = "取消",
        confirmEnabled = canConfirm,
        onConfirm = {
            if (canConfirm) {
                onConfirmDelete(if (needsMigration) selectedTargetId else null)
            }
        },
        onDismiss = onDismiss
    ) {
        if (needsMigration && candidates.isNotEmpty()) {
            Text(
                text = if ((currentImpact?.subCategoryCount ?: 0) > 0) {
                    "请明确选择迁移目标一级分类（下属二级分类及历史账单将一并迁入）："
                } else {
                    "请选择历史账单迁移目标分类："
                },
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.5.sp,
                    color = RedesignTokens.InkPrimary
                )
            )
            candidates.forEach { candidate ->
                val picked = selectedTargetId == candidate.id
                val iconKey = candidate.iconKeyOverride ?: candidate.icon.name.lowercase()
                MigrationTargetOptionRow(
                    title = candidate.name,
                    subtitle = "${candidate.subCategories.size} 个二级分类",
                    picked = picked,
                    leadingContent = {
                        CategoryIconView(
                            iconKey = iconKey,
                            slot = CategoryIconSlot.SUB_CATEGORY,
                            categoryLabel = candidate.name
                        )
                    },
                    modifier = Modifier.testTag("migration_target_${candidate.id}"),
                    onClick = { selectedTargetId = candidate.id }
                )
            }
        }
    }
}

@Composable
internal fun DeleteSubMigrationDialog(
    parent: PreviewCategory,
    subId: Long,
    subName: String,
    otherSubs: List<Pair<Long, String>>,
    onQueryImpact: suspend (Long) -> CategoryDeleteImpact,
    onConfirmDelete: (Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    var impact by remember(subId) { mutableStateOf<CategoryDeleteImpact?>(null) }
    var targetSubId by remember(subId) { mutableStateOf<Long?>(null) }

    LaunchedEffect(subId) {
        impact = onQueryImpact(subId)
    }

    val countText = impact?.let { "关联 ${it.activeTxCount} 笔有效账单，删除不可撤销。" } ?: "正在检查关联账单..."

    FoldLedgerDangerDialog(
        title = "删除「$subName」",
        message = countText,
        confirmText = "确认删除",
        cancelText = "取消",
        confirmEnabled = impact != null,
        onConfirm = { onConfirmDelete(targetSubId) },
        onDismiss = onDismiss
    ) {
        Text(
            text = "历史账单归属处理：",
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = FontWeight.Medium,
                fontSize = 12.5.sp,
                color = RedesignTokens.InkPrimary
            )
        )
        MigrationTargetOptionRow(
            title = "直接归属一级「${parent.name}」",
            subtitle = "保留在所属一级分类下",
            picked = targetSubId == null,
            leadingContent = null,
            onClick = { targetSubId = null }
        )
        otherSubs.forEach { (candidateId, candidateName) ->
            MigrationTargetOptionRow(
                title = "迁移至「$candidateName」",
                subtitle = "合并到同级二级分类",
                picked = targetSubId == candidateId,
                leadingContent = null,
                onClick = { targetSubId = candidateId }
            )
        }
    }
}

@Composable
private fun MigrationTargetOptionRow(
    title: String,
    subtitle: String,
    picked: Boolean,
    leadingContent: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    BillioOptionRow(
        title = title,
        subtitle = subtitle,
        selected = picked,
        leading = leadingContent,
        onClick = onClick,
        modifier = modifier
    )
}
