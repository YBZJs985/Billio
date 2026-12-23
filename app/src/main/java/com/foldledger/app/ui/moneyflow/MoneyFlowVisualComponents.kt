package com.foldledger.app.ui.moneyflow

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.moneyflow.MoneyFlowContactSummary
import com.foldledger.app.core.data.moneyflow.MoneyFlowImageStore
import com.foldledger.app.core.data.moneyflow.MoneyFlowItemStatus
import com.foldledger.app.core.data.moneyflow.MoneyFlowOverviewSnapshot
import com.foldledger.app.core.data.moneyflow.MoneyFlowScope
import com.foldledger.app.core.database.entity.MoneyFlowContactKind
import com.foldledger.app.core.database.entity.MoneyFlowItemKind
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.LedgerRecordAmount
import com.foldledger.app.ui.components.LedgerRecordRow
import com.foldledger.app.ui.components.LedgerRecordStatus
import com.foldledger.app.ui.components.tintFromToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal fun formatCompactMoney(minor: Long): String {
    val full = MoneyFormatter.formatDisplay(minor)
    return if (minor % 100L == 0L) full.removeSuffix(".00") else full
}

internal fun formatEpochDateTime(epochMs: Long): String {
    val zdt = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())
    return DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm").format(zdt)
}

internal fun formatEpochDateShort(epochMs: Long): String {
    val zdt = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())
    return DateTimeFormatter.ofPattern("MM/dd HH:mm").format(zdt)
}

internal fun formatDueCountdown(dueDay: Long?, daysUntil: Long?): String? {
    if (dueDay == null || daysUntil == null) return null
    val dateStr = LocalDate.ofEpochDay(dueDay).format(DateTimeFormatter.ofPattern("M/d"))
    return when {
        daysUntil < 0L -> "已逾期 ${-daysUntil} 天"
        daysUntil == 0L -> "今天到期"
        daysUntil == 1L -> "明天到期"
        daysUntil <= 7L -> "${daysUntil} 天后到期"
        else -> "约定 $dateStr"
    }
}

internal fun statusPillTint(status: MoneyFlowItemStatus): FoldLedgerTint = when (status) {
    MoneyFlowItemStatus.OVERDUE -> FoldLedgerTint.DANGER
    MoneyFlowItemStatus.PARTIAL -> FoldLedgerTint.BLUE
    MoneyFlowItemStatus.SETTLED -> FoldLedgerTint.GREEN
    MoneyFlowItemStatus.WAIVED, MoneyFlowItemStatus.PARTIAL_WRITTEN_OFF -> FoldLedgerTint.VIOLET
    MoneyFlowItemStatus.CANCELLED -> FoldLedgerTint.SLATE
    MoneyFlowItemStatus.UNPAID -> FoldLedgerTint.SLATE
}

internal fun statusSemanticInk(status: MoneyFlowItemStatus): Color = when (status) {
    MoneyFlowItemStatus.OVERDUE -> Colors.MoneyFlowBorrowedInk
    MoneyFlowItemStatus.PARTIAL -> Colors.MoneyFlowReceivableInk
    MoneyFlowItemStatus.SETTLED -> Colors.MoneyFlowLentInk
    MoneyFlowItemStatus.WAIVED, MoneyFlowItemStatus.PARTIAL_WRITTEN_OFF -> Colors.MoneyFlowWaivedInk
    MoneyFlowItemStatus.CANCELLED -> Colors.InkMuted
    MoneyFlowItemStatus.UNPAID -> Colors.InkSecondary
}

/**
 * 借鉴订阅卡片方案 B：在卡片右下角叠加低饱和径向柔和晕影，
 * 既区分「别人欠我 / 待收项目款 / 我欠别人」，又保持白卡/暗卡清爽克制的高质感。
 */
