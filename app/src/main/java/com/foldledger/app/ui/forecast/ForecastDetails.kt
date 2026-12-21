package com.foldledger.app.ui.forecast

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.border
import androidx.compose.material3.HorizontalDivider
import com.foldledger.app.core.data.cost.*
import com.foldledger.app.core.designsystem.BillioForecastTokens as F
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.BillioEditorialMetaRow
import com.foldledger.app.ui.components.FoldLedgerBottomSheet
import com.foldledger.app.ui.components.FoldLedgerDetailRow
import com.foldledger.app.ui.components.FoldLedgerMetricTile
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.FoldLedgerVisualBar
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import java.math.BigInteger

@Composable
internal fun ForecastDetails(snapshot: ForecastSnapshot, expanded: Boolean, onToggle: () -> Unit, portrait: Boolean,
    compact: Boolean, onMethod: () -> Unit, onPayment: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("forecast_details")) {
        ForecastDisclosure("详细分析", "分类 · 付款", expanded, alignToTop = compact, onClick = onToggle)
        ForecastReveal(expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(F.CardGap)) {
                if (portrait) {
                    Row(horizontalArrangement = Arrangement.spacedBy(F.CardGap), verticalAlignment = Alignment.Top) {
                        ForecastPace(snapshot, Modifier.weight(1f))
                        ForecastComposition(snapshot.result, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(F.CardGap), verticalAlignment = Alignment.Top) {
                        ForecastCategories(snapshot, Modifier.weight(1f))
                        ForecastPayments(snapshot.result, onPayment, Modifier.weight(1f))
                    }
                } else {
                    ForecastPace(snapshot)
                    ForecastComposition(snapshot.result)
                    ForecastCategories(snapshot)
                    ForecastPayments(snapshot.result, onPayment)
                }
                BillioEditorialMetaRow(
                    label = "预测依据",
                    trailingText = "查看口径",
                    accentColor = F.Forecast,
                    showTopDivider = false,
                    onClick = onMethod
                )
            }
        }
    }
}

@Composable
private fun ForecastPace(snapshot: ForecastSnapshot, modifier: Modifier = Modifier) {
    val result = snapshot.result
    val pace = result.pace
    val delta = pace.delta
    val insight = result.categories.filter { it.comparison.delta?.let { value -> value >= 20L.exact() } == true }
        .sortedByDescending { it.comparison.net - it.comparison.baseline }
        .firstNotNullOfOrNull { category ->
            val name = snapshot.primaryName(category.category.primary)
            category.comparison.frequency?.takeIf { it >= 20L.exact() }?.let { name + "笔数较同期 " + forecastSigned(it) }
                ?: category.comparison.ticket?.takeIf { it >= 20L.exact() }?.let { name + "单笔均额较同期 " + forecastSigned(it) }
        }
    val cluster = result.payments.firstOrNull { payment ->
        result.payments.count { it.day in payment.day..payment.day.plusDays(2) } >= 2
    }
    ForecastCard(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("消费节奏", color = F.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            val (statusLabel, statusTint) = when {
                delta == null -> "待积累" to FoldLedgerTint.SLATE
                delta.abs() < 12L.exact() -> "接近同期" to FoldLedgerTint.BLUE
                delta.signum() > 0 -> "偏快" to FoldLedgerTint.CORAL
                else -> "偏慢" to FoldLedgerTint.GREEN
            }
            FoldLedgerStatusPill(statusLabel, statusTint, showDot = true)
        }
        if (delta == null) {
            ForecastSmall("满 7 天且有 2 个可比月后显示")
        } else {
            val peak = maxOf(pace.net.toFloat(), pace.baseline.toFloat(), 1f)
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    ForecastSmall("本月")
                    Text(forecastMoney(pace.net, true), style = numberStyle(12.5.sp))
                }
                FoldLedgerVisualBar(
                    segments = listOf((pace.net.toFloat() / peak).coerceIn(0f, 1f) to F.Actual, (1f - (pace.net.toFloat() / peak).coerceIn(0f, 1f)) to FoldLedgerColors.SoftRecessedBg),
                    height = 6.dp,
                    animationKey = pace.net
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    ForecastSmall("同期")
                    Text(forecastMoney(pace.baseline, true), style = numberStyle(12.5.sp))
                }
                FoldLedgerVisualBar(
                    segments = listOf((pace.baseline.toFloat() / peak).coerceIn(0f, 1f) to F.Fixed, (1f - (pace.baseline.toFloat() / peak).coerceIn(0f, 1f)) to FoldLedgerColors.SoftRecessedBg),
                    height = 6.dp,
                    animationKey = pace.baseline
                )
            }
        }
        val note = insight ?: cluster?.let { "${it.day.monthValue}/${it.day.dayOfMonth} 起 3 天内多笔待付" }
        if (note != null) ForecastSmall(note)
    }
}

