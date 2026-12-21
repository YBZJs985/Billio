package com.foldledger.app.ui.forecast

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.AppLayoutMode
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.data.cost.*
import com.foldledger.app.core.designsystem.BillioForecastTokens as F
import com.foldledger.app.core.designsystem.LocalFoldLedgerAppearance
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.runway.FeatureControl
import kotlinx.coroutines.launch
import java.math.BigInteger
import java.text.NumberFormat
import java.util.Locale



@Composable
internal fun ForecastWorkspace(spec: AdaptiveLayoutSpec, clearance: LocalizedCutoutClearance, snapshot: ForecastSnapshot?,
    onBack: () -> Unit) {
    var more by rememberSaveable { mutableStateOf(false) }
    var method by rememberSaveable { mutableStateOf(false) }
    val result = snapshot?.result
    val monthKey = result?.month?.toString()
    var selected by rememberSaveable(monthKey) { mutableIntStateOf(0) }
    val scroll = rememberLazyListState()
    val rightScroll = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val reduced = LocalReduceMotion.current
    BackHandler(com.foldledger.app.ui.insights.LocalInsightBackEnabled.current && !method, onBack = onBack)
    Column(Modifier.fillMaxSize().padding(horizontal = F.CardInset).testTag("forecast_workspace")) {
        Row(Modifier.fillMaxWidth().padding(top = (clearance.topDp + 2).dp, start = clearance.startDp.dp, end = clearance.endDp.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            FeatureControl("返回", "back", onBack, floating = true)
            Text("消费预测", Modifier.weight(1f), style = TextStyle(fontSize = F.Title, color = F.Ink,
                fontWeight = FontWeight.ExtraBold, letterSpacing = (-.7).sp))
            if (result != null) ForecastSmall("${result.month.year} / ${result.month.monthValue.toString().padStart(2, '0')}", 12.sp)
        }
        Spacer(Modifier.height(if (spec.isDualPane || spec.layoutMode == AppLayoutMode.MEDIUM_PORTRAIT) 8.dp else 2.dp))
        if (snapshot == null || result == null) {
            ForecastSmall("正在读取账单")
            return@Column
        }
        val day = (if (selected == 0) result.asOf.dayOfMonth else selected)
            .coerceIn(1, if (result.future.isEmpty()) result.asOf.dayOfMonth else result.month.lengthOfMonth())
        val onSelect: (Int) -> Unit = { selected = it }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val dual = spec.isDualPane && maxWidth >= 585.dp
            val portrait = !dual && (spec.layoutMode == AppLayoutMode.MEDIUM_PORTRAIT || maxWidth >= 475.dp)
            val overview: @Composable () -> Unit = { ForecastHero(result, day, onSelect, dual, portrait) }
            val details: @Composable () -> Unit = {
                ForecastDetails(snapshot, more, { more = !more }, portrait && !dual, compact = !dual && !portrait, onMethod = { method = true },
                    onPayment = { picked ->
                        selected = picked
                        if (!dual) scope.launch { if (reduced) scroll.scrollToItem(0) else scroll.animateScrollToItem(0) }
                    })
            }
            val tiles: @Composable () -> Unit = { ForecastTiles(result, dual, portrait) }
            if (dual) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ForecastScroll(scroll, Modifier.weight(1.35f)) { item("forecastHero") { overview() } }
                ForecastScroll(rightScroll, Modifier.weight(1f)) {
                    item("forecastTiles") { tiles() }
                    item("forecastDetails") { details() }
                }
            } else ForecastScroll(scroll) {
                item("forecastHero") { overview() }
                item("forecastTiles") { tiles() }
                item("forecastDetails") { details() }
            }
        }
        ForecastMethod(result, method) { method = false }
    }
}

@Composable
private fun ForecastScroll(state: LazyListState, modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    val bottom = LocalFLBottomBarHeight.current
    LazyColumn(modifier.fillMaxSize().flScrollEdgeEffect(listState = state, sides = FLScrollEdgeSides.BottomOnly,
        bottomOccludedPadding = flEffectiveBottomEdgeOcclusion(bottom, LocalFLHasBottomNavChrome.current)),
        state = state, contentPadding = PaddingValues(top = 2.dp, bottom = bottom + 13.dp, start = 1.dp, end = 1.dp),
        verticalArrangement = Arrangement.spacedBy(F.CardGap), content = content)
}

