package com.foldledger.app.ui.runway

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.Icon
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.PreviewIconKey
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.AppLayoutMode
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.data.cost.*
import com.foldledger.app.core.designsystem.BillioFeatureTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens as Ink
import java.time.LocalDate
import kotlin.math.roundToInt

private enum class RunwayPage { MAIN, BASIS, SCHEDULE, FIXED }

internal fun Modifier.featureDescription(label: String) = semantics { contentDescription = label }

@Composable
internal fun RunwayWorkspace(spec: AdaptiveLayoutSpec, clearance: LocalizedCutoutClearance, data: RunwaySnapshot?,
    model: RunwayViewModel, onBack: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(RunwayPage.MAIN) }
    var fundsOpen by rememberSaveable { mutableStateOf(false) }
    var editingPlan by rememberSaveable { mutableStateOf<String?>(null) }
    var mode by rememberSaveable { mutableStateOf<RunwayMode?>(null) }
    val error by model.writeError.collectAsStateWithLifecycle()
    val back = { if (page == RunwayPage.MAIN) onBack() else page = RunwayPage.MAIN }
    BackHandler(com.foldledger.app.ui.insights.LocalInsightBackEnabled.current && !fundsOpen && editingPlan == null, onBack = back)
    Column(Modifier.fillMaxSize().padding(horizontal = RedesignSpacing.OuterHorizontal).testTag("runway_workspace")) {
        val title = when (page) {
            RunwayPage.MAIN -> "生活续航"
            RunwayPage.BASIS -> "计算依据"
            RunwayPage.SCHEDULE -> "付款日程"
            RunwayPage.FIXED -> "固定付款计划"
        }
        Row(Modifier.fillMaxWidth().padding(top = clearance.topDp.dp + 3.dp, start = clearance.startDp.dp, end = clearance.endDp.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FeatureControl("返回", "back", back, floating = true)
            Text(title, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink.InkPrimary)
            if (data != null) FeatureControl("资金与设置", "settings", { fundsOpen = true }, floating = true)
        }
        Spacer(Modifier.height(10.dp))
        if (error) FoldLedgerTextAction("设置保存失败，轻点关闭提示", model::dismissError, danger = true)
        if (data == null) {
            FoldLedgerBody("读取生活续航…", secondary = true)
        } else {
            val active = mode ?: data.settings.mode
            val estimate = data.estimates.getValue(active)
            val overview: @Composable () -> Unit = { RunwayHero(data, estimate, spec.layoutMode != AppLayoutMode.MEDIUM_PORTRAIT && !spec.isDualPane) }
            val controls: @Composable () -> Unit = {
                RunwayModes(data, active, compact = spec.layoutMode != AppLayoutMode.MEDIUM_PORTRAIT && !spec.isDualPane) {
                    mode = it
                    model.update { settings -> settings.copy(mode = it) }
                }
            }
            val schedule: @Composable () -> Unit = {
                PaymentTimeline(data.upcoming, heading = "未来 30 天", limit = 4, onMore = { page = RunwayPage.SCHEDULE })
            }
            val detail: @Composable () -> Unit = {
                RunwayLinks(data, estimate, { page = RunwayPage.BASIS }, { fundsOpen = true }, { page = RunwayPage.FIXED })
            }
            when (page) {
                RunwayPage.MAIN -> when {
                    spec.isDualPane -> BoxWithConstraints(Modifier.fillMaxSize()) {
                        if (maxWidth >= 560.dp) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            RunwayScroll(Modifier.weight(.95f)) { item { overview() }; item { controls() }; item { detail() } }
                            RunwayScroll(Modifier.weight(1.05f)) {
                                if (data.missing.isNotEmpty()) item { MissingPlans(data) { page = RunwayPage.FIXED } }
                                item { schedule() }
                            }
                        } else RunwayScroll {
                            item { overview() }; item { controls() }
                            if (data.missing.isNotEmpty()) item { MissingPlans(data) { page = RunwayPage.FIXED } }
                            item { schedule() }; item { detail() }
                        }
                    }
                    spec.layoutMode == AppLayoutMode.MEDIUM_PORTRAIT -> RunwayScroll {
                        item { overview() }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    controls()
                                    if (data.missing.isNotEmpty()) MissingPlans(data) { page = RunwayPage.FIXED }
                                    detail()
                                }
                                Column(Modifier.weight(1f)) { schedule() }
                            }
                        }
                    }
                    else -> RunwayScroll {
                        item { overview() }; item { controls() }
                        if (data.missing.isNotEmpty()) item { MissingPlans(data) { page = RunwayPage.FIXED } }
                        item { schedule() }; item { detail() }
                    }
                }
                RunwayPage.BASIS -> RunwayScroll {
                    item { RunwayBasis(data, estimate, active) { page = RunwayPage.FIXED } }
                }
                RunwayPage.SCHEDULE -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    val paymentContent: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
                        item { PaymentTimeline(data.upcoming, "未来 30 天") }
                        item { FoldLedgerCard { DetailLink("管理固定付款计划") { page = RunwayPage.FIXED } } }
                    }
                    if (spec.isDualPane && maxWidth >= 560.dp) {
                        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            RunwayScroll(Modifier.weight(.95f)) { item { overview() }; item { controls() } }
                            RunwayScroll(Modifier.weight(1.05f), content = paymentContent)
                        }
                    } else RunwayScroll(content = paymentContent)
                }
                RunwayPage.FIXED -> RunwayScroll {
                    val scheduled = data.scheduledRules
                    if (scheduled.isNotEmpty()) {
                        item("scheduled_header") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                FoldLedgerHeading("已绑定定时记账")
                                FoldLedgerStatusPill("自动同步", FoldLedgerTint.GOLD)
                            }
                        }
                        items(scheduled, key = { "sched_${it.id}" }) { rule ->
                            FoldLedgerCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(rule.title.ifBlank { "定时支出" }, fontWeight = FontWeight.SemiBold, color = Ink.InkPrimary)
                                        val cycleText = if (rule.intervalValue > 1) {
                                            "每 ${rule.intervalValue} ${rule.frequencyType.label.removePrefix("每")}"
                                        } else {
                                            rule.frequencyType.label
                                        }
                                        FoldLedgerBody(
                                            "$cycleText · 下次 ${dateLabel(LocalDate.ofEpochDay(rule.nextRunDay))}",
                                            secondary = true
                                        )
                                    }
                                    Text(
                                        text = runwayMoney(rule.amountMinor),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Ink.InkPrimary,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                }
                            }
                        }
                    }
                    val groups = data.groups + data.settings.fixed.filter { saved -> data.groups.none { it.key == saved.key } }
                        .map { FixedGroup(it.key, it.title, null, it.payment?.amount ?: 0) }
                    if (groups.isNotEmpty() && scheduled.isNotEmpty()) {
                        item("manual_fixed_header") {
                            FoldLedgerHeading("历史固定支出", Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                        }
                    }
                    if (groups.isEmpty() && scheduled.isEmpty()) item {
                        FoldLedgerCard {
                            FoldLedgerBody("暂无固定付款计划，可在管理 → 定时记账中添加支出规则自动同步。", secondary = true)
                        }
                    }
                    items(groups, key = { it.key }) { group ->
                        val plan = data.settings.fixed.firstOrNull { it.key == group.key }
                        FoldLedgerCard(onClick = { editingPlan = group.key }) {
                            Text(group.title, fontWeight = FontWeight.SemiBold, color = Ink.InkPrimary)
                            val linked = data.subscriptions.firstOrNull { it.id == plan?.subscriptionId }
                            FoldLedgerBody(when {
                                plan?.stopped == true -> "已停付"
                                linked != null -> "由订阅续费计入 · ${linked.name}"
                                plan?.payment != null -> "${plan.cycle.label} · ${dateLabel(LocalDate.ofEpochDay(plan.payment.day))} · ${runwayMoney(plan.payment.amount)}"
                                else -> "待补付款计划"
                            }, secondary = true)
                        }
                    }
                }
            }
            if (fundsOpen) RunwayFundsDialog(data, { fundsOpen = false }) { change -> model.update(change) }
            val key = editingPlan
            if (key != null) {
                val stored = data.settings.fixed.firstOrNull { it.key == key }
                val group = data.groups.firstOrNull { it.key == key }
                    ?: stored?.let { FixedGroup(it.key, it.title, null, it.payment?.amount ?: 0) }
                if (group != null) FixedPlanDialog(data, group, stored, { editingPlan = null }) { plan ->
                    model.update { config -> config.copy(fixed = config.fixed.filterNot { it.key == key } + listOfNotNull(plan)) }
                }
            }
        }
    }
}

