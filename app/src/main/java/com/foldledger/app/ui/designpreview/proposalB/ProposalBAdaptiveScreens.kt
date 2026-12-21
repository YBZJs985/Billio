package com.foldledger.app.ui.designpreview.proposalB

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.AppLayoutMode
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.adaptive.NavigationChromeType
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewEntryDraft
import com.foldledger.app.ui.designpreview.PreviewSampleData
import com.foldledger.app.ui.designpreview.SplitAmountText
import com.foldledger.app.ui.designpreview.precisionSurface

/**
 * 方案 B「精密仪尺」全形态自适应主屏：
 * 严格基于 AdaptiveLayoutSpec 动态推导单栏/互补双栏/内屏竖屏密度重组/底部或右侧纵向导航。
 */
@Composable
fun ProposalBAdaptiveLedgerScreen(
    spec: AdaptiveLayoutSpec,
    isEntryActive: Boolean,
    forceBottomBarOverrideForCompare: Boolean = false,
    draft: PreviewEntryDraft = PreviewSampleData.defaultDraft,
    modifier: Modifier = Modifier
) {
    val useBottomBar = forceBottomBarOverrideForCompare ||
        spec.navigationChrome == NavigationChromeType.BOTTOM_BAR

    Row(
        modifier = modifier
            .fillMaxSize()
            .background(ProposalBTokens.Canvas)
            .testTag("proposal_b_adaptive_root")
    ) {
        if (!useBottomBar && spec.navRailSide == NavRailSide.LEFT) {
            ProposalBNavigationRail(railSide = NavRailSide.LEFT, isEntryActive = isEntryActive)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    spec.isDualPane -> ProposalBDualPaneBody(
                        spec = spec,
                        isEntryActive = isEntryActive,
                        draft = draft
                    )

                    spec.layoutMode == AppLayoutMode.MEDIUM_PORTRAIT -> ProposalBMediumPortraitBody(
                        spec = spec,
                        isEntryActive = isEntryActive,
                        draft = draft
                    )

                    isEntryActive && spec.isShortHeight -> ProposalBOuterEntryScreen(
                        draft = draft,
                        categoryColumns = spec.categoryGridColumns,
                        keyHeight = 44.dp,
                        fillFullHeight = true
                    )

                    isEntryActive -> Box(modifier = Modifier.fillMaxSize()) {
                        ProposalBCompactHomeBody()
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0x450F172A))
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .wrapContentHeight()
                                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                                .precisionSurface(
                                    cornerRadius = 18.dp,
                                    backgroundColor = ProposalBTokens.Canvas,
                                    borderColor = ProposalBTokens.Border,
                                    topBevelHighlightColor = ProposalBTokens.TopBevel,
                                    shadowColor = ProposalBTokens.Shadow,
                                    elevationDp = 3.dp
                                )
                        ) {
                            ProposalBOuterEntryScreen(
                                draft = draft,
                                categoryColumns = 5,
                                keyHeight = 48.dp,
                                fillFullHeight = false
                            )
                        }
                    }

                    else -> ProposalBCompactHomeBody()
                }
            }

            if (useBottomBar && !isEntryActive) {
                ProposalBControlDock()
            }
        }

        if (!useBottomBar && spec.navRailSide == NavRailSide.RIGHT) {
            ProposalBNavigationRail(railSide = NavRailSide.RIGHT, isEntryActive = isEntryActive)
        }
    }
}

