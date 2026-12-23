package com.foldledger.app.core.data.cost

import com.foldledger.app.core.data.subscriptions.SubscriptionCycle
import com.foldledger.app.core.database.entity.CostNecessity
import kotlinx.serialization.Serializable
import java.math.BigInteger
import java.time.LocalDate

internal enum class FeatureCard(val label: String, val key: String) {
    RUNWAY("生活续航", "runway"), SUBSCRIPTIONS("订阅雷达", "subscriptions"), COST("生活成本", "cost"),
    FORECAST("消费预测", "forecast"), LIFECYCLE("值不值", "lifecycle"),
    TIME("消费时间", "time"), PRICE("价格追踪", "price"), REFUNDS("退款记录", "refunds"),
    ANNUAL("年度报告", "annual"), PLANS("订阅管理", "plans"), MONEY_FLOW("款项往来", "money_flow"),
    BUDGET("每月预算", "budget"), ASSETS("净资产", "assets"), SAVINGS("存钱罐", "savings");
    companion object {
        fun fromKey(key: String?) = when (key?.trim()) {
            "subscriptions", "SUBSCRIPTIONS", "RADAR" -> PLANS
            "debt", "DEBT", "MONEY_FLOW" -> MONEY_FLOW
            else -> entries.firstOrNull { it.key == key?.trim() } ?: RUNWAY
        }
    }
}

@Serializable
enum class RunwayMode(val label: String, val percent: Long) {
    SAVE("节省", 70), CURRENT("当前", 100), EASY("宽松", 125)
}

@Serializable
data class RunwayDatedAmount(val amount: Long, val day: Long) {
    fun isValid() = amount > 0 && day in RunwaySettings.supportedDays
}

@Serializable
data class RunwayFixedPlan(
    val key: String,
    val title: String,
    val payment: RunwayDatedAmount? = null,
    val cycle: SubscriptionCycle = SubscriptionCycle.MONTH,
    val customDays: Int? = null,
    val stopped: Boolean = false,
    val subscriptionId: Long? = null,
    val anchorDay: Int? = null
) {
    fun isValid() = key.isNotBlank() && key.length <= 600 && title.isNotBlank() && title.length <= 100 &&
        listOf(stopped, payment != null, subscriptionId != null).count { it } == 1 &&
        (subscriptionId == null || subscriptionId > 0) && (anchorDay == null || anchorDay in 1..31) &&
        (payment == null || (payment.isValid() && (cycle != SubscriptionCycle.CUSTOM || (customDays ?: 0) in 1..3650)))
}

@Serializable
data class RunwaySettings(
    val funds: Long? = null,
    val reserve: Long = 0,
    val mode: RunwayMode = RunwayMode.CURRENT,
    val planned: RunwayDatedAmount? = null,
    val income: RunwayDatedAmount? = null,
    val fixed: List<RunwayFixedPlan> = emptyList()
) {
    internal fun isValid() = (funds == null || funds >= 0) && reserve >= 0 &&
        planned?.isValid() != false && income?.isValid() != false &&
        fixed.all(RunwayFixedPlan::isValid) && fixed.distinctBy { it.key }.size == fixed.size

    companion object {
        internal val supportedDays = LocalDate.of(1900, 1, 1).toEpochDay()..LocalDate.of(9999, 1, 1).toEpochDay()
    }
}

internal enum class RunwayStatus { UNSET, INSUFFICIENT, NO_FUNDS, MISSING_PLAN, ESTIMATE, HORIZON }
internal enum class PaymentKind(val label: String) { FIXED("固定支出"), SUBSCRIPTION("订阅续费"), ONE_OFF("单次计划付款"), INCOME("模拟收入") }

internal data class RunwayExpense(val day: LocalDate, val amount: Long, val necessity: CostNecessity)
internal data class FixedGroup(val key: String, val title: String, val iconKey: String?, val lastAmount: Long)
internal data class RunwayPayment(
    val source: String, val title: String, val amount: Long, val day: LocalDate, val original: LocalDate,
    val kind: PaymentKind, val iconKey: String? = null
)
internal data class RunwaySchedule(
    val source: String, val title: String, val amount: Long, val due: LocalDate, val kind: PaymentKind,
    val iconKey: String? = null, val cycle: SubscriptionCycle? = null,
    val anchor: Int = due.dayOfMonth, val customDays: Int? = null, val handled: Set<LocalDate> = emptySet()
)
internal data class RunwayHistory(
    val span: Int, val count: Int, val recordDays: Int, val longestGap: Int,
    val essential: BigInteger, val flexible: BigInteger, val unclassified: BigInteger
) {
    val sufficient get() = span >= 14 && count >= 10 && recordDays >= 7 && longestGap <= 14 &&
        essential + flexible + unclassified > BigInteger.ZERO
    val preliminary get() = sufficient && span < 45
    fun daily(value: BigInteger) = if (span == 0) 0L else rounded(value, span.toLong())
}