@Composable
private fun RunwayScroll(modifier: Modifier = Modifier, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    val scroll = rememberLazyListState()
    val bottom = LocalFLBottomBarHeight.current
    LazyColumn(modifier.fillMaxSize().flScrollEdgeEffect(listState = scroll, sides = FLScrollEdgeSides.Vertical,
        bottomOccludedPadding = flEffectiveBottomEdgeOcclusion(bottom, LocalFLHasBottomNavChrome.current)),
        state = scroll, contentPadding = PaddingValues(bottom = bottom + 12.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp), content = content)
}

private data class MetricFrame(val displayDays: Int, val trackDays: Int, val daily: Long, val available: Long)
private fun visualAmount(from: Long, to: Long, fraction: Int): Long =
    (from.exact() + (to.exact() - from.exact()) * fraction.toLong().exact() / 1_000L.exact()).toLong()

@Composable
private fun RunwayHero(data: RunwaySnapshot, estimate: RunwayEstimate, compact: Boolean) {
    val reduced = LocalReduceMotion.current
    val valid = estimate.status == RunwayStatus.ESTIMATE || estimate.status == RunwayStatus.HORIZON
    val target = if (valid) MetricFrame(estimate.displayDays ?: 0, (estimate.days ?: 0) * 1_000, estimate.daily ?: 0, estimate.available) else null
    var display by remember { mutableStateOf<MetricFrame?>(null) }
    LaunchedEffect(target, reduced) {
        if (target == null || reduced) {
            display = target
        } else {
            val start = display
            val from = start ?: MetricFrame(0, 0, 0, 0)
            val duration = if (start == null) FoldLedgerMotion.RunwayEnterMillis else FoldLedgerMotion.RunwayChangeMillis
            animate(initialValue = 0f, targetValue = 1f,
                animationSpec = FoldLedgerMotion.settle(duration)) { value, _ ->
                val part = (value * 1_000f).roundToInt().coerceIn(0, 1_000)
                display = MetricFrame(
                    from.displayDays + (target.displayDays - from.displayDays) * part / 1_000,
                    from.trackDays + (target.trackDays - from.trackDays) * part / 1_000,
                    visualAmount(from.daily, target.daily, part),
                    visualAmount(from.available, target.available, part)
                )
            }
            display = target
        }
    }
    val frame = if (valid && !reduced) display ?: MetricFrame(0, 0, 0, 0) else target
    Column(
        Modifier.fillMaxWidth().testTag("runway_hero").foldLedgerCard()
            .padding(horizontal = 14.dp, vertical = if (compact) 12.dp else 15.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            FoldLedgerBody(if (estimate.status == RunwayStatus.HORIZON) "至少可维持" else "预计可维持", secondary = true)
        }
        val displayNumber = when {
            estimate.status == RunwayStatus.NO_FUNDS -> "0"
            estimate.status == RunwayStatus.UNSET -> "待设置"
            !valid -> "—"
            estimate.status == RunwayStatus.ESTIMATE && target?.displayDays == 0 -> "不足 1"
            else -> (frame?.displayDays ?: 0).toString()
        }
        Row(Modifier.fillMaxWidth().featureDescription(estimate.spokenDays()), verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            val size = if (displayNumber.startsWith("不足") || displayNumber == "待设置") 46.sp else 64.sp
            val digitCount = data.estimates.values.mapNotNull { it.displayDays }.maxOrNull()?.toString()?.length ?: 1
            val minWidth = if (valid && target?.displayDays != 0) with(LocalDensity.current) { (size * .53f * digitCount).toDp() } else 0.dp
            Text(displayNumber, Modifier.widthIn(min = minWidth), fontSize = size,
                lineHeight = 73.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-3).sp,
                color = Ink.InkPrimary, style = TextStyle(fontFeatureSettings = "tnum"), maxLines = 1)
            if (valid || estimate.status == RunwayStatus.NO_FUNDS) {
                Text("天", Modifier.padding(bottom = 7.dp), fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Ink.InkPrimary)
            }
        }
        if (frame != null) {
            val accessible = "从今天起 ${estimate.displayDays} 天，共 ${data.scale} 天刻度"
            Canvas(Modifier.fillMaxWidth().height(15.dp).featureDescription(accessible).testTag("runway_meter")) {
                val gaps = 3.dp.toPx()
                val unit = size.width / 20
                val fill = (frame.trackDays.toFloat() / (data.scale * 1_000)).coerceIn(0f, 1f) * size.width
                repeat(20) { index ->
                    val x = index * unit
                    val width = (unit - gaps).coerceAtLeast(0f)
                    drawRect(BillioFeatureTokens.Track, Offset(x, 0f), Size(width, size.height))
                    val lit = (fill - x).coerceIn(0f, width)
                    if (lit > 0f) drawRect(BillioFeatureTokens.TrackFill, Offset(x, 0f), Size(lit, size.height))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Small("今天"); Small("${data.scale} 天")
            }
        }
        DividerLine()
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1.22f)) {
                Small("日常开销")
                Text((frame?.daily ?: estimate.daily)?.let { "${runwayMoney(it)} / 天" } ?: "—", fontSize = 20.sp,
                    fontWeight = FontWeight.Bold, color = Ink.InkPrimary, style = TextStyle(fontFeatureSettings = "tnum"))
            }
            Column(Modifier.weight(1f)) {
                Small("可用生活资金")
                Text(if (estimate.status == RunwayStatus.UNSET) "—" else runwayMoney(frame?.available ?: estimate.available),
                    fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink.InkPrimary, style = TextStyle(fontFeatureSettings = "tnum"))
            }
        }
        if (!valid) Small(when (estimate.status) {
            RunwayStatus.UNSET -> "先设置现有资金及应急储备"
            RunwayStatus.NO_FUNDS -> "留出应急储备后无可用资金"
            RunwayStatus.INSUFFICIENT -> "日常账单不足以估算续航"
            else -> "有固定支出需要补全付款计划"
        })
    }
}

