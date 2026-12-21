package com.foldledger.app.core.data.moneyflow

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.data.UserPreferencesStore
import com.foldledger.app.core.data.assets.AssetAccountRepository
import com.foldledger.app.core.data.backup.BackupInspectionResult
import com.foldledger.app.core.data.backup.BackupRestoreRepository
import com.foldledger.app.core.data.cost.RunwaySettings
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.AssetAccountKind
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.MoneyFlowContactKind
import com.foldledger.app.core.database.entity.MoneyFlowItemKind
import com.foldledger.app.core.database.entity.MoneyFlowSubType
import com.foldledger.app.core.database.entity.SettlementEventType
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MoneyFlowEngineAndRepositoryTest {

    private lateinit var db: FoldLedgerDatabase
    private lateinit var repo: MoneyFlowRepository
    private lateinit var assetRepo: AssetAccountRepository
    private var nowMs: Long = LocalDate.of(2026, 12, 15).atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val today = LocalDate.of(2026, 12, 15)
    private var incomeCatId: Long = 0L

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = MoneyFlowRepository(db, clock = { nowMs })
        assetRepo = AssetAccountRepository(db, clock = { nowMs })
        incomeCatId = db.categoryDao().insert(
            CategoryEntity(
                parentId = null,
                type = TransactionType.INCOME,
                name = "副业项目",
                iconKey = "finance",
                colorToken = "gold",
                sortOrder = 1,
                createdAtEpochMs = nowMs,
                updatedAtEpochMs = nowMs
            )
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun partialRepaymentsPreserveOriginalLoanAndStayIsolatedFromOrdinaryTransactions() = runTest {
        val wangId = repo.createContact(name = "小王", nickname = "大学室友")
        val loanId = repo.createItem(
            contactId = wangId,
            kind = MoneyFlowItemKind.LENT_OUT,
            subType = MoneyFlowSubType.LOAN,
            amountMinor = 500_000L, // ¥5,000
            occurredAtEpochMs = nowMs - 86_400_000L * 10,
            dueDay = today.plusDays(15).toEpochDay(),
            reminderEnabled = true,
            note = "周转借款"
        )

        // 第一次还 ¥1,000，第二次还 ¥500
        val s1 = repo.recordSettlement(
            contactId = wangId,
            direction = MoneyFlowItemKind.LENT_OUT,
            eventType = SettlementEventType.REPAYMENT,
            amountMinor = 100_000L,
            occurredAtEpochMs = nowMs - 86_400_000L * 5,
            note = "第一笔微信转账"
        )
        val s2 = repo.recordSettlement(
            contactId = wangId,
            direction = MoneyFlowItemKind.LENT_OUT,
            eventType = SettlementEventType.REPAYMENT,
            amountMinor = 50_000L,
            occurredAtEpochMs = nowMs - 86_400_000L * 2,
            note = "第二笔支付宝"
        )

        val snap = repo.getSnapshotOnce(today)
        val wang = snap.contacts.single { it.contact.id == wangId }
        val item = wang.items.single { it.item.id == loanId }

        assertEquals(500_000L, item.item.principalMinor) // 原始借款金额绝不被覆盖
        assertEquals(150_000L, item.paidMinor)
        assertEquals(0L, item.waivedMinor)
        assertEquals(350_000L, item.remainingMinor)
        assertEquals(MoneyFlowItemStatus.PARTIAL, item.status)
        assertEquals(2, wang.settlements.size)

        // 严禁写入普通账单表，确保不影响消费统计/预测/续航/年度报告
        assertTrue(db.transactionDao().getAllIncludingDeleted().isEmpty())

        // 禁止超额还款（剩余 ¥3,500，尝试还 ¥3,600 必须抛出异常）
        var overRepayRejected = false
        try {
            repo.recordSettlement(
                contactId = wangId,
                direction = MoneyFlowItemKind.LENT_OUT,
                eventType = SettlementEventType.REPAYMENT,
                amountMinor = 360_000L,
                occurredAtEpochMs = nowMs
            )
        } catch (_: IllegalArgumentException) {
            overRepayRejected = true
        }
        assertTrue(overRepayRejected)

        // 编辑历史还款记录（第一笔由 ¥1,000 改为 ¥1,500）后自动重算
        repo.updateSettlement(
            settlementId = s1,
            amountMinor = 150_000L,
            occurredAtEpochMs = nowMs - 86_400_000L * 5,
            recordAsIncome = false,
            note = "更正金额"
        )
        val afterEdit = repo.getSnapshotOnce(today).contacts.single().items.single()
        assertEquals(200_000L, afterEdit.paidMinor)
        assertEquals(300_000L, afterEdit.remainingMinor)

        // 删除第二笔还款（¥500）后自动重算回 ¥3,500
        repo.deleteSettlement(s2)
        val afterDelete = repo.getSnapshotOnce(today).contacts.single().items.single()
        assertEquals(150_000L, afterDelete.paidMinor)
        assertEquals(350_000L, afterDelete.remainingMinor)
    }

    @Test
    fun bidirectionalDebtsNeverAutoOffsetAndDuplicateNamesUseIndependentIds() = runTest {
        val wangA = repo.createContact(name = "小王", nickname = "同事小王")
        val wangB = repo.createContact(name = "小王", nickname = "高中小王")
        assertTrue(wangA != wangB)

        // 同一人物同时存在两个方向的债务
        repo.createItem(wangA, MoneyFlowItemKind.LENT_OUT, MoneyFlowSubType.ADVANCE, 300_000L, nowMs - 3000L, title = "聚餐垫付")
        repo.createItem(wangA, MoneyFlowItemKind.BORROWED_IN, MoneyFlowSubType.PROXY_PAY, 100_000L, nowMs - 2000L, title = "代购球鞋")
        repo.createItem(wangB, MoneyFlowItemKind.LENT_OUT, MoneyFlowSubType.LOAN, 80_000L, nowMs - 1000L)

        val snap = repo.getSnapshotOnce(today)
        assertEquals(2, snap.contacts.size)
        val summaryA = snap.contacts.first { it.contact.id == wangA }
        val summaryB = snap.contacts.first { it.contact.id == wangB }

        assertTrue(summaryA.hasBidirectionalPersonalDebt)
        assertEquals(300_000L, summaryA.lentOutRemainingMinor)
        assertEquals(100_000L, summaryA.borrowedInRemainingMinor)
        assertEquals(80_000L, summaryB.lentOutRemainingMinor)
        assertEquals(380_000L, snap.totalLentOutRemainingMinor)
        assertEquals(100_000L, snap.totalBorrowedInRemainingMinor)
    }

    @Test
    fun multiLoanFifoAndCustomAllocationAndWaiverAndReborrowAfterFullSettlement() = runTest {
        val cid = repo.createContact(name = "阿杰")
        val loan1 = repo.createItem(
            cid, MoneyFlowItemKind.LENT_OUT, MoneyFlowSubType.LOAN, 200_000L, nowMs - 10_000L,
            title = "第一笔", dueDay = today.plusDays(3).toEpochDay(), reminderEnabled = true
        )
        val loan2 = repo.createItem(
            cid, MoneyFlowItemKind.LENT_OUT, MoneyFlowSubType.LOAN, 300_000L, nowMs - 5_000L,
            title = "第二笔", dueDay = today.plusDays(10).toEpochDay(), reminderEnabled = true
        )

        // 默认 FIFO：一次还 ¥2500，自动结清 loan1 (¥2000) 并归还 loan2 (¥500)
        repo.recordSettlement(cid, MoneyFlowItemKind.LENT_OUT, SettlementEventType.REPAYMENT, 250_000L, nowMs - 2_000L)
        var snap = repo.getSnapshotOnce(today)
        var item1 = snap.allItems.first { it.item.id == loan1 }
        var item2 = snap.allItems.first { it.item.id == loan2 }
        assertEquals(MoneyFlowItemStatus.SETTLED, item1.status)
        assertFalse(item1.item.reminderEnabled) // 结清后自动取消提醒
        assertEquals(250_000L, item2.remainingMinor)

        // 主动免除 loan2 中的 ¥500，绝不虚增已归还金额
        repo.recordSettlement(
            contactId = cid,
            direction = MoneyFlowItemKind.LENT_OUT,
            eventType = SettlementEventType.WAIVER,
            amountMinor = 50_000L,
            occurredAtEpochMs = nowMs - 1_000L,
            customAllocations = listOf(AllocationDraft(loan2, 50_000L)),
            note = "零头免除"
        )
        snap = repo.getSnapshotOnce(today)
        item2 = snap.allItems.first { it.item.id == loan2 }
        assertEquals(50_000L, item2.paidMinor)
        assertEquals(50_000L, item2.waivedMinor)
        assertEquals(200_000L, item2.remainingMinor)

        // 结清剩余 ¥2,000 后自动进入已结清状态
        repo.recordSettlement(cid, MoneyFlowItemKind.LENT_OUT, SettlementEventType.REPAYMENT, 200_000L, nowMs)
        snap = repo.getSnapshotOnce(today)
        val settledContact = snap.contacts.single { it.contact.id == cid }
        assertTrue(settledContact.isAllSettled)
        assertEquals(1, snap.settledContactCount)
        assertEquals(450_000L, settledContact.lentOutRepaidMinor)
        assertEquals(50_000L, settledContact.lentOutWaivedMinor)

        // 结清后再次借款，继续复用原有档案且保留全部历史记录
        repo.createItem(cid, MoneyFlowItemKind.LENT_OUT, MoneyFlowSubType.ADVANCE, 60_000L, nowMs + 1000L, title = "新垫付")
        snap = repo.getSnapshotOnce(today)
        assertEquals(1, snap.contacts.size)
        val reopened = snap.contacts.single { it.contact.id == cid }
        assertEquals(3, reopened.items.size)
        assertEquals(60_000L, reopened.lentOutRemainingMinor)
        assertFalse(reopened.isAllSettled)
    }

    @Test
    fun commercialReceivablesBatchCollectionAutoIncomeSyncAndSpecialNonIncome() = runTest {
        val assetId = assetRepo.createAccount("招商银行卡", AssetAccountKind.BANK_CARD, 0L)
        val clientId = repo.createContact("某某科技", nickname = "品牌市场部", kind = MoneyFlowContactKind.CLIENT)
        val proj1 = repo.createProject(clientId, "产品测评项目")
        val proj2 = repo.createProject(clientId, "品牌宣传片项目")

        // 商业项目款：默认到账自动计入收入
        val rec1 = repo.createItem(
            contactId = clientId,
            kind = MoneyFlowItemKind.RECEIVABLE,
            subType = MoneyFlowSubType.COMMERCIAL,
            amountMinor = 2_000_000L, // ¥20,000
            occurredAtEpochMs = nowMs - 86_400_000L * 5,
            projectId = proj1,
            title = "项目款",
            dueDay = today.minusDays(2).toEpochDay(), // 已逾期 2 天
            autoRecordIncome = true,
            incomePrimaryCategoryId = incomeCatId,
            defaultAssetId = assetId
        )
        // 报销款：默认到账不计入收入
        val reimb = repo.createItem(
            contactId = clientId,
            kind = MoneyFlowItemKind.RECEIVABLE,
            subType = MoneyFlowSubType.REIMBURSEMENT,
            amountMinor = 150_000L, // ¥1,500
            occurredAtEpochMs = nowMs - 86_400_000L * 2,
            projectId = proj2,
            title = "差旅报销款",
            autoRecordIncome = false
        )

        // 未到账前，普通账单表必须为空（绝不提前计入实际收入）
        assertTrue(db.transactionDao().getAllIncludingDeleted().isEmpty())
        val initialSnap = repo.getSnapshotOnce(today)
        assertEquals(1, initialSnap.overdueItemCount)
        assertTrue("差旅报销款" in initialSnap.recentTitleSuggestions)
        assertEquals(2, initialSnap.contacts.single().projectGroups.size)

        // 首次到账 ¥8,000（携带幂等 requestKey 防止重复生成收入账单）
        val reqKey = "collect-req-001"
        val settlementId = repo.recordSettlement(
            contactId = clientId,
            direction = MoneyFlowItemKind.RECEIVABLE,
            eventType = SettlementEventType.RECEIPT,
            amountMinor = 800_000L,
            occurredAtEpochMs = nowMs,
            customAllocations = listOf(AllocationDraft(rec1, 800_000L)),
            recordAsIncome = true,
            incomePrimaryCategoryId = incomeCatId,
            assetId = assetId,
            note = "首期打款",
            requestKey = reqKey
        )
        // 重复提交同一 requestKey 必须幂等返回原记录，严禁生成第二笔收入账单
        val duplicateId = repo.recordSettlement(
            contactId = clientId,
            direction = MoneyFlowItemKind.RECEIVABLE,
            eventType = SettlementEventType.RECEIPT,
            amountMinor = 800_000L,
            occurredAtEpochMs = nowMs,
            customAllocations = listOf(AllocationDraft(rec1, 800_000L)),
            recordAsIncome = true,
            incomePrimaryCategoryId = incomeCatId,
            assetId = assetId,
            requestKey = reqKey
        )
        assertEquals(settlementId, duplicateId)

        val activeTxs = db.transactionDao().getAllIncludingDeleted().filter { !it.isDeleted }
        assertEquals(1, activeTxs.size)
        val generatedTx = activeTxs.single()
        assertEquals(TransactionType.INCOME, generatedTx.type)
        assertEquals(800_000L, generatedTx.amountMinor)
        assertEquals(incomeCatId, generatedTx.primaryCategoryId)
        assertEquals(assetId, assetRepo.getAssetIdForTransaction(generatedTx.id))

        // 剩余未收款应为 ¥12,000
        assertEquals(1_200_000L, repo.getSnapshotOnce(today).allItems.first { it.item.id == rec1 }.remainingMinor)

        // 报销款到账（recordAsIncome = false）：绝不新增收入账单
        repo.recordSettlement(
            contactId = clientId,
            direction = MoneyFlowItemKind.RECEIVABLE,
            eventType = SettlementEventType.RECEIPT,
            amountMinor = 150_000L,
            occurredAtEpochMs = nowMs,
            customAllocations = listOf(AllocationDraft(reimb, 150_000L)),
            recordAsIncome = false
        )
        assertEquals(1, db.transactionDao().getAllIncludingDeleted().count { !it.isDeleted })

        // 编辑首期收款金额（¥8,000 -> ¥9,500）必须同步更新关联收入账单
        repo.updateSettlement(
            settlementId = settlementId,
            amountMinor = 950_000L,
            occurredAtEpochMs = nowMs,
            customAllocations = listOf(AllocationDraft(rec1, 950_000L)),
            recordAsIncome = true,
            incomePrimaryCategoryId = incomeCatId,
            assetId = assetId,
            note = "修正实收"
        )
        assertEquals(950_000L, db.transactionDao().getById(generatedTx.id)?.amountMinor)

        // 核销余款 ¥2,000：绝不虚构收入账单
        repo.recordSettlement(
            contactId = clientId,
            direction = MoneyFlowItemKind.RECEIVABLE,
            eventType = SettlementEventType.WRITE_OFF,
            amountMinor = 200_000L,
            occurredAtEpochMs = nowMs,
            customAllocations = listOf(AllocationDraft(rec1, 200_000L))
        )
        val afterWriteOff = repo.getSnapshotOnce(today).allItems.first { it.item.id == rec1 }
        assertEquals(950_000L, afterWriteOff.paidMinor)
        assertEquals(200_000L, afterWriteOff.waivedMinor)
        assertEquals(850_000L, afterWriteOff.remainingMinor)
        assertEquals(1, db.transactionDao().getAllIncludingDeleted().count { !it.isDeleted })

        // 删除该笔收款记录必须同步软删关联收入账单并恢复待收余额
        repo.deleteSettlement(settlementId, alsoDeleteLinkedIncomeBill = true)
        assertTrue(db.transactionDao().getById(generatedTx.id)!!.isDeleted)
        assertEquals(1_800_000L, repo.getSnapshotOnce(today).allItems.first { it.item.id == rec1 }.remainingMinor)
    }

    @Test
    fun assetBridgeBackupRestoreCsvExportAndRemindersWorkEndToEnd() = runTest {
        val c1 = repo.createContact("林总", kind = MoneyFlowContactKind.CLIENT)
        val c2 = repo.createContact("老陈", kind = MoneyFlowContactKind.PERSON)
        val p1 = repo.createProject(c1, "年度纪录片")
        val recItem = repo.createItem(
            c1, MoneyFlowItemKind.RECEIVABLE, MoneyFlowSubType.COMMERCIAL, 1_500_000L, nowMs,
            projectId = p1, title = "尾款", dueDay = today.plusDays(1).toEpochDay(), reminderEnabled = true,
            reminderDays = "1,0", autoRecordIncome = true, incomePrimaryCategoryId = incomeCatId
        )
        repo.createItem(c2, MoneyFlowItemKind.LENT_OUT, MoneyFlowSubType.LOAN, 400_000L, nowMs)
        repo.createItem(c2, MoneyFlowItemKind.BORROWED_IN, MoneyFlowSubType.LOAN, 120_000L, nowMs)

        // 资产接口头寸区分个人债权、商业应收、个人应付
        val pos = repo.observeAssetPosition().first()
        assertEquals(400_000L, pos.personalReceivableMinor)
        assertEquals(1_500_000L, pos.commercialReceivableMinor)
        assertEquals(120_000L, pos.personalPayableMinor)
        assertEquals(1_780_000L, pos.netClaimPositionMinor)

        // 提醒调度候选计算
        val snap = repo.getSnapshotOnce(today)
        val reminders = computeMoneyFlowReminderCandidates(
            snap.allItems,
            Instant.ofEpochMilli(nowMs),
            ZoneId.systemDefault()
        )
        assertEquals(2, reminders.size) // 提前 1 天 + 当天

        // CSV 导出与公式防注入
        val csvText = String(CsvMoneyFlowExporter.exportToCsvBytes(snap), Charsets.UTF_8)
        assertTrue(csvText.contains("林总"))
        assertTrue(csvText.contains("尾款"))
        assertTrue(csvText.contains("年度纪录片"))

        // 完整备份与恢复往返
        val fakePrefs = FakeUserPreferencesStore()
        val backupRepo = BackupRestoreRepository(db, fakePrefs)
        val backupBytes = backupRepo.createBackupBytes("0.1.0-fusion-r2-v54")
        val inspect = backupRepo.inspectBackup(backupBytes)
        assertTrue(inspect is BackupInspectionResult.Valid)

        // 清空并恢复，验证 100% 还原
        repo.deleteContact(c1)
        repo.deleteContact(c2)
        assertTrue(repo.getSnapshotOnce(today).isEmpty)

        backupRepo.restoreFromBackup(backupBytes)
        val restored = repo.getSnapshotOnce(today)
        assertEquals(2, restored.contacts.size)
        assertEquals(3, restored.allItems.size)
        assertEquals(1_500_000L, restored.totalReceivableRemainingMinor)
        assertEquals(400_000L, restored.totalLentOutRemainingMinor)
        assertEquals(120_000L, restored.totalBorrowedInRemainingMinor)
        assertNotNull(restored.allItems.firstOrNull { it.item.id == recItem })
    }

    @Test
    fun firstPersonConfirmationSentencesEliminateDirectionAmbiguity() {
        val s1 = MoneyFlowEngine.buildCreationConfirmationSentence("小王", MoneyFlowItemKind.LENT_OUT, MoneyFlowSubType.LOAN, 200_000L)
        assertTrue(s1.contains("我借给 小王"))
        val s2 = MoneyFlowEngine.buildCreationConfirmationSentence("小王", MoneyFlowItemKind.BORROWED_IN, MoneyFlowSubType.LOAN, 200_000L)
        assertTrue(s2.contains("小王 借给我"))
        val s3 = MoneyFlowEngine.buildSettlementConfirmationSentence("小王", MoneyFlowItemKind.LENT_OUT, SettlementEventType.REPAYMENT, 50_000L, 150_000L, false)
        assertTrue(s3.contains("小王 还我"))
        val s4 = MoneyFlowEngine.buildSettlementConfirmationSentence("小王", MoneyFlowItemKind.BORROWED_IN, SettlementEventType.REPAYMENT, 50_000L, 150_000L, false)
        assertTrue(s4.contains("我还 小王"))
        val s5 = MoneyFlowEngine.buildSettlementConfirmationSentence("某某科技", MoneyFlowItemKind.RECEIVABLE, SettlementEventType.RECEIPT, 800_000L, 1_200_000L, true)
        assertTrue(s5.contains("自动生成一笔"))
    }

    @Test
    fun stressTestManyContactsAndRecordsMaintainsExactTotalsAndSearchSort() = runTest {
        repeat(25) { idx ->
            val cid = repo.createContact(
                name = "往来对象$idx",
                kind = if (idx % 3 == 0) MoneyFlowContactKind.CLIENT else MoneyFlowContactKind.PERSON
            )
            repo.createItem(
                contactId = cid,
                kind = when (idx % 3) {
                    0 -> MoneyFlowItemKind.RECEIVABLE
                    1 -> MoneyFlowItemKind.LENT_OUT
                    else -> MoneyFlowItemKind.BORROWED_IN
                },
                subType = if (idx % 3 == 0) MoneyFlowSubType.COMMERCIAL else MoneyFlowSubType.LOAN,
                amountMinor = (idx + 1) * 10_000L,
                occurredAtEpochMs = nowMs - idx * 60_000L,
                dueDay = today.plusDays((idx - 5).toLong()).toEpochDay()
            )
        }
        val snap = repo.getSnapshotOnce(today)
        assertEquals(25, snap.contacts.size)
        val searched = MoneyFlowEngine.filterAndSortContacts(
            snap.contacts, MoneyFlowScope.ALL, MoneyFlowFilter.ALL, "往来对象12", MoneyFlowSort.AMOUNT_DESC
        )
        assertEquals(1, searched.size)
        val overdueOnly = MoneyFlowEngine.filterAndSortContacts(
            snap.contacts, MoneyFlowScope.ALL, MoneyFlowFilter.OVERDUE, "", MoneyFlowSort.DUE_DATE_ASC
        )
        assertEquals(5, overdueOnly.size)
    }

    private class FakeUserPreferencesStore : UserPreferencesStore {
        private val auto = MutableStateFlow(false)
        private val side = MutableStateFlow(NavRailSide.RIGHT)
        private val oneOff = MutableStateFlow(false)
        private val runway = MutableStateFlow(RunwaySettings())
        override val isAutoAccountingEnabled: Flow<Boolean> = auto
        override val navRailSide: Flow<NavRailSide> = side
        override val livingCostIncludeOneOff: Flow<Boolean> = oneOff
        override val runwaySettings: Flow<RunwaySettings> = runway
        override suspend fun setAutoAccountingEnabled(enabled: Boolean) { auto.value = enabled }
        override suspend fun setNavRailSide(side: NavRailSide) { this.side.value = side }
        override suspend fun setLivingCostIncludeOneOff(include: Boolean) { oneOff.value = include }
        override suspend fun replaceRunwaySettings(settings: RunwaySettings) { runway.value = settings }
    }
}
