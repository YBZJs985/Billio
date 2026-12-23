package com.foldledger.app.core.data.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.data.UserPreferencesStore
import com.foldledger.app.core.data.importer.DuplicateAction
import com.foldledger.app.core.data.importer.ImportExecutionPlan
import com.foldledger.app.core.data.importer.ImportExecutionRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.model.PendingAutoRecordStatus
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.Flow
import com.foldledger.app.core.data.cost.RunwayDatedAmount
import com.foldledger.app.core.data.cost.RunwayFixedPlan
import com.foldledger.app.core.data.cost.RunwaySettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import com.foldledger.app.core.reimbursement.*
import com.foldledger.app.core.data.cost.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.zip.GZIPOutputStream

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class BackupRestoreAndCsvExportTest {

    private lateinit var context: Context
    private lateinit var sourceDb: FoldLedgerDatabase
    private lateinit var targetDb: FoldLedgerDatabase
    private lateinit var sourcePrefs: FakePreferencesStore
    private lateinit var targetPrefs: FakePreferencesStore
    private lateinit var sourceBackupRepo: BackupRestoreRepository
    private lateinit var targetBackupRepo: BackupRestoreRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        sourceDb = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        targetDb = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        sourcePrefs = FakePreferencesStore()
        targetPrefs = FakePreferencesStore()
        sourceBackupRepo = BackupRestoreRepository(sourceDb, sourcePrefs)
        targetBackupRepo = BackupRestoreRepository(targetDb, targetPrefs)
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun referencedBillWebpTravelsWithBackup() = runTest {
        val store = com.foldledger.app.core.data.LocalBillIcons(context)
        val ledger = LocalLedgerRepository(sourceDb)
        ledger.ensureDefaultCategoriesSeeded()
        val dining = sourceDb.categoryDao().getAllOnce().first { it.name == "餐饮" }
        val image = android.graphics.Bitmap.createBitmap(32, 48, android.graphics.Bitmap.Config.ARGB_8888)
        image.eraseColor(android.graphics.Color.CYAN)
        val file = store.save(image)
        val local = com.foldledger.app.core.data.DisplayIcon("LOCAL_IMAGE", file)
        val id = ledger.recordTransaction(TransactionType.EXPENSE, 1300, dining.id, null, "小店", 1735603200000,
            iconChoice = com.foldledger.app.core.data.IconChoice(local, "小店"))
        val bytes = BackupRestoreRepository(sourceDb, sourcePrefs, billIcons = store).createBackupBytes()
        sourceDb.icons().clear()
        com.foldledger.app.core.data.TransactionIconMatcher.change(sourceDb, id, com.foldledger.app.core.data.IconChoice(null))
        assertTrue(store.deleteUnused(sourceDb, file))
        BackupRestoreRepository(targetDb, targetPrefs, billIcons = store).restoreFromBackup(bytes)
        assertEquals(file, targetDb.icons().all().single().iconValue)
        assertEquals(192, requireNotNull(store.load(file)).width)
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun accountPhotosTravelWithBackupAndProtectSharedFiles() = runTest {
        val store = com.foldledger.app.core.data.LocalBillIcons(context)
        val source = com.foldledger.app.core.data.assets.AssetAccountRepository(sourceDb)
        val image = android.graphics.Bitmap.createBitmap(64, 32, android.graphics.Bitmap.Config.ARGB_8888)
        image.eraseColor(android.graphics.Color.RED)
        val file = store.save(image)
        val accounts = com.foldledger.app.core.database.entity.AccountGroup.entries.map { group ->
            source.saveAccount(com.foldledger.app.core.database.entity.AssetAccountEntity(
                name = group.name, accountGroup = group, brandIconKey = file))
        }
        assertFalse(store.deleteUnused(sourceDb, file))
        val bytes = BackupRestoreRepository(sourceDb, sourcePrefs, billIcons = store).createBackupBytes()
        accounts.forEach { source.deleteAccount(it) }
        assertTrue(store.deleteUnused(sourceDb, file))
        assertNull(store.load(file))
        BackupRestoreRepository(targetDb, targetPrefs, billIcons = store).restoreFromBackup(bytes)
        val restored = targetDb.assetAccountDao().getAllAccountsOnce()
        assertEquals(4, restored.count { it.brandIconKey == file })
        assertEquals("FLEXIBLE", restored.single { it.accountGroup.name == "SAVINGS_POCKET" }.pocket?.payoutCycle?.name)
        assertEquals(192, requireNotNull(store.load(file)).height)
        assertFalse(store.deleteUnused(targetDb, file))
    }

    @Test fun standaloneSavingsAndNotesSurviveRepeatedRestore() = runTest {
        val repo = com.foldledger.app.core.data.assets.AssetAccountRepository(sourceDb)
        val id = repo.saveAccount(com.foldledger.app.core.database.entity.AssetAccountEntity(
            name = "年车险", accountGroup = com.foldledger.app.core.database.entity.AccountGroup.SAVINGS_POCKET,
            pocket = com.foldledger.app.core.database.entity.PocketRule(standalone = true, everyDays = 3)))
        repo.pockets.move(id, 2000, "存款")
        repo.pockets.move(id, -123, "取出")
        repo.saveAccount(sourceDb.assetAccountDao().getById(id)!!.copy(includeInNetWorth = false),
            com.foldledger.app.core.data.assets.JarBalanceEdit(1877, 750))
        val bytes = sourceBackupRepo.createBackupBytes()
        repeat(2) { targetBackupRepo.restoreFromBackup(bytes) }
        assertEquals(sourceDb.assetAccountDao().entries(), targetDb.assetAccountDao().entries())
        assertEquals(false, targetDb.assetAccountDao().getById(id)!!.includeInNetWorth)
        assertEquals(750L, com.foldledger.app.core.data.assets.AssetAccountRepository(targetDb).snapshot()
            .accounts.single { it.account.id == id }.currentBalanceMinor)
    }

    @Test fun iconSnapshotsRulesAndExplicitResetsRoundTrip() = runTest {
        sourcePrefs.saveBudget(com.foldledger.app.core.data.MonthlyBudget(300000, 15))
        val ledger = LocalLedgerRepository(sourceDb)
        ledger.ensureDefaultCategoriesSeeded()
        val dining = sourceDb.categoryDao().getAllOnce().first { it.name == "餐饮" }
        val id = ledger.recordTransaction(TransactionType.EXPENSE, 2800, dining.id, null, "麦当劳", 1735603200000)
        val bytes = sourceBackupRepo.createBackupBytes()
        targetBackupRepo.restoreFromBackup(bytes)
        assertEquals(sourcePrefs.budget.value, targetPrefs.budget.value)
        assertEquals("mcdonalds", targetDb.transactionDao().getById(id)?.customIconValue)
        val local = com.foldledger.app.core.data.DisplayIcon("LOCAL_IMAGE", "icon_" + "a".repeat(32) + ".webp")
        ledger.recordTransaction(TransactionType.EXPENSE, 1300, dining.id, null, "楼下", 1735603200000,
            iconChoice = com.foldledger.app.core.data.IconChoice(local, "楼下"))
        com.foldledger.app.core.data.TransactionIconMatcher.change(sourceDb, id, com.foldledger.app.core.data.IconChoice(null))
        targetBackupRepo.restoreFromBackup(sourceBackupRepo.createBackupBytes())
        assertEquals(sourceDb.icons().all(), targetDb.icons().all())
        assertEquals(sourceDb.transactionDao().getAllIncludingDeleted(), targetDb.transactionDao().getAllIncludingDeleted())
    }

    @Test fun v17PayloadWithoutDisplayFieldsOrBudgetRetainsChecksumAndCategory() = runTest {
        val ledger = LocalLedgerRepository(sourceDb)
        ledger.ensureDefaultCategoriesSeeded()
        val dining = sourceDb.categoryDao().getAllOnce().first { it.name == "餐饮" }
        val id = ledger.recordTransaction(TransactionType.EXPENSE, 2800, dining.id, null, "麦当劳", 1735603200000)
        val envelope = (sourceBackupRepo.inspectBackup(sourceBackupRepo.createBackupBytes()) as BackupInspectionResult.Valid).envelope
        val codec = Json { encodeDefaults = true }
        val payload = envelope.payload.copy(
            transactions = envelope.payload.transactions.map { it.copy(customIconType = null, customIconValue = null) },
            preferences = envelope.payload.preferences.copy(budget = null)
        )
        val json = codec.encodeToString(payload)
        for (key in listOf("budget", "merchantIconRules", "billIconImages", "customIconType", "customIconValue", "iconLocked")) {
            assertFalse(key, json.contains("\"" + key + "\""))
        }
        val checksum = com.foldledger.app.core.data.importer.StatementImportEngine.sha256Hex(json.toByteArray())
        val bytes = codec.encodeToString(envelope.copy(payload = payload, dbSchemaVersion = 17, payloadSha256 = checksum)).toByteArray()
        targetBackupRepo.restoreFromBackup(bytes)
        val old = requireNotNull(targetDb.transactionDao().getById(id))
        assertEquals(dining.id, old.primaryCategoryId)
        assertEquals("麦当劳", old.note)
        assertTrue(old.customIconType == null && old.customIconValue == null && !old.iconLocked)
        assertEquals(1, com.foldledger.app.core.data.TransactionIconMatcher.matchHistory(targetDb))
        assertEquals("mcdonalds", targetDb.transactionDao().getById(id)?.customIconValue)
    }

    @Test fun oldPendingEncodingAndNewEvidenceRoundTrip() = runTest {
        val pending = PendingAutoRecordEntity(
            sourcePackage = "com.tencent.mm", ruleId = "merchant", detectedType = TransactionType.EXPENSE,
            amountMinor = 1980, dedupKey = "legacy", detectedAtEpochMs = 100, updatedAtEpochMs = 100
        )
        val id = sourceDb.pendingAutoRecordDao().insert(pending)
        val legacy = sourceBackupRepo.createBackupBytes()
        val raw = java.util.zip.GZIPInputStream(legacy.inputStream()).bufferedReader().use { it.readText() }
        assertFalse(raw.contains("tradeKey"))
        val old = raw.replace("\"dbSchemaVersion\":${BackupEnvelope.CURRENT_DB_SCHEMA_VERSION}", "\"dbSchemaVersion\":15").toByteArray()
        assertTrue(targetBackupRepo.inspectBackup(old) is BackupInspectionResult.Valid)
        sourceDb.pendingAutoRecordDao().insert(pending.copy(dedupKey = "second", tradeKey = "trade",
            sessionKey = "flow", originalMinor = 1980, possibleId = id, possibleCount = 1L))
        targetBackupRepo.restoreFromBackup(sourceBackupRepo.createBackupBytes())
        assertEquals(sourceDb.pendingAutoRecordDao().getAllOnce(), targetDb.pendingAutoRecordDao().getAllOnce())
    }

    @After
    fun tearDown() {
        sourceDb.close()
        targetDb.close()
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun v7RoundTripPreservesItemAllocationPhotoAndADeletedSource() = runTest {
        val ledger = LocalLedgerRepository(sourceDb)
        ledger.ensureDefaultCategoriesSeeded()
        val category = sourceDb.categoryDao().getAllOnce().first { it.type == TransactionType.EXPENSE && it.parentId == null }
        val bill = ledger.recordTransaction(TransactionType.EXPENSE, 1479, category.id, null, "合成物品", 1735603200000)
        val stored = requireNotNull(sourceDb.transactionDao().getById(bill))
        assertTrue(ledger.softDeleteTransaction(bill))
        val day = LocalDate.of(2024, 12, 31).toEpochDay()
        val item = com.foldledger.app.core.database.entity.LifecycleItemEntity("fixture", "相机", "camera", "photo_camera", day, false, milestoneFlags = 7)
        val link = com.foldledger.app.core.database.entity.LifecycleLinkEntity("link", item.id, bill, stored.createdAtEpochMs, "purchase", 1000)
        val bitmap = android.graphics.Bitmap.createBitmap(16, 12, android.graphics.Bitmap.Config.ARGB_8888)
        val output = ByteArrayOutputStream()
        assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, output))
        bitmap.recycle()
        sourceDb.lifecycleDao().saveItem(item)
        sourceDb.lifecycleDao().saveLink(link)
        sourceDb.lifecycleDao().savePhoto(com.foldledger.app.core.database.entity.LifecyclePhotoEntity(item.id, output.toByteArray()))
        val bytes = sourceBackupRepo.createBackupBytes()
        assertEquals(BackupEnvelope.CURRENT_DB_SCHEMA_VERSION, (targetBackupRepo.inspectBackup(bytes) as BackupInspectionResult.Valid).envelope.dbSchemaVersion)
        targetBackupRepo.restoreFromBackup(bytes)
        assertEquals(listOf(item), targetDb.lifecycleDao().items())
        assertEquals(listOf(link), targetDb.lifecycleDao().links())
        assertTrue(output.toByteArray().contentEquals(targetDb.lifecycleDao().photos().single().image))
        assertTrue(requireNotNull(targetDb.transactionDao().getById(bill)).isDeleted)
    }

    @Test
    fun satisfactionBackupKeepsTheOriginalBillAndOptionalReason() = runTest {
        val ledger = LocalLedgerRepository(sourceDb)
        ledger.ensureDefaultCategoriesSeeded()
        val category = sourceDb.categoryDao().getAllOnce().first { it.type == TransactionType.EXPENSE && it.parentId == null }
        val id = ledger.recordTransaction(TransactionType.EXPENSE, 5000, category.id, null, "合成消费", 1735603200000)
        val reviews = com.foldledger.app.core.data.ConsumptionReviewRepository(sourceDb)
        reviews.save(id, com.foldledger.app.core.data.ReviewMood.RECONSIDER, "合成原因")
        targetBackupRepo.restoreFromBackup(sourceBackupRepo.createBackupBytes())
        assertEquals(sourceDb.reviewDao().all(), targetDb.reviewDao().all())
        assertEquals(id, targetDb.reviewDao().all().single().billId)
    }

    @Test
    fun priceTrackingKeepsStableBillAssociationsOnRestore() = runTest {
        val ledger = LocalLedgerRepository(sourceDb)
        ledger.ensureDefaultCategoriesSeeded()
        val category = sourceDb.categoryDao().getAllOnce().first { it.type == TransactionType.EXPENSE && it.parentId == null }
        val id = ledger.recordTransaction(TransactionType.EXPENSE, 5000, category.id, null, "合成购买", 1735603200000)
        val repository = com.foldledger.app.core.data.PriceTrackingRepository(sourceDb)
        val original = repository.create("合成商品", "原规格", com.foldledger.app.core.data.PriceDimension.MASS)
        val corrected = repository.create("合成商品", "改正规格", com.foldledger.app.core.data.PriceDimension.MASS)
        repository.save(id, original, 4500, 250000)
        repository.save(id, corrected, 4250, 500000)
        targetBackupRepo.restoreFromBackup(sourceBackupRepo.createBackupBytes())
        assertEquals(2, targetDb.priceDao().products().size)
        assertEquals(com.foldledger.app.core.database.entity.PriceObservation(id, corrected, 4250, 500000), targetDb.priceDao().observation(id))
    }

    @Test
    fun workTimeSettingsAreRestoredByTheCompleteSnapshot() = runTest {
        val profile = com.foldledger.app.core.database.entity.ConsumptionTimeProfile(monthlyIncomeMinor = 1_280_000, workDays = 22, dailyMinutes = 480)
        sourceDb.consumptionTimeDao().save(profile)
        assertNull(targetDb.consumptionTimeDao().profile())
        targetBackupRepo.restoreFromBackup(sourceBackupRepo.createBackupBytes())
        assertEquals(profile, targetDb.consumptionTimeDao().profile())
        sourceDb.consumptionTimeDao().clear()
        targetBackupRepo.restoreFromBackup(sourceBackupRepo.createBackupBytes())
        assertNull(targetDb.consumptionTimeDao().profile())
    }

    @Test
    fun refundRelationshipsAndDetachedCashRoundTrip() = runTest {
        val ledger = LocalLedgerRepository(sourceDb)
        ledger.ensureDefaultCategoriesSeeded()
        val categories = sourceDb.categoryDao().getAllOnce()
        val debit = categories.first { it.type == TransactionType.EXPENSE && it.parentId == null }
        val income = categories.first { it.type == TransactionType.INCOME && it.parentId == null }
        val charged = Instant.parse("2025-01-30T00:00:00Z").toEpochMilli()
        val original = ledger.recordTransaction(TransactionType.EXPENSE, 10000, debit.id, null, "商品", charged)
        val existing = ledger.recordTransaction(TransactionType.INCOME, 2000, income.id, null, "售后", charged)
        val refund = com.foldledger.app.core.data.RefundRepository(sourceDb, zone = { ZoneOffset.UTC })
        refund.record(original, 4000, LocalDate.parse("2025-02-04"), "部分到账", "save-1")
        refund.bind(original, existing)
        refund.revoke(existing)
        targetBackupRepo.restoreFromBackup(sourceBackupRepo.createBackupBytes())
        assertEquals(sourceDb.refundDao().links(), targetDb.refundDao().links())
        assertEquals(sourceDb.transactionDao().getAllIncludingDeleted(), targetDb.transactionDao().getAllIncludingDeleted())
    }

    @Test
    fun fullBackupAndRestoreToEmptyDatabase_restoresAllBusinessDataAndPreferences() = runTest {
        val ledgerRepo = LocalLedgerRepository(sourceDb)
        val importRepo = ImportExecutionRepository(sourceDb)
        ledgerRepo.ensureDefaultCategoriesSeeded()

        val customPrimary = ledgerRepo.createCategory(TransactionType.EXPENSE, null, "车车", "a10_accessories")
        val customSub = ledgerRepo.createCategory(TransactionType.EXPENSE, customPrimary, "充电", "a10_charging")
        ledgerRepo.reorderCategories(listOf(customPrimary))
        ledgerRepo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountMinor = 4127L,
            primaryCategoryId = customPrimary,
            subCategoryId = customSub,
            note = "家充电费",
            occurredAtEpochMs = Instant.parse("2026-12-02T20:00:00Z").toEpochMilli()
        )

        val csv = """
            日期,类型,一级分类,金额,备注
            2026-11-10 09:00:00,收入,工资,9500.00,十一月薪资
            2026-12-01 10:00:00,支出,日用,0.00,零元历史账单
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)
        val analysis = importRepo.analyzeBytes(csv, "import_src.csv", zoneId = ZoneOffset.UTC)
        importRepo.commitImport(
            ImportExecutionPlan(
                analysis = analysis,
                mappingDecisions = analysis.categoryMappings.associate { it.key to it.recommendedDecision },
                duplicateActions = analysis.candidates.associate { it.rowIndex to DuplicateAction.KEEP }
            )
        )

        sourceDb.pendingAutoRecordDao().insert(
            PendingAutoRecordEntity(
                sourcePackage = "com.eg.android.AlipayGphone",
                ruleId = "alipay_pay",
                detectedType = TransactionType.EXPENSE,
                amountMinor = 1500L,
                merchant = "便利店",
                displayName = "用户修改的便利店名称",
                suggestedPrimaryCategoryId = customPrimary,
                suggestedNote = "自动草稿",
                dedupKey = "auto-k1",
                status = PendingAutoRecordStatus.PENDING,
                detectedAtEpochMs = 1700000000000L,
                updatedAtEpochMs = 1700000000000L
            )
        )
        sourcePrefs.setNavRailSide(NavRailSide.LEFT)
        sourcePrefs.setAutoAccountingEnabled(true)

        val backupBytes = sourceBackupRepo.createBackupBytes("0.1.0-m4")
        val inspection = targetBackupRepo.inspectBackup(backupBytes)
        assertTrue(inspection is BackupInspectionResult.Valid)
        val valid = inspection as BackupInspectionResult.Valid
        assertEquals(3, valid.preview.activeTransactions)
        assertEquals(4127L, valid.preview.activeExpenseMinor)
        assertEquals(950000L, valid.preview.activeIncomeMinor)

        // 先在目标库放一条数据验证恢复前安全备份生成，再清空/覆盖恢复
        val targetLedger = LocalLedgerRepository(targetDb)
        targetLedger.ensureDefaultCategoriesSeeded()
        val targetCatId = targetDb.categoryDao().getAllActiveOnce().first { it.type == TransactionType.EXPENSE }.id
        targetLedger.recordTransaction(TransactionType.EXPENSE, 999L, targetCatId, null, "旧数据", 1700000000000L)

        val safetyDir = File(context.cacheDir, "test_safety_backups").apply { deleteRecursively() }
        val restoreResult = targetBackupRepo.restoreFromBackup(backupBytes, safetyDir)
        assertEquals(3, restoreResult.restoredTransactions)
        assertNotNull(restoreResult.safetyBackupFilePath)
        assertTrue(File(restoreResult.safetyBackupFilePath!!).exists())

        // 校验目标库与源库 5 张表及偏好设置完全一致
        assertEquals(sourceDb.categoryDao().getAllOnce().size, targetDb.categoryDao().getAllOnce().size)
        assertEquals(
            sourceDb.transactionDao().getAllIncludingDeleted().map { it.amountMinor to it.note },
            targetDb.transactionDao().getAllIncludingDeleted().map { it.amountMinor to it.note }
        )
        assertEquals(
            sourceDb.noteUsageStatDao().getAllOnce().map { it.normalizedNote to it.useCount },
            targetDb.noteUsageStatDao().getAllOnce().map { it.normalizedNote to it.useCount }
        )
        assertEquals(sourceDb.importBatchDao().getAllOnce().size, targetDb.importBatchDao().getAllOnce().size)
        assertEquals(sourceDb.pendingAutoRecordDao().getAllOnce().size, targetDb.pendingAutoRecordDao().getAllOnce().size)
        assertEquals("便利店", targetDb.pendingAutoRecordDao().getAllOnce().single().merchant)
        assertEquals("用户修改的便利店名称", targetDb.pendingAutoRecordDao().getAllOnce().single().displayName)
        assertEquals(NavRailSide.LEFT, targetPrefs.navRailSide.first())
        assertTrue(targetPrefs.isAutoAccountingEnabled.first())

        val restoredSub = targetDb.categoryDao().getAllOnce().first { it.name == "充电" }
        assertEquals("a10_charging", restoredSub.iconKey)
        safetyDir.deleteRecursively()
    }

    @Test
    fun corruptedOrIncompatibleBackup_isRejectedWithoutClearingExistingDatabase() = runTest {
        val ledgerRepo = LocalLedgerRepository(targetDb)
        ledgerRepo.ensureDefaultCategoriesSeeded()
        val dining = targetDb.categoryDao().getAllActiveOnce().first { it.name == "餐饮" }
        ledgerRepo.recordTransaction(TransactionType.EXPENSE, 2500L, dining.id, null, "原账单", 1700000000000L)

        // 1. 损坏字节
        val badResult = targetBackupRepo.inspectBackup("not-a-valid-backup".toByteArray())
        assertTrue(badResult is BackupInspectionResult.Invalid)
        var threw = false
        try {
            targetBackupRepo.restoreFromBackup("not-a-valid-backup".toByteArray())
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
        assertEquals(1, targetDb.transactionDao().getAllActiveForDedup().size)

        // 2. 篡改 SHA-256 或未知版本
        val validBytes = targetBackupRepo.createBackupBytes("0.1.0")
        val gzText = java.util.zip.GZIPInputStream(validBytes.inputStream()).bufferedReader().readText()
        val tamperedSha = gzText.replace("\"formatVersion\":1", "\"formatVersion\":99")
        val tamperedBytes = ByteArrayOutputStream().use { baos ->
            GZIPOutputStream(baos).use { it.write(tamperedSha.toByteArray(StandardCharsets.UTF_8)) }
            baos.toByteArray()
        }
        val futureInspect = targetBackupRepo.inspectBackup(tamperedBytes)
        assertTrue(futureInspect is BackupInspectionResult.Invalid)
        assertEquals(1, targetDb.transactionDao().getAllActiveForDedup().size)
        assertEquals("原账单", targetDb.transactionDao().getAllActiveForDedup().single().note)
    }

    @Test
    fun csvExport_writesUtf8BomDateRangeFilterAndProtectsFormulaInjection() = runTest {
        val ledgerRepo = LocalLedgerRepository(sourceDb)
        ledgerRepo.ensureDefaultCategoriesSeeded()
        val dining = sourceDb.categoryDao().getAllActiveOnce().first { it.name == "餐饮" }
        val coffee = sourceDb.categoryDao().getAllActiveOnce().first { it.name == "咖啡" }

        ledgerRepo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountMinor = 3200L,
            primaryCategoryId = requireNotNull(coffee.parentId),
            subCategoryId = coffee.id,
            note = "=SUM(A1)+恶意公式",
            occurredAtEpochMs = Instant.parse("2026-11-10T08:00:00Z").toEpochMilli()
        )
        ledgerRepo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountMinor = 1800L,
            primaryCategoryId = dining.id,
            subCategoryId = null,
            note = "+普通加号备注",
            occurredAtEpochMs = Instant.parse("2026-12-01T08:00:00Z").toEpochMilli()
        )

        val (allCount, allBytes) = sourceBackupRepo.exportBillsCsvBytes(null, null, ZoneOffset.UTC)
        assertEquals(2, allCount)
        assertEquals(0xEF.toByte(), allBytes[0])
        assertEquals(0xBB.toByte(), allBytes[1])
        assertEquals(0xBF.toByte(), allBytes[2])
        val allText = String(allBytes, 3, allBytes.size - 3, StandardCharsets.UTF_8)
        assertTrue(allText.contains("'=SUM(A1)+恶意公式"))
        assertTrue(allText.contains("'+普通加号备注"))

        val (decCount, decBytes) = sourceBackupRepo.exportBillsCsvBytes(
            startDate = LocalDate.of(2026, 12, 1),
            endDate = LocalDate.of(2026, 12, 31),
            zoneId = ZoneOffset.UTC
        )
        assertEquals(1, decCount)
        val decText = String(decBytes, 3, decBytes.size - 3, StandardCharsets.UTF_8)
        assertFalse(decText.contains("SUM(A1)"))
        assertTrue(decText.contains("'+普通加号备注"))
    }

    @Test
    fun inspectBackup_rejectsUnsupportedDbSchemaAndCategoryCyclesOrThreeLevels() = runTest {
        LocalLedgerRepository(sourceDb).ensureDefaultCategoriesSeeded()
        val rawValidBytes = sourceBackupRepo.createBackupBytes("0.1.0")
        val valid = targetBackupRepo.inspectBackup(rawValidBytes) as BackupInspectionResult.Valid
        val codec = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        // 1. 高版本 dbSchemaVersion 拒绝
        val futureSchemaEnv = valid.envelope.copy(dbSchemaVersion = BackupEnvelope.CURRENT_DB_SCHEMA_VERSION + 1)
        val futureRes = targetBackupRepo.inspectBackup(codec.encodeToString(futureSchemaEnv).toByteArray(StandardCharsets.UTF_8))
        assertTrue(futureRes is BackupInspectionResult.Invalid)
        assertTrue((futureRes as BackupInspectionResult.Invalid).reason.contains("数据库版本"))

        // 2. 三级分类深层嵌套 / 环路拒绝（需同步更新 payloadSha256 通过完整性检查以命中拓扑校验）
        val cats = valid.envelope.payload.categories
        val primary = cats.first { it.parentId == null }
        val sub = cats.first { it.parentId == primary.id }
        val grandChild = sub.copy(id = 99991L, parentId = sub.id, name = "三级分类")
        val cyclePayload = valid.envelope.payload.copy(categories = cats + grandChild)
        val cycleSha = com.foldledger.app.core.data.importer.StatementImportEngine.sha256Hex(
            codec.encodeToString(cyclePayload).toByteArray(StandardCharsets.UTF_8)
        )
        val cycleEnv = valid.envelope.copy(payload = cyclePayload, payloadSha256 = cycleSha)
        val cycleRes = targetBackupRepo.inspectBackup(codec.encodeToString(cycleEnv).toByteArray(StandardCharsets.UTF_8))
        assertTrue(cycleRes is BackupInspectionResult.Invalid)
        assertTrue((cycleRes as BackupInspectionResult.Invalid).reason.contains("超过两级深度"))
    }

    @Test
    fun optionalRunwayExtensionRestoresFundsAndPlans() = runTest {
        val settings = RunwaySettings(
            funds = 125_000, reserve = 35_000, income = RunwayDatedAmount(55_000, 20_900),
            fixed = listOf(RunwayFixedPlan("rent", "房租", RunwayDatedAmount(42_000, 20_895), anchorDay = 31))
        )
        sourcePrefs.replaceRunwaySettings(settings)
        val content = sourceBackupRepo.createBackupBytes("0.1.0-m6.2")
        assertTrue(targetBackupRepo.inspectBackup(content) is BackupInspectionResult.Valid)
        targetBackupRepo.restoreFromBackup(content)
        assertEquals(settings, targetPrefs.runwaySettings.first())
    }

    @Test
    fun v13RoundTripPreservesLedgersAssetsTransfersAndScheduledRules() = runTest {
        val ledgerRepo = LocalLedgerRepository(sourceDb)
        ledgerRepo.ensureDefaultCategoriesSeeded()
        val categories = sourceDb.categoryDao().getAllActiveOnce()
        val dining = categories.first { it.parentId == null && it.type == TransactionType.EXPENSE }

        val bookRepo = com.foldledger.app.core.data.ledgerbook.LedgerBookRepository(sourceDb)
        val defaultBook = bookRepo.ensureDefaultBookSeeded()
        val travelBookId = bookRepo.createBook(
            name = "日本旅行",
            iconKey = "luggage",
            colorToken = "blue",
            useAllCategories = false,
            categoryIds = setOf(dining.id)
        )

        val assetRepo = com.foldledger.app.core.data.assets.AssetAccountRepository(sourceDb)
        val wechatId = assetRepo.createAccount(
            name = "微信零钱",
            kind = com.foldledger.app.core.database.entity.AssetAccountKind.WECHAT,
            initialBalanceMinor = 50000L
        )
        val bankId = assetRepo.createAccount(
            name = "招商储蓄卡",
            kind = com.foldledger.app.core.database.entity.AssetAccountKind.BANK_CARD,
            initialBalanceMinor = 200000L,
            lastFour = "6688"
        )
        val txId = ledgerRepo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountMinor = 8800L,
            primaryCategoryId = dining.id,
            subCategoryId = null,
            note = "拉面",
            occurredAtEpochMs = Instant.parse("2026-12-10T12:00:00Z").toEpochMilli()
        )
        bookRepo.bindTransaction(txId, travelBookId)
        assetRepo.bindTransaction(txId, wechatId)
        assetRepo.recordTransfer(fromAssetId = bankId, toAssetId = wechatId, amountMinor = 10000L, feeMinor = 10L, note = "充值")

        val schedRepo = com.foldledger.app.core.data.scheduled.ScheduledTransactionRepository(sourceDb)
        val ruleId = schedRepo.createRule(
            title = "房租",
            type = TransactionType.EXPENSE,
            amountMinor = 320000L,
            primaryCategoryId = dining.id,
            subCategoryId = null,
            ledgerId = defaultBook.id,
            assetId = bankId,
            note = "每月房租",
            frequency = com.foldledger.app.core.database.entity.ScheduleFrequency.MONTHLY,
            intervalValue = 1,
            dayOfMonth = 1,
            dayOfWeek = null,
            monthOfYear = null,
            executionMinute = 540,
            autoPost = true,
            zone = ZoneOffset.UTC
        )

        val backupBytes = sourceBackupRepo.createBackupBytes("0.1.0-fusion-r2-v48")
        assertTrue(targetBackupRepo.inspectBackup(backupBytes) is BackupInspectionResult.Valid)
        targetBackupRepo.restoreFromBackup(backupBytes)

        assertEquals(2, targetDb.ledgerBookDao().getAllBooksOnce().size)
        assertEquals(listOf(dining.id), targetDb.ledgerBookDao().getAllCategoryBindingsOnce().map { it.categoryId })
        assertEquals(travelBookId, targetDb.ledgerBookDao().getLedgerIdForTransaction(txId))
        assertEquals(2, targetDb.assetAccountDao().getAllAccountsOnce().size)
        assertEquals(wechatId, targetDb.assetAccountDao().getAssetIdForTransaction(txId))
        assertEquals(1, targetDb.assetAccountDao().getAllTransfersOnce().size)
        assertEquals(10000L, targetDb.assetAccountDao().getAllTransfersOnce().single().amountMinor)
        assertEquals(1, targetDb.scheduledTransactionDao().getAllRulesOnce().size)
        assertEquals(ruleId, targetDb.scheduledTransactionDao().getAllRulesOnce().single().id)
        assertEquals("房租", targetDb.scheduledTransactionDao().getAllRulesOnce().single().title)
    }

    @Test
    fun v12BackupWithoutBooksAssetsExtensionRestoresCleanly() = runTest {
        val ledgerRepo = LocalLedgerRepository(sourceDb)
        ledgerRepo.ensureDefaultCategoriesSeeded()
        val dining = sourceDb.categoryDao().getAllActiveOnce().first { it.parentId == null && it.type == TransactionType.EXPENSE }
        ledgerRepo.recordTransaction(TransactionType.EXPENSE, 1200L, dining.id, null, "旧备份账单", 1735603200000L)

        val rawBytes = sourceBackupRepo.createBackupBytes("0.1.0-v47")
        val valid = targetBackupRepo.inspectBackup(rawBytes) as BackupInspectionResult.Valid
        val codec = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val strippedExt = valid.envelope.payload.extensions - "foldledger.ledgers_assets_schedules.v1"
        val v12Payload = valid.envelope.payload.copy(extensions = strippedExt)
        val sha = com.foldledger.app.core.data.importer.StatementImportEngine.sha256Hex(
            codec.encodeToString(v12Payload).toByteArray(StandardCharsets.UTF_8)
        )
        val v12Env = valid.envelope.copy(dbSchemaVersion = 12, payload = v12Payload, payloadSha256 = sha)
        val v12Bytes = codec.encodeToString(v12Env).toByteArray(StandardCharsets.UTF_8)

        assertTrue(targetBackupRepo.inspectBackup(v12Bytes) is BackupInspectionResult.Valid)
        val restored = targetBackupRepo.restoreFromBackup(v12Bytes)
        assertEquals(1, restored.restoredTransactions)
        assertTrue(targetDb.ledgerBookDao().getAllBooksOnce().isEmpty())
        assertTrue(targetDb.assetAccountDao().getAllAccountsOnce().isEmpty())
        assertTrue(targetDb.scheduledTransactionDao().getAllRulesOnce().isEmpty())
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun claimsCostAndBackupKeepIndependentReceiptAndIgnoreMissingFiles() = runTest {
        val ledger = LocalLedgerRepository(sourceDb)
        ledger.ensureDefaultCategoriesSeeded()
        val cat = sourceDb.categoryDao().getAllOnce().first { it.name == "餐饮" }
        val today = LocalDate.of(2026, 1, 20)
        val epoch = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val id = ledger.recordTransaction(TransactionType.EXPENSE, 6850, cat.id, null, "盒饭", epoch)
        val claims = ClaimRepository(sourceDb)
        val project = claims.project(ClaimProject(name = "活动", pinned = true))
        claims.mark(listOf(id), project)
        val cost = LivingCostRepository(sourceDb, sourcePrefs)
        suspend fun spent() = cost.observeReport(LivingCostPeriod.LAST_90_DAYS, null, null, today, ZoneOffset.UTC).first().actualTotalMinor
        assertEquals(0L, spent())
        claims.settings { it.copy(personal = true, netWorth = true) }
        assertEquals(6850L, spent())
        val store = ReceiptStore(context)
        val image = android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888)
        val name = java.util.UUID.randomUUID().toString() + ".jpg"
        val dir = File(context.filesDir, "reimbursement_receipts").apply { mkdirs() }
        File(dir, name).outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
        val row = claims.snapshot().lines.single().record
        claims.edit(row, project, row.categoryId, "HAS_RECEIPT", "测试", listOf(name, java.util.UUID.randomUUID().toString() + ".jpg"))
        val fund = com.foldledger.app.core.data.assets.AssetAccountRepository(sourceDb).createAccount(
            "招行", com.foldledger.app.core.database.entity.AssetAccountKind.BANK_CARD, 0)
        claims.settle(claims.snapshot().lines, fund, listOf(5000))
        assertEquals(1850L, spent())
        claims.settings { it.copy(enabled = false) }
        val bytes = BackupRestoreRepository(sourceDb, sourcePrefs, receipts = store).createBackupBytes()
        store.discard(listOf(name))
        BackupRestoreRepository(targetDb, targetPrefs, receipts = store).restoreFromBackup(bytes)
        // Replace an existing paid batch with a restricted account FK, not just an empty database.
        val first = ClaimRepository(targetDb).snapshot()
        BackupRestoreRepository(targetDb, targetPrefs, receipts = store).restoreFromBackup(bytes)
        store.discard(first.data.claims.single().paths())
        val target = ClaimRepository(targetDb).snapshot()
        assertEquals(claims.backup().prefs, target.data.prefs)
        assertEquals(5000L, target.data.batches.single().total)
        assertEquals(1850L, target.lines.single().own)
        assertEquals("活动", target.pinned?.name)
        val restored = target.data.claims.single().paths()
        assertNotNull(store.thumb(restored.single()))
        store.discard(restored)
    }

    private class FakePreferencesStore : UserPreferencesStore {
        override val budget = MutableStateFlow(com.foldledger.app.core.data.MonthlyBudget())
        override suspend fun saveBudget(budget: com.foldledger.app.core.data.MonthlyBudget) { this.budget.value = budget }
        override val runwaySettings = MutableStateFlow(RunwaySettings())
        override suspend fun replaceRunwaySettings(settings: RunwaySettings) { runwaySettings.value = settings }
        private val auto = MutableStateFlow(false)
        private val side = MutableStateFlow(NavRailSide.RIGHT)
        override val isAutoAccountingEnabled: Flow<Boolean> = auto
        override val navRailSide: Flow<NavRailSide> = side
        override suspend fun setAutoAccountingEnabled(enabled: Boolean) {
            auto.value = enabled
        }
        override suspend fun setNavRailSide(side: NavRailSide) {
            this.side.value = side
        }
    }
}
