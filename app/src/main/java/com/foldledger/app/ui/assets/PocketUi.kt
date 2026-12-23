package com.foldledger.app.ui.assets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.data.assets.*
import com.foldledger.app.core.database.entity.*
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch

private fun Long?.edit() = this?.takeIf { it > 0 }?.let(MoneyFormatter::formatEdit).orEmpty()
private fun String.money() = MoneyFormatter.parseYuanToMinorOrNull(this)?.takeIf { it in 1..99999999999L }
private val frequencies = listOf(ScheduleFrequency.DAILY, ScheduleFrequency.WEEKLY, ScheduleFrequency.MONTHLY)

@Composable
private fun CategoryChoice(repo: AssetAccountRepository, primary: Long?, child: Long?, template: Boolean,
                           change: (Long, Long?) -> Unit) {
    val all by repo.pocketCategories.collectAsStateWithLifecycle(emptyList())
    val categories = all.filter { it.type == TransactionType.EXPENSE }
    var open by rememberSaveable { mutableStateOf(false) }
    val category = when (primary) {
        -1L -> "汽车 · 车贷"
        -2L -> "汽车 · 保费"
        else -> listOfNotNull(primary, child).mapNotNull { id -> categories.find { it.id == id }?.name }
            .joinToString(" · ").ifEmpty { "选择分类" }
    }
    BillioFormSelectRow("支出分类", category, { open = !open })
    if (open) {
        if (template) Choices(listOf("汽车 · 车贷", "汽车 · 保费"), category) {
            change(if (it.endsWith("车贷")) -1L else -2L, null)
            open = false
        }
        val parents = categories.filter { it.parentId == null }
        Choices(parents.map { it.name }, parents.find { it.id == primary }?.name) { label ->
            change(parents.first { it.name == label }.id, null)
        }
        if (primary != null && primary > 0) {
            val subs = categories.filter { it.parentId == primary }
            Choices(listOf("仅一级") + subs.map { it.name }, subs.find { it.id == child }?.name ?: "仅一级") { label ->
                change(primary, subs.find { it.name == label }?.id)
                open = false
            }
        }
    }
}

