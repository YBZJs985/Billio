package com.foldledger.app.widget

import com.foldledger.app.R
import com.foldledger.app.core.data.BudgetPeriod
import com.foldledger.app.core.model.MoneyFormatter
import java.math.BigDecimal
import java.math.RoundingMode
import com.foldledger.app.core.model.TransactionType
import java.time.LocalDate
import java.time.ZoneId

internal const val REPEAT = "com.foldledger.app.widget.REPEAT"
internal const val TODAY = "com.foldledger.app.widget.TODAY"
internal const val REMINDER = "com.foldledger.app.widget.REMINDER"
internal const val EXPENSE = "com.foldledger.app.widget.EXPENSE"
internal const val INCOME = "com.foldledger.app.widget.INCOME"
internal fun widgetEntryType(action: String?) = when (action) {
    EXPENSE -> TransactionType.EXPENSE
    INCOME -> TransactionType.INCOME
    else -> null
}

internal enum class Shape(val width: Int, val height: Int, val slots: Int) {
    SHORT(136, 54, 0), SQUARE(144, 132, 1), WIDE(304, 60, 1), PANEL(304, 136, 2), TALL(68, 144, 0),
    RAIL(68, 248, 1), COLUMN(144, 262, 2)
}

internal fun shapeFor(width: Int, height: Int) = when {
    width < 122 && height >= 195 -> Shape.RAIL
    width < 122 && height >= 102 -> Shape.TALL
    width in 122..239 && height >= 195 -> Shape.COLUMN
    height >= 106 -> if (width >= 240) Shape.PANEL else Shape.SQUARE
    width >= 232 && height >= 40 -> Shape.WIDE
    else -> Shape.SHORT
}

// RemoteViews picks the largest fitting breakpoint. Some launchers advertise the
// outer grid box and subtract their own padding when choosing the actual view.
internal fun Shape.breakpoint(): Pair<Int, Int> = when (this) {
    Shape.SHORT -> 96 to 32
    Shape.WIDE -> 228 to 38
    Shape.TALL -> 40 to 92
    Shape.SQUARE -> 106 to 98
    Shape.PANEL -> 224 to 100
    Shape.RAIL -> 40 to 177
    Shape.COLUMN -> 106 to 177
}

internal enum class Period(val label: String) {
    DAY("今日"), WEEK("本周"), MONTH("本月"), YEAR("今年");

    fun bounds(today: LocalDate, zone: ZoneId, monthStartDay: Int = 1): Pair<Long, Long> {
        val (start, end) = when (this) {
            DAY -> today to today.plusDays(1)
            WEEK -> {
                val s = today.minusDays(today.dayOfWeek.value - 1L)
                s to s.plusWeeks(1)
            }
            MONTH -> {
                val billingMonth = com.foldledger.app.core.model.BillingMonthCycle.monthOf(today, monthStartDay)
                com.foldledger.app.core.model.BillingMonthCycle.bounds(billingMonth, monthStartDay)
            }
            YEAR -> {
                val s = today.withDayOfYear(1)
                s to s.plusYears(1)
            }
        }
        return start.atStartOfDay(zone).toInstant().toEpochMilli() to end.atStartOfDay(zone).toInstant().toEpochMilli()
    }
}

internal enum class Metric(val label: String, val periodBased: Boolean = true, val publicCount: Boolean = false) {
    SPEND("支出"), EARN("收入"), NET("结余"), COUNT("笔数", publicCount = true),
    DAILY("日均支出"), AVERAGE("笔均支出"), RATE("结余率"),
    OUT_COUNT("支出笔数", publicCount = true), IN_COUNT("收入笔数", publicCount = true),
    REPEAT("常记", false), PENDING("待确认", false, true),
    WORTH("净资产", false), ASSETS("总资产", false), DEBT("总负债", false),
    CREDIT("信用欠款", false), POCKET("专款余额", false), FUNDS("资金账户", false), ACCOUNT("指定账户", false),
    BUDGET_LEFT("剩余预算", false), BUDGET_DAILY("每日可用", false);

    val needsBudget get() = this == BUDGET_LEFT || this == BUDGET_DAILY

    val needsAssets get() = !periodBased && !needsBudget && this != REPEAT && this != PENDING
}

internal enum class Quick(val label: String, val action: String, val icon: Int) {
    OUT("支出", EXPENSE, R.drawable.widget_out),
    IN("收入", INCOME, R.drawable.widget_in),
    TRANSFER("转账", "com.foldledger.app.widget.TRANSFER", R.drawable.widget_transfer),
    COMMON("常记", REPEAT, R.drawable.widget_common),
    QUEUE("待办", com.foldledger.app.core.data.autoaccounting.PaymentAccessibilityService.OPEN_QUEUE, R.drawable.widget_queue),
    DAILY("今日", TODAY, R.drawable.widget_daily),
    SEARCH("搜索", "com.foldledger.app.widget.SEARCH", R.drawable.widget_search),
    CALENDAR("日历", "com.foldledger.app.widget.CALENDAR", R.drawable.widget_calendar),
    BUDGET("预算", "com.foldledger.app.widget.BUDGET", R.drawable.widget_stats),
    STATS("统计", "com.foldledger.app.widget.STATS", R.drawable.widget_stats),
    ASSETS("资产", "com.foldledger.app.widget.ASSETS", R.drawable.widget_assets),
    SCHEDULE("定时", "com.foldledger.app.widget.SCHEDULE", R.drawable.widget_timer),
    SUBS("订阅", "com.foldledger.app.widget.SUBS", R.drawable.widget_subs),
    REMIND("提醒", REMINDER, R.drawable.widget_remind),
    BOOKS("账本", "com.foldledger.app.widget.BOOKS", R.drawable.widget_books),
    AUTO("自动", "com.foldledger.app.widget.AUTO", R.drawable.widget_auto),
    IMPORT("导入", "com.foldledger.app.widget.IMPORT", R.drawable.widget_import)
}