@Composable
private fun RunwayModes(data: RunwaySnapshot, selected: RunwayMode, compact: Boolean, onSelect: (RunwayMode) -> Unit) {
    val reduced = LocalReduceMotion.current
    val modes = RunwayMode.entries
    val selectedIndex = modes.indexOf(selected).coerceAtLeast(0)
    Column(
        Modifier
            .fillMaxWidth()
            .foldLedgerCard()
            .padding(horizontal = 14.dp, vertical = if (compact) 9.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .clip(FoldLedgerWorkspaceTokens.InsetShape)
                .background(Ink.SegmentedTrackBg)
                .then(
                    if (Ink.isDark) Modifier.border(
                        FoldLedgerWorkspaceTokens.DividerThickness,
                        Ink.CardBorderLight,
                        FoldLedgerWorkspaceTokens.InsetShape
                    ) else Modifier
                )
                .padding(4.dp)
                .selectableGroup()
        ) {
            val slotCount = modes.size
            val slotGap = 4.dp
            val slotWidth = ((maxWidth - slotGap * (slotCount - 1)) / slotCount).coerceAtLeast(1.dp)
            val targetOffset = (slotWidth + slotGap) * selectedIndex
            val indicatorOffset by animateDpAsState(
                targetValue = targetOffset,
                animationSpec = if (reduced) FoldLedgerMotion.settle(FoldLedgerMotion.InstantMs) else FoldLedgerMotion.snappySpring(),
                label = "runway_mode_indicator"
            )
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(slotWidth)
                    .height(50.dp)
                    .clip(FoldLedgerWorkspaceTokens.RunwaySwitchInnerShape)
                    .background(FoldLedgerColors.AccentYellow)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(slotGap)
            ) {
                modes.forEach { mode ->
                    val isSelected = mode == selected
                    val result = data.estimates.getValue(mode)
                    val source = remember(mode) { MutableInteractionSource() }
                    val targetTitleColor = if (isSelected) FoldLedgerColors.OnAccentYellow else Ink.InkPrimary
                    val targetSubColor = if (isSelected) FoldLedgerColors.OnAccentYellow.copy(alpha = 0.78f) else Ink.InkSecondary
                    val titleColor by animateColorAsState(
                        targetValue = targetTitleColor,
                        animationSpec = FoldLedgerMotion.settle(if (reduced) 0 else FoldLedgerMotion.SelectionMs),
                        label = "runway_mode_title"
                    )
                    val subColor by animateColorAsState(
                        targetValue = targetSubColor,
                        animationSpec = FoldLedgerMotion.settle(if (reduced) 0 else FoldLedgerMotion.SelectionMs),
                        label = "runway_mode_sub"
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .clip(FoldLedgerWorkspaceTokens.InsetShape)
                            .selectable(
                                selected = isSelected,
                                interactionSource = source,
                                indication = null,
                                role = Role.RadioButton,
                                onClick = { onSelect(mode) }
                            )
                            .padding(horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(mode.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = titleColor, maxLines = 1)
                        if (result.status in setOf(RunwayStatus.ESTIMATE, RunwayStatus.HORIZON)) {
                            Text(result.spokenDays(), fontSize = 11.5.sp, color = subColor, maxLines = 1)
                        }
                    }
                }
            }
        }
        Small(data.settings.income?.takeIf { it.day >= data.today.toEpochDay() }?.let {
            "含模拟收入 · ${runwayMoney(it.amount)} · ${dateLabel(LocalDate.ofEpochDay(it.day))}"
        } ?: "按无新增收入估算")
    }
}