internal fun Modifier.moneyFlowCardGlow(kind: MoneyFlowItemKind?): Modifier {
    val colors = when (kind) {
        MoneyFlowItemKind.LENT_OUT -> listOf(
            Colors.MoneyFlowGlowLentCenter,
            Colors.MoneyFlowGlowLentMid,
            Colors.MoneyFlowGlowLentEdge
        )
        MoneyFlowItemKind.RECEIVABLE -> listOf(
            Colors.MoneyFlowGlowReceivableCenter,
            Colors.MoneyFlowGlowReceivableMid,
            Colors.MoneyFlowGlowReceivableEdge
        )
        MoneyFlowItemKind.BORROWED_IN -> listOf(
            Colors.MoneyFlowGlowBorrowedCenter,
            Colors.MoneyFlowGlowBorrowedMid,
            Colors.MoneyFlowGlowBorrowedEdge
        )
        null -> return this
    }
    return drawBehind {
        val radius = minOf(size.width * .56f, 156.dp.toPx())
        val center = Offset(size.width - radius * .16f, size.height - radius * .12f)
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to colors[0],
                    0.46f to colors[1],
                    .80f to colors[1].copy(alpha = colors[1].alpha * .20f),
                    1f to colors[2]
                ),
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )
    }
}

/**
 * 仅在存在「部分归还/部分收款」时展示的紧凑圆环进度指示器（置于卡片右上角）。
 */
