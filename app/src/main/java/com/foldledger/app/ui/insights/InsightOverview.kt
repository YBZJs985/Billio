package com.foldledger.app.ui.insights
import com.foldledger.app.ui.runway.LocalFusion
import com.foldledger.app.ui.runway.FeatureControl
import com.foldledger.app.core.data.cost.FeatureCard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.AppLayoutMode
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.data.InsightOverviewData
import com.foldledger.app.core.data.PriceDimension
import com.foldledger.app.core.data.cost.ForecastResult
import com.foldledger.app.core.data.cost.ForecastStatus
import com.foldledger.app.core.data.cost.RunwaySnapshot
import com.foldledger.app.core.data.lifecycle.LifecycleSnapshot
import com.foldledger.app.core.data.priceChangePercent
import com.foldledger.app.core.data.subscriptions.projectRadarSchedule
import com.foldledger.app.core.data.sumMinorOf
import com.foldledger.app.core.designsystem.BillioFeatureTokens
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FLRadarVisual
import com.foldledger.app.core.designsystem.FLTimeVisual
import com.foldledger.app.core.designsystem.FoldLedgerColors as Ink
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Space
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.sectionRule
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.forecast.ForecastSparkline
import com.foldledger.app.ui.forecast.ForecastViewModel
import com.foldledger.app.ui.forecast.forecastMoney
import com.foldledger.app.ui.lifecycle.LifecycleViewModel
import com.foldledger.app.ui.runway.RunwayViewModel
import com.foldledger.app.ui.runway.spokenDays
import java.math.RoundingMode
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun InsightOverview(
    spec: AdaptiveLayoutSpec,
    clearance: LocalizedCutoutClearance,
    runwayModel: RunwayViewModel,
    forecastModel: ForecastViewModel,
    lifecycleModel: LifecycleViewModel,
    onOpen: (String) -> Unit,
    firstCard: @Composable () -> Modifier = { Modifier },
    featured: FeatureCard? = null,
    homeCards: List<FeatureCard>? = null
) {
    val calendar by runwayModel.calendar.collectAsStateWithLifecycle()
    val (today, zone) = calendar
    val summary = runwayModel.overview.collectAsStateWithLifecycle().value?.takeIf { it.first == calendar }?.second
    val loaded by runwayModel.state.collectAsStateWithLifecycle()
    val runway = loaded?.takeIf { it.today == today }
    val portrait = spec.layoutMode == AppLayoutMode.MEDIUM_PORTRAIT
    val forecast: @Composable () -> Unit = {
        val snapshot by forecastModel.state.collectAsStateWithLifecycle()
        ForecastFeature(snapshot?.result?.takeIf { it.asOf == today }, portrait) { onOpen("forecast") }
    }
    val cost: @Composable (Modifier) -> Unit = { modifier ->
        CostFeature(runway, modifier) { onOpen("cost") }
    }
    val time: @Composable (Modifier) -> Unit = { modifier ->
        TimeFeature(summary, modifier, portrait) { onOpen("time") }
    }
    val receipts: @Composable (Modifier) -> Unit = { modifier ->
        ReceiptFeature(summary, modifier) { onOpen("refunds") }
    }
    val controls = LocalFusion.current
    val visible = (homeCards ?: controls.layout.visible).sortedByDescending { it == featured }
    val tile: @Composable (FeatureCard, Modifier) -> Unit = { card, modifier ->
        val open: () -> Unit = { onOpen(card.key) }
        when (card) {
            FeatureCard.BUDGET -> MonthlyBudgetCard(today, zone)
            FeatureCard.FORECAST -> forecast()
            FeatureCard.RUNWAY -> RunwayFeature(runway, modifier, open)
            FeatureCard.SUBSCRIPTIONS, FeatureCard.PLANS -> {
                val upcoming = runway?.let { com.foldledger.app.ui.runway.resolveNextUpcomingSubscription(it.subscriptions, it.today) }
                OpenFeature(
                    modifier = modifier.testTag("insight_plans"),
                    title = "订阅管理",
                    detail = upcoming?.second ?: "暂无即将续费",
                    amount = upcoming?.first?.name.orEmpty(),
                    open = open,
                    badge = if (upcoming == null) null else ({
                            val sub = upcoming.first
                            val app = (androidx.compose.ui.platform.LocalContext.current.applicationContext as com.foldledger.app.FoldLedgerApplication).appContainer
                            com.foldledger.app.ui.subscriptions.SubscriptionBadge(
                                iconSourceType = sub.iconSourceType, brandId = sub.brandId,
                                customImageId = sub.customImageId, fallbackIconKey = sub.iconKey,
                                label = sub.name, brandRegistry = app.subscriptionBrandRegistry,
                                customImageStore = app.subscriptionCustomImageStore, size = 26.dp)
                    }),
                )
            }
            FeatureCard.COST -> cost(modifier)
            FeatureCard.TIME -> time(modifier)
            FeatureCard.LIFECYCLE -> {
                val archive by lifecycleModel.state.collectAsStateWithLifecycle()
                ItemFeature(lifecycleModel, archive?.takeIf { it.today == today.toEpochDay() && it.zone == zone }, open)
            }
            FeatureCard.PRICE -> Unit
            FeatureCard.REFUNDS -> receipts(modifier)
            FeatureCard.ANNUAL -> YearFeature(summary, today, open)
            FeatureCard.ASSETS -> com.foldledger.app.ui.assets.AssetSummary(today, false, open)
            FeatureCard.MONEY_FLOW -> MoneyFlowFeature(runwayModel, modifier, open)
        }
    }
    val showClaims = com.foldledger.app.ui.reimbursement.LocalClaims.current.data.prefs.enabled &&
        com.foldledger.app.ui.reimbursement.LocalClaimRepo.current != null
    val anchor = visible.find { it == FeatureCard.MONEY_FLOW } ?: visible.lastOrNull()
    fun tiles(visible: List<FeatureCard>): LazyListScope.() -> Unit = {
        if (visible.isEmpty()) item("empty") {
            com.foldledger.app.ui.components.FoldLedgerTextAction("选择要显示的洞察", controls.edit, Modifier.fillMaxWidth())
        }
        if (showClaims && (anchor == null || anchor in visible) && anchor != FeatureCard.MONEY_FLOW)
            item("reimbursement") { com.foldledger.app.ui.reimbursement.ClaimCard { onOpen("reimbursement") } }
        var index = 0
        while (index < visible.size) {
            val leading = index == 0
            val section: @Composable () -> Modifier = {
                if (leading) firstCard() else Modifier.sectionRule(top = true, inset = Space.SectionInset)
            }
            val first = visible[index++]
            val next = visible.getOrNull(index)
            val compact = setOf(FeatureCard.RUNWAY, FeatureCard.PLANS)
            val secondary = setOf(FeatureCard.COST, FeatureCard.REFUNDS)
            if (next != null && ((first in compact && next in compact) || (portrait && first in secondary && next in secondary))) {
                index++
                item(first.key + next.key) {
                    Box(section()) { FeaturePair({ tile(first, it) }, { tile(next, it) }) }
                }
            } else item(first.key) { Box(section()) { tile(first, Modifier) } }
            if (showClaims && first == FeatureCard.MONEY_FLOW) item("reimbursement") {
                Box(Modifier.sectionRule(top = true, inset = Space.SectionInset)) {
                    com.foldledger.app.ui.reimbursement.ClaimCard { onOpen("reimbursement") }
                }
            }
        }
    }
    InsightWorkspace(spec, clearance, "洞察", onBack = null, headerAction = {
        FeatureControl("编辑洞察", "settings", controls.edit)
    }, overview = tiles(if (spec.isDualPane) visible.take((visible.size + 1) / 2) else visible),
        details = if (spec.isDualPane && visible.size > 1) tiles(visible.drop((visible.size + 1) / 2)) else ({}))
}