@Composable
private fun RunwayLinks(data: RunwaySnapshot, estimate: RunwayEstimate, basis: () -> Unit,
    funds: () -> Unit, fixed: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (estimate.status == RunwayStatus.HORIZON) Small("未来 365 天内未出现资金缺口")
        else if (estimate.status == RunwayStatus.ESTIMATE) {
            if (data.history.preliminary) Small("初步估算 · ${data.history.span} 天日常记录")
            else if (estimate.dueAtGap && estimate.gap != null) Small("接近 ${dateLabel(estimate.gap)} 时，计划付款可能用尽余额")
        }
        FoldLedgerCard {
            DetailLink("计算依据", PreviewIconKey.STATS, FoldLedgerTint.GOLD, basis)
            DividerLine()
            DetailLink("资金与应急储备", PreviewIconKey.WALLET, FoldLedgerTint.BLUE, funds)
            DividerLine()
            DetailLink("固定付款计划", PreviewIconKey.REPEAT_CLOCK, FoldLedgerTint.VIOLET, fixed)
        }
    }
}

@Composable
private fun MissingPlans(data: RunwaySnapshot, onClick: () -> Unit) {
    FoldLedgerCard(onClick = onClick) {
        Text("补全固定付款计划", fontWeight = FontWeight.SemiBold, color = Ink.InkPrimary)
        Small("${data.missing.size} 项待确认 · ${data.missing.take(2).joinToString("、") { it.title }}")
    }
}

