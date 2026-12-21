package com.foldledger.app.ui.designpreview.proposalC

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
import com.foldledger.app.ui.designpreview.previewIcon

@Composable
fun ProposalCOuterEntryScreen(
    draft: PreviewEntryDraft = PreviewSampleData.defaultDraft,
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
            .fillMaxSize()
            .background(ProposalCTokens.PaperWhite)
            .verticalScroll(rememberScrollState())
            .testTag("proposal_c_entry_root")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            ProposalCEntryTopBar(draft = draft)
            ProposalCPaperAmountLine(draft = draft, selectedCategory = selectedCategory)
            ProposalCSealCategoryGrid(categories = categories, selectedId = selectedCategory.id)
            if (selectedCategory.subCategories.isNotEmpty()) {
                ProposalCHempSubStrip(
                    subCategories = selectedCategory.subCategories,
                    selectedSub = draft.selectedSubCategory
                )
            }
            ProposalCNoteAndBookmarks(
                noteText = draft.noteText,
                suggestions = selectedCategory.frequentNotes
            )
        }

        // 下半区淡麻纸细线网格键盘，贴底自然铺开
        Spacer(modifier = Modifier.weight(1f, fill = true))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.75.dp)
                .background(ProposalCTokens.GridLine)
        )
        ProposalCPaperGridKeypad(
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun ProposalCEntryTopBar(draft: PreviewEntryDraft) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 下划线墨迹切换
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf(
                TransactionType.EXPENSE to "支出",
                TransactionType.INCOME to "收入"
            ).forEach { (type, label) ->
                val selected = draft.type == type
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = label,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 13.5.sp,
                            color = if (selected) ProposalCTokens.DeepTeal else ProposalCTokens.InkSecondary
                        )
                    )
                    Box(
                        modifier = Modifier
                            .width(22.dp)
                            .height(2.dp)
                            .background(if (selected) ProposalCTokens.DeepTeal else ProposalCTokens.PaperWhite)
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .background(ProposalCTokens.HempPaper, RoundedCornerShape(6.dp))
                    .border(0.75.dp, ProposalCTokens.PencilLine, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.CALENDAR),
                    contentDescription = "日期",
                    tint = ProposalCTokens.InkSecondary,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = draft.dateLabel,
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.5.sp,
                        color = ProposalCTokens.InkBlack
                    )
                )
            }

            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(ProposalCTokens.HempPaperSoft, CircleShape)
                    .border(0.75.dp, ProposalCTokens.PencilLine, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.CLOSE),
                    contentDescription = "关闭",
                    tint = ProposalCTokens.InkSecondary,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
private fun ProposalCPaperAmountLine(
    draft: PreviewEntryDraft,
    selectedCategory: PreviewCategory
) {
    val fonts = LocalPreviewFontSet.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(ProposalCTokens.DeepTealSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = previewIcon(selectedCategory.icon),
                        contentDescription = selectedCategory.name,
                        tint = ProposalCTokens.DeepTeal,
                        modifier = Modifier.size(15.dp)
                    )
                }
                val label = if (draft.selectedSubCategory != null) {
                    "${selectedCategory.name} · ${draft.selectedSubCategory}"
                } else {
                    selectedCategory.name
                }
                Text(
                    text = label,
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = ProposalCTokens.InkBlack
                    )
                )
            }

            SplitAmountText(
                symbol = "¥ ",
                amountText = draft.amountDisplay,
                symbolStyle = TextStyle(
                    fontFamily = fonts.serif,
                    fontSize = 16.sp,
                    color = ProposalCTokens.InkSecondary
                ),
                intStyle = TextStyle(
                    fontFamily = fonts.serif,
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                    color = ProposalCTokens.InkBlack
                ),
                decStyle = TextStyle(
                    fontFamily = fonts.serif,
                    fontWeight = FontWeight.Normal,
                    fontSize = 18.sp,
                    color = ProposalCTokens.InkSecondary
                )
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(ProposalCTokens.InkBlack.copy(alpha = 0.22f))
        )
    }
}

