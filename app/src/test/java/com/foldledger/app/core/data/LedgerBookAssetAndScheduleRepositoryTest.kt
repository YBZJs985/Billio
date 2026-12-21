package com.foldledger.app.core.data

import android.content.Context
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
class LedgerBookAssetAndScheduleRepositoryTest {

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

    @Test
    fun ledgerBook_customCategoryBindingAndSafeDeleteMigratesTransactions() = runTest {
        ledgerRepo.ensureDefaultCategoriesSeeded()
        val primaries = database.categoryDao().getAllActiveOnce().filter { it.parentId == null && it.type == TransactionType.EXPENSE }
        val catA = primaries[0]
        val catB = primaries[1]

        val defaultBook = bookRepo.ensureDefaultBookSeeded()
        assertTrue(defaultBook.isDefault)

        val travelId = bookRepo.createBook(
            name = "旅行账本",
            iconKey = "luggage",
            colorToken = "blue",
            useAllCategories = false,
            categoryIds = setOf(catA.id)
        )
        val overviews = bookRepo.observeBookOverviews().first()
        val travelOverview = overviews.first { it.book.id == travelId }
        assertEquals(setOf(catA.id), travelOverview.categoryIds)

        val previewCats = listOf(
            PreviewCategory(catA.id, catA.name, PreviewIconKey.DINING, emptyList()),
            PreviewCategory(catB.id, catB.name, PreviewIconKey.SHOPPING, emptyList())
        )
        val filtered = LedgerBookPresets.filterPreviewCategories(previewCats, travelOverview)
        assertEquals(listOf(catA.id), filtered.map { it.id })

        val txId = ledgerRepo.recordTransaction(TransactionType.EXPENSE, 4500L, catA.id, null, "机票", nowMs)
        bookRepo.bindTransaction(txId, travelId)
        assertEquals(travelId, bookRepo.getLedgerIdForTransaction(txId))

        // Safe delete migrates tx back to default book
        bookRepo.deleteBookSafely(travelId)
        assertEquals(defaultBook.id, bookRepo.getLedgerIdForTransaction(txId))
        assertEquals(1, bookRepo.observeActiveBooks().first().size)
    }

    @Test
    fun assetAccount_balanceTransferCalibrationAndCreditCardNetWorth() = runTest {
        ledgerRepo.ensureDefaultCategoriesSeeded()
        val expenseCat = database.categoryDao().getAllActiveOnce().first { it.parentId == null && it.type == TransactionType.EXPENSE }
        val incomeCat = database.categoryDao().getAllActiveOnce().first { it.parentId == null && it.type == TransactionType.INCOME }

        var seededFlag = false
        assetRepo.ensureStarterAccountsSeeded(false) { seededFlag = true }
        assertTrue(seededFlag)
        assertEquals(3, assetRepo.observeActiveAccounts().first().size)

        val wechatId = assetRepo.findMatchingAssetForPackage("com.tencent.mm")!!
        val alipayId = assetRepo.findMatchingAssetForPackage("com.eg.android.AlipayGphone")!!
        val creditId = assetRepo.createAccount(
            name = "招行信用卡",
            kind = AssetAccountKind.CREDIT_CARD,
            initialBalanceMinor = 0L,
            creditLimitMinor = 500_000L,
            billingDay = 5,
            repaymentDay = 23,
            lastFour = "8899"
        )

        // Calibrate WeChat balance to 1000.00 yuan
        assetRepo.calibrateBalance(wechatId, targetCurrentBalanceMinor = 100_000L, currentComputedBalanceMinor = 0L)

        // Record expense on credit card (300.00), income on Alipay (500.00), transfer WeChat -> Alipay (200.00 + 0.50 fee)
        val txExp = ledgerRepo.recordTransaction(TransactionType.EXPENSE, 30_000L, expenseCat.id, null, "信用卡消费", nowMs)
        assetRepo.bindTransaction(txExp, creditId)
        val txInc = ledgerRepo.recordTransaction(TransactionType.INCOME, 50_000L, incomeCat.id, null, "兼职", nowMs)
        assetRepo.bindTransaction(txInc, alipayId)
        assetRepo.recordTransfer(wechatId, alipayId, amountMinor = 20_000L, feeMinor = 50L, note = "转账")

        val portfolio = assetRepo.observePortfolio().first()
        val wechat = portfolio.accounts.first { it.account.id == wechatId }
        val alipay = portfolio.accounts.first { it.account.id == alipayId }
        val credit = portfolio.accounts.first { it.account.id == creditId }

        assertEquals(79_950L, wechat.currentBalanceMinor) // 100000 - 20000 - 50
        assertEquals(70_000L, alipay.currentBalanceMinor) // 50000 + 20000
        assertEquals(-30_000L, credit.currentBalanceMinor)
        assertEquals(30_000L, credit.creditDebtMinor)
        assertEquals(470_000L, credit.availableCreditMinor)
        assertEquals(149_950L, portfolio.totalAssetsMinor)
        assertEquals(30_000L, portfolio.totalLiabilitiesMinor)
        assertEquals(119_950L, portfolio.netWorthMinor)
    }

