package com.foldledger.app.core.data

import android.content.Context
import com.foldledger.app.core.data.assets.*
import com.foldledger.app.core.data.moneyflow.*
import com.foldledger.app.core.data.autoaccounting.*
import com.foldledger.app.core.database.entity.*
import com.foldledger.app.core.ai.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.assets.AssetAccountRepository
import com.foldledger.app.core.data.ledgerbook.LedgerBookPresets
import com.foldledger.app.core.data.ledgerbook.LedgerBookRepository
import com.foldledger.app.core.data.scheduled.ScheduledScheduleMath
import com.foldledger.app.core.data.scheduled.ScheduledTransactionRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.AssetAccountKind
import com.foldledger.app.core.database.entity.ScheduleFrequency
import com.foldledger.app.core.database.entity.ScheduledRunStatus
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewIconKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class AssetIntegrationTest {

    private lateinit var context: Context
    private lateinit var database: FoldLedgerDatabase
    private lateinit var ledgerRepo: LocalLedgerRepository
    private lateinit var bookRepo: LedgerBookRepository
    private lateinit var assetRepo: AssetAccountRepository
    private var nowMs: Long = Instant.parse("2026-01-31T08:00:00Z").toEpochMilli()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        ledgerRepo = LocalLedgerRepository(database)
        bookRepo = LedgerBookRepository(database) { nowMs }
        assetRepo = AssetAccountRepository(database) { nowMs }
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test fun deletingTransferReversesBothBalancesAndFeeOnce() = runTest {
        val from = bank()
        val to = assetRepo.createAccount("钱包", AssetAccountKind.BANK_CARD, 300)
        val id = assetRepo.recordTransfer(from, to, 2000, 15)
        val row = requireNotNull(database.assetAccountDao().transferById(id))
        val changed = assetRepo.snapshot().accounts.associate { it.account.id to it.currentBalanceMinor }
        assertEquals(97985L, changed[from])
        assertEquals(2300L, changed[to])
        assertTrue(runCatching { assetRepo.deleteTransfer(row.copy(amountMinor = 300)) }.isFailure)
        assetRepo.deleteTransfer(row)
        assertTrue(runCatching { assetRepo.deleteTransfer(row) }.isFailure)
        val after = assetRepo.snapshot().accounts.associate { it.account.id to it.currentBalanceMinor }
        assertEquals(100000L, after[from])
        assertEquals(300L, after[to])
        assertTrue(stats().isEmpty())
        assertTrue(!row.copy(transferKind = TransferKind.CREDIT_REPAYMENT).canDeleteIndividually)
        assertTrue(!row.copy(originKey = "qianji:1:a").canDeleteIndividually)
    }

    private val due = LocalDate.of(2026, 1, 31)
    private val engine get() = Repayments(database) { nowMs }
    private suspend fun bank() = assetRepo.createAccount("建设银行", AssetAccountKind.BANK_CARD, 100000)
    private suspend fun credit(bank: Long, debt: Long, mode: AutoRepayMode = AutoRepayMode.FULL_BALANCE) =
        assetRepo.saveAccount(AssetAccountEntity(name = "花呗", kind = "CREDIT_CARD", initialBalanceMinor = -debt,
            billingDay = 5, repaymentDay = 31, creditLimitMinor = 150000, autoRepayEnabled = true,
            autoRepaySourceAccountId = bank, autoRepayMode = mode, autoRepayFixedAmountMinor = 7000))
    private suspend fun stats() = database.transactionDao().observeTypeTotalsByDateRange(0, nowMs + 10000).first()
    private suspend fun row(id: Long) = assetRepo.snapshot().accounts.single { it.account.id == id }

    @Test fun periods() {
        assertEquals(0L, interestPeriod(LocalDate.of(2024,2,29),30,31).days)
        assertEquals(LocalDate.of(2024,2,29), interestPeriod(LocalDate.of(2024,2,1),31,3).statement)
        assertEquals(LocalDate.of(2025,2,28), interestPeriod(LocalDate.of(2025,1,31),31,31).due)
        assertEquals(20L, interestPeriod(LocalDate.of(2026,12,5),5,25).days)
        assertEquals(50L, interestPeriod(LocalDate.of(2026,12,6),5,25).days)
        assertEquals(LocalDate.of(2027,1,5), interestPeriod(LocalDate.of(2026,12,23),25,5).due)
    }

    @Test fun purchaseThenAutoRepayAndRollback() = runTest {
        val bank = bank()
        val card = credit(bank,0)
        ledgerRepo.ensureDefaultCategoriesSeeded()
        val cat = database.categoryDao().getAllActiveOnce().first { it.type == TransactionType.EXPENSE && it.parentId == null }.id
        val id = ledgerRepo.recordTransaction(TransactionType.EXPENSE,20000,cat,null,"测试",nowMs)
        assetRepo.bindTransaction(id,card)
        assertEquals(20000L,stats().single().totalMinor)
        assertEquals(20000L,row(card).creditDebtMinor)
        assertEquals(130000L,row(card).availableCreditMinor)
        assertEquals(80000L,assetRepo.snapshot().netWorthMinor)
        ledgerRepo.updateTransaction(id,TransactionType.EXPENSE,9000,cat,null,"修改",nowMs)
        assertEquals(9000L,row(card).creditDebtMinor)
        assetRepo.bindTransaction(id,bank)
        assertEquals(0L,row(card).creditDebtMinor)
        assertEquals(91000L,row(bank).currentBalanceMinor)
        ledgerRepo.softDeleteTransaction(id)
        assertEquals(100000L,row(bank).currentBalanceMinor)
        ledgerRepo.restoreTransaction(id)
        ledgerRepo.updateTransaction(id,TransactionType.EXPENSE,20000,cat,null,"测试",nowMs)
        assetRepo.bindTransaction(id,card)
        assertEquals(3L,engine.run(due.minusDays(3),true).single().days)
        assertTrue(engine.run(due.minusDays(3),true).isEmpty())
        List(4) { async { engine.run(due,true) } }.awaitAll()
        assertEquals(TransferKind.CREDIT_REPAYMENT,assetRepo.snapshot().recentTransfers.single().transferKind)
        assertEquals(0L,row(card).creditDebtMinor)
        assertEquals(80000L,row(bank).currentBalanceMinor)
        assertEquals(80000L,assetRepo.snapshot().netWorthMinor)
        assertEquals(20000L,stats().single().totalMinor)
    }

    @Test fun earlySettlementSkipsNewDebtAndReminder() = runTest {
        val bank = bank()
        val card = credit(bank,20000)
        assetRepo.recordTransfer(bank,card,20000,today=due.minusDays(4))
        assertEquals("2026-01",row(card).account.lastSettledCycleKey)
        assetRepo.calibrateBalance(card,-9000,0)
        assertTrue(engine.run(due,true).isEmpty())
        assertEquals(9000L,row(card).creditDebtMinor)
        assertEquals(71000L,assetRepo.snapshot().netWorthMinor)
        assertTrue(stats().isEmpty())
    }

    @Test fun dueDayPurchaseAfterEmptyCheckAndFixedShortcut() = runTest {
        val bank = bank()
        val card = credit(bank,0)
        assertTrue(engine.run(due,true).isEmpty())
        ledgerRepo.ensureDefaultCategoriesSeeded()
        val cat = database.categoryDao().getAllActiveOnce().first { it.parentId == null && it.type == TransactionType.EXPENSE }
        val id = ledgerRepo.recordTransaction(TransactionType.EXPENSE,20000,cat.id,null,"当日新增",nowMs)
        assetRepo.bindTransaction(id,card)
        assertTrue(engine.run(due,true).single().executed)
        assertEquals(0L,row(card).creditDebtMinor)
        val another = credit(bank,9000,AutoRepayMode.FIXED_AMOUNT)
        assetRepo.recordTransfer(bank,another,7000,today=due.minusDays(2))
        engine.run(due,true)
        assertEquals(2000L,row(another).creditDebtMinor)
        assertEquals(73000L,row(bank).currentBalanceMinor)
    }

    @Test fun fixedIsOnceEvenWithOutstandingDebt() = runTest {
        val bank = bank()
        val card = credit(bank,9000,AutoRepayMode.FIXED_AMOUNT)
        repeat(3) { engine.run(due,false) }
        assertEquals(2000L,row(card).creditDebtMinor)
        engine.run(LocalDate.of(2026,2,28),false)
        assertEquals(0L,row(card).creditDebtMinor)
        assertEquals(91000L,row(bank).currentBalanceMinor)
    }

    @Test fun reminderActionChecksCurrentState() = runTest {
        val bank = bank()
        val card = credit(bank,30000,AutoRepayMode.REMINDER_ONLY)
        assertTrue(!engine.run(due,true).single().executed)
        assertTrue(!engine.confirm(due,due,card,bank,100))
        assertTrue(engine.confirm(due,due,card,bank,30000))
        assertTrue(!engine.confirm(due,due,card,bank,30000))
        assertTrue(stats().isEmpty())
    }

    @Test fun storedValueAndInstallmentsAndAllTransfers() = runTest {
        val bank = bank()
        val card = credit(bank,10000)
        val stored = assetRepo.saveAccount(AssetAccountEntity(name="饭卡",accountGroup=AccountGroup.PREPAID))
        assetRepo.saveAccount(row(card).account.copy(installmentRemainingMinor=5000))
        database.assetAccountDao().insertTransfers(List(501) { AssetTransferEntity(fromAssetId=bank,toAssetId=stored,amountMinor=10,occurredAtEpochMs=nowMs) })
        assertEquals(5010L,row(stored).currentBalanceMinor)
        assertEquals(85000L,assetRepo.snapshot().netWorthMinor)
        assetRepo.preferences { it.copy(includeInstallments=false,hidden=true) }
        assertEquals(90000L,assetRepo.snapshot().netWorthMinor)
        assertTrue(assetRepo.observePortfolio().first().prefs.hidden)
        assertTrue(stats().isEmpty())
    }

    @Test fun principalOnlyMovesOnceAndClaimsAreOptional() = runTest {
        val bank=bank()
        val flow=MoneyFlowRepository(database,{nowMs})
        val person=flow.createContact("测试甲")
        flow.createItem(person,MoneyFlowItemKind.LENT_OUT,MoneyFlowSubType.LOAN,20000,nowMs,defaultAssetId=bank)
        assertEquals(80000L,assetRepo.snapshot().netWorthMinor)
        assetRepo.preferences { it.copy(includeClaims=true) }
        assertEquals(100000L,assetRepo.snapshot().netWorthMinor)
        flow.recordSettlement(person,MoneyFlowItemKind.LENT_OUT,SettlementEventType.REPAYMENT,8000,nowMs,assetId=bank)
        assertEquals(88000L,row(bank).currentBalanceMinor)
        assertEquals(100000L,assetRepo.snapshot().netWorthMinor)
        assertTrue(stats().isEmpty())
    }

    @Test fun autoMatchAndRepaymentNotExpense() = runTest {
        val bank=bank()
        assetRepo.saveAccount(row(bank).account.copy(autoMatchKeywords="4859,招商银行"))
        val card=credit(bank,30000)
        ledgerRepo.ensureDefaultCategoriesSeeded()
        val cat=database.categoryDao().getAllActiveOnce().first { it.type == TransactionType.EXPENSE && it.parentId == null }
        val auto=AutoAccountingRepository(database,ledgerRepo) { nowMs }
        val record=auto.enqueue(ParsedPaymentSignal("synthetic-test",PaymentSource.WECHAT.packageName,
            TransactionType.EXPENSE,2600,"合成咖啡","synthetic4859",nowMs,paymentChannel="招商银行 尾号4859"))!!
        assertTrue(auto.confirm(record.id,PaymentDraft("合成咖啡",cat.id,null)))
        assertEquals(97400L,row(bank).currentBalanceMinor)
        repeat(2) {
            assertTrue(assetRepo.recognizeRepayment("花呗还款成功 200元 扣款账户招商银行尾号4859","receipt:test",nowMs))
        }
        assertEquals(10000L,row(card).creditDebtMinor)
        assertEquals(77400L,row(bank).currentBalanceMinor)
        assertEquals(2600L,stats().single().totalMinor)
    }

    @Test fun issuerReceiptUsesOnlyBoundSourceOrExplicitFundingEvidence() = runTest {
        val bank = bank()
        val wallet = assetRepo.createAccount("支付宝", AssetAccountKind.ALIPAY, 50000)
        credit(bank, 30000)
        assertTrue(assetRepo.recognizeRepayment("支付宝 花呗还款成功 80元", "receipt:hb", nowMs))
        assertEquals(92000L, row(bank).currentBalanceMinor)
        assertEquals(50000L, row(wallet).currentBalanceMinor)
        val jd = assetRepo.saveAccount(AssetAccountEntity(name="京东白条", kind="CREDIT_CARD", initialBalanceMinor=-50000))
        assertEquals("白条", creditIssuers["com.jd.jrapp"])
        assertTrue(!assetRepo.recognizeRepayment("白条还款成功 300元 扣款账户未知", "receipt:ambiguous", nowMs))
        assertTrue(assetRepo.recognizeRepayment("白条还款成功 300元 扣款账户建行", "receipt:jd", nowMs))
        assertEquals(20000L, row(jd).creditDebtMinor)
        assertEquals(62000L, row(bank).currentBalanceMinor)
        assertTrue(stats().isEmpty())
    }

    @Test fun aiQueriesTransferAndReplay() = runTest {
        val bank=bank()
        credit(bank,50000)
        val ai=BillioAi(database,clock={nowMs},zone={ZoneOffset.UTC})
        assertTrue(ai.send("我现在净资产还有多少").reply!!.text.contains("¥500.00"))
        assertTrue(ai.send("今天刷哪张卡免息期最长").reply!!.text.contains("花呗"))
        repeat(2) {
            val msg=ai.send("刚用建行还了 500 块花呗",request="unique").reply!!
            assertTrue(msg.text, msg.text.contains("内部还款 · 不计入支出"))
        }
        assertEquals(50000L,row(bank).currentBalanceMinor)
        val stored=assetRepo.saveAccount(AssetAccountEntity(name="饭卡",accountGroup=AccountGroup.PREPAID))
        assetRepo.createAccount("微信",AssetAccountKind.WECHAT,50000)
        ai.send("给饭卡充了 200 块微信")
        assertEquals(20000L,row(stored).currentBalanceMinor)
        ai.send("不要用建行还了100块花呗")
        assertEquals(2,assetRepo.snapshot().recentTransfers.size)
        assertTrue(stats().isEmpty())
    }
}
