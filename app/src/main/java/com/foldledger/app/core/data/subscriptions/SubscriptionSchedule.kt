package com.foldledger.app.core.data.subscriptions

import com.foldledger.app.core.database.dao.SubscriptionPayment
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.data.sumMinorOf
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

enum class SubscriptionCycle(val label: String, val months: Long) {
    WEEK("每周", 0), MONTH("每月", 1), QUARTER("每季度", 3),
    HALF_YEAR("每半年", 6), YEAR("每年", 12), CUSTOM("自定义", 0);

    fun advance(due: LocalDate, anchorDay: Int, customDays: Int?): LocalDate {
        if (this == WEEK) return due.plusWeeks(1)
        if (this == CUSTOM) return due.plusDays(requireNotNull(customDays).toLong())
        val target = YearMonth.from(due).plusMonths(months)
        return target.atDay(minOf(anchorDay, target.lengthOfMonth()))
    }

    internal fun annual(expectedMinor: Long, customDays: Int?): BigDecimal {
        val amount = BigDecimal.valueOf(expectedMinor)
        return if (months > 0) {
            amount.multiply(BigDecimal.valueOf(12 / months))
        } else {
            amount.multiply(BigDecimal("365.2425"))
                .divide(BigDecimal.valueOf(if (this == WEEK) 7L else requireNotNull(customDays).toLong()), 12, RoundingMode.HALF_UP)
        }
    }
}

enum class SubscriptionStatus(val label: String) {
    ACTIVE("有效"), PAUSED("已暂停"), PENDING("待确认续费"), STOPPED("已停止");

    val scheduled: Boolean get() = this == ACTIVE || this == PENDING
}

internal val SubscriptionEntity.dueDate get() = LocalDate.ofEpochDay(nextDueDay)
internal val SubscriptionEntity.cycleType get() = SubscriptionCycle.valueOf(cycle)
internal val SubscriptionEntity.statusType get() = SubscriptionStatus.valueOf(status)
internal fun SubscriptionEntity.displayStatus(today: LocalDate) =
    if (statusType == SubscriptionStatus.ACTIVE && dueDate <= today) SubscriptionStatus.PENDING else statusType

internal fun SubscriptionEntity.defaultNextDate(paidOn: LocalDate): LocalDate {
    var next = cycleType.advance(dueDate, anchorDay, customDays)
    while (next <= paidOn) next = cycleType.advance(next, anchorDay, customDays)
    return next
}

internal fun parseReminderDays(value: String): List<Int>? {
    if (value.isBlank()) return emptyList()
    val days = value.split(',', '，').map { it.trim().toIntOrNull()?.takeIf { day -> day in 0..365 } ?: return null }
    return days.distinct().sortedDescending().takeIf { it.size <= 12 }
}

internal fun SubscriptionEntity.validateSchedule() {
    val first = LocalDate.ofEpochDay(startDay)
    val due = dueDate
    require(first.year in 1900..2200 && due.year in 1900..2200 && first <= due) { "请输入正确的开始和到期日期" }
    require(runCatching { java.util.UUID.fromString(notificationKey).toString() == notificationKey }.getOrDefault(false)) {
        "提醒标识无效"
    }
    require(anchorDay in 1..31) { "续费日无效" }
    require(expectedMinor >= 0) { "预计金额无效" }
    require(name.isNotBlank() && name.length <= 80 && note.length <= 500) { "请填写订阅名称，备注限 500 字" }
    require(statusType in SubscriptionStatus.entries)
    val recurrence = cycleType
    require((recurrence == SubscriptionCycle.CUSTOM && customDays != null && customDays in 1..3650) ||
        (recurrence != SubscriptionCycle.CUSTOM && customDays == null)) { "自定义周期为 1–3650 天" }
    require(parseReminderDays(reminderDays) != null && reminderMinute in 0..1439) { "提醒天数或时间无效" }
}

data class SubscriptionCosts(
    val activeCount: Int,
    val monthlyEquivalentMinor: Long,
    val expectedAnnualMinor: Long,
    val paidThisMonthMinor: Long,
    val paidThisYearMinor: Long,
    val expectedNext30DaysMinor: Long
)

internal fun computeSubscriptionCosts(
    subscriptions: List<SubscriptionEntity>,
    payments: List<SubscriptionPayment>,
    today: LocalDate
): SubscriptionCosts {
    val scheduled = subscriptions.filter { it.statusType.scheduled }
    val active = scheduled.filter { it.startDay <= today.toEpochDay() }
    val annual = active.fold(BigDecimal.ZERO) { total, it -> total + it.cycleType.annual(it.expectedMinor, it.customDays) }
    val month = YearMonth.from(today)
    val dates = payments.map { LocalDate.ofEpochDay(it.paidDay) to it.amountMinor }
    val monthPaid = dates.filter { (date) -> YearMonth.from(date) == month && date <= today }.sumMinorOf { it.second }
    val yearPaid = dates.filter { (date) -> date.year == today.year && date <= today }.sumMinorOf { it.second }
    val limit = today.plusDays(30)
    val expected = scheduled.sumMinorOf { item ->
        var next = item.dueDate
        var count = 0
        if (next < today) next = item.defaultNextDate(today.minusDays(1))
        while (next < limit) {
            count++
            next = item.cycleType.advance(next, item.anchorDay, item.customDays)
        }
        BigDecimal.valueOf(item.expectedMinor).multiply(BigDecimal.valueOf(count.toLong())).toMinor()
    }
    return SubscriptionCosts(active.size, annual.divide(BigDecimal(12), 0, RoundingMode.HALF_UP).toMinor(),
        annual.toMinor(), monthPaid, yearPaid, expected)
}

private fun BigDecimal.toMinor() =
    setScale(0, RoundingMode.HALF_UP).min(BigDecimal.valueOf(Long.MAX_VALUE)).longValueExact()
