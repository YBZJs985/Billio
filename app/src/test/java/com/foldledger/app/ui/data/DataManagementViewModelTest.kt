package com.foldledger.app.ui.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.data.UserPreferencesStore
import com.foldledger.app.core.data.backup.BackupRestoreRepository
import com.foldledger.app.core.data.backup.SafetyBackups
import com.foldledger.app.core.data.importer.CategoryMappingDecision
import com.foldledger.app.core.data.importer.CategoryMappingKey
import com.foldledger.app.core.data.importer.DuplicateAction
import com.foldledger.app.core.data.importer.ImportExecutionRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class DataManagementViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var database: FoldLedgerDatabase
    private lateinit var ledgerRepository: LocalLedgerRepository
    private lateinit var viewModel: DataManagementViewModel
    private val prefs = FakePrefs()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        ledgerRepository = LocalLedgerRepository(database)
        val importRepo = ImportExecutionRepository(database)
        val backupRepo = BackupRestoreRepository(database, prefs)
        viewModel = DataManagementViewModel(
            importRepository = importRepo,
            backupRepository = backupRepo,
            ioDispatcher = testDispatcher,
            zoneId = ZoneOffset.UTC
        )
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    @Test
    fun qianjiSkipsManualMappingAndSeparatesHistoricalRepayments() = runTest {
        val bytes = """
            ID,时间,账本,分类,二级分类,类型,金额,币种,账户1,账户2,备注,优惠券
            124,2026-12-01 10:00:00,旅行,早餐,咖啡,支出,14,CNY,花呗
            125,2026-12-02 10:00:00,旅行,还款,,还款,14,CNY,储蓄卡,花呗
        """.trimIndent().toByteArray()
        viewModel.openImportWizard()
        viewModel.onImportFileLoaded("renamed.csv", bytes)
        val state = viewModel.uiState.first { it.commitReport != null || it.errorMessage != null }
        assertEquals(ImportWizardStep.RESULT_REPORT, state.wizardStep)
        val report = requireNotNull(state.commitReport)
        assertEquals(2, report.importedCount)
        assertEquals(1, report.repaymentCount)
        assertEquals(1400L, report.importedExpenseMinor)
        assertEquals(0L, report.importedIncomeMinor)
    }

    @Test
    fun fullImportWizardFlow_createsMappedCategoriesPreservesPreviewAndRollsBackSafely() = runTest {
        ledgerRepository.ensureDefaultCategoriesSeeded()
        val csv = """
            账本,日期,分类,类型,金额,计入收支,计入预算,备注
            系统账本,2026-11-10 12:00:00,充电,支出,-41.27,是,是,家充电费
            系统账本,2026-11-11 09:00:00,关键帧,收入,10000.00,是,-,月薪
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        viewModel.openImportWizard()
        viewModel.onImportFileLoaded("sample.csv", csv)

        val analyzedState = viewModel.uiState.first { it.analysis != null }
        assertEquals(ImportWizardStep.COLUMN_MAPPING, analyzedState.wizardStep)
        assertEquals(2, analyzedState.analysis!!.candidates.size)

        // 确认预览前数据库未修改
        assertEquals(0, database.transactionDao().getAllActiveForDedup().size)

        // 手动修改“充电”为新建一级分类并使用 316 扩展图标 a10_charging
        val chargeKey = CategoryMappingKey(TransactionType.EXPENSE, "充电", null)
        viewModel.updateCategoryDecision(
            chargeKey,
            CategoryMappingDecision.CreateNewPrimary(name = "A10充电", iconKey = "a10_charging")
        )
        viewModel.setDuplicateAction(2, DuplicateAction.KEEP)
        viewModel.goToStep(ImportWizardStep.PREVIEW_CONFIRM)
        assertEquals(0, database.transactionDao().getAllActiveForDedup().size)

        viewModel.confirmAndRunImport()
        val doneState = viewModel.uiState.first { it.wizardStep == ImportWizardStep.RESULT_REPORT }
        val report = doneState.commitReport
        assertNotNull(report)
        assertEquals(2, report!!.importedCount)
        assertEquals(4127L, report.importedExpenseMinor)
        assertEquals(1000000L, report.importedIncomeMinor)

        val chargeCat = database.categoryDao().getAllActiveOnce().first { it.name == "A10充电" }
        assertEquals("a10_charging", chargeCat.iconKey)
        assertEquals(2, database.transactionDao().getAllActiveForDedup().size)

        // 编辑其中一笔后撤销批次，已编辑记录被保护保留
        val chargeTx = database.transactionDao().getAllActiveForDedup().first { it.note == "家充电费" }
        ledgerRepository.updateTransaction(
            id = chargeTx.id,
            type = chargeTx.type,
            amountMinor = 4200L,
            primaryCategoryId = chargeTx.primaryCategoryId,
            subCategoryId = chargeTx.subCategoryId,
            note = "家充电费(手动修正)",
            occurredAtEpochMs = chargeTx.occurredAtEpochMs
        )
        viewModel.requestBatchRollback(report.batchId)
        val previewState = viewModel.uiState.first { it.pendingRollbackPreview != null }
        assertEquals(1, previewState.pendingRollbackPreview!!.editedTransactions.size)
        assertEquals(1, previewState.pendingRollbackPreview!!.untouchedCount)

        viewModel.confirmBatchRollback(report.batchId, includeEdited = false)
        // Room commits on its transaction executor even with an unconfined test dispatcher.
        val settled = viewModel.uiState.first { !it.isBusy }
        assertEquals(null, settled.errorMessage)
        assertEquals(null, settled.pendingRollbackPreview)
        val remaining = database.transactionDao().getAllActiveForDedup()
        assertEquals(1, remaining.size)
        assertTrue(remaining.single().note.contains("手动修正"))
    }

    @Test
    fun csvExportRangeValidation_rejectsMalformedAndInvertedDates() {
        viewModel.setCsvUseCustomRange(true)
        viewModel.setCsvUseCustomRange(true)
        assertTrue(viewModel.validateAndPrepareCsvExportRange().isFailure)
        viewModel.updateCsvStartDateText("2026-02-30")
        viewModel.updateCsvEndDateText("2026-03-01")
        val invalidDate = viewModel.validateAndPrepareCsvExportRange()
        assertTrue(invalidDate.isFailure)
        assertTrue(viewModel.uiState.value.errorMessage?.contains("YYYY-MM-DD") == true)

        viewModel.updateCsvStartDateText("2026-12-10")
        viewModel.updateCsvEndDateText("2026-12-01")
        val inverted = viewModel.validateAndPrepareCsvExportRange()
        assertTrue(inverted.isFailure)
        assertTrue(viewModel.uiState.value.errorMessage?.contains("不能晚于") == true)

        viewModel.updateCsvStartDateText("2026-11-01")
        viewModel.updateCsvEndDateText("2026-11-30")
        val valid = viewModel.validateAndPrepareCsvExportRange()
        assertTrue(valid.isSuccess)
        assertEquals(java.time.LocalDate.of(2026, 11, 1) to java.time.LocalDate.of(2026, 11, 30), viewModel.currentPendingCsvRange())
    }

    @Test
    fun safetyCopyRequiresInspectionAndFreshConfirmationBeforeReplacingLedger() = runTest {
        val dir = Files.createTempDirectory("restore-test").toFile()
        try {
            val empty = viewModel.generateBackupBytes()
            ledgerRepository.ensureDefaultCategoriesSeeded()
            val before = database.categoryDao().getAllOnce().sortedBy { it.id }
            assertTrue(before.isNotEmpty())
            viewModel.openDataManagement()
            viewModel.inspectRestoreFile(empty)
            assertNotNull(viewModel.uiState.first { !it.isBusy }.pendingRestorePreview)
            viewModel.confirmRestoreBackup(dir)
            viewModel.confirmRestoreBackup(dir)
            assertEquals(null, viewModel.uiState.first { !it.isBusy }.errorMessage)
            assertTrue(database.categoryDao().getAllOnce().isEmpty())

            val snapshot = SafetyBackups.list(dir).single().file
            viewModel.inspectSafetyBackup(snapshot)
            assertNotNull(viewModel.uiState.first { !it.isBusy }.pendingRestorePreview)
            viewModel.dismissRestorePreview()
            viewModel.confirmRestoreBackup(dir)
            assertTrue(database.categoryDao().getAllOnce().isEmpty())
            assertEquals(1, SafetyBackups.list(dir).size)

            viewModel.inspectSafetyBackup(snapshot)
            assertNotNull(viewModel.uiState.first { !it.isBusy }.pendingRestorePreview)
            prefs.failWrite = true
            viewModel.confirmRestoreBackup(dir)
            val result = viewModel.uiState.first { !it.isBusy }
            assertNotNull(result.restoreWarning)
            assertEquals(null, result.statusMessage)
            assertEquals(before, database.categoryDao().getAllOnce().sortedBy { it.id })
            assertEquals(2, SafetyBackups.list(dir).size)
        } finally {
            dir.listFiles()?.forEach { it.delete() }
            dir.delete()
        }
    }

    @Test
    fun brokenSnapshotAndUnwritableSafetyDirectoryLeaveCurrentLedgerUntouched() = runTest {
        val dir = Files.createTempDirectory("invalid-restore-test").toFile()
        try {
            val empty = viewModel.generateBackupBytes()
            ledgerRepository.ensureDefaultCategoriesSeeded()
            val before = database.categoryDao().getAllOnce().sortedBy { it.id }
            viewModel.openDataManagement()
            val corrupt = dir.resolve("safety_before_restore_1.flbak").apply { writeText("broken") }
            dir.resolve("snapshot-incomplete.tmp").writeText("not published")
            dir.resolve("other.flbak").writeBytes(empty)
            assertEquals(corrupt, SafetyBackups.list(dir).single().file)
            viewModel.inspectSafetyBackup(corrupt)
            val invalid = viewModel.uiState.first { !it.isBusy }
            assertNotNull(invalid.errorMessage)
            assertEquals(null, invalid.pendingRestorePreview)
            viewModel.inspectRestoreFile(empty)
            assertNotNull(viewModel.uiState.first { !it.isBusy }.pendingRestorePreview)
            viewModel.confirmRestoreBackup(corrupt)
            assertNotNull(viewModel.uiState.first { !it.isBusy }.errorMessage)
            assertEquals(before, database.categoryDao().getAllOnce().sortedBy { it.id })
            assertEquals("broken", corrupt.readText())
        } finally {
            dir.listFiles()?.forEach { it.delete() }
            dir.delete()
        }
    }

    @Test fun walletsAndBankAutoImportNoMappingAndNoDuplicateBatch() = runTest {
        ledgerRepository.ensureDefaultCategoriesSeeded()
        suspend fun select(csv: String) {
            viewModel.openPaymentImport()
            viewModel.onImportFileLoaded("test.csv",csv.toByteArray())
            val state = viewModel.uiState.first { !it.isImportWizardOpen || it.errorMessage!=null || it.analysis!=null && it.wizardStep!=ImportWizardStep.IMPORTING }
            assertTrue(state.errorMessage ?: state.wizardStep.name,!state.isImportWizardOpen)
        }
        val wallet = "交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注\n2026-12-16 12:30:15,商户消费,麦当劳,套餐,支出,32.80,零钱,支付成功,WX0001,abc,/"
        select(wallet)
        select(wallet)
        select("交易时间,交易分类,交易对方,商品说明,收/支,金额（元）,交易状态,交易订单号\n2026-12-16 16:01:01,交通出行,停车服务,停车费,支出,6.00,交易成功,ALI0001")
        select("交易日期,交易时间,对方户名,摘要,借方发生额,贷方发生额\n2026-12-14,09:02:01,单位,代发工资,,3000\n2026-12-14,11:40:04,店铺,不明商品,5,")
        val rows=database.transactionDao().getAllActiveForDedup()
        val names=database.categoryDao().getAllActiveOnce().associate { it.id to it.name }
        assertEquals(4,rows.size)
        assertEquals("餐饮",names[rows.single { it.amountMinor==3280L }.primaryCategoryId])
        assertEquals("停车",names[rows.single { it.amountMinor==600L }.subCategoryId])
        assertEquals("工资",names[rows.single { it.type==TransactionType.INCOME }.primaryCategoryId])
        assertEquals("其他",names[rows.single { it.amountMinor==500L }.primaryCategoryId])
        assertEquals(3,ImportExecutionRepository(database).observeImportBatches().first().size)
    }

    @Test fun settledPacketsPostOnceEvenWhenOtherRowsArePending() = runTest {
        ledgerRepository.ensureDefaultCategoriesSeeded()
        val csv = """
            交易时间,交易类型,交易对方,商品,收/支,金额(元),当前状态,交易单号
            2026-12-16 13:01:00,微信红包（单发）,甲,/,支出,8.88,支付成功,OUT
            2026-12-16 13:01:01,微信红包,乙,/,收入,8.88,已存入零钱,IN
            2026-12-16 13:03:00,转账,甲,/,支出,18,等待对方确认收钱,PENDING
        """.trimIndent()
        repeat(2) { attempt ->
            viewModel.openPaymentImport()
            viewModel.onImportFileLoaded("wechat.csv",csv.toByteArray())
            val result=viewModel.uiState.first { it.commitReport!=null || it.errorMessage!=null }
            assertEquals(if (attempt==0) 2 else 0,result.commitReport?.importedCount)
            assertEquals(1,result.analysis?.issues?.size)
            viewModel.closeImportWizard()
        }
        val rows=database.transactionDao().getAllActiveForDedup()
        assertEquals(2,rows.size)
        assertEquals(setOf(TransactionType.EXPENSE,TransactionType.INCOME),rows.map { it.type }.toSet())
        assertTrue(rows.all { it.note.contains("红包") && it.amountMinor==888L })
    }

    @Test fun paymentIssuesDoNotBlockValidRows() = runTest {
        ledgerRepository.ensureDefaultCategoriesSeeded()
        val csv = """
            交易时间,交易类型,交易对方,商品,收/支,金额(元),当前状态,交易单号
            2026-12-16 12:30:15,商户消费,饭店,套餐,支出,18,支付成功,GOOD
            2026-12-16 13:00:01,商户消费,饭店,套餐,支出,18,已全额退款,CANCEL
            2026-12-16 14:00:01,转账,甲,/,支出,18,对方已收钱,TRANSFER
            2026-12-16 15:00:01,群收款,乙,/,收入,18,已存入零钱,AA
            2026-12-16 15:01:01,商户消费,店铺,/,支出,错误,支付成功,BAD
        """.trimIndent()
        viewModel.openImportWizard()
        viewModel.onImportFileLoaded("wechat.csv",csv.toByteArray())
        val state=viewModel.uiState.first { it.commitReport!=null || it.errorMessage!=null || it.wizardStep==ImportWizardStep.COLUMN_MAPPING }
        assertEquals(ImportWizardStep.RESULT_REPORT,state.wizardStep)
        assertEquals(1,state.commitReport?.importedCount)
        assertEquals(4,state.analysis?.issues?.size)
        assertEquals(1,database.transactionDao().getAllActiveForDedup().size)
    }

    private class FakePrefs : UserPreferencesStore {
        var failWrite = false
        private val auto = MutableStateFlow(false)
        private val side = MutableStateFlow(NavRailSide.RIGHT)
        override val isAutoAccountingEnabled: Flow<Boolean> = auto
        override val navRailSide: Flow<NavRailSide> = side
        override suspend fun setAutoAccountingEnabled(enabled: Boolean) {
            auto.value = enabled
        }
        override suspend fun setNavRailSide(side: NavRailSide) {
            check(!failWrite)
            this.side.value = side
        }
    }
}
