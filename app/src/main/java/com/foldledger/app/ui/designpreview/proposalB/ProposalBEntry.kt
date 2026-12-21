package com.foldledger.app.ui.designpreview.proposalB

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewEntryDraft
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.PreviewSampleData
import com.foldledger.app.ui.designpreview.SplitAmountText
import com.foldledger.app.ui.designpreview.precisionSurface
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.tactileRecessed

@Composable
fun ProposalBOuterEntryScreen(
    draft: PreviewEntryDraft = PreviewSampleData.defaultDraft,
    categoryColumns: Int = 5,
    keyHeight: androidx.compose.ui.unit.Dp = 48.dp,
    fillFullHeight: Boolean = true,
    modifier: Modifier = Modifier
) {
    val categories = if (draft.type == TransactionType.EXPENSE) {
        PreviewSampleData.expenseCategories
    } else {
        PreviewSampleData.incomeCategories
    }
    val selectedCategory = categories.firstOrNull { it.id == draft.selectedPrimaryId } ?: categories.first()

    Column(
        modifier = modifier
            .then(
                if (fillFullHeight) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier.fillMaxWidth()
                }
            )
            .background(ProposalBTokens.Canvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("proposal_b_entry_root"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ProposalBEntryTopBar(draft = draft)
        ProposalBLcdAmountSlot(draft = draft, selectedCategory = selectedCategory)
        ProposalBCategoryMatrix(
            categories = categories,
            selectedId = selectedCategory.id,
            columns = categoryColumns
        )
        if (selectedCategory.subCategories.isNotEmpty()) {
            ProposalBSubCategoryRow(
                subCategories = selectedCategory.subCategories,
                selectedSub = draft.selectedSubCategory
            )
        }
        ProposalBNoteConsole(
            noteText = draft.noteText,
            suggestions = selectedCategory.frequentNotes
        )
        if (fillFullHeight) {
            Spacer(modifier = Modifier.weight(1f, fill = true))
        } else {
            Spacer(modifier = Modifier.height(4.dp))
        }
        ProposalBMechanicalKeypad(keyH = keyHeight)
    }
}

@Composable
private fun ProposalBEntryTopBar(draft: PreviewEntryDraft) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .height(32.dp)
                .tactileRecessed(
                    cornerRadius = 8.dp,
                    backgroundColor = ProposalBTokens.SurfaceRecessed,
                    topInnerShadowColor = ProposalBTokens.InnerShadow,
                    bottomInnerHighlightColor = ProposalBTokens.TopBevel,
                    borderColor = ProposalBTokens.Border
                )
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            listOf(
                TransactionType.EXPENSE to "支出",
                TransactionType.INCOME to "收入"
            ).forEach { (type, label) ->
                val selected = draft.type == type
                Row(
                    modifier = Modifier
                        .height(26.dp)
                        .then(
                            if (selected) {
                                Modifier.background(ProposalBTokens.DarkActiveBlock, RoundedCornerShape(6.dp))
                            } else {
                                Modifier
                            }
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .height(11.dp)
                                .background(ProposalBTokens.AccentOrange, RoundedCornerShape(1.dp))
                        )
                    }
                    Text(
                        text = label,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 12.sp,
                            color = if (selected) ProposalBTokens.InkOnDark else ProposalBTokens.InkSecondary
                        )
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .height(30.dp)
                    .precisionSurface(
                        cornerRadius = 7.dp,
                        backgroundColor = ProposalBTokens.Surface,
                        borderColor = ProposalBTokens.Border,
                        topBevelHighlightColor = ProposalBTokens.TopBevel,
                        shadowColor = ProposalBTokens.Shadow,
                        elevationDp = 1.dp
                    )
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.CALENDAR),
                    contentDescription = "日期",
                    tint = ProposalBTokens.InkSecondary,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = draft.dateLabel,
                    style = TextStyle(
                        fontFamily = fonts.numeric,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.5.sp,
                        fontFeatureSettings = "tnum",
                        color = ProposalBTokens.InkPrimary
                    )
                )
            }

            Box(
                modifier = Modifier
                    .size(30.dp)
                    .precisionSurface(
                        cornerRadius = 7.dp,
                        backgroundColor = ProposalBTokens.Surface,
                        borderColor = ProposalBTokens.Border,
                        topBevelHighlightColor = ProposalBTokens.TopBevel,
                        shadowColor = ProposalBTokens.Shadow,
                        elevationDp = 1.dp
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.CLOSE),
                    contentDescription = "关闭",
                    tint = ProposalBTokens.InkSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun ProposalBLcdAmountSlot(
    draft: PreviewEntryDraft,
    selectedCategory: PreviewCategory
) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .tactileRecessed(
                cornerRadius = 10.dp,
                backgroundColor = ProposalBTokens.SurfaceRecessed,
                topInnerShadowColor = ProposalBTokens.InnerShadow,
                bottomInnerHighlightColor = ProposalBTokens.TopBevel,
                borderColor = ProposalBTokens.Border
            )
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = previewIcon(selectedCategory.icon),
                contentDescription = selectedCategory.name,
                tint = ProposalBTokens.InkPrimary,
                modifier = Modifier.size(15.dp)
            )
            val path = if (draft.selectedSubCategory != null) {
                "${selectedCategory.name} / ${draft.selectedSubCategory}"
            } else {
                selectedCategory.name
            }
            Text(
                text = path,
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.5.sp,
                    color = ProposalBTokens.InkPrimary
                )
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            SplitAmountText(
                symbol = "¥ ",
                amountText = draft.amountDisplay,
                symbolStyle = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    color = ProposalBTokens.InkSecondary
                ),
                intStyle = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.Bold,
                    fontSize = 27.sp,
                    color = ProposalBTokens.InkPrimary
                ),
                decStyle = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp,
                    color = ProposalBTokens.InkPrimary
                )
            )
            Spacer(modifier = Modifier.width(3.dp))
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(22.dp)
                    .background(ProposalBTokens.AccentOrange)
            )
        }
    }
}

