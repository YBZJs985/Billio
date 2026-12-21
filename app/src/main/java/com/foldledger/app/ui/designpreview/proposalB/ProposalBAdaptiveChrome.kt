package com.foldledger.app.ui.designpreview.proposalB

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.PreviewSampleData
import com.foldledger.app.ui.designpreview.PreviewTransaction
import com.foldledger.app.ui.designpreview.SplitAmountText
import com.foldledger.app.ui.designpreview.precisionSurface
import com.foldledger.app.ui.designpreview.previewIcon

/**
 * 方案 B 精密纵向导航栏（默认右侧，可切换至左侧）。
 * 整合国际橙微倒角“+ 记一笔”主按钮与 2.5dp 垂直橙色指示灯。
 */
@Composable
internal fun ProposalBNavigationRail(
    railSide: NavRailSide,
    isEntryActive: Boolean,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = modifier
            .width(68.dp)
            .fillMaxHeight()
            .background(ProposalBTokens.Surface)
            .testTag("proposal_b_nav_rail")
    ) {
        if (railSide == NavRailSide.RIGHT) {
            Box(
                modifier = Modifier
                    .width(0.75.dp)
                    .fillMaxHeight()
                    .background(ProposalBTokens.Border)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(vertical = 16.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "记账",
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        letterSpacing = 0.8.sp,
                        color = ProposalBTokens.InkSecondary
                    )
                )

                val navItems = listOf(
                    Triple("账单", PreviewIconKey.LEDGER, true),
                    Triple("统计", PreviewIconKey.STATS, false),
                    Triple("管理", PreviewIconKey.SETTINGS, false)
                )
                navItems.forEach { (label, icon, selected) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .then(
                                if (selected) {
                                    Modifier
                                        .background(ProposalBTokens.Canvas, RoundedCornerShape(8.dp))
                                        .border(0.75.dp, ProposalBTokens.Border, RoundedCornerShape(8.dp))
                                } else {
                                    Modifier
                                }
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (selected && railSide == NavRailSide.LEFT) {
                            Box(
                                modifier = Modifier
                                    .width(2.5.dp)
                                    .height(22.dp)
                                    .background(ProposalBTokens.AccentOrange)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = previewIcon(icon),
                                contentDescription = label,
                                tint = if (selected) ProposalBTokens.InkPrimary else ProposalBTokens.InkSecondary,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = label,
                                style = TextStyle(
                                    fontFamily = fonts.sans,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    fontSize = 10.5.sp,
                                    color = if (selected) ProposalBTokens.InkPrimary else ProposalBTokens.InkSecondary
                                )
                            )
                        }
                        if (selected && railSide == NavRailSide.RIGHT) {
                            Box(
                                modifier = Modifier
                                    .width(2.5.dp)
                                    .height(22.dp)
                                    .background(ProposalBTokens.AccentOrange)
                            )
                        }
                    }
                }
            }

            // 右手拇指热区：记一笔快捷方块键
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .precisionSurface(
                        cornerRadius = 10.dp,
                        backgroundColor = if (isEntryActive) ProposalBTokens.DarkActiveBlock else ProposalBTokens.AccentOrange,
                        borderColor = if (isEntryActive) ProposalBTokens.DarkActiveBlock else ProposalBTokens.AccentOrange,
                        topBevelHighlightColor = ProposalBTokens.TopBevel.copy(alpha = 0.28f),
                        shadowColor = ProposalBTokens.Shadow,
                        elevationDp = 1.5.dp
                    )
                    .testTag("proposal_b_rail_add_btn"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = previewIcon(if (isEntryActive) PreviewIconKey.CHECK else PreviewIconKey.ADD),
                    contentDescription = "记一笔",
                    tint = ProposalBTokens.InkOnDark,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isEntryActive) "记账中" else "记一笔",
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                        color = ProposalBTokens.InkOnDark
                    )
                )
            }
        }

        if (railSide == NavRailSide.LEFT) {
            Box(
                modifier = Modifier
                    .width(0.75.dp)
                    .fillMaxHeight()
                    .background(ProposalBTokens.Border)
            )
        }
    }
}

/**
 * P1 内屏横屏首页右栏：选中账单详析与结构分布互补面板（不与左栏重复展示账单流水）。
 */
