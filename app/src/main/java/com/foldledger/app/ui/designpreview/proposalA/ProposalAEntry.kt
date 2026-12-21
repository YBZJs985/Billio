package com.foldledger.app.ui.designpreview.proposalA

import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.foldledger.app.ui.designpreview.tactileRaised
import com.foldledger.app.ui.designpreview.tactileRecessed

@Composable
fun ProposalAOuterEntryScreen(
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
            .background(ProposalATokens.Canvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag("proposal_a_entry_root"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ProposalAEntryTopBar(draft = draft)
        ProposalAAmountDisplay(draft = draft, selectedCategory = selectedCategory)
        ProposalACategoryGrid(categories = categories, selectedId = selectedCategory.id)
        if (selectedCategory.subCategories.isNotEmpty()) {
            ProposalASubCategoryStrip(
                subCategories = selectedCategory.subCategories,
                selectedSub = draft.selectedSubCategory
            )
        }
        ProposalANoteAndSuggestions(
            noteText = draft.noteText,
            suggestions = selectedCategory.frequentNotes
        )
        Spacer(modifier = Modifier.weight(1f, fill = true))
        ProposalATactileKeypad()
    }
}

@Composable
private fun ProposalAEntryTopBar(draft: PreviewEntryDraft) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .tactileRaised(
                    cornerRadius = 16.dp,
                    backgroundColor = ProposalATokens.SurfaceRaised,
                    lightShadowColor = ProposalATokens.LightShadow,
                    darkShadowColor = ProposalATokens.DarkShadow,
                    elevationDp = 2.dp,
                    blurRadiusDp = 4.dp
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = previewIcon(PreviewIconKey.CLOSE),
                contentDescription = "关闭",
                tint = ProposalATokens.InkSecondary,
                modifier = Modifier.size(15.dp)
            )
        }

        // 内凹双态滑槽：支出 / 收入
        Row(
            modifier = Modifier
                .height(34.dp)
                .tactileRecessed(
                    cornerRadius = 12.dp,
                    backgroundColor = ProposalATokens.SurfaceRecessed,
                    topInnerShadowColor = ProposalATokens.InnerShadow
                )
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                TransactionType.EXPENSE to "支出",
                TransactionType.INCOME to "收入"
            ).forEach { (type, label) ->
                val selected = draft.type == type
                val pillModifier = if (selected) {
                    Modifier
                        .height(28.dp)
                        .tactileRaised(
                            cornerRadius = 9.dp,
                            backgroundColor = ProposalATokens.SurfaceRaised,
                            lightShadowColor = ProposalATokens.LightShadow,
                            darkShadowColor = ProposalATokens.DarkShadow,
                            elevationDp = 1.5.dp,
                            blurRadiusDp = 3.dp
                        )
                        .padding(horizontal = 16.dp)
                } else {
                    Modifier
                        .height(28.dp)
                        .padding(horizontal = 16.dp)
                }
                Box(modifier = pillModifier, contentAlignment = Alignment.Center) {
                    Text(
                        text = label,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 12.5.sp,
                            color = if (selected) ProposalATokens.InkPrimary else ProposalATokens.InkSecondary
                        )
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .height(32.dp)
                .tactileRaised(
                    cornerRadius = 11.dp,
                    backgroundColor = ProposalATokens.SurfaceRaised,
                    lightShadowColor = ProposalATokens.LightShadow,
                    darkShadowColor = ProposalATokens.DarkShadow,
                    elevationDp = 2.dp,
                    blurRadiusDp = 4.dp
                )
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = previewIcon(PreviewIconKey.CALENDAR),
                contentDescription = "日期",
                tint = ProposalATokens.InkSecondary,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = draft.dateLabel,
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    color = ProposalATokens.InkPrimary
                )
            )
        }
    }
}

