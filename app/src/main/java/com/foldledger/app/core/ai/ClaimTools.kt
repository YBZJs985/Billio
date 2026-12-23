package com.foldledger.app.core.ai

import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.data.assets.AssetAccountRepository
import com.foldledger.app.core.data.assets.matchingAccounts
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.core.reimbursement.*
import java.time.LocalDate

internal const val CLAIM_QUERY = "query_reimbursements"
internal const val CLAIM_MARK = "mark_or_create_reimbursement"
internal const val CLAIM_SETTLE = "settle_reimbursements"
internal val claimTools = setOf(CLAIM_QUERY, CLAIM_MARK, CLAIM_SETTLE)

internal fun claimIntent(raw: String): AssetTool? {
    if ("报销" !in raw && !Regex("已提交.*(打款|到账|哪些)").containsMatchIn(raw)) return null
    val query = Regex("能否|怎么|可不可以|是不是|要不要|如何|多少|哪些|[?？]|吗|是否|有没有|查询|看看|几笔|统计|明细|清单|没打款|未到账|到没到")
    val unsafe = Regex("别转|暂不|不要|不能|不需要|不必|不算|不想|别记|不记|不要|取消|撤销|不报销|不转|没到|未到|没收|未收|没打|还没|没有|假如|如果|计划|打算|可能|还是|或者|不确定|明天|下周|预计|将要|准备|失败|撤回|待到账|等到|未付|没付|尚未|不是|没报|未报|别把")
    val name = when {
        query.containsMatchIn(raw) || unsafe.containsMatchIn(raw) -> CLAIM_QUERY
        Regex("报销.*(到账了?|到.+了|已到|已打款|收到|核销)|收到.*报销款").containsMatchIn(raw) -> CLAIM_SETTLE
        Regex("转为?报销|标记为?报销|记一笔|记笔").containsMatchIn(raw) -> CLAIM_MARK
        else -> CLAIM_QUERY
    }
    return AssetTool(name, raw)
}

internal data class ClaimPlan(val rows: List<ClaimLine>, val fund: Long, val label: String)

private fun ClaimSnapshot.matchProject(raw: String): ClaimProject? {
    val matches = data.projects.filter { raw.contains(it.name) }
    val longest = matches.maxByOrNull { it.name.length }
    ensure(matches.all { it.name in requireNotNull(longest).name }, "请一次指定一个项目。")
    return longest
}

internal suspend fun ClaimRepository.plan(raw: String): ClaimPlan {
    val snap = snapshot()
    val project = snap.matchProject(raw) ?: throw Clarify("请写明完整项目名和收款账户。")
    val rest = raw.replace(project.name, "")
    val account = matchingAccounts(snap.funds, rest).singleOrNull() ?: throw Clarify("请写明唯一的收款资金账户。")
    val submitted = snap.lines.filter { it.record.projectId == project.id && it.record.status == SUBMITTED }
    val rows = if (("全部" in rest || "所有" in rest) && "已提交" !in rest) snap.lines.filter { it.record.projectId == project.id && it.record.status != PAID }
        else submitted
    ensure(rows.isNotEmpty(), "该项目没有已提交的报销单。若要连同待报销一起核销，请明确说「全部」。")
    ensure(!Regex("只报|仅报|指定|部分|除了|除去|这笔|那笔").containsMatchIn(rest) &&
        snap.data.categories.none { !it.fallback && it.name in rest.replace(account.name, "") }, "指定明细请到项目报销中勾选后核销。")
    val text = rest.replace(account.name, "").replace(Regex("""尾号\d{4}"""), "")
    ensure(!Regex("""\d|部分|其中|一笔|上次|上月|上周|本月|今天的|昨天的""").containsMatchIn(text),
        "部分到账或指定金额请到项目报销中逐笔核对。")
    return ClaimPlan(rows, account.id, "${project.name} · ${rows.size} 笔 · ${money(rows.sumClaims())} → ${account.name}\n确认整批核销，不计入个人收入")
}

