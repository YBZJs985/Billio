package com.foldledger.app.ui.ledger

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.ui.components.FoldLedgerToolbarAction
import com.foldledger.app.ui.components.FoldLedgerWorkspaceToolbar
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.components.settingsSurface
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.data.CategoryDeleteImpact
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.model.TransactionType
import androidx.compose.ui.semantics.Role
import com.foldledger.app.ui.components.FoldLedgerDisclosure
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerSegmentedPill
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens

private sealed interface CategoryEditDialogState : java.io.Serializable {
    data class CreatePrimary(val type: TransactionType) : CategoryEditDialogState
    data class CreateSub(val type: TransactionType, val id: Long, val name: String, val icon: String) : CategoryEditDialogState {
        constructor(type: TransactionType, parent: PreviewCategory) :
            this(type, parent.id, parent.name, parent.iconKeyOverride ?: "other")
    }
    data class EditPrimary(val id: Long, val name: String, val icon: String) : CategoryEditDialogState {
        constructor(category: PreviewCategory) :
            this(category.id, category.name, category.iconKeyOverride ?: category.icon.name.lowercase())
    }
    data class EditSub(
        val subId: Long,
        val subName: String,
        val subIconKey: String
    ) : CategoryEditDialogState
}

private sealed interface CategoryDeleteDialogState {
    data class DeletePrimary(val type: TransactionType, val target: PreviewCategory) : CategoryDeleteDialogState
    data class DeleteSub(
        val parent: PreviewCategory,
        val subId: Long,
        val subName: String
    ) : CategoryDeleteDialogState
}