@Composable
private fun ProposalAAmountDisplay(
    draft: PreviewEntryDraft,
    selectedCategory: PreviewCategory
) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .tactileRecessed(
                cornerRadius = 16.dp,
                backgroundColor = ProposalATokens.SurfaceRecessedSoft,
                topInnerShadowColor = ProposalATokens.InnerShadow
            )
            .padding(horizontal = 14.dp),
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
                    .tactileRaised(
                        cornerRadius = 14.dp,
                        backgroundColor = ProposalATokens.SurfaceRaised,
                        lightShadowColor = ProposalATokens.LightShadow,
                        darkShadowColor = ProposalATokens.DarkShadow,
                        elevationDp = 1.5.dp,
                        blurRadiusDp = 3.dp
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = previewIcon(selectedCategory.icon),
                    contentDescription = selectedCategory.name,
                    tint = ProposalATokens.ExpenseAccent,
                    modifier = Modifier.size(15.dp)
                )
            }
            val categoryText = if (draft.selectedSubCategory != null) {
                "${selectedCategory.name} · ${draft.selectedSubCategory}"
            } else {
                selectedCategory.name
            }
            Text(
                text = categoryText,
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = ProposalATokens.InkPrimary
                )
            )
        }

        SplitAmountText(
            symbol = "¥ ",
            amountText = draft.amountDisplay,
            symbolStyle = TextStyle(
                fontFamily = fonts.numeric,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                color = ProposalATokens.InkSecondary
            ),
            intStyle = TextStyle(
                fontFamily = fonts.numeric,
                fontWeight = FontWeight.Bold,
                fontSize = 27.sp,
                color = ProposalATokens.InkPrimary
            ),
            decStyle = TextStyle(
                fontFamily = fonts.numeric,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                color = ProposalATokens.InkPrimary
            )
        )
    }
}

@Composable
private fun ProposalACategoryGrid(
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
                                        Modifier.tactileRaised(
                                            cornerRadius = 17.dp,
                                            backgroundColor = ProposalATokens.PrimaryActionBg,
                                            lightShadowColor = ProposalATokens.LightShadow,
                                            darkShadowColor = ProposalATokens.DarkShadow,
                                            elevationDp = 2.dp,
                                            blurRadiusDp = 4.dp
                                        )
                                    } else {
                                        Modifier.tactileRaised(
                                            cornerRadius = 17.dp,
                                            backgroundColor = ProposalATokens.SurfaceRaised,
                                            lightShadowColor = ProposalATokens.LightShadow,
                                            darkShadowColor = ProposalATokens.DarkShadow,
                                            elevationDp = 1.4.dp,
                                            blurRadiusDp = 3.dp
                                        )
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = previewIcon(cat.icon),
                                contentDescription = cat.name,
                                tint = if (selected) ProposalATokens.PrimaryActionText else ProposalATokens.InkPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = cat.name,
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = 10.5.sp,
                                color = if (selected) ProposalATokens.InkPrimary else ProposalATokens.InkSecondary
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
private fun ProposalASubCategoryStrip(
    subCategories: List<String>,
    selectedSub: String?
) {
    val fonts = LocalPreviewFontSet.current
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .tactileRecessed(
                cornerRadius = 12.dp,
                backgroundColor = ProposalATokens.SurfaceRecessed,
                topInnerShadowColor = ProposalATokens.InnerShadow
            )
            .padding(horizontal = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(subCategories) { sub ->
            val selected = sub == selectedSub
            Row(
                modifier = if (selected) {
                    Modifier
                        .height(25.dp)
                        .tactileRaised(
                            cornerRadius = 9.dp,
                            backgroundColor = ProposalATokens.SurfaceRaised,
                            lightShadowColor = ProposalATokens.LightShadow,
                            darkShadowColor = ProposalATokens.DarkShadow,
                            elevationDp = 1.5.dp,
                            blurRadiusDp = 3.dp
                        )
                        .padding(horizontal = 10.dp)
                } else {
                    Modifier
                        .height(25.dp)
                        .padding(horizontal = 9.dp)
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(ProposalATokens.ExpenseAccent)
                    )
                }
                Text(
                    text = sub,
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 11.5.sp,
                        color = if (selected) ProposalATokens.InkPrimary else ProposalATokens.InkSecondary
                    )
                )
            }
        }
    }
}