internal data class RunwayEstimate(
    val status: RunwayStatus, val available: Long, val daily: Long?,
    val days: Int? = null, val gap: LocalDate? = null, val shortfall: Long? = null,
    val dueAtGap: Boolean = false
) {
    val displayDays get() = days?.let { if (it in 14 until RunwayEngine.HORIZON) ((it + 2) / 5) * 5 else it }
}

internal fun Long.exact() = BigInteger.valueOf(this)
internal fun BigInteger.asMinor() = min(Long.MAX_VALUE.exact()).toLong()
private fun rounded(value: BigInteger, divisor: Long) = ((value + (divisor / 2).exact()) / divisor.exact()).asMinor()

internal object RunwayEngine {
    const val HISTORY = 60L
    const val HORIZON = 365

    fun history(today: LocalDate, rows: List<RunwayExpense>): RunwayHistory {
        val eligible = rows.filter { it.amount > 0 && it.day >= today.minusDays(HISTORY) && it.day < today }
        val sums = eligible.groupingBy { it.necessity }.fold(BigInteger.ZERO) { sum, row -> sum + row.amount.exact() }
        val days = eligible.map { it.day }.distinct().sorted()
        val span = days.firstOrNull()?.let { (today.toEpochDay() - it.toEpochDay()).toInt() } ?: 0
        val gap = (days + today).zipWithNext().maxOfOrNull { (a, b) -> (b.toEpochDay() - a.toEpochDay() - 1).toInt() } ?: 0
        return RunwayHistory(span, eligible.size, days.size, gap, sums[CostNecessity.ESSENTIAL] ?: BigInteger.ZERO,
            sums[CostNecessity.DISCRETIONARY] ?: BigInteger.ZERO, sums[CostNecessity.UNCLASSIFIED] ?: BigInteger.ZERO)
    }

    fun payments(today: LocalDate, plans: List<RunwaySchedule>): List<RunwayPayment> {
        val end = today.plusDays(HORIZON.toLong())
        return buildList {
            for (plan in plans.distinctBy { it.source }) {
                var due = plan.due
                while (due < end) {
                    if (due !in plan.handled) add(RunwayPayment(plan.source, plan.title, plan.amount,
                        maxOf(today, due), due, plan.kind, plan.iconKey))
                    val cycle = plan.cycle ?: break
                    if (cycle == SubscriptionCycle.CUSTOM && (plan.customDays ?: 0) <= 0) break
                    val overdue = due < today
                    due = cycle.advance(due, plan.anchor, plan.customDays)
                    while (overdue && due <= today) due = cycle.advance(due, plan.anchor, plan.customDays)
                }
            }
        }.sortedWith(compareBy(RunwayPayment::day, RunwayPayment::original, RunwayPayment::source))
    }

    fun calculate(today: LocalDate, history: RunwayHistory, payments: List<RunwayPayment>,
        settings: RunwaySettings, missing: Boolean): Map<RunwayMode, RunwayEstimate> {
        val outgoing = payments.filter { it.kind != PaymentKind.INCOME }.groupingBy { it.day }
            .fold(BigInteger.ZERO) { sum, entry -> sum + entry.amount.exact() }
        return RunwayMode.entries.associateWith { mode ->
            val funds = settings.funds
            val available = (funds ?: 0L).let { if (it > settings.reserve) it - settings.reserve else 0L }
            val daily = if (history.sufficient) rounded(
                (history.essential + history.unclassified) * 100L.exact() + history.flexible * mode.percent.exact(),
                history.span * 100L
            ) else null
            when {
                funds == null -> RunwayEstimate(RunwayStatus.UNSET, available, daily)
                available == 0L -> RunwayEstimate(RunwayStatus.NO_FUNDS, available, daily, days = 0)
                daily == null -> RunwayEstimate(RunwayStatus.INSUFFICIENT, available, null)
                missing -> RunwayEstimate(RunwayStatus.MISSING_PLAN, available, daily)
                else -> forecast(today, outgoing, settings.income, available, daily)
            }
        }
    }

    private fun forecast(today: LocalDate, outgoing: Map<LocalDate, BigInteger>, income: RunwayDatedAmount?,
        available: Long, daily: Long): RunwayEstimate {
        var balance = available.exact()
        repeat(HORIZON) { offset ->
            val day = today.plusDays(offset.toLong())
            val total = daily.exact() + (outgoing[day] ?: BigInteger.ZERO)
            if (total > balance) return RunwayEstimate(RunwayStatus.ESTIMATE, available, daily, offset, day,
                (total - balance).asMinor(), day in outgoing && daily.exact() <= balance)
            balance -= total
            if (income?.day == day.toEpochDay()) balance += income.amount.exact()
        }
        return RunwayEstimate(RunwayStatus.HORIZON, available, daily, HORIZON)
    }

    fun scale(values: Collection<RunwayEstimate>): Int {
        val longest = values.mapNotNull(RunwayEstimate::days).maxOrNull() ?: 0
        return when {
            longest <= 90 -> 90
            longest <= 180 -> 180
            else -> HORIZON
        }
    }
}
