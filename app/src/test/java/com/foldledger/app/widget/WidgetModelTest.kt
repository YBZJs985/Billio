package com.foldledger.app.widget

import com.foldledger.app.core.model.TransactionType
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class WidgetModelTest {
    @Test fun sizing() {
        Shape.entries.forEach { assertEquals(it, shapeFor(it.width, it.height)) }
        assertEquals(Shape.RAIL, shapeFor(57, 262))
        assertEquals(Shape.COLUMN, shapeFor(145, 287))
        assertEquals(Shape.WIDE, shapeFor(258, 51))
    }
    @Test fun launcherPaddingLeavesRoomForTheCorrectVariant() {
        val shapes = listOf(Shape.SQUARE, Shape.WIDE, Shape.PANEL)
        fun fitting(w: Int, h: Int) = shapes.filter {
            val (minWidth, minHeight) = it.breakpoint()
            minWidth <= w && minHeight <= h
        }.maxByOrNull { it.breakpoint().let { (x, y) -> x * y } }
        assertEquals(Shape.WIDE, fitting(322 - 16, 62 - 16))
        assertEquals(Shape.PANEL, fitting(322 - 16, 143 - 16))
        assertEquals(Shape.SQUARE, fitting(140 - 16, 130 - 16))
        assertEquals(Shape.WIDE, shapeFor(250, 40))
    }
    @Test fun preferences() {
        assertTrue(Style.decode(null).hidden)
        assertTrue(Style.decode("old").hidden)
        val s = Style(Period.YEAR, Metric.NET, Metric.COUNT, Palette.GOLD, false, true)
        assertEquals(s, Style.decode(s.encode()))
    }
    @Test fun money() {
        val data = Totals(120125, 20, 4)
        assertEquals("-¥1,201.05", data.display(Metric.NET, false))
        assertEquals("••••", data.display(Metric.EARN, true))
        assertEquals("4 笔", data.display(Metric.COUNT, true))
    }
    @Test fun boundaries() {
        val zone = ZoneId.of("America/New_York")
        val (start, end) = Period.DAY.bounds(LocalDate.of(2024, 3, 10), zone)
        assertEquals(23 * 3600000L, end - start)
        val leap = LocalDate.of(2024, 2, 29)
        assertEquals(LocalDate.of(2024, 3, 1).atStartOfDay(zone).toInstant().toEpochMilli(), Period.MONTH.bounds(leap, zone).second)
        assertEquals(LocalDate.of(2024, 2, 26).atStartOfDay(zone).toInstant().toEpochMilli(), Period.WEEK.bounds(leap, zone).first)
    }
    @Test fun pendingBadges() {
        Shape.entries.forEach {
            assertNull(pendingLabel(0, true, it))
            assertNull(pendingLabel(2, false, it))
            assertTrue(pendingLabel(3, true, it)!!.contains("3"))
        }
        assertEquals("99+", pendingLabel(121, true, Shape.SHORT))
    }
    @Test fun migrateLegacyAndKeepIndependentActions() {
        val old = Style.decode("MONTH|SPEND|NET|PAPER|false|true|true")
        assertEquals(Quick.IN, old.primary)
        assertEquals(Quick.OUT, old.secondary)
        assertEquals(Period.MONTH, old.period2)
        val custom = old.actions(Quick.ASSETS, Quick.TRANSFER).copy(first = Metric.ACCOUNT,
            second = Metric.ACCOUNT, account = 10L, account2 = 11L, period2 = Period.WEEK)
        assertEquals(custom, Style.decode(custom.encode()))
        assertTrue(Style.decode("DAY|SPEND|NET|GOLD|false|true|true|UNKNOWN").hidden)
    }

    @Test fun customMetricsRoundAndMaskCorrectly() {
        val data = Totals(1001, 2000, 4, 3, 2)
        assertEquals("¥5.01", data.display(Metric.DAILY, false))
        assertEquals("¥3.34", data.display(Metric.AVERAGE, false))
        assertEquals("50.0%", data.display(Metric.RATE, false))
        assertEquals("1 笔", data.display(Metric.IN_COUNT, true))
        assertEquals("3 笔", data.display(Metric.OUT_COUNT, true))
        assertEquals("—", Totals(0,0,0).display(Metric.RATE, false))
        assertEquals("—", Totals(0,0,0).display(Metric.AVERAGE, false))
        Metric.entries.filterNot { it.publicCount }.forEach { assertEquals("••••", data.display(it, true)) }
    }

    @Test fun presetsKeepPrivacyAndHaveUniqueDestinations() {
        assertEquals(Quick.entries.size, Quick.entries.map { it.action }.distinct().size)
        val choices = presets(Style(hidden = true, showPending = false))
        assertEquals(9, choices.size)
        choices.forEach { (_, value) ->
            assertTrue(value.hidden)
            assertFalse(value.showPending)
            assertNotEquals(value.primary, value.secondary)
            assertEquals(value, Style.decode(value.encode()))
        }
        assertEquals(Quick.TRANSFER, widgetDestination(Quick.TRANSFER.action))
        assertNull(widgetDestination(Quick.QUEUE.action))
        assertNull(widgetDestination(Quick.DAILY.action))
        assertNull(widgetDestination("unknown"))
    }

    @Test fun informationOnlyAndLegacyStyles() {
        val old = Style(hidden = false, reverse = true, account = 7, account2 = 8)
        assertEquals(old, Style.decode(old.encode().substringBeforeLast('|')))
        val info = presets(old).first { it.first == "支出预算" }.second
        assertEquals(info, Style.decode(info.encode()))
        assertFalse(info.showActions)
        assertFalse(info.hidden)
        assertEquals(Metric.BUDGET_LEFT, info.first)
        assertEquals(Metric.BUDGET_DAILY, info.second)
        assertTrue(Shape.entries.all { info.slots(it) > 0 })
        assertEquals(2, info.slots(Shape.SQUARE))
        assertEquals(Quick.BUDGET, widgetDestination(Quick.BUDGET.action))
        assertFalse(info.first.needsAssets || info.second.periodBased)
    }

    @Test fun budgetUsesRealCycleBalancesAndHidesOverrun() {
        val today = java.time.LocalDate.of(2026, 2, 27)
        val budget = com.foldledger.app.core.data.MonthlyBudget(10000, 31)
        val period = budget.period(today, 3000)
        val money = com.foldledger.app.core.model.MoneyFormatter.formatDisplay(7000)
        assertEquals("剩余预算" to money, budgetStat(Metric.BUDGET_LEFT, period, false))
        assertEquals("每日可用" to money, budgetStat(Metric.BUDGET_DAILY, period, false))
        val over = budget.period(today, 17000)
        assertEquals("已超支" to money, budgetStat(Metric.BUDGET_LEFT, over, false))
        assertEquals("剩余预算" to "••••", budgetStat(Metric.BUDGET_LEFT, over, true))
        assertEquals("未设置", budgetStat(Metric.BUDGET_DAILY, budget.copy(amount = 0).period(today), false).second)
        assertEquals("—", budgetStat(Metric.BUDGET_LEFT, null, false).second)
    }

    @Test fun actions() {
        assertEquals(TransactionType.INCOME, widgetEntryType(INCOME))
        assertEquals(TransactionType.EXPENSE, widgetEntryType(EXPENSE))
        assertNull(widgetEntryType("unexpected"))
    }
}