@Composable
internal fun MoneyFlowProgressRing(
    paidFraction: Float,
    waivedFraction: Float,
    paidColor: Color,
    waivedColor: Color = Colors.MoneyFlowWaivedInk,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    center: (@Composable () -> Unit)? = null
) {
    val reduceMotion = LocalReduceMotion.current
    val animPaid by animateFloatAsState(
        targetValue = paidFraction.coerceIn(0f, 1f),
        animationSpec = FoldLedgerMotion.settle(if (reduceMotion) 0 else FoldLedgerMotion.MICRO_MS),
        label = "mf_ring_paid"
    )
    val animWaived by animateFloatAsState(
        targetValue = waivedFraction.coerceIn(0f, (1f - paidFraction).coerceAtLeast(0f)),
        animationSpec = FoldLedgerMotion.settle(if (reduceMotion) 0 else FoldLedgerMotion.MICRO_MS),
        label = "mf_ring_waived"
    )
    val trackColor = Colors.SoftRecessedBg
    val pct = ((paidFraction + waivedFraction) * 100f).toInt().coerceIn(1, 99)

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 3.2.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            val paidSweep = 360f * animPaid
            if (paidSweep > 0.5f) {
                drawArc(
                    color = paidColor,
                    startAngle = -90f,
                    sweepAngle = paidSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
            val waivedSweep = 360f * animWaived
            if (waivedSweep > 0.5f) {
                drawArc(
                    color = waivedColor.copy(alpha = 0.78f),
                    startAngle = -90f + paidSweep,
                    sweepAngle = waivedSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        if (center != null) center() else Text(
            text = "$pct%",
            style = TextStyle(
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                color = Colors.InkPrimary,
                fontFeatureSettings = "tnum"
            ),
            maxLines = 1
        )
    }
}

/**
 * 曜石黑编辑式「款项往来」头寸总览舞台：
 * - 顶部轻量切换「全部往来 / 个人借还 / 商业待收」；
 * - 三向资金流严格分列，绝不混淆借贷方向；
 * - 底部内置自定义 Canvas 三向占比刻度条与紧急提醒入口。
 */
@Composable
internal fun MoneyFlowHeroStage(
    snapshot: MoneyFlowOverviewSnapshot,
    scope: MoneyFlowScope,
    onScopeSelect: (MoneyFlowScope) -> Unit,
    onFilterOverdue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    val lent = snapshot.totalLentOutRemainingMinor
    val receivable = snapshot.totalReceivableRemainingMinor
    val borrowed = snapshot.totalBorrowedInRemainingMinor

    val visibleLent = if (scope == MoneyFlowScope.COMMERCIAL) 0L else lent
    val visibleReceivable = if (scope == MoneyFlowScope.PERSONAL) 0L else receivable
    val visibleBorrowed = if (scope == MoneyFlowScope.COMMERCIAL) 0L else borrowed
    val totalMag = (visibleLent + visibleReceivable + visibleBorrowed).coerceAtLeast(1L)

    val lentFrac by animateFloatAsState(
        targetValue = if (visibleLent > 0L) (visibleLent.toDouble() / totalMag).toFloat() else 0f,
        animationSpec = FoldLedgerMotion.settle(if (reduceMotion) 0 else FoldLedgerMotion.PANEL_ENTER_MS),
        label = "hero_lent_frac"
    )
    val recFrac by animateFloatAsState(
        targetValue = if (visibleReceivable > 0L) (visibleReceivable.toDouble() / totalMag).toFloat() else 0f,
        animationSpec = FoldLedgerMotion.settle(if (reduceMotion) 0 else FoldLedgerMotion.PANEL_ENTER_MS),
        label = "hero_rec_frac"
    )
    val borFrac by animateFloatAsState(
        targetValue = if (visibleBorrowed > 0L) (visibleBorrowed.toDouble() / totalMag).toFloat() else 0f,
        animationSpec = FoldLedgerMotion.settle(if (reduceMotion) 0 else FoldLedgerMotion.PANEL_ENTER_MS),
        label = "hero_bor_frac"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(Workspace.CardShape)
            .background(Colors.HeroCardBg)
            .border(BorderStroke(Workspace.BorderHairline, Colors.HeroCardBorder), Workspace.CardShape)
            .padding(horizontal = 16.dp, vertical = 15.dp)
            .testTag("money_flow_hero_stage"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 作用域分段胶囊
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MoneyFlowScope.entries.forEach { entry ->
                val selected = entry == scope
                val interaction = remember(entry) { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .clip(Workspace.PillShape)
                        .background(if (selected) Colors.MoneyFlowHeroChipActiveBg else Colors.MoneyFlowHeroChipBg)
                        .clickable(interaction, null, role = Role.Tab) { onScopeSelect(entry) }
                        .padding(horizontal = 11.dp, vertical = 5.dp)
                        .testTag("scope_${entry.name.lowercase()}")
                ) {
                    Text(
                        text = entry.label,
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) Colors.MoneyFlowHeroChipActiveInk else Colors.HeroCardSecondary
                    )
                }
            }
        }

        // 核心头寸读数区（随作用域动态聚焦主数字，杜绝单调平铺）
        when (scope) {
            MoneyFlowScope.ALL -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HeroLaneReadout(
                        label = "别人欠我",
                        amountMinor = lent,
                        dotColor = Colors.MoneyFlowHeroLent,
                        subText = "${snapshot.lentOutPeopleCount} 人",
                        modifier = Modifier.weight(1f)
                    )
                    HeroLaneReadout(
                        label = "待收项目款",
                        amountMinor = receivable,
                        dotColor = Colors.MoneyFlowHeroReceivable,
                        subText = "${snapshot.receivablePayerCount} 方",
                        modifier = Modifier.weight(1f)
                    )
                    HeroLaneReadout(
                        label = "我欠别人",
                        amountMinor = borrowed,
                        dotColor = Colors.MoneyFlowHeroBorrowed,
                        subText = "${snapshot.borrowedInPeopleCount} 人",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            MoneyFlowScope.PERSONAL -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    HeroLaneReadout(
                        label = "别人欠我",
                        amountMinor = lent,
                        dotColor = Colors.MoneyFlowHeroLent,
                        subText = "${snapshot.lentOutPeopleCount} 人未结清",
                        large = true,
                        modifier = Modifier.weight(1f)
                    )
                    HeroLaneReadout(
                        label = "我欠别人",
                        amountMinor = borrowed,
                        dotColor = Colors.MoneyFlowHeroBorrowed,
                        subText = "${snapshot.borrowedInPeopleCount} 人未结清",
                        large = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            MoneyFlowScope.COMMERCIAL -> {
                HeroLaneReadout(
                    label = "未结待收项目款",
                    amountMinor = receivable,
                    dotColor = Colors.MoneyFlowHeroReceivable,
                    subText = "${snapshot.receivablePayerCount} 个付款方 · 实收前不计入收入",
                    large = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 资金流向比例刻度条
        val hasVolume = visibleLent + visibleReceivable + visibleBorrowed > 0L
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(Workspace.PillShape)
        ) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(Colors.HeroCardTrack, cornerRadius = radius)
            if (hasVolume) {
                val gapPx = 3.dp.toPx()
                val segments = listOf(
                    lentFrac to Colors.MoneyFlowHeroLent,
                    recFrac to Colors.MoneyFlowHeroReceivable,
                    borFrac to Colors.MoneyFlowHeroBorrowed
                ).filter { it.first > 0.005f }
                val totalGap = gapPx * (segments.size - 1).coerceAtLeast(0)
                val usable = (size.width - totalGap).coerceAtLeast(0f)
                var x = 0f
                segments.forEachIndexed { idx, (frac, color) ->
                    val w = if (idx == segments.lastIndex) (size.width - x).coerceAtLeast(0f) else (usable * frac).coerceAtLeast(size.height)
                    if (w > 0f) {
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(x, 0f),
                            size = Size(w.coerceAtMost(size.width - x), size.height),
                            cornerRadius = radius
                        )
                        x += w + gapPx
                    }
                }
            }
        }

        // 底部摘要与逾期快速筛选
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (snapshot.activeContactCount == 0 && snapshot.settledContactCount == 0) {
                    "独立于日常收支 · 保护消费统计"
                } else {
                    "${snapshot.activeContactCount} 方未结清 · ${snapshot.openItemCount} 笔进行中"
                },
                fontSize = 11.5.sp,
                color = Colors.HeroCardSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (snapshot.overdueItemCount > 0) {
                val overdueSource = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .clip(Workspace.PillShape)
                        .background(Colors.MoneyFlowHeroBorrowed.copy(alpha = 0.22f))
                        .clickable(overdueSource, null, role = Role.Button, onClick = onFilterOverdue)
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "${snapshot.overdueItemCount} 笔已逾期",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Colors.MoneyFlowHeroBorrowed
                    )
                }
            } else if (snapshot.dueSoonItemCount > 0) {
                Text(
                    text = "${snapshot.dueSoonItemCount} 笔近期到期",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Colors.MoneyFlowHeroReceivable
                )
            }
        }
    }
}

@Composable
private fun HeroLaneReadout(
    label: String,
    amountMinor: Long,
    dotColor: Color,
    subText: String,
    modifier: Modifier = Modifier,
    large: Boolean = false
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
            Text(
                text = label,
                fontSize = 11.5.sp,
                color = Colors.HeroCardSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        val text = formatCompactMoney(amountMinor)
        val fontSize = when {
            large && text.length > 10 -> 20.sp
            large -> 24.sp
            text.length > 10 -> 14.5.sp
            text.length > 8 -> 16.sp
            else -> 18.sp
        }
        Text(
            text = text,
            style = TextStyle(
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                color = Colors.HeroCardInk,
                fontFeatureSettings = "tnum"
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subText,
            fontSize = 10.5.sp,
            color = Colors.HeroCardSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * 双层语义进度条（区分「真实归还/到账」与「主动免除/核销」，不混淆口径）。
 */
@Composable
internal fun MoneyFlowDualProgressBar(
    paidFraction: Float,
    waivedFraction: Float,
    paidColor: Color,
    waivedColor: Color = Colors.MoneyFlowWaivedInk,
    modifier: Modifier = Modifier,
    height: Dp = 5.dp
) {
    val reduceMotion = LocalReduceMotion.current
    val animPaid by animateFloatAsState(
        targetValue = paidFraction.coerceIn(0f, 1f),
        animationSpec = FoldLedgerMotion.settle(if (reduceMotion) 0 else FoldLedgerMotion.MICRO_MS),
        label = "mf_paid_bar"
    )
    val animWaived by animateFloatAsState(
        targetValue = waivedFraction.coerceIn(0f, (1f - paidFraction).coerceAtLeast(0f)),
        animationSpec = FoldLedgerMotion.settle(if (reduceMotion) 0 else FoldLedgerMotion.MICRO_MS),
        label = "mf_waived_bar"
    )
    val trackColor = Colors.SoftRecessedBg
    Canvas(modifier = modifier.fillMaxWidth().height(height).clip(Workspace.PillShape)) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(trackColor, cornerRadius = radius)
        val paidW = size.width * animPaid
        if (paidW > 0.5f) {
            drawRoundRect(paidColor, Offset.Zero, Size(paidW, size.height), cornerRadius = radius)
        }
        val waivedW = size.width * animWaived
        if (waivedW > 0.5f) {
            drawRoundRect(
                color = waivedColor.copy(alpha = 0.72f),
                topLeft = Offset(paidW, 0f),
                size = Size(waivedW.coerceAtMost(size.width - paidW), size.height),
                cornerRadius = radius
            )
        }
    }
}

@Composable
internal fun MoneyFlowAvatar(
    name: String,
    kind: MoneyFlowContactKind,
    avatarToken: String,
    avatarImageId: String,
    imageStore: MoneyFlowImageStore?,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = avatarImageId, key2 = imageStore) {
        value = if (avatarImageId.isNotBlank() && imageStore != null) {
            withContext(Dispatchers.IO) { imageStore.loadBitmap(avatarImageId) }
        } else null
    }
    val (bg, fg) = tintFromToken(avatarToken).colors()
    val shape = if (kind == MoneyFlowContactKind.CLIENT) Workspace.TileShape else CircleShape
    Box(
        modifier = modifier
            .size(size)
            .border(1.dp, fg.copy(alpha = .25f), shape)
            .clip(shape)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded.asImageBitmap(),
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val glyph = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "往"
            Text(
                text = glyph,
                fontSize = if (size >= 48.dp) 18.sp else 15.5.sp,
                fontWeight = FontWeight.Bold,
                color = fg
            )
        }
    }
}

/**
 * 人物 / 甲方往来主卡片：
 * - 同人双向债务独立并列展示，绝不自动抵消；
 * - 商业甲方自动展示项目数量与待收汇总；
 * - 活跃人物支持一键直达「记归还 / 确认到账」。
 */
@Composable
internal fun MoneyFlowContactCard(
    summary: MoneyFlowContactSummary,
    selected: Boolean,
    today: LocalDate,
    imageStore: MoneyFlowImageStore?,
    onClick: () -> Unit,
    onQuickSettle: (MoneyFlowItemKind) -> Unit,
    modifier: Modifier = Modifier
) {
    val contact = summary.contact
    val isClient = contact.kindType == MoneyFlowContactKind.CLIENT || summary.hasCommercialItems
    val totalPrincipal = summary.lentOutTotalMinor + summary.borrowedInTotalMinor + summary.receivableTotalMinor
    val totalPaid = summary.lentOutRepaidMinor + summary.borrowedInRepaidMinor + summary.receivableCollectedMinor
    val totalWaived = summary.lentOutWaivedMinor + summary.borrowedInWaivedMinor + summary.receivableWrittenOffMinor
    val settledSum = totalPaid + totalWaived
    val hasPartialProgress = totalPrincipal > 0L && settledSum > 0L && settledSum < totalPrincipal
    val paidFrac = if (totalPrincipal > 0L) (totalPaid.toDouble() / totalPrincipal).toFloat() else 0f
    val waivedFrac = if (totalPrincipal > 0L) (totalWaived.toDouble() / totalPrincipal).toFloat() else 0f
    val balances = buildList {
        if (summary.lentOutRemainingMinor > 0L) add(MoneyFlowItemKind.LENT_OUT to summary.lentOutRemainingMinor)
        if (summary.receivableRemainingMinor > 0L) add(MoneyFlowItemKind.RECEIVABLE to summary.receivableRemainingMinor)
        if (summary.borrowedInRemainingMinor > 0L) add(MoneyFlowItemKind.BORROWED_IN to summary.borrowedInRemainingMinor)
    }
    val dueLabel = summary.nearestOpenDueDay?.let { formatDueCountdown(it, it - today.toEpochDay()) }
    val subtitle = buildList {
        if (summary.openItemCount > 0) add("${summary.openItemCount} 笔未结")
        else if (!summary.isAllSettled) add("暂无记录")
        when {
            isClient -> add(if (summary.projects.isNotEmpty()) "${summary.projects.size} 个项目" else "甲方")
            summary.hasBidirectionalPersonalDebt -> add("双向往来")
            contact.nickname.isNotBlank() -> add(contact.nickname)
        }
    }.joinToString(" · ")

    LedgerRecordRow(
        title = contact.name,
        selected = selected,
        clickLabel = "查看往来详情",
        onClick = onClick,
        modifier = modifier.testTag("contact_card_${contact.id}"),
        leading = {
            val avatar: @Composable () -> Unit = {
                MoneyFlowAvatar(contact.name, contact.kindType, contact.avatarToken, contact.avatarImageId,
                    imageStore, size = if (hasPartialProgress) 27.dp else 36.dp)
            }
            if (hasPartialProgress) {
                MoneyFlowProgressRing(paidFrac, waivedFrac, balances.firstOrNull()?.first?.balanceInk() ?: Colors.InkMuted,
                    center = avatar)
            } else avatar()
        },
        details = {
            if (dueLabel != null && summary.hasAnyOpenBalance) {
                Text(if (summary.overdueItemCount > 0) "逾期 ${summary.overdueItemCount} 笔" else dueLabel,
                    fontSize = 13.sp, color = if (summary.overdueItemCount > 0 || summary.dueSoonItemCount > 0)
                        Colors.MoneyFlowBorrowedInk else Colors.InkSecondary)
            }
            if (hasPartialProgress) {
                val percent = ((paidFrac + waivedFrac) * 100f).toInt().coerceIn(1, 99)
                Text("已结 $percent% · ${formatCompactMoney(settledSum)} / ${formatCompactMoney(totalPrincipal)}",
                    fontSize = 12.sp, color = Colors.InkSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (subtitle.isNotEmpty()) Text(subtitle, fontSize = 12.sp, color = Colors.InkMuted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        trailing = {
            if (summary.isAllSettled) LedgerRecordStatus("已结清", Colors.InkSecondary)
            balances.forEachIndexed { index, (kind, amount) ->
                val label = when (kind) {
                    MoneyFlowItemKind.LENT_OUT -> "对方欠我"
                    MoneyFlowItemKind.BORROWED_IN -> "我欠对方"
                    MoneyFlowItemKind.RECEIVABLE -> "待收项目款"
                }
                val tag = "quick_settle_${contact.id}" + if (index == 0) "" else "_${kind.name}"
                LedgerRecordAmount(MoneyFormatter.formatDisplay(amount))
                LedgerRecordStatus(label, kind.balanceInk(), Modifier.testTag(tag)
                    .clickable(role = Role.Button, onClickLabel = kind.settlementActionLabel) { onQuickSettle(kind) }
                    .heightIn(min = 34.dp))
            }
        }
    )
}

@Composable
private fun MoneyFlowItemKind.balanceInk(): Color = when (this) {
    MoneyFlowItemKind.LENT_OUT -> Colors.MoneyFlowLentInk
    MoneyFlowItemKind.RECEIVABLE -> Colors.MoneyFlowReceivableInk
    MoneyFlowItemKind.BORROWED_IN -> Colors.MoneyFlowBorrowedInk
}

/**
 * 第一视角「我」动态确认条，放在录入/还款按钮上方实时预览资金方向。
 */
@Composable
internal fun FirstPersonConfirmationBanner(
    sentence: String,
    kind: MoneyFlowItemKind,
    modifier: Modifier = Modifier
) {
    val (bg, ink) = when (kind) {
        MoneyFlowItemKind.LENT_OUT -> Colors.MoneyFlowLentSoft to Colors.MoneyFlowLentInk
        MoneyFlowItemKind.BORROWED_IN -> Colors.MoneyFlowBorrowedSoft to Colors.MoneyFlowBorrowedInk
        MoneyFlowItemKind.RECEIVABLE -> Colors.MoneyFlowReceivableSoft to Colors.MoneyFlowReceivableInk
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(Workspace.ControlShape)
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(ink))
        Text(
            text = sentence,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = ink
        )
    }
}

@Composable
internal fun MoneyFlowVoucherThumbnail(
    imageId: String,
    imageStore: MoneyFlowImageStore?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = imageId, key2 = imageStore) {
        value = if (imageId.isNotBlank() && imageStore != null) {
            withContext(Dispatchers.IO) { imageStore.loadBitmap(imageId) }
        } else null
    }
    val loaded = bitmap ?: return
    val source = remember(imageId) { MutableInteractionSource() }
    Image(
        bitmap = loaded.asImageBitmap(),
        contentDescription = "查看图片凭证",
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(Workspace.ChipShape)
            .border(BorderStroke(Workspace.DividerThickness, Colors.WarmLine), Workspace.ChipShape)
            .clickable(source, null, role = Role.Button, onClick = onClick)
    )
}

@Composable
internal fun MoneyFlowVoucherPreviewDialog(
    imageId: String?,
    imageStore: MoneyFlowImageStore?,
    onDismiss: () -> Unit
) {
    val activeId = imageId ?: return
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = activeId, key2 = imageStore) {
        value = if (imageStore != null) withContext(Dispatchers.IO) { imageStore.loadBitmap(activeId) } else null
    }
    FoldLedgerModalContainer(
        onDismissRequest = onDismiss,
        size = OverlaySize.WORKSPACE,
        open = true
    ) {
        FoldLedgerModalHeader(title = "图片凭证", onClose = onDismiss)
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded.asImageBitmap(),
                contentDescription = "凭证大图",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp, max = 460.dp)
                    .clip(Workspace.InsetShape)
                    .background(Colors.SoftRecessedBg)
            )
        } else {
            Text("凭证图片不可用或已被清理", color = Colors.InkSecondary, fontSize = 13.5.sp)
        }
    }
}
