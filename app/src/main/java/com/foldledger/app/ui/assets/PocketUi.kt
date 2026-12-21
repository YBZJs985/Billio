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
internal fun PocketEditor(old: AssetAccountEntity?, funds: List<AssetAccountEntity>, repo: AssetAccountRepository,
                         open: Boolean, dismiss: () -> Unit, back: () -> Unit, save: (AssetAccountEntity) -> Unit) {
    val r = old?.pocket ?: PocketRule(payoutCycle = PayoutCycle.MONTHLY, payoutDayOfMonth = 31,
        payoutCategoryId = -1L, autoDepositEnabled = true)
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var cycle by rememberSaveable { mutableStateOf(r.payoutCycle) }
    var source by rememberSaveable { mutableStateOf(r.autoDepositSourceAccountId ?: funds.firstOrNull { it.kindType == AssetAccountKind.BANK_CARD }?.id ?: funds.firstOrNull()?.id) }
    var deposit by rememberSaveable { mutableStateOf(r.autoDepositAmountMinor.edit()) }
    var frequency by rememberSaveable { mutableStateOf(r.autoDepositFrequency) }
    var enabled by rememberSaveable { mutableStateOf(r.autoDepositEnabled) }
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
    val valid = name.isNotBlank() && (deposit.isBlank() && !enabled || deposit.money() != null && funds.any { it.id == source }) &&
        (goal.isBlank() || goal.money() != null) && (amount.isBlank() || amount.money() != null) &&
        (!dated || day.toIntOrNull() in 1..31 && (!annual || month.toIntOrNull() in 1..12)) &&
        (!auto || goal.money() != null || amount.money() != null)
    val keys = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val notifications = LocalAssets.current?.notifications
    FoldLedgerBottomSheet(if (old == null) "新建专款荷包" else "编辑专款荷包",
        onDismiss = dismiss, open = open, size = OverlaySize.FORM, footerContent = {
            BillioStickyFooter {
                FoldLedgerSecondaryButton(if (old == null) "返回" else "取消", if (old == null) back else dismiss)
                FoldLedgerPrimaryButton("保存", {
                    val rule = r.copy(targetAmountMinor = goal.money(), payoutCycle = cycle,
                        autoDepositEnabled = enabled, autoDepositFrequency = frequency,
                        autoDepositSourceAccountId = source.takeIf { deposit.money() != null },
                        autoDepositAmountMinor = deposit.money() ?: 0L, autoPayoutEnabled = auto && dated,
                        payoutDayOfMonth = if (dated) day.toInt() else 1, payoutMonth = if (annual) month.toInt() else 1,
                        payoutAmountMinor = amount.money(), payoutCategoryId = primary, payoutSubCategoryId = sub,
                        payoutCountInBudget = budget)
                    save((old ?: AssetAccountEntity(name = "", kind = "OTHER", colorToken = "gold",
                        accountGroup = AccountGroup.SAVINGS_POCKET)).copy(name = name.trim(), pocket = rule,
                        autoMatchKeywords = words.trim().ifBlank { null }))
                    if (dated) notifications?.invoke()
                }, Modifier.weight(1f), enabled = valid)
            }
        }) {
        val modes = listOf("月付专款", "年付专款", "灵活攒钱")
        Choices(modes, modes[cycle.ordinal]) { label ->
            val next = PayoutCycle.entries[modes.indexOf(label)]
            if (next != cycle || old == null && name.isBlank()) {
                cycle = next
                budget = next != PayoutCycle.YEARLY
                auto = false
                if (old == null) {
                    primary = when (next) { PayoutCycle.MONTHLY -> -1L; PayoutCycle.YEARLY -> -2L; else -> null }
                    sub = null
                    if (name in listOf("", "车贷小荷包", "保险小荷包")) name = when (next) {
                        PayoutCycle.MONTHLY -> "车贷小荷包"
                        PayoutCycle.YEARLY -> "保险小荷包"
                        else -> ""
                    }
                }
            }
        }
        BillioFormFieldRow("名称", name, { name = it.take(24) }, placeholder = "车贷小荷包")
        FoldLedgerSelectionRow("定时转入", enabled, { enabled = it })
        BillioSectionLabel("扣款资金账户")
        if (funds.isEmpty()) Text("请先添加计入净资产的资金账户", color = Colors.WarmSecondaryInk)
        val labels = funds.associate { a -> a.id to (a.name + a.lastFour.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty() +
            if (funds.count { it.name == a.name && it.lastFour == a.lastFour } > 1) " #${a.id}" else "") }
        Choices(labels.values.toList(), labels[source]) { label -> source = labels.entries.first { it.value == label }.key }
        BillioFormFieldRow(if (enabled) "每次划转" else "回执匹配金额", deposit, { deposit = it },
            placeholder = if (enabled) "输入金额" else "选填", keyboardOptions = keys)
        if (enabled) {
            Choices(frequencies.map { it.label }, frequency.label) { label -> frequency = frequencies.first { it.label == label } }
            if (dated) deposit.money()?.let {
                val count = when (frequency) {
                    ScheduleFrequency.DAILY -> if (annual) 365 else 30
                    ScheduleFrequency.WEEKLY -> if (annual) 52 else 4
                    else -> if (annual) 12 else 1
                }
                val estimate = it * count
                FoldLedgerTextAction("约 ${MoneyFormatter.formatDisplay(estimate)}/${if (annual) "年" else "月"} · 设为目标",
                    { goal = estimate.edit() })
            }
        }
        BillioFormFieldRow("周期目标", goal, { goal = it }, placeholder = "选填", keyboardOptions = keys)
        BillioFormFieldRow("匹配词", words, { words = it.take(120) }, placeholder = "多个词用逗号分隔")
        BillioSectionLabel("支取付款")
        if (annual) BillioFormFieldRow("月份", month, { month = it.take(2) }, placeholder = "1–12", keyboardOptions = keys)
        if (dated) {
            BillioFormFieldRow("支取日", day, { day = it.take(2) }, placeholder = "1–31", keyboardOptions = keys)
            Choices(listOf("仅到期提醒", "到期自动记支出"), if (auto) "到期自动记支出" else "仅到期提醒") { auto = it.startsWith("到期") }
        }
        BillioFormFieldRow("支取金额", amount, { amount = it }, placeholder = if (auto) "默认周期目标" else "默认荷包余额", keyboardOptions = keys)
        CategoryChoice(repo, primary, sub, true) { p, s -> primary = p; sub = s }
        FoldLedgerSelectionRow("计入当月日常预算", budget, { budget = it })
        if (enabled || auto) Text("仅在账本中记录，不发起银行扣款。", color = Colors.WarmSecondaryInk, fontSize = 12.sp)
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
            AccountLogo(row.account, 30.dp)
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
            "${rule.autoDepositFrequency.label}转入 ${data.show(rule.autoDepositAmountMinor)}" else "手动攒钱"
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
    FoldLedgerPrimaryButton("支取付款（记支出）", { pay = true }, Modifier.fillMaxWidth())
    FoldLedgerSecondaryButton("手动转入", transfer, Modifier.fillMaxWidth())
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
            BillioStickyFooter {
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
