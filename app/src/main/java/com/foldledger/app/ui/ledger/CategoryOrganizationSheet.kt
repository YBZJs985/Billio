package com.foldledger.app.ui.ledger

import com.foldledger.app.ui.components.neutralControl
import com.foldledger.app.ui.components.liquidPreview
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldTactilePress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.foldledger.app.ui.components.foldLedgerActionSurface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.CategoryOperationPreview
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.FoldLedgerBottomSheet
import com.foldledger.app.ui.components.FoldLedgerEmptyGraphic
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.FoldLedgerSegmentedPill
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun CategoryOrganizationSheet(
    allCategories: List<CategoryEntity>,
    onLoadTxCounts: suspend () -> Map<Long, Int>,
    onPreviewHideCategory: suspend (Long) -> CategoryOperationPreview,
    onSetCategoryArchived: suspend (Long, Boolean) -> Result<Unit>,
    onPreviewMoveSubCategory: suspend (Long, Long) -> CategoryOperationPreview,
    onMoveSubCategoryToPrimary: suspend (Long, Long) -> Result<Unit>,
    onPreviewMergeCategories: suspend (Long, Long) -> CategoryOperationPreview,
    onMergeCategoriesSafely: suspend (Long, Long) -> Result<Unit>,
    onNotify: (String) -> Unit,
    onDismiss: () -> Unit,
    open: Boolean = true
) {
    val scope = rememberCoroutineScope()
    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var activeType by rememberSaveable { mutableStateOf(TransactionType.EXPENSE) }
    var txCounts by remember { mutableStateOf<Map<Long, Int>>(emptyMap()) }
    var actionDialog by remember { mutableStateOf<CategoryOrgActionDialog?>(null) }
    var isPreviewLoading by remember { mutableStateOf(false) }

    val refreshTxCounts: suspend () -> Unit = {
        runCatching { onLoadTxCounts() }.onSuccess { txCounts = it }
    }

    fun launchPreview(block: suspend () -> CategoryOrgActionDialog) {
        if (isPreviewLoading) return
        isPreviewLoading = true
        scope.launch {
            try {
                actionDialog = block()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                onNotify(t.message ?: "加载预览失败")
            } finally {
                isPreviewLoading = false
            }
        }
    }

    LaunchedEffect(allCategories) {
        refreshTxCounts()
    }

    val allById = remember(allCategories) { allCategories.associateBy { it.id } }
    val activeCategories = remember(allCategories) {
        allCategories.filter { cat ->
            !cat.isArchived && (cat.parentId == null || allById[cat.parentId]?.isArchived != true)
        }
    }
    val archivedCategories = remember(allCategories, allById) {
        allCategories.filter { cat ->
            cat.isArchived || (cat.parentId != null && allById[cat.parentId]?.isArchived == true)
        }
    }

    FoldLedgerBottomSheet(
        title = "分类整理",
        onDismiss = onDismiss,
        size = OverlaySize.WORKSPACE,
        scrollBody = false,
        open = open
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("category_organization_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FoldLedgerSegmentedPill(
                liquid = true,
                options = listOf("分类整理", "已隐藏 (${archivedCategories.size})"),
                selectedIndex = activeTab.coerceIn(0, 1),
                onSelect = { activeTab = it },
                modifier = Modifier.fillMaxWidth(),
                height = 34.dp
            )

            FoldLedgerSegmentedPill(
                liquid = true,
                options = listOf("支出", "收入"),
                selectedIndex = if (activeType == TransactionType.EXPENSE) 0 else 1,
                onSelect = { idx ->
                    activeType = if (idx == 0) TransactionType.EXPENSE else TransactionType.INCOME
                },
                modifier = Modifier.fillMaxWidth(),
                height = 32.dp
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 14.dp)
            ) {
                when (activeTab) {
                    0 -> {
                        val primaries = activeCategories.filter { it.type == activeType && it.parentId == null }
                        val subsByParent = activeCategories.filter { it.type == activeType && it.parentId != null }
                            .groupBy { it.parentId!! }
                        primaries.forEach { primary ->
                            item(key = "org_p_${primary.id}") {
                                OrgCategoryRow(
                                    category = primary,
                                    parentName = null,
                                    txCount = txCounts[primary.id] ?: 0,
                                    isPrimary = true,
                                    onHideOrRestore = {
                                        launchPreview {
                                            val preview = onPreviewHideCategory(primary.id)
                                            CategoryOrgActionDialog.ConfirmHideOrRestore(primary, true, preview)
                                        }
                                    },
                                    onMoveParent = null,
                                    onMerge = {
                                        if (!isPreviewLoading) {
                                            actionDialog = CategoryOrgActionDialog.PickMergeTarget(primary, null)
                                        }
                                    }
                                )
                            }
                            items(subsByParent[primary.id].orEmpty(), key = { "org_s_${it.id}" }) { sub ->
                                OrgCategoryRow(
                                    category = sub,
                                    parentName = primary.name,
                                    txCount = txCounts[sub.id] ?: 0,
                                    isPrimary = false,
                                    onHideOrRestore = {
                                        launchPreview {
                                            val preview = onPreviewHideCategory(sub.id)
                                            CategoryOrgActionDialog.ConfirmHideOrRestore(sub, true, preview)
                                        }
                                    },
                                    onMoveParent = {
                                        if (!isPreviewLoading) {
                                            actionDialog = CategoryOrgActionDialog.PickMoveTarget(sub, primary.name)
                                        }
                                    },
                                    onMerge = {
                                        if (!isPreviewLoading) {
                                            actionDialog = CategoryOrgActionDialog.PickMergeTarget(sub, primary.name)
                                        }
                                    }
                                )
                            }
                        }
                    }

                    else -> {
                        val archived = archivedCategories.filter { it.type == activeType }
                        if (archived.isEmpty()) {
                            item {
                                FoldLedgerEmptyGraphic(
                                    iconKey = PreviewIconKey.PRICE_TAG,
                                    title = "暂无已隐藏分类",
                                    tint = FoldLedgerTint.SLATE,
                                    modifier = Modifier.padding(vertical = 24.dp)
                                )
                            }
                        } else {
                            items(archived, key = { "arch_${it.id}" }) { cat ->
                                val parentName = cat.parentId?.let { allById[it]?.name }
                                val parentHiddenOnly = !cat.isArchived && (cat.parentId != null && allById[cat.parentId]?.isArchived == true)
                                OrgCategoryRow(
                                    category = cat,
                                    parentName = parentName,
                                    txCount = txCounts[cat.id] ?: 0,
                                    isPrimary = cat.parentId == null,
                                    isArchivedRow = true,
                                    restoreButtonLabel = if (parentHiddenOnly) "随父隐藏" else "恢复",
                                    onHideOrRestore = if (parentHiddenOnly) {
                                        { onNotify("请先恢复所属一级分类「${parentName ?: ""}」") }
                                    } else {
                                        {
                                            launchPreview {
                                                val preview = onPreviewHideCategory(cat.id)
                                                CategoryOrgActionDialog.ConfirmHideOrRestore(cat, false, preview)
                                            }
                                        }
                                    },
                                    onMoveParent = null,
                                    onMerge = null
                                )
                            }
                        }
                    }
                }
            }
        }
        CategoryOrganizationActionDialogs(
            dialogState = actionDialog,
            activeCategories = activeCategories,
            txCounts = txCounts,
            onDismiss = { actionDialog = null },
            onRequestConfirmMove = { sub, targetPrimary ->
                launchPreview {
                    val preview = onPreviewMoveSubCategory(sub.id, targetPrimary.id)
                    CategoryOrgActionDialog.ConfirmMoveSub(sub, targetPrimary, preview)
                }
            },
            onRequestConfirmMerge = { source, target ->
                launchPreview {
                    val preview = onPreviewMergeCategories(source.id, target.id)
                    CategoryOrgActionDialog.ConfirmMerge(source, target, preview)
                }
            },
            onExecuteArchive = { catId, archived ->
                scope.launch {
                    onSetCategoryArchived(catId, archived)
                        .onSuccess {
                            refreshTxCounts()
                            onNotify(if (archived) "已隐藏分类，历史账单正常保留" else "已恢复分类显示")
                        }
                        .onFailure { err -> onNotify(err.message ?: "操作失败") }
                }
            },
            onExecuteMoveSub = { subId, targetPrimaryId ->
                scope.launch {
                    onMoveSubCategoryToPrimary(subId, targetPrimaryId)
                        .onSuccess {
                            refreshTxCounts()
                            onNotify("已迁移二级分类")
                        }
                        .onFailure { err -> onNotify(err.message ?: "迁移失败") }
                }
            },
            onExecuteMerge = { sourceId, targetId ->
                scope.launch {
                    onMergeCategoriesSafely(sourceId, targetId)
                        .onSuccess {
                            refreshTxCounts()
                            onNotify("已合并分类")
                        }
                        .onFailure { err -> onNotify(err.message ?: "合并失败") }
                }
            }
        )
    }
}