@Composable
private fun ForecastComposition(result: ForecastResult, modifier: Modifier = Modifier) {
    val total = result.composition.values.filterNotNull().sumMinor { it }
    val reduced = LocalReduceMotion.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { withFrameNanos { }; shown = true }
    val positive = result.composition.filterValues { it?.signum() == 1 }
    val proportions = positive.entries.map { (kind, amount) ->
        val ratio = (amount ?: BigInteger.ZERO).toDouble() / total.toDouble()
        val share by animateFloatAsState(if (shown || reduced) ratio.toFloat() else 0f,
            FoldLedgerMotion.settle(if (reduced) 0 else FoldLedgerMotion.ForecastEnterMillis), label = kind.label)
        kind to share
    }
    ForecastCard(modifier) {
        ForecastSectionTitle(if (result.remaining == null) "已知付款" else "剩余支出构成",
            if (total.signum() > 0) forecastMoney(total, true) else "")
        if (positive.isNotEmpty()) Canvas(Modifier.fillMaxWidth().height(8.dp)) {
            var left = 0f
            val gap = 2.dp.toPx()
            val available = size.width - gap * (proportions.size - 1)
            for ((kind, share) in proportions) {
                val width = (share * available).coerceAtLeast(0f)
                if (width > 0f) drawRoundRect(paymentColor(kind), Offset(left, 0f), Size(width, size.height), CornerRadius(3.dp.toPx()))
                left += width + gap
            }
        }
        result.composition.forEach { (kind, amount) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PaymentDot(kind)
                Box(Modifier.weight(1f)) { ForecastSmall(kind.label, 12.sp) }
                Text(amount?.let { forecastMoney(it, true) } ?: "待估算", style = numberStyle(13.sp))
            }
        }
    }
}

@Composable
private fun ForecastCategories(snapshot: ForecastSnapshot, modifier: Modifier = Modifier) {
    val result = snapshot.result
    ForecastCard(modifier) {
        ForecastSectionTitle("分类预测", if (result.total == null || result.status == ForecastStatus.CLOSED) "已发生" else "月底预计")
        if (result.categories.isEmpty()) ForecastSmall("本月暂无支出。")
        result.categories.forEach { category ->
            key(category.category.primary) {
                ForecastCategoryGroup(snapshot, category)
            }
        }
    }
}

@Composable
private fun ForecastCategoryGroup(snapshot: ForecastSnapshot, category: ForecastCategoryTotal) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val name = snapshot.primaryName(category.category.primary)
    val result = snapshot.result
    val amount = forecastMoney(category.total ?: category.spent, result.total != null && result.status != ForecastStatus.CLOSED)
    val iconKey = snapshot.categories[category.category.primary]?.iconKey
    val comparison = category.comparison
    ForecastDisclosure(name, amount, expanded,
        supporting = comparison.delta?.let { "日常较同期 " + forecastSigned(it) } ?: "同期样本不足",
        amount = true, leading = {
            CategoryIconView(iconKey, CategoryIconSlot.COMPACT_CONTEXT, categoryLabel = name, contentDescription = null,
                iconSizeOverride = 28.dp)
        }) { expanded = !expanded }
    ForecastReveal(expanded) {
        Column(Modifier.fillMaxWidth().padding(start = 5.dp, end = 5.dp, bottom = 7.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            val projectedTotal = (category.total ?: category.spent).toFloat().coerceAtLeast(1f)
            val spentPart = category.spent.toFloat().coerceIn(0f, projectedTotal)
            val remPart = (projectedTotal - spentPart).coerceAtLeast(0f)
            FoldLedgerVisualBar(
                segments = listOf(spentPart to F.Actual, remPart to FoldLedgerColors.TintBlueSoft),
                height = 5.dp,
                animationKey = category.category.primary to category.spent
            )
            ForecastSmall("已付 " + forecastMoney(category.spent, false) + " · 预计余 " +
                (category.remaining?.let { forecastMoney(it, true) } ?: "—"))
            val sources = category.children.filter { it.comparison.delta != null }
                .maxByOrNull { (it.comparison.net - it.comparison.baseline).abs() }
            if (sources != null && (sources.comparison.net - sources.comparison.baseline).abs() >= 5_000L.exact()) {
                ForecastSmall("主要变化 · " + snapshot.secondaryName(sources.category.secondary) + " " +
                    forecastSigned(requireNotNull(sources.comparison.delta)))
            }
            val drivers = listOfNotNull(comparison.frequency?.let { "频次 " + forecastSigned(it) },
                comparison.ticket?.let { "单笔均额 " + forecastSigned(it) })
            if (drivers.isNotEmpty()) ForecastSmall(drivers.joinToString(" · "))
            ForecastSectionTitle("二级分类", if (result.total == null) "已发生" else "已发生 / 月底")
            category.children.forEach { child ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.weight(1f)) { ForecastSmall(snapshot.secondaryName(child.category.secondary), 12.sp) }
                    ForecastSmall(forecastMoney(child.spent, false))
                    if (result.total != null) Text(forecastMoney(requireNotNull(child.total), result.status != ForecastStatus.CLOSED),
                        style = numberStyle(12.sp))
                }
            }
        }
    }
}

