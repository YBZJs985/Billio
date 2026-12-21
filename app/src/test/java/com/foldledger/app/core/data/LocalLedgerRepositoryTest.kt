package com.foldledger.app.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.designsystem.CategoryIconRegistry
import com.foldledger.app.core.model.TransactionType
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
import java.time.YearMonth
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class LocalLedgerRepositoryTest {

    private lateinit var context: Context
    private lateinit var database: FoldLedgerDatabase
    private var fakeClockMs = 1_796_256_000_000L // 2026-12-03 UTC 基准
    private val utcZone = ZoneId.of("UTC")
    private lateinit var repository: LocalLedgerRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
            .addCallback(FoldLedgerDatabase.ForeignKeyEnableCallback)
            .allowMainThreadQueries()
            .build()
        repository = LocalLedgerRepository(
            database = database,
            clock = { fakeClockMs++ },
            zoneIdProvider = { utcZone }
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun ensureDefaultCategoriesSeeded_isIdempotentAndMapsToOfficial3dIcons() = runTest {
        repository.ensureDefaultCategoriesSeeded()
        val firstCount = repository.getActiveCategoryCount()
        assertTrue(firstCount >= 50)

        // 幂等性：再次调用不新增重复分类
        repository.ensureDefaultCategoriesSeeded()
        assertEquals(firstCount, repository.getActiveCategoryCount())

        val allCategories = repository.observeAllActiveCategories().first()
        val missingIcons = allCategories.filter { cat ->
            CategoryIconRegistry.resolve(
                context = context,
                iconKey = cat.iconKey,
                categoryLabel = cat.name
            ).drawableResId == 0
        }
        assertTrue(
            "预置分类存在缺失 3D 图标的 iconKey: ${missingIcons.joinToString { "${it.name}:${it.iconKey}" }}",
            missingIcons.isEmpty()
        )
    }

    @Test
    fun recordTransaction_dedupsNoteStatsAndPrioritizesSubCategorySuggestions() = runTest {
        repository.ensureDefaultCategoriesSeeded()
        val coffeePrimary = repository.observePrimaryCategories(TransactionType.EXPENSE)
            .first().first { it.iconKey == "coffee" }
        val latteSub = repository.observeSubCategories(coffeePrimary.id)
            .first().first { it.iconKey == "latte" }

        // 先为一级分类记录两次“手冲单品”
        val tsDec = YearMonth.of(2026, 12).atDay(3).atTime(10, 0).atZone(utcZone).toInstant().toEpochMilli()
        repository.recordTransaction(TransactionType.EXPENSE, 3200L, coffeePrimary.id, null, "手冲单品", tsDec)
        repository.recordTransaction(TransactionType.EXPENSE, 3400L, coffeePrimary.id, null, "  手冲单品  ", tsDec + 1000)

        // 再为二级分类“拿铁”记录大小写/空白不同的备注，验证归并频次与优先排序
        repository.recordTransaction(TransactionType.EXPENSE, 2800L, coffeePrimary.id, latteSub.id, "Iced   Oat Latte", tsDec + 2000)
        repository.recordTransaction(TransactionType.EXPENSE, 2800L, coffeePrimary.id, latteSub.id, "iced oat latte", tsDec + 3000)
        repository.recordTransaction(TransactionType.EXPENSE, 2500L, coffeePrimary.id, latteSub.id, "手冲单品", tsDec + 4000)

        val suggestions = repository.observeMergedNoteSuggestions(
            primaryCategoryId = coffeePrimary.id,
            subCategoryId = latteSub.id,
            limit = 8
        ).first()

        assertEquals(2, suggestions.size)
        assertTrue(suggestions[0].fromSubCategory)
        assertEquals("iced oat latte", suggestions[0].text)
        assertEquals(2, suggestions[0].frequency)
        // 二级已包含“手冲单品”时，一级不再重复展示同条
        assertEquals("手冲单品", suggestions[1].text)
    }

    @Test
    fun monthFilter_offlineSearch_update_softDeleteAndRestore_preserveIntegrity() = runTest {
        repository.ensureDefaultCategoriesSeeded()
        val dining = repository.observePrimaryCategories(TransactionType.EXPENSE)
            .first().first { it.iconKey == "dining" }

        val novTs = YearMonth.of(2026, 11).atDay(28).atTime(12, 0).atZone(utcZone).toInstant().toEpochMilli()
        val decTs = YearMonth.of(2026, 12).atDay(3).atTime(12, 30).atZone(utcZone).toInstant().toEpochMilli()

        val novId = repository.recordTransaction(TransactionType.EXPENSE, 4500L, dining.id, null, "十一月拉面", novTs)
        val decId = repository.recordTransaction(TransactionType.EXPENSE, 5850L, dining.id, null, "日式定食午餐", decTs)

        val decList = repository.observeMonthTransactions(YearMonth.of(2026, 12)).first()
        assertEquals(listOf(decId), decList.map { it.id })

        // 按备注与分类中文名离线检索
        assertEquals(listOf(decId), repository.observeSearchTransactions("定食").first().map { it.id })
        assertEquals(listOf(decId, novId), repository.observeSearchTransactions("餐饮").first().map { it.id })

        // 编辑金额与备注
        repository.updateTransaction(decId, TransactionType.EXPENSE, 6200L, dining.id, null, "升级日式定食", decTs)
        assertEquals(6200L, database.transactionDao().getById(decId)?.amountMinor)

        // 软删除与撤销恢复
        assertTrue(repository.softDeleteTransaction(decId))
        assertEquals(1, repository.observeActiveTransactionCount().first())
        assertTrue(repository.observeMonthTransactions(YearMonth.of(2026, 12)).first().isEmpty())

        assertTrue(repository.restoreTransaction(decId))
        assertEquals(2, repository.observeActiveTransactionCount().first())
        assertEquals(listOf(decId), repository.observeMonthTransactions(YearMonth.of(2026, 12)).first().map { it.id })
    }

    @Test
    fun categoryRenameAndSafeDeletion_migrateTransactionsAndSubCategoriesWithoutDataLoss() = runTest {
        repository.ensureDefaultCategoriesSeeded()
        val primaryA = repository.createCategory(TransactionType.EXPENSE, null, "宠物", "pet")
        val subPetFood = repository.createCategory(TransactionType.EXPENSE, primaryA, "猫粮", "custom_food")
        val otherPrimary = repository.observePrimaryCategories(TransactionType.EXPENSE)
            .first().first { it.iconKey == "other" }

        val ts = YearMonth.of(2026, 12).atDay(2).atTime(18, 0).atZone(utcZone).toInstant().toEpochMilli()
        val txWithSub = repository.recordTransaction(TransactionType.EXPENSE, 19900L, primaryA, subPetFood, "进口猫粮", ts)
        val txNoSub = repository.recordTransaction(TransactionType.EXPENSE, 8800L, primaryA, null, "宠物洗澡", ts + 1000)

        // 改名不影响历史账单关联
        repository.renameCategory(primaryA, "爱宠", "pet")
        assertEquals("爱宠", database.categoryDao().getById(primaryA)?.name)
        assertEquals(primaryA, database.transactionDao().getById(txWithSub)?.primaryCategoryId)

        // 直接删除一级分类而不给目标分类必须报错保护
        var failedWithoutTarget = false
        try {
            repository.deleteCategorySafely(primaryA, reassignTargetPrimaryId = null)
        } catch (_: IllegalArgumentException) {
            failedWithoutTarget = true
        }
        assertTrue(failedWithoutTarget)

        // 删除二级分类：仅置空对应账单 subCategoryId，账单本身完整保留
        repository.deleteCategorySafely(subPetFood)
        assertNull(database.categoryDao().getById(subPetFood))
        val txAfterSubDel = database.transactionDao().getById(txWithSub)
        assertNotNull(txAfterSubDel)
        assertNull(txAfterSubDel?.subCategoryId)

        // 指定目标一级分类删除原一级分类：安全迁移所有关联账单并保留数据
        val childSub = repository.createCategory(TransactionType.EXPENSE, primaryA, "玩具", "toy")
        repository.deleteCategorySafely(primaryA, reassignTargetPrimaryId = otherPrimary.id)
        assertNull(database.categoryDao().getById(primaryA))
        assertEquals(otherPrimary.id, database.transactionDao().getById(txWithSub)?.primaryCategoryId)
        assertEquals(otherPrimary.id, database.transactionDao().getById(txNoSub)?.primaryCategoryId)
        assertEquals(otherPrimary.id, database.categoryDao().getById(childSub)?.parentId)
        assertFalse(repository.observeRecentTransactions(20).first().isEmpty())
    }

    @Test
    fun categoryUpdateIconReorderAndSubReassignment_preservesAllHistoryAndIncomeSeparation() = runTest {
        repository.ensureDefaultCategoriesSeeded()
        val expPrimaries = repository.observePrimaryCategories(TransactionType.EXPENSE).first()
        val incPrimaries = repository.observePrimaryCategories(TransactionType.INCOME).first()
        assertTrue(expPrimaries.isNotEmpty())
        assertTrue(incPrimaries.isNotEmpty())

        // 重排支出分类顺序
        val reorderedExpIds = expPrimaries.map { it.id }.reversed()
        repository.reorderCategories(reorderedExpIds)
        val afterReorder = repository.observePrimaryCategories(TransactionType.EXPENSE).first()
        assertEquals(reorderedExpIds, afterReorder.map { it.id })

        // 新建二级分类、修改名称与扩展图标，并记录账单
        val dining = afterReorder.first { it.iconKey == "dining" }
        val subA = repository.createCategory(TransactionType.EXPENSE, dining.id, "轻食", "salad")
        val subB = repository.createCategory(TransactionType.EXPENSE, dining.id, "火锅", "hotpot")
        repository.updateCategory(subA, "沙拉轻食", "avocado")
        val updatedSubA = database.categoryDao().getById(subA)
        assertEquals("沙拉轻食", updatedSubA?.name)
        assertEquals("avocado", updatedSubA?.iconKey)

        val ts = YearMonth.of(2026, 12).atDay(5).atTime(12, 0).atZone(utcZone).toInstant().toEpochMilli()
        val txId = repository.recordTransaction(TransactionType.EXPENSE, 4500L, dining.id, subA, "午餐", ts)
        val impact = repository.getCategoryDeleteImpact(subA)
        assertEquals(1, impact.activeTxCount)
        assertEquals(1, impact.totalTxCount)

        // 删除二级分类并迁移至同级另一个二级分类 subB
        repository.deleteCategorySafely(sourceCategoryId = subA, reassignTargetSubId = subB)
        assertNull(database.categoryDao().getById(subA))
        val migratedTx = database.transactionDao().getById(txId)
        assertEquals(dining.id, migratedTx?.primaryCategoryId)
        assertEquals(subB, migratedTx?.subCategoryId)

        // 无账单的一级分类可直接删除而无需目标分类
        val emptyPrimary = repository.createCategory(TransactionType.INCOME, null, "副业", "freelance")
        repository.deleteCategorySafely(emptyPrimary)
        assertNull(database.categoryDao().getById(emptyPrimary))
    }

    @Test
    fun sqlAggregationQueries_computeTypePrimarySubTotalsAndExcludeSoftDeleted() = runTest {
        repository.ensureDefaultCategoriesSeeded()
        val expPrimaries = repository.observePrimaryCategories(TransactionType.EXPENSE).first()
        val dining = expPrimaries.first { it.iconKey == "dining" }
        val diningSubs = repository.observeSubCategories(dining.id).first()
        val takeout = diningSubs.first { it.iconKey == "takeout" }
        val salary = repository.observePrimaryCategories(TransactionType.INCOME).first().first { it.iconKey == "salary" }

        val startMs = YearMonth.of(2026, 1).atDay(1).atStartOfDay(utcZone).toInstant().toEpochMilli()
        val endMs = YearMonth.of(2027, 1).atDay(1).atStartOfDay(utcZone).toInstant().toEpochMilli()
        val ts1 = YearMonth.of(2026, 2).atDay(29.coerceAtMost(28)).atTime(10, 0).atZone(utcZone).toInstant().toEpochMilli()
        val ts2 = YearMonth.of(2026, 12).atDay(3).atTime(12, 0).atZone(utcZone).toInstant().toEpochMilli()

        repository.recordTransaction(TransactionType.EXPENSE, 3200L, dining.id, takeout.id, "外卖", ts1)
        val deletedId = repository.recordTransaction(TransactionType.EXPENSE, 8800L, dining.id, null, "聚餐", ts2)
        repository.recordTransaction(TransactionType.EXPENSE, 1800L, dining.id, null, "早饭", ts2)
        repository.recordTransaction(TransactionType.INCOME, 250000L, salary.id, null, "薪资", ts2)
        repository.softDeleteTransaction(deletedId)

        val typeTotals = repository.observeTypeTotals(startMs, endMs).first()
        assertEquals(5000L, typeTotals.first { it.type == TransactionType.EXPENSE }.totalMinor)
        assertEquals(250000L, typeTotals.first { it.type == TransactionType.INCOME }.totalMinor)

        val primaryTotals = repository.observePrimaryCategoryTotals(TransactionType.EXPENSE, startMs, endMs).first()
        assertEquals(1, primaryTotals.size)
        assertEquals(5000L, primaryTotals.single().totalMinor)

        val subTotals = repository.observeSubCategoryTotals(TransactionType.EXPENSE, dining.id, startMs, endMs).first()
        assertEquals(3200L, subTotals.first { it.subCategoryId == takeout.id }.totalMinor)
        assertEquals(1800L, subTotals.first { it.subCategoryId == null }.totalMinor)

        val yearTxs = repository.observeYearTransactions(2026).first()
        assertEquals(3, yearTxs.size)
    }

    @Test
    fun filteredQueryAndBatchTransactions_preserveAtomicityAndRollbackOnMixedType() = runTest {
        repository.ensureDefaultCategoriesSeeded()
        val expPrimaries = repository.observePrimaryCategories(TransactionType.EXPENSE).first()
        val dining = expPrimaries.first { it.iconKey == "dining" }
        val transport = expPrimaries.first { it.iconKey == "transport" }
        val taxi = repository.observeSubCategories(transport.id).first().first { it.iconKey == "taxi" }
        val salary = repository.observePrimaryCategories(TransactionType.INCOME).first().first { it.iconKey == "salary" }

        val t1 = YearMonth.of(2026, 12).atDay(1).atTime(9, 0).atZone(utcZone).toInstant().toEpochMilli()
        val t2 = YearMonth.of(2026, 12).atDay(2).atTime(10, 0).atZone(utcZone).toInstant().toEpochMilli()
        val t3 = YearMonth.of(2026, 12).atDay(3).atTime(11, 0).atZone(utcZone).toInstant().toEpochMilli()

        val id1 = repository.recordTransaction(TransactionType.EXPENSE, 3000L, dining.id, null, "工作餐", t1)
        val id2 = repository.recordTransaction(TransactionType.EXPENSE, 8000L, dining.id, null, "加班工作餐", t2)
        val id3 = repository.recordTransaction(TransactionType.INCOME, 50000L, salary.id, null, "奖金", t3)

        // 多维组合筛选：支出 + 餐饮 + 金额 >= 5000 + 关键词"工作餐" -> 仅命中 id2
        val filtered = repository.observeFilteredTransactions(
            startEpochMs = t1,
            endEpochMs = t3 + 1000L,
            type = TransactionType.EXPENSE,
            primaryCategoryId = dining.id,
            subCategoryId = null,
            minAmountMinor = 5000L,
            maxAmountMinor = 10000L,
            keyword = "工作餐"
        ).first()
        assertEquals(listOf(id2), filtered.map { it.id })

        // 混合收支批量改分类必须拒收并全量回滚
        var mixedRejected = false
        try {
            repository.batchUpdateTransactionCategory(listOf(id1, id3), transport.id, taxi.id)
        } catch (_: IllegalArgumentException) {
            mixedRejected = true
        }
        assertTrue(mixedRejected)
        assertEquals(dining.id, database.transactionDao().getById(id1)?.primaryCategoryId)

        // 同类型批量改分类成功
        val updatedCount = repository.batchUpdateTransactionCategory(listOf(id1, id2), transport.id, taxi.id)
        assertEquals(2, updatedCount)
        assertEquals(taxi.id, database.transactionDao().getById(id2)?.subCategoryId)

        // 批量软删除与批量撤销恢复
        assertTrue(repository.softDeleteTransaction(id1))
        val changed = repository.softDeleteActiveIds(listOf(id1, id2, id2))
        assertEquals(listOf(id2), changed)
        assertEquals(1, repository.restoreTransactionsBatch(changed))
        assertTrue(database.transactionDao().getById(id1)!!.isDeleted)
        assertTrue(repository.restoreTransaction(id1))
        assertEquals(2, repository.softDeleteTransactionsBatch(listOf(id1, id2)))
        assertEquals(1, repository.observeMonthTransactions(YearMonth.of(2026, 12)).first().size)
        assertEquals(2, repository.restoreTransactionsBatch(listOf(id1, id2)))
        assertEquals(3, repository.observeMonthTransactions(YearMonth.of(2026, 12)).first().size)
    }
}