@Composable
private fun RunwayBasis(data: RunwaySnapshot, estimate: RunwayEstimate, mode: RunwayMode, fixed: () -> Unit) {
    val totalFunds = data.settings.funds ?: 0L
    val reserved = minOf(totalFunds, data.settings.reserve)
    val avail = if (data.settings.funds == null) 0L else estimate.available
    val history = data.history
    val essentialDaily = history.daily(history.essential)
    val flexibleDaily = history.daily(history.flexible)
    val unclassifiedDaily = history.daily(history.unclassified)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FoldLedgerCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                FoldLedgerHeading("资金分配")
                FoldLedgerStatusPill(data.settings.funds?.let(::runwayMoney) ?: "未录入", FoldLedgerTint.BLUE)
            }
            if (totalFunds > 0L) {
                FoldLedgerVisualBar(
                    segments = listOf(avail.toFloat() to BillioFeatureTokens.TrackFill, reserved.toFloat() to FoldLedgerColors.TintBlueInk),
                    height = 8.dp,
                    animationKey = avail to reserved
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldLedgerMetricTile("可用资金", if (data.settings.funds == null) "—" else runwayMoney(avail), Modifier.weight(1f), dotColor = BillioFeatureTokens.TrackFill)
                FoldLedgerMetricTile("应急储备", runwayMoney(reserved), Modifier.weight(1f), dotColor = FoldLedgerColors.TintBlueInk)
            }
        }

        FoldLedgerCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                FoldLedgerHeading("日常消耗池")
                FoldLedgerStatusPill("${mode.label} · 弹性×${mode.percent}%", FoldLedgerTint.GOLD)
            }
            if (essentialDaily + flexibleDaily + unclassifiedDaily > 0L) {
                FoldLedgerVisualBar(
                    segments = listOf(
                        essentialDaily.toFloat() to FoldLedgerColors.CostEssentialYellow,
                        flexibleDaily.toFloat() to FoldLedgerColors.CostDiscretionaryBlue,
                        unclassifiedDaily.toFloat() to FoldLedgerColors.CostUnclassifiedGray
                    ),
                    height = 8.dp,
                    animationKey = essentialDaily to flexibleDaily
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FoldLedgerMetricTile("必要/天", runwayMoney(essentialDaily), Modifier.weight(1f), dotColor = FoldLedgerColors.CostEssentialYellow)
                FoldLedgerMetricTile("弹性/天", runwayMoney(flexibleDaily), Modifier.weight(1f), dotColor = FoldLedgerColors.CostDiscretionaryBlue)
                FoldLedgerMetricTile("未分类", runwayMoney(unclassifiedDaily), Modifier.weight(1f), dotColor = FoldLedgerColors.CostUnclassifiedGray)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Small("样本 ${history.span} 天 · ${history.count} 笔")
                if (data.excludedLarge > 0) Small("已剔除 ${data.excludedLarge} 笔大额")
            }
            if (!history.sufficient) {
                FoldLedgerStatusPill("需满 14 天 · 7 个记账日 · 10 笔", FoldLedgerTint.AMBER)
            }
        }

        FoldLedgerCard {
            FoldLedgerDetailRow(
                title = "每日推演顺序",
                subtitle = "到期款项 → 日常开销 → 模拟收入（储备独立留存）",
                iconKey = PreviewIconKey.CLOCK,
                tint = FoldLedgerTint.SLATE
            )
            if (estimate.gap != null && estimate.shortfall != null) {
                DividerLine()
                FoldLedgerDetailRow(
                    title = "首个缺口",
                    value = "${dateLabel(estimate.gap)} · ${runwayMoney(estimate.shortfall)}",
                    valueTint = FoldLedgerColors.DangerRed,
                    iconKey = PreviewIconKey.ALERT,
                    tint = FoldLedgerTint.CORAL
                )
            }
            if (data.missing.isNotEmpty()) {
                DividerLine()
                DetailLink("补全固定付款计划", PreviewIconKey.REPEAT_CLOCK, FoldLedgerTint.AMBER, fixed)
            }
        }
    }
}

