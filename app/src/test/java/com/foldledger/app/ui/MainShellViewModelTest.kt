package com.foldledger.app.ui

import androidx.lifecycle.SavedStateHandle
import com.foldledger.app.core.data.CategoryDeleteImpact
import com.foldledger.app.core.data.LedgerRepository
import com.foldledger.app.core.database.dao.PrimaryCategoryTotalProjection
import com.foldledger.app.core.database.dao.SubCategoryTotalProjection
import com.foldledger.app.core.database.dao.TypeTotalProjection
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.NoteUsageStatEntity
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.NoteSuggestionItem
import com.foldledger.app.core.model.PendingAutoRecordStatus
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainShellViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun savedStateHandle_restoresDraftAndDestinationAcrossRecreation() = runTest {
        val sharedHandle = SavedStateHandle()
        val repo = EmptyLedgerRepository()

        val initialVm = MainShellViewModel(sharedHandle, repo)
        initialVm.selectDestination(AppDestination.STATS)
        initialVm.setPanelExpanded(true)
        initialVm.updateDraftType(TransactionType.INCOME)
        initialVm.updateDraftAmount("520.00")
        initialVm.updateDraftNote("报销款")

        // 模拟配置变更/进程重建后使用同一 SavedStateHandle 恢复
        val restoredVm = MainShellViewModel(sharedHandle, repo)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            restoredVm.uiState.collect {}
        }

        val restoredState = restoredVm.uiState.value
        assertEquals(AppDestination.STATS, restoredState.selectedDestination)
        assertEquals(TransactionType.INCOME, restoredState.draft.type)
        assertEquals("520.00", restoredState.draft.amountInput)
        assertEquals("报销款", restoredState.draft.note)

        // 切换 Tab 仅收起单栏浮层，保留未提交草稿内容
        restoredVm.selectDestination(AppDestination.LEDGER)
        assertFalse(restoredVm.uiState.value.draft.isPanelExpanded)
        assertEquals("520.00", restoredVm.uiState.value.draft.amountInput)
        assertEquals("报销款", restoredVm.uiState.value.draft.note)
    }

    private class EmptyLedgerRepository : LedgerRepository {
        override fun observePrimaryCategories(type: TransactionType): Flow<List<CategoryEntity>> = flowOf(emptyList())
        override fun observeSubCategories(parentId: Long): Flow<List<CategoryEntity>> = flowOf(emptyList())
        override fun observeAllActiveCategories(): Flow<List<CategoryEntity>> = flowOf(emptyList())
        override fun observeRecentTransactions(limit: Int): Flow<List<TransactionEntity>> = flowOf(emptyList())
        override fun observeMonthTransactions(yearMonth: YearMonth): Flow<List<TransactionEntity>> = flowOf(emptyList())
        override fun observeTransactionsByDateRange(startEpochMs: Long, endEpochMs: Long): Flow<List<TransactionEntity>> = flowOf(emptyList())
        override fun observeLedgerMonth(boundariesEpochMs: List<Long>, previousStart: Long, previousEnd: Long) =
            flowOf(com.foldledger.app.core.data.LedgerMonthData(emptyList(), emptyList(), emptyList()))

        override fun observeMonthSpend(boundariesEpochMs: List<Long>) = observeStatsBuckets(boundariesEpochMs)
        override fun observeStatsBuckets(boundariesEpochMs: List<Long>) =
            flowOf(emptyList<com.foldledger.app.core.database.dao.StatsBucketTotal>())

        override fun observeStatsDetails(
            start: Long, end: Long, type: TransactionType?, primaryId: Long?, subId: Long?,
            limit: Int, cursor: com.foldledger.app.core.model.StatsDetailCursor?, directOnly: Boolean
        ) = flowOf(emptyList<TransactionEntity>())

        override fun observeYearTransactions(year: Int): Flow<List<TransactionEntity>> = flowOf(emptyList())
        override fun observeTypeTotals(startEpochMs: Long, endEpochMs: Long): Flow<List<TypeTotalProjection>> = flowOf(emptyList())
        override fun observePrimaryCategoryTotals(
            type: TransactionType,
            startEpochMs: Long,
            endEpochMs: Long
        ): Flow<List<PrimaryCategoryTotalProjection>> = flowOf(emptyList())
        override fun observeSubCategoryTotals(
            type: TransactionType,
            primaryCategoryId: Long,
            startEpochMs: Long,
            endEpochMs: Long
        ): Flow<List<SubCategoryTotalProjection>> = flowOf(emptyList())
        override fun observeSearchTransactions(keyword: String, limit: Int): Flow<List<TransactionEntity>> = flowOf(emptyList())
        override fun observeFilteredTransactions(
            startEpochMs: Long?,
            endEpochMs: Long?,
            type: TransactionType?,
            primaryCategoryId: Long?,
            subCategoryId: Long?,
            minAmountMinor: Long?,
            maxAmountMinor: Long?,
            keyword: String?,
            limit: Int
        ): Flow<List<TransactionEntity>> = flowOf(emptyList())
        override fun observeActiveTransactionCount(): Flow<Int> = flowOf(0)
        override fun observeNoteSuggestions(categoryId: Long, limit: Int): Flow<List<NoteUsageStatEntity>> = flowOf(emptyList())
        override fun observeMergedNoteSuggestions(
            primaryCategoryId: Long,
            subCategoryId: Long?,
            limit: Int
        ): Flow<List<NoteSuggestionItem>> = flowOf(emptyList())
        override fun observePendingAutoRecords(status: PendingAutoRecordStatus): Flow<List<PendingAutoRecordEntity>> = flowOf(emptyList())
        override suspend fun getActiveCategoryCount(): Int = 0
        override suspend fun ensureDefaultCategoriesSeeded() = Unit
        override suspend fun recordTransaction(
            type: TransactionType,
            amountMinor: Long,
            primaryCategoryId: Long,
            subCategoryId: Long?,
            note: String,
            occurredAtEpochMs: Long,
            source: TransactionSource,
            iconChoice: com.foldledger.app.core.data.IconChoice?
        ): Long = 0L
        override suspend fun updateTransaction(
            id: Long,
            type: TransactionType,
            amountMinor: Long,
            primaryCategoryId: Long,
            subCategoryId: Long?,
            note: String,
            occurredAtEpochMs: Long,
            iconChoice: com.foldledger.app.core.data.IconChoice?
        ) = Unit
        override suspend fun softDeleteTransaction(id: Long): Boolean = false
        override suspend fun restoreTransaction(id: Long): Boolean = false
        override suspend fun softDeleteActiveIds(ids: List<Long>): List<Long> = emptyList()
        override suspend fun restoreTransactionsBatch(ids: List<Long>): Int = 0
        override suspend fun batchUpdateTransactionCategory(
            ids: List<Long>,
            primaryCategoryId: Long,
            subCategoryId: Long?
        ): Int = 0
        override suspend fun createCategory(
            type: TransactionType,
            parentId: Long?,
            name: String,
            iconKey: String,
            colorToken: String
        ): Long = 0L
        override suspend fun renameCategory(id: Long, newName: String, iconKey: String?) = Unit
        override suspend fun updateCategory(id: Long, newName: String, iconKey: String) = Unit
        override suspend fun reorderCategories(orderedIds: List<Long>) = Unit
        override suspend fun getCategoryDeleteImpact(categoryId: Long): CategoryDeleteImpact =
            CategoryDeleteImpact(0, 0, 0)
        override suspend fun deleteCategorySafely(
            sourceCategoryId: Long,
            reassignTargetPrimaryId: Long?,
            reassignTargetSubId: Long?
        ) = Unit
    }
}
