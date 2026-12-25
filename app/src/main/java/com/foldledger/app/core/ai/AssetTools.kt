package com.foldledger.app.core.ai

import com.foldledger.app.core.data.assets.*
import com.foldledger.app.core.database.entity.*
import java.time.LocalDate

internal const val POCKET_PAY = "record_pocket_payout"
internal const val NET_WORTH = "query_net_worth_and_accounts"
internal const val INTEREST = "query_best_interest_free_card"
internal const val INTERNAL = "record_transfer_or_repayment"

internal data class AssetTool(val tool: String, val raw: String, val cents: Long? = null, val plan: ClaimPlan? = null) : Intent

private fun namedPockets(accounts: List<AssetAccountEntity>, text: String): List<AssetAccountEntity> {
    val normalized = text.replace("小荷包", "荷包")
    val pockets = accounts.filter { it.pocket != null }
    val exact = pockets.filter { it.name.replace("小荷包", "荷包") in normalized }
    return exact.ifEmpty { matchingAccounts(pockets, text) }
}

internal fun assetIntent(text: String, accounts: List<AssetAccountEntity>): Intent? {
    val input = text.filterNot(Char::isWhitespace)
    if ("免息" in input) return AssetTool(INTEREST, text)
    val known = matchingAccounts(accounts, input)
    val pockets = namedPockets(accounts, input)
    if (pockets.isNotEmpty() || Regex("荷包|攒钱罐|存钱罐").containsMatchIn(input)) {
        if (Regex("进度|攒了多少|够不够|够交|够付|够吗|够了|还差|余额|多少钱|多少了").containsMatchIn(input))
            return AssetTool(NET_WORTH, text)
        if (Regex("交了|缴了|付了|支付了?|还了|核销|扣了|支取").containsMatchIn(input)) {
            val amount = Regex("""\d+(?:\.\d+)?""").findAll(input).singleOrNull()?.value?.let(Amounts::parse)
            if (pockets.size != 1 || amount == null || amount !in 1..99999999999L ||
                Regex("不|未|没|别|能否|可否|吗|多少|准备|打算|昨|明天|上周|下周|失败|取消|如果|计划|提醒|预|假如|[?？万千百亿]|退款|撤销|上月|下月|明年|想要|将要|模拟|可能|是否|应该|美元|港元|查询|打算|等会|怎么|如何|可以|预付").containsMatchIn(input))
                throw Clarify("请明确今天已付款的存钱罐和实际金额。")
            return AssetTool(POCKET_PAY, text, amount)
        }
    }
    val walletBalanceSpend = Regex("(?:支付宝|微信)余额").containsMatchIn(input) &&
        Regex("买了?|花了|花掉了?|付了|支付|消费|扣款|吃了?|喝了?|点了?|打了?|交了?|充了?|收了?|收到|入账").containsMatchIn(input) &&
        !Regex("多少|还剩|查|看|有没有|吗|么|[?？]").containsMatchIn(input)
    if (!walletBalanceSpend && (Regex("净资产|各张卡|各个账户|账户余额|总资产|总负债").containsMatchIn(input) ||
        ((known.isNotEmpty() || Regex("白条|花呗|信用卡").containsMatchIn(input)) &&
            Regex("余额|还欠多少|还剩多少|多少钱|额度|待还|欠多少").containsMatchIn(input))))
        return AssetTool(NET_WORTH, text)
    val action = Regex("还了|还款|还清|归还|偿还|充了|充值|转到|转入|转给|转了|转账|划到|用.+还[0-9]").containsMatchIn(input)
    if (!action || (known.isEmpty() && !Regex("花呗|白条|信用卡|饭卡|公交卡").containsMatchIn(input))) return null
    val amounts = Regex("""\d+(?:\.\d+)?""").findAll(input).toList()
    val cents = amounts.singleOrNull()?.value?.let(Amounts::parse)
    if (cents == null || cents !in 1..99999999999L ||
        Regex("不要|不想|未还|没还|没充|没转|别记|没有|能否|可否|多少|准备|打算|明天|下周|失败|取消|如果|计划|提醒|预算|应该|是否|吗|么|[?？]|[万千百亿kKwW]|美元|港元|昨天|前天|撤销|想用|不还|并未|别转|别还|别充|将要|假如|模拟|能不能|要不要|是不是|能用|帮我查|查询|还没|没用|我想|明年|下月|打算|预计|想要|应该|能不|怎么|如何|不确定|可能|可以|等会|才会|已经还过|别用").containsMatchIn(input))
        return UnrecognizedResult(text, "请明确已完成的转出账户、转入账户和一笔金额。")
    return AssetTool(INTERNAL, text, cents)
}

