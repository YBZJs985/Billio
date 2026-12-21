package com.foldledger.app.ui.runway

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.cost.*
import com.foldledger.app.core.data.subscriptions.SubscriptionCycle
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens as Ink
import java.time.LocalDate

@Composable
internal fun RunwayFundsDialog(
    data: RunwaySnapshot,
    onDismiss: () -> Unit,
    onSave: ((RunwaySettings) -> RunwaySettings) -> Unit
) {
    val settings = data.settings
    val fonts = LocalPreviewFontSet.current
    var funds by rememberSaveable { mutableStateOf(settings.funds?.let(MoneyFormatter::formatEdit).orEmpty()) }
    var reserve by rememberSaveable { mutableStateOf(MoneyFormatter.formatEdit(settings.reserve)) }
    var incomeOn by rememberSaveable { mutableStateOf(settings.income != null) }
    var expenseOn by rememberSaveable { mutableStateOf(settings.planned != null) }
    var income by rememberSaveable { mutableStateOf(settings.income?.amount?.let(MoneyFormatter::formatEdit).orEmpty()) }
    var expense by rememberSaveable { mutableStateOf(settings.planned?.amount?.let(MoneyFormatter::formatEdit).orEmpty()) }
    var incomeDay by rememberSaveable { mutableStateOf(settings.income?.day) }
    var expenseDay by rememberSaveable { mutableStateOf(settings.planned?.day) }
    var picker by rememberSaveable { mutableStateOf(0) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val day = data.today.toEpochDay()
    val allowed = day until day + RunwayEngine.HORIZON
    val fundsValue = MoneyFormatter.parseYuanToMinorOrNull(funds)
    val reserveValue = MoneyFormatter.parseYuanToMinorOrNull(reserve)
    val availableMinor = if (fundsValue != null && reserveValue != null) {
        (fundsValue - reserveValue).coerceAtLeast(0L)
    } else null

    FoldLedgerModalContainer(onDismiss, size = OverlaySize.FORM) {
        FoldLedgerPanelBody(
            header = { FoldLedgerModalHeader("资金与设置", onClose = onDismiss) },
            actions = {
                FoldLedgerPanelActions {
                    FoldLedgerSecondaryButton("取消", onDismiss, Modifier.weight(1f))
                    FoldLedgerPrimaryButton("保存设置", {
                        val datedIncome = optionalDated(income, incomeDay, allowed)
                        val datedExpense = optionalDated(expense, expenseDay, allowed)
                        error = when {
                            fundsValue == null || reserveValue == null -> "请输入非负金额，最多两位小数。"
                            expenseOn && datedExpense == null -> "请填写大于零的计划支出及未来 365 天内的日期。"
                            incomeOn && datedIncome == null -> "请填写大于零的收入及未来 365 天内的日期。"
                            else -> null
                        }
                        if (error == null && fundsValue != null && reserveValue != null) {
                            onSave { config ->
                                config.copy(
                                    funds = fundsValue,
                                    reserve = reserveValue,
                                    income = datedIncome.takeIf { incomeOn },
                                    planned = datedExpense.takeIf { expenseOn }
                                )
                            }
                            onDismiss()
                        }
                    }, modifier = Modifier.weight(1.4f))
                }
            }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Workspace.ModalSectionGap)
            ) {
                // 实时可用资金预览卡：内凹同心圆角面 + 清晰数字层级
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(Workspace.NestedInnerShape)
                        .background(FoldLedgerColors.WarmSoftSurface)
                        .border(Workspace.DividerThickness, FoldLedgerColors.WarmLine, Workspace.NestedInnerShape)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "可用生活资金",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = FoldLedgerColors.WarmSecondaryInk
                    )
                    Text(
                        text = availableMinor?.let(::runwayMoney) ?: "—",
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                            color = Ink.InkPrimary
                        )
                    )
                }

                // 资金与储备输入组
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth >= 290.dp) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AmountField("现有生活资金", funds, { funds = it; error = null }, Modifier.weight(1f))
                            AmountField("应急储备金", reserve, { reserve = it; error = null }, Modifier.weight(1f))
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            AmountField("现有生活资金", funds, { funds = it; error = null })
                            AmountField("应急储备金", reserve, { reserve = it; error = null })
                        }
                    }
                }

                // 情景模拟折叠组：统一圆角容器 + 标准 Switch + 柔和披露
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(Workspace.NestedInnerShape)
                        .background(FoldLedgerColors.WarmSoftSurface)
                        .border(Workspace.DividerThickness, FoldLedgerColors.WarmLine, Workspace.NestedInnerShape)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    FoldLedgerSelectionRow(
                        label = "计划大额支出",
                        checked = expenseOn,
                        onCheckedChange = { expenseOn = it; error = null },
                        kind = FoldLedgerSelectionKind.Switch,
                        horizontalPadding = 2.dp
                    )
                    FoldLedgerDisclosure(visible = expenseOn) {
                        Column(
                            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AmountField("计划支出金额", expense, { expense = it; error = null })
                            DateField("付款日期", expenseDay) { picker = 1 }
                        }
                    }
                    HorizontalDivider(
                        thickness = Workspace.DividerThickness,
                        color = FoldLedgerColors.WarmLine
                    )
                    FoldLedgerSelectionRow(
                        label = "模拟未来收入",
                        checked = incomeOn,
                        onCheckedChange = { incomeOn = it; error = null },
                        kind = FoldLedgerSelectionKind.Switch,
                        horizontalPadding = 2.dp
                    )
                    FoldLedgerDisclosure(visible = incomeOn) {
                        Column(
                            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AmountField("预计收入金额", income, { income = it; error = null })
                            DateField("到账日期", incomeDay) { picker = 2 }
                        }
                    }
                }

                error?.let {
                    Text(it, color = Ink.DangerRed, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
    if (picker != 0) {
        val purpose = picker
        FoldLedgerDatePicker(
            if (purpose == 1) "付款日期" else "到账日期",
            LocalDate.ofEpochDay((if (purpose == 1) expenseDay else incomeDay) ?: day),
            onPick = {
                if (purpose == 1) expenseDay = it.toEpochDay() else incomeDay = it.toEpochDay()
                picker = 0
                error = null
            },
            onDismiss = { picker = 0 }
        )
    }
}

private fun optionalDated(input: String, day: Long?, range: LongRange): RunwayDatedAmount? =
    MoneyFormatter.parseYuanToMinorOrNull(input)?.takeIf { it > 0 }?.let { amount ->
        day?.takeIf { it in range }?.let { RunwayDatedAmount(amount, it) }
    }

@Composable
internal fun FixedPlanDialog(
    data: RunwaySnapshot,
    group: FixedGroup,
    saved: RunwayFixedPlan?,
    onDismiss: () -> Unit,
    onSave: (RunwayFixedPlan?) -> Unit
) {
    var kind by rememberSaveable { mutableStateOf(if (saved?.stopped == true) 2 else if (saved?.subscriptionId != null) 1 else 0) }
    var title by rememberSaveable { mutableStateOf(saved?.title ?: group.title) }
    var expected by rememberSaveable { mutableStateOf(MoneyFormatter.formatEdit(saved?.payment?.amount ?: group.lastAmount)) }
    var due by rememberSaveable { mutableStateOf(saved?.payment?.day) }
    var cycle by rememberSaveable { mutableStateOf(saved?.cycle ?: SubscriptionCycle.MONTH) }
    var custom by rememberSaveable { mutableStateOf(saved?.customDays?.toString().orEmpty()) }
    var linked by rememberSaveable { mutableStateOf(saved?.subscriptionId) }
    var picker by rememberSaveable { mutableStateOf(0) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    FoldLedgerModalContainer(onDismiss, size = OverlaySize.FORM) {
        FoldLedgerPanelBody(
            header = { FoldLedgerModalHeader("固定付款计划", subtitle = group.title, onClose = onDismiss) },
            actions = {
                FoldLedgerPanelActions {
                    FoldLedgerSecondaryButton("取消", onDismiss, Modifier.weight(1f))
                    FoldLedgerPrimaryButton("保存计划", {
                        val amount = MoneyFormatter.parseYuanToMinorOrNull(expected)
                        val date = due
                        val interval = custom.toIntOrNull()
                        val subscription = linked
                        val name = title.trim().ifBlank { group.title }.take(100)
                        val plan = when {
                            kind == 2 -> RunwayFixedPlan(group.key, name, stopped = true)
                            kind == 1 && subscription != null && data.subscriptions.any { it.id == subscription } ->
                                RunwayFixedPlan(group.key, name, subscriptionId = subscription)
                            kind == 0 && amount != null && amount > 0 && date != null &&
                                (date >= data.today.toEpochDay() || date == saved?.payment?.day) &&
                                (cycle != SubscriptionCycle.CUSTOM || interval in 1..3650) ->
                                RunwayFixedPlan(
                                    group.key, name, RunwayDatedAmount(amount, date), cycle, interval,
                                    anchorDay = if (date == saved?.payment?.day) saved.anchorDay else LocalDate.ofEpochDay(date).dayOfMonth
                                )
                            else -> null
                        }
                        if (plan == null) error = if (kind == 1) "请选择一项已有订阅。" else "请填写金额、日期及有效周期。"
                        else { onSave(plan); onDismiss() }
                    }, modifier = Modifier.weight(1.4f))
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(Workspace.NestedInnerShape)
                        .background(FoldLedgerColors.WarmSoftSurface)
                        .border(Workspace.DividerThickness, FoldLedgerColors.WarmLine, Workspace.NestedInnerShape)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    listOf("设置下次付款", "关联已有订阅", "已停付").forEachIndexed { index, text ->
                        if (index > 0) HorizontalDivider(thickness = Workspace.DividerThickness, color = FoldLedgerColors.WarmLine)
                        FoldLedgerSelectionRow(
                            text,
                            kind == index,
                            { if (it) { kind = index; error = null } },
                            kind = FoldLedgerSelectionKind.Radio,
                            horizontalPadding = 4.dp
                        )
                    }
                }
                when (kind) {
                    0 -> {
                        FoldLedgerInputField(title, { title = it.take(100) }, label = "付款名称")
                        AmountField("预计付款金额", expected, { expected = it; error = null })
                        DateField("下次付款日", due) { picker = 1 }
                        FoldLedgerSelectField("付款周期", cycle.label, { picker = 2 })
                        if (cycle == SubscriptionCycle.CUSTOM) {
                            FoldLedgerInputField(
                                custom,
                                { custom = it.take(4); error = null },
                                label = "每隔多少天",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                            )
                        }
                        val paid = saved?.payment
                        if (paid != null && paid.day <= data.today.toEpochDay()) {
                            FoldLedgerTextAction("本期已处理 · 推进到下期", {
                                val anchor = saved.anchorDay ?: LocalDate.ofEpochDay(paid.day).dayOfMonth
                                var next = saved.cycle.advance(LocalDate.ofEpochDay(paid.day), anchor, saved.customDays)
                                while (next <= data.today) next = saved.cycle.advance(next, anchor, saved.customDays)
                                onSave(saved.copy(payment = paid.copy(day = next.toEpochDay()), anchorDay = anchor))
                                onDismiss()
                            })
                        }
                    }
                    1 -> FoldLedgerSelectField(
                        "使用现有订阅",
                        data.subscriptions.firstOrNull { it.id == linked }?.name.orEmpty(),
                        { picker = 3 }
                    )
                    else -> Small("此支出将从未来付款计划移除，历史账单保留。")
                }
                error?.let { Text(it, color = Ink.DangerRed, fontSize = 12.5.sp, fontWeight = FontWeight.Medium) }
            }
        }
    }
    when (picker) {
        1 -> FoldLedgerDatePicker(
            "下次付款日",
            LocalDate.ofEpochDay(due ?: data.today.toEpochDay()),
            onPick = { due = it.toEpochDay(); picker = 0; error = null },
            onDismiss = { picker = 0 }
        )
        2 -> OptionDialog("付款周期", SubscriptionCycle.entries, cycle, SubscriptionCycle::label, { picker = 0 }) { cycle = it; picker = 0 }
        3 -> OptionDialog("关联已有订阅", data.subscriptions, data.subscriptions.firstOrNull { it.id == linked }, SubscriptionEntity::name, { picker = 0 }) {
            linked = it.id; picker = 0
        }
    }
}

@Composable
private fun <T> OptionDialog(
    title: String,
    options: List<T>,
    active: T?,
    label: (T) -> String,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit
) {
    FoldLedgerModalContainer(onDismiss) {
        FoldLedgerPanelBody(header = { FoldLedgerModalHeader(title, onClose = onDismiss) }, actions = {}) {
            if (options.isEmpty()) Small("暂无可关联订阅。")
            options.forEach { value ->
                FoldLedgerSelectionRow(label(value), value == active, { if (it) onSelect(value) }, kind = FoldLedgerSelectionKind.Radio)
            }
        }
    }
}

@Composable
private fun AmountField(label: String, value: String, change: (String) -> Unit, modifier: Modifier = Modifier) {
    FoldLedgerInputField(
        value = value,
        onValueChange = { change(it.take(30)) },
        modifier = modifier,
        label = label,
        placeholder = "0.00",
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    )
}

@Composable
private fun DateField(label: String, date: Long?, onSelect: () -> Unit) {
    FoldLedgerSelectField(label, date?.let { LocalDate.ofEpochDay(it).toString() }.orEmpty(), onSelect)
}