@Composable
internal fun PaymentTimeline(payments: List<RunwayPayment>, heading: String, limit: Int = Int.MAX_VALUE,
    onMore: (() -> Unit)? = null, card: FeatureCard = FeatureCard.RUNWAY) {
    FoldLedgerCard {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth < 265.dp
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(heading, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink.InkPrimary)
                        Small("预计 ${payments.count { it.kind != PaymentKind.INCOME }} 笔 · ${runwayMoney(payments.totalOutgoing())}")
                    }
                    if (onMore != null) FeatureControl("查看完整付款日程", "next", onMore, soft = true)
                }
                if (payments.isEmpty()) Small("未来 30 天没有已安排的付款。")
                payments.take(limit).forEach { payment ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 43.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("%02d.%02d".format(payment.day.monthValue, payment.day.dayOfMonth), fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold, color = Ink.InkPrimary,
                            style = TextStyle(fontFeatureSettings = "tnum"))
                        Box(Modifier.size(5.dp).background(if (card == FeatureCard.RUNWAY) BillioFeatureTokens.TrackFill else featureTone(card), RoundedCornerShape(BillioFeatureTokens.TimelineDot)))
                        if (!compact) payment.iconKey?.let {
                            CategoryIconView(it, com.foldledger.app.core.designsystem.CategoryIconSlot.LEDGER_LIST, iconSizeOverride = 30.dp)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(payment.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ink.InkPrimary)
                            Small(if (payment.original != payment.day) "逾期 · 原定 ${dateLabel(payment.original)}"
                                else if (payment.kind == PaymentKind.INCOME) "假设当日末到账" else payment.kind.label)
                        }
                        Text((if (payment.kind == PaymentKind.INCOME) "+" else "") + runwayMoney(payment.amount),
                            Modifier.widthIn(max = if (compact) 83.dp else 150.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            color = if (payment.kind == PaymentKind.INCOME) BillioFeatureTokens.Income else Ink.InkPrimary)
                    }
                }
            }
        }
    }
}

