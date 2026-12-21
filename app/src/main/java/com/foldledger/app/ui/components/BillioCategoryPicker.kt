package com.foldledger.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView

/**
 * 统一的一级 + 二级真实 3D 分类选择器：
 * - 一级分类自适应 4/5 列网格，未选中不套灰色容器，选中柔和浅黄轻洗 + 右上对勾；
 * - 二级分类使用真实 3D 图标（CategoryIconView）与紧凑名称，保留「不选二级」；
 * - 切换一级分类时平滑淡入微位移过渡，兼容自定义分类、动态数量与长名称不裁切。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BillioCategoryPickerContent(
    primaries: List<CategoryEntity>,
    subCategoriesByParent: Map<Long, List<CategoryEntity>>,
    selectedPrimaryId: Long?,
    selectedSubId: Long?,
    onSelect: (primaryId: Long, subId: Long?) -> Unit,
    modifier: Modifier = Modifier,
    showSearch: Boolean = true,
    query: String? = null,
    onQueryChange: ((String) -> Unit)? = null
) {
    var internalQuery by rememberSaveable { mutableStateOf("") }
    val activeQuery = query ?: internalQuery
    val updateQuery: (String) -> Unit = onQueryChange ?: { internalQuery = it }
    val trimmed = activeQuery.trim()
    val filteredPrimaries = remember(primaries, subCategoriesByParent, trimmed) {
        if (trimmed.isEmpty()) primaries
        else primaries.filter { primary ->
            primary.name.contains(trimmed, ignoreCase = true) ||
                subCategoriesByParent[primary.id].orEmpty().any { it.name.contains(trimmed, ignoreCase = true) }
        }
    }
    // 从已过滤的一级分类中定位当前展示的一级，确保搜索仅命中二级分类时联动切换到所属一级
    val activePrimary = remember(filteredPrimaries, selectedPrimaryId) {
        filteredPrimaries.firstOrNull { it.id == selectedPrimaryId } ?: filteredPrimaries.firstOrNull()
    }
    val reduceMotion = LocalReduceMotion.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("billio_category_picker"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (showSearch) {
            CategorySearchBar(
                query = activeQuery,
                onQueryChange = updateQuery
            )
        }
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 420.dp) 6 else 5
            if (filteredPrimaries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "未找到匹配分类",
                        fontSize = 13.sp,
                        color = Colors.WarmMutedInk
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    filteredPrimaries.chunked(columns).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowItems.forEach { cat ->
                                val isSelected = cat.id == activePrimary?.id
                                PrimaryCategoryTile(
                                    category = cat,
                                    selected = isSelected,
                                    onClick = { onSelect(cat.id, null) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(columns - rowItems.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        if (activePrimary != null) {
            BillioSectionLabel(text = "${activePrimary.name} · 二级分类")
            val enterMs = if (reduceMotion) 0 else FoldLedgerMotion.MICRO_MS
            val exitMs = if (reduceMotion) 0 else FoldLedgerMotion.PANEL_EXIT_MS
            AnimatedContent(
                targetState = activePrimary,
                contentKey = { it.id },
                transitionSpec = {
                    if (reduceMotion) {
                        fadeIn(FoldLedgerMotion.settle(0)) togetherWith fadeOut(FoldLedgerMotion.depart(0))
                    } else {
                        (fadeIn(FoldLedgerMotion.settle(enterMs)) +
                            slideInVertically(FoldLedgerMotion.settle(enterMs)) { it / 8 }) togetherWith
                            (fadeOut(FoldLedgerMotion.depart(exitMs)) +
                                slideOutVertically(FoldLedgerMotion.depart(exitMs)) { -it / 10 })
                    }
                },
                label = "sub_category_transition"
            ) { primary ->
                val allSubs = subCategoriesByParent[primary.id].orEmpty()
                val subs = if (trimmed.isEmpty()) allSubs else {
                    val matching = allSubs.filter { it.name.contains(trimmed, ignoreCase = true) }
                    if (matching.isNotEmpty()) matching else allSubs
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SubCategoryNoneTile(
                        selected = selectedPrimaryId == primary.id && selectedSubId == null,
                        onClick = { onSelect(primary.id, null) }
                    )
                    subs.forEach { sub ->
                        SubCategoryIconTile(
                            sub = sub,
                            parentIconKey = primary.iconKey,
                            selected = selectedSubId == sub.id,
                            onClick = { onSelect(primary.id, sub.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CategorySearchBar(
    query: String,
    onQueryChange: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (liquidPreview) Modifier.neutralControl(Workspace.SearchBarShape)
                else Modifier.clip(Workspace.SearchBarShape).background(Colors.WarmSoftSurface))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = previewIcon(PreviewIconKey.SEARCH),
            contentDescription = null,
            tint = Colors.WarmMutedInk,
            modifier = Modifier.size(16.dp)
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = "搜索分类",
                    fontSize = 13.sp,
                    color = Colors.WarmMutedInk
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 13.sp,
                    color = Colors.WarmInk,
                    fontWeight = FontWeight.Medium
                ),
                cursorBrush = SolidColor(Colors.WarmInk),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("billio_category_search_input")
            )
        }
    }
}

@Composable
private fun PrimaryCategoryTile(
    category: CategoryEntity,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val source = remember(category.id) { MutableInteractionSource() }
    Box(
        modifier = modifier
            .heightIn(min = 62.dp)
            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .clip(Workspace.CategoryCellShape)
            .then(when {
                !selected -> Modifier
                liquidPreview -> Modifier.glassSelection(compact = true)
                else -> Modifier.background(Colors.WarmSelectedWash)
            })
            .then(
                if (selected && !liquidPreview) Modifier.border(
                    Workspace.SelectedBorderWidth,
                    Colors.WarmSelectedBorder,
                    Workspace.CategoryCellShape
                ) else Modifier
            )
            .clickable(source, indication = null, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp)
            .testTag("billio_primary_cat_${category.id}")
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "已选分类",
                tint = Colors.IconToneGoldInk,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(12.dp)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            CategoryIconView(
                iconKey = category.iconKey,
                slot = CategoryIconSlot.PRIMARY_GRID,
                categoryLabel = category.name,
                iconSizeOverride = 32.dp
            )
            Text(
                text = category.name,
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) Colors.WarmInk else Colors.WarmSecondaryInk,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SubCategoryNoneTile(
    selected: Boolean,
    onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .heightIn(min = 38.dp)
            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .clip(Workspace.ChipShape)
            .then(when {
                !selected -> Modifier
                liquidPreview -> Modifier.glassSelection(compact = true)
                else -> Modifier.background(Colors.WarmSelectedChip)
            })
            .then(
                if (selected && !liquidPreview) Modifier.border(
                    Workspace.SelectedBorderWidth,
                    Colors.WarmSelectedBorder,
                    Workspace.ChipShape
                ) else Modifier
            )
            .clickable(source, indication = null, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag("billio_sub_cat_none"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(if (selected) Colors.AccentYellow else Colors.WarmSoftSurface),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(if (selected) Colors.OnAccentYellow else Colors.WarmMutedInk)
            )
        }
        Text(
            text = "不选二级",
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Colors.WarmInk else Colors.WarmSecondaryInk,
            maxLines = 1
        )
    }
}

@Composable
private fun SubCategoryIconTile(
    sub: CategoryEntity,
    parentIconKey: String?,
    selected: Boolean,
    onClick: () -> Unit
) {
    val source = remember(sub.id) { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .heightIn(min = 38.dp)
            .widthIn(max = 180.dp)
            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .clip(Workspace.ChipShape)
            .then(when {
                !selected -> Modifier
                liquidPreview -> Modifier.glassSelection(compact = true)
                else -> Modifier.background(Colors.WarmSelectedChip)
            })
            .then(
                if (selected && !liquidPreview) Modifier.border(
                    Workspace.SelectedBorderWidth,
                    Colors.WarmSelectedBorder,
                    Workspace.ChipShape
                ) else Modifier
            )
            .clickable(source, indication = null, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag("billio_sub_cat_${sub.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        CategoryIconView(
            iconKey = sub.iconKey,
            slot = CategoryIconSlot.SUB_CATEGORY,
            categoryLabel = sub.name,
            parentIconKey = parentIconKey,
            iconSizeOverride = 22.dp
        )
        Text(
            text = sub.name,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Colors.WarmInk else Colors.WarmSecondaryInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
