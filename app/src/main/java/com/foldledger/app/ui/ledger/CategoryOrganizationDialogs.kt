package com.foldledger.app.ui.ledger

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.CategoryOperationPreview
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.ui.components.FoldLedgerConfirmDialog
import com.foldledger.app.ui.components.FoldLedgerDangerDialog
import com.foldledger.app.ui.components.FoldLedgerDetailRow
import com.foldledger.app.ui.components.FoldLedgerSelectionOption
import com.foldledger.app.ui.components.FoldLedgerSelectionSheetOrDialog
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens

internal sealed interface CategoryOrgActionDialog {
    data class ConfirmHideOrRestore(
        val category: CategoryEntity,
        val archive: Boolean,
        val preview: CategoryOperationPreview
    ) : CategoryOrgActionDialog

    data class PickMoveTarget(
        val subCategory: CategoryEntity,
        val currentParentName: String
    ) : CategoryOrgActionDialog

    data class ConfirmMoveSub(
        val subCategory: CategoryEntity,
        val targetPrimary: CategoryEntity,
        val preview: CategoryOperationPreview
    ) : CategoryOrgActionDialog

    data class PickMergeTarget(
        val source: CategoryEntity,
        val sourceParentName: String?
    ) : CategoryOrgActionDialog

    data class ConfirmMerge(
        val source: CategoryEntity,
        val target: CategoryEntity,
        val preview: CategoryOperationPreview
    ) : CategoryOrgActionDialog
}