internal suspend fun AssetAccountRepository.assetResult(intent: AssetTool, today: LocalDate, key: String): ResultCard {
    val data = snapshot()
    val all = data.accounts.map { it.account }
    val pocket = namedPockets(all, intent.raw).singleOrNull()
    val selected = pocket ?: matchingAccounts(all, intent.raw).singleOrNull()
    fun display(amount: Long) = if (data.prefs.hidden) "****" else money(amount)
    when (intent.tool) {
        INTEREST -> {
            val ranked = data.ranking(today)
            val best = if (selected == null) ranked.firstOrNull() else ranked.find { it.first.id == selected.id }
            val (card, period) = best ?: throw Clarify("请先在信用账户中设置账单日和还款日。")
            return ResultCard("${card.name} 今日免息 ${period.days} 天\n${period.statement} 出账 · ${period.due} 还款", "query")
        }
        POCKET_PAY -> {
            val account = pocket ?: throw Clarify("请明确唯一的存钱罐。")
            val rule = requireNotNull(account.pocket)
            val primary = rule.payoutCategoryId ?: throw Clarify("请先设置支取分类。")
            val amount = requireNotNull(intent.cents)
            val date = rule.nextPayout?.let(LocalDate::ofEpochDay)
            if (date != null && date > today && rule.payoutCycle == PayoutCycle.MONTHLY &&
                java.time.YearMonth.from(date) > java.time.YearMonth.from(today) && date > today.plusDays(7))
                throw Clarify("本月没有待核销款项，请在存钱罐详情核对下期日期。")
            try {
                pockets.pay(account.id, rule.nextPayout, amount, primary, rule.payoutSubCategoryId,
                    rule.payoutCountInBudget, request = key)
            } catch (e: IllegalArgumentException) {
                throw Clarify(e.message ?: "请核对存钱罐余额与分类。")
            }
            return ResultCard("专款支出 · ${account.name}  ${display(amount)}", "payout", amount = amount)
        }
        NET_WORTH -> {
            if (pocket != null) {
                val balance = data.accounts.single { it.account.id == pocket.id }.currentBalanceMinor
                val r = requireNotNull(pocket.pocket)
                val gap = (r.payoutAmountMinor ?: r.targetAmountMinor)?.let { it - balance }
                val status = when {
                    data.prefs.hidden || gap == null -> ""
                    gap <= 0 -> "，已足额"
                    else -> "，还差 ${display(gap)}"
                }
                return ResultCard("${pocket.name} 已攒 ${display(balance)}$status", "query")
            }
            val rows = data.accounts.filter { selected == null || it.account.id == selected.id }
            val details = rows.joinToString("\n") {
                it.account.name + if (it.isCreditCard && it.currentBalanceMinor <= 0) " 待还 " + display(it.creditDebtMinor) +
                    (it.availableCreditMinor?.let { v -> " · 可用 " + display(v) } ?: "")
                else " 余额 " + display(it.currentBalanceMinor)
            }
            return ResultCard(("净资产 " + display(data.netWorthMinor) + "\n" + details).trim(), "query")
        }
        else -> {
            val amount = requireNotNull(intent.cents)
            val raw = intent.raw.filterNot(Char::isWhitespace)
            val repay = "还" in raw
            val charge = "充" in raw
            val eligible = all.filter { when {
                repay -> it.accountGroup == AccountGroup.CREDIT
                charge -> it.accountGroup == AccountGroup.PREPAID
                else -> it.accountGroup != AccountGroup.CREDIT
            } }
            val (left, right) = if (repay || charge) raw to raw else {
                val parts = raw.split(Regex("转到|转入|转给|转了|转账到?|划到"), limit = 2)
                parts.first() to parts.getOrNull(1).orEmpty()
            }
            val to = matchingAccounts(eligible, right).singleOrNull() ?: throw Clarify("请明确唯一的转入账户。")
            val from = matchingAccounts(all.filter { it.id != to.id && it.accountGroup != AccountGroup.CREDIT }, left)
                .singleOrNull() ?: throw Clarify("请明确唯一的付款账户。")
            recordTransfer(from.id, to.id, amount, note = "Billio AI", origin = key, today = today)
            val type = if (repay) "内部还款" else "内部转账"
            return ResultCard("$type · 不计入支出\n${from.name} → ${to.name}  ${display(amount)}", "transfer", amount = amount)
        }
    }
}
