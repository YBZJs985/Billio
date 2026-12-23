package com.foldledger.app.core.data

import androidx.room.Room
import com.foldledger.app.core.data.autoaccounting.*
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.assets.*
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.*
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.*

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class PocketIntegrationTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), FoldLedgerDatabase::class.java)
        .allowMainThreadQueries().build()
    private val zone = ZoneId.systemDefault()
    private var day = LocalDate.of(2026, 1, 1)
    private fun now() = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private val repo = AssetAccountRepository(db, ::now)
    private val engine = repo.pockets
    private val dao = db.assetAccountDao()
    private var bank = 0L
    private val insurance get() = PocketRule(620500, PayoutCycle.YEARLY, true, bank,
        autoDepositAmountMinor = 1700, payoutMonth = 12, payoutDayOfMonth = 31,
        payoutCategoryId = 1, payoutSubCategoryId = 3)
    private val loan get() = PocketRule(150000, PayoutCycle.MONTHLY, true, bank,
        autoDepositAmountMinor = 5000, autoPayoutEnabled = true, payoutDayOfMonth = 31,
        payoutCategoryId = 1, payoutSubCategoryId = 2)
    private suspend fun add(name: String, rule: PocketRule) = repo.saveAccount(AssetAccountEntity(name = name,
        kind = "OTHER", accountGroup = AccountGroup.SAVINGS_POCKET, pocket = rule))
    private suspend fun balance(id: Long) = repo.snapshot().accounts.single { it.account.id == id }.currentBalanceMinor

    @Before fun setup() = runBlocking {
        bank = repo.createAccount("银行卡", AssetAccountKind.BANK_CARD, 1000000)
        listOf("汽车", "车贷", "保费").forEachIndexed { i, label ->
            db.categoryDao().insert(CategoryEntity(id = i + 1L, parentId = if (i == 0) null else 1L,
                type = TransactionType.EXPENSE, name = label, iconKey = "car", colorToken = "gold",
                createdAtEpochMs = now(), updatedAtEpochMs = now()))
        }
    }
    @After fun close() = db.close()

    @Test fun aiProgressAndActualPayoutUseConfiguredCategory() = runTest {
        val id = add("保险荷包", insurance.copy(payoutCategoryId = -2, payoutSubCategoryId = null))
        repo.recordTransfer(bank, id, 620500)
        day = LocalDate.of(2026, 12, 31)
        val ai = com.foldledger.app.core.ai.BillioAiToolExecutor(db, ::now, { zone }, {})
        val query = "保险荷包够交保费了吗"
        val answer = ai.execute(query, requireNotNull(ai.assetRequest(query)), "progress", "local").first
        assertTrue(answer.text.contains("已足额"))
        val text = "今天从保险荷包交了 5850 车险"
        ai.execute(text, requireNotNull(ai.assetRequest(text)), "insurance", "local")
        val tx = db.transactionDao().getAllIncludingDeleted().single()
        assertFalse(tx.includeInBudget)
        assertEquals(3L, tx.subCategoryId)
        assertEquals(35500L, balance(id))
        assertTrue(runCatching { ai.assetRequest("今天没从保险荷包交了5850车险") }.isFailure)
    }

    @Test fun unambiguousCustomReceiptAndSharedAmounts() = runTest {
        val first = add("备用专款", loan.copy(autoDepositEnabled = false))
        val second = add("车贷荷包", loan.copy(autoDepositEnabled = false))
        repo.saveAccount(dao.getById(first)!!.copy(autoMatchKeywords = "月租预留,租赁款"))
        assertTrue(repo.pocketReceipt("转入小荷包 ¥50", now()))
        assertTrue(dao.getAllTransfersOnce().isEmpty())
        assertTrue(repo.pocketReceipt("月租预留 支出50元，余额1234元", now()))
        assertFalse(repo.pocketReceipt("月租预留", now(), 5000))
        assertFalse(repo.pocketReceipt("月租预留 支出30元", now()))
        assertEquals(5000L, balance(first))
        assertEquals(0L, balance(second))
        assertTrue(repo.pocketReceipt("车贷荷包 划转失败 50元", now()))
        assertTrue(repo.pocketReceipt("小荷包 转入 ¥50", now()))
        assertEquals(1, dao.getAllTransfersOnce().size)
    }

    @Test fun parsedAlipayTransferNeverReachesPendingOrSilentExpense() = runTest {
        val id = add("保险小荷包", insurance.copy(autoDepositEnabled = false))
        val auto = AutoAccountingRepository(db, LocalLedgerRepository(db), ::now)
        val signal = ParsedPaymentSignal("alipay-notice-transfer-v1", PaymentSource.ALIPAY.packageName,
            TransactionType.EXPENSE, 1700L, "转入蚂蚁小荷包", "original", now())
        assertNull(auto.recognize(signal).row)
        assertNull(auto.recognize(signal.copy(dedupKey = "second")).row)
        assertTrue(auto.queue.first().isEmpty())
        assertEquals(1700L, balance(id))
        assertEquals(1, dao.getAllTransfersOnce().size)
        assertTrue(db.transactionDao().getAllIncludingDeleted().isEmpty())
        assertNotNull(auto.recognize(signal.copy(merchant = "普通咖啡店", dedupKey = "separate")).row)
    }

    @Test fun standaloneScheduleAndReceiptMergeInBothOrdersWithoutTouchingBudget() = runTest {
        val id = add("月车贷", PocketRule(standalone = true, autoDepositAmountMinor = 5000, autoDepositEnabled = true,
            everyDays = 3, depositNote = "留给月供"))
        assertTrue(repo.pocketReceipt("支付宝小荷包 月车贷 已成功转入50元", now()))
        engine.run(day, false)
        assertEquals(5000L, balance(id))
        day = day.plusDays(6)
        engine.run(day, false)
        assertTrue(repo.pocketReceipt("蚂蚁小荷包 月车贷 自动扣款成功 50元", now()))
        assertEquals(15000L, balance(id))
        assertEquals(3, dao.entries().size)
        assertTrue(dao.entries().all { it.note == "留给月供" })
        engine.move(id, 500, "零钱")
        engine.move(id, 500, "零钱")
        engine.move(id, -1000, "取出")
        assertTrue(runCatching { engine.move(id, -15001, "") }.isFailure)
        assertEquals(15000L, balance(id))
        assertEquals(1000000L, balance(bank))
        assertTrue(db.transactionDao().getAllIncludingDeleted().isEmpty())
        assertTrue(dao.getAllTransfersOnce().isEmpty())
        assertEquals(0L, MonthlyBudget(300000).observe(db, day, zone).first().spent)
    }

    @Test fun ambiguousSavingsReceiptDoesNotSelectWrongJar() = runTest {
        val rule = PocketRule(standalone = true, autoDepositAmountMinor = 1700)
        val car = add("月车贷", rule)
        val insurance = add("年车险", rule)
        for (text in listOf("转入成功17元", "年车险 计划转入17元", "年车险 转入失败17元", "年车险 已转入17元 退款成功")) {
            assertTrue(repo.pocketReceipt("小荷包 $text", now()))
        }
        assertTrue(dao.entries().isEmpty())
        assertTrue(repo.pocketReceipt("支付宝小荷包 年车险 已存入17元", now()))
        assertEquals(1700L, balance(insurance))
        assertEquals(0L, balance(car))
    }

    @Test fun onlyReceiptEnabledJarsAndActualDepositsMatch() = runTest {
        val rule = PocketRule(standalone = true, autoDepositAmountMinor = 1700)
        val id = add("月车贷", rule)
        add("年车险", rule.copy(matchReceipts = false, autoDepositEnabled = true))
        for (text in listOf("付款成功", "消费成功", "未转入成功", "年车险 转入成功")) {
            assertTrue(repo.pocketReceipt("支付宝小荷包 $text 17元", now()))
        }
        assertTrue(dao.entries().isEmpty())
        assertTrue(repo.pocketReceipt("小荷包 转入成功 17元", now()))
        assertEquals(1700L, balance(id))
    }

    @Test fun transferFromDifferentBankDoesNotCancelSchedule() = runTest {
        val other = repo.createAccount("备用卡", AssetAccountKind.BANK_CARD, 10000)
        val jar = add("月车贷", loan)
        repo.recordTransfer(other, jar, 5000, occurredAtEpochMs = now(), today = day)
        engine.run(day, false)
        assertTrue(repo.pocketReceipt("月车贷 小荷包转入成功 50元", now()))
        assertEquals(10000L, balance(jar))
        assertEquals(995000L, balance(bank))
        assertEquals(5000L, balance(other))
    }

    @Test fun openingSavingsPreserveFundsAndSkipIncludedDayOnly() = runTest {
        val rule = loan.copy(autoPayoutEnabled = false, everyDays = 3, openingDepositDay = day.toEpochDay())
        val id = repo.saveAccount(AssetAccountEntity(name = "月车贷", kind = "OTHER",
            accountGroup = AccountGroup.SAVINGS_POCKET, initialBalanceMinor = 82643, pocket = rule))
        engine.run(day, false)
        assertTrue(repo.pocketReceipt("小荷包 月车贷 已转入50元", now()))
        assertEquals(82643L, balance(id))
        assertEquals(1000000L, balance(bank))
        assertTrue(dao.getAllTransfersOnce().isEmpty())
        assertTrue(db.transactionDao().getAllIncludingDeleted().isEmpty())
        repo.saveAccount(dao.getById(id)!!.copy(initialBalanceMinor = 0, name = "车贷"))
        day = day.plusDays(3)
        engine.run(day, false)
        assertEquals(87643L, balance(id))
        assertEquals(995000L, balance(bank))
        assertEquals(1, dao.getAllTransfersOnce().size)
    }

    @Test fun standaloneOpeningCanStartTodayAndDoesNotCreateFakeIncome() = runTest {
        val rule = PocketRule(autoDepositEnabled = true, standalone = true, autoDepositAmountMinor = 1800)
        val id = repo.saveAccount(AssetAccountEntity(name = "旅行", kind = "OTHER",
            accountGroup = AccountGroup.SAVINGS_POCKET, initialBalanceMinor = 20000, pocket = rule))
        engine.run(day, false)
        assertEquals(21800L, balance(id))
        assertEquals(1800L, dao.entries().single().amount)
        assertTrue(db.transactionDao().getAllIncludingDeleted().isEmpty())
    }

    @Test fun independentJarReconcilesTotalAndRemovalKeepsOtherData() = runTest {
        val input = AssetAccountEntity(name = "旅行", kind = "OTHER", includeInNetWorth = false,
            accountGroup = AccountGroup.SAVINGS_POCKET, initialBalanceMinor = 80000, pocket = PocketRule(standalone = true))
        val id = repo.saveAccount(input)
        val second = repo.saveAccount(input.copy(name = "学习"))
        engine.move(id, 5000, "零钱")
        engine.move(second, 600, "书")
        assertEquals(1000000L, repo.snapshot().netWorthMinor)
        repo.saveAccount(dao.getById(id)!!.copy(includeInNetWorth = true), JarBalanceEdit(85000, 90000))
        assertEquals(90000L, balance(id))
        assertEquals(1090000L, repo.snapshot().netWorthMinor)
        assertEquals(5000L, dao.entries().single { it.jarId == id }.amount)
        assertTrue(runCatching { repo.saveAccount(dao.getById(id)!!, JarBalanceEdit(85000, 1000)) }.isFailure)
        repo.saveAccount(dao.getById(id)!!, JarBalanceEdit(90000, 1000))
        repo.saveAccount(dao.getById(id)!!.copy(name = "远行"))
        assertEquals(1000L, balance(id))
        engine.move(id, 2500, "新存")
        assertEquals(3500L, balance(id))
        engine.pay(id, null, 1000, 1, null, true)
        repo.deleteAccount(id)
        assertEquals(1000000L, repo.snapshot().netWorthMinor)
        assertEquals(80600L, balance(second))
        assertEquals(second, dao.entries().single().jarId)
        assertEquals(1000L, db.transactionDao().getAllIncludingDeleted().single().amountMinor)
    }

    @Test fun reconcileTotalKeepsEarlierHistoryAndAdvancesPendingSchedule() = runTest {
        val id = add("月车贷", PocketRule(standalone = true, autoDepositEnabled = true, autoDepositAmountMinor = 5000))
        engine.run(day, false)
        day = day.plusDays(2)
        val account = dao.getById(id)!!
        repo.saveAccount(account.copy(pocket = account.pocket!!.copy(openingDepositDay = day.toEpochDay())),
            JarBalanceEdit(5000, 90000))
        engine.run(day, false)
        assertTrue(repo.pocketReceipt("月车贷 小荷包转入成功 50元", now()))
        assertEquals(90000L, balance(id))
        assertEquals(5000L, dao.entries().single().amount)
        day = day.plusDays(1)
        engine.run(day, false)
        assertEquals(95000L, balance(id))
        assertEquals(2, dao.entries().size)
    }

    @Test fun manualCorrectionAndDeleteSurviveReceiptsWithoutStoppingFutureDeposits() = runTest {
        val id = add("月车贷", PocketRule(standalone = true, autoDepositEnabled = true, autoDepositAmountMinor = 5000))
        engine.run(day, false)
        val first = dao.entries().single()
        engine.revise(first, 3500, "修正")
        assertTrue(runCatching { engine.revise(first, null) }.isFailure)
        assertTrue(repo.pocketReceipt("月车贷 小荷包转入成功 50元", now()))
        assertEquals(3500L, balance(id))
        assertEquals("修正", dao.entries().single().note)
        engine.move(id, -1000, "取钱")
        val rows = dao.entries()
        assertTrue(runCatching { engine.revise(rows.first(), null) }.isFailure)
        engine.revise(rows.last(), 2000)
        assertEquals(1500L, balance(id))
        engine.revise(dao.entries().last(), null)
        engine.revise(dao.entries().first(), null)
        assertTrue(repo.pocketReceipt("月车贷 小荷包转入成功 50元", now()))
        assertEquals(0L, balance(id))
        day = day.plusDays(1)
        engine.run(day, false)
        assertEquals(5000L, balance(id))
    }

    @Test fun linkedDepositCanBeCorrectedWithoutChangingPlanOrDestroyingBankHistory() = runTest {
        val id = add("月车贷", loan)
        engine.run(day, false)
        val row = dao.getAllTransfersOnce().single()
        repo.saveAccount(dao.getById(id)!!, JarBalanceEdit(5000, 5000))
        assertEquals(995000L, balance(bank))
        assertTrue(runCatching { repo.editTransferAmount(row, 1000001) }.isFailure)
        assertEquals(995000L, balance(bank))
        assertEquals(5000L, balance(id))
        repo.editTransferAmount(row, 1200, "更正")
        assertEquals(998800L, balance(bank))
        assertEquals(1200L, balance(id))
        assertTrue(runCatching { repo.deleteAccount(id) }.isFailure)
        repo.deleteTransfer(dao.getAllTransfersOnce().single())
        assertTrue(repo.pocketReceipt("月车贷 小荷包转入成功 50元", now()))
        assertEquals(1000000L, balance(bank))
        assertEquals(0L, balance(id))
        day = day.plusDays(1)
        engine.run(day, false)
        assertEquals(5000L, balance(id))
    }

    @Test fun brandPaths() {
        fun path(brand: String) = com.foldledger.app.ui.autoaccounting.deviceGuide(brand, "").startup
        assertTrue(path("Redmi").contains("授权管理"))
        assertEquals(path("OnePlus"), path("oppo"))
        assertEquals(path("iQOO"), path("vivo"))
        assertTrue(path("Samsung").contains("休眠"))
        assertTrue(path("HUAWEI").contains("应用和服务"))
        assertTrue(path("honor").contains("应用启动管理"))
        assertTrue(path("unknown").contains("电池"))
    }

    @Test fun thirtyDaysAndTwoPayouts() = runTest {
        val car = add("车贷荷包", loan)
        val policy = add("保险荷包", insurance)
        day = day.plusDays(29)
        engine.run(day, false)
        engine.run(day, false)
        assertEquals(799000L, balance(bank))
        assertEquals(150000L, balance(car))
        assertEquals(51000L, balance(policy))
        val data = repo.snapshot()
        assertEquals(1000000L, data.netWorthMinor)
        assertEquals(1000000L, data.totalAssetsMinor)
        assertEquals(201000L, data.reservedMinor)
        assertEquals(799000L, data.freeFundsMinor)
        assertEquals(60, repo.transfers(bank, 100).first().size)
        assertTrue(data.recentTransfers.isEmpty())
        assertTrue(db.transactionDao().getAllIncludingDeleted().isEmpty())
        assertEquals(0L, MonthlyBudget(300000).observe(db, day, zone).first().spent)
        engine.pay(car, day.plusDays(1).toEpochDay(), 150000, 1, 2, true)
        assertEquals(0L, balance(car))
        assertEquals(850000L, repo.snapshot().netWorthMinor)
        assertEquals(150000L, MonthlyBudget(300000).observe(db, day, zone).first().spent)
        // Hold the loan constant and fund the remaining annual premium by 335 more daily transfers.
        repo.saveAccount(dao.getById(car)!!.copy(pocket = loan.copy(autoDepositEnabled = false, autoPayoutEnabled = false)))
        day = LocalDate.of(2026, 12, 31)
        engine.run(day, true)
        assertEquals(620500L, balance(policy))
        engine.pay(policy, day.toEpochDay(), 584884, 1, 3, false)
        assertEquals(35616L, balance(policy))
        assertEquals(265116L, repo.snapshot().netWorthMinor)
        assertEquals(0L, MonthlyBudget(300000).observe(db, day, zone).first().spent)
        val rows = db.transactionDao().getAllIncludingDeleted()
        assertEquals(mapOf(2L to 150000L, 3L to 584884L), rows.associate { it.subCategoryId to it.amountMinor })
        assertTrue(rows.all { it.includeInTotals && it.type == TransactionType.EXPENSE && it.primaryCategoryId == 1L })
        assertTrue(runCatching { engine.pay(policy, day.toEpochDay(), 1, 1, 3, false) }.isFailure)
    }

    @Test fun threePathsOnePostingAndUnscheduledReceipt() = runTest {
        val car = add("车贷小荷包", loan)
        val policy = add("保险小荷包", insurance.copy(autoDepositEnabled = false))
        engine.run(day, false)
        assertTrue(repo.pocketReceipt("支付宝 转入小荷包 ¥50", now()))
        repo.recordTransfer(bank, car, 5000)
        assertTrue(repo.pocketReceipt("转入小荷包 ¥17", now()))
        assertEquals(1700L, balance(policy))
        assertTrue(repo.pocketReceipt("转入小荷包 ¥17 失败", now()))
        assertTrue(repo.pocketReceipt("转入小荷包 ¥50，另付 ¥17", now()))
        assertFalse(repo.pocketReceipt("普通消费 ¥50", now()))
        assertFalse(repo.pocketReceipt("餐馆", now(), 5000))
        day = day.plusDays(1)
        assertTrue(repo.pocketReceipt("转入小荷包 50元", now()))
        engine.run(day, false)
        day = day.plusDays(1)
        listOf(async(Dispatchers.IO) { engine.run(day, false) },
            async(Dispatchers.IO) { repo.pocketReceipt("转入小荷包 ¥50", now()) },
            async(Dispatchers.IO) { repo.recordTransfer(bank, car, 5000) }).awaitAll()
        assertEquals(15000L, balance(car))
        assertEquals(4, dao.getAllTransfersOnce().size)
        assertTrue(db.transactionDao().getAllIncludingDeleted().isEmpty())
    }

    @Test fun shortMonthInsufficientFundsAndReminderDedup() = runTest {
        val car = add("车贷荷包", loan.copy(targetAmountMinor = 160000))
        day = day.withDayOfMonth(31)
        engine.run(day, false)
        assertEquals(155000L, balance(car))
        day = day.plusDays(1)
        engine.run(day, false)
        assertEquals(0L, balance(car))
        assertEquals(LocalDate.of(2026, 2, 28).toEpochDay(), dao.getById(car)!!.pocket!!.nextPayout)
        val policy = add("保险荷包", insurance.copy(payoutMonth = 2, payoutDayOfMonth = 15))
        for (days in listOf(7, 3, 0)) {
            day = LocalDate.of(2026, 2, 15 - days)
            assertEquals(policy, engine.run(day, true).single().id)
            assertTrue(engine.run(day, true).isEmpty())
        }
        assertEquals(1, db.transactionDao().getAllIncludingDeleted().size)
        val end = LocalDate.of(2028, 1, 31)
        val monthly = loan.copy(anchor = end.toEpochDay(), autoDepositFrequency = ScheduleFrequency.MONTHLY)
        assertEquals(end.plusMonths(2), monthly.depositAfter(monthly.depositAfter(end)))
        assertEquals(end.plusDays(7), loan.copy(autoDepositFrequency = ScheduleFrequency.WEEKLY).depositAfter(end))
    }
}
