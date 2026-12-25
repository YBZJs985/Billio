package com.foldledger.app.core.data

import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.CalendarDayCell
import com.foldledger.app.core.model.CalendarDayPrimaryEvent
import com.foldledger.app.core.model.LedgerDataMapper
import com.foldledger.app.core.model.MonthCalendarSnapshot
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.core.model.YearMonthKey
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * 月历视图与自然日「主消费事件」纯数据层聚合引擎：
 * - 主消费事件定义：当日有效支出账单中金额最大的单笔支出（不按分类汇总、不设金额阈值）；
 * - 图标优先级：若该笔支出有二级分类且存在，优先二级分类图标；否则一级分类图标；异常缺失则兜底 "other"。
 */
object CalendarAggregator {

    fun buildMonthCalendar(
        yearMonth: YearMonth,
        monthTransactions: List<TransactionEntity>,
        categoryById: Map<Long, CategoryEntity>,
        selectedDate: LocalDate?,
        zoneId: ZoneId,
        refundIds: Set<Long> = emptySet(),
        netByBill: Map<Long, Long> = emptyMap(),
        linkedRefundIds: Set<Long> = emptySet(),
        firstDay: Int = 1
    ): MonthCalendarSnapshot {
        val clampedFirstDay = com.foldledger.app.core.model.BillingMonthCycle.clampFirstDay(firstDay)
        val (periodStart, periodEndExclusive) = com.foldledger.app.core.model.BillingMonthCycle.bounds(yearMonth, clampedFirstDay)
        val periodEnd = periodEndExclusive.minusDays(1)
        val periodDays = java.time.temporal.ChronoUnit.DAYS.between(periodStart, periodEndExclusive).toInt()
        val activeTxs = monthTransactions.filter { !it.isDeleted }
        val txByDate = activeTxs.groupBy { tx ->
            Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zoneId).toLocalDate()
        }

        val leadingEmptyDays = periodStart.dayOfWeek.value - 1 // 周一为第 0 列
        val gridStartDate = periodStart.minusDays(leadingEmptyDays.toLong())
        val totalDaysInView = leadingEmptyDays + periodDays
        val totalCells = if (totalDaysInView <= 35) 35 else 42

        val cells = (0 until totalCells).map { offset ->
            val date = gridStartDate.plusDays(offset.toLong())
            val inCurrentMonth = !date.isBefore(periodStart) && date.isBefore(periodEndExclusive)
            if (!inCurrentMonth) {
                CalendarDayCell(
                    date = date,
                    inCurrentMonth = false,
                    totalExpenseMinor = 0L,
                    totalIncomeMinor = 0L,
                    txCount = 0,
                    primaryExpenseEvent = null
                )
            } else {
                val dayItems = txByDate[date].orEmpty()
                val dayExpenses = dayItems.filter { it.type == TransactionType.EXPENSE }
                val dayIncomeMinor = dayItems.sumMinorOf { if (it.type == TransactionType.INCOME && it.includeInTotals && it.id !in refundIds) it.amountMinor else 0L }
                val dayExpenseMinor = dayExpenses.sumMinorOf { if (it.includeInTotals) netByBill[it.id] ?: it.amountMinor else 0L }

                val maxSingleExpense = dayExpenses.asSequence()
                    .filter { it.includeInTotals && (netByBill[it.id] ?: it.amountMinor) > 0L }
                    .maxWithOrNull(
                    compareBy<TransactionEntity> { netByBill[it.id] ?: it.amountMinor }
                        .thenBy { it.occurredAtEpochMs }
                        .thenBy { it.id }
                )
                val primaryEvent = maxSingleExpense?.let { tx ->
                    val primary = categoryById[tx.primaryCategoryId]
                    val sub = tx.subCategoryId?.let { categoryById[it] }
                    val iconKey = when {
                        sub != null -> sub.iconKey
                        primary != null -> primary.iconKey
                        else -> "other"
                    }
                    val label = sub?.name ?: primary?.name ?: "消费"
                    CalendarDayPrimaryEvent(
                        transactionId = tx.id,
                        amountMinor = netByBill[tx.id] ?: tx.amountMinor,
                        iconKey = iconKey,
                        label = label,
                        parentIconKey = primary?.iconKey
                    )
                }

                CalendarDayCell(
                    date = date,
                    inCurrentMonth = true,
                    totalExpenseMinor = dayExpenseMinor,
                    totalIncomeMinor = dayIncomeMinor,
                    txCount = dayItems.size,
                    primaryExpenseEvent = primaryEvent
                )
            }
        }

