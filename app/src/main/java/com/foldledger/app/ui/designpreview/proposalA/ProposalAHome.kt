package com.foldledger.app.ui.designpreview.proposalA

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import com.foldledger.app.ui.designpreview.tactileRaised
import com.foldledger.app.ui.designpreview.tactileRecessed

@Composable
fun ProposalAOuterHomeScreen(modifier: Modifier = Modifier) {
    val fonts = LocalPreviewFontSet.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ProposalATokens.Canvas)
            .testTag("proposal_a_home_root")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp)
                .padding(top = 10.dp)
        ) {
            ProposalAHomeTopBar(fonts.sans)
            Spacer(modifier = Modifier.height(8.dp))
            ProposalASummaryCard()
            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PreviewSampleData.dayGroups.forEach { group ->
                    item(key = group.dateLabel) {
                        ProposalADayGroupSection(group = group)
                    }
                }
            }
        }

        // 悬浮底栏后方平滑淡出底幕，防止下方列表残缺文字透过缝隙
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(86.dp)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        colors = listOf(
                            ProposalATokens.Canvas.copy(alpha = 0f),
                            ProposalATokens.Canvas.copy(alpha = 0.92f),
                            ProposalATokens.Canvas
                        )
                    )
                )
        )

        ProposalAFloatingDock(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun ProposalAHomeTopBar(sans: androidx.compose.ui.text.font.FontFamily) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "记账",
                style = TextStyle(
                    fontFamily = sans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = ProposalATokens.InkPrimary
                )
            )
            Row(
                modifier = Modifier
                    .tactileRaised(
                        cornerRadius = 11.dp,
                        backgroundColor = ProposalATokens.SurfaceRaised,
                        lightShadowColor = ProposalATokens.LightShadow,
                        darkShadowColor = ProposalATokens.DarkShadow,
                        elevationDp = 2.dp,
                        blurRadiusDp = 5.dp
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = PreviewSampleData.MONTH_LABEL_CN,
                    style = TextStyle(
                        fontFamily = sans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = ProposalATokens.InkPrimary
                    )
                )
                Icon(
                    imageVector = previewIcon(PreviewIconKey.CHEVRON_DOWN),
                    contentDescription = "切换月份",
                    tint = ProposalATokens.InkSecondary,
                    modifier = Modifier.size(13.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .size(32.dp)
                .tactileRaised(
                    cornerRadius = 16.dp,
                    backgroundColor = ProposalATokens.SurfaceRaised,
                    lightShadowColor = ProposalATokens.LightShadow,
                    darkShadowColor = ProposalATokens.DarkShadow,
                    elevationDp = 2.dp,
                    blurRadiusDp = 5.dp
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = previewIcon(PreviewIconKey.SEARCH),
                contentDescription = "搜索",
                tint = ProposalATokens.InkPrimary,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun ProposalASummaryCard() {
    val fonts = LocalPreviewFontSet.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .tactileRaised(
                cornerRadius = 20.dp,
                backgroundColor = ProposalATokens.SurfaceRaised,
                lightShadowColor = ProposalATokens.LightShadow,
                darkShadowColor = ProposalATokens.DarkShadow,
                topHighlightBorderColor = ProposalATokens.TopHighlight,
                borderColor = ProposalATokens.HairlineBorder,
                elevationDp = 3.dp,
                blurRadiusDp = 8.dp
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "本月支出",
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontSize = 11.sp,
                        color = ProposalATokens.InkSecondary
                    )
                )
                SplitAmountText(
                    symbol = "¥",
                    amountText = PreviewSampleData.formatAmount(PreviewSampleData.MONTHLY_EXPENSE_MINOR),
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
                        fontSize = 17.sp,
                        color = ProposalATokens.InkPrimary
                    )
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "收入",
                        style = TextStyle(fontFamily = fonts.sans, fontSize = 11.sp, color = ProposalATokens.InkSecondary)
                    )
                    Text(
                        text = PreviewSampleData.formatAmount(PreviewSampleData.MONTHLY_INCOME_MINOR),
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            fontFeatureSettings = "tnum",
                            color = ProposalATokens.IncomeAccent
                        )
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "结余",
                        style = TextStyle(fontFamily = fonts.sans, fontSize = 11.sp, color = ProposalATokens.InkSecondary)
                    )
                    Text(
                        text = "+${PreviewSampleData.formatAmount(PreviewSampleData.MONTHLY_BALANCE_MINOR)}",
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            fontFeatureSettings = "tnum",
                            color = ProposalATokens.InkPrimary
                        )
                    )
                }
            }
        }

        // 轻凹槽收支比例尺
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .tactileRecessed(
                    cornerRadius = 3.dp,
                    backgroundColor = ProposalATokens.SurfaceRecessed,
                    topInnerShadowColor = ProposalATokens.InnerShadow
                )
                .clip(RoundedCornerShape(3.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.23f)
                    .background(ProposalATokens.ExpenseAccent, RoundedCornerShape(3.dp))
            )
        }
    }
}