@Composable
internal fun CategoryOrganizationActionDialogs(
    dialogState: CategoryOrgActionDialog?,
    activeCategories: List<CategoryEntity>,
    txCounts: Map<Long, Int>,
    onDismiss: () -> Unit,
    onRequestConfirmMove: (sub: CategoryEntity, targetPrimary: CategoryEntity) -> Unit,
    onRequestConfirmMerge: (source: CategoryEntity, target: CategoryEntity) -> Unit,
    onExecuteArchive: (categoryId: Long, archived: Boolean) -> Unit,
    onExecuteMoveSub: (subId: Long, targetPrimaryId: Long) -> Unit,
    onExecuteMerge: (sourceId: Long, targetId: Long) -> Unit
) {
    val activeById = remember(activeCategories) { activeCategories.associateBy { it.id } }

    when (dialogState) {
        is CategoryOrgActionDialog.ConfirmHideOrRestore -> {
            FoldLedgerConfirmDialog(
                title = dialogState.preview.actionLabel,
                message = dialogState.preview.summaryNote,
                confirmText = if (dialogState.archive) "确认隐藏" else "确认恢复",
                onConfirm = {
                    onExecuteArchive(dialogState.category.id, dialogState.archive)
                    onDismiss()
                },
                onDismiss = onDismiss
            ) {
                PreviewStatRow("关联账单", "${dialogState.preview.affectedActiveTxCount} 笔", PreviewIconKey.WALLET)
                if (dialogState.preview.affectedSubCategoryCount > 0) {
                    PreviewStatRow("下属二级", "${dialogState.preview.affectedSubCategoryCount} 个", PreviewIconKey.PRICE_TAG)
                }
            }
        }

        is CategoryOrgActionDialog.PickMoveTarget -> {
            val candidates = activeCategories.filter {
                it.parentId == null &&
                    it.type == dialogState.subCategory.type &&
                    it.id != dialogState.subCategory.parentId
            }
            var selectedId by remember(dialogState.subCategory.id) { mutableStateOf<Long?>(null) }
            val options = candidates.map { primary ->
                val count = txCounts[primary.id] ?: 0
                FoldLedgerSelectionOption(
                    value = primary.id,
                    title = primary.name,
                    subtitle = "${count} 笔账单",
                    leadingContent = {
                        CategoryIconView(
                            iconKey = primary.iconKey,
                            slot = CategoryIconSlot.SUB_CATEGORY,
                            categoryLabel = primary.name
                        )
                    }
                )
            }
            FoldLedgerSelectionSheetOrDialog(
                title = "迁移「${dialogState.subCategory.name}」",
                subtitle = "原归属：${dialogState.currentParentName}",
                options = options,
                selectedValue = selectedId,
                onSelect = { targetId ->
                    selectedId = targetId
                    val targetPrimary = candidates.firstOrNull { it.id == targetId } ?: return@FoldLedgerSelectionSheetOrDialog
                    onRequestConfirmMove(dialogState.subCategory, targetPrimary)
                },
                onDismiss = onDismiss,
                emptyText = "暂无其他可选一级分类"
            )
        }

        is CategoryOrgActionDialog.ConfirmMoveSub -> {
            val hasConflict = dialogState.preview.nameConflictSubNames.isNotEmpty()
            FoldLedgerConfirmDialog(
                title = dialogState.preview.actionLabel,
                message = dialogState.preview.summaryNote,
                confirmText = "确认迁移",
                confirmEnabled = !hasConflict,
                onConfirm = {
                    onExecuteMoveSub(dialogState.subCategory.id, dialogState.targetPrimary.id)
                    onDismiss()
                },
                onDismiss = onDismiss
            ) {
                CategoryTransferBanner(source = dialogState.subCategory, target = dialogState.targetPrimary)
                PreviewStatRow("同步账单", "${dialogState.preview.affectedActiveTxCount} 笔", PreviewIconKey.TRANSFER)
            }
        }

        is CategoryOrgActionDialog.PickMergeTarget -> {
            val source = dialogState.source
            val candidates = activeCategories.filter { candidate ->
                candidate.id != source.id &&
                    candidate.type == source.type &&
                    (candidate.parentId == null) == (source.parentId == null)
            }
            var selectedId by remember(source.id) { mutableStateOf<Long?>(null) }
            val options = candidates.map { candidate ->
                val parentName = candidate.parentId?.let { activeById[it]?.name }
                val count = txCounts[candidate.id] ?: 0
                val displayTitle = if (parentName != null) "$parentName / ${candidate.name}" else candidate.name
                FoldLedgerSelectionOption(
                    value = candidate.id,
                    title = displayTitle,
                    subtitle = "${count} 笔账单",
                    leadingContent = {
                        CategoryIconView(
                            iconKey = candidate.iconKey,
                            slot = CategoryIconSlot.SUB_CATEGORY,
                            categoryLabel = candidate.name
                        )
                    }
                )
            }
            FoldLedgerSelectionSheetOrDialog(
                title = "将「${source.name}」合并至",
                subtitle = "历史账单将全部并入目标分类",
                options = options,
                selectedValue = selectedId,
                onSelect = { targetId ->
                    selectedId = targetId
                    val target = candidates.firstOrNull { it.id == targetId } ?: return@FoldLedgerSelectionSheetOrDialog
                    onRequestConfirmMerge(source, target)
                },
                onDismiss = onDismiss,
                emptyText = "暂无其他可合并目标"
            )
        }

        is CategoryOrgActionDialog.ConfirmMerge -> {
            FoldLedgerDangerDialog(
                title = dialogState.preview.actionLabel,
                message = dialogState.preview.summaryNote,
                confirmText = "确认合并",
                onConfirm = {
                    onExecuteMerge(dialogState.source.id, dialogState.target.id)
                    onDismiss()
                },
                onDismiss = onDismiss
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CategoryTransferBanner(source = dialogState.source, target = dialogState.target)
                    PreviewStatRow("迁移账单", "${dialogState.preview.affectedActiveTxCount} 笔", PreviewIconKey.TRANSFER)
                    if (dialogState.preview.affectedSubCategoryCount > 0) {
                        PreviewStatRow("处理子类", "${dialogState.preview.affectedSubCategoryCount} 个", PreviewIconKey.PRICE_TAG)
                    }
                    if (dialogState.preview.nameConflictSubNames.isNotEmpty()) {
                        PreviewStatRow(
                            "合并重名子类",
                            dialogState.preview.nameConflictSubNames.joinToString("、"),
                            PreviewIconKey.TRANSFER
                        )
                    }
                }
            }
        }

        null -> Unit
    }
}

@Composable
private fun CategoryTransferBanner(
    source: CategoryEntity,
    target: CategoryEntity
) {
    val shape = FoldLedgerWorkspaceTokens.ControlShape
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(FoldLedgerColors.SubtleRowSurface)
            .border(BorderStroke(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.CardBorderLight), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CategoryIconView(
                iconKey = source.iconKey,
                slot = CategoryIconSlot.COMPACT_CONTEXT,
                categoryLabel = source.name
            )
            Text(
                text = source.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = RedesignTokens.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
            contentDescription = null,
            tint = FoldLedgerColors.TintAmberInk,
            modifier = Modifier.size(16.dp)
        )
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)
        ) {
            CategoryIconView(
                iconKey = target.iconKey,
                slot = CategoryIconSlot.COMPACT_CONTEXT,
                categoryLabel = target.name
            )
            Text(
                text = target.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = RedesignTokens.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PreviewStatRow(label: String, value: String, iconKey: PreviewIconKey) {
    FoldLedgerDetailRow(
        title = label,
        value = value,
        iconKey = iconKey,
        tint = FoldLedgerTint.SLATE
    )
}