        val resolvedSelectedDate = selectedDate
            ?.takeIf { !it.isBefore(periodStart) && it.isBefore(periodEndExclusive) }
            ?: run {
                val today = LocalDate.now(zoneId)
                if (!today.isBefore(periodStart) && today.isBefore(periodEndExclusive)) {
                    today
                } else {
                    periodStart
                }
            }

        val selectedItems = txByDate[resolvedSelectedDate].orEmpty()
        val selectedExpense = selectedItems.sumMinorOf { if (it.type == TransactionType.EXPENSE && it.includeInTotals) netByBill[it.id] ?: it.amountMinor else 0L }
        val selectedIncome = selectedItems.sumMinorOf { if (it.type == TransactionType.INCOME && it.includeInTotals && it.id !in refundIds) it.amountMinor else 0L }
        val selectedGroups = LedgerDataMapper.mapTransactionsToDayGroups(selectedItems, categoryById, zoneId, refundIds, netByBill, linkedRefundIds = linkedRefundIds)
        val monthExpense = activeTxs.sumMinorOf { if (it.type == TransactionType.EXPENSE && it.includeInTotals) netByBill[it.id] ?: it.amountMinor else 0L }
        val monthIncome = activeTxs.sumMinorOf { if (it.type == TransactionType.INCOME && it.includeInTotals && it.id !in refundIds) it.amountMinor else 0L }

        return MonthCalendarSnapshot(
            yearMonth = YearMonthKey.from(yearMonth),
            cells = cells,
            selectedDate = resolvedSelectedDate,
            selectedDayExpenseMinor = selectedExpense,
            selectedDayIncomeMinor = selectedIncome,
            selectedDayGroups = selectedGroups,
            monthExpenseMinor = monthExpense,
            monthIncomeMinor = monthIncome,
            periodStart = periodStart,
            periodEnd = periodEnd,
            cycleStartDay = clampedFirstDay
        )
    }

    fun selectDate(
        snapshot: MonthCalendarSnapshot,
        date: LocalDate?,
        groups: List<com.foldledger.app.ui.designpreview.PreviewDayGroup>
    ): MonthCalendarSnapshot {
        val cell = snapshot.cells.firstOrNull { it.inCurrentMonth && it.date == date } ?: return snapshot
        if (cell.date == snapshot.selectedDate) return snapshot
        return snapshot.copy(
            selectedDate = cell.date,
            selectedDayExpenseMinor = cell.totalExpenseMinor,
            selectedDayIncomeMinor = cell.totalIncomeMinor,
            selectedDayGroups = groups.filter { it.dateKey == cell.date.toString() }
        )
    }

    fun formatCalendarCellAmount(amountMinor: Long, compact: Boolean): String {
        if (amountMinor <= 0L) return ""
        if (amountMinor >= 1_000_000L) {
            // >= 1 万元，显示中文简写如 1.8万
            val rounded = BigDecimal.valueOf(amountMinor, 6)
                .setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
            return "${rounded}万"
        }
        val fen = amountMinor % 100L
        val yuan = amountMinor / 100L
        return if (compact && yuan >= 100L) {
            yuan.toString()
        } else if (fen == 0L) {
            yuan.toString()
        } else {
            BigDecimal.valueOf(amountMinor, 2).stripTrailingZeros().toPlainString()
        }
    }
}