internal fun widgetDestination(action: String?) =
    Quick.entries.firstOrNull { it.action == action && it != Quick.QUEUE && it != Quick.DAILY }

internal enum class Palette(val label: String) { SYSTEM("跟随系统"), NIGHT("曜黑"), PAPER("米白"), GOLD("明黄") }
internal data class Style(
    val period: Period = Period.DAY,
    val first: Metric = Metric.SPEND,
    val second: Metric = Metric.EARN,
    val palette: Palette = Palette.SYSTEM,
    val hidden: Boolean = true,
    val reverse: Boolean = false,
    val showPending: Boolean = true,
    val left: Quick = Quick.OUT,
    val right: Quick = Quick.IN,
    val period2: Period = period,
    val account: Long? = null,
    val account2: Long? = null,
    val showActions: Boolean = true
) {
    fun slots(shape: Shape) = if (showActions) shape.slots else when (shape) {
        Shape.SHORT, Shape.TALL -> 1
        else -> 2
    }
    val primary get() = if (reverse) right else left
    val secondary get() = if (reverse) left else right
    fun actions(a: Quick, b: Quick) = copy(left = a, right = b, reverse = false)
    fun encode() = listOf(period, first, second, palette, hidden, reverse, showPending,
        left, right, period2, account ?: "", account2 ?: "", showActions).joinToString("|")

    companion object {
        fun decode(value: String?, shape: Shape? = null): Style = runCatching {
            val p = requireNotNull(value).split('|')
            Style(Period.valueOf(p[0]), Metric.valueOf(p[1]), Metric.valueOf(p[2]), Palette.valueOf(p[3]),
                p[4].toBooleanStrict(), p[5].toBooleanStrict(), p.getOrNull(6)?.toBooleanStrict() ?: true,
                p.getOrNull(7)?.let(Quick::valueOf) ?: Quick.OUT,
                p.getOrNull(8)?.let(Quick::valueOf) ?: Quick.IN,
                Period.valueOf(p.getOrNull(9) ?: p[0]), p.getOrNull(10)?.toLongOrNull(), p.getOrNull(11)?.toLongOrNull(),
                p.getOrNull(12)?.toBooleanStrict() ?: true)
        }.getOrElse {
            if (shape == Shape.PANEL || shape == Shape.WIDE) Style(palette = Palette.NIGHT, second = Metric.COUNT) else Style()
        }
    }
}

internal fun budgetStat(metric: Metric, period: BudgetPeriod?, hidden: Boolean): Pair<String, String> {
    require(metric.needsBudget)
    if (hidden) return metric.label to "••••"
    if (period == null) return metric.label to "—"
    if (period.budget.amount == 0L) return metric.label to "未设置"
    if (metric == Metric.BUDGET_DAILY) return metric.label to MoneyFormatter.formatDisplay(period.daily)
    return if (period.balance < 0) "已超支" to MoneyFormatter.formatDisplay(-period.balance)
        else metric.label to MoneyFormatter.formatDisplay(period.balance)
}

internal fun pendingLabel(count: Int, enabled: Boolean, shape: Shape): String? {
    if (!enabled || count < 1) return null
    val n = if (count > 99) "99+" else count.toString()
    return when (shape) {
        Shape.SQUARE, Shape.PANEL, Shape.COLUMN -> "待确认 $n"
        else -> n
    }
}

internal data class Totals(val spend: Long, val earn: Long, val count: Long,
    val spendCount: Long = 0, val days: Long = 1) {
    private fun average(n: Long) = if (n <= 0) "—" else MoneyFormatter.formatDisplay(
        BigDecimal.valueOf(spend).divide(BigDecimal.valueOf(n), 0, RoundingMode.HALF_UP).longValueExact())
    fun display(metric: Metric, hidden: Boolean): String {
        if (hidden && !metric.publicCount) return "••••"
        return when (metric) {
            Metric.COUNT -> "$count 笔"
            Metric.OUT_COUNT -> spendCount.toString() + " 笔"
            Metric.IN_COUNT -> (count - spendCount).toString() + " 笔"
            Metric.DAILY -> average(days)
            Metric.AVERAGE -> average(spendCount)
            Metric.RATE -> if (earn <= 0) "—" else BigDecimal.valueOf(earn).subtract(BigDecimal.valueOf(spend))
                .movePointRight(2).divide(BigDecimal.valueOf(earn), 1, RoundingMode.HALF_UP).toPlainString() + "%"
            Metric.SPEND -> MoneyFormatter.formatDisplay(spend)
            Metric.EARN -> MoneyFormatter.formatDisplay(earn)
            Metric.NET -> runCatching { MoneyFormatter.formatDisplay(Math.subtractExact(earn, spend)) }.getOrDefault("—")
            else -> "—"
        }
    }
}
