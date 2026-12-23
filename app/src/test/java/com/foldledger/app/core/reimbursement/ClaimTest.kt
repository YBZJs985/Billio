package com.foldledger.app.core.reimbursement

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.ai.*
import com.foldledger.app.core.data.*
import com.foldledger.app.core.data.assets.AssetAccountRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.AssetAccountKind
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.*

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class ClaimTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), FoldLedgerDatabase::class.java)
        .allowMainThreadQueries().addCallback(FoldLedgerDatabase.ForeignKeyEnableCallback).build()
    private val day = LocalDate.of(2026, 1, 20)
    private val zone = ZoneOffset.UTC
    private val now = day.atTime(9, 0).toInstant(zone).toEpochMilli()
    private val ledger = LocalLedgerRepository(db, { now }, { zone })
    private val assets = AssetAccountRepository(db) { now }
    private val repo = ClaimRepository(db) { now + 35L * 86400000 }
    private var bank = 0L
    private var cat = 0L
    private var project = 0L
    @Before fun prepare() = kotlinx.coroutines.runBlocking {
        ledger.ensureDefaultCategoriesSeeded()
        cat = db.categoryDao().getAllOnce().first { it.name == "餐饮" }.id
        bank = assets.createAccount("招商银行", AssetAccountKind.BANK_CARD, 200000)
        project = repo.project(ClaimProject(name = "12月短片", pinned = true, target = "制片组"))
    }
    @After fun close() = db.close()
    private suspend fun create(amount: Long, offset: Long = 0L): Long {
        val id = ledger.recordTransaction(TransactionType.EXPENSE, amount, cat, null, "盒饭\t外卖\n饭", now + offset)
        assets.bindTransaction(id, bank)
        return id
    }
    private suspend fun budget(date: LocalDate = day) = MonthlyBudget(500000).observe(db, date, zone).first().spent
    private suspend fun balance() = assets.snapshot().accounts.single().currentBalanceMinor

    @Test fun settledProjectLeavesOngoingAndCanBeClosedWithoutLosingPayment() = runTest {
        repo.mark(listOf(create(1500)), project)
        assertEquals(1, repo.snapshot().ongoingCount)
        repo.change(repo.backup().claims, SUBMITTED)
        repo.settle(repo.snapshot().lines, bank)
        val before = repo.snapshot()
        assertEquals(0, before.ongoingCount)
        repo.project(before.active.single().copy(archived = true))
        val after = repo.snapshot()
        assertTrue(after.active.isEmpty())
        assertNull(after.pinned)
        assertEquals(before.data.claims, after.data.claims)
        assertEquals(before.data.batches, after.data.batches)
        repo.project(after.data.projects.single().copy(archived = false))
        repo.mark(listOf(create(2500, 100)), project)
        assertEquals(1, repo.snapshot().ongoingCount)
    }

    @Test fun paidNeverBecomesIncomeAndSwitchDoesNotChangeBill() = runTest {
        val id = create(50000)
        val original = db.transactionDao().getById(id)
        repo.mark(listOf(id), project)
        assertEquals(150000L, balance())
        assertEquals(0L, budget())
        assertEquals(150000L, assets.snapshot().netWorthMinor)
        repo.settings { it.copy(netWorth = true, personal = true) }
        assertEquals(200000L, assets.snapshot().netWorthMinor)
        assertEquals(50000L, budget())
        repo.change(repo.backup().claims, SUBMITTED)
        repo.settings { it.copy(personal = false) }
        assertEquals(0L, budget())
        repo.settings { it.copy(personal = true) }
        repo.settle(repo.snapshot().lines, bank)
        assertEquals(0L, budget())
        assertEquals(0L, budget(day.plusMonths(1)))
        assertEquals(200000L, balance())
        assertEquals(0L, assets.snapshot().accounts.single().incomeMinor)
        assertEquals(original, db.transactionDao().getById(id))
        repo.settings { it.copy(personal = false) }
        assertEquals(0L, budget())
        repo.change(repo.backup().claims, null)
        assertEquals(50000L, budget())
        assertEquals(150000L, balance())
    }

    @Test fun differenceAndAmendedAmountAndDeletion() = runTest {
        val id = create(6850)
        repo.mark(listOf(id), project)
        val initial = repo.snapshot().lines
        repo.settle(initial, bank, listOf(5000))
        assertTrue(runCatching { repo.settle(initial, bank) }.isFailure)
        assertEquals(1850L, budget())
        assertEquals(198150L, balance())
        val row = repo.backup().claims.single()
        assertTrue(runCatching { repo.edit(row, project, row.categoryId, "NONE", "", emptyList(), 6900) }.isFailure)
        repo.edit(row, project, row.categoryId, "NONE", "", emptyList(), 6900, true)
        assertEquals(0L, budget())
        assertEquals(200050L, balance())
        ledger.softDeleteTransaction(id)
        assertEquals(200000L, balance())
        assertTrue(repo.backup().batches.isEmpty())
    }

    @Test fun oneBatchRollbackAndCrossProject() = runTest {
        val ids = listOf(create(50000),create(30000),create(40000))
        repo.mark(ids.take(2), project)
        repo.mark(ids.takeLast(1), null)
        repo.change(repo.backup().claims, SUBMITTED)
        val batch = repo.settle(repo.snapshot().lines, bank)
        assertEquals(200000L, balance())
        assertEquals(120000L, repo.backup().batches.single().total)
        assertEquals(listOf(batch), repo.backup().claims.map { it.batchId }.distinct())
        assertNull(repo.backup().batches.single().projectId)
        repo.change(listOf(repo.backup().claims.single { it.transactionId == ids.last() }), SUBMITTED)
        assertEquals(160000L, balance())
        val updated = repo.backup().batches.single()
        assertEquals(80000L, updated.total)
        assertEquals(project, updated.projectId)
        repo.undoBatch(updated)
        assertEquals(80000L, balance())
        assertTrue(repo.backup().claims.all { it.status == SUBMITTED })
        assertEquals(listOf(34L,33L,33L), allocate(100, listOf(500,500,500)))
    }

    @Test fun independentCategoriesArchiveAndExport() = runTest {
        val id = create(50000)
        val next = repo.project(ClaimProject(name = "临时", pinned = true))
        assertEquals(next, repo.snapshot().pinned?.id)
        assertEquals(1, repo.backup().projects.count { it.pinned })
        repo.category("布景")
        val cat = repo.backup().categories.last()
        repo.mark(listOf(id, create(20000, -86400000L)), project, cat.id, "HAS_RECEIPT", "测试\n备注\t文本")
        val data = repo.snapshot()
        val line = data.lines.first()
        assertFalse(line.overdue(line.date.plusDays(30)))
        assertTrue(line.overdue(line.date.plusDays(31)))
        val text = claimExport(data.lines, line.project, true, true)
        assertTrue(text.contains("合计 ¥700.00") && text.contains("布景 ¥700.00") && text.contains("制片组"))
        val tsv = claimExport(data.lines, line.project, true, false, true).lines()
        assertEquals(3, tsv.size)
        assertTrue(tsv.all { it.split('\t').size == 10 })
        assertTrue(tsv[1].startsWith(data.lines.last().date.toString()))
        repo.removeCategory(cat)
        assertTrue(repo.snapshot().lines.all { it.category.fallback })
        repo.removeProject(requireNotNull(line.project), false)
        assertTrue(repo.snapshot().lines.all { it.project == null })
        assertTrue(repo.db.categoryDao().getAllOnce().none { it.name == "布景" })
    }

    @Test fun amountEditAndImportRollbackCannotStrandMoney() = runTest {
        val id = create(20000)
        val other = create(30000)
        repo.mark(listOf(id,other), project)
        assertTrue(ledger.observeTypeTotals(0, now + 1).first().isEmpty())
        assertTrue(ledger.observePrimaryCategoryTotals(TransactionType.EXPENSE, 0, now + 1).first().isEmpty())
        repo.settle(repo.snapshot().lines, bank)
        ledger.updateTransaction(id, TransactionType.EXPENSE, 18000, cat, null, "修正", now)
        assertEquals(SUBMITTED, repo.snapshot().byId.getValue(id).record.status)
        assertEquals(182000L, balance())
        assertEquals(30000L, repo.backup().batches.single().total)
        db.transactionDao().softDelete(other, now)
        assertEquals(182000L, balance())
        assertTrue(repo.backup().batches.isEmpty())
        repo.removeProject(repo.snapshot().pinned!!, true)
        assertEquals(18000L, budget())
        assertEquals(18000L, ledger.observeTypeTotals(0, now + 1).first().single().totalMinor)
    }

    @Test fun creditAdvanceStaysOnCardWhileFundReceivesSettlement() = runTest {
        val credit = assets.createAccount("信用卡", AssetAccountKind.CREDIT_CARD, 0)
        val id = create(8000)
        assets.bindTransaction(id, credit)
        repo.mark(listOf(id), project)
        repo.settings { it.copy(netWorth = true) }
        assertTrue(runCatching { repo.settle(repo.snapshot().lines, credit) }.isFailure)
        assertEquals(8000L, assets.snapshot().creditDebt)
        repo.settle(repo.snapshot().lines, bank)
        assertEquals(8000L, assets.snapshot().creditDebt)
        assertEquals(208000L, assets.snapshot().freeFundsMinor)
        assertEquals(200000L, assets.snapshot().netWorthMinor)
    }

    @Test fun aiWritesAreBoundToRequestAndPlan() = runTest {
        val tools = BillioAiToolExecutor(db, { now }, { zone }, {})
        suspend fun call(raw: String, key: String, plan: ClaimPlan? = null) =
            tools.execute(raw, requireNotNull(claimIntent(raw)).copy(plan = plan), key, "local").first
        val create = "记一笔买道具120，12月短片报销，无票"
        call(create, "a")
        val line = repo.snapshot().lines.single()
        assertEquals("道具", line.category.name)
        assertEquals("NO_RECEIPT", line.record.receipt)
        assertEquals(12000L, call("我现在有多少待报销", "b").amount)
        repo.change(listOf(line.record), SUBMITTED)
        val raw = "12月短片那批报销到招行卡了"
        val plan = tools.claimPlan(raw)
        assertTrue(runCatching { call(raw,"c") }.isFailure)
        assertEquals(CLAIM_QUERY, claimIntent(raw + "吗")?.tool)
        assertEquals(CLAIM_QUERY, claimIntent("不要记一笔报销")?.tool)
        assertTrue(call(raw, "d", plan).text.contains("不计入个人收入"))
        assertEquals(212000L, balance())
        assertTrue(runCatching { call(raw,"e",plan) }.isFailure)
    }
}
