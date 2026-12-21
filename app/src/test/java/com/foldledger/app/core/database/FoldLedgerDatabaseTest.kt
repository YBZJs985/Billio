package com.foldledger.app.core.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.NoteUsageStatEntity
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.PendingAutoRecordStatus
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class FoldLedgerDatabaseTest {

    private lateinit var database: FoldLedgerDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(FoldLedgerDatabase.ForeignKeyEnableCallback)
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun categoryAndTransactionLifecycle_protectsHistoricalIntegrity() = runTest {
        val now = 1_700_000_000_000L
        val categoryDao = database.categoryDao()
        val transactionDao = database.transactionDao()

        val foodId = categoryDao.insert(
            CategoryEntity(
                type = TransactionType.EXPENSE,
                name = "餐饮",
                iconKey = "food",
                colorToken = "cat_food",
                sortOrder = 1,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
        )
        val coffeeId = categoryDao.insert(
            CategoryEntity(
                parentId = foodId,
                type = TransactionType.EXPENSE,
                name = "咖啡",
                iconKey = "coffee",
                colorToken = "cat_food",
                sortOrder = 1,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
        )

        // 支持不填二级分类，也支持填二级分类
        val txPrimaryOnlyId = transactionDao.insert(
            TransactionEntity(
                type = TransactionType.EXPENSE,
                amountMinor = 2500L,
                occurredAtEpochMs = now,
                primaryCategoryId = foodId,
                subCategoryId = null,
                note = "午饭",
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
        )
        val txWithSubId = transactionDao.insert(
            TransactionEntity(
                type = TransactionType.EXPENSE,
                amountMinor = 3200L,
                occurredAtEpochMs = now + 1000L,
                primaryCategoryId = foodId,
                subCategoryId = coffeeId,
                note = "拿铁",
                createdAtEpochMs = now + 1000L,
                updatedAtEpochMs = now + 1000L
            )
        )

        // 修改分类名称不得破坏账单外键关联
        val originalFood = categoryDao.getById(foodId)!!
        categoryDao.update(originalFood.copy(name = "美食餐饮", updatedAtEpochMs = now + 2000L))
        val fetchedTx = transactionDao.getById(txPrimaryOnlyId)!!
        assertEquals(foodId, fetchedTx.primaryCategoryId)

        // 删除已被账单引用的二级分类，账单二级分类置空而非丢失账单
        categoryDao.deleteById(coffeeId)
        val txAfterSubDelete = transactionDao.getById(txWithSubId)
        assertNotNull(txAfterSubDelete)
        assertNull(txAfterSubDelete?.subCategoryId)

        // 删除已被账单引用的一级分类，必须触发外键 RESTRICT 拦截
        var restricted = false
        try {
            categoryDao.deleteById(foodId)
        } catch (_: SQLiteConstraintException) {
            restricted = true
        }
        assertTrue(restricted)

        // 将账单迁移到另一分类后，原分类可安全删除，历史账单保留且金额不变
        val diningTargetId = categoryDao.insert(
            CategoryEntity(
                type = TransactionType.EXPENSE,
                name = "日常饮食",
                iconKey = "food",
                colorToken = "cat_food",
                sortOrder = 2,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
        )
        transactionDao.reassignPrimaryCategory(
            sourcePrimaryId = foodId,
            targetPrimaryId = diningTargetId,
            targetSubId = null,
            updatedAtEpochMs = now + 3000L
        )
        categoryDao.deleteById(foodId)
        assertEquals(diningTargetId, transactionDao.getById(txPrimaryOnlyId)?.primaryCategoryId)
        assertEquals(2500L, transactionDao.getById(txPrimaryOnlyId)?.amountMinor)
    }

    @Test
    fun noteUsageStats_andPendingAutoRecords_workAsExpected() = runTest {
        val now = 1_700_000_000_000L
        val categoryId = database.categoryDao().insert(
            CategoryEntity(
                type = TransactionType.EXPENSE,
                name = "餐饮",
                iconKey = "food",
                colorToken = "cat_food",
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
        )

        val noteDao = database.noteUsageStatDao()
        val statId = noteDao.insert(
            NoteUsageStatEntity(
                categoryId = categoryId,
                normalizedNote = "冰美式",
                displayNote = "冰美式",
                useCount = 1,
                lastUsedAtEpochMs = now
            )
        )
        noteDao.incrementUsage(statId, "冰美式", now + 5000L)
        val suggestions = noteDao.observeSuggestions(categoryId).first()
        assertEquals(1, suggestions.size)
        assertEquals(2, suggestions.first().useCount)

        val pendingDao = database.pendingAutoRecordDao()
        pendingDao.insert(
            PendingAutoRecordEntity(
                sourcePackage = "com.tencent.mm",
                ruleId = "wechat_pay_v1",
                detectedType = TransactionType.EXPENSE,
                amountMinor = 1850L,
                merchant = "便利店",
                dedupKey = "mm_1850_1700000000",
                status = PendingAutoRecordStatus.PENDING,
                detectedAtEpochMs = now,
                updatedAtEpochMs = now
            )
        )
        val pendingList = pendingDao.observeByStatus(PendingAutoRecordStatus.PENDING).first()
        assertEquals(1, pendingList.size)
        assertEquals(1850L, pendingList.first().amountMinor)
    }
}
