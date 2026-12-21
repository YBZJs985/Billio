package com.foldledger.app.ui.designpreview.proposalB

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.adaptive.ImeAdaptiveSpec
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewEntryDraft
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.PreviewSampleData
import com.foldledger.app.ui.designpreview.precisionSurface
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.tactileRecessed

/**
 * 方案 B 系统输入法（IME）感知备注输入视图：
 * - 完全由实时 ImeAdaptiveSpec 驱动，不硬编码输入法高度或比例。
 * - 自动隐藏自定义数字键盘与分类选择器，保留精简金额/分类上下文、输入框、高频备注与可达「完成」键。
 * - 备注工作台紧贴系统 IME 顶边停靠（wrapContentHeight），避免大块纯白虚胖留白；
 *   内屏横屏采用横向双栏分流，绝不降级成直板窄条。
 */
@Composable
fun ProposalBImeNoteScreen(
    imeSpec: ImeAdaptiveSpec,
    draft: PreviewEntryDraft = PreviewSampleData.defaultDraft,
    showSimulatedImeRegion: Boolean = false,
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
            .background(ProposalBTokens.Canvas)
            .testTag("proposal_b_ime_root")
    ) {
        // 上半部为实时可用净高度，底部背景弱化承托当前记录上下文，工作台紧贴输入法顶边
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            // 弱化的账单上下文背景（保持真实连续性，不虚构弹窗层级）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProposalBHomeTopBar()
                ProposalBPrecisionMetricsBar()
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x520F172A))
            )

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                if (imeSpec.shouldUseHorizontalImeSplit) {
                    ProposalBHorizontalImeSplitLayout(
                        imeSpec = imeSpec,
                        draft = draft,
                        category = selectedCategory
                    )
                } else {
                    ProposalBVerticalCompactImeLayout(
                        imeSpec = imeSpec,
                        draft = draft,
                        category = selectedCategory
                    )
                }
            }
        }

        if (showSimulatedImeRegion && imeSpec.imeBottomDp > 0) {
            SimulatedImePlaceholderRegion(imeHeightDp = imeSpec.imeBottomDp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProposalBHorizontalImeSplitLayout(
    imeSpec: ImeAdaptiveSpec,
    draft: PreviewEntryDraft,
    category: PreviewCategory
) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .verticalScroll(rememberScrollState())
            .testTag("ime_horizontal_split"),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 左半栏：精简上下文摘要 + 聚焦备注输入 + 完成操作
        Column(
            modifier = Modifier
                .weight(1.15f)
                .fillMaxHeight()
                .precisionSurface(
                    cornerRadius = 12.dp,
                    backgroundColor = ProposalBTokens.Surface,
                    borderColor = ProposalBTokens.Border,
                    topBevelHighlightColor = ProposalBTokens.TopBevel,
                    shadowColor = ProposalBTokens.Shadow,
                    elevationDp = 2.dp
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ProposalBImeSummaryStrip(draft = draft, category = category, compact = false)
            ProposalBImeInputField(noteText = draft.noteText)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "收起键盘保留草稿，不自动提交",
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontSize = 11.sp,
                        color = ProposalBTokens.InkMuted
                    )
                )
                ProposalBImeDoneButton()
            }
        }

        // 右半栏：高频备注矩阵（充分利用横屏宽空间）
        Column(
            modifier = Modifier
                .weight(0.85f)
                .fillMaxHeight()
                .precisionSurface(
                    cornerRadius = 12.dp,
                    backgroundColor = ProposalBTokens.Surface,
                    borderColor = ProposalBTokens.Border,
                    topBevelHighlightColor = ProposalBTokens.TopBevel,
                    shadowColor = ProposalBTokens.Shadow,
                    elevationDp = 2.dp
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${category.name} · 常用备注",
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = ProposalBTokens.InkPrimary
                    )
                )
                Text(
                    text = "净高 ${imeSpec.availableHeightDp}dp",
                    style = TextStyle(
                        fontFamily = fonts.numeric,
                        fontSize = 10.5.sp,
                        fontFeatureSettings = "tnum",
                        color = ProposalBTokens.InkMuted
                    )
                )
            }

            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ime_note_suggestions"),
                maxLines = imeSpec.maxNoteChipRows,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                category.frequentNotes.forEach { item ->
                    ProposalBNoteSuggestionChip(
                        text = item,
                        isSelected = item == draft.noteText
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProposalBVerticalCompactImeLayout(
    imeSpec: ImeAdaptiveSpec,
    draft: PreviewEntryDraft,
    category: PreviewCategory
) {
    val fonts = LocalPreviewFontSet.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .wrapContentHeight()
            .precisionSurface(
                cornerRadius = 14.dp,
                backgroundColor = ProposalBTokens.Surface,
                borderColor = ProposalBTokens.Border,
                topBevelHighlightColor = ProposalBTokens.TopBevel,
                shadowColor = ProposalBTokens.Shadow,
                elevationDp = 2.dp
            )
            .padding(11.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(if (imeSpec.isUltraTightVerticalSpace) 6.dp else 8.dp)
    ) {
        ProposalBImeSummaryStrip(
            draft = draft,
            category = category,
            compact = imeSpec.isUltraTightVerticalSpace
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                ProposalBImeInputField(noteText = draft.noteText)
            }
            ProposalBImeDoneButton()
        }

        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = "常用备注",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontSize = 10.5.sp,
                    color = ProposalBTokens.InkSecondary
                )
            )
            if (imeSpec.maxNoteChipRows <= 1) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ime_note_suggestions"),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    items(category.frequentNotes) { item ->
                        ProposalBNoteSuggestionChip(text = item, isSelected = item == draft.noteText)
                    }
                }
            } else {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ime_note_suggestions"),
                    maxLines = imeSpec.maxNoteChipRows,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    category.frequentNotes.forEach { item ->
                        ProposalBNoteSuggestionChip(text = item, isSelected = item == draft.noteText)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProposalBImeSummaryStrip(
    draft: PreviewEntryDraft,
    category: PreviewCategory,
    compact: Boolean
) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compact) 32.dp else 36.dp)
            .background(ProposalBTokens.Canvas, RoundedCornerShape(8.dp))
            .border(0.75.dp, ProposalBTokens.Border, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp)
            .testTag("ime_note_summary"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = previewIcon(category.icon),
                contentDescription = category.name,
                tint = ProposalBTokens.InkPrimary,
                modifier = Modifier.size(14.dp)
            )
            val catPath = listOfNotNull(category.name, draft.selectedSubCategory).joinToString(" / ")
            Text(
                text = "$catPath · ${draft.dateLabel}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    color = ProposalBTokens.InkPrimary
                )
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "¥${draft.amountDisplay}",
                style = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    fontFeatureSettings = "tnum",
                    color = ProposalBTokens.InkPrimary
                )
            )
            Box(
                modifier = Modifier
                    .background(ProposalBTokens.Surface, RoundedCornerShape(5.dp))
                    .border(0.75.dp, ProposalBTokens.Border, RoundedCornerShape(5.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "数字键盘",
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontSize = 10.sp,
                        color = ProposalBTokens.InkSecondary
                    )
                )
            }
        }
    }
}

