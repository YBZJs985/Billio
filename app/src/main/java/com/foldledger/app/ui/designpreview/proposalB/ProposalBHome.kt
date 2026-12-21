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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewDayGroup
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.PreviewSampleData
import com.foldledger.app.ui.designpreview.PreviewTransaction
import com.foldledger.app.ui.designpreview.SplitAmountText
import com.foldledger.app.ui.designpreview.precisionSurface
import com.foldledger.app.ui.designpreview.previewIcon

@Composable
fun ProposalBOuterHomeScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ProposalBTokens.Canvas)
            .testTag("proposal_b_home_root")
    ) {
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

        // 无冗余卡片嵌套的冷白全宽账目清单（Ledger Sheet）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(ProposalBTokens.Surface)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 12.dp)
            ) {
                PreviewSampleData.dayGroups.forEach { group ->
                    item(key = "hdr_${group.dateLabel}") {
                        ProposalBDayRulerHeader(group = group)
                    }
                    items(group.items.size, key = { idx -> "tx_${group.items[idx].id}" }) { idx ->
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
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(12.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            colors = listOf(
                                ProposalBTokens.Surface.copy(alpha = 0f),
                                ProposalBTokens.Surface
                            )
                        )
                    )
            )
        }

        ProposalBControlDock()
    }
}

@Composable
internal fun ProposalBHomeTopBar() {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 步进式精密月份控件 < 2026.12 >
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
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = previewIcon(PreviewIconKey.CHEVRON_LEFT),
                contentDescription = "上月",
                tint = ProposalBTokens.InkSecondary,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = PreviewSampleData.MONTH_LABEL_NUMERIC,
                style = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    fontFeatureSettings = "tnum",
                    color = ProposalBTokens.InkPrimary
                )
            )
            Icon(
                imageVector = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
                contentDescription = "下月",
                tint = ProposalBTokens.InkSecondary,
                modifier = Modifier.size(13.dp)
            )
        }

        Text(
            text = "记账",
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                letterSpacing = 0.8.sp,
                color = ProposalBTokens.InkPrimary
            )
        )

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
                imageVector = previewIcon(PreviewIconKey.SEARCH),
                contentDescription = "搜索",
                tint = ProposalBTokens.InkPrimary,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
internal fun ProposalBPrecisionMetricsBar() {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .precisionSurface(
                cornerRadius = 10.dp,
                backgroundColor = ProposalBTokens.Surface,
                borderColor = ProposalBTokens.Border,
                topBevelHighlightColor = ProposalBTokens.TopBevel,
                shadowColor = ProposalBTokens.Shadow,
                elevationDp = 1.5.dp
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1.25f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 6.dp, height = 2.dp)
                        .background(ProposalBTokens.AccentOrange)
                )
                Text(
                    text = "本月支出",
                    style = TextStyle(fontFamily = fonts.sans, fontSize = 10.5.sp, color = ProposalBTokens.InkSecondary)
                )
            }
            SplitAmountText(
                symbol = "¥",
                amountText = PreviewSampleData.formatAmount(PreviewSampleData.MONTHLY_EXPENSE_MINOR),
                symbolStyle = TextStyle(
                    fontFamily = fonts.numeric,
                    fontSize = 13.sp,
                    color = ProposalBTokens.InkSecondary
                ),
                intStyle = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = ProposalBTokens.InkPrimary
                ),
                decStyle = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = ProposalBTokens.InkPrimary
                )
            )
        }

        Box(
            modifier = Modifier
                .width(0.75.dp)
                .fillMaxHeight()
                .background(ProposalBTokens.Hairline)
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "收入",
                style = TextStyle(fontFamily = fonts.sans, fontSize = 10.5.sp, color = ProposalBTokens.InkSecondary)
            )
            Text(
                text = PreviewSampleData.formatAmount(PreviewSampleData.MONTHLY_INCOME_MINOR),
                style = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    fontFeatureSettings = "tnum",
                    color = ProposalBTokens.IncomeGreen
                )
            )
        }

        Box(
            modifier = Modifier
                .width(0.75.dp)
                .fillMaxHeight()
                .background(ProposalBTokens.Hairline)
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "结余",
                style = TextStyle(fontFamily = fonts.sans, fontSize = 10.5.sp, color = ProposalBTokens.InkSecondary)
            )
            Text(
                text = "+${PreviewSampleData.formatAmount(PreviewSampleData.MONTHLY_BALANCE_MINOR)}",
                style = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    fontFeatureSettings = "tnum",
                    color = ProposalBTokens.InkPrimary
                )
            )
        }
    }
}

