package com.foldledger.app.core.data.cost

import com.foldledger.app.core.data.subscriptions.SubscriptionCycle
import com.foldledger.app.core.database.entity.CostNecessity
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class RunwayEngineTest {
    private val today = LocalDate.of(2026, 12, 9)
    private val rows = (1L..60L).map { day ->
        RunwayExpense(today.minusDays(day), 10_000, CostNecessity.ESSENTIAL)
    } + (1L..30L).map { day ->
        RunwayExpense(today.minusDays(day), 6_000, CostNecessity.DISCRETIONARY)
    }

    private fun forecast(funds: Long?, plans: List<RunwaySchedule> = emptyList(),
        reserve: Long = 0, income: RunwayDatedAmount? = null, missing: Boolean = false,
        history: RunwayHistory = RunwayEngine.history(today, rows)) = RunwayEngine.calculate(today, history,
        RunwayEngine.payments(today, plans), RunwaySettings(funds, reserve, income = income), missing)

    @Test fun usesWholeDaysAndSharedScaleForAllModes() {
        val results = forecast(1_500_000)
        assertEquals(12_100L, results[RunwayMode.SAVE]?.daily)
        assertEquals(13_000L, results[RunwayMode.CURRENT]?.daily)
        assertEquals(13_750L, results[RunwayMode.EASY]?.daily)
        assertTrue(results.getValue(RunwayMode.SAVE).days!! > results.getValue(RunwayMode.EASY).days!!)
        assertEquals(180, RunwayEngine.scale(results.values))
    }

    @Test fun fundsMinusReserveIsIndependentAndNeverNegative() {
        assertEquals(RunwayStatus.UNSET, forecast(null).getValue(RunwayMode.CURRENT).status)
        val zero = forecast(500, reserve = 700).getValue(RunwayMode.CURRENT)
        assertEquals(RunwayStatus.NO_FUNDS, zero.status)
        assertEquals(0L, zero.available)
        assertEquals(0, zero.days)
        val large = forecast(Long.MAX_VALUE, reserve = 1).getValue(RunwayMode.CURRENT)
        assertEquals(RunwayStatus.HORIZON, large.status)
        assertEquals(Long.MAX_VALUE - 1, large.available)
    }

    @Test fun lowCoverageAndMissingPlanDoNotProduceDays() {
        val short = RunwayEngine.history(today, rows.filter { it.day > today.minusDays(6) })
        val unsampled = forecast(100_000, history = short).getValue(RunwayMode.CURRENT)
        assertEquals(RunwayStatus.INSUFFICIENT, unsampled.status)
        assertNull(unsampled.days)
        assertEquals(RunwayStatus.MISSING_PLAN, forecast(100_000, missing = true).getValue(RunwayMode.CURRENT).status)
        val gap = RunwayEngine.history(today, rows.filter { it.day < today.minusDays(17) })
        assertFalse(gap.sufficient)
    }

    @Test fun paymentDayTriggersGapBeforeSameDayIncome() {
        val rent = RunwaySchedule("rent", "房租", 30_000, today.plusDays(2), PaymentKind.FIXED)
        val results = forecast(68_999, listOf(rent), income = RunwayDatedAmount(30_000, today.plusDays(2).toEpochDay()))
        val gap = results.getValue(RunwayMode.CURRENT)
        assertEquals(2, gap.days)
        assertEquals(1L, gap.shortfall)
        assertTrue(gap.dueAtGap)
        val enough = forecast(69_000, listOf(rent)).getValue(RunwayMode.CURRENT)
        assertEquals(3, enough.days)
        val earlier = forecast(68_999, listOf(rent), income = RunwayDatedAmount(30_000, today.plusDays(1).toEpochDay()))
        assertTrue(earlier.getValue(RunwayMode.CURRENT).days!! > 2)
    }

    @Test fun billedRenewalIsUniqueAndEndOfMonthAnchorReturns() {
        val start = LocalDate.of(2027, 1, 1)
        val january = LocalDate.of(2027, 1, 31)
        val sub = RunwaySchedule("sub:1", "会员", 1_500, january, PaymentKind.SUBSCRIPTION,
            cycle = SubscriptionCycle.MONTH, handled = setOf(january))
        val payments = RunwayEngine.payments(start, listOf(sub, sub))
        assertEquals(LocalDate.of(2027, 2, 28), payments[0].day)
        assertEquals(LocalDate.of(2027, 3, 31), payments[1].day)
        assertEquals(1, payments.count { it.day == LocalDate.of(2027, 2, 28) })
    }

    @Test fun overdueKnownInstallmentDoesNotCreateUnconfirmedBacklog() {
        val start = LocalDate.of(2027, 4, 30)
        val date = LocalDate.of(2027, 1, 31)
        val plan = RunwaySchedule("rent", "房租", 30_000, date, PaymentKind.FIXED, cycle = SubscriptionCycle.MONTH)
        val payments = RunwayEngine.payments(start, listOf(plan))
        assertEquals(start, payments[0].day)
        assertEquals(date, payments[0].original)
        assertEquals(LocalDate.of(2027, 5, 31), payments[1].day)
    }

    @Test fun largeSameDayPaymentsDoNotWrap() {
        val first = RunwaySchedule("1", "付款 1", Long.MAX_VALUE, today, PaymentKind.ONE_OFF)
        val second = first.copy(source = "2", title = "付款 2")
        val result = forecast(Long.MAX_VALUE, listOf(first, second)).getValue(RunwayMode.CURRENT)
        assertEquals(0, result.days)
        assertEquals(Long.MAX_VALUE, result.shortfall)
    }
}
