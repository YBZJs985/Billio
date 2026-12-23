package com.foldledger.app.ui.runway
import com.foldledger.app.ui.assets.activeJars
import androidx.compose.ui.graphics.Color
import com.foldledger.app.ui.designpreview.SplitAmountText
import androidx.compose.ui.text.TextStyle
import com.foldledger.app.ui.forecast.ForecastViewModel
import com.foldledger.app.ui.lifecycle.LifecycleViewModel
import com.foldledger.app.core.data.InsightOverviewData
import com.foldledger.app.ui.insights.WorkdayArc
import com.foldledger.app.ui.insights.chartFraction
import androidx.compose.ui.graphics.StrokeCap
import com.foldledger.app.core.di.AppContainer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.data.PriceDimension
import com.foldledger.app.ui.insights.workTimeLabel
import com.foldledger.app.ui.insights.unitPriceLabel
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.core.designsystem.CategoryIconSlot
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.ui.subscriptions.SubscriptionBadge
import java.time.LocalDate
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.foldledger.app.core.data.cost.*
import com.foldledger.app.core.data.lifecycle.LifecycleSnapshot
import com.foldledger.app.core.data.moneyflow.MoneyFlowOverviewSnapshot
import com.foldledger.app.core.designsystem.BillioFeatureTokens as Feature
import com.foldledger.app.core.designsystem.BillioForecastTokens as ForecastTokens
import com.foldledger.app.ui.forecast.ForecastSparkline
import com.foldledger.app.ui.forecast.forecastMoney
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun runwayMoney(amount: Long): String = MoneyFormatter.formatDisplay(amount).let {
    if (amount % 100L == 0L) it.removeSuffix(".00") else it
}

internal fun RunwayEstimate.spokenDays() = when (status) {
    RunwayStatus.UNSET -> "设置生活资金"
    RunwayStatus.INSUFFICIENT -> "数据不足"
    RunwayStatus.MISSING_PLAN -> "待补付款计划"
    RunwayStatus.NO_FUNDS -> "无可用资金"
    RunwayStatus.HORIZON -> "至少 365 天"
    RunwayStatus.ESTIMATE -> if (days == 0) "不足 1 天" else "约 $displayDays 天"
}

private data class UpcomingSubSummary(
    val subscription: SubscriptionEntity,
    val daysUntil: Long,
    val countdownLabel: String
)

internal fun resolveNextUpcomingSubscription(
    subscriptions: List<SubscriptionEntity>,
    today: LocalDate
): Pair<SubscriptionEntity, String>? {
    val active = subscriptions
        .filter { it.status.equals("ACTIVE", ignoreCase = true) }
        .sortedBy { it.nextDueDay }
    val next = active.firstOrNull() ?: return null
    val days = next.nextDueDay - today.toEpochDay()
    val label = when {
        days < 0L -> "已逾期 ${-days} 天"
        days == 0L -> "今天续费"
        days == 1L -> "明天续费"
        else -> "$days 天后续费"
    }
    return next to label
}

private data class FeatureText(
    val value: String,
    val support: String,
    val productIcon: String? = null,
    val upcomingSub: UpcomingSubSummary? = null,
    val moneyFlow: MoneyFlowOverviewSnapshot? = null
)