@Composable
private fun ProposalBDualPaneBody(
    spec: AdaptiveLayoutSpec,
    isEntryActive: Boolean,
    draft: PreviewEntryDraft
) {
    val selectedTx = PreviewSampleData.dayGroups.first().items.first()
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp)
            .testTag("proposal_b_dual_pane")
    ) {
        // 左栏：月度汇总与账单流水
        Column(
            modifier = Modifier
                .weight(1.06f)
                .fillMaxHeight()
                .precisionSurface(
                    cornerRadius = 12.dp,
                    backgroundColor = ProposalBTokens.Surface,
                    borderColor = ProposalBTokens.Border,
                    topBevelHighlightColor = ProposalBTokens.TopBevel,
                    shadowColor = ProposalBTokens.Shadow,
                    elevationDp = 1.5.dp
                )
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProposalBHomeTopBar()
                ProposalBPrecisionMetricsBar()
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.75.dp)
                    .background(ProposalBTokens.Border)
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = 10.dp)
            ) {
                PreviewSampleData.dayGroups.forEach { group ->
                    item(key = "dp_hdr_${group.dateLabel}") {
                        ProposalBDayRulerHeader(group = group)
                    }
                    items(group.items.size, key = { idx -> "dp_tx_${group.items[idx].id}" }) { idx ->
                        val tx = group.items[idx]
                        ProposalBTransactionRow(
                            item = tx,
                            isSelected = !isEntryActive && tx.id == selectedTx.id
                        )
                        if (idx < group.items.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 50.dp)
                                    .height(0.75.dp)
                                    .background(ProposalBTokens.Hairline)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(spec.hingeGapDp.dp))

        // 右栏：动态互补（首页态显示详析与分布，记账态显示完整快捷记账面板）
        if (isEntryActive) {
            Box(
                modifier = Modifier
                    .weight(0.94f)
                    .fillMaxHeight()
                    .precisionSurface(
                        cornerRadius = 12.dp,
                        backgroundColor = ProposalBTokens.Canvas,
                        borderColor = ProposalBTokens.Border,
                        topBevelHighlightColor = ProposalBTokens.TopBevel,
                        shadowColor = ProposalBTokens.Shadow,
                        elevationDp = 1.5.dp
                    )
            ) {
                ProposalBOuterEntryScreen(
                    draft = draft,
                    categoryColumns = 5,
                    keyHeight = 46.dp
                )
            }
        } else {
            ProposalBSelectedTxDetailPane(
                transaction = selectedTx,
                modifier = Modifier.weight(0.94f)
            )
        }
    }
}

@Composable
private fun ProposalBMediumPortraitBody(
    spec: AdaptiveLayoutSpec,
    isEntryActive: Boolean,
    draft: PreviewEntryDraft
) {
    val maxWidth = (spec.contentMaxWidthDp ?: 680).dp
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = maxWidth)
                    .fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ProposalBHomeTopBar()
                ProposalBMediumFourCellMetricsBar()
                ProposalBFilterChipsRow()

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .precisionSurface(
                            cornerRadius = 12.dp,
                            backgroundColor = ProposalBTokens.Surface,
                            borderColor = ProposalBTokens.Border,
                            topBevelHighlightColor = ProposalBTokens.TopBevel,
                            shadowColor = ProposalBTokens.Shadow,
                            elevationDp = 1.dp
                        ),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    PreviewSampleData.dayGroups.forEach { group ->
                        item(key = "mp_hdr_${group.dateLabel}") {
                            ProposalBDayRulerHeader(group = group)
                        }
                        items(group.items.size, key = { idx -> "mp_tx_${group.items[idx].id}" }) { idx ->
                            val tx = group.items[idx]
                            ProposalBTransactionRow(item = tx)
                            if (idx < group.items.lastIndex) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 50.dp)
                                        .height(0.75.dp)
                                        .background(ProposalBTokens.Hairline)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isEntryActive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x450F172A))
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .wrapContentHeight()
                        .clip(RoundedCornerShape(16.dp))
                        .precisionSurface(
                            cornerRadius = 16.dp,
                            backgroundColor = ProposalBTokens.Canvas,
                            borderColor = ProposalBTokens.Border,
                            topBevelHighlightColor = ProposalBTokens.TopBevel,
                            shadowColor = ProposalBTokens.Shadow,
                            elevationDp = 3.dp
                        )
                ) {
                    ProposalBOuterEntryScreen(
                        draft = draft,
                        categoryColumns = spec.categoryGridColumns,
                        keyHeight = 50.dp,
                        fillFullHeight = false
                    )
                }
            }
        }
    }
}