@Composable
private fun ForecastPayments(result: ForecastResult, onPayment: (Int) -> Unit, modifier: Modifier = Modifier) {
    var all by rememberSaveable { mutableStateOf(false) }
    ForecastCard(modifier) {
        ForecastSectionTitle("付款日程", if (result.payments.isEmpty()) "" else "${result.payments.size} 笔")
        if (result.payments.isEmpty()) ForecastSmall("本月暂无待付计划。")
        val listed = if (all) result.payments else result.payments.take(3)
        listed.forEach { payment ->
            val source = remember { MutableInteractionSource() }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(F.PressShape)
                .foldInteractionLayer(source).clickable(source, indication = null, role = Role.Button,
                    enabled = payment.day > result.asOf && result.future.isNotEmpty(), onClick = { onPayment(payment.day.dayOfMonth) }),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                ForecastSmall("${payment.day.monthValue} / ${payment.day.dayOfMonth}")
                PaymentDot(payment.kind)
                Column(Modifier.weight(1f)) {
                    Text(payment.title, color = F.Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    ForecastSmall(payment.kind.label + if (payment.original < payment.day) {
                        " · 原定 ${payment.original.monthValue}/${payment.original.dayOfMonth}"
                    } else "")
                }
                Text(forecastMoney(payment.amount.exact(), false), style = numberStyle(13.sp))
            }
        }
        if (result.payments.size > 3) ForecastDisclosure(if (all) "收起日程" else "展开全部付款", "", all) { all = !all }
    }
}

@Composable
private fun ForecastSectionTitle(title: String, support: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, Modifier.weight(1f), color = F.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        if (support.isNotEmpty()) ForecastSmall(support)
    }
}

@Composable
private fun PaymentDot(kind: ForecastKind) {
    Box(Modifier.size(6.dp).background(paymentColor(kind), F.DotShape))
}

private fun paymentColor(kind: ForecastKind): Color = when (kind) {
    ForecastKind.DAILY -> F.Actual
    ForecastKind.FIXED -> F.Fixed
    ForecastKind.SUBSCRIPTION -> F.Subscription
    ForecastKind.ONE_OFF -> F.Once
}

@Composable
internal fun ForecastMethod(result: ForecastResult, open: Boolean, dismiss: () -> Unit) {
    val swing = if (result.status == ForecastStatus.EARLY) 35 else 20
    FoldLedgerBottomSheet(title = "预测依据", open = open, onDismiss = dismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(FoldLedgerWorkspaceTokens.TileShape)
                .background(FoldLedgerColors.SubtleRowSurface)
                .border(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.CardBorderLight, FoldLedgerWorkspaceTokens.TileShape)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("日常权重模型", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = F.Ink)
                FoldLedgerStatusPill("工作日 / 周末分算", FoldLedgerTint.BLUE)
            }
            FoldLedgerVisualBar(
                segments = listOf(60f to F.Actual, 40f to F.Fixed),
                height = 8.dp,
                animationKey = result.asOf
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldLedgerMetricTile("近 56 天", "60%", Modifier.weight(1f), dotColor = F.Actual)
                FoldLedgerMetricTile("近 28 天", "40%", Modifier.weight(1f), dotColor = F.Fixed)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(FoldLedgerWorkspaceTokens.TileShape)
                .background(FoldLedgerColors.SheetSurface)
                .border(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.CardBorderLight, FoldLedgerWorkspaceTokens.TileShape)
                .padding(horizontal = 4.dp, vertical = 2.dp)
        ) {
            FoldLedgerDetailRow(
                title = "完整自然日",
                value = "截至 ${result.completeThrough.monthValue}/${result.completeThrough.dayOfMonth}",
                iconKey = PreviewIconKey.CALENDAR,
                tint = FoldLedgerTint.BLUE
            )
            HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
            FoldLedgerDetailRow(
                title = "情景浮动区间",
                subtitle = "计划付款保持原额",
                value = "±$swing%",
                iconKey = PreviewIconKey.STATS,
                tint = FoldLedgerTint.GOLD
            )
            HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
            FoldLedgerDetailRow(
                title = "计划付款来源",
                value = "固定 + 订阅 + 一次性",
                iconKey = PreviewIconKey.REPEAT_CLOCK,
                tint = FoldLedgerTint.VIOLET
            )
            if (result.status == ForecastStatus.SPARSE) {
                HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
                FoldLedgerDetailRow(
                    title = "估算门槛",
                    value = "28天 · 12日 · 20笔",
                    iconKey = PreviewIconKey.FILTER,
                    tint = FoldLedgerTint.AMBER
                )
            }
            if (result.unknownPlans.isNotEmpty()) {
                HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
                FoldLedgerDetailRow(
                    title = "待确认付款",
                    subtitle = result.unknownPlans.joinToString("、"),
                    iconKey = PreviewIconKey.ALERT,
                    tint = FoldLedgerTint.CORAL
                )
            }
        }
    }
}