internal suspend fun ClaimRepository.claimResult(tool: AssetTool, today: LocalDate, now: Long): ResultCard {
    val raw = tool.raw
    val snap = snapshot()
    val project = snap.matchProject(raw)
    val rest = if (project == null) raw else raw.replace(project.name, "")
    when (tool.tool) {
        CLAIM_QUERY -> {
            if (project == null && Regex("""\d+月|短片|拍摄|活动|出差""").containsMatchIn(raw))
                throw Clarify("没找到对应项目，请核对完整项目名。")
            val status = when {
                "已提交" in raw || "没打款" in raw -> SUBMITTED
                "已报销" in raw -> PAID
                "待报销" in raw -> PENDING
                else -> null
            }
            val rows = snap.lines.filter { (project == null || it.record.projectId == project.id) &&
                (status == null || it.record.status == status) }
            val detail = rows.take(12).joinToString("\n") { "${it.title} · ${states[it.record.status]} ${money(it.amount)}" }
            return ResultCard("${project?.name ?: "全部项目"} · ${states[status] ?: "报销"} ${rows.size} 笔 · ${money(rows.sumClaims())}\n$detail".trim(),
                "query", rows.map { it.id }, rows.sumClaims())
        }
        CLAIM_SETTLE -> {
            val plan = plan(raw)
            ensure(tool.plan == plan, "请确认核销范围，账单有变化时需重新核对。")
            settle(plan.rows, plan.fund)
            return ResultCard("回款已入账，不计入个人收入 · ${plan.rows.size} 笔 ${money(plan.rows.sumClaims())}",
                "reimbursement", plan.rows.map { it.id }, plan.rows.sumClaims())
        }
        else -> {
            ensure(snap.data.prefs.enabled, "请先启用项目报销。")
            ensure(project?.archived != true, "请先恢复已归档项目。")
            ensure(project != null || !Regex("""\d+月|短片|拍摄|活动|出差|项目""").containsMatchIn(raw), "请先在项目报销中新建该项目或核对项目名。")
            val target = project ?: snap.pinned
            val categories = snap.data.categories.filter { it.name in rest || it.name == "交通" && "打车" in rest }
            ensure(categories.size < 2, "请指定一个报销类别。")
            val category = categories.singleOrNull()
            val receipt = when { "无票" in raw -> "NO_RECEIPT"; "有票" in raw -> "HAS_RECEIPT"; else -> "NONE" }
            val id = if (Regex("刚那笔|刚才|上一笔|上笔|这笔").containsMatchIn(rest)) {
                val last = db.chatStore().lastChange()
                val tx = last?.transactionIds?.singleOrNull()?.let { db.transactionDao().getById(it) }
                if (last == null || tx == null || last.day != today.toString() || last.event !in setOf("create","update") ||
                    tx.isDeleted || tx.type != TransactionType.EXPENSE || stamp(tx) !in last.editStamps ||
                    ("打车" in rest && !Regex("打车|滴滴|出租车").containsMatchIn(tx.note + tx.merchant.orEmpty())))
                    throw Clarify("刚才的支出无法唯一匹配，请从账单详情转为报销。")
                tx.id
            } else {
                ensure(Regex("记一?笔").containsMatchIn(rest), "请指定刚才的账单，或说记一笔并带上金额。")
                ensure(!Regex("昨天|前天|上周|上月|退款|转账|收入|借|美元|港元|[万千百亿]|[0-9][kKwW]").containsMatchIn(rest), "请单独描述今天的一笔人民币垫付。")
                val numbers = Regex("""\d+(?:\.\d+)?""").findAll(rest).toList()
                val token = numbers.singleOrNull()?.value ?: throw Clarify("请提供一笔明确的实付金额。")
                val amount = token.minor()?.takeIf { it in 1..99999999999L } ?: throw Clarify("请核对实付金额。")
                val personal = db.categoryDao().getAllOnce().filter { it.type == TransactionType.EXPENSE && !it.isArchived && it.parentId == null }
                val cat = personal.find { it.name == category?.name } ?: personal.find { it.name in setOf("其他","其它","购物","日用") }
                    ?: throw Clarify("请先选择个人支出分类。")
                val note = rest.replace(token, "").replace(Regex("记一?笔|报销|无票|有票|[，,。¥￥]"), "").trim().removeSuffix("元")
                val accounts = matchingAccounts(db.assetAccountDao().getAllAccountsOnce(), rest)
                ensure(accounts.size < 2, "付款账户不唯一，请补充尾号。")
                val tx = LocalLedgerRepository(db).recordTransaction(TransactionType.EXPENSE, amount, cat.id, null,
                    note.ifBlank { category?.name ?: "垫付" }, now)
                accounts.singleOrNull()?.let { AssetAccountRepository(db).bindTransaction(tx, it.id) }
                tx
            }
            mark(listOf(id), target?.id, category?.id, receipt)
            val item = snapshot().lines.single { it.id == id }
            return ResultCard("已转为待报销 · ${target?.name ?: "无项目"} · ${item.category.name} ${money(item.cost)}",
                "reimbursement", listOf(id), item.cost)
        }
    }
}
