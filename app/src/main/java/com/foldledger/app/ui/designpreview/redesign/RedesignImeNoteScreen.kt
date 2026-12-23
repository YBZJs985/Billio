package com.foldledger.app.ui.designpreview.redesign

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldLedgerCard
import com.foldledger.app.ui.components.selectionMark
import com.foldledger.app.ui.components.foldLedgerActionSurface
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.adaptive.DisplayCutoutInfo
import com.foldledger.app.core.adaptive.ImeAdaptiveSpec
import com.foldledger.app.core.adaptive.LocalDisplayCutoutInfo
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.adaptive.calculateTopHeaderCutoutClearance
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewEntryDraft
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.PreviewSampleData
import com.foldledger.app.ui.designpreview.previewIcon

/**
 * M1.1R.1 系统输入法（IME）自适应备注输入界面：
 * - 顶部控制条紧贴可用视口上方（消除多余顶部留白），下方备注编辑卡与推荐词区合理填充剩余高度；
 * - 备注推荐优先匹配二级分类词频，未选或不足时回退一级分类；
 * - 实机态（!showSimulatedImeRegion）通过 BasicTextField 真实拉起系统输入法并由根容器单点消费 imePadding；
 * - 返回数字键盘或完成仅更新草稿，绝不意外提交账单。
 */