@Composable
private fun FeaturePair(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 325.dp * scale.coerceAtLeast(1f)) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.CardGap)) {
                first(Modifier)
                second(Modifier.sectionRule(top = true, inset = Space.SectionInset))
            }
        } else {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Space.CardGap)) {
                first(Modifier.weight(1f).fillMaxHeight())
                second(Modifier.weight(1f).fillMaxHeight().sectionRule(left = true, inset = Space.VerticalInset).padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun Heading(label: String, color: Color = Ink.InkPrimary, badge: (@Composable () -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val card = FeatureCard.entries.firstOrNull { label.endsWith(it.label) }
        if (badge != null) {
            badge()
            androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
        } else if (card != null) {
            if (card == FeatureCard.ANNUAL) {
                com.foldledger.app.ui.components.BillioFeatureIcon(
                    com.foldledger.app.ui.runway.featureCardGlyph(card), size = 19.dp, primaryColor = Ink.AnnualCoverPrimaryInk)
            } else {
                com.foldledger.app.ui.runway.FeatureGlyph(card, 19.dp)
            }
            androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
        }
        Text(label, Modifier.weight(1f), color = color, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
        Canvas(Modifier.size(14.dp)) {
            val d = size.width / 4
            drawLine(color.copy(alpha = .68f), center - Offset(d / 2, d), center + Offset(d / 2, 0f), 1.6.dp.toPx(), StrokeCap.Round)
            drawLine(color.copy(alpha = .68f), center - Offset(d / 2, -d), center + Offset(d / 2, 0f), 1.6.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
private fun Caption(label: String, color: Color = Ink.InkSecondary) {
    Text(label, color = color, fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Reading(text: String, unit: String = "", color: Color = Ink.InkPrimary, size: Int = 25) {
    val currency = text.indexOf('¥')
    val point = text.indexOf('.').takeIf { it >= 0 } ?: text.length
    val length = text.substring(0, point).length
    val display = when {
        length > 14 -> 14
        length > 10 -> minOf(19, size)
        length > 7 -> minOf(24, size)
        else -> size
    }
    val minor = SpanStyle(fontSize = (display * .59f).coerceAtLeast(12f).sp, fontWeight = FontWeight.SemiBold,
        color = color.copy(alpha = .80f))
    Text(buildAnnotatedString {
        if (currency >= 0) withStyle(minor) { append(text.substring(0, currency + 1)) }
        append(text.substring(currency + 1, point))
        if (point < text.length) withStyle(minor) { append(text.substring(point)) }
        if (unit.isNotEmpty()) withStyle(minor) { append(" $unit") }
    }, style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum", fontSize = display.sp,
        lineHeight = (display + 5).sp, fontWeight = FontWeight.SemiBold, color = color))
}

@Composable
private fun ForecastFeature(result: ForecastResult?, portrait: Boolean, open: () -> Unit) {
    val closed = result?.status == ForecastStatus.CLOSED
    val total = result?.total?.let { forecastMoney(it, !closed) }
    val reason = when (result?.status) {
        null -> "—"
        ForecastStatus.UNKNOWN -> "待确认付款日期"
        ForecastStatus.GAP -> "记录有间断"
        else -> "记录还不够"
    }
    FoldLedgerCard(Modifier.heightIn(min = if (portrait) 164.dp else 134.dp).testTag("insight_forecast"), onClick = open) {
        Heading("消费预测")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.FieldInnerGap)) {
            Column(Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (total != null) Caption(when (result.status) {
                        ForecastStatus.CLOSED -> "本月实际"
                        else -> "预计月底"
                    })
                    if (result?.status == ForecastStatus.EARLY) {
                        FoldLedgerStatusPill("初步", FoldLedgerTint.GOLD)
                    }
                }
                if (total == null) Caption(reason) else Reading(total, size = if (portrait) 36 else 32)
            }
            if (result != null && result.actual.isNotEmpty() && (result.sampleCount > 0 || result.future.isNotEmpty())) {
                ForecastSparkline(result, Modifier.weight(1f).height(if (portrait) 104.dp else 74.dp))
            } else if (result != null) {
                CategoryIconView("finance", CategoryIconSlot.PRIMARY_GRID, iconSizeOverride = 70.dp)
            }
        }
    }
}

@Composable
private fun RunwayFeature(data: RunwaySnapshot?, modifier: Modifier, open: () -> Unit) {
    val estimate = data?.estimates?.get(data.settings.mode)
    FoldLedgerCard(modifier.testTag("insight_runway"), onClick = open) {
        Heading("生活续航")
        val days = estimate?.days
        if (days != null) {
            Reading(estimate.spokenDays(), size = 26)
            Caption("${data.settings.mode.label} · ${data.scale}天", Ink.InkSecondary)
            Canvas(Modifier.fillMaxWidth().height(20.dp)) {
                val step = size.width / 30f
                repeat(30) { tick ->
                    val x = step * (tick + .5f)
                    val active = tick * data.scale < days * 30
                    drawLine(if (active) BillioFeatureTokens.TrackFill else BillioFeatureTokens.TrackFill.copy(alpha = .24f),
                        Offset(x, if (tick % 5 == 0) 1.dp.toPx() else 6.dp.toPx()),
                        Offset(x, size.height - 2.dp.toPx()), step * .56f, StrokeCap.Round)
                }
            }
        } else {
            Caption(estimate?.spokenDays() ?: "—")
            estimate?.daily?.let { Caption("日均 ${MoneyFormatter.formatDisplay(it)}") }
        }
    }
}

// Only the normalized coordinates cross into floating-point drawing space.
internal fun chartFraction(value: Long, maximum: Long): Float = value.toBigDecimal()
    .divide(maximum.coerceAtLeast(1L).toBigDecimal(), 6, RoundingMode.HALF_UP).toFloat()

private data class PaymentPreview(val amount: Long, val pending: Int, val byDay: Map<Int, Float>)

@Composable
private fun RadarFeature(data: RunwaySnapshot?, modifier: Modifier, open: () -> Unit) {
    val preview by produceState<PaymentPreview?>(null, data?.today, data?.subscriptions) {
        value = data?.let {
            withContext(Dispatchers.Default) {
                val schedule = projectRadarSchedule(it.subscriptions, it.today)
                val due = schedule.filterNot { entry -> entry.pending }
                val points = due.groupBy { entry -> (entry.day.toEpochDay() - it.today.toEpochDay()).toInt() }
                    .mapValues { (_, entries) -> entries.sumMinorOf { entry -> entry.subscription.expectedMinor } }
                val peak = points.values.maxOrNull() ?: 1L
                PaymentPreview(points.values.sumMinorOf { amount -> amount }, schedule.size - due.size,
                    points.mapValues { (_, amount) -> chartFraction(amount, peak) })
            }
        }
    }
    FoldLedgerCard(modifier.testTag("insight_subscriptions"), onClick = open) {
        Heading("订阅雷达", Ink.InkPrimary)
        Reading(preview?.let { MoneyFormatter.formatDisplay(it.amount) } ?: "—", color = Ink.InkPrimary)
        val pending = preview?.pending ?: 0
        Caption("90 天预计" + if (pending > 0) " · $pending 笔待确认" else "", Ink.InkSecondary)
        val points = preview?.byDay.orEmpty()
        Canvas(Modifier.fillMaxWidth().height(20.dp)) {
            val y = size.height - 3.dp.toPx()
            drawLine(Ink.InkMuted.copy(alpha = .4f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            points.forEach { (day, fraction) ->
                val x = 3.dp.toPx() + (size.width - 6.dp.toPx()) * day / 89f
                val top = Offset(x, y - (y - 3.dp.toPx()) * fraction)
                drawLine(FLRadarVisual.Indigo, Offset(x, y), top, 1.6.dp.toPx())
                drawCircle(FLRadarVisual.Indigo, 2.5.dp.toPx(), top)
            }
        }
    }
}

@Composable
private fun OpenFeature(
    modifier: Modifier,
    title: String,
    detail: String,
    amount: String,
    open: () -> Unit,
    pill: Pair<String, FoldLedgerTint>? = null,
    badge: (@Composable () -> Unit)? = null
) {
    FoldLedgerCard(modifier.heightIn(min = 88.dp), onClick = open) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Heading(title, badge = badge)
                if (amount.isNotBlank() || pill != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (amount.isNotBlank()) Reading(amount, size = 21)
                    if (pill != null) FoldLedgerStatusPill(pill.first, pill.second)
                }
                if (detail.isNotBlank()) Caption(detail)
            }
        }
    }
}

@Composable
private fun CostFeature(data: RunwaySnapshot?, modifier: Modifier, open: () -> Unit) {
    val top = data?.topCategory
    OpenFeature(
        modifier = modifier.testTag("insight_cost"),
        title = "生活成本",
        detail = if (top == null) "近 60 天" else "近 60 天 · ${top}最高",
        amount = data?.historicalSpend?.let { MoneyFormatter.formatDisplay(it) } ?: "—",
        open = open,
    )
}

@Composable
private fun TimeFeature(data: InsightOverviewData?, modifier: Modifier, portrait: Boolean, open: () -> Unit) {
    val minutes = data?.workMinutes
    val daily = data?.dailyWorkMinutes
    FoldLedgerCard(modifier.testTag("insight_time"), onClick = open) {
        Heading("消费时间")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                when {
                    data == null -> Reading("—")
                    daily == null -> Caption("去设置时薪")
                    minutes == null -> Caption("本月暂无记录")
                    else -> {
                        val (hours, part) = minutes.divideAndRemainder(60.toBigInteger())
                        Reading(hours.toString(), "时 $part 分", size = if (portrait) 22 else 24)
                        Caption("本月折合工时")
                    }
                }
            }
            if (minutes != null && daily != null) {
                val remainder = minutes.mod(daily.toBigInteger())
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    WorkdayArc(remainder.toFloat() / daily)
                    Caption(if (remainder.signum() == 0) "整工日" else "余 ${workTimeLabel(remainder)}")
                }
            }
        }
    }
}

@Composable
private fun ItemFeature(model: LifecycleViewModel, archive: LifecycleSnapshot?, open: () -> Unit) {
    val held = archive?.confirmedActive.orEmpty()
    FoldLedgerCard(Modifier.testTag("insight_lifecycle"), onClick = open) {
        Heading("值不值")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                archive?.homeDaily?.let { Reading(forecastMoney(it, false), if (held.isEmpty()) "" else "/天") }
                Caption(when {
                    archive == null -> "—"
                    held.isNotEmpty() -> "${held.size} 件持有中"
                    archive.records.isEmpty() -> "添加第一件"
                    else -> "共 ${archive.records.size} 件"
                })
            }
            if (held.isEmpty()) CategoryIconView("digital", CategoryIconSlot.PRIMARY_GRID, iconSizeOverride = 36.dp)
            else com.foldledger.app.ui.lifecycle.LifecycleThumbnails(held, model, 48.dp, 3, com.foldledger.app.ui.lifecycle.homePins())
        }
    }
}

