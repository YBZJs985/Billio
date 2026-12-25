package com.foldledger.app.core.model

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * 全账本统一的账单月周期引擎（单一事实来源）：
 * - firstDay == 1 时与自然月 100% 一致；
 * - firstDay in 2..31 时，账单月 M 覆盖 [anchor(M), anchor(M+1))，短月自动取月末；
 * - 任意连续账单月严丝合缝、零重叠、零漏日，且长度恒在 28..31 天。
 */
object BillingMonthCycle {

    fun clampFirstDay(firstDay: Int): Int = firstDay.coerceIn(1, 31)

    fun anchor(month: YearMonth, firstDay: Int): LocalDate {
        val day = clampFirstDay(firstDay)
        return month.atDay(minOf(day, month.lengthOfMonth()))
    }

    fun monthOf(date: LocalDate, firstDay: Int): YearMonth {
        val ym = YearMonth.from(date)
        val day = clampFirstDay(firstDay)
        if (day == 1) return ym
        return if (date < anchor(ym, day)) ym.minusMonths(1) else ym
    }

    /** 左闭右开区间 [start, endExclusive) */
    fun bounds(month: YearMonth, firstDay: Int): Pair<LocalDate, LocalDate> {
        val day = clampFirstDay(firstDay)
        return anchor(month, day) to anchor(month.plusMonths(1), day)
    }

    fun dayCount(month: YearMonth, firstDay: Int): Int {
        val (start, endExclusive) = bounds(month, firstDay)
        return ChronoUnit.DAYS.between(start, endExclusive).toInt()
    }

    /** 例：12月15日 – 1月14日 */
    fun periodLabel(month: YearMonth, firstDay: Int): String {
        val (start, endExclusive) = bounds(month, firstDay)
        val end = endExclusive.minusDays(1)
        return "${start.monthValue}月${start.dayOfMonth}日 – ${end.monthValue}月${end.dayOfMonth}日"
    }

    /** 例：12/15–1/14（firstDay == 1 时返回 null） */
    fun compactSpanLabel(month: YearMonth, firstDay: Int): String? {
        if (clampFirstDay(firstDay) == 1) return null
        val (start, endExclusive) = bounds(month, firstDay)
        val end = endExclusive.minusDays(1)
        return "${start.monthValue}/${start.dayOfMonth}–${end.monthValue}/${end.dayOfMonth}"
    }
}