@Composable
private fun ProposalBCategoryMatrix(
    categories: List<PreviewCategory>,
    selectedId: Long,
    columns: Int = 5
) {
    val fonts = LocalPreviewFontSet.current
    val rows = categories.chunked(columns.coerceAtLeast(1))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rowItems.forEach { cat ->
                    val selected = cat.id == selectedId
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .then(
                                if (selected) {
                                    Modifier.precisionSurface(
                                        cornerRadius = 8.dp,
                                        backgroundColor = ProposalBTokens.DarkActiveBlock,
                                        borderColor = ProposalBTokens.DarkActiveBlock,
                                        topBevelHighlightColor = ProposalBTokens.TopBevel.copy(alpha = 0.15f),
                                        shadowColor = ProposalBTokens.Shadow,
                                        elevationDp = 1.5.dp
                                    )
                                } else {
                                    Modifier.precisionSurface(
                                        cornerRadius = 8.dp,
                                        backgroundColor = ProposalBTokens.Surface,
                                        borderColor = ProposalBTokens.Border,
                                        topBevelHighlightColor = ProposalBTokens.TopBevel,
                                        shadowColor = ProposalBTokens.Shadow,
                                        elevationDp = 1.dp
                                    )
                                }
                            )
                            .padding(horizontal = 4.dp, vertical = 5.dp)
                    ) {
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(1.dp)
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(ProposalBTokens.AccentOrange)
                            )
                        }
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = previewIcon(cat.icon),
                                contentDescription = cat.name,
                                tint = if (selected) ProposalBTokens.InkOnDark else ProposalBTokens.InkPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = cat.name,
                                style = TextStyle(
                                    fontFamily = fonts.sans,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    fontSize = 10.sp,
                                    color = if (selected) ProposalBTokens.InkOnDark else ProposalBTokens.InkSecondary
                                )
                            )
                        }
                    }
                }
                repeat(columns.coerceAtLeast(1) - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ProposalBSubCategoryRow(
    subCategories: List<String>,
    selectedSub: String?
) {
    val fonts = LocalPreviewFontSet.current
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(subCategories) { sub ->
            val selected = sub == selectedSub
            Box(
                modifier = Modifier
                    .height(28.dp)
                    .background(
                        color = if (selected) ProposalBTokens.Surface else ProposalBTokens.SurfaceStrip,
                        shape = RoundedCornerShape(6.dp)
                    )
                    .border(
                        width = if (selected) 1.dp else 0.75.dp,
                        color = if (selected) ProposalBTokens.AccentOrange else ProposalBTokens.Border,
                        shape = RoundedCornerShape(6.dp)
                    )
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = sub,
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 11.5.sp,
                        color = if (selected) ProposalBTokens.AccentOrange else ProposalBTokens.InkSecondary
                    )
                )
            }
        }
    }
}