    @Test
    fun scheduledTransaction_monthEndClampAutoPostPendingConfirmAndIdempotency() = runTest {
        ledgerRepo.ensureDefaultCategoriesSeeded()
        val expenseCat = database.categoryDao().getAllActiveOnce().first { it.parentId == null && it.type == TransactionType.EXPENSE }
        val book = bookRepo.ensureDefaultBookSeeded()
        val bankId = assetRepo.createAccount("工资卡", AssetAccountKind.BANK_CARD, 100_000L)

        // Month-end clamping: Jan 31 -> Feb 28 (non-leap 2026) -> Mar 31
        val feb = ScheduledScheduleMath.advanceDate(LocalDate.of(2026, 1, 31), ScheduleFrequency.MONTHLY, 1, 31, null, null)
        assertEquals(LocalDate.of(2026, 2, 28), feb)
        val mar = ScheduledScheduleMath.advanceDate(feb, ScheduleFrequency.MONTHLY, 1, 31, null, null)
        assertEquals(LocalDate.of(2026, 3, 31), mar)

        // Custom days & yearly
        assertEquals(
            LocalDate.of(2026, 2, 10),
            ScheduledScheduleMath.advanceDate(LocalDate.of(2026, 1, 31), ScheduleFrequency.CUSTOM_DAYS, 10, null, null, null)
        )
        assertEquals(
            LocalDate.of(2027, 2, 28),
            ScheduledScheduleMath.advanceDate(LocalDate.of(2026, 2, 28), ScheduleFrequency.YEARLY, 1, 31, null, 2)
        )

        val schedRepo = ScheduledTransactionRepository(database) { nowMs }
        // Rule 1: autoPost = true at 09:00 UTC on day 31
        val autoRuleId = schedRepo.createRule(
            title = "房租自动记账",
            type = TransactionType.EXPENSE,
            amountMinor = 250_000L,
            primaryCategoryId = expenseCat.id,
            subCategoryId = null,
            ledgerId = book.id,
            assetId = bankId,
            note = "自动扣房租",
            frequency = ScheduleFrequency.MONTHLY,
            intervalValue = 1,
            dayOfMonth = 31,
            dayOfWeek = null,
            monthOfYear = null,
            executionMinute = 9 * 60,
            autoPost = true,
            zone = ZoneOffset.UTC
        )
        // Rule 2: autoPost = false (reminder confirm)
        val remindRuleId = schedRepo.createRule(
            title = "物业费提醒",
            type = TransactionType.EXPENSE,
            amountMinor = 35_000L,
            primaryCategoryId = expenseCat.id,
            subCategoryId = null,
            ledgerId = book.id,
            assetId = bankId,
            note = "物业费",
            frequency = ScheduleFrequency.DAILY,
            intervalValue = 1,
            dayOfMonth = null,
            dayOfWeek = null,
            monthOfYear = null,
            executionMinute = 9 * 60,
            autoPost = false,
            zone = ZoneOffset.UTC
        )

        // Advance clock to 09:05 UTC -> both rules due once
        nowMs = Instant.parse("2026-01-31T09:05:00Z").toEpochMilli()
        val firstRun = schedRepo.executeDueRules(Instant.ofEpochMilli(nowMs), ZoneOffset.UTC)
        assertEquals(1, firstRun.autoPostedCount)
        assertEquals(1, firstRun.pendingConfirmCount)

        // Idempotency: re-running immediately posts nothing new
        val repeatRun = schedRepo.executeDueRules(Instant.ofEpochMilli(nowMs), ZoneOffset.UTC)
        assertEquals(0, repeatRun.autoPostedCount)
        assertEquals(0, repeatRun.pendingConfirmCount)

        val postedTxs = database.transactionDao().getAllActiveForDedup()
        assertEquals(1, postedTxs.size)
        assertEquals(TransactionSource.SCHEDULED, postedTxs.single().source)
        assertEquals(book.id, bookRepo.getLedgerIdForTransaction(postedTxs.single().id))
        assertEquals(bankId, assetRepo.getAssetIdForTransaction(postedTxs.single().id))

        // Confirm pending reminder run -> creates second scheduled transaction
        val pendingRuns = schedRepo.observePendingRuns().first()
        assertEquals(1, pendingRuns.size)
        assertEquals(remindRuleId, pendingRuns.single().ruleId)
        val confirmedTxId = schedRepo.confirmPendingRun(pendingRuns.single().id, ZoneOffset.UTC)
        assertNotNull(confirmedTxId)
        assertTrue(schedRepo.observePendingRuns().first().isEmpty())
        assertEquals(2, database.transactionDao().getAllActiveForDedup().size)

        // Manual runRuleNow works independently without advancing scheduled nextRunDay
        val beforeRule = database.scheduledTransactionDao().getRuleById(autoRuleId)!!
        val manualTxId = schedRepo.runRuleNow(autoRuleId, ZoneOffset.UTC)
        assertNotNull(manualTxId)
        assertEquals(beforeRule.nextRunDay, database.scheduledTransactionDao().getRuleById(autoRuleId)!!.nextRunDay)
        assertEquals(3, database.transactionDao().getAllActiveForDedup().size)

        // Skip pending run marks SKIPPED
        nowMs = Instant.parse("2026-02-01T09:10:00Z").toEpochMilli()
        val day2 = schedRepo.executeDueRules(Instant.ofEpochMilli(nowMs), ZoneOffset.UTC)
        assertEquals(1, day2.pendingConfirmCount)
        val pending2 = schedRepo.observePendingRuns().first().single()
        schedRepo.skipPendingRun(pending2.id)
        assertEquals(ScheduledRunStatus.SKIPPED, database.scheduledTransactionDao().getRunById(pending2.id)!!.statusType)
    }
}