@Composable
internal fun PocketEditor(editing: AssetAccountOverview?, funds: List<AssetAccountEntity>, repo: AssetAccountRepository,
                         open: Boolean, dismiss: () -> Unit, back: () -> Unit, save: (AssetAccountEntity, JarBalanceEdit?) -> Unit) {
    val old = editing?.account
    val expected by rememberSaveable(old?.id) { mutableStateOf(editing?.currentBalanceMinor) }
    val r = old?.pocket ?: PocketRule(standalone = true, payoutDayOfMonth = 31, matchReceipts = false)
    var independent by rememberSaveable { mutableStateOf(r.standalone) }
    var match by rememberSaveable { mutableStateOf(r.matchReceipts && (r.autoDepositAmountMinor > 0 || r.autoDepositEnabled)) }
    var memo by rememberSaveable { mutableStateOf(r.depositNote) }
    var days by rememberSaveable { mutableStateOf(r.everyDays.toString()) }
    var custom by rememberSaveable { mutableStateOf(r.everyDays > 1) }
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var cycle by rememberSaveable { mutableStateOf(r.payoutCycle) }
    var source by rememberSaveable { mutableStateOf(r.autoDepositSourceAccountId ?: funds.firstOrNull { it.kindType == AssetAccountKind.BANK_CARD }?.id ?: funds.firstOrNull()?.id) }
    var deposit by rememberSaveable { mutableStateOf(r.autoDepositAmountMinor.edit()) }
    var frequency by rememberSaveable { mutableStateOf(r.autoDepositFrequency) }
    var enabled by rememberSaveable { mutableStateOf(r.autoDepositEnabled) }
    var opening by rememberSaveable(old?.id) { mutableStateOf(expected?.let(MoneyFormatter::formatEdit).orEmpty()) }
    var countInWorth by rememberSaveable(old?.id) { mutableStateOf(old?.includeInNetWorth == true && r.standalone) }
    var included by rememberSaveable { mutableStateOf(true) }
    val balance = if (opening.isBlank() && old == null) 0L else MoneyFormatter.parseYuanToMinorOrNull(opening)?.takeIf { it in 0..99999999999L }
    val hasOpening = balance != null && if (old == null) balance > 0L else balance != expected
    var goal by rememberSaveable { mutableStateOf(r.targetAmountMinor.edit()) }
    var auto by rememberSaveable { mutableStateOf(r.autoPayoutEnabled) }
    var day by rememberSaveable { mutableStateOf(r.payoutDayOfMonth.toString()) }
    var month by rememberSaveable { mutableStateOf(r.payoutMonth.toString()) }
    var amount by rememberSaveable { mutableStateOf(r.payoutAmountMinor.edit()) }
    var primary by rememberSaveable { mutableStateOf(r.payoutCategoryId) }
    var sub by rememberSaveable { mutableStateOf(r.payoutSubCategoryId) }
    var budget by rememberSaveable { mutableStateOf(r.payoutCountInBudget) }
    var words by rememberSaveable { mutableStateOf(old?.autoMatchKeywords.orEmpty()) }
    val annual = cycle == PayoutCycle.YEARLY
    val dated = cycle != PayoutCycle.FLEXIBLE
    val valid = balance != null && name.isNotBlank() && (independent || funds.any { it.id == source }) &&
        (!(enabled || match) || deposit.money() != null) &&
        (!custom || !enabled || days.toIntOrNull() in 1..365) &&
        (goal.isBlank() || goal.money() != null) && (!dated || amount.isBlank() || amount.money() != null) &&
        (!dated || day.toIntOrNull() in 1..31 && (!annual || month.toIntOrNull() in 1..12)) &&
        (!dated || !auto || goal.money() != null || amount.money() != null)
    val keys = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val assets = LocalAssets.current
    FoldLedgerBottomSheet(if (old == null) "新建存钱罐" else "编辑存钱罐",
        onDismiss = dismiss, open = open, size = OverlaySize.FORM, footerContent = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                FoldLedgerSecondaryButton(if (old == null) "返回" else "取消", if (old == null) back else dismiss)
                FoldLedgerPrimaryButton("保存", {
                    val rule = r.copy(
                        openingDepositDay = if (hasOpening && included && (enabled || match))
                            LocalDate.now().toEpochDay() else r.openingDepositDay,
                        targetAmountMinor = goal.money(), payoutCycle = cycle,
                        autoDepositEnabled = enabled, autoDepositFrequency = frequency,
                        autoDepositSourceAccountId = source.takeUnless { independent },
                        standalone = independent, matchReceipts = match, depositNote = memo.trim(),
                        everyDays = if (custom && enabled) requireNotNull(days.toIntOrNull()) else 1,
                        autoDepositAmountMinor = deposit.money() ?: 0L, autoPayoutEnabled = auto && dated,
                        payoutDayOfMonth = if (dated) day.toInt() else 1, payoutMonth = if (annual) month.toInt() else 1,
                        payoutAmountMinor = amount.money().takeIf { dated }, payoutCategoryId = primary, payoutSubCategoryId = sub,
                        payoutCountInBudget = budget)
                    save((old ?: AssetAccountEntity(name = "", kind = "OTHER", colorToken = "gold",
                        accountGroup = AccountGroup.SAVINGS_POCKET)).copy(name = name.trim(), pocket = rule,
                        initialBalanceMinor = old?.initialBalanceMinor ?: requireNotNull(balance), includeInNetWorth = !independent || countInWorth,
                        autoMatchKeywords = words.trim().ifBlank { null }),
                        expected?.let { JarBalanceEdit(it, requireNotNull(balance)) })
                }, Modifier.weight(1f), enabled = valid)
            }
        }) {
        val modes = listOf("按月攒", "按年攒", "灵活攒")
        if (old == null) {
            BillioSectionLabel("快速设置")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("月车贷", "年车险").forEachIndexed { index, preset ->
                    FoldLedgerSecondaryButton(preset, {
                        name = preset
                        cycle = if (index == 0) PayoutCycle.MONTHLY else PayoutCycle.YEARLY
                        primary = if (index == 0) -1L else -2L
                        sub = null
                        budget = index == 0
                        auto = false
                        enabled = true
                        custom = false
                        frequency = ScheduleFrequency.DAILY
                        day = "31"
                        month = "12"
                    }, Modifier.weight(1f))
                }
            }
        }
        BillioFormFieldRow("罐名", name, { name = it.take(24) }, placeholder = "给存钱罐起个名字")
        Choices(modes, modes[cycle.ordinal]) { label ->
            val next = PayoutCycle.entries[modes.indexOf(label)]
            if (next != cycle || old == null && name.isBlank()) {
                cycle = next
                budget = next != PayoutCycle.YEARLY
                auto = false
                if (old == null) {
                    primary = when (next) { PayoutCycle.MONTHLY -> -1L; PayoutCycle.YEARLY -> -2L; else -> null }
                    sub = null
                    if (name in listOf("", "月车贷", "年车险")) name = when (next) {
                        PayoutCycle.MONTHLY -> "月车贷"
                        PayoutCycle.YEARLY -> "年车险"
                        else -> ""
                    }
                }
            }
        }
        BillioFormFieldRow(if (annual) "每年目标" else if (dated) "每月目标" else "目标金额", goal,
            { goal = it }, placeholder = "选填", keyboardOptions = keys)
        BillioFormFieldRow("已有存款", opening, { opening = it }, placeholder = "0.00", keyboardOptions = keys)
        if (balance == null) Text("请输入有效金额，最多两位小数", color = Colors.WarmSecondaryInk, fontSize = 12.sp)
        else if (old != null) Text("填写当前余额，已包含之前的存取记录。", color = Colors.WarmSecondaryInk, fontSize = 12.sp)
        else if (hasOpening) Text("计入存钱罐余额，不记收入，不从账户扣钱。", color = Colors.WarmSecondaryInk, fontSize = 12.sp)
        BillioFormFieldRow("存款备注", memo, { memo = it.take(100) }, placeholder = "显示在首页账单")
        BillioSectionLabel("存钱方式")
        Choices(listOf("独立记存款", "关联资金账户"), if (independent) "独立记存款" else "关联资金账户") {
            independent = it == "独立记存款"
        }
        if (independent) {
            FoldLedgerSelectionRow("计入净资产", countInWorth, { countInWorth = it })
        } else {
            Text("转入时扣减对应账户余额，存钱罐计入净资产。", color = Colors.WarmSecondaryInk, fontSize = 12.sp)
            if (funds.isEmpty()) Text("暂无可关联的资金账户", color = Colors.WarmSecondaryInk)
            val labels = funds.associate { a -> a.id to (a.name + a.lastFour.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty() +
                if (funds.count { it.name == a.name && it.lastFour == a.lastFour } > 1) " #${a.id}" else "") }
            Choices(labels.values.toList(), labels[source]) { label -> source = labels.entries.first { it.value == label }.key }
        }
        FoldLedgerSelectionRow("按计划存入", enabled, { enabled = it })
        FoldLedgerSelectionRow("识别小荷包扣款通知", match, { match = it })
        if (enabled || match) BillioFormFieldRow(if (enabled) "每次存入" else "通知匹配金额", deposit, { deposit = it },
            placeholder = "输入金额", keyboardOptions = keys)
        if (hasOpening && (enabled || match)) {
            FoldLedgerSelectionRow("已有存款包含今天这笔", included, { included = it })
            if (included) Text("今天不再自动记存款。", color = Colors.WarmSecondaryInk, fontSize = 12.sp)
        }
        if (match) {
            BillioFormFieldRow("通知关键词", words, { words = it.take(120) }, placeholder = "选填，用逗号分隔")
            Text("需开启自动记账和通知读取。相同罐、同日同额的计划和通知只记一次。", color = Colors.WarmSecondaryInk, fontSize = 12.sp)
        }
        if (enabled) {
            Choices(frequencies.map { it.label } + "每隔几天", if (custom) "每隔几天" else frequency.label) { label ->
                custom = label == "每隔几天"
                frequency = if (custom) ScheduleFrequency.DAILY else frequencies.first { it.label == label }
            }
            if (custom) BillioFormFieldRow("间隔天数", days, { days = it.filter(Char::isDigit).take(3) },
                placeholder = "1–365", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Text(if (old != null && r.autoDepositEnabled) "仅记录存款，不会发起实际扣款。" else if (hasOpening && included) "从下个周期开始记存款，不会发起实际扣款。" else "从今天开始记存款，不会发起实际扣款。", color = Colors.WarmSecondaryInk, fontSize = 12.sp)
            if (dated) deposit.money()?.let {
                val count = when (frequency) {
                    ScheduleFrequency.DAILY -> if (annual) 365 else 30
                    ScheduleFrequency.WEEKLY -> if (annual) 52 else 4
                    else -> if (annual) 12 else 1
                }
                val estimate = it * ((count - 1) / (if (custom) days.toIntOrNull()?.coerceAtLeast(1) ?: 1 else 1) + 1)
                FoldLedgerTextAction("约 ${MoneyFormatter.formatDisplay(estimate)}/${if (annual) "年" else "月"} · 设为目标",
                    { goal = estimate.edit() })
            }
        }
        if (dated) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            BillioSectionLabel("到期安排")
            if (assets != null && !assets.scheduledNotifications) {
                FoldLedgerTextAction("到期提醒未开启  ›", assets.notifications)
            }
        }
        if (annual) BillioFormFieldRow("月份", month, { month = it.take(2) }, placeholder = "1–12", keyboardOptions = keys)
        if (dated) {
            BillioFormFieldRow("支取日", day, { day = it.take(2) }, placeholder = "1–31", keyboardOptions = keys)
            Choices(listOf("仅到期提醒", "到期自动记支出"), if (auto) "到期自动记支出" else "仅到期提醒") { auto = it.startsWith("到期") }
        }
        if (dated) BillioFormFieldRow("支取金额", amount, { amount = it }, placeholder = if (auto) "默认周期目标" else "默认存钱罐余额", keyboardOptions = keys)
        if (dated) CategoryChoice(repo, primary, sub, true) { p, s -> primary = p; sub = s }
        if (dated) FoldLedgerSelectionRow("计入当月日常预算", budget, { budget = it })
        if (!enabled && auto) Text("仅在账本中记录，不发起银行扣款。", color = Colors.WarmSecondaryInk, fontSize = 12.sp)
    }
}