@Composable
private fun tileText(app: AppContainer, overview: InsightOverviewData?, card: FeatureCard, data: RunwaySnapshot?, forecast: ForecastResult?, lifecycle: LifecycleSnapshot?, moneyFlow: MoneyFlowOverviewSnapshot?): FeatureText {
    if (card == FeatureCard.MONEY_FLOW) {
        val mf = moneyFlow ?: return FeatureText("—", "")
        val incoming = mf.totalIncomingRemainingMinor
        val borrowed = mf.totalBorrowedInRemainingMinor
        val primaryValue = when {
            incoming > 0L -> runwayMoney(incoming)
            borrowed > 0L -> runwayMoney(borrowed)
            mf.settledContactCount > 0 -> "全部结清"
            else -> "记录往来"
        }
        val support = when {
            mf.overdueItemCount > 0 -> "${mf.activeContactCount} 方未结 · ${mf.overdueItemCount} 笔逾期"
            incoming > 0L && borrowed > 0L -> "待收/欠我 · 我欠 ${runwayMoney(borrowed)}"
            mf.totalReceivableRemainingMinor > 0L && mf.totalLentOutRemainingMinor > 0L ->
                "欠我 ${runwayMoney(mf.totalLentOutRemainingMinor)} · 待收 ${runwayMoney(mf.totalReceivableRemainingMinor)}"
            mf.totalReceivableRemainingMinor > 0L -> "待收项目款 · ${mf.receivablePayerCount} 方"
            mf.totalLentOutRemainingMinor > 0L -> "别人欠我 · ${mf.lentOutPeopleCount} 人"
            borrowed > 0L -> "我欠别人 · ${mf.borrowedInPeopleCount} 人"
            mf.settledContactCount > 0 -> "已归档 ${mf.settledContactCount} 位往来对象"
            else -> "借还往来 · 待收款项"
        }
        return FeatureText(primaryValue, support, moneyFlow = mf)
    }
    if (card == FeatureCard.TIME || card == FeatureCard.REFUNDS || card == FeatureCard.ANNUAL) {
        val summary = overview ?: return FeatureText("—", "")
        val day = summary.today
        return when (card) {
            FeatureCard.TIME -> FeatureText(summary.workMinutes?.let(::workTimeLabel) ?:
                if (summary.dailyWorkMinutes == null) "设置工时" else "暂无支出", "本月净消费折合工时")
            FeatureCard.REFUNDS -> FeatureText(runwayMoney(summary.monthlyRefunds), "本月到账 ${summary.refundCount} 笔")
            else -> FeatureText(runwayMoney(summary.yearNet), "${day.year} 年至今净消费")
        }
    }
    if (card == FeatureCard.LIFECYCLE) return FeatureText(
        lifecycle?.homeDaily?.let { "${forecastMoney(it, false)} / 天" } ?: "我的物品",
        lifecycle?.confirmedActive?.size?.takeIf { it > 0 }?.let { "${it} 件持有中 · 日均成本" } ?: "查看持有成本与记录"
    )
    if (card == FeatureCard.FORECAST) return FeatureText(
        forecast?.total?.let { forecastMoney(it, forecast.status != ForecastStatus.CLOSED) } ?: "暂无法估算",
        when (forecast?.status) {
            ForecastStatus.CLOSED -> "本月实际净支出"
            ForecastStatus.EARLY -> "预计月底支出 · 初步估算"
            ForecastStatus.UNKNOWN -> "待确认付款日期"
            else -> "预计月底支出"
        }
    )
    if (data == null) return FeatureText("—", "")
    val result = data.estimates.getValue(data.settings.mode)
    return when (card) {
        FeatureCard.RUNWAY -> FeatureText(result.spokenDays(), result.daily?.let {
            "日常开销 ${runwayMoney(it)} / 天 · ${data.settings.mode.label}模式"
        } ?: "生活资金与未来付款")
        FeatureCard.SUBSCRIPTIONS -> FeatureText(runwayMoney(data.subscriptionsDue.totalOutgoing()),
            "未来 30 天 · ${data.subscriptionsDue.size} 笔预计续费")
        FeatureCard.COST -> FeatureText(runwayMoney(data.historicalSpend),
            listOfNotNull("近 60 天实际支出", data.topCategory?.let { "最多：$it" }).joinToString(" · "))
        FeatureCard.PLANS -> {
            val next = resolveNextUpcomingSubscription(data.subscriptions, data.today)
            if (next != null) {
                val (sub, label) = next
                FeatureText(
                    value = sub.name,
                    support = label,
                    upcomingSub = UpcomingSubSummary(sub, sub.nextDueDay - data.today.toEpochDay(), label)
                )
            } else {
                FeatureText(value = "暂无即将续费", support = "点击添加订阅")
            }
        }
        else -> error("handled above")
    }
}