@Composable
private fun ProposalADayGroupSection(group: PreviewDayGroup) {
    val fonts = LocalPreviewFontSet.current
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${group.dateLabel} ${group.weekdayLabel}",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    color = ProposalATokens.InkSecondary
                )
            )
            val daySummary = buildString {
                if (group.dayIncomeMinor > 0L) {
                    append("收 ${PreviewSampleData.formatAmount(group.dayIncomeMinor)}  ")
                }
                append("支 ${PreviewSampleData.formatAmount(group.dayExpenseMinor)}")
            }
            Text(
                text = daySummary,
                style = TextStyle(
                    fontFamily = fonts.numeric,
                    fontSize = 11.sp,
                    fontFeatureSettings = "tnum",
                    color = ProposalATokens.InkMuted
                )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .tactileRaised(
                    cornerRadius = 18.dp,
                    backgroundColor = ProposalATokens.SurfaceRaised,
                    lightShadowColor = ProposalATokens.LightShadow,
                    darkShadowColor = ProposalATokens.DarkShadow,
                    topHighlightBorderColor = ProposalATokens.TopHighlight,
                    borderColor = ProposalATokens.HairlineBorder,
                    elevationDp = 2.5.dp,
                    blurRadiusDp = 6.dp
                )
        ) {
            group.items.forEachIndexed { index, item ->
                ProposalATransactionRow(item = item)
                if (index < group.items.lastIndex) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 52.dp, end = 12.dp)
                            .height(0.7.dp)
                            .background(ProposalATokens.Divider)
                    )
                }
            }
        }
    }
}

@Composable
private fun ProposalATransactionRow(item: PreviewTransaction) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .tactileRecessed(
                    cornerRadius = 16.dp,
                    backgroundColor = ProposalATokens.SurfaceRecessedSoft,
                    topInnerShadowColor = ProposalATokens.InnerShadow
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = previewIcon(item.icon),
                contentDescription = item.primaryCategory,
                tint = if (item.type == TransactionType.INCOME) ProposalATokens.IncomeAccent else ProposalATokens.InkPrimary,
                modifier = Modifier.size(16.dp)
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
                        color = ProposalATokens.InkPrimary
                    )
                )
                if (item.subCategory != null) {
                    Text(
                        text = "· ${item.subCategory}",
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontSize = 11.5.sp,
                            color = ProposalATokens.InkSecondary
                        )
                    )
                }
            }
            Text(
                text = "${item.note}  ${item.timeText}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontSize = 11.sp,
                    color = ProposalATokens.InkMuted
                )
            )
        }

        val sign = if (item.type == TransactionType.INCOME) "+" else "-"
        val amountColor = if (item.type == TransactionType.INCOME) ProposalATokens.IncomeAccent else ProposalATokens.InkPrimary
        Text(
            text = "$sign${PreviewSampleData.formatAmount(item.amountMinor)}",
            style = TextStyle(
                fontFamily = fonts.numeric,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                fontFeatureSettings = "tnum",
                color = amountColor
            )
        )
    }
}

@Composable
private fun ProposalAFloatingDock(modifier: Modifier = Modifier) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .tactileRaised(
                cornerRadius = 22.dp,
                backgroundColor = ProposalATokens.SurfaceRaised,
                lightShadowColor = ProposalATokens.LightShadow,
                darkShadowColor = ProposalATokens.DarkShadow,
                topHighlightBorderColor = ProposalATokens.TopHighlight,
                borderColor = ProposalATokens.HairlineBorder,
                elevationDp = 4.dp,
                blurRadiusDp = 10.dp
            )
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        val navItems = listOf(
            Triple("账单", PreviewIconKey.LEDGER, true),
            Triple("统计", PreviewIconKey.STATS, false),
            Triple("管理", PreviewIconKey.SETTINGS, false)
        )
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            navItems.forEach { (label, icon, selected) ->
                val itemModifier = if (selected) {
                    Modifier
                        .weight(1f)
                        .height(40.dp)
                        .tactileRecessed(
                            cornerRadius = 15.dp,
                            backgroundColor = ProposalATokens.SurfaceRecessedSoft,
                            topInnerShadowColor = ProposalATokens.InnerShadow
                        )
                } else {
                    Modifier
                        .weight(1f)
                        .height(40.dp)
                }
                Row(
                    modifier = itemModifier,
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = previewIcon(icon),
                        contentDescription = label,
                        tint = if (selected) ProposalATokens.InkPrimary else ProposalATokens.InkSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = label,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 12.sp,
                            color = if (selected) ProposalATokens.InkPrimary else ProposalATokens.InkSecondary
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Box(
            modifier = Modifier
                .size(40.dp)
                .tactileRaised(
                    cornerRadius = 20.dp,
                    backgroundColor = ProposalATokens.PrimaryActionBg,
                    lightShadowColor = ProposalATokens.LightShadow,
                    darkShadowColor = ProposalATokens.DarkShadow,
                    elevationDp = 2.5.dp,
                    blurRadiusDp = 5.dp
                )
                .clip(CircleShape)
                .testTag("proposal_a_add_btn"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = previewIcon(PreviewIconKey.ADD),
                contentDescription = "记一笔",
                tint = ProposalATokens.PrimaryActionText,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}
