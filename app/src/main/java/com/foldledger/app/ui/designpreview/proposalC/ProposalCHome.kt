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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.foldledger.app.ui.designpreview.PreviewDayGroup
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.PreviewSampleData
import com.foldledger.app.ui.designpreview.PreviewTransaction
import com.foldledger.app.ui.designpreview.SplitAmountText
import com.foldledger.app.ui.designpreview.previewIcon

@Composable
fun ProposalCOuterHomeScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ProposalCTokens.PaperWhite)
            .testTag("proposal_c_home_root")
    ) {
        ProposalCEditorialMasthead()

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 10.dp)
        ) {
            PreviewSampleData.dayGroups.forEachIndexed { groupIdx, group ->
                item(key = "c_hdr_${group.dateLabel}") {
                    ProposalCDayHeader(group = group, topGap = if (groupIdx == 0) 6 else 12)
                }
                items(group.items.size, key = { idx -> "c_tx_${group.items[idx].id}" }) { idx ->
                    val tx = group.items[idx]
                    ProposalCTransactionRow(item = tx)
                    if (idx < group.items.lastIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 42.dp)
                                .height(0.65.dp)
                                .background(ProposalCTokens.PencilLine)
                        )
                    }
                }
            }
        }

        ProposalCPaperBottomBar()
    }
}

@Composable
private fun ProposalCEditorialMasthead() {
    val fonts = LocalPreviewFontSet.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ProposalCTokens.PaperWhite)
            .padding(horizontal = 16.dp)
            .padding(top = 10.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .background(ProposalCTokens.HempPaper, RoundedCornerShape(6.dp))
                    .border(0.75.dp, ProposalCTokens.PencilLine, RoundedCornerShape(6.dp))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "2026 · 12月",
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.5.sp,
                        color = ProposalCTokens.InkBlack
                    )
                )
                Icon(
                    imageVector = previewIcon(PreviewIconKey.CHEVRON_DOWN),
                    contentDescription = "切换月份",
                    tint = ProposalCTokens.InkSecondary,
                    modifier = Modifier.size(12.dp)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "记账",
                    style = TextStyle(
                        fontFamily = fonts.serif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = ProposalCTokens.InkBlack
                    )
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(ProposalCTokens.HempPaperSoft, CircleShape)
                        .border(0.75.dp, ProposalCTokens.PencilLine, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = previewIcon(PreviewIconKey.SEARCH),
                        contentDescription = "搜索",
                        tint = ProposalCTokens.InkBlack,
                        modifier = Modifier.size(13.5.dp)
                    )
                }
            }
        }

        // 无卡片刊物大账目页眉：衬线支出数字 + 右侧等宽收入/结余
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "十二月支出",
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontSize = 11.sp,
                        color = ProposalCTokens.InkSecondary
                    )
                )
                SplitAmountText(
                    symbol = "¥",
                    amountText = PreviewSampleData.formatAmount(PreviewSampleData.MONTHLY_EXPENSE_MINOR),
                    symbolStyle = TextStyle(
                        fontFamily = fonts.serif,
                        fontWeight = FontWeight.Normal,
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

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "收入",
                        style = TextStyle(fontFamily = fonts.sans, fontSize = 11.sp, color = ProposalCTokens.InkSecondary)
                    )
                    Text(
                        text = PreviewSampleData.formatAmount(PreviewSampleData.MONTHLY_INCOME_MINOR),
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            fontFeatureSettings = "tnum",
                            color = ProposalCTokens.BambooGreen
                        )
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "结余",
                        style = TextStyle(fontFamily = fonts.sans, fontSize = 11.sp, color = ProposalCTokens.InkSecondary)
                    )
                    Text(
                        text = "+${PreviewSampleData.formatAmount(PreviewSampleData.MONTHLY_BALANCE_MINOR)}",
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            fontFeatureSettings = "tnum",
                            color = ProposalCTokens.InkBlack
                        )
                    )
                }
            }
        }

        // 双色比例基线
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(ProposalCTokens.HempPaper)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.23f)
                    .background(ProposalCTokens.DeepTeal)
            )
        }
    }
}

@Composable
private fun ProposalCDayHeader(group: PreviewDayGroup, topGap: Int) {
    val fonts = LocalPreviewFontSet.current
    Column(modifier = Modifier.padding(top = topGap.dp, bottom = 2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${group.dateLabel} · ${group.weekdayLabel}",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                    color = ProposalCTokens.InkBlack
                )
            )
            val summary = buildString {
                if (group.dayIncomeMinor > 0L) {
                    append("收 ${PreviewSampleData.formatAmount(group.dayIncomeMinor)}  ")
                }
                append("支 ${PreviewSampleData.formatAmount(group.dayExpenseMinor)}")
            }
            Text(
                text = summary,
                style = TextStyle(
                    fontFamily = fonts.numeric,
                    fontSize = 11.sp,
                    fontFeatureSettings = "tnum",
                    color = ProposalCTokens.InkSecondary
                )
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.85.dp)
                .background(ProposalCTokens.InkBlack.copy(alpha = 0.2f))
        )
    }
}

@Composable
private fun ProposalCTransactionRow(item: PreviewTransaction) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(ProposalCTokens.HempPaper),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = previewIcon(item.icon),
                contentDescription = item.primaryCategory,
                tint = if (item.type == TransactionType.INCOME) ProposalCTokens.BambooGreen else ProposalCTokens.DeepTeal,
                modifier = Modifier.size(15.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = item.primaryCategory,
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = ProposalCTokens.InkBlack
                    )
                )
                if (item.subCategory != null) {
                    Box(
                        modifier = Modifier
                            .background(ProposalCTokens.HempPaper, RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = item.subCategory,
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontSize = 10.sp,
                                color = ProposalCTokens.InkSecondary
                            )
                        )
                    }
                }
            }
            Text(
                text = "${item.note} · ${item.timeText}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontSize = 11.sp,
                    color = ProposalCTokens.InkMuted
                )
            )
        }

        val sign = if (item.type == TransactionType.INCOME) "+" else "-"
        val color = if (item.type == TransactionType.INCOME) ProposalCTokens.BambooGreen else ProposalCTokens.InkBlack
        Text(
            text = "$sign${PreviewSampleData.formatAmount(item.amountMinor)}",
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

@Composable
private fun ProposalCPaperBottomBar() {
    val fonts = LocalPreviewFontSet.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ProposalCTokens.PaperWhite)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.75.dp)
                .background(ProposalCTokens.PencilLine)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 14.dp),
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
                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                                .width(20.dp)
                                .height(2.dp)
                                .background(if (selected) ProposalCTokens.DeepTeal else ProposalCTokens.PaperWhite)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = previewIcon(icon),
                                contentDescription = label,
                                tint = if (selected) ProposalCTokens.DeepTeal else ProposalCTokens.InkSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = label,
                                style = TextStyle(
                                    fontFamily = fonts.sans,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    fontSize = 12.sp,
                                    color = if (selected) ProposalCTokens.DeepTeal else ProposalCTokens.InkSecondary
                                )
                            )
                        }
                        Spacer(modifier = Modifier.height(5.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            // 深黛青实体印章感记一笔方扣
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(34.dp)
                    .background(ProposalCTokens.DeepTeal, RoundedCornerShape(9.dp))
                    .border(
                        0.75.dp,
                        ProposalCTokens.SealInnerLine.copy(alpha = 0.45f),
                        RoundedCornerShape(9.dp)
                    )
                    .testTag("proposal_c_add_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.ADD),
                    contentDescription = "记一笔",
                    tint = ProposalCTokens.PaperWhite,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}