internal fun featureTone(card: FeatureCard) = when (card) {
    FeatureCard.ASSETS, FeatureCard.SAVINGS, FeatureCard.BUDGET -> Colors.TintGoldInk
    FeatureCard.RUNWAY -> Feature.Runway
    FeatureCard.SUBSCRIPTIONS -> Feature.Subscription
    FeatureCard.COST -> Feature.Historical
    FeatureCard.FORECAST, FeatureCard.LIFECYCLE -> ForecastTokens.TrendBadge
    FeatureCard.TIME -> com.foldledger.app.core.designsystem.FLTimeVisual.Blueprint
    FeatureCard.PLANS -> Feature.Subscription
    FeatureCard.PRICE, FeatureCard.ANNUAL -> RedesignTokens.InkPrimary
    FeatureCard.REFUNDS -> RedesignTokens.IncomeGreen
    FeatureCard.MONEY_FLOW -> Colors.MoneyFlowLentInk
}

internal fun featureCardGlyph(card: FeatureCard): BillioFeatureGlyph = when (card) {
    FeatureCard.BUDGET -> BillioFeatureGlyph.BUDGET
    FeatureCard.ASSETS, FeatureCard.SAVINGS -> BillioFeatureGlyph.ASSET_ACCOUNTS
    FeatureCard.RUNWAY -> BillioFeatureGlyph.RUNWAY
    FeatureCard.SUBSCRIPTIONS, FeatureCard.PLANS -> BillioFeatureGlyph.SUBSCRIPTIONS
    FeatureCard.COST -> BillioFeatureGlyph.LIVING_COST
    FeatureCard.FORECAST -> BillioFeatureGlyph.FORECAST
    FeatureCard.LIFECYCLE -> BillioFeatureGlyph.LIFECYCLE
    FeatureCard.TIME -> BillioFeatureGlyph.CONSUMPTION_TIME
    FeatureCard.PRICE -> BillioFeatureGlyph.PRICE_TRACKING
    FeatureCard.REFUNDS -> BillioFeatureGlyph.REFUND
    FeatureCard.ANNUAL -> BillioFeatureGlyph.ANNUAL_REPORT
    FeatureCard.MONEY_FLOW -> BillioFeatureGlyph.MONEY_FLOW
}

@Composable
internal fun FeatureGlyph(card: FeatureCard, badge: Dp = 24.dp, monochrome: Boolean = false) {
    if (card == FeatureCard.SAVINGS) {
        CategoryIconView("savings", CategoryIconSlot.COMPACT_CONTEXT, iconSizeOverride = badge)
        return
    }
    BillioFeatureIcon(
        glyph = featureCardGlyph(card),
        size = badge,
        primaryColor = if (monochrome) Colors.WarmMutedInk else Colors.IconStrokePrimary
    )
}

