package com.foldledger.app.ui.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.progressSemantics
import androidx.compose.ui.text.style.TextOverflow
import com.foldledger.app.core.data.BudgetPeriod
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.data.MonthlyBudget
import com.foldledger.app.core.designsystem.FoldLedgerColors as Ink
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as W
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.ledger.iconContainer
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

// Keep the latest budget above the tab switch, so the first frame already has its real height.
internal val LocalBudgetPeriod = compositionLocalOf<BudgetPeriod?> { null }

@Composable
internal fun observeBudgetPeriod(today: LocalDate, zone: ZoneId): BudgetPeriod? {
    val app = iconContainer() ?: return null
    val settings by app.preferencesRepository.budget.collectAsStateWithLifecycle(null)
    val budget = settings ?: return null
    return key(today, zone, budget) {
        remember { budget.observe(app.database, today, zone) }.collectAsStateWithLifecycle(null).value
    }
}

@Composable
internal fun BudgetDialog(today: LocalDate, close: () -> Unit) {
    val app = iconContainer() ?: return
    val settings by app.preferencesRepository.budget.collectAsStateWithLifecycle(null)
    settings?.let { BudgetEditor(it, today, app.preferencesRepository::saveBudget, close) }
}

@Composable
internal fun MonthStartDayDialog(today: LocalDate = LocalDate.now(), close: () -> Unit) {
    val app = iconContainer() ?: return
    val settings by app.preferencesRepository.budget.collectAsStateWithLifecycle(null)
    settings?.let {
        MonthStartDayEditor(it.firstDay, today, app.preferencesRepository::saveMonthStartDay, close)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MonthStartDayEditor(
    initialDay: Int,
    today: LocalDate,
    save: suspend (Int) -> Unit,
    close: () -> Unit
) {
    var day by rememberSaveable { mutableStateOf(initialDay.coerceIn(1, 31).toString()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val first = day.toIntOrNull()?.takeIf { it in 1..31 }
    val scope = rememberCoroutineScope()
    fun commit(value: Int) {
        if (busy) return
        busy = true
        scope.launch {
            try { save(value); close() }
            catch (_: IOException) { error = true }
            finally { busy = false }
        }
    }
    FoldLedgerModalContainer({ if (!busy) close() }, size = OverlaySize.SELECTION) {
        FoldLedgerModalHeader("每月起始日", onClose = { if (!busy) close() })
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FoldLedgerInputField(
                day,
                { day = it.filter(Char::isDigit).take(2) },
                label = "每月起始日（1 – 31）",
                placeholder = "1 – 31",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = first == null,
                supportingText = if (first == null) "请输入 1 至 31"
                else "本期 " + MonthlyBudget(0, first).period(today).label + if (first > 28) "，短月取月末" else ""
            )
            MonthStartDayPresetChips(first = first, onSelect = { day = it.toString() })
            if (error) Text("保存失败，请重试", color = Ink.WarmDangerInk)
        }
        FoldLedgerPanelActions {
            FoldLedgerSecondaryButton("取消", { if (!busy) close() }, enabled = !busy)
            FoldLedgerPrimaryButton(
                "保存",
                { if (first != null) commit(first) },
                Modifier.weight(1f),
                enabled = first != null && !busy
            )
        }
    }
}

@Composable
private fun BudgetProgress(period: BudgetPeriod, modifier: Modifier = Modifier) {
    val fraction = chartFraction(period.spent, period.budget.amount).coerceIn(0f, 1f)
    val excess = period.balance < 0
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f).height(8.dp).progressSemantics(fraction).clip(W.PillShape)
            .background(Ink.InkPrimary.copy(alpha = if (Ink.isDark) .30f else .22f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).clip(W.PillShape)
                .background(if (excess) Ink.WarmDangerInk else Ink.AccentYellow))
        }
        Text(period.usageLabel, color = if (excess) Ink.WarmDangerInk else Ink.InkPrimary,
            fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
internal fun HomeBudgetCard(today: LocalDate, zone: ZoneId) {
    val period = LocalBudgetPeriod.current?.takeIf { it.today == today } ?: observeBudgetPeriod(today, zone)
    val active = period?.takeIf { it.budget.amount > 0 }
    Column(Modifier.fillMaxWidth().testTag("home_budget"), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BillioFeatureIcon(BillioFeatureGlyph.BUDGET, size = 18.dp)
            Text("每月预算", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Ink.InkPrimary)
            if (active != null) {
                val excess = active.balance < 0
                Text((if (excess) "已超支 " else "剩余 ") + MoneyFormatter.formatDisplay(kotlin.math.abs(active.balance)),
                    color = if (excess) Ink.WarmDangerInk else Ink.InkSecondary, fontSize = 11.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (active != null) {
                val daily = "每日 " + MoneyFormatter.formatDisplay(active.daily)
                Text(daily, Modifier.widthIn(max = 138.dp), fontSize = if (daily.length > 11) 13.sp else 16.sp,
                    fontWeight = FontWeight.SemiBold, color = Ink.InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BudgetProgress(active, Modifier.weight(1f))
            } else if (period != null) {
                Text("设置预算", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink.InkPrimary)
            }
        }
    }
}

@Composable
internal fun MonthlyBudgetCard(today: LocalDate, zone: ZoneId) {
    val period = LocalBudgetPeriod.current?.takeIf { it.today == today } ?: observeBudgetPeriod(today, zone)
    val budget = period?.budget
    var editing by rememberSaveable { mutableStateOf(false) }
    FoldLedgerCard(Modifier.testTag("monthly_budget"), onClick = { editing = true }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BillioFeatureIcon(BillioFeatureGlyph.BUDGET, size = 20.dp)
            Spacer(Modifier.width(7.dp))
            Text("每月支出预算", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Ink.InkPrimary)
            Text(when (budget?.amount) { null -> ""; 0L -> "设置预算"; else -> "调整" }, color = Ink.InkPrimary, fontSize = 14.sp)
        }
        if (budget != null && budget.amount > 0) {
            val excess = period.balance < 0
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Metric(if (excess) "已超支" else "剩余预算", kotlin.math.abs(period.balance), excess)
                Metric("每日可用 · 含今天 " + period.daysLeft + " 天", period.daily, false)
            }
            BudgetProgress(period, Modifier.fillMaxWidth())
            Text(period.label + "   ·   已用 " + MoneyFormatter.formatDisplay(period.spent) +
                " / " + MoneyFormatter.formatDisplay(budget.amount), color = Ink.InkSecondary, fontSize = 12.sp)
        }
    }
    if (editing) BudgetDialog(today) { editing = false }
}

@Composable
private fun RowScope.Metric(label: String, minor: Long, warning: Boolean) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, fontSize = 12.sp, color = Ink.InkSecondary)
        val value = MoneyFormatter.formatDisplay(minor)
        Text(value, color = if (warning) Ink.WarmDangerInk else Ink.InkPrimary,
            fontSize = if (value.length > 10) 16.sp else 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun BudgetEditor(initial: MonthlyBudget, today: LocalDate, save: suspend (MonthlyBudget) -> Unit, close: () -> Unit) {
    var input by rememberSaveable { mutableStateOf(if (initial.amount == 0L) "" else MoneyFormatter.formatEdit(initial.amount)) }
    var day by rememberSaveable { mutableStateOf(initial.firstDay.toString()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val amount = MoneyFormatter.parseYuanToMinorOrNull(input)?.takeIf { it > 0 }
    val first = day.toIntOrNull()?.takeIf { it in 1..31 }
    val scope = rememberCoroutineScope()
    fun commit(value: MonthlyBudget) {
        if (busy) return
        busy = true
        scope.launch {
            try { save(value); close() }
            catch (_: IOException) { error = true }
            finally { busy = false }
        }
    }
    FoldLedgerModalContainer({ if (!busy) close() }, size = OverlaySize.SELECTION) {
        FoldLedgerModalHeader("每月支出预算", onClose = { if (!busy) close() })
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FoldLedgerInputField(input, { input = it.take(21) }, label = "预算金额（元）",
                placeholder = "输入金额", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = input.isNotEmpty() && amount == null,
                supportingText = if (input.isNotEmpty() && amount == null) "请输入正数，最多两位小数" else null)
            FoldLedgerInputField(day, { day = it.filter(Char::isDigit).take(2) }, label = "每月起始日",
                placeholder = "1 – 31", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = first == null, supportingText = if (first == null) "请输入 1 至 31"
                else "本期 " + MonthlyBudget(0, first).period(today).label + if (first > 28) "，短月取月末" else "")
            MonthStartDayPresetChips(first = first, onSelect = { day = it.toString() })
            if (error) Text("保存失败，请重试", color = Ink.WarmDangerInk)
        }
        FoldLedgerPanelActions {
            if (initial.amount > 0) FoldLedgerSecondaryButton("停用预算", { commit(MonthlyBudget(0, first ?: initial.firstDay)) }, enabled = !busy)
            FoldLedgerPrimaryButton("保存", {
                if (amount != null && first != null) commit(MonthlyBudget(amount, first))
            }, Modifier.weight(1f), enabled = amount != null && first != null && !busy)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthStartDayPresetChips(first: Int?, onSelect: (Int) -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(1, 5, 10, 15, 20, 25).forEach { preset ->
            val selected = first == preset
            val src = remember(preset) { androidx.compose.foundation.interaction.MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .heightIn(min = 36.dp)
                    .foldTactilePress(src)
                    .foldChoiceSurface(selected = selected, shape = W.PillShape)
                    .clip(W.PillShape)
                    .foldInteractionLayer(src, outline = W.PillShape)
                    .clickable(
                        interactionSource = src,
                        indication = null,
                        role = androidx.compose.ui.semantics.Role.RadioButton,
                        onClick = { onSelect(preset) }
                    )
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${preset}日",
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = Ink.InkPrimary
                )
            }
        }
    }
}
