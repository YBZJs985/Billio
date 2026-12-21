package com.foldledger.app.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.model.TransactionType.EXPENSE
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class MonthlyBudgetTest {
    @Test fun usagePercentageKeepsOverspendAndNeverRoundsUpToFull() {
        val today = LocalDate.of(2028, 2, 29)
        val budget = MonthlyBudget(12000)
        assertEquals("0%", MonthlyBudget().period(today).usageLabel)
        assertEquals("<0.1%", budget.period(today, 1).usageLabel)
        assertEquals("42.5%", budget.period(today, 5100).usageLabel)
        assertEquals("99.9%", budget.period(today, 11999).usageLabel)
        assertEquals("100%", budget.period(today, 12000).usageLabel)
        assertEquals("125%", budget.period(today, 15000).usageLabel)
        assertEquals("100%", MonthlyBudget(Long.MAX_VALUE).period(today, Long.MAX_VALUE).usageLabel)
    }

    @Test fun monthEndNeverDriftsAndTodayIsIncluded() {
        val today = LocalDate.of(2028, 2, 29)
        val normal = MonthlyBudget(30000).period(today, 15000)
        assertEquals(today.withDayOfMonth(1), normal.start)
        assertEquals(1L, normal.daysLeft)
        assertEquals(15000L, normal.daily)
        val payday = MonthlyBudget(30000, 31)
        assertEquals(today, payday.period(today).start)
        assertEquals(LocalDate.of(2028, 3, 31), payday.period(today).next)
        assertEquals(LocalDate.of(2027, 2, 28), payday.period(today.minusYears(1)).start)
        assertEquals(LocalDate.of(2027, 12, 31), payday.period(LocalDate.of(2028, 1, 1)).start)
        assertEquals(0L, payday.period(today, 35000).daily)
        assertEquals(-5000L, payday.period(today, 35000).balance)
        assertEquals(967L, payday.period(today).daily)
    }

    @Test fun salaryCycleUsesCountedBudgetExpensesNetOfRefunds() = runBlocking {
        val zone = ZoneId.of("Asia/Shanghai")
        val today = LocalDate.of(2026, 3, 5)
        fun noon(date: LocalDate) = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), FoldLedgerDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val ledger = LocalLedgerRepository(db)
            ledger.ensureDefaultCategoriesSeeded()
            val id = db.categoryDao().getAllOnce().first { it.name == "餐饮" }.id
            suspend fun bill(date: LocalDate) = ledger.recordTransaction(EXPENSE, 2800, id, null, "麦当劳", noon(date))
            val original = bill(LocalDate.of(2026, 2, 15))
            bill(LocalDate.of(2026, 2, 14))
            bill(today.plusDays(1))
            ledger.softDeleteTransaction(bill(today))
            val excluded = requireNotNull(db.transactionDao().getById(bill(today)))
            db.transactionDao().update(excluded.copy(includeInBudget = false))
            val budget = MonthlyBudget(10000, 15)
            assertEquals(2800L, budget.observe(db, today, zone).first().spent)
            RefundRepository(db, { noon(today) }, { zone }).record(original, 800, today, "退差价", "synthetic")
            val period = budget.observe(db, today, zone).first()
            assertEquals(2000L, period.spent)
            assertEquals(10L, period.daysLeft)
            assertEquals(800L, period.daily)
        } finally { db.close() }
    }
}
