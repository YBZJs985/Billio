package com.foldledger.app.ui.designpreview.redesign
import com.foldledger.app.ui.components.foldConcentricSelection

import androidx.compose.ui.platform.LocalDensity
import com.foldledger.app.ui.components.keypadPress
import com.foldledger.app.ui.components.LiquidGlassSegmentedControl
import com.foldledger.app.ui.components.CategoryLens
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.liquidPreview
import com.foldledger.app.ui.components.liquidKey
import com.foldledger.app.ui.components.liquidGesture
import com.foldledger.app.ui.components.rememberLiquidPress
import com.foldledger.app.ui.components.rememberPickerTick
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.key
import com.foldledger.app.ui.components.selectionMark
import com.foldledger.app.ui.components.sectionRule
import com.foldledger.app.ui.components.flHorizontalScrollEdgeEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import com.foldledger.app.core.designsystem.FoldLedgerActionTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldLedgerActionSurface
import com.foldledger.app.ui.components.foldTactilePress
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.designsystem.CategoryIconRegistry
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.FoldLedgerSegmentedPill
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon

internal val LocalEntryConfirmBoundsReporter = compositionLocalOf<((Rect) -> Unit)?> { null }
internal val LocalEntryConfirmHidden = compositionLocalOf { false }
internal val LocalHistoricalNoteStats =
    compositionLocalOf<List<com.foldledger.app.core.database.entity.NoteUsageStatEntity>> { emptyList() }

@Composable
fun RedesignTypeSegmentedPill(
    selectedType: TransactionType,
    onSelectType: (TransactionType) -> Unit = {},
    modifier: Modifier = Modifier,
    liquid: Boolean = false,
    transfer: Boolean = false,
    onTransfer: (() -> Unit)? = null,
    claim: Boolean = false,
    onClaim: (() -> Unit)? = null
) {
    val labels = buildList {
        add("支出")
        add("收入")
        if (onTransfer != null) add("转账")
        if (onClaim != null) add("报销")
    }
    val selected = when {
        transfer && onTransfer != null -> 2
        claim && onClaim != null -> labels.lastIndex
        selectedType == TransactionType.EXPENSE -> 0
        else -> 1
    }
    val select: (Int) -> Unit = { index ->
        if (index != selected) {
            if (index == labels.lastIndex && onClaim != null) onClaim()
            else if (index == 2) onTransfer?.invoke()
            else onSelectType(if (index == 0) TransactionType.EXPENSE else TransactionType.INCOME)
        }
    }
    val sized = modifier.width(when (labels.size) { 4 -> 232.dp; 3 -> 174.dp; else -> 112.dp })
    if (liquid && liquidPreview) {
        LiquidGlassSegmentedControl(options = labels, selectedIndex = selected, onSelect = select, modifier = sized, height = 36.dp)
    } else {
        FoldLedgerSegmentedPill(options = labels, selectedIndex = selected, onSelect = select, modifier = sized, height = 36.dp)
    }
}

internal fun entryRowHeightPx(available: Int, gap: Int, maximum: Int): Int =
    ((available - gap).coerceAtLeast(0) / 2).coerceAtMost(maximum)

/** Balance the last row without adding another row or squeezing touch targets. */
internal fun categoryColumns(count: Int, capacity: Int): Int {
    val limit = capacity.coerceAtLeast(1)
    if (count <= limit) return limit
    val rows = (count + limit - 1) / limit
    return ((count + rows - 1) / rows).coerceIn(1, limit)
}