private fun AssetAccountOverview.dueDays(today: LocalDate) = account.pocket?.nextPayout?.let {
    ChronoUnit.DAYS.between(today, LocalDate.ofEpochDay(it))
}

internal fun AssetPortfolioSnapshot.pocketAttention(today: LocalDate) = accounts.filter {
    val rule = it.account.pocket ?: return@filter false
    (it.dueDays(today) ?: Long.MAX_VALUE) <= 10 ||
        rule.targetAmountMinor?.let { target -> it.currentBalanceMinor >= target } == true
}.sortedBy { it.dueDays(today) ?: Long.MAX_VALUE }

internal fun AssetAccountOverview.pocketHint(data: AssetPortfolioSnapshot, today: LocalDate): String {
    val days = dueDays(today)
    val status = when {
        days == null || days > 10 -> "已达标"
        days < 0 -> "逾期待核销"
        days == 0L -> "今天到期"
        else -> "${days}天后到期"
    }
    return "${account.name} · $status · 已攒 ${data.show(currentBalanceMinor)}"
}

@Composable
internal fun PocketRow(row: AssetAccountOverview, data: AssetPortfolioSnapshot, repo: AssetAccountRepository,
                      today: LocalDate, click: () -> Unit) = key(row.account.id) {
    val rule = requireNotNull(row.account.pocket)
    Column(Modifier.fillMaxWidth().clickable(onClick = click).padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            JarLogo(row.account, 36.dp)
            Text(row.account.name, Modifier.weight(1f).padding(horizontal = 8.dp), color = Colors.WarmInk,
                fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(data.show(row.currentBalanceMinor), color = Colors.WarmInk, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        val target = rule.targetAmountMinor
        val fraction = if (target == null || data.prefs.hidden) 0f else
            (row.currentBalanceMinor.toFloat() / target).coerceIn(0f, 1f)
        if (target != null && !data.prefs.hidden) FoldLedgerVisualBar(
            listOf(fraction to Colors.AccentYellow, (1f - fraction) to Colors.SoftRecessedBg), height = 5.dp)
        val label = if (rule.autoDepositEnabled)
            "${rule.frequencyLabel()}存 ${data.show(rule.autoDepositAmountMinor)}" else if (rule.matchReceipts && rule.autoDepositAmountMinor > 0) "通知存入" else "手动攒钱"
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("$label · ${rule.payoutCycle.label}", Modifier.weight(1f), color = Colors.WarmSecondaryInk, fontSize = 12.sp)
            if (target != null && !data.prefs.hidden) Text(if (row.currentBalanceMinor >= target) "已达标"
                else "${data.show(row.currentBalanceMinor)} / ${data.show(target)} · ${(fraction * 100).toInt()}%",
                color = Colors.WarmSecondaryInk, fontSize = 12.sp)
        }
    }
    if ((row.dueDays(today) ?: Long.MAX_VALUE) <= 10) PocketDue(row, data, repo, today, true)
}

@Composable
internal fun PocketDue(row: AssetAccountOverview, data: AssetPortfolioSnapshot, repo: AssetAccountRepository,
                       today: LocalDate, compact: Boolean = false) {
    var pay by rememberSaveable(row.account.id) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (compact) "支取日 · ${LocalDate.ofEpochDay(requireNotNull(row.account.pocket?.nextPayout))}"
            else row.pocketHint(data, today), Modifier.weight(1f), color = Colors.WarmSecondaryInk, fontSize = 13.sp)
        FoldLedgerTextAction("支付并核销", { pay = true })
    }
    PayDialog(row, data, repo, pay) { pay = false }
}