@Composable
private fun ReceiptFeature(data: InsightOverviewData?, modifier: Modifier, open: () -> Unit) {
    OpenFeature(
        modifier = modifier.testTag("insight_refunds"),
        title = "退款记录",
        detail = if (data != null) "本月 ${data.refundCount} 笔" else "本月",
        amount = data?.let { MoneyFormatter.formatDisplay(it.monthlyRefunds) } ?: "—",
        open = open,
    )
}

@Composable
private fun MoneyFlowFeature(model: RunwayViewModel, modifier: Modifier, open: () -> Unit) {
    val snapshot by model.balanceOverview.collectAsStateWithLifecycle()
    FoldLedgerCard(modifier.testTag("insight_money_flow"), onClick = open) {
        Heading("款项往来")
        val mf = snapshot
        if (mf == null || mf.isEmpty) {
            Caption(if (mf == null) "—" else "暂无未结往来")
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Caption("别人欠我")
                    Reading(
                        text = MoneyFormatter.formatDisplay(mf.totalLentOutRemainingMinor).removeSuffix(".00"),
                        size = 20,
                        color = Ink.MoneyFlowLentInk
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Caption("待收项目款")
                    Reading(
                        text = MoneyFormatter.formatDisplay(mf.totalReceivableRemainingMinor).removeSuffix(".00"),
                        size = 20,
                        color = Ink.MoneyFlowReceivableInk
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Caption("我欠别人")
                    Reading(
                        text = MoneyFormatter.formatDisplay(mf.totalBorrowedInRemainingMinor).removeSuffix(".00"),
                        size = 20,
                        color = Ink.MoneyFlowBorrowedInk
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Caption("${mf.activeContactCount} 方未结清 · ${mf.openItemCount} 笔进行中")
                if (mf.overdueItemCount > 0) {
                    FoldLedgerStatusPill("${mf.overdueItemCount} 笔逾期", FoldLedgerTint.DANGER, showDot = true)
                } else if (mf.dueSoonItemCount > 0) {
                    FoldLedgerStatusPill("${mf.dueSoonItemCount} 笔近期到期", FoldLedgerTint.AMBER)
                }
            }
        }
    }
}

@Composable
private fun YearFeature(data: InsightOverviewData?, today: LocalDate, open: () -> Unit) {
    FoldLedgerCard(Modifier.testTag("insight_annual"), surfaceColor = Ink.AnnualCoverBg, onClick = open) {
        Heading("${today.year} 年度报告", Ink.AccentYellow)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Reading(data?.let { MoneyFormatter.formatDisplay(it.yearNet) } ?: "—", color = Ink.AnnualCoverPrimaryInk)
                Caption("今年净消费", Ink.AnnualCoverSecondaryInk)
            }
            val monthly = data?.monthlyNet.orEmpty()
            val fractions = remember(monthly) {
                val peak = monthly.maxOrNull() ?: 1L
                monthly.map { chartFraction(it, peak) }
            }
            Canvas(Modifier.width(110.dp).height(48.dp)) {
                val step = size.width / 12f
                repeat(12) { month ->
                    val x = (month + .5f) * step
                    val fraction = fractions.getOrNull(month) ?: 0f
                    val y = size.height - step * .4f
                    val height = fraction * (size.height - step)
                    if (fraction > 0f) drawLine(Ink.AccentYellow, Offset(x, y), Offset(x, y - height), step * .58f, StrokeCap.Round)
                    else drawCircle(Ink.AnnualCoverSecondaryInk.copy(alpha = .38f), step * .18f, Offset(x, y))
                }
            }
        }
    }
}

@Composable
internal fun WorkdayArc(fraction: Float) {
    Canvas(Modifier.size(74.dp, 39.dp)) {
        val radius = size.width / 2 - 5.dp.toPx()
        val origin = Offset(size.width / 2, size.height - 5.dp.toPx())
        val topLeft = origin - Offset(radius, radius)
        val bounds = Size(radius * 2, radius * 2)
        val stroke = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
        drawArc(Ink.ChartGridLine, 180f, 180f, false, topLeft, bounds, style = stroke)

        if (fraction > 0f) drawArc(FLTimeVisual.Clock, 180f, 180f * fraction, false, topLeft, bounds, style = stroke)
        val angle = Math.PI * (1 + fraction)
        drawCircle(Ink.AccentYellow, 4.dp.toPx(),
            origin + Offset(kotlin.math.cos(angle).toFloat(), kotlin.math.sin(angle).toFloat()) * radius)
    }
}
