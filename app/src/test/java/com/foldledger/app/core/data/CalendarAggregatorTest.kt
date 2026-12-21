package com.foldledger.app.core.data

import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class CalendarAggregatorTest {

    private val utc = ZoneOffset.UTC

    private val categories = mapOf(
        1L to category(1L, null, TransactionType.EXPENSE, "餐饮", "dining"),
        2L to category(2L, 1L, TransactionType.EXPENSE, "咖啡", "coffee"),
        3L to category(3L, 1L, TransactionType.EXPENSE, "外卖", "takeout"),
        4L to category(4L, null, TransactionType.EXPENSE, "交通", "transport"),
        10L to category(10L, null, TransactionType.INCOME, "工资", "salary")
    )

    @Test
    fun primaryExpenseEvent_picksLargestSingleExpenseAndRespectsSubPrimaryAndFallbackIcons() {
        // 12月1日：餐饮合并 90 元（两笔 45 元），但交通单笔 60 元更大 -> 主消费事件必须取单笔最大的交通（60元）
        // 12月2日：单笔最大为二级「咖啡」-> 优先二级图标 coffee
        // 12月3日：单笔最大无二级分类「交通」-> 回退一级图标 transport
        // 12月4日：分类 ID 异常缺失 -> 兜底 "other"
        // 12月5日：仅收入 -> primaryExpenseEvent 为 null，总支出 0
        // 12月6日：仅已软删除支出 -> primaryExpenseEvent 为 null，总支出 0
        val dec = YearMonth.of(2026, 12)
        val txs = listOf(
            tx(1L, TransactionType.EXPENSE, 4500L, 1L, 3L, ts(2026, 12, 1)),
            tx(2L, TransactionType.EXPENSE, 4500L, 1L, 3L, ts(2026, 12, 1)),
            tx(3L, TransactionType.EXPENSE, 6000L, 4L, null, ts(2026, 12, 1)),
            tx(4L, TransactionType.EXPENSE, 3800L, 1L, 2L, ts(2026, 12, 2)),
            tx(5L, TransactionType.EXPENSE, 2000L, 4L, null, ts(2026, 12, 2)),
            tx(6L, TransactionType.EXPENSE, 5000L, 4L, null, ts(2026, 12, 3)),
            tx(7L, TransactionType.EXPENSE, 9900L, 999L, null, ts(2026, 12, 4)),
            tx(8L, TransactionType.INCOME, 500000L, 10L, null, ts(2026, 12, 5)),
            tx(9L, TransactionType.EXPENSE, 12000L, 1L, 2L, ts(2026, 12, 6), isDeleted = true)
        )

        val snapshot = CalendarAggregator.buildMonthCalendar(
            yearMonth = dec,
            monthTransactions = txs,
            categoryById = categories,
            selectedDate = LocalDate.of(2026, 12, 1),
            zoneId = utc
        )

        val day1 = snapshot.cells.first { it.inCurrentMonth && it.date == LocalDate.of(2026, 12, 1) }
        assertEquals(15000L, day1.totalExpenseMinor)
        assertEquals(3L, day1.primaryExpenseEvent?.transactionId)
        assertEquals("transport", day1.primaryExpenseEvent?.iconKey)

        val day2 = snapshot.cells.first { it.inCurrentMonth && it.date == LocalDate.of(2026, 12, 2) }
        assertEquals(5800L, day2.totalExpenseMinor)
        assertEquals("coffee", day2.primaryExpenseEvent?.iconKey)
        assertEquals("dining", day2.primaryExpenseEvent?.parentIconKey)

        val day3 = snapshot.cells.first { it.inCurrentMonth && it.date == LocalDate.of(2026, 12, 3) }
        assertEquals("transport", day3.primaryExpenseEvent?.iconKey)

        val day4 = snapshot.cells.first { it.inCurrentMonth && it.date == LocalDate.of(2026, 12, 4) }
        assertEquals("other", day4.primaryExpenseEvent?.iconKey)
        assertNotNull(day4.primaryExpenseEvent)

        val day5 = snapshot.cells.first { it.inCurrentMonth && it.date == LocalDate.of(2026, 12, 5) }
        assertEquals(0L, day5.totalExpenseMinor)
        assertEquals(500000L, day5.totalIncomeMinor)
        assertNull(day5.primaryExpenseEvent)

        val day6 = snapshot.cells.first { it.inCurrentMonth && it.date == LocalDate.of(2026, 12, 6) }
        assertEquals(0L, day6.totalExpenseMinor)
        assertNull(day6.primaryExpenseEvent)

        val day7Empty = snapshot.cells.first { it.inCurrentMonth && it.date == LocalDate.of(2026, 12, 7) }
        assertEquals(0L, day7Empty.totalExpenseMinor)
        assertNull(day7Empty.primaryExpenseEvent)

        // 选中日明细完整包含 12月1日 的全部 3 笔支出
        assertEquals(3, snapshot.selectedDayGroups.first().items.size)
    }

    @Test
    fun calendarFocusUsesCountedNetExpensesWhileKeepingAllRecordsVisible() {
        val day = LocalDate.of(2026, 12, 1)
        val rows = listOf(
            tx(1, TransactionType.EXPENSE, 20000, 1, null, ts(2026, 12, 1)).copy(includeInTotals = false),
            tx(2, TransactionType.EXPENSE, 12000, 1, null, ts(2026, 12, 1)),
            tx(3, TransactionType.EXPENSE, 9000, 4, null, ts(2026, 12, 1))
        )
        val result = CalendarAggregator.buildMonthCalendar(YearMonth.from(day), rows, categories, day, utc,
            netByBill = mapOf(2L to 0L, 3L to 1000L))
        val focus = result.cells.single { it.date == day }.primaryExpenseEvent
        assertEquals(3L, focus?.transactionId)
        assertEquals(1000L, focus?.amountMinor)
        assertEquals(1000L, result.monthExpenseMinor)
        assertEquals(3, result.selectedDayGroups.single().items.size)
    }

    @Test
    fun compactCalendarAmountFormatting_handlesWanAbbreviationAndLargeNumbers() {
        assertEquals("", CalendarAggregator.formatCalendarCellAmount(0L, compact = true))
        assertEquals("38", CalendarAggregator.formatCalendarCellAmount(3800L, compact = true))
        assertEquals("38.5", CalendarAggregator.formatCalendarCellAmount(3850L, compact = true))
        assertEquals("125", CalendarAggregator.formatCalendarCellAmount(12580L, compact = true))
        assertEquals("125.8", CalendarAggregator.formatCalendarCellAmount(12580L, compact = false))
        assertEquals("1.8万", CalendarAggregator.formatCalendarCellAmount(1800000L, compact = true))
        assertEquals("2万", CalendarAggregator.formatCalendarCellAmount(2000000L, compact = true))
    }

    @Test
    fun sixWeekMonthCalendar_renders42CellsAndMatchesSumOfDayExpenses() {
        // 2026年8月1日是周六（leadingEmptyDays = 5, 5 + 31 = 36 > 35 -> 需要 6 行 42 格）
        val aug = YearMonth.of(2026, 8)
        val txs = listOf(
            tx(11L, TransactionType.EXPENSE, 3500L, 1L, 2L, ts(2026, 8, 1)),
            tx(12L, TransactionType.EXPENSE, 145000L, 4L, null, ts(2026, 8, 15)),
            tx(13L, TransactionType.EXPENSE, 2000L, 1L, 3L, ts(2026, 8, 31)),
            tx(14L, TransactionType.INCOME, 800000L, 10L, null, ts(2026, 8, 10))
        )
        val snapshot = CalendarAggregator.buildMonthCalendar(
            yearMonth = aug,
            monthTransactions = txs,
            categoryById = categories,
            selectedDate = LocalDate.of(2026, 8, 15),
            zoneId = utc
        )
        assertEquals(42, snapshot.cells.size)
        val inMonthCells = snapshot.cells.filter { it.inCurrentMonth }
        assertEquals(31, inMonthCells.size)
        assertEquals(150500L, snapshot.monthExpenseMinor)
        assertEquals(800000L, snapshot.monthIncomeMinor)
        assertEquals(snapshot.monthExpenseMinor, inMonthCells.sumOf { it.totalExpenseMinor })
        assertEquals(snapshot.monthIncomeMinor, inMonthCells.sumOf { it.totalIncomeMinor })
    }

    private fun category(id: Long, parentId: Long?, type: TransactionType, name: String, iconKey: String) =
        CategoryEntity(
            id = id,
            parentId = parentId,
            type = type,
            name = name,
            iconKey = iconKey,
            colorToken = "default",
            sortOrder = id.toInt(),
            isArchived = false,
            isSystemDefault = true,
            createdAtEpochMs = 0L,
            updatedAtEpochMs = 0L
        )

    private fun tx(
        id: Long,
        type: TransactionType,
        amountMinor: Long,
        primaryId: Long,
        subId: Long?,
        occurredAtEpochMs: Long,
        isDeleted: Boolean = false
    ) = TransactionEntity(
        id = id,
        type = type,
        amountMinor = amountMinor,
        occurredAtEpochMs = occurredAtEpochMs,
        primaryCategoryId = primaryId,
        subCategoryId = subId,
        note = "note-$id",
        source = TransactionSource.MANUAL,
        isDeleted = isDeleted,
        createdAtEpochMs = occurredAtEpochMs,
        updatedAtEpochMs = occurredAtEpochMs
    )

    private fun ts(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atTime(10, 0).atZone(utc).toInstant().toEpochMilli()
}