@Composable
internal fun ForecastCard(modifier: Modifier = Modifier, padding: Int = 16, gap: Dp = 6.dp,
    content: @Composable ColumnScope.() -> Unit) {
    val appearance = LocalFoldLedgerAppearance.current
    val surface = F.Surface.copy(padding = padding)
    CompositionLocalProvider(LocalFoldLedgerAppearance provides appearance.copy(surface = surface)) {
        FoldLedgerCard(modifier) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap), content = content)
        }
    }
}

@Composable
private fun ForecastHero(result: ForecastResult, day: Int, select: (Int) -> Unit, dual: Boolean, portrait: Boolean) {
    val wide = dual || portrait
    val total = animateMinor(result.total, result.current)
    val monthly = result.monthlyDelta
    val projection = result.future.isNotEmpty()
    val closed = result.status == ForecastStatus.CLOSED
    val selectActual = day <= result.asOf.dayOfMonth
    val picked = if (selectActual) result.actual[day - 1] else result.future.first { it.day.dayOfMonth == day }
    val readout = "${result.month.monthValue} / $day  ·  " + if (selectActual) "实际" else "预测"
    val selectionAmount = (if (selectActual) "" else "约 ") + forecastMoney(picked.value, !selectActual)
    val due = result.payments.filter { it.day.dayOfMonth == day }
    ForecastCard(Modifier.testTag("forecast_hero"), if (dual) 21 else 14, gap = if (wide) 6.dp else 2.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f)) {
                ForecastHeading(if (closed) "本月实际支出" else "预计月底支出", primary = true)
            }
            if (monthly != null) Column(Modifier.background(F.ComparisonSurface, F.BadgeShape)
                .padding(horizontal = 8.dp, vertical = 5.dp), horizontalAlignment = Alignment.End) {
                ForecastSmall("较历史月度", 10.sp)
                Text(forecastSigned(monthly), style = numberStyle(15.sp, if (monthly.signum() < 0) F.Lower else F.Forecast))
            }
        }
        if (wide) Spacer(Modifier.height(5.dp))
        if (total != null) ForecastAmount(total, if (wide) F.HeroExpanded else F.HeroCompact, estimated = !closed)
        else Text(when (result.status) {
            ForecastStatus.UNKNOWN -> "付款日期待确认"
            ForecastStatus.GAP -> "记录待确认"
            else -> "记录还不够"
        }, style = numberStyle(26.sp))
        val range = result.range
        if (range != null) {
            val (low, high) = range
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                ForecastSmall(if (result.status == ForecastStatus.EARLY) "初步估算 · 范围" else "范围")
                Text(forecastMoney(low, true) + "–" + forecastMoney(high, true).removePrefix("¥"),
                    style = numberStyle(13.sp, F.Secondary))
            }
        } else if (result.unknownPlans.isNotEmpty()) {
            ForecastSmall(result.unknownPlans.take(2).joinToString("、"), 12.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically) {
            ForecastLegend("实际", F.Actual)
            if (projection) {
                ForecastLegend("预测", F.Forecast, dashed = true)
                ForecastLegend("范围", F.Band, band = true)
            }
        }
        ForecastChart(result, day, select, "$readout $selectionAmount",
            Modifier.fillMaxWidth().height(when { dual -> F.ChartLandscape; portrait -> F.ChartPortrait; else -> F.ChartCompact })
                .testTag("forecast_chart"))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            ForecastSmall(readout)
            Text(selectionAmount, style = numberStyle(13.sp), maxLines = 1)
            Spacer(Modifier.weight(1f))
            val label = due.joinToString("、") { it.title }.ifBlank { if (day == result.asOf.dayOfMonth) "数据截至此日" else "" }
            Text(label, color = F.Secondary, fontSize = F.Small, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = if (wide) 160.dp else 105.dp))
        }
    }
}

@Composable
private fun ForecastLegend(text: String, color: Color, dashed: Boolean = false, band: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.size(13.dp, 8.dp)) {
            if (band) drawRoundRect(color, cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
            else drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), 1.5.dp.toPx(),
                cap = StrokeCap.Round, pathEffect = if (dashed) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())) else null)
        }
        ForecastSmall(text, 10.sp)
    }
}

