package com.foldledger.app.ui.ledger
import com.foldledger.app.ui.components.foldConcentricSelection

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.foldledger.app.core.designsystem.CategoryIconRegistry
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.FoldLedgerActionMenu
import com.foldledger.app.ui.components.FoldLedgerMenuItem
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens

internal sealed interface SubGridCell {
    data class SubItem(val id: Long, val name: String, val iconKey: String) : SubGridCell
    data object AddButton : SubGridCell
}

internal fun buildSubCategoryGridRows(
    parent: PreviewCategory,
    columns: Int
): List<List<SubGridCell>> {
    val cells = buildList<SubGridCell> {
        parent.subCategories.forEach { subName ->
            val subId = parent.subCategoryIds[subName] ?: return@forEach
            val subIcon = parent.subCategoryIconKeys[subName]
                ?: CategoryIconRegistry.normalizeIconKey(subName, subName)
            add(SubGridCell.SubItem(subId, subName, subIcon))
        }
        add(SubGridCell.AddButton)
    }
    val safeCols = columns.coerceIn(3, 5)
    return cells.chunked(safeCols)
}

@Composable
internal fun SubCategoryGridRow(
    parent: PreviewCategory,
    rowCells: List<SubGridCell>,
    columns: Int,
    onSubClick: (subId: Long, subName: String, subIconKey: String) -> Unit,
    onAddSubClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val parentIconKey = parent.iconKeyOverride ?: parent.icon.name.lowercase()
    val safeCols = columns.coerceIn(3, 5)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        rowCells.forEach { cell ->
            when (cell) {
                is SubGridCell.SubItem -> {
                    val itemSource = remember(cell.id) { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .foldTactilePress(itemSource)
                            .clip(FoldLedgerWorkspaceTokens.ControlShape)
                            .foldInteractionLayer(itemSource)
                            .clickable(itemSource, indication = null, role = Role.Button) {
                                onSubClick(cell.id, cell.name, cell.iconKey)
                            }
                            .padding(horizontal = 4.dp, vertical = 8.dp)
                            .testTag("category_sub_grid_item_${cell.id}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CategoryIconView(
                            iconKey = cell.iconKey,
                            slot = CategoryIconSlot.SUB_CATEGORY,
                            categoryLabel = cell.name,
                            parentIconKey = parentIconKey,
                            iconSizeOverride = 32.dp
                        )
                        Text(
                            text = cell.name,
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                color = FoldLedgerColors.WarmInk
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                SubGridCell.AddButton -> {
                    val addSource = remember(parent.id) { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .foldTactilePress(addSource)
                            .clip(FoldLedgerWorkspaceTokens.ControlShape)
                            .foldInteractionLayer(addSource)
                            .clickable(addSource, indication = null, role = Role.Button, onClick = onAddSubClick)
                            .padding(horizontal = 4.dp, vertical = 8.dp)
                            .testTag("category_sub_add_cell_${parent.id}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DashedAddCircle()
                        Text(
                            text = "添加",
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                color = FoldLedgerColors.WarmMutedInk
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
        }
        repeat(safeCols - rowCells.size) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
internal fun SubCategoryAdaptiveGrid(
    parent: PreviewCategory,
    columns: Int,
    onSubClick: (subId: Long, subName: String, subIconKey: String) -> Unit,
    onAddSubClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = buildSubCategoryGridRows(parent = parent, columns = columns)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        rows.forEach { rowCells ->
            SubCategoryGridRow(
                parent = parent,
                rowCells = rowCells,
                columns = columns,
                onSubClick = onSubClick,
                onAddSubClick = onAddSubClick
            )
        }
    }
}

@Composable
private fun DashedAddCircle() {
    val dashColor = FoldLedgerColors.WarmMutedInk.copy(alpha = 0.65f)
    Box(
        modifier = Modifier.size(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(30.dp)) {
            drawCircle(
                color = dashColor,
                style = Stroke(
                    width = 1.25.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)
                )
            )
            val arm = 5.5.dp.toPx()
            drawLine(
                color = dashColor,
                start = Offset(center.x - arm, center.y),
                end = Offset(center.x + arm, center.y),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = dashColor,
                start = Offset(center.x, center.y - arm),
                end = Offset(center.x, center.y + arm),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
internal fun SortableSubCategoryList(
    parent: PreviewCategory,
    restoreOnCancel: Boolean = false,
    onReorderSubCategories: (List<Long>) -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    val parentIconKey = parent.iconKeyOverride ?: parent.icon.name.lowercase()
    if (parent.subCategories.isEmpty()) {
        Text(
            text = "该分类暂无二级分类",
            style = TextStyle(fontFamily = fonts.sans, fontSize = 11.5.sp, color = RedesignTokens.InkMuted)
        )
        return
    }
    var localSubNames by remember(parent.id, parent.subCategories) { mutableStateOf(parent.subCategories) }
    var orderBeforeDrag by remember { mutableStateOf(emptyList<String>()) }
    var draggingSubName by remember { mutableStateOf<String?>(null) }
    var subDragOffsetPx by remember { mutableFloatStateOf(0f) }
    var subRowHeightPx by remember { mutableFloatStateOf(0f) }
    val reorder by rememberUpdatedState(onReorderSubCategories)
    val currentSubRowHeightState by rememberUpdatedState(subRowHeightPx)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        localSubNames.forEachIndexed { subIndex, subName ->
            val subId = parent.subCategoryIds[subName] ?: return@forEachIndexed
            val subIconKey = parent.subCategoryIconKeys[subName]
                ?: CategoryIconRegistry.normalizeIconKey(subName, subName)
            val isSubDragging = draggingSubName == subName

            key(subId) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isSubDragging) 10f else 0f)
                        .graphicsLayer { translationY = if (isSubDragging) subDragOffsetPx else 0f }
                        .onSizeChanged { if (it.height > 0) subRowHeightPx = it.height.toFloat() }
                        .foldConcentricSelection(
                            selected = isSubDragging,
                            shape = com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens.ChipShape,
                            idle = Color.Transparent,
                            compact = true
                        )
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        CategoryIconView(
                            iconKey = subIconKey,
                            slot = CategoryIconSlot.COMPACT_CONTEXT,
                            categoryLabel = subName,
                            parentIconKey = parentIconKey
                        )
                        Text(
                            text = subName,
                            style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.Medium, fontSize = 12.5.sp, color = RedesignTokens.InkPrimary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CategoryReorderArrowButton(
                            up = true,
                            enabled = subIndex > 0,
                            onClick = {
                                val moved = swapOrderItems(localSubNames, subIndex, subIndex - 1)
                                localSubNames = moved
                                reorder(moved.mapNotNull { parent.subCategoryIds[it] })
                            }
                        )
                        CategoryReorderArrowButton(
                            up = false,
                            enabled = subIndex < localSubNames.lastIndex,
                            onClick = {
                                val moved = swapOrderItems(localSubNames, subIndex, subIndex + 1)
                                localSubNames = moved
                                reorder(moved.mapNotNull { parent.subCategoryIds[it] })
                            }
                        )
                        CategoryDragHandleGrip(
                            modifier = Modifier
                                .testTag("category_sub_drag_handle_$subId")
                                .pointerInput(parent.id, subId) {
                                    detectDragGestures(
                                        onDragStart = {
                                            orderBeforeDrag = localSubNames
                                            draggingSubName = subName
                                            subDragOffsetPx = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            subDragOffsetPx += dragAmount.y
                                            val stepPx = currentSubRowHeightState.coerceAtLeast(80f)
                                            val curList = localSubNames
                                            val curIdx = curList.indexOf(subName)
                                            if (curIdx >= 0) {
                                                if (subDragOffsetPx > stepPx * 0.6f && curIdx < curList.lastIndex) {
                                                    localSubNames = swapOrderItems(curList, curIdx, curIdx + 1)
                                                    subDragOffsetPx -= stepPx
                                                } else if (subDragOffsetPx < -stepPx * 0.6f && curIdx > 0) {
                                                    localSubNames = swapOrderItems(curList, curIdx, curIdx - 1)
                                                    subDragOffsetPx += stepPx
                                                }
                                            }
                                        },
                                        onDragEnd = {
                                            draggingSubName = null
                                            subDragOffsetPx = 0f
                                            reorder(localSubNames.mapNotNull { parent.subCategoryIds[it] })
                                        },
                                        onDragCancel = {
                                            draggingSubName = null
                                            subDragOffsetPx = 0f
                                            if (restoreOnCancel) localSubNames = orderBeforeDrag
                                            else reorder(localSubNames.mapNotNull { parent.subCategoryIds[it] })
                                        }
                                    )
                                }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PrimaryMoreMenuButton(
    categoryName: String,
    canDelete: Boolean,
    onEdit: () -> Unit,
    onAddSub: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    val menuItems = remember(canDelete, onEdit, onAddSub, onDelete) {
        buildList {
            add(
                FoldLedgerMenuItem(
                    id = "edit",
                    label = "编辑分类",
                    icon = Icons.Rounded.Edit,
                    onClick = onEdit
                )
            )
            add(
                FoldLedgerMenuItem(
                    id = "add_sub",
                    label = "添加二级分类",
                    icon = Icons.Rounded.Add,
                    onClick = onAddSub
                )
            )
            if (canDelete) {
                add(
                    FoldLedgerMenuItem(
                        id = "delete",
                        label = "删除与迁移",
                        icon = Icons.Rounded.Delete,
                        isDanger = true,
                        onClick = onDelete
                    )
                )
            }
        }
    }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .foldTactilePress(interactionSource = interactionSource)
                .clip(CircleShape)
                .foldInteractionLayer(interactionSource, outline = CircleShape)
                .clickable(interactionSource, indication = null, role = Role.Button, onClick = { expanded = true })
                .semantics { contentDescription = "$categoryName 的更多操作" }
                .testTag("primary_more_menu_btn"),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(16.dp)) {
                val r = 1.4.dp.toPx()
                val cy = size.height / 2f
                val dx = 4.2.dp.toPx()
                val color = RedesignTokens.InkSecondary
                drawCircle(color = color, radius = r, center = Offset(size.width / 2f - dx, cy))
                drawCircle(color = color, radius = r, center = Offset(size.width / 2f, cy))
                drawCircle(color = color, radius = r, center = Offset(size.width / 2f + dx, cy))
            }
        }
        FoldLedgerActionMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            items = menuItems
        )
    }
}

@Composable
internal fun CategoryReorderArrowButton(
    up: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val arrowSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(26.dp)
            .foldTactilePress(arrowSource, enabled = enabled)
            .clip(CircleShape)
            .background(if (enabled) RedesignTokens.SheetSurface else Color.Transparent)
            .then(
                if (enabled) {
                    Modifier.border(
                        BorderStroke(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.CardBorderLight),
                        CircleShape
                    )
                } else {
                    Modifier
                }
            )
            .foldInteractionLayer(arrowSource, enabled = enabled)
            .clickable(arrowSource, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = previewIcon(if (up) PreviewIconKey.ARROW_UP else PreviewIconKey.ARROW_DOWN),
            contentDescription = if (up) "上移" else "下移",
            tint = if (enabled) RedesignTokens.InkPrimary else RedesignTokens.InkMuted.copy(alpha = 0.35f),
            modifier = Modifier.size(13.dp)
        )
    }
}

@Composable
internal fun CategoryDragHandleGrip(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(RedesignTokens.SheetSurface),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(14.dp)) {
            val stroke = 1.8.dp.toPx()
            val color = RedesignTokens.InkSecondary
            listOf(0.25f, 0.50f, 0.75f).forEach { yFrac ->
                drawLine(
                    color = color,
                    start = Offset(1.dp.toPx(), size.height * yFrac),
                    end = Offset(size.width - 1.dp.toPx(), size.height * yFrac),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

internal fun <T> swapOrderItems(items: List<T>, i: Int, j: Int): List<T> {
    if (i !in items.indices || j !in items.indices || i == j) return items
    val mutable = items.toMutableList()
    val tmp = mutable[i]
    mutable[i] = mutable[j]
    mutable[j] = tmp
    return mutable
}
