package com.foldledger.app.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.ImportBatchEntity
import com.foldledger.app.core.model.ImportBatchStatus
import com.foldledger.app.core.model.LedgerDataMapper
import com.foldledger.app.core.model.StatsPeriodMode
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.core.model.TrendGranularity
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
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class CategoryOrganizationAndUpgradeSafetyTest {

    private lateinit var context: Context
    private lateinit var database: FoldLedgerDatabase
    private lateinit var repository: LocalLedgerRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = LocalLedgerRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun archiveAndRestoreCategory_preservesBillsAndStatisticsTotals_andExcludesFromActiveList() = runTest {
        val catId = repository.createCategory(TransactionType.EXPENSE, null, "旧测试分类", "other")
        val subId = repository.createCategory(TransactionType.EXPENSE, catId, "旧子项", "snack")
        repository.createCategory(TransactionType.EXPENSE, null, "保留支出", "dining")
        val incomeCatId = repository.createCategory(TransactionType.INCOME, null, "保留收入", "salary")
        val now = YearMonth.of(2026, 12).atDay(4).atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        repository.recordTransaction(TransactionType.EXPENSE, 4800L, catId, subId, "旧分类消费", now)
        repository.recordTransaction(TransactionType.INCOME, 20000L, incomeCatId, null, "测试入账", now + 1_000L)

        val preview = repository.previewHideCategory(catId)
        assertEquals(1, preview.affectedActiveTxCount)
        assertEquals(1, preview.affectedSubCategoryCount)

        repository.setCategoryArchived(catId, true)

        val activeIds = repository.observeAllActiveCategories().first().map { it.id }
        assertFalse(catId in activeIds)

        val allMap = repository.observeAllCategories().first().associateBy { it.id }
        assertTrue(allMap.containsKey(catId))

        val monthTxs = repository.observeMonthTransactions(YearMonth.of(2026, 12)).first()
        val groups = LedgerDataMapper.mapTransactionsToDayGroups(monthTxs, allMap)
        val hiddenTxUi = groups.first().items.first { it.primaryCategoryId == catId }
        assertEquals("旧测试分类", hiddenTxUi.primaryCategory)
        assertEquals("旧子项", hiddenTxUi.subCategory)

        val stats = StatisticsAggregator.buildStatsUiState(
            periodMode = StatsPeriodMode.MONTHLY,
            focusType = TransactionType.EXPENSE,
            selectedMonth = YearMonth.of(2026, 12),
            selectedYear = 2026,
            trendGranularity = TrendGranularity.DAILY,
            selectedPrimaryCategoryId = null,
            selectedSubCategoryId = null,
            selectedTrendDay = null,
            selectedTrendMonth = null,
            monthTransactions = monthTxs,
            previousMonthTotals = emptyList(),
            yearTransactions = monthTxs,
            categoryById = allMap,
            today = LocalDate.of(2026, 12, 4),
            zoneId = ZoneId.systemDefault()
        )
        assertEquals(4800L, stats.monthlyStats.totalExpenseMinor)
        assertEquals(20000L, stats.monthlyStats.totalIncomeMinor)
        assertEquals(1, stats.monthlyStats.txCount)

        repository.setCategoryArchived(catId, false)
        val restoredIds = repository.observeAllActiveCategories().first().map { it.id }
        assertTrue(catId in restoredIds)
    }

    @Test
    fun moveSubCategoryToPrimary_updatesBillPrimaryIdWithoutChangingAmountDateNoteOrDirection() = runTest {
        val diningId = repository.createCategory(TransactionType.EXPENSE, null, "餐饮", "dining")
        val shoppingId = repository.createCategory(TransactionType.EXPENSE, null, "购物", "shopping")
        val toiletriesId = repository.createCategory(TransactionType.EXPENSE, diningId, "洗护", "toiletries")
        val occurredAt = 1796342400000L
        val txId = repository.recordTransaction(
            type = TransactionType.EXPENSE,
            amountMinor = 8990L,
            primaryCategoryId = diningId,
            subCategoryId = toiletriesId,
            note = "洗发水补充装",
            occurredAtEpochMs = occurredAt,
            source = TransactionSource.IMPORT
        )

        val preview = repository.previewMoveSubCategory(toiletriesId, shoppingId)
        assertEquals(1, preview.affectedActiveTxCount)
        assertTrue(preview.nameConflictSubNames.isEmpty())

        repository.moveSubCategoryToPrimary(toiletriesId, shoppingId)

        val updatedSub = database.categoryDao().getById(toiletriesId)!!
        assertEquals(shoppingId, updatedSub.parentId)

        val updatedTx = database.transactionDao().getById(txId)!!
        assertEquals(shoppingId, updatedTx.primaryCategoryId)
        assertEquals(toiletriesId, updatedTx.subCategoryId)
        assertEquals(8990L, updatedTx.amountMinor)
        assertEquals(occurredAt, updatedTx.occurredAtEpochMs)
        assertEquals("洗发水补充装", updatedTx.note)
        assertEquals(TransactionType.EXPENSE, updatedTx.type)
    }

    @Test
    fun mergeCategoriesSafely_primaryWithOverlappingSubsAndArchivedSub_mergesWithoutForeignKeyError() = runTest {
        val srcPrimary = repository.createCategory(TransactionType.EXPENSE, null, "学习", "study")
        val srcExamSub = repository.createCategory(TransactionType.EXPENSE, srcPrimary, "考试", "exam")
        val srcCustomSub = repository.createCategory(TransactionType.EXPENSE, srcPrimary, "自习室", "book")
        val srcArchivedSub = repository.createCategory(TransactionType.EXPENSE, srcPrimary, "旧证书", "study")
        repository.setCategoryArchived(srcArchivedSub, true)

        val dstPrimary = repository.createCategory(TransactionType.EXPENSE, null, "学习办公", "study")
        val dstExamSub = repository.createCategory(TransactionType.EXPENSE, dstPrimary, "考试", "exam")

        val t1 = repository.recordTransaction(TransactionType.EXPENSE, 12000L, srcPrimary, srcExamSub, "报名费", 1796342400000L)
        val t2 = repository.recordTransaction(TransactionType.EXPENSE, 3500L, srcPrimary, srcCustomSub, "包天", 1796342500000L)
        val t3 = repository.recordTransaction(TransactionType.EXPENSE, 4500L, srcPrimary, null, "无二级支出", 1796342600000L)

        val preview = repository.previewMergeCategories(srcPrimary, dstPrimary)
        assertEquals(3, preview.affectedActiveTxCount)
        assertEquals(listOf("考试"), preview.nameConflictSubNames)

        repository.mergeCategoriesSafely(srcPrimary, dstPrimary)

        assertNull(database.categoryDao().getById(srcPrimary))
        assertNull(database.categoryDao().getById(srcExamSub))
        assertEquals(dstPrimary, database.categoryDao().getById(srcCustomSub)?.parentId)
        assertEquals(dstPrimary, database.categoryDao().getById(srcArchivedSub)?.parentId)

        val tx1 = database.transactionDao().getById(t1)!!
        val tx2 = database.transactionDao().getById(t2)!!
        val tx3 = database.transactionDao().getById(t3)!!
        assertEquals(dstPrimary, tx1.primaryCategoryId)
        assertEquals(dstExamSub, tx1.subCategoryId)
        assertEquals(dstPrimary, tx2.primaryCategoryId)
        assertEquals(srcCustomSub, tx2.subCategoryId)
        assertEquals(dstPrimary, tx3.primaryCategoryId)
        assertNull(tx3.subCategoryId)
        assertEquals(20000L, tx1.amountMinor + tx2.amountMinor + tx3.amountMinor)
    }

    @Test
    fun applyPersonalTemplate_neverOverwritesExistingUserCustomIconKey() = runTest {
        val customPrimary = repository.createCategory(TransactionType.EXPENSE, null, "餐饮", "coffee")
        val customSub = repository.createCategory(TransactionType.EXPENSE, customPrimary, "快餐", "cake")

        repository.applyPersonalCategoryTemplate()

        assertEquals("coffee", database.categoryDao().getById(customPrimary)?.iconKey)
        assertEquals("cake", database.categoryDao().getById(customSub)?.iconKey)
    }

    @Test
    fun categoryOriginClassifier_identifiesTemplateDefaultAndUnknownWithoutGuessing() = runTest {
        repository.ensureDefaultCategoriesSeeded()
        val cats = database.categoryDao().getAllOnce()
        val byId = cats.associateBy { it.id }

        val dining = cats.first { it.parentId == null && it.name == "餐饮" }
        assertEquals(
            CategoryOriginTag.PERSONAL_TEMPLATE,
            CategoryOriginClassifier.classify(dining, null).tag
        )

        val utilityDefault = cats.firstOrNull { it.parentId == null && it.name == "居住" }
        assertNotNull(utilityDefault)
        assertEquals(
            CategoryOriginTag.SYSTEM_DEFAULT_EXTRA,
            CategoryOriginClassifier.classify(utilityDefault!!, null).tag
        )

        val unknownId = repository.createCategory(TransactionType.EXPENSE, null, "未知来源测试", "other")
        val unknown = database.categoryDao().getById(unknownId)!!
        assertEquals(
            CategoryOriginTag.CUSTOM_OR_UNKNOWN,
            CategoryOriginClassifier.classify(unknown, unknown.parentId?.let { byId[it]?.name }).tag
        )
    }

    @Test
    fun reopenV3PreservesCategoriesBillsAndBatches() = runTest {
        val firstDb = FoldLedgerDatabase.create(context)
        val firstRepo = LocalLedgerRepository(firstDb)
        val pId = firstRepo.createCategory(TransactionType.EXPENSE, null, "个人保留", "codex_3d")
        val batchId = firstDb.importBatchDao().insert(
            ImportBatchEntity(
                sourceApp = "小黑记账",
                fileName = "real_history.csv",
                fileSha256 = "abc123",
                status = ImportBatchStatus.COMMITTED,
                totalRows = 1,
                importedRows = 1,
                skippedDuplicateRows = 0,
                failedRows = 0,
                createdAtEpochMs = 1796342400000L
            )
        )
        val txId = firstRepo.recordTransaction(TransactionType.EXPENSE, 6600L, pId, null, "保留账单", 1796342400000L)
        firstDb.close()

        val secondDb = FoldLedgerDatabase.create(context)
        assertEquals(23, secondDb.openHelper.readableDatabase.version)
        val keptCat = secondDb.categoryDao().getById(pId)!!
        val keptTx = secondDb.transactionDao().getById(txId)!!
        val keptBatch = secondDb.importBatchDao().getById(batchId)!!
        assertEquals("codex_3d", keptCat.iconKey)
        assertEquals(6600L, keptTx.amountMinor)
        assertEquals("保留账单", keptTx.note)
        assertEquals("real_history.csv", keptBatch.fileName)
        secondDb.close()

    }

    @Test
    fun deletePrimaryCategory_withArchivedSubAndSameNameTargetSub_migratesSafelyWithoutFkCrash() = runTest {
        val srcPrimary = repository.createCategory(TransactionType.EXPENSE, null, "旧来源大类", "other")
        val srcArchivedSub = repository.createCategory(TransactionType.EXPENSE, srcPrimary, "同名子项", "snack")
        val srcUniqueSub = repository.createCategory(TransactionType.EXPENSE, srcPrimary, "独有子项", "drink")
        repository.setCategoryArchived(srcArchivedSub, true)

        val dstPrimary = repository.createCategory(TransactionType.EXPENSE, null, "目标大类", "dining")
        val dstSameSub = repository.createCategory(TransactionType.EXPENSE, dstPrimary, "同名子项", "snack")

        val impact = repository.getCategoryDeleteImpact(srcPrimary)
        assertEquals(2, impact.subCategoryCount)

        repository.deleteCategorySafely(
            sourceCategoryId = srcPrimary,
            reassignTargetPrimaryId = dstPrimary
        )

        assertNull(database.categoryDao().getById(srcPrimary))
        assertNull(database.categoryDao().getById(srcArchivedSub))
        assertEquals(dstPrimary, database.categoryDao().getById(srcUniqueSub)?.parentId)
        assertNotNull(database.categoryDao().getById(dstSameSub))
    }
}