@Composable
internal fun ProposalBSelectedTxDetailPane(
    transaction: PreviewTransaction,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    Column(
        modifier = modifier
            .fillMaxHeight()
            .precisionSurface(
                cornerRadius = 12.dp,
                backgroundColor = ProposalBTokens.Surface,
                borderColor = ProposalBTokens.Border,
                topBevelHighlightColor = ProposalBTokens.TopBevel,
                shadowColor = ProposalBTokens.Shadow,
                elevationDp = 1.5.dp
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 6.dp, height = 12.dp)
                            .background(ProposalBTokens.AccentOrange, RoundedCornerShape(1.dp))
                    )
                    Text(
                        text = "账目详情",
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = ProposalBTokens.InkPrimary
                        )
                    )
                }
                Text(
                    text = "#${transaction.id.toString().padStart(4, '0')}",
                    style = TextStyle(
                        fontFamily = fonts.numeric,
                        fontSize = 11.5.sp,
                        fontFeatureSettings = "tnum",
                        color = ProposalBTokens.InkMuted
                    )
                )
            }

            // 选中账单精密读数槽
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ProposalBTokens.Canvas, RoundedCornerShape(9.dp))
                    .border(0.75.dp, ProposalBTokens.Border, RoundedCornerShape(9.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .background(ProposalBTokens.Surface, RoundedCornerShape(8.dp))
                                .border(0.75.dp, ProposalBTokens.Border, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = previewIcon(transaction.icon),
                                contentDescription = transaction.primaryCategory,
                                tint = ProposalBTokens.InkPrimary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Column {
                            Text(
                                text = listOfNotNull(transaction.primaryCategory, transaction.subCategory).joinToString(" / "),
                                style = TextStyle(
                                    fontFamily = fonts.sans,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = ProposalBTokens.InkPrimary
                                )
                            )
                            Text(
                                text = "12月3日 周四 · ${transaction.timeText}",
                                style = TextStyle(
                                    fontFamily = fonts.numeric,
                                    fontSize = 11.sp,
                                    fontFeatureSettings = "tnum",
                                    color = ProposalBTokens.InkSecondary
                                )
                            )
                        }
                    }

                    val sign = if (transaction.type == TransactionType.INCOME) "+" else "-"
                    SplitAmountText(
                        symbol = "$sign¥",
                        amountText = PreviewSampleData.formatAmount(transaction.amountMinor),
                        symbolStyle = TextStyle(
                            fontFamily = fonts.numeric,
                            fontSize = 14.sp,
                            color = ProposalBTokens.InkSecondary
                        ),
                        intStyle = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp,
                            color = ProposalBTokens.InkPrimary
                        ),
                        decStyle = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = ProposalBTokens.InkPrimary
                        )
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.75.dp)
                        .background(ProposalBTokens.Hairline)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "备注",
                        style = TextStyle(fontFamily = fonts.sans, fontSize = 12.sp, color = ProposalBTokens.InkSecondary)
                    )
                    Text(
                        text = transaction.note,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.End,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.5.sp,
                            color = ProposalBTokens.InkPrimary
                        )
                    )
                }
            }

            // 今日消费构成刻尺（互补分析，非重复流水）
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "今日分类占比",
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = ProposalBTokens.InkSecondary
                        )
                    )
                    Text(
                        text = "共 4 笔 · ¥184.50",
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontSize = 11.5.sp,
                            fontFeatureSettings = "tnum",
                            color = ProposalBTokens.InkMuted
                        )
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .background(ProposalBTokens.SurfaceStrip, RoundedCornerShape(4.dp)),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(modifier = Modifier.weight(0.49f).fillMaxHeight().background(ProposalBTokens.DarkActiveBlock, RoundedCornerShape(3.dp)))
                    Box(modifier = Modifier.weight(0.48f).fillMaxHeight().background(ProposalBTokens.AccentOrange, RoundedCornerShape(3.dp)))
                    Box(modifier = Modifier.weight(0.03f).fillMaxHeight().background(ProposalBTokens.InkMuted, RoundedCornerShape(3.dp)))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("餐饮 49.1%", style = TextStyle(fontFamily = fonts.sans, fontSize = 11.sp, color = ProposalBTokens.InkSecondary))
                    Text("购物 47.7%", style = TextStyle(fontFamily = fonts.sans, fontSize = 11.sp, color = ProposalBTokens.AccentOrange))
                    Text("交通 3.2%", style = TextStyle(fontFamily = fonts.sans, fontSize = 11.sp, color = ProposalBTokens.InkMuted))
                }
            }
        }

        // 底部互补操作区
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .precisionSurface(
                        cornerRadius = 8.dp,
                        backgroundColor = ProposalBTokens.Canvas,
                        borderColor = ProposalBTokens.Border,
                        topBevelHighlightColor = ProposalBTokens.TopBevel,
                        shadowColor = ProposalBTokens.Shadow,
                        elevationDp = 1.dp
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "编辑此笔",
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = ProposalBTokens.InkPrimary
                    )
                )
            }
            Row(
                modifier = Modifier
                    .weight(1.3f)
                    .height(42.dp)
                    .precisionSurface(
                        cornerRadius = 8.dp,
                        backgroundColor = ProposalBTokens.AccentOrange,
                        borderColor = ProposalBTokens.AccentOrange,
                        topBevelHighlightColor = ProposalBTokens.TopBevel.copy(alpha = 0.25f),
                        shadowColor = ProposalBTokens.Shadow,
                        elevationDp = 1.5.dp
                    )
                    .testTag("proposal_b_add_btn"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.ADD),
                    contentDescription = "记一笔",
                    tint = ProposalBTokens.InkOnDark,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "记一笔",
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = ProposalBTokens.InkOnDark
                    )
                )
            }
        }
    }
}
