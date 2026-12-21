package com.foldledger.app.ui

import com.foldledger.app.core.data.autoaccounting.PaymentSource
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.LedgerDataMapper
import com.foldledger.app.core.model.ReportPeriod
import com.foldledger.app.core.model.ReportPoint
import com.foldledger.app.core.model.ReportRange
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.autoaccounting.inboxPayment
import com.foldledger.app.ui.designpreview.redesign.categoryColumns
import com.foldledger.app.ui.settings.DailyDelivery
import com.foldledger.app.ui.settings.dailyDelivery
import com.foldledger.app.ui.statistics.hasTrendData
import com.foldledger.app.ui.statistics.overviewSpan
import com.foldledger.app.ui.statistics.legendShares
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsabilityRegressionTest {
    private val date = LocalDate.of(2026, 12, 19)
    private val payment = PendingAutoRecordEntity(
        sourcePackage = PaymentSource.MERCHANT_APP.packageName, ruleId = "merchant-app-receipt",
        detectedType = TransactionType.EXPENSE, amountMinor = 2860, merchant = "京东",
        suggestedNote = "", dedupKey = "synthetic",
        detectedAtEpochMs = Instant.parse("2026-12-18T17:05:00Z").toEpochMilli(), updatedAtEpochMs = 0
    )

    @Test fun merchantIsNotRepeatedAndDetectionTimeUsesLocalDay() {
        val item = payment.inboxPayment(ZoneId.of("Asia/Shanghai"))
        assertEquals("京东", item.title)
        assertEquals("12/19 01:05", item.detail)
        assertEquals("12/18 17:05", payment.inboxPayment(ZoneOffset.UTC).detail)
        assertEquals("¥28.60", item.amount)
    }

    @Test fun customNoteStillShowsOriginalMerchantAndDoesNotReplaceIt() {
        val item = payment.copy(suggestedNote = "早餐").inboxPayment(ZoneOffset.UTC)
        assertEquals("早餐", item.title)
        assertEquals("京东 · 12/18 17:05", item.detail)
    }

    @Test fun missingAmountIsNotPresentedAsFreeOrAsIncome() {
        for (kind in TransactionType.entries) {
            val missing = payment.copy(amountMinor = 0, detectedType = kind)
            assertEquals("待补金额", missing.inboxPayment(ZoneOffset.UTC).amount)
        }
    }

    @Test fun incomeRetainsSignAndCentsAndUnknownTimeDoesNotShow1970() {
        val item = payment.copy(
            sourcePackage = PaymentSource.BANK_CARD.packageName, amountMinor = 987654321,
            detectedType = TransactionType.INCOME, merchant = null, detectedAtEpochMs = 0
        ).inboxPayment(ZoneOffset.UTC)
        assertEquals("+¥9,876,543.21", item.amount)
        assertEquals("银行卡", item.detail)
        assertEquals("收入", item.title)
    }

    @Test fun recurringMerchantIsDistinguishableEvenOnNarrowScreens() {
        val first = payment.copy(sourcePackage = PaymentSource.WECHAT.packageName)
        val second = first.copy(detectedAtEpochMs = first.detectedAtEpochMs + 60000L)
        assertEquals("微信 12/18 17:05", first.inboxPayment(ZoneOffset.UTC).compactDetail)
        assertEquals("微信 12/18 17:06", second.inboxPayment(ZoneOffset.UTC).compactDetail)
    }

    @Test fun notificationSwitchAndDeliveryAreDifferentStates() {
        for (app in listOf(true, false)) for (channel in listOf(true, false)) {
            assertEquals(DailyDelivery.OFF, dailyDelivery(false, app, channel))
        }
        assertEquals(DailyDelivery.APP_BLOCKED, dailyDelivery(true, false, false))
        assertEquals(DailyDelivery.APP_BLOCKED, dailyDelivery(true, false, true))
        assertEquals(DailyDelivery.CHANNEL_BLOCKED, dailyDelivery(true, true, false))
        assertEquals(DailyDelivery.SCHEDULED, dailyDelivery(true, true, true))
    }

    @Test fun trendChoosesLatestRecordOfTheSelectedKindAndCombinesYearly() {
        val earlier = ReportPoint(date, date.plusDays(1), 0, 700, 0, 1)
        val later = ReportPoint(date.plusDays(1), date.plusDays(2), 1800, 0, 1, 0)
        val points = listOf(earlier, later)
        assertEquals(0, points.indexOfLast { it.hasTrendData(ReportPeriod.MONTH, TransactionType.INCOME) })
        assertEquals(1, points.indexOfLast { it.hasTrendData(ReportPeriod.CUSTOM, TransactionType.EXPENSE) })
        assertTrue(later.hasTrendData(ReportPeriod.YEAR, TransactionType.INCOME))
        assertFalse(earlier.hasTrendData(ReportPeriod.MONTH, TransactionType.EXPENSE))
    }

    @Test fun emptyBinsAreDifferentFromANetZeroPayment() {
        val empty = ReportPoint(date, date.plusDays(1), 0, 0, 0, 0)
        assertFalse(empty.hasTrendData(ReportPeriod.YEAR, TransactionType.EXPENSE))
        assertTrue(empty.copy(expenseCount = 1).hasTrendData(ReportPeriod.MONTH, TransactionType.EXPENSE))
    }

    @Test fun reportDatesUseTheInclusiveLastDayAndRetainYearsForCustomRanges() {
        val month = ReportRange.month(YearMonth.of(2026, 12))
        assertEquals("12月1日 – 12月31日", overviewSpan(month, false))
        assertEquals("12月1日 至今", overviewSpan(month.comparison(date).first, true))
        val custom = ReportRange(ReportPeriod.CUSTOM, date, LocalDate.of(2027, 1, 3))
        assertEquals("2026-12-19 – 2027-01-02", overviewSpan(custom, false))
    }

    @Test fun balancedCategoryRowsRespectAvailableWidthAndDoNotAddScroll() {
        assertEquals(5, categoryColumns(10, 6))
        assertEquals(5, categoryColumns(10, 7))
        assertEquals(6, categoryColumns(11, 6))
        assertEquals(4, categoryColumns(10, 4))
        for (n in 1..80) for (capacity in 1..8) {
            val columns = categoryColumns(n, capacity)
            assertTrue(columns in 1..capacity)
            assertEquals((n + capacity - 1) / capacity, (n + columns - 1) / columns)
        }
    }

    @Test fun homeAndStatsGroupAndRoundTheSameExpenseBreakdown() {
        val amounts = listOf(45490L, 22550L, 9520L, 8660L, 7900L, 6860L, 6640L, 4400L, 3380L)
        val transactions = amounts.mapIndexed { i, value ->
            TransactionEntity(type = TransactionType.EXPENSE, amountMinor = value, primaryCategoryId = i + 1L,
                occurredAtEpochMs = 0, createdAtEpochMs = 0, updatedAtEpochMs = 0)
        }
        val excluded = transactions.first().copy(amountMinor = 99_999L, includeInTotals = false)
        val shown = LedgerDataMapper.buildExpenseBreakdown(transactions + excluded, emptyMap())
        val byCategory = shown.map { it.amountMinor }
        assertEquals(amounts.take(5) + amounts.drop(5).sum(), byCategory)
        assertEquals(listOf("39.4%", "19.5%", "8.3%", "7.5%", "6.9%", "18.4%"), legendShares(byCategory))
    }

    @Test fun legendNeverTruncatesSmallButRealCategoriesToZero() {
        assertEquals(listOf("39.4%", "60.6%"), legendShares(listOf(45490L, 69910L)))
        assertEquals("<0.1%", legendShares(listOf(99999999L, 1L)).last())
    }
}
