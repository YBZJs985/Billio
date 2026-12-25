package com.foldledger.app.core.model

import com.foldledger.app.ui.designpreview.PreviewDayGroup
import java.time.LocalDate

enum class DateRangePreset(val label: String) {
    ALL("全部时间"),
    CURRENT_MONTH("本月"),
    LAST_30_DAYS("近30天"),
    CURRENT_YEAR("本年"),
    CUSTOM("自定义")
}

data class TransactionFilter(
    val keyword: String = "",
    val datePreset: DateRangePreset = DateRangePreset.ALL,
    val customStartDate: LocalDate? = null,
    val customEndDate: LocalDate? = null,
    val type: TransactionType? = null,
    val primaryCategoryId: Long? = null,
    val subCategoryId: Long? = null,
    val minAmountMinor: Long? = null,
    val maxAmountMinor: Long? = null
) {
    val isActive: Boolean
        get() = keyword.isNotBlank() ||
            datePreset != DateRangePreset.ALL ||
            type != null ||
            primaryCategoryId != null ||
            subCategoryId != null ||
            minAmountMinor != null ||
            maxAmountMinor != null

    fun reset(): TransactionFilter = TransactionFilter()
}

data class CalendarDayPrimaryEvent(
    val transactionId: Long,
    val amountMinor: Long,
    val iconKey: String,
    val label: String,
    val parentIconKey: String?
)

data class CalendarDayCell(
    val date: LocalDate,
    val inCurrentMonth: Boolean,
    val totalExpenseMinor: Long,
    val totalIncomeMinor: Long,
    val txCount: Int,
    val primaryExpenseEvent: CalendarDayPrimaryEvent?
)

data class MonthCalendarSnapshot(
    val yearMonth: YearMonthKey,
    val cells: List<CalendarDayCell>,
    val selectedDate: LocalDate,
    val selectedDayExpenseMinor: Long,
    val selectedDayIncomeMinor: Long,
    val selectedDayGroups: List<PreviewDayGroup>,
    val monthExpenseMinor: Long = 0L,
    val monthIncomeMinor: Long = 0L,
    val periodStart: LocalDate = yearMonth.toJavaYearMonth().atDay(1),
    val periodEnd: LocalDate = yearMonth.toJavaYearMonth().atEndOfMonth(),
    val cycleStartDay: Int = 1
)
