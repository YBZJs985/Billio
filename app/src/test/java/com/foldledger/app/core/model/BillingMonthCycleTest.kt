package com.foldledger.app.core.model

import androidx.lifecycle.SavedStateHandle
import com.foldledger.app.core.data.CalendarAggregator
import com.foldledger.app.core.data.MonthlyBudget
import com.foldledger.app.core.data.SpendingHabits
import com.foldledger.app.core.data.StatisticsAggregator
import com.foldledger.app.core.data.StatisticsReportSource
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.ui.statistics.StatisticsReportViewModel
import com.foldledger.app.widget.Period
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BillingMonthCycleTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    @Test
    fun anchorsMonthsSeamlesslyAcrossLeapAndShortMonths() {
        assertEquals(YearMonth.of(2026, 12), BillingMonthCycle.monthOf(LocalDate.of(2026, 12, 25), 1))
        assertEquals(LocalDate.of(2026, 12, 1) to LocalDate.of(2027, 1, 1), BillingMonthCycle.bounds(YearMonth.of(2026, 12), 1))
        assertNull(BillingMonthCycle.compactSpanLabel(YearMonth.of(2026, 12), 1))

        // firstDay = 15: 2026-12-15 .. 2027-01-14 belongs to 2026-12
        assertEquals(YearMonth.of(2026, 12), BillingMonthCycle.monthOf(LocalDate.of(2026, 12, 15), 15))
        assertEquals(YearMonth.of(2026, 12), BillingMonthCycle.monthOf(LocalDate.of(2027, 1, 14), 15))
        assertEquals(YearMonth.of(2027, 1), BillingMonthCycle.monthOf(LocalDate.of(2027, 1, 15), 15))
        assertEquals(LocalDate.of(2026, 12, 15) to LocalDate.of(2027, 1, 15), BillingMonthCycle.bounds(YearMonth.of(2026, 12), 15))
        assertEquals("12/15–1/14", BillingMonthCycle.compactSpanLabel(YearMonth.of(2026, 12), 15))

        // firstDay = 31: short February anchors to Feb 28 (non-leap) or Feb 29 (leap), March returns to Mar 31
        assertEquals(LocalDate.of(2026, 2, 28) to LocalDate.of(2026, 3, 31), BillingMonthCycle.bounds(YearMonth.of(2026, 2), 31))
        assertEquals(LocalDate.of(2026, 3, 31) to LocalDate.of(2026, 4, 30), BillingMonthCycle.bounds(YearMonth.of(2026, 3), 31))
        assertEquals(LocalDate.of(2024, 2, 29) to LocalDate.of(2024, 3, 31), BillingMonthCycle.bounds(YearMonth.of(2024, 2), 31))
        assertEquals(YearMonth.of(2026, 2), BillingMonthCycle.monthOf(LocalDate.of(2026, 3, 30), 31))
        assertEquals(YearMonth.of(2026, 3), BillingMonthCycle.monthOf(LocalDate.of(2026, 3, 31), 31))

        // Verify MonthlyBudget reuses exact same bounds
        val budgetPeriod = MonthlyBudget(500_000, 15).period(LocalDate.of(2027, 1, 10))
        assertEquals(LocalDate.of(2026, 12, 15), budgetPeriod.start)
        assertEquals(LocalDate.of(2027, 1, 15), budgetPeriod.next)

        // Every consecutive cycle across a full leap + non-leap span is contiguous and <= 31 days
        for (day in listOf(1, 10, 15, 28, 29, 30, 31)) {
            var ym = YearMonth.of(2024, 1)
            repeat(24) {
                val (s1, e1) = BillingMonthCycle.bounds(ym, day)
                val (s2, _) = BillingMonthCycle.bounds(ym.plusMonths(1), day)
                assertEquals(e1, s2)
                val len = BillingMonthCycle.dayCount(ym, day)
                assertTrue("day=$day ym=$ym len=$len", len in 28..31)
                ym = ym.plusMonths(1)
            }
        }
    }

    @Test
    fun reportRangeCalendarAndWidgetFollowMonthStartDay() {
        val decRange = ReportRange.month(YearMonth.of(2026, 12), firstDay = 15)
        assertEquals(LocalDate.of(2026, 12, 15), decRange.start)
        assertEquals(LocalDate.of(2027, 1, 15), decRange.end)
        assertEquals(31L, decRange.days)
        val janRange = decRange.shift(1)
        assertEquals(LocalDate.of(2027, 1, 15), janRange.start)
        assertEquals(LocalDate.of(2027, 2, 15), janRange.end)
        assertEquals(15, janRange.firstDay)

        val (curCmp, prevCmp) = decRange.comparison(LocalDate.of(2026, 12, 24))
        assertEquals(LocalDate.of(2026, 12, 15), curCmp.start)
        assertEquals(LocalDate.of(2026, 12, 25), curCmp.end)
        assertEquals(LocalDate.of(2026, 11, 15), prevCmp.start)
        assertEquals(LocalDate.of(2026, 11, 25), prevCmp.end)

        val aggCmp = StatisticsAggregator.resolveComparisonRanges(YearMonth.of(2026, 12), LocalDate.of(2026, 12, 24), zone, firstDay = 15)
        assertTrue(aggCmp.isMonthToDate)
        assertEquals(LocalDate.of(2026, 12, 15).atStartOfDay(zone).toInstant().toEpochMilli(), aggCmp.currentStartEpochMs)
        assertEquals(LocalDate.of(2026, 11, 15).atStartOfDay(zone).toInstant().toEpochMilli(), aggCmp.previousStartEpochMs)

        // Widget MONTH period aligns with firstDay = 15
        val (wStart, wEnd) = Period.MONTH.bounds(LocalDate.of(2027, 1, 10), zone, monthStartDay = 15)
        assertEquals(LocalDate.of(2026, 12, 15).atStartOfDay(zone).toInstant().toEpochMilli(), wStart)
        assertEquals(LocalDate.of(2027, 1, 15).atStartOfDay(zone).toInstant().toEpochMilli(), wEnd)

        // CalendarAggregator builds cross-month grid for 2026-12-15 .. 2027-01-14
        val cat = CategoryEntity(id = 1L, parentId = null, type = TransactionType.EXPENSE, name = "餐饮", iconKey = "food", colorToken = "gold", createdAtEpochMs = 0L, updatedAtEpochMs = 0L)
        val txDec = TransactionEntity(
            id = 1L, type = TransactionType.EXPENSE, amountMinor = 2500L, primaryCategoryId = 1L, subCategoryId = null,
            note = "午饭", occurredAtEpochMs = LocalDate.of(2026, 12, 20).atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
            createdAtEpochMs = 0L, updatedAtEpochMs = 0L
        )
        val txJan = TransactionEntity(
            id = 2L, type = TransactionType.EXPENSE, amountMinor = 3500L, primaryCategoryId = 1L, subCategoryId = null,
            note = "晚饭", occurredAtEpochMs = LocalDate.of(2027, 1, 10).atTime(18, 0).atZone(zone).toInstant().toEpochMilli(),
            createdAtEpochMs = 0L, updatedAtEpochMs = 0L
        )
        val snapshot = CalendarAggregator.buildMonthCalendar(
            yearMonth = YearMonth.of(2026, 12),
            monthTransactions = listOf(txDec, txJan),
            categoryById = mapOf(1L to cat),
            selectedDate = LocalDate.of(2027, 1, 10),
            zoneId = zone,
            firstDay = 15
        )
        assertEquals(LocalDate.of(2026, 12, 15), snapshot.periodStart)
        assertEquals(LocalDate.of(2027, 1, 14), snapshot.periodEnd)
        assertEquals(15, snapshot.cycleStartDay)
        assertEquals(LocalDate.of(2027, 1, 10), snapshot.selectedDate)
        assertEquals(6000L, snapshot.monthExpenseMinor)
        assertTrue(snapshot.cells.any { it.date == LocalDate.of(2026, 12, 15) && it.inCurrentMonth })
        assertTrue(snapshot.cells.any { it.date == LocalDate.of(2027, 1, 14) && it.inCurrentMonth })
        assertFalse(snapshot.cells.any { it.date == LocalDate.of(2026, 12, 14) && it.inCurrentMonth })
        assertFalse(snapshot.cells.any { it.date == LocalDate.of(2027, 1, 15) && it.inCurrentMonth })
    }

    @Test
    fun statisticsReportViewModelReactsToMonthStartDayChanges() = runBlocking {
        val observed = mutableListOf<ReportRange>()
        val source = object : StatisticsReportSource {
            override fun observe(range: ReportRange, today: LocalDate, zone: ZoneId): Flow<StatisticsReport> {
                observed += range
                return flowOf(
                    StatisticsReport(
                        range = range,
                        totals = ReportTotals(0L, 0L),
                        averageExpense = 0L,
                        rankings = emptyMap(),
                        points = emptyList(),
                        comparison = ReportComparison(range, range, ReportTotals(0L, 0L), ReportTotals(0L, 0L), emptyMap(), emptyMap())
                    )
                )
            }
            override fun habits(range: ReportRange, zone: ZoneId): Flow<SpendingHabits> = emptyFlow()
        }
        val startDay = MutableStateFlow(1)
        val fixedClock = Clock.fixed(LocalDate.of(2027, 1, 10).atTime(12, 0).atZone(zone).toInstant(), zone)
        val vm = StatisticsReportViewModel(source, SavedStateHandle(), fixedClock, { zone }, startDay)
        assertEquals(LocalDate.of(2027, 1, 1), vm.range.value.start)

        // Changing startDay from 1 to 15 on 2027-01-10 moves current billing month to 2026-12 (12/15 .. 1/15)
        startDay.value = 15
        val updated = vm.range.first { it.firstDay == 15 }
        assertEquals(LocalDate.of(2026, 12, 15), updated.start)
        assertEquals(LocalDate.of(2027, 1, 15), updated.end)
    }

    @Test
    fun heroDailyBarsIncludeCrossMonthDaysWhenFirstDayExceedsOne() {
        val groups = listOf(
            com.foldledger.app.ui.designpreview.PreviewDayGroup(
                dateLabel = "12月20日", weekdayLabel = "周日", dayExpenseMinor = 2500L,
                dayIncomeMinor = 0L, items = emptyList(), dateKey = "2026-12-20"
            ),
            com.foldledger.app.ui.designpreview.PreviewDayGroup(
                dateLabel = "1月10日", weekdayLabel = "周日", dayExpenseMinor = 4200L,
                dayIncomeMinor = 0L, items = emptyList(), dateKey = "2027-01-10"
            )
        )
        val bars = com.foldledger.app.ui.designpreview.redesign.ledgerDays("2026", "12月", groups, firstDay = 15)
        val dates = com.foldledger.app.ui.designpreview.redesign.ledgerDayDates("2026", "12月", firstDay = 15)
        assertEquals(31, bars.size)
        assertEquals(31, dates.size)
        assertEquals(LocalDate.of(2026, 12, 15), dates.first())
        assertEquals(LocalDate.of(2027, 1, 14), dates.last())
        assertEquals(2500L, bars[dates.indexOf(LocalDate.of(2026, 12, 20))])
        assertEquals(4200L, bars[dates.indexOf(LocalDate.of(2027, 1, 10))])
    }
}
