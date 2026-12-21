package com.foldledger.app.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.ConsumptionTimeProfile
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.ReportRange
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class InsightOverviewRepositoryTest {
    private val today = LocalDate.of(2025, 2, 16)
    private val zone = ZoneOffset.UTC
    private fun at(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()
    private lateinit var db: FoldLedgerDatabase
    private lateinit var ledger: LocalLedgerRepository
    private lateinit var refunds: RefundRepository
    private lateinit var overview: InsightOverviewRepository

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), FoldLedgerDatabase::class.java).build()
        ledger = LocalLedgerRepository(db, { at(today) }, { zone })
        refunds = RefundRepository(db, { at(today) }, { zone })
        overview = InsightOverviewRepository(db)
    }

    @After fun close() = db.close()

    private suspend fun purchase(minor: Long, day: LocalDate = today): Long {
        val category = db.categoryDao().getAllOnce().first { it.type == TransactionType.EXPENSE && it.parentId == null }
        return ledger.recordTransaction(TransactionType.EXPENSE, minor, category.id, null, "", at(day), TransactionSource.MANUAL)
    }

    @Test fun annualNetFollowsOriginalDateWhileReceiptAndWorkTimeUseTheirOwnPeriods() = runTest {
        ledger.ensureDefaultCategoriesSeeded()
        val profile = ConsumptionTimeProfile(monthlyIncomeMinor = 480000L, workDays = 20, dailyMinutes = 480)
        db.consumptionTimeDao().save(profile)
        val before = purchase(10000, today.minusMonths(1))
        val current = purchase(7600)
        refunds.record(before, 2750, today, "上月购买", "old")
        refunds.record(current, 100, today, "本月购买", "new")
        purchase(3000, today.plusDays(1))
        val ignored = purchase(9999)
        val dao = db.transactionDao()
        dao.update(requireNotNull(dao.getById(ignored)).copy(includeInTotals = false))
        val actual = overview.observe(today, zone).first()
        assertEquals(listOf(7250L, 7500L), actual.monthlyNet)
        assertEquals(14750L, actual.yearNet)
        assertEquals(2850L, actual.monthlyRefunds)
        assertEquals(2, actual.refundCount)
        val report = ConsumptionTimeRepository(db).report(ReportRange.month(YearMonth.from(today)), today, zone).first()
        assertEquals(10500L, report.totals.expense)
        assertEquals(profile.minutesFor(report.totals.expense), actual.workMinutes)
        ledger.softDeleteTransaction(current)
        val revised = overview.observe(today, zone).first()
        assertEquals(7250L, revised.yearNet)
        assertEquals(2850L, revised.monthlyRefunds)
        assertEquals(1, overview.receipts(zone, null).first().rows.count { it.originalId == null })
    }

    @Test fun emptyAmountsAndExtremeValuesNeverWrapOrInventHours() = runTest {
        ledger.ensureDefaultCategoriesSeeded()
        val empty = overview.observe(today, zone).first()
        assertEquals(listOf(0L, 0L), empty.monthlyNet)
        assertNull(empty.workMinutes)
        assertEquals(0L, empty.monthlyRefunds)
        assertTrue(overview.receipts(zone, null).first().rows.isEmpty())
        purchase(Long.MAX_VALUE)
        purchase(5L)
        val large = overview.observe(today, zone).first()
        assertEquals(Long.MAX_VALUE, large.yearNet)
        assertNull(large.workMinutes)
    }

    @Test fun refundPagingDoesNotLoseSameDayEntriesOrCountExcludedCredits() = runTest {
        ledger.ensureDefaultCategoriesSeeded()
        val bill = purchase(1000)
        val keys = (1..41).map { refunds.record(bill, 5, today, "", "receipt-$it") }
        val dao = db.transactionDao()
        dao.update(requireNotNull(dao.getById(keys.last())).copy(includeInTotals = false))
        val first = overview.receipts(zone, null).first()
        assertEquals(40, first.count)
        assertEquals(200L, first.total)
        assertEquals(40, first.rows.size)
        val last = overview.receipts(zone, requireNotNull(first.next)).first()
        assertEquals(keys.reversed(), (first.rows + last.rows).map { it.creditId })
        assertNull(last.next)
        val summary = overview.observe(today, zone).first()
        assertEquals(first.total, summary.monthlyRefunds)
        assertEquals(800L, summary.yearNet)
    }

    @Test fun localMidnightShiftsAnnualBoundaries() = runTest {
        ledger.ensureDefaultCategoriesSeeded()
        purchase(1200L, LocalDate.of(2025, 1, 1))
        assertEquals(1200L, overview.observe(today, zone).first().yearNet)
        assertEquals(0L, overview.observe(today, ZoneOffset.ofHours(-8)).first().yearNet)
    }

    @Test fun receiptCursorMatchesFullProjectionAcrossBadMetadataAndDetachedCredits() = runTest {
        ledger.ensureDefaultCategoriesSeeded()
        val dao = db.transactionDao()
        val original = purchase(50000)
        dao.update(requireNotNull(dao.getById(original)).copy(
            source = TransactionSource.IMPORT, externalRef = "bill", note = "原单",
            extraMetadataJson = """{"source_app":"fixture"}"""
        ))
        val income = db.categoryDao().getAllOnce().first { it.type == TransactionType.INCOME && it.parentId == null }
        val credit = TransactionEntity(
            type = TransactionType.INCOME, amountMinor = 10, occurredAtEpochMs = at(today),
            primaryCategoryId = income.id, source = TransactionSource.IMPORT,
            extraMetadataJson = """{"source_app":"fixture","refund_of_ref":"bill"}""",
            createdAtEpochMs = at(today), updatedAtEpochMs = at(today)
        )
        val ids = dao.insertAll(List(42) { credit.copy(externalRef = "credit-$it") })
        refunds.revoke(ids.last())
        val manual = refunds.record(original, 100, today, "手动", "receipt")
        ledger.softDeleteTransaction(ids[1])
        dao.insert(credit.copy(includeInTotals = false))
        dao.insert(credit.copy(currencyCode = "USD"))
        // An entire SQL batch can contain false positives from metadata LIKE matching.
        dao.insertAll(List(43) { credit.copy(extraMetadataJson = """{"refund_of_ref":"  "}""") })
        dao.insert(credit.copy(extraMetadataJson = """{"refund_of_ref":"""))
        val reference = refunds.read()
        val first = overview.receipts(zone, null).first()
        val second = overview.receipts(zone, requireNotNull(first.next)).first()
        val combined = first.rows + second.rows
        assertEquals(40, first.rows.size)
        assertEquals(2, second.rows.size)
        assertNull(second.next)
        assertEquals(reference.markedIncome.map { it.id }.sortedDescending(), combined.map { it.creditId })
        assertEquals(reference.markedIncome.sumOf { it.amountMinor }, first.total)
        assertEquals(first.total, second.total)
        assertEquals(reference.markedIncome.size, first.count)
        assertNull(combined.single { it.creditId == ids.last() }.originalId)
        assertEquals(original, combined.single { it.creditId == manual }.originalId)
        assertEquals("原单", combined.single { it.creditId == ids.first() }.title)
        ledger.softDeleteTransaction(original)
        val detached = overview.receipts(zone, null).first()
        assertEquals(first.total, detached.total)
        assertTrue(detached.rows.all { it.originalId == null })
    }

    @Test fun explicitReceiptTotalsSaturateWhenSqlSumWouldOverflow() = runTest {
        ledger.ensureDefaultCategoriesSeeded()
        refunds.record(purchase(Long.MAX_VALUE), Long.MAX_VALUE, today, "", "huge")
        refunds.record(purchase(10), 10, today, "", "extra")
        val page = overview.receipts(zone, null).first()
        assertEquals(2, page.count)
        assertEquals(Long.MAX_VALUE, page.total)
    }
}