@Composable
private fun ProposalANoteAndSuggestions(
    noteText: String,
    suggestions: List<String>
) {
    val fonts = LocalPreviewFontSet.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .tactileRecessed(
                    cornerRadius = 11.dp,
                    backgroundColor = ProposalATokens.SurfaceRecessedSoft,
                    topInnerShadowColor = ProposalATokens.InnerShadow
                )
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = previewIcon(PreviewIconKey.NOTE),
                contentDescription = "备注",
                tint = ProposalATokens.InkSecondary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = noteText.ifEmpty { "添加备注..." },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontSize = 12.sp,
                    color = if (noteText.isNotEmpty()) ProposalATokens.InkPrimary else ProposalATokens.InkMuted
                )
            )
            Icon(
                imageVector = previewIcon(PreviewIconKey.KEYBOARD_HIDE),
                contentDescription = "键盘",
                tint = ProposalATokens.InkMuted,
                modifier = Modifier.size(14.dp)
            )
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(end = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(suggestions) { item ->
                    val isSelected = item == noteText
                    Box(
                        modifier = Modifier
                            .height(25.dp)
                            .tactileRaised(
                                cornerRadius = 9.dp,
                                backgroundColor = if (isSelected) Color(0xFFF3E5DD) else ProposalATokens.SurfaceRaised,
                                lightShadowColor = ProposalATokens.LightShadow,
                                darkShadowColor = ProposalATokens.DarkShadow,
                                elevationDp = 1.4.dp,
                                blurRadiusDp = 2.8.dp
                            )
                            .padding(horizontal = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = item,
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                                fontSize = 11.sp,
                                color = if (isSelected) ProposalATokens.ExpenseAccent else ProposalATokens.InkSecondary
                            )
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(20.dp)
                    .height(28.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, ProposalATokens.Canvas)
                        )
                    )
            )
        }
    }
}

@Composable
private fun ProposalATactileKeypad() {
    val fonts = LocalPreviewFontSet.current
    val keyH = 47.dp
    val gap = 6.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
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
                                .tactileRaised(
                                    cornerRadius = 12.dp,
                                    backgroundColor = ProposalATokens.SurfaceKey,
                                    lightShadowColor = ProposalATokens.LightShadow,
                                    darkShadowColor = ProposalATokens.DarkShadow,
                                    topHighlightBorderColor = ProposalATokens.TopHighlight,
                                    elevationDp = 2.dp,
                                    blurRadiusDp = 4.dp
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (key == "BACK") {
                                Icon(
                                    imageVector = previewIcon(PreviewIconKey.BACKSPACE),
                                    contentDescription = "退格",
                                    tint = ProposalATokens.InkPrimary,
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
                                        color = ProposalATokens.InkPrimary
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
                        .tactileRaised(
                            cornerRadius = 12.dp,
                            backgroundColor = ProposalATokens.SurfaceOperatorKey,
                            lightShadowColor = ProposalATokens.LightShadow,
                            darkShadowColor = ProposalATokens.DarkShadow,
                            elevationDp = 2.dp,
                            blurRadiusDp = 4.dp
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = op,
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 20.sp,
                            color = ProposalATokens.InkPrimary
                        )
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .tactileRaised(
                        cornerRadius = 14.dp,
                        backgroundColor = ProposalATokens.PrimaryActionBg,
                        lightShadowColor = ProposalATokens.LightShadow,
                        darkShadowColor = ProposalATokens.DarkShadow,
                        elevationDp = 3.dp,
                        blurRadiusDp = 6.dp
                    )
                    .testTag("proposal_a_save_btn"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.CHECK),
                    contentDescription = "保存",
                    tint = ProposalATokens.PrimaryActionText,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "保存",
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = ProposalATokens.PrimaryActionText
                    )
                )
            }
        }
    }
}