@Composable
private fun ProposalCSealCategoryGrid(
    categories: List<PreviewCategory>,
    selectedId: Long
) {
    val fonts = LocalPreviewFontSet.current
    val rows = categories.chunked(5)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rowItems.forEach { cat ->
                    val selected = cat.id == selectedId
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .then(
                                    if (selected) {
                                        Modifier
                                            .background(ProposalCTokens.DeepTeal, RoundedCornerShape(10.dp))
                                            .border(
                                                0.75.dp,
                                                ProposalCTokens.SealInnerLine.copy(alpha = 0.4f),
                                                RoundedCornerShape(10.dp)
                                            )
                                    } else {
                                        Modifier
                                            .background(ProposalCTokens.HempPaperSoft, RoundedCornerShape(10.dp))
                                            .border(0.6.dp, ProposalCTokens.PencilLine, RoundedCornerShape(10.dp))
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = previewIcon(cat.icon),
                                contentDescription = cat.name,
                                tint = if (selected) ProposalCTokens.PaperWhite else ProposalCTokens.InkBlack,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = cat.name,
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = 10.5.sp,
                                color = if (selected) ProposalCTokens.DeepTeal else ProposalCTokens.InkSecondary
                            )
                        )
                    }
                }
                repeat(5 - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ProposalCHempSubStrip(
    subCategories: List<String>,
    selectedSub: String?
) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "↳",
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = ProposalCTokens.InkMuted
            )
        )
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(subCategories) { sub ->
                val selected = sub == selectedSub
                Row(
                    modifier = Modifier
                        .height(26.dp)
                        .background(
                            color = if (selected) ProposalCTokens.PaperWhite else ProposalCTokens.HempPaper,
                            shape = RoundedCornerShape(6.dp)
                        )
                        .border(
                            width = if (selected) 1.dp else 0.6.dp,
                            color = if (selected) ProposalCTokens.DeepTeal else ProposalCTokens.PencilLine,
                            shape = RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .size(4.5.dp)
                                .clip(CircleShape)
                                .background(ProposalCTokens.Cinnabar)
                        )
                    }
                    Text(
                        text = sub,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 11.5.sp,
                            color = if (selected) ProposalCTokens.DeepTeal else ProposalCTokens.InkSecondary
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun ProposalCNoteAndBookmarks(
    noteText: String,
    suggestions: List<String>
) {
    val fonts = LocalPreviewFontSet.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.NOTE),
                    contentDescription = "备注",
                    tint = ProposalCTokens.DeepTeal,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = noteText.ifEmpty { "写一句备注..." },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontSize = 12.sp,
                        color = if (noteText.isNotEmpty()) ProposalCTokens.InkBlack else ProposalCTokens.InkMuted
                    )
                )
                Icon(
                    imageVector = previewIcon(PreviewIconKey.KEYBOARD_HIDE),
                    contentDescription = "键盘",
                    tint = ProposalCTokens.InkMuted,
                    modifier = Modifier.size(14.dp)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.75.dp)
                    .background(ProposalCTokens.PencilLine)
            )
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(end = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(suggestions) { item ->
                    val selected = item == noteText
                    Box(
                        modifier = Modifier
                            .height(24.dp)
                            .background(
                                color = if (selected) ProposalCTokens.CinnabarSoft else ProposalCTokens.HempPaper,
                                shape = RoundedCornerShape(5.dp)
                            )
                            .border(
                                width = 0.6.dp,
                                color = if (selected) ProposalCTokens.Cinnabar.copy(alpha = 0.45f) else ProposalCTokens.PencilLine,
                                shape = RoundedCornerShape(5.dp)
                            )
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = item,
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                fontSize = 11.sp,
                                color = if (selected) ProposalCTokens.Cinnabar else ProposalCTokens.InkSecondary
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
                                ProposalCTokens.PaperWhite
                            )
                        )
                    )
            )
        }
    }
}

@Composable
private fun ProposalCPaperGridKeypad(modifier: Modifier = Modifier) {
    val fonts = LocalPreviewFontSet.current
    val keyH = 52.dp

    Row(
        modifier = modifier
            .background(ProposalCTokens.HempPaper)
            .height(keyH * 4)
    ) {
        Column(modifier = Modifier.weight(3f)) {
            val rows = listOf(
                listOf("7", "8", "9"),
                listOf("4", "5", "6"),
                listOf("1", "2", "3"),
                listOf(".", "0", "BACK")
            )
            rows.forEachIndexed { rIdx, rowKeys ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(keyH)
                ) {
                    rowKeys.forEach { key ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .border(0.4.dp, ProposalCTokens.GridLine),
                            contentAlignment = Alignment.Center
                        ) {
                            if (key == "BACK") {
                                Icon(
                                    imageVector = previewIcon(PreviewIconKey.BACKSPACE),
                                    contentDescription = "退格",
                                    tint = ProposalCTokens.InkBlack,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Text(
                                    text = key,
                                    style = TextStyle(
                                        fontFamily = fonts.numeric,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 19.sp,
                                        fontFeatureSettings = "tnum",
                                        color = ProposalCTokens.InkBlack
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
                .fillMaxHeight()
        ) {
            listOf("+", "-").forEach { op ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(keyH)
                        .background(ProposalCTokens.HempPaperSoft)
                        .border(0.4.dp, ProposalCTokens.GridLine),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = op,
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.Medium,
                            fontSize = 19.sp,
                            color = ProposalCTokens.InkSecondary
                        )
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(ProposalCTokens.HempPaperSoft)
                    .border(0.4.dp, ProposalCTokens.GridLine)
                    .padding(6.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ProposalCTokens.DeepTeal, RoundedCornerShape(10.dp))
                        .border(
                            0.8.dp,
                            ProposalCTokens.SealInnerLine.copy(alpha = 0.5f),
                            RoundedCornerShape(10.dp)
                        )
                        .testTag("proposal_c_save_btn"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = previewIcon(PreviewIconKey.CHECK),
                        contentDescription = "入账",
                        tint = ProposalCTokens.PaperWhite,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "入账",
                        style = TextStyle(
                            fontFamily = fonts.serif,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = ProposalCTokens.PaperWhite
                        )
                    )
                }
            }
        }
    }
}