@Composable
internal fun PocketActions(row: AssetAccountOverview, data: AssetPortfolioSnapshot, repo: AssetAccountRepository,
                           transfer: () -> Unit) {
    val r = requireNotNull(row.account.pocket)
    var pay by rememberSaveable(row.account.id) { mutableStateOf(false) }
    if (!data.prefs.hidden) r.targetAmountMinor?.let { target ->
        val missing = (target - row.currentBalanceMinor).coerceAtLeast(0L)
        val count = if (r.autoDepositAmountMinor > 0 && missing > 0) (missing - 1) / r.autoDepositAmountMinor else null
        val eta = if (r.nextDeposit != null && count != null && count < 100000L)
            r.depositAfter(LocalDate.ofEpochDay(r.nextDeposit), count) else null
        Text(if (missing == 0L) "已达标" else "还差 ${data.show(missing)}" + (eta?.let { " · 预计 $it 达标" } ?: ""),
            color = Colors.TintGoldInk, fontSize = 14.sp)
    }
    r.nextPayout?.let {
        Text("${LocalDate.ofEpochDay(it)} · " + if (r.autoPayoutEnabled) "自动记支出" else "到期提醒",
            color = Colors.WarmSecondaryInk, fontSize = 13.sp)
    }
    if (r.standalone) StandaloneActions(row, repo) else FoldLedgerPrimaryButton("手动转入", transfer, Modifier.fillMaxWidth())
    FoldLedgerSecondaryButton("付款并记支出", { pay = true }, Modifier.fillMaxWidth())
    PayDialog(row, data, repo, pay) { pay = false }
}