@Composable
private fun ProposalBNoteConsole(
    noteText: String,
    suggestions: List<String>
) {
    val fonts = LocalPreviewFontSet.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .precisionSurface(
                    cornerRadius = 8.dp,
                    backgroundColor = ProposalBTokens.Surface,
                    borderColor = ProposalBTokens.Border,
                    topBevelHighlightColor = ProposalBTokens.TopBevel,
                    shadowColor = ProposalBTokens.Shadow,
                    elevationDp = 0.5.dp
                )
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = previewIcon(PreviewIconKey.NOTE),
                contentDescription = "备注",
                tint = ProposalBTokens.InkSecondary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = noteText.ifEmpty { "输入备注" },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontSize = 12.sp,
                    color = if (noteText.isNotEmpty()) ProposalBTokens.InkPrimary else ProposalBTokens.InkMuted
                )
            )
            Icon(
                imageVector = previewIcon(PreviewIconKey.KEYBOARD_HIDE),
                contentDescription = "切换键盘",
                tint = ProposalBTokens.InkMuted,
                modifier = Modifier.size(14.dp)
            )
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(end = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(suggestions) { item ->
                    val isSelected = item == noteText
                    Box(
                        modifier = Modifier
                            .height(24.dp)
                            .background(
                                color = if (isSelected) ProposalBTokens.AccentOrangeSoft else ProposalBTokens.SurfaceStrip,
                                shape = RoundedCornerShape(5.dp)
                            )
                            .border(
                                width = 0.75.dp,
                                color = if (isSelected) ProposalBTokens.AccentOrange.copy(alpha = 0.45f) else ProposalBTokens.Border,
                                shape = RoundedCornerShape(5.dp)
                            )
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = item,
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                                fontSize = 11.sp,
                                color = if (isSelected) ProposalBTokens.AccentOrange else ProposalBTokens.InkSecondary
                            )
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(18.dp)
                    .height(26.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.horizontalGradient(
                            colors = listOf(
                                androidx.compose.ui.graphics.Color.Transparent,
                                ProposalBTokens.Canvas
                            )
                        )
                    )
            )
        }
    }
}

@Composable
private fun ProposalBMechanicalKeypad(
    keyH: androidx.compose.ui.unit.Dp = 48.dp
) {
    val fonts = LocalPreviewFontSet.current
    val gap = 4.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ProposalBTokens.SurfaceRecessed, RoundedCornerShape(10.dp))
            .border(0.75.dp, ProposalBTokens.Border, RoundedCornerShape(10.dp))
            .padding(5.dp)
            .height(keyH * 4 + gap * 3),
        horizontalArrangement = Arrangement.spacedBy(gap)
    ) {
        Column(
            modifier = Modifier.weight(3f),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            val rows = listOf(
                listOf("7", "8", "9"),
                listOf("4", "5", "6"),
                listOf("1", "2", "3"),
                listOf(".", "0", "BACK")
            )
            rows.forEach { rowKeys ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    rowKeys.forEach { key ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(keyH)
                                .precisionSurface(
                                    cornerRadius = 6.dp,
                                    backgroundColor = ProposalBTokens.SurfaceKey,
                                    borderColor = ProposalBTokens.Border,
                                    topBevelHighlightColor = ProposalBTokens.TopBevel,
                                    shadowColor = ProposalBTokens.Shadow,
                                    elevationDp = 1.dp
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (key == "BACK") {
                                Icon(
                                    imageVector = previewIcon(PreviewIconKey.BACKSPACE),
                                    contentDescription = "退格",
                                    tint = ProposalBTokens.InkPrimary,
                                    modifier = Modifier.size(17.dp)
                                )
                            } else {
                                Text(
                                    text = key,
                                    style = TextStyle(
                                        fontFamily = fonts.numeric,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 18.5.sp,
                                        fontFeatureSettings = "tnum",
                                        color = ProposalBTokens.InkPrimary
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1.05f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            listOf("+", "-").forEach { op ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(keyH)
                        .precisionSurface(
                            cornerRadius = 6.dp,
                            backgroundColor = ProposalBTokens.SurfaceOpKey,
                            borderColor = ProposalBTokens.Border,
                            topBevelHighlightColor = ProposalBTokens.TopBevel,
                            shadowColor = ProposalBTokens.Shadow,
                            elevationDp = 1.dp
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = op,
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 19.sp,
                            color = ProposalBTokens.InkPrimary
                        )
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .precisionSurface(
                        cornerRadius = 7.dp,
                        backgroundColor = ProposalBTokens.AccentOrange,
                        borderColor = ProposalBTokens.AccentOrange,
                        topBevelHighlightColor = ProposalBTokens.TopBevel.copy(alpha = 0.35f),
                        shadowColor = ProposalBTokens.Shadow,
                        elevationDp = 1.5.dp
                    )
                    .testTag("proposal_b_save_btn"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.CHECK),
                    contentDescription = "确认",
                    tint = ProposalBTokens.InkOnDark,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "确认",
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = ProposalBTokens.InkOnDark
                    )
                )
            }
        }
    }
}