@Composable
private fun ForecastTiles(result: ForecastResult, dual: Boolean, portrait: Boolean) {
    val reduced = LocalReduceMotion.current
    val active = rememberSeated(result.month, reduced)
    val pace = result.pace
    val ratio = if (pace.delta == null || pace.baseline.signum() <= 0) 0f else
        (pace.net.toDouble() / pace.baseline.toDouble() / 1.5).coerceIn(0.0, 1.0).toFloat()
    val share = result.remaining?.takeIf { it.signum() > 0 }?.let {
        (result.knownRemaining * 100L.exact() / it).toInt().coerceIn(0, 100)
    }
    val meters by animateFloatAsState(if (active) ratio else 0f,
        FoldLedgerMotion.settle(if (reduced) 0 else FoldLedgerMotion.ForecastChangeMillis), label = "消费速度")
    val ring by animateFloatAsState(if (active) (share ?: 0) / 100f else 0f,
        FoldLedgerMotion.settle(if (reduced) 0 else FoldLedgerMotion.ForecastChangeMillis), label = "已知付款占比")
    val remaining = animateMinor(result.remaining, BigInteger.ZERO)
    val multiple = pace.delta != null && pace.delta >= 1000L.exact()
    val count = animateMinor(pace.delta, BigInteger.ZERO)
    val fontSize = if (portrait) F.TileExpanded else F.TileCompact
    val height = if (dual || portrait) 132.dp else 110.dp
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(F.CardGap)) {
        ForecastCard(Modifier.weight(1f).heightIn(min = height), if (dual) 13 else 11, gap = if (dual || portrait) 6.dp else 3.dp) {
            ForecastHeading("消费速度")
            Spacer(Modifier.height(1.dp))
            val reading = if (multiple && count != null) {
                val ratioLabel = (count + 100L.exact()).toBigDecimal(2).setScale(1, java.math.RoundingMode.HALF_UP)
                "${ratioLabel.toPlainString()} 倍"
            } else count?.let(::forecastSigned) ?: "—"
            Text(reading, style = numberStyle(if (reading.length > 9) 15.sp else fontSize), maxLines = 2)
            if (pace.delta != null) {
                Canvas(Modifier.fillMaxWidth().height(F.MeterHeight)) {
                    val cap = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
                    drawRoundRect(F.PaceTrack, cornerRadius = cap)
                    val width = size.width * meters
                    if (width > 0) drawRoundRect(if (pace.delta.signum() > 0) F.PaceHigh else F.Pace,
                        size = Size(width, size.height), cornerRadius = cap)
                    val marker = size.width * 2 / 3
                    drawLine(F.Unit, Offset(marker, -1.dp.toPx()), Offset(marker, size.height + 1.dp.toPx()),
                        1.6.dp.toPx(), cap = StrokeCap.Round)
                }
            }
            ForecastSmall(when { pace.delta == null -> "暂无可比数据"; multiple -> "历史同期的倍数 · 日常"; else -> "较历史同期 · 日常" })
        }
        ForecastCard(Modifier.weight(1f).heightIn(min = height), if (dual) 13 else 11, gap = if (dual || portrait) 6.dp else 3.dp) {
            ForecastHeading("预计剩余")
            Spacer(Modifier.height(1.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.weight(1f)) {
                    if (remaining == null) Text("—", style = numberStyle(fontSize))
                    else ForecastAmount(remaining, fontSize, estimated = true)
                }
                if (share != null) Canvas(Modifier.size(F.RingSize).semantics { contentDescription = "计划付款占比 $share%" }) {
                    val stroke = F.RingStroke.toPx()
                    val inset = Offset(stroke / 2, stroke / 2)
                    val area = Size(size.width - stroke, size.height - stroke)
                    drawArc(F.RemainingBadge, -90f, 360f, false, inset, area, style = Stroke(stroke))
                    if (ring > 0f) drawArc(F.Remaining, -90f, ring * 360f, false, inset, area,
                        style = Stroke(stroke, cap = StrokeCap.Round))
                }
            }
            ForecastSmall(when {
                result.status == ForecastStatus.CLOSED -> "本月已结束"
                share != null -> "计划付款占 $share%"
                remaining == null -> "已支出 " + forecastMoney(result.current, true)
                else -> "本月无待付支出"
            })
        }
    }
}

@Composable
private fun rememberSeated(key: Any, reduced: Boolean): Boolean {
    var ready by remember(key) { mutableStateOf(reduced) }
    LaunchedEffect(key, reduced) {
        if (!reduced) withFrameNanos { }
        ready = true
    }
    return ready
}

@Composable
private fun ForecastHeading(label: String, primary: Boolean = false) {
    Text(label, fontSize = if (primary) 15.sp else 13.sp, fontWeight = FontWeight.Medium, color = F.Ink)
}