@Composable
internal fun HistoricalCostWorkspace(spec: AdaptiveLayoutSpec, clearance: LocalizedCutoutClearance,
    model: com.foldledger.app.ui.statistics.LivingCostViewModel, onBack: () -> Unit) {
    BackHandler(com.foldledger.app.ui.insights.LocalInsightBackEnabled.current, onBack = onBack)
    Column(Modifier.fillMaxSize().padding(horizontal = RedesignSpacing.OuterHorizontal)) {
        Row(Modifier.padding(top = clearance.topDp.dp, start = clearance.startDp.dp, end = clearance.endDp.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FeatureControl("返回", "back", onBack, floating = true)
            FoldLedgerHeading("生活成本透视")
        }
        Spacer(Modifier.height(10.dp))
        com.foldledger.app.ui.statistics.LivingCostWorkspace(spec, model,
            modifier = Modifier.weight(1f), historicalHero = true)
    }
}

internal fun dateLabel(date: LocalDate) = "${date.monthValue}月${date.dayOfMonth}日"

@Composable
internal fun Small(text: String) {
    Text(text, fontSize = 11.sp, lineHeight = 16.sp, color = Ink.InkSecondary)
}

@Composable
private fun DividerLine() {
    Box(Modifier.fillMaxWidth().height(FoldLedgerWorkspaceTokens.BorderHairline).background(BillioFeatureTokens.Track))
}

@Composable
private fun BasisRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Small(label)
        Text(value, Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End, fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold, color = Ink.InkPrimary)
    }
}

@Composable
private fun DetailLink(
    label: String,
    iconKey: PreviewIconKey = PreviewIconKey.INFO,
    tint: FoldLedgerTint = FoldLedgerTint.SLATE,
    onClick: () -> Unit
) {
    FoldLedgerDetailRow(
        title = label,
        iconKey = iconKey,
        tint = tint,
        onClick = onClick
    )
}