@Composable
private fun ProposalBImeInputField(noteText: String) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .tactileRecessed(
                cornerRadius = 8.dp,
                backgroundColor = ProposalBTokens.SurfaceRecessed,
                topInnerShadowColor = ProposalBTokens.InnerShadow,
                bottomInnerHighlightColor = ProposalBTokens.TopBevel,
                borderColor = ProposalBTokens.AccentOrange.copy(alpha = 0.55f)
            )
            .padding(horizontal = 10.dp)
            .testTag("ime_note_input"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = previewIcon(PreviewIconKey.NOTE),
            contentDescription = "备注输入",
            tint = ProposalBTokens.AccentOrange,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = noteText.ifEmpty { "输入备注" },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = if (noteText.isNotEmpty()) ProposalBTokens.InkPrimary else ProposalBTokens.InkMuted
            )
        )
        Box(
            modifier = Modifier
                .width(1.8.dp)
                .height(16.dp)
                .background(ProposalBTokens.AccentOrange)
        )
    }
}

@Composable
private fun ProposalBImeDoneButton() {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .height(42.dp)
            .precisionSurface(
                cornerRadius = 8.dp,
                backgroundColor = ProposalBTokens.AccentOrange,
                borderColor = ProposalBTokens.AccentOrange,
                topBevelHighlightColor = ProposalBTokens.TopBevel.copy(alpha = 0.25f),
                shadowColor = ProposalBTokens.Shadow,
                elevationDp = 1.5.dp
            )
            .padding(horizontal = 14.dp)
            .testTag("ime_note_done_btn"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = previewIcon(PreviewIconKey.CHECK),
            contentDescription = "完成",
            tint = ProposalBTokens.InkOnDark,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = "完成",
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = ProposalBTokens.InkOnDark
            )
        )
    }
}

@Composable
private fun ProposalBNoteSuggestionChip(
    text: String,
    isSelected: Boolean
) {
    val fonts = LocalPreviewFontSet.current
    Box(
        modifier = Modifier
            .height(28.dp)
            .background(
                color = if (isSelected) ProposalBTokens.AccentOrangeSoft else ProposalBTokens.SurfaceStrip,
                shape = RoundedCornerShape(6.dp)
            )
            .border(
                width = 0.75.dp,
                color = if (isSelected) ProposalBTokens.AccentOrange else ProposalBTokens.Border,
                shape = RoundedCornerShape(6.dp)
            )
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                fontSize = 11.5.sp,
                color = if (isSelected) ProposalBTokens.AccentOrange else ProposalBTokens.InkPrimary
            )
        )
    }
}

@Composable
private fun SimulatedImePlaceholderRegion(imeHeightDp: Int) {
    val fonts = LocalPreviewFontSet.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(imeHeightDp.dp)
            .background(ProposalBTokens.SurfaceRecessed)
            .border(0.75.dp, ProposalBTokens.Border)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "系统输入法占位区（模拟实时 WindowInsets.ime = ${imeHeightDp}dp）",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.5.sp,
                    color = ProposalBTokens.InkSecondary
                )
            )
            Text(
                text = "∨ 收起",
                style = TextStyle(fontFamily = fonts.sans, fontSize = 10.5.sp, color = ProposalBTokens.InkMuted)
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f).padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            repeat(3) { rowIdx ->
                Row(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val keys = when (rowIdx) {
                        0 -> listOf("，", "ABC", "DEF", "GHI")
                        1 -> listOf("。", "JKL", "MNO", "PQRS")
                        else -> listOf("123", "TUV", "WXYZ", "确认")
                    }
                    keys.forEach { k ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(ProposalBTokens.Surface.copy(alpha = 0.72f), RoundedCornerShape(6.dp))
                                .border(0.5.dp, ProposalBTokens.Border, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = k,
                                style = TextStyle(fontFamily = fonts.sans, fontSize = 11.sp, color = ProposalBTokens.InkSecondary)
                            )
                        }
                    }
                }
            }
        }
    }
}