@Composable
internal fun ProposalBDayRulerHeader(group: PreviewDayGroup) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp)
            .background(ProposalBTokens.SurfaceStrip)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "${group.dateLabel} · ${group.weekdayLabel}",
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                color = ProposalBTokens.InkSecondary
            )
        )
        val summary = buildString {
            if (group.dayIncomeMinor > 0L) {
                append("收 ${PreviewSampleData.formatAmount(group.dayIncomeMinor)}  ")
            }
            append("出 ${PreviewSampleData.formatAmount(group.dayExpenseMinor)}")
        }
        Text(
            text = summary,
            style = TextStyle(
                fontFamily = fonts.numeric,
                fontSize = 11.sp,
                fontFeatureSettings = "tnum",
                color = ProposalBTokens.InkSecondary
            )
        )
    }
}

@Composable
internal fun ProposalBTransactionRow(
    item: PreviewTransaction,
    isSelected: Boolean = false
) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 41.dp)
            .background(if (isSelected) ProposalBTokens.AccentOrangeSoft.copy(alpha = 0.48f) else ProposalBTokens.Surface)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(ProposalBTokens.Canvas, RoundedCornerShape(7.dp))
                .border(0.75.dp, ProposalBTokens.Border, RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = previewIcon(item.icon),
                contentDescription = item.primaryCategory,
                tint = if (item.type == TransactionType.INCOME) ProposalBTokens.IncomeGreen else ProposalBTokens.InkPrimary,
                modifier = Modifier.size(14.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = item.primaryCategory,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.5.sp,
                        color = ProposalBTokens.InkPrimary
                    )
                )
                if (item.subCategory != null) {
                    Text(
                        text = "/ ${item.subCategory}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontSize = 11.5.sp,
                            color = ProposalBTokens.InkSecondary
                        )
                    )
                }
                Text(
                    text = "· ${item.note}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontSize = 11.5.sp,
                        color = ProposalBTokens.InkMuted
                    )
                )
            }
        }

        Column(horizontalAlignment = Alignment.End) {
            val sign = if (item.type == TransactionType.INCOME) "+" else "-"
            val color = if (item.type == TransactionType.INCOME) ProposalBTokens.IncomeGreen else ProposalBTokens.InkPrimary
            Text(
                text = "$sign${PreviewSampleData.formatAmount(item.amountMinor)}",
                style = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    fontFeatureSettings = "tnum",
                    color = color
                )
            )
            Text(
                text = item.timeText,
                style = TextStyle(
                    fontFamily = fonts.numeric,
                    fontSize = 9.5.sp,
                    fontFeatureSettings = "tnum",
                    color = ProposalBTokens.InkMuted
                )
            )
        }
    }
}

@Composable
internal fun ProposalBControlDock() {
    val fonts = LocalPreviewFontSet.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ProposalBTokens.Surface)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.75.dp)
                .background(ProposalBTokens.Border)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val items = listOf(
                Triple("账单", PreviewIconKey.LEDGER, true),
                Triple("统计", PreviewIconKey.STATS, false),
                Triple("管理", PreviewIconKey.SETTINGS, false)
            )
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items.forEach { (label, icon, selected) ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .height(2.dp)
                                .background(
                                    if (selected) ProposalBTokens.AccentOrange else ProposalBTokens.Surface
                                )
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = previewIcon(icon),
                                contentDescription = label,
                                tint = if (selected) ProposalBTokens.InkPrimary else ProposalBTokens.InkSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = label,
                                style = TextStyle(
                                    fontFamily = fonts.sans,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    fontSize = 11.5.sp,
                                    color = if (selected) ProposalBTokens.InkPrimary else ProposalBTokens.InkSecondary
                                )
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                modifier = Modifier
                    .height(34.dp)
                    .precisionSurface(
                        cornerRadius = 8.dp,
                        backgroundColor = ProposalBTokens.AccentOrange,
                        borderColor = ProposalBTokens.AccentOrange,
                        topBevelHighlightColor = ProposalBTokens.TopBevel.copy(alpha = 0.3f),
                        shadowColor = ProposalBTokens.Shadow,
                        elevationDp = 1.5.dp
                    )
                    .padding(horizontal = 12.dp)
                    .testTag("proposal_b_add_btn"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.ADD),
                    contentDescription = "记一笔",
                    tint = ProposalBTokens.InkOnDark,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "记一笔",
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = ProposalBTokens.InkOnDark
                    )
                )
            }
        }
    }
}