@Composable
fun RedesignPrimaryCategoryGrid(
    categories: List<PreviewCategory>,
    selectedPrimaryId: Long,
    columns: Int,
    compact: Boolean,
    onSelectCategory: (PreviewCategory) -> Unit = {},
    modifier: Modifier = Modifier,
    rowHeight: androidx.compose.ui.unit.Dp? = null,
    gap: androidx.compose.ui.unit.Dp = if (compact) 4.dp else 8.dp
) {
    val fonts = LocalPreviewFontSet.current
    val safeColumns = if (rowHeight != null) columns else categoryColumns(categories.size, columns)
    val rows = categories.chunked(safeColumns)
    val labelRoom = with(LocalDensity.current) { 15.sp.toDp() } + if (compact) 7.dp else 11.dp
    val ringSize = minOf(if (compact) 36.dp else 48.dp, ((rowHeight ?: 80.dp) - labelRoom).coerceAtLeast(12.dp))

    val reduced = LocalReduceMotion.current
    val tick = rememberPickerTick()
    Box(modifier.fillMaxWidth()) {
        if (liquidPreview) key(categories.firstOrNull()?.id, safeColumns) {
            CategoryLens(categories.indexOfFirst { it.id == selectedPrimaryId }, safeColumns, rows.size, gap)
        }
        Column(
            modifier = if (liquidPreview) Modifier.fillMaxWidth().selectableGroup() else Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    rowItems.forEach { category ->
                        val selected = category.id == selectedPrimaryId
                        val catSource = remember(category.id) { MutableInteractionSource() }
                        val press = if (liquidPreview) key(category.id) { rememberLiquidPress() } else null
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .then(if (rowHeight != null) Modifier.height(rowHeight)
                                    else Modifier.heightIn(min = if (compact) 48.dp else 62.dp))
                                .then(if (press != null) Modifier.liquidGesture(press) else Modifier.foldTactilePress(catSource))
                                .clip(FoldLedgerWorkspaceTokens.CategoryCellShape)
                                .foldInteractionLayer(catSource)
                                .then(if (selected && !liquidPreview) Modifier.foldConcentricSelection(selected = true, shape = FoldLedgerWorkspaceTokens.CategoryCellShape, idle = Color.Transparent, compact = true) else Modifier)
                                .selectable(selected, catSource, indication = null, role = Role.Tab) {
                                    if (liquidPreview && !selected) tick()
                                    onSelectCategory(category)
                                }
                                .padding(vertical = if (compact) 2.dp else 3.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 3.dp, Alignment.CenterVertically)
                        ) {
                            Box(
                                modifier = Modifier.size(ringSize).then(
                                    if (press == null || reduced) Modifier else Modifier.graphicsLayer {
                                        val depth = press.depth.value
                                        scaleY = if (depth >= 0f) 1f - .10f * depth else (1f - depth * 1.05f).coerceAtMost(1.04f)
                                        scaleX = 1f + .05f * press.depth.value
                                    }
                                ),
                                contentAlignment = Alignment.Center
                            ) {
                                CategoryIconView(
                                    iconKey = category.iconKeyOverride ?: category.icon.name.lowercase(),
                                    slot = CategoryIconSlot.PRIMARY_GRID,
                                    iconSizeOverride = ringSize,
                                    categoryLabel = category.name,
                                    contentDescription = null
                                )
                            }
                            Text(
                                text = category.name,
                                style = TextStyle(
                                    fontFamily = fonts.sans,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    fontSize = 11.sp,
                                    color = if (selected) RedesignTokens.InkPrimary else RedesignTokens.InkSecondary
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    repeat(safeColumns - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
fun RedesignSubCategoryStrip(
    subCategories: List<String>,
    parentIconKey: String,
    selectedSubCategory: String?,
    subCategoryIconKeys: Map<String, String> = emptyMap(),
    onToggleSubCategory: (String?) -> Unit = {},
    modifier: Modifier = Modifier,
    parentName: String? = null
) {
    if (subCategories.isEmpty()) return
    val fonts = LocalPreviewFontSet.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .sectionRule(top = true)
            .padding(start = 5.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height(14.dp)
                    .clip(FoldLedgerWorkspaceTokens.PillShape)
                    .background(FoldLedgerColors.AccentYellow)
            )
            Text(
                text = parentName?.take(4) ?: "二级",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = FoldLedgerColors.WarmMutedInk
                ),
                maxLines = 1
            )
        }
        val scroll = rememberLazyListState()
        LazyRow(
            state = scroll,
            modifier = Modifier
                .weight(1f)
                .flHorizontalScrollEdgeEffect(scroll, fadeDistance = 18.dp)
                .testTag("redesign_sub_category_strip"),
            contentPadding = PaddingValues(vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(subCategories, key = { it }) { sub ->
                val selected = sub == selectedSubCategory
                val rawSubKey = subCategoryIconKeys[sub] ?: sub
                val subIconKey = CategoryIconRegistry.normalizeIconKey(rawKey = rawSubKey, categoryLabel = sub)
                val subSource = remember(sub) { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .foldTactilePress(subSource)
                        .clip(FoldLedgerWorkspaceTokens.ChipShape)
                        .foldInteractionLayer(subSource)
                        .selectionMark(selected)
                        .selectable(selected, subSource, indication = null, role = Role.Tab) {
                            onToggleSubCategory(if (selected) null else sub)
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    CategoryIconView(
                        iconKey = subIconKey,
                        slot = CategoryIconSlot.SUB_CATEGORY,
                        categoryLabel = sub,
                        contentDescription = null,
                        parentIconKey = parentIconKey
                    )
                    Text(
                        text = sub,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 11.5.sp,
                            color = if (selected) FoldLedgerColors.WarmInk else FoldLedgerColors.WarmSecondaryInk
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
internal fun RedesignEntryNote(
    categoryLabel: String,
    noteText: String,
    onNoteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val source = remember { MutableInteractionSource() }
    Column(
        modifier.testTag("redesign_note_field")
            .heightIn(min = 48.dp)
            .clip(FoldLedgerWorkspaceTokens.ControlShape)
            .foldInteractionLayer(source)
            .clickable(source, indication = null, role = Role.Button, onClick = onNoteClick)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
    ) {
        Text(categoryLabel, fontFamily = fonts.sans, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            color = RedesignTokens.InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(previewIcon(PreviewIconKey.NOTE), contentDescription = "填写备注",
                tint = RedesignTokens.InkSecondary, modifier = Modifier.size(13.dp))
            Text(noteText.ifBlank { "添加备注" }, fontFamily = fonts.sans, fontSize = 12.sp,
                color = RedesignTokens.InkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun RedesignNoteChips(
    noteText: String, frequentNotes: List<String>, onSelectChip: (String) -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    if (frequentNotes.isNotEmpty()) {
        val scroll = rememberLazyListState()
        LazyRow(
            state = scroll,
            modifier = Modifier.flHorizontalScrollEdgeEffect(scroll, fadeDistance = 22.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(frequentNotes.distinct(), key = { it }) { chip ->
                val active = chip == noteText
                val chipSource = remember(chip) { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .heightIn(min = FoldLedgerWorkspaceTokens.NoteChipMinHeight)
                        .widthIn(max = 160.dp)
                        .foldTactilePress(chipSource)
                        .clip(FoldLedgerWorkspaceTokens.ControlShape)
                        .background(com.foldledger.app.core.designsystem.GlassPalette.chip)
                        .foldInteractionLayer(chipSource)
                        .selectionMark(active)
                        .clickable(chipSource, indication = null, role = Role.Button) { onSelectChip(chip) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = chip,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 11.5.sp,
                            color = if (active) FoldLedgerColors.WarmInk else FoldLedgerColors.WarmSecondaryInk
                        ),
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun RedesignNumericKeypad(
    dateLabel: String,
    timeLabel: String? = null,
    keyHeight: Dp = 43.dp,
    rowSpacing: Dp = 6.dp,
    confirmEmphasized: Boolean = true,
    liquid: Boolean = false,
    onDigitTap: (String) -> Unit = {},
    onOperatorTap: (String) -> Unit = {},
    onBackspaceTap: () -> Unit = {},
    onDateTap: () -> Unit = {},
    onConfirmTap: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val rows = listOf(
        listOf("1", "2", "3", "DATE"),
        listOf("4", "5", "6", "+"),
        listOf("7", "8", "9", "-"),
        listOf(".", "0", "DEL", "OK")
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .sectionRule(top = true)
            .padding(top = 3.dp)
            .testTag("redesign_numeric_keypad"),
        verticalArrangement = Arrangement.spacedBy(rowSpacing)
    ) {
        rows.forEach { rowKeys ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowKeys.forEach { key ->
                    val isConfirm = key == "OK"
                    val isOp = key == "+" || key == "-" || key == "DATE"
                    val colors = when {
                        isConfirm && confirmEmphasized -> FoldLedgerActionTokens.Primary
                        isConfirm -> FoldLedgerActionTokens.KeypadOperator
                        isOp -> FoldLedgerActionTokens.KeypadOperator
                        else -> FoldLedgerActionTokens.Keypad
                    }

                    val click = {
                        when (key) {
                            "DATE" -> onDateTap()
                            "DEL" -> onBackspaceTap()
                            "OK" -> onConfirmTap()
                            "+", "-" -> onOperatorTap(key)
                            else -> onDigitTap(key)
                        }
                    }
                    val confirmReporter = LocalEntryConfirmBoundsReporter.current
                    val confirmHidden = LocalEntryConfirmHidden.current
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(keyHeight)
                            .let {
                                if (isConfirm) {
                                    it.onGloballyPositioned { coords ->
                                        confirmReporter?.invoke(coords.boundsInWindow())
                                    }.graphicsLayer {
                                        alpha = if (confirmHidden) 0f else 1f
                                    }
                                } else it
                            }
                            .then(if (liquid && liquidPreview) Modifier.liquidKey(isConfirm && confirmEmphasized, click)
                                else Modifier.keypadPress(colors, click))
                            .let { if (isConfirm) it.testTag("redesign_save_btn") else it },
                        contentAlignment = Alignment.Center
                    ) {
                        when (key) {
                            "DATE" -> {
                                val shortDate = dateLabel.substringAfter(' ').ifBlank { dateLabel }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(0.5.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = previewIcon(PreviewIconKey.CALENDAR),
                                            contentDescription = "日期",
                                            tint = RedesignTokens.InkPrimary,
                                            modifier = Modifier.size(12.5.dp)
                                        )
                                        Text(
                                            text = shortDate,
                                            style = TextStyle(
                                                fontFamily = fonts.numeric,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 10.5.sp,
                                                color = RedesignTokens.InkPrimary,
                                                fontFeatureSettings = "tnum"
                                            ),
                                            maxLines = 1
                                        )
                                    }
                                    if (!timeLabel.isNullOrBlank()) {
                                        Text(
                                            text = timeLabel,
                                            style = TextStyle(
                                                fontFamily = fonts.numeric,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 9.5.sp,
                                                color = RedesignTokens.InkSecondary,
                                                fontFeatureSettings = "tnum"
                                            ),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            "DEL" -> Icon(
                                imageVector = previewIcon(PreviewIconKey.BACKSPACE),
                                contentDescription = "退格",
                                tint = RedesignTokens.InkPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            "OK" -> Icon(
                                imageVector = previewIcon(PreviewIconKey.CHECK),
                                contentDescription = "保存",
                                tint = if (confirmEmphasized) FoldLedgerActionTokens.OnPrimary else RedesignTokens.InkPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                            else -> Text(
                                text = key,
                                style = TextStyle(
                                    fontFamily = fonts.numeric,
                                    fontWeight = if (isOp) FontWeight.Medium else FontWeight.SemiBold,
                                    fontSize = if (isOp) 22.sp else 21.sp,
                                    color = RedesignTokens.InkPrimary
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}