@Composable
fun RedesignImeNoteScreen(
    imeSpec: ImeAdaptiveSpec,
    draft: PreviewEntryDraft = PreviewSampleData.defaultDraft,
    expenseCategories: List<PreviewCategory> = PreviewSampleData.expenseCategories,
    incomeCategories: List<PreviewCategory> = PreviewSampleData.incomeCategories,
    noteSuggestionsOverride: List<String>? = null,
    historicalNoteStats: List<com.foldledger.app.core.database.entity.NoteUsageStatEntity> = emptyList(),
    cutoutInfo: DisplayCutoutInfo = LocalDisplayCutoutInfo.current,
    showSimulatedImeRegion: Boolean = false,
    onNoteChange: (String) -> Unit = {},
    onApplyRecommendedCategory: ((primaryId: Long, subCategoryName: String?, subCategoryId: Long?) -> Unit)? = null,
    onBackToKeypad: (String) -> Unit = {},
    onDoneClick: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val density = LocalDensity.current
    val statusTopDp = with(density) { WindowInsets.statusBars.getTop(density).toDp().value }
    val effectiveBaseTopDp = if (cutoutInfo.isContainerLocal) 0f else statusTopDp
    val safeExpenseCategories = expenseCategories.ifEmpty { PreviewSampleData.expenseCategories }
    val safeIncomeCategories = incomeCategories.ifEmpty { PreviewSampleData.incomeCategories }
    val categories = if (draft.type == TransactionType.EXPENSE) {
        safeExpenseCategories
    } else {
        safeIncomeCategories
    }
    val selectedCategory = categories.firstOrNull { it.id == draft.selectedPrimaryId } ?: categories.first()
    // 仅在切换编辑会话时初始化本地文本与选区，防止输入过程中异步回推打断中文 IME 组合状态
    var noteFieldValue by remember(draft.editingTransactionId) {
        mutableStateOf(
            TextFieldValue(
                text = draft.noteText,
                selection = TextRange(draft.noteText.length)
            )
        )
    }
    val noteText = noteFieldValue.text
    val categoryRecommendations = remember(noteText, categories, historicalNoteStats, context) {
        if (onApplyRecommendedCategory == null && noteText.isBlank()) emptyList()
        else com.foldledger.app.core.data.NoteCategoryRecommender.recommend(
            context = context,
            noteText = noteText,
            categories = categories,
            historicalStats = historicalNoteStats,
            limit = 3
        )
    }
    val resolvedSuggestions = remember(selectedCategory.id, draft.selectedSubCategory, noteSuggestionsOverride) {
        val override = noteSuggestionsOverride?.filter { it.isNotBlank() }.orEmpty()
        if (noteSuggestionsOverride != null) {
            if (override.isNotEmpty()) override else selectedCategory.frequentNotes
        } else {
            PreviewSampleData.resolveFrequentNotes(selectedCategory, draft.selectedSubCategory)
        }
    }

    fun updateFieldValue(next: TextFieldValue) {
        val prevText = noteFieldValue.text
        noteFieldValue = next
        if (next.text != prevText) {
            onNoteChange(next.text)
        }
    }

    fun applyProgrammaticNote(text: String) {
        noteFieldValue = TextFieldValue(text = text, selection = TextRange(text.length))
        onNoteChange(text)
    }

    val headerClearance = calculateTopHeaderCutoutClearance(
        cutoutInfo = cutoutInfo,
        slotLeftDp = 0f,
        slotRightDp = imeSpec.baseLayoutSpec.windowWidthDp.toFloat(),
        slotTopDp = effectiveBaseTopDp,
        slotHeightDp = 52f
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(RedesignTokens.CanvasBg)
            .then(
                if (!showSimulatedImeRegion) {
                    Modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                } else {
                    Modifier
                }
            )
            .testTag("redesign_ime_root")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp + headerClearance.topDp.dp,
                    bottom = 10.dp
                ),
            verticalArrangement = Arrangement.spacedBy(if (imeSpec.isUltraTightVerticalSpace) 6.dp else 10.dp)
        ) {
            ImeTopUtilityBar(
                draft = draft,
                headerClearance = headerClearance,
                onBackToKeypad = { onBackToKeypad(noteText) }
            )

            if (!draft.transfer && imeSpec.shouldUseHorizontalImeSplit) {
                RedesignHorizontalImeLayout(
                    imeSpec = imeSpec,
                    draft = draft,
                    category = selectedCategory,
                    noteFieldValue = noteFieldValue,
                    suggestions = if (draft.transfer) emptyList() else resolvedSuggestions,
                    categoryRecommendations = if (draft.transfer) emptyList() else categoryRecommendations,
                    onApplyRecommendedCategory = onApplyRecommendedCategory,
                    useLiveTextField = !showSimulatedImeRegion,
                    onFieldValueChange = ::updateFieldValue,
                    onChipSelect = ::applyProgrammaticNote,
                    onDone = { onDoneClick(noteText) },
                    modifier = Modifier.weight(1f)
                )
            } else {
                RedesignVerticalImeLayout(
                    imeSpec = imeSpec,
                    draft = draft,
                    category = selectedCategory,
                    noteFieldValue = noteFieldValue,
                    suggestions = if (draft.transfer) emptyList() else resolvedSuggestions,
                    categoryRecommendations = if (draft.transfer) emptyList() else categoryRecommendations,
                    onApplyRecommendedCategory = onApplyRecommendedCategory,
                    useLiveTextField = !showSimulatedImeRegion,
                    onFieldValueChange = ::updateFieldValue,
                    onChipSelect = ::applyProgrammaticNote,
                    onDone = { onDoneClick(noteText) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (showSimulatedImeRegion && imeSpec.imeBottomDp > 0) {
            MinimalImeKeyboardBackdrop(imeHeightDp = imeSpec.imeBottomDp)
        }
    }
}

@Composable
private fun ImeTopUtilityBar(
    draft: PreviewEntryDraft,
    headerClearance: LocalizedCutoutClearance,
    onBackToKeypad: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = headerClearance.startDp.dp,
                end = headerClearance.endDp.dp
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val backSource = remember { MutableInteractionSource() }
        Row(
            modifier = Modifier
                .clip(FoldLedgerWorkspaceTokens.ControlShape)
                .foldInteractionLayer(backSource)
                .clickable(backSource, indication = null, onClick = onBackToKeypad)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = previewIcon(PreviewIconKey.CHEVRON_LEFT),
                contentDescription = null,
                tint = RedesignTokens.InkPrimary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "数字键盘",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = RedesignTokens.InkPrimary
                )
            )
        }

        Row(
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (draft.transfer) "转账" else if (draft.claim) "报销" else if (draft.type == TransactionType.EXPENSE) "支出" else "收入",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    color = RedesignTokens.InkSecondary
                )
            )
            Text(
                text = draft.dateLabel,
                style = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    color = RedesignTokens.InkMuted,
                    fontFeatureSettings = "tnum"
                )
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RedesignHorizontalImeLayout(
    imeSpec: ImeAdaptiveSpec,
    draft: PreviewEntryDraft,
    category: PreviewCategory,
    noteFieldValue: TextFieldValue,
    suggestions: List<String>,
    categoryRecommendations: List<com.foldledger.app.core.data.NoteCategoryRecommendation> = emptyList(),
    onApplyRecommendedCategory: ((Long, String?, Long?) -> Unit)? = null,
    useLiveTextField: Boolean,
    onFieldValueChange: (TextFieldValue) -> Unit,
    onChipSelect: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val noteText = noteFieldValue.text
    val suggestionTitle = if (draft.selectedSubCategory != null) {
        "${draft.selectedSubCategory} · 常用备注"
    } else {
        "${category.name} · 常用备注"
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .testTag("ime_horizontal_split"),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1.05f)
                .fillMaxHeight()
                .foldLedgerCard()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ImeSummaryHeader(draft = draft.copy(noteText = noteText), category = category)
                ImeNoteInputBox(
                    noteFieldValue = noteFieldValue,
                    useLiveTextField = useLiveTextField,
                    minHeightDp = 52,
                    onFieldValueChange = onFieldValueChange,
                    onClearClick = { onChipSelect("") },
                    onDone = onDone
                )
                if (categoryRecommendations.isNotEmpty() && onApplyRecommendedCategory != null) {
                    ImeRecommendedCategoriesBar(
                        draft = draft,
                        recommendations = categoryRecommendations,
                        onSelect = onApplyRecommendedCategory
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                ImeDoneButton(onClick = onDone)
            }
        }

        Column(
            modifier = Modifier
                .weight(0.95f)
                .fillMaxHeight()
                .foldLedgerCard()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val parentKey = category.iconKeyOverride ?: category.icon.name.lowercase()
                CategoryIconView(
                    iconKey = draft.selectedSubCategory ?: parentKey,
                    slot = CategoryIconSlot.COMPACT_CONTEXT,
                    categoryLabel = draft.selectedSubCategory ?: category.name,
                    parentIconKey = parentKey
                )
                Text(
                    text = suggestionTitle,
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = RedesignTokens.InkSecondary
                    )
                )
            }

            val limit = imeSpec.maxNoteChipRows * 3
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ime_note_suggestions"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    suggestions.take(limit).forEach { chip ->
                        ImeSuggestionChip(
                            text = chip,
                            selected = chip == noteText,
                            onClick = { onChipSelect(chip) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RedesignVerticalImeLayout(
    imeSpec: ImeAdaptiveSpec,
    draft: PreviewEntryDraft,
    category: PreviewCategory,
    noteFieldValue: TextFieldValue,
    suggestions: List<String>,
    categoryRecommendations: List<com.foldledger.app.core.data.NoteCategoryRecommendation> = emptyList(),
    onApplyRecommendedCategory: ((Long, String?, Long?) -> Unit)? = null,
    useLiveTextField: Boolean,
    onFieldValueChange: (TextFieldValue) -> Unit,
    onChipSelect: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val noteText = noteFieldValue.text
    val compactVertical = imeSpec.isTightVerticalSpace || imeSpec.isUltraTightVerticalSpace
    val suggestionTitle = if (draft.selectedSubCategory != null) {
        "${draft.selectedSubCategory} · 常用备注"
    } else {
        "${category.name} · 常用备注"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .foldLedgerCard()
            .padding(if (compactVertical) 10.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(if (compactVertical) 5.dp else 12.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(if (compactVertical) 5.dp else 12.dp)
        ) {
            ImeSummaryHeader(draft = draft.copy(noteText = noteText), category = category)

            ImeNoteInputBox(
                noteFieldValue = noteFieldValue,
                useLiveTextField = useLiveTextField,
                minHeightDp = if (compactVertical) 42 else 58,
                onFieldValueChange = onFieldValueChange,
                onClearClick = { onChipSelect("") },
                onDone = onDone
            )

            if (categoryRecommendations.isNotEmpty() && onApplyRecommendedCategory != null) {
                ImeRecommendedCategoriesBar(
                    draft = draft,
                    recommendations = categoryRecommendations,
                    onSelect = onApplyRecommendedCategory
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(if (compactVertical) 4.dp else 8.dp)) {
                if (!compactVertical && suggestions.isNotEmpty()) Text(
                    text = suggestionTitle,
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.5.sp,
                        color = RedesignTokens.InkSecondary
                    )
                )
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ime_note_suggestions"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compactVertical) 5.dp else 8.dp),
                    maxLines = imeSpec.maxNoteChipRows
                ) {
                    suggestions.forEach { chip ->
                        ImeSuggestionChip(
                            text = chip,
                            selected = chip == noteText,
                            compact = compactVertical,
                            onClick = { onChipSelect(chip) }
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ImeDoneButton(
                compact = compactVertical,
                onClick = onDone
            )
        }
    }
}

@Composable
private fun ImeSummaryHeader(
    draft: PreviewEntryDraft,
    category: PreviewCategory
) {
    val fonts = LocalPreviewFontSet.current
    val label = if (draft.transfer) "账户转账" else if (draft.selectedSubCategory != null) {
        "${category.name} · ${draft.selectedSubCategory}"
    } else {
        category.name
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ime_note_summary"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!draft.transfer) com.foldledger.app.ui.ledger.DraftBadge(draft, category)
            Text(
                text = label,
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                    color = RedesignTokens.InkPrimary
                ),
                maxLines = 1
            )
        }
        Text(
            text = "¥${draft.amountDisplay}",
            style = TextStyle(
                fontFamily = fonts.numeric,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = RedesignTokens.InkPrimary,
                fontFeatureSettings = "tnum"
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun ImeNoteInputBox(
    noteFieldValue: TextFieldValue,
    useLiveTextField: Boolean,
    minHeightDp: Int = 52,
    onFieldValueChange: (TextFieldValue) -> Unit,
    onClearClick: () -> Unit,
    onDone: () -> Unit
) {
    val noteText = noteFieldValue.text
    val fonts = LocalPreviewFontSet.current
    val focusRequester = remember { FocusRequester() }
    if (useLiveTextField) {
        LaunchedEffect(Unit) {
            focusRequester.requestFocus()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeightDp.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(RedesignTokens.SoftRecessedBg)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag("ime_note_input"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = previewIcon(PreviewIconKey.NOTE),
                contentDescription = null,
                tint = RedesignTokens.InkMuted,
                modifier = Modifier.size(16.dp)
            )
            if (useLiveTextField) {
                Box(modifier = Modifier.weight(1f)) {
                    if (noteText.isEmpty()) {
                        Text(
                            text = "输入备注",
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontWeight = FontWeight.Normal,
                                fontSize = 15.sp,
                                color = RedesignTokens.InkMuted
                            )
                        )
                    }
                    BasicTextField(
                        value = noteFieldValue,
                        onValueChange = onFieldValueChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                            color = RedesignTokens.InkPrimary
                        ),
                        cursorBrush = SolidColor(RedesignTokens.AccentYellow),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { onDone() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }
            } else {
                Text(
                    text = noteText.ifBlank { "输入备注" },
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = if (noteText.isBlank()) FontWeight.Normal else FontWeight.Medium,
                        fontSize = 15.sp,
                        color = if (noteText.isBlank()) RedesignTokens.InkMuted else RedesignTokens.InkPrimary
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(17.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(RedesignTokens.AccentYellow)
                )
            }
        }
        if (noteText.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onClearClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.CLOSE),
                    contentDescription = "清空备注",
                    tint = RedesignTokens.InkMuted,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImeRecommendedCategoriesBar(
    draft: PreviewEntryDraft,
    recommendations: List<com.foldledger.app.core.data.NoteCategoryRecommendation>,
    onSelect: (primaryId: Long, subCategoryName: String?, subCategoryId: Long?) -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ime_recommended_categories"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            recommendations.forEach { rec ->
                val isCurrent = draft.selectedPrimaryId == rec.primaryId &&
                    draft.selectedSubCategory == rec.subCategoryName
                val chipSource = remember(rec.primaryId, rec.subCategoryName) { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .clip(FoldLedgerWorkspaceTokens.ControlShape)
                        .selectionMark(isCurrent)
                        .foldInteractionLayer(chipSource)
                        .clickable(
                            interactionSource = chipSource,
                            indication = null,
                            role = Role.Button
                        ) {
                            onSelect(rec.primaryId, rec.subCategoryName, rec.subCategoryId)
                        }
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CategoryIconView(
                        iconKey = rec.iconKey,
                        slot = CategoryIconSlot.COMPACT_CONTEXT,
                        categoryLabel = rec.subCategoryName ?: rec.primaryName,
                        iconSizeOverride = 18.dp
                    )
                    Text(
                        text = rec.displayLabel,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = if (isCurrent) RedesignTokens.InkPrimary else RedesignTokens.InkSecondary
                        ),
                        maxLines = 1
                    )
                    if (isCurrent) {
                        Icon(
                            imageVector = previewIcon(PreviewIconKey.CHECK),
                            contentDescription = null,
                            tint = RedesignTokens.InkPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ImeSuggestionChip(
    text: String,
    selected: Boolean,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    val chipSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .clip(FoldLedgerWorkspaceTokens.ControlShape)
            .background(com.foldledger.app.core.designsystem.GlassPalette.panel)
            .selectionMark(selected)
            .foldInteractionLayer(chipSource)
            .clickable(chipSource, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (compact) 10.dp else 12.dp, vertical = if (compact) 5.dp else 7.dp)
    ) {
        Text(
            text = text,
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = if (compact) 12.sp else 12.5.sp,
                color = if (selected) RedesignTokens.InkPrimary else RedesignTokens.InkSecondary
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun ImeDoneButton(
    compact: Boolean = false,
    onClick: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    Box(
        modifier = Modifier
            .height(if (compact) 40.dp else 44.dp)
            .foldLedgerActionSurface(onClick, shape = RoundedCornerShape(15.dp))
            .padding(horizontal = 20.dp)
            .testTag("ime_note_done_btn"),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = previewIcon(PreviewIconKey.CHECK),
                contentDescription = null,
                tint = RedesignTokens.OnAccentYellow,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "完成",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = RedesignTokens.OnAccentYellow
                )
            )
        }
    }
}

@Composable
private fun MinimalImeKeyboardBackdrop(imeHeightDp: Int) {
    val fonts = LocalPreviewFontSet.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(imeHeightDp.dp)
            .background(RedesignTokens.ImeTrayBg)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "系统输入法（IME）",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    color = RedesignTokens.InkSecondary
                )
            )
            Icon(
                imageVector = previewIcon(PreviewIconKey.KEYBOARD_HIDE),
                contentDescription = "收起键盘",
                tint = RedesignTokens.InkSecondary,
                modifier = Modifier.size(15.dp)
            )
        }

        val rows = listOf(
            listOf("，", "ABC", "DEF", "⌫"),
            listOf("。", "GHI", "JKL", "MNO"),
            listOf("123", "PQRS", "TUV", "WXYZ"),
            listOf("符号", "空格", "中/英", "确认")
        )
        Column(
            modifier = Modifier.weight(1f).padding(top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            rows.forEach { row ->
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    row.forEach { key ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(9.dp))
                                .background(RedesignTokens.ImeKeyBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = key,
                                style = TextStyle(
                                    fontFamily = fonts.sans,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    color = RedesignTokens.InkSecondary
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