@Composable
private fun OrgCategoryRow(
    category: CategoryEntity,
    parentName: String?,
    txCount: Int,
    isPrimary: Boolean,
    isArchivedRow: Boolean = false,
    restoreButtonLabel: String = "恢复",
    onHideOrRestore: () -> Unit,
    onMoveParent: (() -> Unit)?,
    onMerge: (() -> Unit)?
) {
    val rowShape = FoldLedgerWorkspaceTokens.ControlShape
    val bgColor = if (isPrimary) FoldLedgerColors.SheetSurface else FoldLedgerColors.SubtleRowSurface
    val borderColor = if (isPrimary) FoldLedgerColors.CardBorderLight else FoldLedgerColors.SubtleDivider
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (isPrimary) 0.dp else 14.dp)
            .clip(rowShape)
            .then(if (liquidPreview) Modifier else Modifier.background(bgColor)
                .border(BorderStroke(FoldLedgerWorkspaceTokens.BorderHairline, borderColor), rowShape))
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CategoryIconView(
            iconKey = category.iconKey,
            slot = CategoryIconSlot.SUB_CATEGORY,
            categoryLabel = category.name
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = if (isArchivedRow && parentName != null) "$parentName / ${category.name}" else category.name,
                fontSize = 13.5.sp,
                fontWeight = if (isPrimary) FontWeight.SemiBold else FontWeight.Medium,
                color = RedesignTokens.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            FoldLedgerStatusPill(
                text = "${txCount} 笔",
                tint = if (txCount > 0) FoldLedgerTint.AMBER else FoldLedgerTint.SLATE
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            if (onMoveParent != null) {
                OrgActionPill(text = "迁移", onClick = onMoveParent)
            }
            if (onMerge != null) {
                OrgActionPill(text = "合并", onClick = onMerge)
            }
            OrgActionPill(
                text = if (isArchivedRow) restoreButtonLabel else "隐藏",
                accent = isArchivedRow && restoreButtonLabel == "恢复",
                onClick = onHideOrRestore
            )
        }
    }
}

@Composable
private fun OrgActionPill(text: String, accent: Boolean = false, onClick: () -> Unit) {
    val shape = FoldLedgerWorkspaceTokens.PillShape
    val source = remember { MutableInteractionSource() }
    val action = if (accent) {
        Modifier
            .foldTactilePress(source)
            .foldLedgerActionSurface(onClick, shape)
    } else {
        Modifier
            .foldTactilePress(source)
            .then(if (liquidPreview) Modifier.neutralControl(shape)
                else Modifier.clip(shape).background(RedesignTokens.SheetSurface)
                    .border(BorderStroke(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.CardBorderLight), shape))
            .foldInteractionLayer(source)
            .clickable(source, indication = null, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
    }
    Box(
        modifier = action.padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (accent) RedesignTokens.OnAccentYellow else RedesignTokens.InkPrimary
        )
    }
}