internal fun featureSnapTarget(origin: Float, displacement: Float, velocity: Float, threshold: Float): Int {
    val fling = abs(velocity) >= threshold && abs(displacement) >= .035f
    if (!fling && abs(displacement) < .19f) return origin.roundToInt()
    val direction = if (fling) -velocity else displacement
    return origin.roundToInt() + if (direction > 0f) 1 else -1
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BillioFeatureCarousel(selected: FeatureCard, forecastModel: ForecastViewModel, onSelect: (FeatureCard) -> Unit,
    onOpen: (FeatureCard) -> Unit, onTick: () -> Unit, modifier: Modifier = Modifier, lifecycleModel: LifecycleViewModel,
    app: AppContainer, runwayModel: RunwayViewModel, cards: List<FeatureCard>) {
    val selectedIndex = cards.indexOf(selected).coerceAtLeast(0)
    fun cardAt(slot: Int) = cards[Math.floorMod(slot, cards.size)]
    var slot by remember { mutableIntStateOf(selectedIndex) }
    var position by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var dragOrigin by remember { mutableFloatStateOf(position) }
    var dragging by remember { mutableStateOf(false) }
    var settle by remember { mutableStateOf<Job?>(null) }
    var picker by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val reduced = LocalReduceMotion.current
    val density = LocalDensity.current
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnTick by rememberUpdatedState(onTick)
    var jarId by rememberSaveable { mutableStateOf<Long?>(null) }
    var jarOpen by rememberSaveable { mutableStateOf(false) }
    val jars = com.foldledger.app.ui.assets.LocalAssets.current?.data?.activeJars().orEmpty()
    val jarIndex = jars.indexOfFirst { it.account.id == jarId }.coerceAtLeast(0)
    if (jarOpen) com.foldledger.app.ui.assets.SavingsCard(jars.getOrNull(jarIndex)?.account?.id) { jarOpen = false }
    var budgetOpen by rememberSaveable { mutableStateOf(false) }
    if (budgetOpen) {
        val calendar by runwayModel.calendar.collectAsStateWithLifecycle()
        com.foldledger.app.ui.insights.BudgetDialog(calendar.first) { budgetOpen = false }
    }
    val currentOnOpen by rememberUpdatedState(onOpen)

    fun choose(target: Int) {
        settle?.cancel()
        if (cards.size < 2) return
        val changed = target != slot
        slot = target
        if (changed) {
            currentOnSelect(cardAt(target))
            currentOnTick()
        }
        if (reduced) position = target.toFloat()
        else {
            val length = when {
                liquidPreview && changed -> FoldLedgerMotion.STEP_ENTER_MS
                liquidPreview -> FoldLedgerMotion.MICRO_MS
                changed -> FoldLedgerMotion.FeatureSettleMillis
                else -> FoldLedgerMotion.FeatureReturnMillis
            }
            settle = scope.launch {
                animate(position, target.toFloat(), animationSpec = FoldLedgerMotion.settle(length)) { value, _ ->
                    position = value
                }
            }
        }
    }

    LaunchedEffect(selected) {
        if (cardAt(slot) != selected && !dragging && settle?.isActive != true) {
            slot = selectedIndex
            position = slot.toFloat()
        }
    }

    BoxWithConstraints(modifier.fillMaxWidth().height(Feature.CardHeight * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)).zIndex(2f)) {
        val canShowSparkline = maxWidth >= 270.dp
        val step = with(density) { (maxWidth + Feature.CardGap).toPx() }
        val thresholdVelocity = with(density) { 420.dp.toPx() }
        val dragState = rememberDraggableState { delta ->
            if (cards.size > 1 && step > 0f) position = (position - delta / step).coerceIn(dragOrigin - 1f, dragOrigin + 1f)
        }
        val visibleSlot by remember(reduced) { derivedStateOf { if (reduced) slot else position.roundToInt() } }
        val shifting by remember(reduced) { derivedStateOf { !reduced && (abs(position - slot) > .01f || dragging) } }
        val viewport = if (liquidPreview) Modifier.clipToBounds() else {
            val edgePaint = remember { Paint() }
            val neutral = RedesignTokens.CanvasBg
            Modifier.drawWithContent {
                val overflow = Feature.CardOverflow.toPx()
                if (!shifting) {
                    drawContent()
                } else {
                    val canvas = drawContext.canvas
                    val edge = Feature.EdgeFade.toPx()
                    val end = size.width
                    val height = size.height + overflow * 2
                    canvas.saveLayer(Rect(0f, -overflow, end, size.height + overflow), edgePaint)
                    try {
                        clipRect(0f, -overflow, end, size.height + overflow) { this@drawWithContent.drawContent() }
                        val clear = neutral.copy(alpha = 0f)
                        drawRect(Brush.horizontalGradient(listOf(neutral, clear), 0f, edge),
                            Offset(0f, -overflow), Size(edge, height), blendMode = BlendMode.DstOut)
                        drawRect(Brush.horizontalGradient(listOf(clear, neutral), end - edge, end),
                            Offset(end - edge, -overflow), Size(edge, height), blendMode = BlendMode.DstOut)
                    } finally {
                        canvas.restore()
                    }
                }
            }
        }
        Box(Modifier.fillMaxSize().testTag("home_feature_carousel").reserveHorizontalSwipe()
            .then(viewport)
            .draggable(dragState, Orientation.Horizontal, startDragImmediately = !dragging && shifting,
                onDragStarted = {
                    settle?.cancel()
                    dragging = true
                    dragOrigin = position
                },
                onDragStopped = { velocity ->
                    dragging = false
                    val displacement = position - dragOrigin
                    choose(featureSnapTarget(dragOrigin, displacement, velocity, thresholdVelocity))
                }
            )) {
            val range = if (shifting) visibleSlot - 1..visibleSlot + 1 else visibleSlot..visibleSlot
            // Subscribe once per data source. The two neighbours are needed only during a swipe.
            val visible = range.map(::cardAt)
            val data = if (visible.any { it == FeatureCard.RUNWAY || it == FeatureCard.SUBSCRIPTIONS ||
                it == FeatureCard.COST || it == FeatureCard.PLANS }) runwayModel.state.collectAsStateWithLifecycle().value else null
            val forecast = if (FeatureCard.FORECAST in visible)
                forecastModel.state.collectAsStateWithLifecycle().value?.result else null
            val lifecycle = if (FeatureCard.LIFECYCLE in visible)
                lifecycleModel.state.collectAsStateWithLifecycle().value else null
            val overview = if (visible.any { it == FeatureCard.TIME || it == FeatureCard.REFUNDS || it == FeatureCard.ANNUAL }) {
                val calendar by runwayModel.calendar.collectAsStateWithLifecycle()
                runwayModel.overview.collectAsStateWithLifecycle().value?.takeIf { it.first == calendar }?.second
            } else null
            val moneyFlow = if (FeatureCard.MONEY_FLOW in visible) {
                runwayModel.balanceOverview.collectAsStateWithLifecycle().value
            } else null
            for (index in range) key(index) {
                val card = cardAt(index)
                val active = index == slot
                val interactions = remember { MutableInteractionSource() }
                Box(Modifier.fillMaxSize()
                    .then(if (!liquidPreview && active) Modifier.zIndex(1f) else Modifier)
                    .graphicsLayer {
                        val delta = if (reduced) 0f else index - position
                        translationX = delta * step
                        if (!liquidPreview && card != FeatureCard.ASSETS && cardAt(slot) != FeatureCard.ASSETS) {
                            val tilt = delta.coerceIn(-1f, 1f)
                            translationY = abs(tilt) * 5.dp.toPx()
                            rotationZ = (delta * 9f).coerceIn(-6f, 6f)
                            rotationY = tilt * -12f
                            scaleX = 1f - abs(tilt) * .045f
                            scaleY = scaleX
                            cameraDistance = 900.dp.toPx()
                            clip = false
                        }
                    }
                    .foldLedgerCard()
                    .then(if (active) Modifier.onKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) false
                        else when (event.key) {
                            Key.DirectionLeft -> { choose(slot - 1); true }
                            Key.DirectionRight -> { choose(slot + 1); true }
                            else -> false
                        }
                    }.foldInteractionLayer(interactions).combinedClickable(
                        interactionSource = interactions, indication = null, role = Role.Button, onClickLabel = "打开${card.label}",
                        onLongClickLabel = "选择首页功能", onLongClick = { if (!dragging) picker = true },
                        onClick = {
                            if (!dragging && abs(position - slot) < .10f) {
                                when (card) {
                                    FeatureCard.BUDGET -> budgetOpen = true
                                    FeatureCard.SAVINGS -> jarOpen = true
                                    else -> currentOnOpen(card)
                                }
                            }
                        }
                    ).testTag("feature_${card.key}") else Modifier.clearAndSetSemantics {})
                    .then(if (card == FeatureCard.ASSETS) Modifier.padding(start = 4.dp, end = 49.dp)
                        else Modifier.padding(start = 4.dp, end = 49.dp, top = 9.dp, bottom = 8.dp))) tile@{
                    if (card == FeatureCard.SAVINGS) {
                        com.foldledger.app.ui.assets.HomeJarTile(jars, jarIndex, if (active && !shifting && jars.size > 1) ({
                            jarId = jars[(jarIndex + 1) % jars.size].account.id
                        }) else null)
                        return@tile
                    }
                    if (card == FeatureCard.ASSETS) {
                        com.foldledger.app.ui.assets.AssetSummary(runwayModel.calendar.collectAsStateWithLifecycle().value.first,
                            compact = true, manage = { currentOnOpen(card) })
                        return@tile
                    }
                    if (card == FeatureCard.BUDGET) {
                        val (today, zone) = runwayModel.calendar.collectAsStateWithLifecycle().value
                        com.foldledger.app.ui.insights.HomeBudgetCard(today, zone)
                        return@tile
                    }
                    val content = tileText(app, overview, card, data, forecast, lifecycle, moneyFlow)
                    val graphic = canShowSparkline && when (card) {
                        FeatureCard.COST -> data?.topIcon != null && data.historicalSpend > 0
                        FeatureCard.TIME -> overview?.workMinutes != null && overview.dailyWorkMinutes != null
                        FeatureCard.PRICE -> content.productIcon != null
                        FeatureCard.ANNUAL -> !overview?.monthlyNet.isNullOrEmpty()
                        FeatureCard.FORECAST -> forecast?.total != null
                        FeatureCard.LIFECYCLE -> lifecycle?.confirmedActive?.isNotEmpty() == true
                        FeatureCard.RUNWAY -> data?.estimates?.get(data.settings.mode)?.days != null
                        FeatureCard.PLANS -> content.upcomingSub != null
                        FeatureCard.SUBSCRIPTIONS -> data?.subscriptionsDue?.isNotEmpty() == true
                        FeatureCard.MONEY_FLOW -> content.moneyFlow?.let { it.totalIncomingRemainingMinor > 0L || it.totalBorrowedInRemainingMinor > 0L } == true
                        else -> false
                    }
                    if (graphic) Box(Modifier.align(Alignment.CenterEnd).size(85.dp, 45.dp), contentAlignment = Alignment.Center) {
                        when (card) {
                            FeatureCard.COST -> {
                                val share = chartFraction(data!!.topMinor, data.historicalSpend)
                                val tone = featureTone(card)
                                Canvas(Modifier.size(46.dp)) {
                                    val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                                    drawCircle(tone.copy(alpha = .10f), style = stroke)
                                    drawArc(tone, -90f, 360f * share, false, style = stroke)
                                }
                                CategoryIconView(data.topIcon!!, CategoryIconSlot.PRIMARY_GRID, iconSizeOverride = 32.dp)
                            }
                            FeatureCard.PRICE -> CategoryIconView(content.productIcon!!, CategoryIconSlot.PRIMARY_GRID, iconSizeOverride = 42.dp)
                            FeatureCard.TIME -> {
                                val daily = overview!!.dailyWorkMinutes!!
                                val part = overview.workMinutes!!.mod(daily.toBigInteger())
                                WorkdayArc(part.toFloat() / daily)
                            }
                            FeatureCard.ANNUAL -> {
                                val values = overview!!.monthlyNet
                                val shares = remember(values) {
                                    val peak = values.maxOrNull() ?: 1L
                                    values.map { chartFraction(it, peak) }
                                }
                                Canvas(Modifier.fillMaxSize()) {
                                    val step = size.width / 12
                                    repeat(12) { n ->
                                        val x = (n + .5f) * step
                                        val y = size.height - step * .5f
                                        val h = (shares.getOrNull(n) ?: 0f) * (size.height - step)
                                        if (h > 0) drawLine(RedesignTokens.InkPrimary, Offset(x, y), Offset(x, y - h),
                                            step * .58f, StrokeCap.Round)
                                        else drawCircle(RedesignTokens.InkMuted, step * .18f, Offset(x, y))
                                    }
                                }
                            }
                            FeatureCard.FORECAST -> ForecastSparkline(forecast!!, Modifier.fillMaxSize())
                            FeatureCard.LIFECYCLE -> com.foldledger.app.ui.lifecycle.LifecycleThumbnails(
                                lifecycle!!.confirmedActive, lifecycleModel, 41.dp, 2, com.foldledger.app.ui.lifecycle.homePins())
                            FeatureCard.RUNWAY -> {
                                val days = data!!.estimates.getValue(data.settings.mode).days ?: 0
                                val fraction by androidx.compose.animation.core.animateFloatAsState(
                                    (days.toFloat() / data.scale).coerceIn(0f, 1f),
                                    FoldLedgerMotion.settle(if (reduced) FoldLedgerMotion.InstantMs else FoldLedgerMotion.FeatureSettleMillis),
                                    label = "runway days")
                                Canvas(Modifier.fillMaxSize()) {
                                    val stepX = size.width / 18
                                    repeat(18) { k ->
                                        val x = (k + .5f) * stepX
                                        val fill = if (k < fraction * 18f) Feature.TrackFill else Feature.Runway
                                        drawLine(fill, Offset(x, size.height * if (k % 3 == 0) .19f else .38f),
                                            Offset(x, size.height * .85f), stepX * .59f, androidx.compose.ui.graphics.StrokeCap.Round)
                                    }
                                }
                            }
                            FeatureCard.PLANS -> {
                                val nextSub = content.upcomingSub?.subscription
                                if (nextSub != null) {
                                    SubscriptionBadge(
                                        iconSourceType = nextSub.iconSourceType,
                                        brandId = nextSub.brandId,
                                        customImageId = nextSub.customImageId,
                                        fallbackIconKey = nextSub.iconKey,
                                        label = nextSub.name,
                                        brandRegistry = app.subscriptionBrandRegistry,
                                        customImageStore = app.subscriptionCustomImageStore,
                                        size = 42.dp
                                    )
                                }
                            }
                            FeatureCard.MONEY_FLOW -> {
                                val mf = content.moneyFlow!!
                                val maxLane = maxOf(
                                    mf.totalLentOutRemainingMinor,
                                    mf.totalReceivableRemainingMinor,
                                    mf.totalBorrowedInRemainingMinor,
                                    1L
                                ).toFloat()
                                val lentBar = (mf.totalLentOutRemainingMinor / maxLane).coerceIn(0f, 1f)
                                val recBar = (mf.totalReceivableRemainingMinor / maxLane).coerceIn(0f, 1f)
                                val borBar = (mf.totalBorrowedInRemainingMinor / maxLane).coerceIn(0f, 1f)
                                val lentInk = Colors.MoneyFlowLentInk
                                val recInk = Colors.MoneyFlowReceivableInk
                                val borInk = Colors.MoneyFlowBorrowedInk
                                val trackInk = Colors.SoftRecessedBg
                                Canvas(Modifier.fillMaxSize()) {
                                    val strokeW = 5.5.dp.toPx()
                                    val padX = 4.dp.toPx()
                                    val usableW = (size.width - padX * 2f).coerceAtLeast(8f)
                                    val lanes = listOf(
                                        Triple(0.22f, lentBar, lentInk),
                                        Triple(0.50f, recBar, recInk),
                                        Triple(0.78f, borBar, borInk)
                                    )
                                    lanes.forEach { (yFrac, frac, ink) ->
                                        val y = size.height * yFrac
                                        drawLine(trackInk, Offset(padX, y), Offset(padX + usableW, y), strokeW, StrokeCap.Round)
                                        if (frac > 0f) {
                                            drawLine(ink, Offset(padX, y), Offset(padX + (usableW * frac).coerceAtLeast(strokeW), y), strokeW, StrokeCap.Round)
                                        }
                                    }
                                }
                            }
                            else -> Canvas(Modifier.fillMaxSize()) {
                                val y = size.height * .62f
                                val ink = Feature.Subscription
                                drawLine(ink.copy(alpha = .4f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                                data!!.subscriptionsDue.forEach {
                                    val offset = (it.day.toEpochDay() - data.today.toEpochDay()).coerceIn(0L, 29L)
                                    drawCircle(ink, 3.dp.toPx(), Offset(4.dp.toPx() + (size.width - 8.dp.toPx()) * offset / 29f, y))
                                }
                            }
                        }
                    }
                    Column(Modifier.fillMaxWidth().padding(end = if (graphic) 94.dp else 0.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FeatureGlyph(card, 18.dp)
                        Text(card.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = RedesignTokens.InkPrimary)
                        val context = when (card) {
                            FeatureCard.COST -> "近 60 天"
                            FeatureCard.PLANS -> content.upcomingSub?.countdownLabel ?: ""
                            FeatureCard.SUBSCRIPTIONS -> "未来 30 天"
                            FeatureCard.FORECAST -> "月底预计"
                            FeatureCard.TIME, FeatureCard.REFUNDS -> "本月"
                            FeatureCard.ANNUAL -> "今年"
                            FeatureCard.PRICE -> content.support
                            FeatureCard.LIFECYCLE -> lifecycle?.confirmedActive?.size?.let { "$it 件" }.orEmpty()
                            FeatureCard.RUNWAY -> data?.settings?.mode?.label.orEmpty()
                            FeatureCard.ASSETS, FeatureCard.SAVINGS, FeatureCard.MONEY_FLOW, FeatureCard.BUDGET -> content.support
                        }
                        if (context.isNotBlank()) Text(context, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontSize = 11.sp, color = RedesignTokens.InkSecondary)
                    }
                    val reading = TextStyle(fontSize = if (content.value.length > 14) 14.sp else 18.sp,
                        lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, color = RedesignTokens.InkPrimary,
                        fontFeatureSettings = "tnum")
                    val change = Modifier.foldSettleOnChange(content.value, MotionTravel.Amount)
                    if (content.value.startsWith("¥")) SplitAmountText("¥", content.value.drop(1),
                        reading, reading.copy(fontSize = 13.sp), modifier = change, softWrap = false, maxLines = 1)
                    else Text(content.value, modifier = change, style = reading, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.TopEnd).padding(end = 5.dp, top = 9.dp).zIndex(3f),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(3.dp))
            if (!shifting) FeatureControl("选择首页功能", "more", { picker = true })
        }
    }

    HomeFeaturePicker(open = picker, visibleCards = cards, selected = cardAt(slot), onDismiss = { picker = false }) { card ->
        if (picker) {
            picker = false
            val offset = (cards.indexOf(card) - cards.indexOf(cardAt(slot)) + cards.size) % cards.size
            if (offset != 0) choose(slot + if (offset > cards.size / 2) offset - cards.size else offset)
        }
    }
}

@Composable
internal fun FeatureControl(label: String, symbol: String, onClick: () -> Unit, floating: Boolean = false, soft: Boolean = false) {
    val interactions = remember { MutableInteractionSource() }
    val ink = RedesignTokens.InkPrimary
    Box(Modifier.size(48.dp).previewPress(interactions)
        .then(when {
            liquidPreview && floating -> Modifier.foldLedgerControlShadow(24.dp, androidx.compose.ui.graphics.Color.Transparent).neutralControl(CircleShape)
            liquidPreview && soft -> Modifier.neutralControl(CircleShape)
            floating -> Modifier.foldLedgerControlShadow(24.dp, RedesignTokens.SheetSurface)
            soft -> Modifier.background(RedesignTokens.SoftRecessedBg, CircleShape)
            else -> Modifier
        })
        .clip(CircleShape).foldInteractionLayer(interactions, outline = CircleShape)
        .clickable(interactions, indication = null, role = Role.Button, onClick = onClick)
        .then(Modifier.featureDescription(label)), contentAlignment = Alignment.Center) {
        if (symbol == "more") {
            Box(Modifier.size(30.dp).background(RedesignTokens.SoftRecessedBg, CircleShape),
                contentAlignment = Alignment.Center) {
                MoreDots(ink)
            }
            return@Box
        }
        Canvas(Modifier.size(if (floating) 20.dp else 17.dp)) {
            val p = size.minDimension / 24f
            val shape = Path()
            fun move(x: Float, y: Float) = shape.moveTo(x*p,y*p)
            fun line(x: Float, y: Float) = shape.lineTo(x*p,y*p)
            when (symbol) {
                "close" -> { move(6f, 6f); line(18f, 18f); move(18f, 6f); line(6f, 18f) }
                "back" -> { move(15f, 5f); line(8f, 12f); line(15f, 19f) }
                "next" -> { move(9f, 5f); line(16f, 12f); line(9f, 19f) }
                "settings" -> {
                    for (y in listOf(5f, 12f, 19f)) { move(3f, y); line(21f, y) }
                    move(8f, 2f); line(8f, 8f); move(15f, 9f); line(15f,15f); move(10f,16f); line(10f,22f)
                }
            }
            drawPath(shape, ink, style = Stroke(1.7f*p))
        }
    }
}

@Composable
private fun MoreDots(ink: Color) {
    Canvas(Modifier.size(16.dp)) {
        for (index in -1..1) {
            drawCircle(ink, 1.35.dp.toPx(), Offset(center.x + index * size.width / 3f, center.y))
        }
    }
}