@Composable
internal fun ForecastDisclosure(title: String, hint: String, expanded: Boolean, supporting: String? = null,
    amount: Boolean = false, leading: (@Composable () -> Unit)? = null, alignToTop: Boolean = false, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val reduced = LocalReduceMotion.current
    val rotation by animateFloatAsState(if (expanded) 180f else 0f,
        FoldLedgerMotion.settle(if (reduced) 0 else FoldLedgerMotion.MICRO_MS), label = title)
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(F.PressShape)
        .foldInteractionLayer(source).clickable(source, indication = null, role = Role.Button, onClick = onClick)
        .semantics { stateDescription = if (expanded) "已展开" else "已收起" }
        .padding(start = 5.dp, end = 5.dp, bottom = if (alignToTop) 28.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        leading?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = F.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            if (supporting != null) ForecastSmall(supporting)
        }
        if (amount) Text(hint, style = numberStyle(15.sp))
        else ForecastSmall(hint)
        Canvas(Modifier.size(13.dp).rotate(rotation)) {
            val mid = Offset(center.x, size.height * .66f)
            drawLine(F.Secondary, Offset(size.width * .18f, size.height * .35f), mid, 1.4.dp.toPx(), StrokeCap.Round)
            drawLine(F.Secondary, mid, Offset(size.width * .82f, size.height * .35f), 1.4.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
internal fun ForecastReveal(visible: Boolean, content: @Composable () -> Unit) {
    val reduced = LocalReduceMotion.current
    val duration = if (reduced) 0 else FoldLedgerMotion.PANEL_ENTER_MS
    AnimatedVisibility(visible, enter = expandVertically(FoldLedgerMotion.settle(duration), expandFrom = Alignment.Top, clip = true) +
        fadeIn(FoldLedgerMotion.settle(duration)), exit = shrinkVertically(FoldLedgerMotion.settle(duration), shrinkTowards = Alignment.Top, clip = true) +
        fadeOut(FoldLedgerMotion.settle(duration))) { content() }
}

@Composable
internal fun ForecastSmall(text: String, size: TextUnit = F.Small) {
    Text(text, style = TextStyle(color = F.Secondary, fontSize = size, fontFeatureSettings = "tnum"))
}

internal fun numberStyle(size: TextUnit, color: Color = F.Ink) = TextStyle(fontSize = size,
    color = color, fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum, lnum", letterSpacing = (size.value * -.035f).sp)

internal fun forecastSigned(amount: BigInteger): String = (if (amount.signum() < 0) "−" else "+") + amount.abs() + "%"

internal fun forecastMoney(amount: BigInteger, estimated: Boolean): String {
    val value = if (estimated) forecastRound(amount, 100) else amount
    val parts = value.abs().divideAndRemainder(100L.exact())
    val digits = NumberFormat.getIntegerInstance(Locale.CHINA).format(if (estimated) value.abs() else parts[0])
    return (if (value.signum() < 0) "−" else "") + "¥" + digits + if (estimated) "" else "." + parts[1].toString().padStart(2, '0')
}

@Composable
internal fun ForecastAmount(amount: BigInteger, size: TextUnit, estimated: Boolean) {
    val formatted = remember(amount, estimated) { forecastMoney(amount, estimated) }
    val price = formatted.substringAfter("¥")
    val fraction = price.substringAfter('.', "")
    val style = numberStyle(if (price.substringBefore('.').length > 8) (size.value * .72f).sp else size)
    Text(androidx.compose.ui.text.buildAnnotatedString {
        pushStyle(style.toSpanStyle().copy(color = F.Unit, fontSize = (style.fontSize.value * .54f).sp, fontWeight = FontWeight.SemiBold))
        append(formatted.substringBefore("¥") + "¥")
        pop()
        append(price.substringBefore('.'))
        if (fraction.isNotEmpty()) {
            pushStyle(style.toSpanStyle().copy(color = F.Unit, fontSize = (style.fontSize.value * .60f).sp))
            append(".$fraction")
            pop()
        }
    }, modifier = Modifier.fillMaxWidth(), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun animateMinor(target: BigInteger?, initial: BigInteger): BigInteger? {
    val reduced = LocalReduceMotion.current
    var value by remember { mutableStateOf(if (reduced) target else null) }
    LaunchedEffect(target, reduced) {
        if (target == null || reduced) value = target
        else {
            val previous = value
            val start = previous ?: initial
            val duration = if (previous == null) FoldLedgerMotion.ForecastEnterMillis else FoldLedgerMotion.ForecastChangeMillis
            androidx.compose.animation.core.animate(0f, 1f, animationSpec = FoldLedgerMotion.settle(duration)) { phase, _ ->
                value = start + forecastRound((target - start) * (phase * 10_000).toLong().exact(), 10_000)
            }
            value = target
        }
    }
    return if (target == null) null else if (reduced) target else value ?: initial
}