private data class SubQuickActionState(
    val parent: PreviewCategory,
    val subId: Long,
    val subName: String,
    val subIconKey: String
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CategoryManagementSection(
    expenseCategories: List<PreviewCategory>,
    incomeCategories: List<PreviewCategory>,
    onCreateCategory: (TransactionType, Long?, String, String) -> Unit,
    onUpdateCategory: (Long, String, String) -> Unit,
    onReorderCategories: (List<Long>) -> Unit,
    onQueryDeleteImpact: suspend (Long) -> CategoryDeleteImpact,
    onDeleteCategory: (Long, Long?, Long?) -> Unit,
    initialSortMode: Boolean = false,
    spec: AdaptiveLayoutSpec? = null,
    onImportPersonalTemplate: (() -> Unit)? = null,
    onOpenOrganizeSheet: (() -> Unit)? = null,
    archivedCount: Int = 0,
    initialExpandedPrimaryId: Long? = null,
    fillViewportHeight: Boolean = false,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val reduceMotion = LocalReduceMotion.current
    var activeType by rememberSaveable { mutableStateOf(TransactionType.EXPENSE) }
    var expandedPrimaryId by rememberSaveable { mutableStateOf(initialExpandedPrimaryId) }
    var isSortMode by rememberSaveable { mutableStateOf(initialSortMode) }
    var editDialog by rememberSaveable { mutableStateOf<CategoryEditDialogState?>(null) }
    var deleteDialog by remember { mutableStateOf<CategoryDeleteDialogState?>(null) }
    var subQuickAction by remember { mutableStateOf<SubQuickActionState?>(null) }
    var showTemplateConfirm by rememberSaveable { mutableStateOf(false) }

    val sourceList = if (activeType == TransactionType.EXPENSE) expenseCategories else incomeCategories
    var localPrimaryList by remember(sourceList, isSortMode) { mutableStateOf(sourceList) }
    val displayPrimaryList = if (isSortMode) localPrimaryList else sourceList

    var selectedDualPrimaryId by rememberSaveable(activeType) {
        mutableStateOf(initialExpandedPrimaryId ?: sourceList.firstOrNull()?.id)
    }
    val activeDualPrimary = displayPrimaryList.firstOrNull { it.id == selectedDualPrimaryId }
        ?: displayPrimaryList.firstOrNull()

    val leftListState = rememberSaveable(activeType, saver = LazyListState.Saver) {
        LazyListState()
    }
    var draggingPrimaryId by remember { mutableStateOf<Long?>(null) }
    var primaryDragOffsetPx by remember { mutableFloatStateOf(0f) }
    var primaryRowHeightPx by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth()
    ) {
        val isDualLayout = (maxWidth >= 560.dp) && (spec?.isDualPane != false)
        val useBoundedDualPane = isDualLayout && (fillViewportHeight || constraints.hasBoundedHeight)
        val useScrollableSinglePane = !isDualLayout && (fillViewportHeight || constraints.hasBoundedHeight)
        val gridColumns = when {
            isDualLayout -> 4
            (spec?.windowWidthDp?.let { it >= 560 } ?: (maxWidth >= 520.dp)) -> 5
            else -> 4
        }

        Column(
            modifier = (if (useBoundedDualPane || useScrollableSinglePane) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                .settingsSurface()
                .padding(Workspace.CardPadding)
                .testTag("category_management_section"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FoldLedgerWorkspaceToolbar(
                title = {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("一级 ${sourceList.size}", fontFamily = fonts.sans, fontWeight = FontWeight.Medium,
                            fontSize = 13.sp, color = RedesignTokens.InkSecondary)
                        Text("二级 ${sourceList.sumOf { it.subCategories.size }}",
                            fontFamily = fonts.sans, fontWeight = FontWeight.Medium,
                            fontSize = 13.sp, color = RedesignTokens.InkSecondary)
                    }
                },
                selector = {
                    FoldLedgerSegmentedPill(
                        liquid = true,
                        options = listOf("支出", "收入"),
                        selectedIndex = if (activeType == TransactionType.EXPENSE) 0 else 1,
                        onSelect = { idx ->
                            activeType = if (idx == 0) TransactionType.EXPENSE else TransactionType.INCOME
                            expandedPrimaryId = null
                            draggingPrimaryId = null
                            primaryDragOffsetPx = 0f
                        },
                        modifier = Modifier.width(120.dp),
                        height = Workspace.ToolbarHeight
                    )
                }
            ) {
                if (!isSortMode) MerchantIconManagement()
                if (!isSortMode && onOpenOrganizeSheet != null) {
                    FoldLedgerToolbarAction(
                        text = if (archivedCount > 0) "整理($archivedCount)" else "整理",
                        onClick = onOpenOrganizeSheet,
                        modifier = Modifier.testTag("category_organize_btn")
                    )
                }
                if (!isSortMode && onImportPersonalTemplate != null) {
                    FoldLedgerToolbarAction(
                        text = "模板",
                        onClick = { showTemplateConfirm = true },
                        modifier = Modifier.testTag("category_import_template_btn")
                    )
                }
                FoldLedgerToolbarAction(
                    text = if (isSortMode) "完成" else "排序",
                    onClick = {
                        isSortMode = !isSortMode
                        draggingPrimaryId = null
                        primaryDragOffsetPx = 0f
                    },
                    modifier = Modifier.testTag("category_sort_mode_toggle"),
                    emphasized = isSortMode
                )
                if (!isSortMode) {
                    FoldLedgerToolbarAction(
                        text = "+ 一级",
                        onClick = { editDialog = CategoryEditDialogState.CreatePrimary(activeType) },
                        modifier = Modifier.testTag("category_add_primary_btn"),
                        emphasized = true
                    )
                }
            }

            val currentPrimaryListState by rememberUpdatedState(localPrimaryList)
            val currentRowHeightState by rememberUpdatedState(primaryRowHeightPx)

            if (isDualLayout) {
                Row(
                    modifier = (if (useBoundedDualPane) Modifier.weight(1f) else Modifier.height(480.dp))
                        .fillMaxWidth()
                        .testTag("category_mgmt_dual_pane"),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    LazyColumn(
                        state = leftListState,
                        modifier = Modifier
                            .weight(0.38f)
                            .fillMaxHeight()
                            .flScrollEdgeEffect(leftListState, sides = FLScrollEdgeSides.BottomOnly)
                            .testTag("category_dual_left_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        itemsIndexed(
                            items = displayPrimaryList,
                            key = { _, cat -> cat.id }
                        ) { index, cat ->
                            val iconKey = cat.iconKeyOverride ?: cat.icon.name.lowercase()
                            val isSelected = activeDualPrimary?.id == cat.id
                            val isDragging = isSortMode && draggingPrimaryId == cat.id
                            val rowSource = remember(cat.id) { MutableInteractionSource() }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (!reduceMotion && draggingPrimaryId == null) Modifier.animateItem() else Modifier
                                    )
                                    .zIndex(if (isDragging) 10f else 0f)
                                    .graphicsLayer { translationY = if (isDragging) primaryDragOffsetPx else 0f }
                                    .onSizeChanged { if (it.height > 0) primaryRowHeightPx = it.height.toFloat() }
                                    .clip(Workspace.ControlShape)
                                    .background(
                                        when {
                                            isDragging || isSelected -> FoldLedgerColors.WarmSelectedWash
                                            else -> Color.Transparent
                                        }
                                    )
                                    .clickable(rowSource, indication = null, role = Role.Tab) {
                                        selectedDualPrimaryId = cat.id
                                    }
                                    .padding(horizontal = 10.dp, vertical = 9.dp)
                                    .testTag("category_dual_primary_${cat.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CategoryIconView(
                                        iconKey = iconKey,
                                        slot = CategoryIconSlot.SUB_CATEGORY,
                                        categoryLabel = cat.name
                                    )
                                    Text(
                                        text = cat.name,
                                        style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = RedesignTokens.InkPrimary),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${cat.subCategories.size}",
                                        style = TextStyle(fontFamily = fonts.numeric, fontSize = 11.sp, color = RedesignTokens.InkMuted)
                                    )
                                }
                                if (isSortMode) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        CategoryReorderArrowButton(up = true, enabled = index > 0) {
                                            val moved = swapOrderItems(currentPrimaryListState, index, index - 1)
                                            localPrimaryList = moved
                                            onReorderCategories(moved.map { it.id })
                                        }
                                        CategoryReorderArrowButton(up = false, enabled = index < displayPrimaryList.lastIndex) {
                                            val moved = swapOrderItems(currentPrimaryListState, index, index + 1)
                                            localPrimaryList = moved
                                            onReorderCategories(moved.map { it.id })
                                        }
                                        CategoryDragHandleGrip(
                                            modifier = Modifier
                                                .testTag("category_drag_handle_${cat.id}")
                                                .pointerInput(cat.id) {
                                                    detectDragGestures(
                                                        onDragStart = {
                                                            draggingPrimaryId = cat.id
                                                            primaryDragOffsetPx = 0f
                                                        },
                                                        onDrag = { change, dragAmount ->
                                                            change.consume()
                                                            primaryDragOffsetPx += dragAmount.y
                                                            val stepPx = currentRowHeightState.coerceAtLeast(90f)
                                                            val curList = currentPrimaryListState
                                                            val curIdx = curList.indexOfFirst { it.id == cat.id }
                                                            if (curIdx >= 0) {
                                                                if (primaryDragOffsetPx > stepPx * 0.6f && curIdx < curList.lastIndex) {
                                                                    localPrimaryList = swapOrderItems(curList, curIdx, curIdx + 1)
                                                                    primaryDragOffsetPx -= stepPx
                                                                } else if (primaryDragOffsetPx < -stepPx * 0.6f && curIdx > 0) {
                                                                    localPrimaryList = swapOrderItems(curList, curIdx, curIdx - 1)
                                                                    primaryDragOffsetPx += stepPx
                                                                }
                                                            }
                                                        },
                                                        onDragEnd = {
                                                            draggingPrimaryId = null
                                                            primaryDragOffsetPx = 0f
                                                            onReorderCategories(currentPrimaryListState.map { it.id })
                                                        },
                                                        onDragCancel = {
                                                            draggingPrimaryId = null
                                                            primaryDragOffsetPx = 0f
                                                            onReorderCategories(currentPrimaryListState.map { it.id })
                                                        }
                                                    )
                                                }
                                        )
                                    }
                                } else {
                                    PrimaryMoreMenuButton(
                                        categoryName = cat.name,
                                        canDelete = displayPrimaryList.size > 1,
                                        onEdit = { editDialog = CategoryEditDialogState.EditPrimary(cat) },
                                        onAddSub = { editDialog = CategoryEditDialogState.CreateSub(activeType, cat) },
                                        onDelete = { deleteDialog = CategoryDeleteDialogState.DeletePrimary(activeType, cat) }
                                    )
                                }
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(0.62f)
                            .fillMaxHeight()
                            .clip(Workspace.SubPaneOuterShape)

                            .padding(Workspace.SubPaneInset)
                            .testTag("category_dual_sub_pane"),
                        verticalArrangement = Arrangement.spacedBy(Workspace.SubPaneInset)
                    ) {
                        if (activeDualPrimary != null) {
                            val activeIcon = activeDualPrimary.iconKeyOverride ?: activeDualPrimary.icon.name.lowercase()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CategoryIconView(
                                        iconKey = activeIcon,
                                        slot = CategoryIconSlot.PRIMARY_GRID,
                                        categoryLabel = activeDualPrimary.name,
                                        iconSizeOverride = 30.dp
                                    )
                                    Column {
                                        Text(
                                            text = activeDualPrimary.name,
                                            style = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = FoldLedgerColors.WarmInk)
                                        )
                                        Text(
                                            text = if (activeDualPrimary.subCategories.isEmpty()) "无二级 · 可直接按一级分类记账" else "${activeDualPrimary.subCategories.size} 个二级分类",
                                            style = TextStyle(fontFamily = fonts.sans, fontSize = 11.5.sp, color = FoldLedgerColors.WarmMutedInk)
                                        )
                                    }
                                }
                                PrimaryMoreMenuButton(
                                    categoryName = activeDualPrimary.name,
                                    canDelete = displayPrimaryList.size > 1,
                                    onEdit = { editDialog = CategoryEditDialogState.EditPrimary(activeDualPrimary) },
                                    onAddSub = { editDialog = CategoryEditDialogState.CreateSub(activeType, activeDualPrimary) },
                                    onDelete = { deleteDialog = CategoryDeleteDialogState.DeletePrimary(activeType, activeDualPrimary) }
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .clip(Workspace.SubPaneInnerShape)
                                    .background(FoldLedgerColors.SheetSurface)
                            ) {
                                key(activeDualPrimary.id) {
                                    val renderedPrimary = activeDualPrimary
                                    val paneListState = rememberLazyListState()
                                    val subGridRows = remember(renderedPrimary, gridColumns) {
                                        buildSubCategoryGridRows(renderedPrimary, gridColumns)
                                    }
                                    LazyColumn(
                                        state = paneListState,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .testTag("category_dual_right_list"),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (isSortMode) {
                                            item(key = "sort_list_${renderedPrimary.id}") {
                                                SortableSubCategoryList(
                                                    parent = renderedPrimary,
                                                    onReorderSubCategories = onReorderCategories
                                                )
                                            }
                                        } else {
                                            itemsIndexed(
                                                items = subGridRows,
                                                key = { rowIdx, _ -> "sub_row_${renderedPrimary.id}_$rowIdx" }
                                            ) { _, rowCells ->
                                                SubCategoryGridRow(
                                                    parent = renderedPrimary,
                                                    rowCells = rowCells,
                                                    columns = gridColumns,
                                                    onSubClick = { subId, subName, subIcon ->
                                                        subQuickAction = SubQuickActionState(renderedPrimary, subId, subName, subIcon)
                                                    },
                                                    onAddSubClick = {
                                                        editDialog = CategoryEditDialogState.CreateSub(activeType, renderedPrimary)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                val singlePaneScroll = rememberScrollState()
                Column(
                    modifier = if (useScrollableSinglePane) {
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .flScrollEdgeEffect(singlePaneScroll, sides = FLScrollEdgeSides.BottomOnly)
                            .verticalScroll(singlePaneScroll)
                    } else {
                        Modifier.fillMaxWidth()
                    }
                ) {
                displayPrimaryList.forEachIndexed { index, cat ->
                    val iconKey = cat.iconKeyOverride ?: cat.icon.name.lowercase()
                    val isExpanded = expandedPrimaryId == cat.id
                    val isDragging = isSortMode && draggingPrimaryId == cat.id
                    val nextExpanded = displayPrimaryList.getOrNull(index + 1)?.id == expandedPrimaryId
                    val targetContainerColor = if (isDragging) FoldLedgerColors.WarmSelectedWash else Color.Transparent
                    val colorMs = if (reduceMotion) 0 else FoldLedgerMotion.MICRO_MS
                    val containerColor by animateColorAsState(
                        targetValue = targetContainerColor,
                        animationSpec = FoldLedgerMotion.settle(colorMs),
                        label = "cat_parent_container_bg"
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDragging) 10f else 0f)
                            .graphicsLayer { translationY = if (isDragging) primaryDragOffsetPx else 0f }
                            .onSizeChanged { size ->
                                if (size.height > 0 && !isExpanded) {
                                    primaryRowHeightPx = size.height.toFloat()
                                }
                            }
                            .then(
                                if (isDragging) Modifier
                                    .padding(vertical = 4.dp)
                                    .clip(Workspace.NestedOuterShape)
                                    .background(containerColor)
                                    .border(Workspace.BorderHairline, FoldLedgerColors.WarmLineFocused, Workspace.NestedOuterShape)
                                else Modifier
                            )
                            .testTag("category_primary_card_${cat.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Workspace.NestedContainerInset, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val toggleSource = remember(cat.id) { MutableInteractionSource() }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable(toggleSource, indication = null, role = Role.Button) {
                                        expandedPrimaryId = if (isExpanded) null else cat.id
                                    }
                                    .padding(horizontal = 2.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val targetChevron = if (isExpanded) 90f else 0f
                                val chevronRotation by animateFloatAsState(
                                    targetValue = targetChevron,
                                    animationSpec = FoldLedgerMotion.settle(colorMs),
                                    label = "cat_chevron_rotation"
                                )
                                Icon(
                                    imageVector = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
                                    contentDescription = if (isExpanded) "收起" else "展开",
                                    tint = FoldLedgerColors.WarmMutedInk,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .graphicsLayer { rotationZ = chevronRotation }
                                )
                                CategoryIconView(
                                    iconKey = iconKey,
                                    slot = CategoryIconSlot.SUB_CATEGORY,
                                    categoryLabel = cat.name,
                                    iconSizeOverride = 28.dp
                                )
                                Text(
                                    text = cat.name,
                                    style = TextStyle(
                                        fontFamily = fonts.sans,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.5.sp,
                                        color = FoldLedgerColors.WarmInk
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (isSortMode) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    CategoryReorderArrowButton(
                                        up = true,
                                        enabled = index > 0,
                                        onClick = {
                                            val moved = swapOrderItems(currentPrimaryListState, index, index - 1)
                                            localPrimaryList = moved
                                            onReorderCategories(moved.map { it.id })
                                        }
                                    )
                                    CategoryReorderArrowButton(
                                        up = false,
                                        enabled = index < displayPrimaryList.lastIndex,
                                        onClick = {
                                            val moved = swapOrderItems(currentPrimaryListState, index, index + 1)
                                            localPrimaryList = moved
                                            onReorderCategories(moved.map { it.id })
                                        }
                                    )
                                    CategoryDragHandleGrip(
                                        modifier = Modifier
                                            .testTag("category_drag_handle_${cat.id}")
                                            .pointerInput(cat.id) {
                                                detectDragGestures(
                                                    onDragStart = {
                                                        expandedPrimaryId = null
                                                        draggingPrimaryId = cat.id
                                                        primaryDragOffsetPx = 0f
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        primaryDragOffsetPx += dragAmount.y
                                                        val stepPx = currentRowHeightState.coerceAtLeast(110f)
                                                        val curList = currentPrimaryListState
                                                        val curIdx = curList.indexOfFirst { it.id == cat.id }
                                                        if (curIdx >= 0) {
                                                            if (primaryDragOffsetPx > stepPx * 0.6f && curIdx < curList.lastIndex) {
                                                                localPrimaryList = swapOrderItems(curList, curIdx, curIdx + 1)
                                                                primaryDragOffsetPx -= stepPx
                                                            } else if (primaryDragOffsetPx < -stepPx * 0.6f && curIdx > 0) {
                                                                localPrimaryList = swapOrderItems(curList, curIdx, curIdx - 1)
                                                                primaryDragOffsetPx += stepPx
                                                            }
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        draggingPrimaryId = null
                                                        primaryDragOffsetPx = 0f
                                                        onReorderCategories(currentPrimaryListState.map { it.id })
                                                    },
                                                    onDragCancel = {
                                                        draggingPrimaryId = null
                                                        primaryDragOffsetPx = 0f
                                                        onReorderCategories(currentPrimaryListState.map { it.id })
                                                    }
                                                )
                                            }
                                    )
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "${cat.subCategories.size}",
                                        style = TextStyle(
                                            fontFamily = fonts.numeric,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 11.5.sp,
                                            color = RedesignTokens.InkMuted,
                                            fontFeatureSettings = "tnum"
                                        )
                                    )
                                    PrimaryMoreMenuButton(
                                        categoryName = cat.name,
                                        canDelete = displayPrimaryList.size > 1,
                                        onEdit = { editDialog = CategoryEditDialogState.EditPrimary(cat) },
                                        onAddSub = { editDialog = CategoryEditDialogState.CreateSub(activeType, cat) },
                                        onDelete = { deleteDialog = CategoryDeleteDialogState.DeletePrimary(activeType, cat) },
                                        modifier = Modifier.testTag("category_primary_more_${cat.id}")
                                    )
                                }
                            }
                        }

                        // 一级分类不套容器，仅在展开态单独为二级分类包裹独立圆角容器，避免展开闪灰
                        FoldLedgerDisclosure(visible = isExpanded) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = Workspace.NestedContainerInset,
                                        end = Workspace.NestedContainerInset,
                                        bottom = 10.dp
                                    )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()

                                        .padding(horizontal = 10.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (isSortMode) {
                                        SortableSubCategoryList(
                                            parent = cat,
                                            onReorderSubCategories = onReorderCategories
                                        )
                                    } else {
                                        SubCategoryAdaptiveGrid(
                                            parent = cat,
                                            columns = gridColumns,
                                            onSubClick = { subId, subName, subIcon ->
                                                subQuickAction = SubQuickActionState(cat, subId, subName, subIcon)
                                            },
                                            onAddSubClick = {
                                                editDialog = CategoryEditDialogState.CreateSub(activeType, cat)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (!isExpanded && !nextExpanded && !isDragging && index < displayPrimaryList.lastIndex) {
                        HorizontalDivider(
                            thickness = Workspace.DividerThickness,
                            color = FoldLedgerColors.WarmLine,
                            modifier = Modifier.padding(start = 66.dp, end = 10.dp)
                        )
                    }
                }
                }
            }
        }
    }

    subQuickAction?.let { action ->
        SubCategoryQuickActionSheet(
            parentName = action.parent.name,
            subName = action.subName,
            subIconKey = action.subIconKey,
            onEdit = {
                editDialog = CategoryEditDialogState.EditSub(
                    subId = action.subId,
                    subName = action.subName,
                    subIconKey = action.subIconKey
                )
                subQuickAction = null
            },
            onDelete = {
                deleteDialog = CategoryDeleteDialogState.DeleteSub(
                    parent = action.parent,
                    subId = action.subId,
                    subName = action.subName
                )
                subQuickAction = null
            },
            onDismiss = { subQuickAction = null }
        )
    }

    if (showTemplateConfirm && onImportPersonalTemplate != null) {
        PersonalTemplateConfirmDialog(
            onConfirm = {
                showTemplateConfirm = false
                onImportPersonalTemplate()
            },
            onDismiss = { showTemplateConfirm = false }
        )
    }

    editDialog?.let { state ->
        val (title, initialName, initialIconKey) = when (state) {
            is CategoryEditDialogState.CreatePrimary -> Triple("新建一级分类", "", "other")
            is CategoryEditDialogState.CreateSub -> Triple(
                "新建二级分类 · ${state.name}",
                "",
                state.icon
            )
            is CategoryEditDialogState.EditPrimary -> Triple(
                "编辑一级分类",
                state.name,
                state.icon
            )
            is CategoryEditDialogState.EditSub -> Triple(
                "编辑二级分类",
                state.subName,
                state.subIconKey
            )
        }
        CategoryEditorDialog(
            title = title,
            initialName = initialName,
            initialIconKey = initialIconKey,
            onConfirm = { cleanName, pickedIconKey ->
                when (state) {
                    is CategoryEditDialogState.CreatePrimary ->
                        onCreateCategory(state.type, null, cleanName, pickedIconKey)
                    is CategoryEditDialogState.CreateSub ->
                        onCreateCategory(state.type, state.id, cleanName, pickedIconKey)
                    is CategoryEditDialogState.EditPrimary ->
                        onUpdateCategory(state.id, cleanName, pickedIconKey)
                    is CategoryEditDialogState.EditSub ->
                        onUpdateCategory(state.subId, cleanName, pickedIconKey)
                }
                editDialog = null
            },
            onDismiss = { editDialog = null }
        )
    }

    deleteDialog?.let { state ->
        when (state) {
            is CategoryDeleteDialogState.DeletePrimary -> {
                val candidates = sourceList.filter { it.id != state.target.id }
                DeletePrimaryMigrationDialog(
                    target = state.target,
                    candidates = candidates,
                    onQueryImpact = onQueryDeleteImpact,
                    onConfirmDelete = { targetPrimaryId ->
                        onDeleteCategory(state.target.id, targetPrimaryId, null)
                        deleteDialog = null
                    },
                    onDismiss = { deleteDialog = null }
                )
            }
            is CategoryDeleteDialogState.DeleteSub -> {
                val otherSubs = state.parent.subCategories
                    .filter { it != state.subName }
                    .mapNotNull { name -> state.parent.subCategoryIds[name]?.let { id -> id to name } }
                DeleteSubMigrationDialog(
                    parent = state.parent,
                    subId = state.subId,
                    subName = state.subName,
                    otherSubs = otherSubs,
                    onQueryImpact = onQueryDeleteImpact,
                    onConfirmDelete = { targetSubId ->
                        onDeleteCategory(state.subId, null, targetSubId)
                        deleteDialog = null
                    },
                    onDismiss = { deleteDialog = null }
                )
            }
        }
    }
}