@Composable
private fun PayDialog(row: AssetAccountOverview, data: AssetPortfolioSnapshot, repo: AssetAccountRepository,
                      visible: Boolean, dismiss: () -> Unit) {
    FoldLedgerRetainedOverlay(row.takeIf { visible }) { item, open ->
        val r = requireNotNull(item.account.pocket)
        val expected by rememberSaveable { mutableStateOf(r.nextPayout) }
        var amount by rememberSaveable { mutableStateOf((r.payoutAmountMinor ?: item.currentBalanceMinor).edit()) }
        var primary by rememberSaveable { mutableStateOf(r.payoutCategoryId) }
        var sub by rememberSaveable { mutableStateOf(r.payoutSubCategoryId) }
        var budget by rememberSaveable { mutableStateOf(r.payoutCountInBudget) }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        val scope = rememberCoroutineScope()
        val value = amount.money()
        val short = value != null && value > item.currentBalanceMinor
        FoldLedgerBottomSheet("支付并核销", onDismiss = dismiss, open = open, size = OverlaySize.FORM, footerContent = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                FoldLedgerSecondaryButton("取消", dismiss)
                FoldLedgerPrimaryButton("确认记支出", {
                    if (!busy) {
                        busy = true
                        scope.launch {
                            try {
                                repo.pockets.pay(item.account.id, expected, requireNotNull(value), requireNotNull(primary), sub, budget)
                                dismiss()
                            } catch (e: IllegalArgumentException) {
                                error = e.message
                                busy = false
                            }
                        }
                    }
                }, Modifier.weight(1f), enabled = !busy && !short && primary != null && value != null)
            }
        }) {
            Text("${item.account.name} · 余额 ${data.show(item.currentBalanceMinor)}", color = Colors.WarmInk)
            expected?.let { Text("核销 ${LocalDate.ofEpochDay(it)} 到期款项", color = Colors.WarmSecondaryInk, fontSize = 13.sp) }
            BillioFormFieldRow("实际金额", amount, { amount = it }, placeholder = "0.00",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            CategoryChoice(repo, primary, sub, false) { p, s -> primary = p; sub = s }
            FoldLedgerSelectionRow("计入当月日常预算", budget, { budget = it })
            Text(if (short) "余额不足，请先转入差额" else error ?: "只记录已发生的支出，不向银行发起付款。",
                color = if (short || error != null) Colors.WarmDangerInk else Colors.WarmSecondaryInk, fontSize = 13.sp)
        }
    }
}