@Composable
private fun ProposalBMediumFourCellMetricsBar() {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 66.dp)
            .height(IntrinsicSize.Min)
            .precisionSurface(
                cornerRadius = 10.dp,
                backgroundColor = ProposalBTokens.Surface,
                borderColor = ProposalBTokens.Border,
                topBevelHighlightColor = ProposalBTokens.TopBevel,
                shadowColor = ProposalBTokens.Shadow,
                elevationDp = 1.5.dp
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1.25f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(modifier = Modifier.size(width = 6.dp, height = 2.dp).background(ProposalBTokens.AccentOrange))
                Text("本月支出", style = TextStyle(fontFamily = fonts.sans, fontSize = 11.sp, color = ProposalBTokens.InkSecondary))
            }
            SplitAmountText(
                symbol = "¥",
                amountText = PreviewSampleData.formatAmount(PreviewSampleData.MONTHLY_EXPENSE_MINOR),
                symbolStyle = TextStyle(fontFamily = fonts.numeric, fontSize = 13.sp, color = ProposalBTokens.InkSecondary),
                intStyle = TextStyle(fontFamily = fonts.numeric, fontWeight = FontWeight.Bold, fontSize = 21.sp, color = ProposalBTokens.InkPrimary),
                decStyle = TextStyle(fontFamily = fonts.numeric, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = ProposalBTokens.InkPrimary)
            )
        }
        val cells = listOf(
            Triple("本月收入", PreviewSampleData.formatAmount(PreviewSampleData.MONTHLY_INCOME_MINOR), ProposalBTokens.IncomeGreen),
            Triple("净结余", "+${PreviewSampleData.formatAmount(PreviewSampleData.MONTHLY_BALANCE_MINOR)}", ProposalBTokens.InkPrimary),
            Triple("日均支出", "1,428.83", ProposalBTokens.InkSecondary)
        )
        cells.forEach { (label, valText, color) ->
            Box(modifier = Modifier.width(0.75.dp).fillMaxHeight().background(ProposalBTokens.Hairline))
            Column(
                modifier = Modifier.weight(1f).padding(start = 12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = fonts.sans, fontSize = 11.sp, color = ProposalBTokens.InkSecondary)
                )
                Text(
                    text = valText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = fonts.numeric,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        fontFeatureSettings = "tnum",
                        color = color
                    )
                )
            }
        }
    }
}

@Composable
private fun ProposalBFilterChipsRow() {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf("全部 8", "支出 7", "收入 1", "餐饮 2", "大额").forEachIndexed { idx, label ->
            val selected = idx == 0
            Box(
                modifier = Modifier
                    .height(28.dp)
                    .background(
                        if (selected) ProposalBTokens.DarkActiveBlock else ProposalBTokens.Surface,
                        RoundedCornerShape(7.dp)
                    )
                    .border(
                        0.75.dp,
                        if (selected) ProposalBTokens.DarkActiveBlock else ProposalBTokens.Border,
                        RoundedCornerShape(7.dp)
                    )
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 11.5.sp,
                        color = if (selected) ProposalBTokens.InkOnDark else ProposalBTokens.InkSecondary
                    )
                )
            }
        }
    }
}

@Composable
private fun ProposalBCompactHomeBody() {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ProposalBHomeTopBar()
            ProposalBPrecisionMetricsBar()
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(ProposalBTokens.Surface),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            PreviewSampleData.dayGroups.forEach { group ->
                item(key = "ch_hdr_${group.dateLabel}") {
                    ProposalBDayRulerHeader(group = group)
                }
                items(group.items.size, key = { idx -> "ch_tx_${group.items[idx].id}" }) { idx ->
                    val tx = group.items[idx]
                    ProposalBTransactionRow(item = tx)
                    if (idx < group.items.lastIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 50.dp)
                                .height(0.75.dp)
                                .background(ProposalBTokens.Hairline)
                        )
                    }
                }
            }
        }
    }
}
