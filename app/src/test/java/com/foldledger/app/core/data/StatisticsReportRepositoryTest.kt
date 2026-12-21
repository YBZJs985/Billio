package com.foldledger.app.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.ReportPeriod
import com.foldledger.app.core.model.ReportRange
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StatisticsReportRepositoryTest {
    private val zone = ZoneOffset.UTC

    @Test
    fun aggregateReportsAlignWithLedgerAndSeparateComparisonCutoff() = runTest {
        withDatabase { db ->
            val expense = category(db, TransactionType.EXPENSE)
            val income = category(db, TransactionType.INCOME)
            db.transactionDao().insertAll(listOf(
                transaction("2026-11-02", 1100, expense),
                transaction("2026-11-28", 6000, expense),
                transaction("2026-12-04", 2000, expense),
                transaction("2026-12-05", 6000, expense),
                transaction("2026-12-04", 9900, expense, counted = false),
                transaction("2026-12-04", 11000, income, type = TransactionType.INCOME)
            ))
            val today = LocalDate.parse("2026-12-04")
            val range = ReportRange.month(java.time.YearMonth.from(today))
            val result = StatisticsReportRepository(db).observe(range, today, zone).first()
            assertEquals(8000L, result.totals.expense)
            assertEquals(11000L, result.totals.income)
            assertEquals(2000L, result.comparison.currentTotals.expense)
            assertEquals(1100L, result.comparison.previousTotals.expense)
            assertEquals(1100L, result.comparison.previousCategories[TransactionType.EXPENSE to expense])
            assertEquals(1, result.points[3].expenseCount)
            assertEquals(1, result.points[3].incomeCount)
            val boundaries = range.bins().map { epoch(it.first) } + epoch(range.end)
            val ledger = LocalLedgerRepository(db, zoneIdProvider = { zone }).observeLedgerMonth(
                boundaries, epoch(result.comparison.previous.start), epoch(result.comparison.previous.end)
            ).first()
            assertEquals(4, ledger.transactions.size)
            assertEquals(8000L, ledger.totals.filter { it.type == TransactionType.EXPENSE }.sumOf { it.totalMinor })
        }
    }

    @Test
    fun importedZeroesRemainVisibleButCannotQualifyAPercentage() = runTest {
        withDatabase { db ->
            val expense = category(db, TransactionType.EXPENSE)
            db.transactionDao().insertAll(listOf("2026-11-02", "2026-12-02").flatMap { day ->
                listOf(1200L, 0L, 0L).map { transaction(day, it, expense, source = TransactionSource.IMPORT) }
            })
            val today = LocalDate.parse("2026-12-04")
            val range = ReportRange.month(java.time.YearMonth.from(today))
            val report = StatisticsReportRepository(db).observe(range, today, zone).first()
            assertEquals(3, report.points[1].expenseCount)
            assertEquals(1, report.comparison.currentSamples[TransactionType.EXPENSE to expense])
            assertEquals(1, report.comparison.previousSamples[TransactionType.EXPENSE to expense])
            assertTrue(!report.comparison.canCompare(TransactionType.EXPENSE))
            assertTrue(!report.comparison.canCompare(TransactionType.EXPENSE, expense))
        }
    }

    @Test
    fun habitsSplitAtExactCentBoundsAndTreatUnknownTimesConservatively() = runTest {
        withDatabase { db ->
            val expense = category(db, TransactionType.EXPENSE)
            db.transactionDao().insertAll(listOf(
                transaction("2026-12-04", 1999, expense, hour = 0),
                transaction("2026-12-04", 2000, expense, hour = 12),
                transaction("2026-12-04", 10000, expense, hour = 14, source = TransactionSource.IMPORT),
                transaction("2026-12-04", 50000, expense, hour = 18),
                transaction("2026-12-04", 200000, expense, hour = 19)
            ))
            val day = LocalDate.parse("2026-12-04")
            val repo = StatisticsReportRepository(db)
            val result = repo.habits(ReportRange(ReportPeriod.CUSTOM, day, day.plusDays(1)), zone).first()
            assertEquals(listOf(1, 1, 1, 1, 1), result.amounts.map { it.entries })
            assertEquals(2, result.hours.single { it.groupId == 34 }.entries)
            assertEquals(5, result.weekdays.single { it.groupId == 44 }.entries)
            assertEquals(200000L, result.largest.first().amountMinor)
            val skipped = LocalDate.parse("2011-12-30")
            assertTrue(repo.habits(ReportRange(ReportPeriod.CUSTOM, skipped, skipped.plusDays(1)),
                ZoneId.of("Pacific/Apia")).first().amounts.isEmpty())
        }
    }

    @Test
    fun periodBoundariesCoverLeapAndCustomRangesWithoutOverlap() {
        val year = ReportRange.year(2024)
        assertEquals(12, year.bins().size)
        val (current, previous) = year.comparison(LocalDate.parse("2024-02-29"))
        assertEquals(LocalDate.parse("2024-03-01"), current.end)
        assertEquals(LocalDate.parse("2023-03-01"), previous.end)
        val range = ReportRange(ReportPeriod.CUSTOM, LocalDate.parse("2023-12-22"), LocalDate.parse("2024-04-09"))
        assertEquals(range.end, range.bins().last().second)
        assertTrue(range.bins().zipWithNext().all { (a, b) -> a.second == b.first })
    }

    private suspend fun withDatabase(test: suspend (FoldLedgerDatabase) -> Unit) {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), FoldLedgerDatabase::class.java
        ).build()
        try { test(db) } finally { db.close() }
    }

    private suspend fun category(db: FoldLedgerDatabase, type: TransactionType): Long =
        db.categoryDao().insert(CategoryEntity(type = type, name = type.name, iconKey = "other",
            colorToken = "yellow", sortOrder = 0, createdAtEpochMs = 0, updatedAtEpochMs = 0))

    private fun epoch(date: LocalDate) = date.atStartOfDay(zone).toInstant().toEpochMilli()

    private fun transaction(
        date: String, amount: Long, category: Long, counted: Boolean = true, hour: Int = 9,
        source: TransactionSource = TransactionSource.MANUAL, type: TransactionType = TransactionType.EXPENSE
    ): TransactionEntity {
        val time = epoch(LocalDate.parse(date)) + hour * 3600000L
        return TransactionEntity(type = type, amountMinor = amount, occurredAtEpochMs = time,
            primaryCategoryId = category, createdAtEpochMs = time, updatedAtEpochMs = time, source = source,
            includeInTotals = counted)
    }
}
