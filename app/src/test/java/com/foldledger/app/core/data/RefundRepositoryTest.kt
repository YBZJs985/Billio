package com.foldledger.app.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.database.FoldLedgerDatabase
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class RefundRepositoryTest {
    private lateinit var db: FoldLedgerDatabase
    private lateinit var ledger: LocalLedgerRepository
    private lateinit var refunds: RefundRepository
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2025, 2, 18)
    private val january = LocalDate.of(2025, 1, 30)
    private val february = LocalDate.of(2025, 2, 3)

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), FoldLedgerDatabase::class.java).build()
        ledger = LocalLedgerRepository(db, { instant(today) }, { zone })
        refunds = RefundRepository(db, { instant(today) }, { zone })
    }

    @After fun close() = db.close()

    @Test fun multipleRefundsAreIdempotentAndRespectOriginalCapacity() = runTest {
        ledger.ensureDefaultCategoriesSeeded()
        val bill = transaction(TransactionType.EXPENSE, 10000, january)
        val first = refunds.record(bill, 3000, january, "部分退款", "first")
        assertEquals(first, refunds.record(bill, 3000, january, "部分退款", "first"))
        val second = refunds.record(bill, 7000, february, "剩余退款", "second")
        assertEquals(0L, refunds.observe(bill).first().available)
        assertTrue(runCatching { refunds.record(bill, 1, february, "", "extra") }.isFailure)
        assertTrue(runCatching { refunds.edit(first, 3001, january, "") }.isFailure)
        assertTrue(runCatching { refunds.edit(first, 3000, january.minusDays(1), "") }.isFailure)
        val category = requireNotNull(db.transactionDao().getById(bill)).primaryCategoryId
        assertTrue(runCatching { ledger.updateTransaction(bill, TransactionType.EXPENSE, 9999, category, null, "", instant(january)) }.isFailure)
        refunds.revoke(second)
        assertEquals(7000L, refunds.observe(bill).first().available)
        assertTrue(requireNotNull(db.transactionDao().getById(second)).isDeleted)
        refunds.record(bill, 7000, february, "替代退款", "third")
        assertTrue(runCatching { ledger.restoreTransaction(second) }.isFailure)
        assertTrue(requireNotNull(db.transactionDao().getById(second)).isDeleted)
    }

    @Test fun importedAndExplicitRefundsShareOneProjectionAndKeepCashDate() = runTest {
        ledger.ensureDefaultCategoriesSeeded()
        val bill = transaction(TransactionType.EXPENSE, 10000, january, TransactionSource.IMPORT)
        val credit = transaction(TransactionType.INCOME, 2500, february, TransactionSource.IMPORT)
        val dao = db.transactionDao()
        val original = requireNotNull(dao.getById(bill))
        dao.update(original.copy(externalRef = "old_bill", extraMetadataJson = """{"source_app":"fixture"}"""))
        dao.update(requireNotNull(dao.getById(credit)).copy(externalRef = "old_refund", extraMetadataJson = """{"source_app":"fixture","refund_of_ref":"old_bill"}"""))
        refunds.record(bill, 1500, february, "", "new")
        val payroll = transaction(TransactionType.INCOME, 50000, february)
        assertEquals(6000L, refunds.observe(bill).first().available)
        assertTrue(runCatching { refunds.bind(bill, credit) }.isFailure)

        val report = StatisticsReportRepository(db)
        val jan = report.observe(ReportRange.month(YearMonth.from(january)), today, zone).first()
        val feb = report.observe(ReportRange.month(YearMonth.from(february)), today, zone).first()
        assertEquals(6000L, jan.totals.expense)
        assertEquals(50000L, feb.totals.income)
        val start = YearMonth.from(february).atDay(1)
        val cash = ledger.observeLedgerMonth(listOf(instant(start), instant(start.plusMonths(1))), instant(january), instant(start)).first()
        assertEquals(4000L, cash.refundMoney)
        assertTrue(payroll !in cash.refundIds)
        assertEquals(50000L, cash.totals.filter { it.type == TransactionType.INCOME }.sumOf { it.totalMinor })
        val januaryStart = YearMonth.from(january).atDay(1)
        val januaryCash = ledger.observeLedgerMonth(listOf(instant(januaryStart), instant(start)), instant(januaryStart.minusMonths(1)), instant(januaryStart)).first()
        assertEquals(10000L, januaryCash.totals.single().totalMinor)
        assertEquals(6000L, januaryCash.netExpense)

        refunds.revoke(credit)
        assertEquals(8500L, refunds.observe(bill).first().available)
        assertTrue(credit in refunds.read().markedIncome.map { it.id })
        refunds.bind(bill, credit)
        assertEquals(6000L, refunds.observe(bill).first().available)
        ledger.softDeleteTransaction(bill)
        assertTrue(refunds.read().refunds.isEmpty())
        ledger.restoreTransaction(bill)
        assertEquals(6000L, refunds.observe(bill).first().available)
    }

    @Test fun consumptionReviewKeepsOneRatingAndUsesRefundedNetAmount() = runTest {
        ledger.ensureDefaultCategoriesSeeded()
        val bill = transaction(TransactionType.EXPENSE, 10000, january)
        val reviews = ConsumptionReviewRepository(db)
        reviews.save(bill, ReviewMood.NEUTRAL, "")
        reviews.save(bill, ReviewMood.RECONSIDER, "合成原因")
        refunds.record(bill, 3000, february, "", "review-credit")
        val year = reviews.within(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1), zone)
        assertEquals(1, year.reviews.size)
        assertEquals(7000L, year.reconsideredMinor)
        val dao = db.transactionDao()
        val expense = requireNotNull(dao.getById(bill))
        dao.update(expense.copy(includeInTotals = false))
        val excluded = reviews.within(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1), zone)
        assertEquals(1, excluded.reviews.size)
        assertEquals(0L, excluded.reconsideredMinor)
        dao.update(expense)
        ledger.softDeleteTransaction(bill)
        assertTrue(reviews.within(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1), zone).reviews.isEmpty())
        ledger.restoreTransaction(bill)
        assertEquals("合成原因", reviews.observeBill(bill).first()?.review?.reason)
        reviews.remove(bill)
        assertEquals(null, reviews.observeBill(bill).first()?.review)
    }

    @Test fun annualReportUsesRefundNetForOriginalYearAndActualRefundForArrivalYear() = runTest {
        ledger.ensureDefaultCategoriesSeeded()
        val oldPurchase = transaction(TransactionType.EXPENSE, 10000, LocalDate.of(2024, 12, 20))
        refunds.record(oldPurchase, 3200, january, "", "annual-cross-year")
        transaction(TransactionType.EXPENSE, 8100, february)
        transaction(TransactionType.EXPENSE, 9100, today.plusDays(1))
        val preferences = PreferencesRepository(ApplicationProvider.getApplicationContext<Context>())
        val repository = AnnualReportRepository(db, preferences)
        val previous = repository.observe(2024, today, zone).first()
        assertEquals(6800L, previous.ledger.totals.expense)
        assertEquals(0L, previous.history.cashRefunds)
        val current = repository.observe(2025, today, zone).first()
        assertEquals(8100L, current.ledger.totals.expense)
        assertEquals(8100L, current.ledger.points.sumOf { it.expense })
        assertEquals(8100L, current.history.grossCashExpense)
        assertEquals(3200L, current.history.cashRefunds)
        assertEquals(0L, current.ledger.totals.income)
        assertEquals(today, current.through)
        assertTrue(!repository.observe(2023, today, zone).first().hasData)
    }

    private fun instant(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()

    private suspend fun transaction(type: TransactionType, amount: Long, day: LocalDate,
        source: TransactionSource = TransactionSource.MANUAL): Long {
        val category = db.categoryDao().getAllOnce().first { it.type == type && it.parentId == null }
        return ledger.recordTransaction(type, amount, category.id, null, "合成样例", instant(day), source)
    }
}
