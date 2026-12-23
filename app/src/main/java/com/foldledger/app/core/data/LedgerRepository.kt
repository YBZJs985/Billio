package com.foldledger.app.core.data

import com.foldledger.app.core.database.dao.PrimaryCategoryTotalProjection
import com.foldledger.app.core.database.dao.SubCategoryTotalProjection
import com.foldledger.app.core.database.dao.TypeTotalProjection
import com.foldledger.app.core.database.dao.StatsBucketTotal
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.NoteUsageStatEntity
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.NoteSuggestionItem
import com.foldledger.app.core.model.PendingAutoRecordStatus
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.StatsDetailCursor
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.Flow
import java.time.YearMonth

/**
 * 分类删除前的影响评估摘要，用于向用户展示待迁移的活跃账单与子分类数。
 */
data class CategoryDeleteImpact(
    val activeTxCount: Int,
    val totalTxCount: Int,
    val subCategoryCount: Int
)

/**
 * 账本核心数据仓储接口，屏蔽底层 Room/数据源实现，供各业务界面与后续自动记账模块共享。
 */
data class LedgerMonthData(
    val transactions: List<TransactionEntity>,
    val totals: List<StatsBucketTotal>,
    val previousTotals: List<TypeTotalProjection>,
    val refundIds: Set<Long> = emptySet(),
    val refundMoney: Long = 0L,
    val netByBill: Map<Long, Long> = emptyMap(),
    val netExpense: Long? = null,
    val linkedRefundIds: Set<Long> = emptySet(),
    val personalByBill: Map<Long, Long> = emptyMap()
)

data class SearchRefunds(
    val creditIds: Set<Long> = emptySet(),
    val netByBill: Map<Long, Long> = emptyMap(),
    val linkedRefundIds: Set<Long> = emptySet(),
    val personalByBill: Map<Long, Long> = emptyMap()
)

interface LedgerRepository {

    fun observePrimaryCategories(type: TransactionType): Flow<List<CategoryEntity>>

    fun observeSubCategories(parentId: Long): Flow<List<CategoryEntity>>

    fun observeAllActiveCategories(): Flow<List<CategoryEntity>>

    fun observeRecentTransactions(limit: Int = 50): Flow<List<TransactionEntity>>

    fun observeMonthTransactions(yearMonth: YearMonth): Flow<List<TransactionEntity>>

    fun observeTransactionsByDateRange(startEpochMs: Long, endEpochMs: Long): Flow<List<TransactionEntity>>

    fun observeLedgerMonth(boundariesEpochMs: List<Long>, previousStart: Long, previousEnd: Long): Flow<LedgerMonthData>

    fun observeMonthSpend(boundariesEpochMs: List<Long>): Flow<List<StatsBucketTotal>>
    fun observeStatsBuckets(boundariesEpochMs: List<Long>): Flow<List<StatsBucketTotal>>

    fun observeStatsDetails(
        start: Long, end: Long, type: TransactionType?, primaryId: Long?, subId: Long?,
        limit: Int, cursor: StatsDetailCursor? = null, directOnly: Boolean = false
    ): Flow<List<TransactionEntity>>

    fun observeYearTransactions(year: Int): Flow<List<TransactionEntity>>

    fun observeTypeTotals(startEpochMs: Long, endEpochMs: Long): Flow<List<TypeTotalProjection>>

    fun observePrimaryCategoryTotals(
        type: TransactionType,
        startEpochMs: Long,
        endEpochMs: Long
    ): Flow<List<PrimaryCategoryTotalProjection>>

    fun observeSubCategoryTotals(
        type: TransactionType,
        primaryCategoryId: Long,
        startEpochMs: Long,
        endEpochMs: Long
    ): Flow<List<SubCategoryTotalProjection>>

    fun observeSearchTransactions(keyword: String, limit: Int = 100): Flow<List<TransactionEntity>>

    fun observeFilteredTransactions(
        startEpochMs: Long?,
        endEpochMs: Long?,
        type: TransactionType?,
        primaryCategoryId: Long?,
        subCategoryId: Long?,
        minAmountMinor: Long?,
        maxAmountMinor: Long?,
        keyword: String?,
        limit: Int = 500
    ): Flow<List<TransactionEntity>>

    fun observeActiveTransactionCount(): Flow<Int>

    /** Separate from the search text so typing does not re-read the refund history. */
    fun observeSearchRefunds(): Flow<SearchRefunds> = kotlinx.coroutines.flow.flowOf(SearchRefunds())

    fun observeNoteSuggestions(categoryId: Long, limit: Int = 8): Flow<List<NoteUsageStatEntity>>

    fun observeMergedNoteSuggestions(
        primaryCategoryId: Long,
        subCategoryId: Long?,
        limit: Int = 8
    ): Flow<List<NoteSuggestionItem>>

    fun observePendingAutoRecords(
        status: PendingAutoRecordStatus = PendingAutoRecordStatus.PENDING
    ): Flow<List<PendingAutoRecordEntity>>

    suspend fun getActiveCategoryCount(): Int

    /** 自动记账悬浮结果点击后按 id 打开账单编辑；其他仓储实现可不支持。 */
    suspend fun getTransactionById(id: Long): TransactionEntity? = null

    suspend fun ensureDefaultCategoriesSeeded()

    suspend fun recordTransaction(
        type: TransactionType,
        amountMinor: Long,
        primaryCategoryId: Long,
        subCategoryId: Long?,
        note: String,
        occurredAtEpochMs: Long,
        source: TransactionSource = TransactionSource.MANUAL,
        iconChoice: IconChoice? = null
    ): Long

    suspend fun updateTransaction(
        id: Long,
        type: TransactionType,
        amountMinor: Long,
        primaryCategoryId: Long,
        subCategoryId: Long?,
        note: String,
        occurredAtEpochMs: Long,
        iconChoice: IconChoice? = null
    )

    suspend fun softDeleteTransaction(id: Long): Boolean

    suspend fun restoreTransaction(id: Long): Boolean

    suspend fun softDeleteTransactionsBatch(ids: List<Long>): Int = softDeleteActiveIds(ids).size

    suspend fun softDeleteActiveIds(ids: List<Long>): List<Long>

    suspend fun restoreTransactionsBatch(ids: List<Long>): Int

    suspend fun batchUpdateTransactionCategory(
        ids: List<Long>,
        primaryCategoryId: Long,
        subCategoryId: Long?
    ): Int

    suspend fun createCategory(
        type: TransactionType,
        parentId: Long?,
        name: String,
        iconKey: String,
        colorToken: String = "default"
    ): Long

    suspend fun renameCategory(
        id: Long,
        newName: String,
        iconKey: String? = null
    )

    suspend fun updateCategory(
        id: Long,
        newName: String,
        iconKey: String
    )

    suspend fun reorderCategories(orderedIds: List<Long>)

    suspend fun getCategoryDeleteImpact(categoryId: Long): CategoryDeleteImpact

    suspend fun deleteCategorySafely(
        sourceCategoryId: Long,
        reassignTargetPrimaryId: Long? = null,
        reassignTargetSubId: Long? = null
    )

    suspend fun applyPersonalCategoryTemplate(): PersonalTemplateImportResult =
        PersonalTemplateImportResult(0, 0, 0, 0, 24, 75)

    fun observeAllCategories(): Flow<List<CategoryEntity>> = observeAllActiveCategories()

    suspend fun getCategoryActiveTxCounts(): Map<Long, Int> = emptyMap()

    suspend fun previewHideCategory(categoryId: Long): CategoryOperationPreview =
        CategoryOperationPreview("隐藏分类", 0, 0, emptyList(), "仅隐藏显示，历史账单与统计完整保留")

    suspend fun setCategoryArchived(categoryId: Long, archived: Boolean) {}

    suspend fun previewMoveSubCategory(subCategoryId: Long, targetPrimaryId: Long): CategoryOperationPreview =
        CategoryOperationPreview("迁移二级分类", 0, 0, emptyList(), "迁移所属一级分类，保留金额与备注")

    suspend fun moveSubCategoryToPrimary(subCategoryId: Long, targetPrimaryId: Long) {}

    suspend fun previewMergeCategories(sourceCategoryId: Long, targetCategoryId: Long): CategoryOperationPreview =
        CategoryOperationPreview("合并分类", 0, 0, emptyList(), "归并引用并清理重复分类")

    suspend fun mergeCategoriesSafely(sourceCategoryId: Long, targetCategoryId: Long) {}

    fun observeTopNoteCategoryStats(limit: Int = 300): Flow<List<com.foldledger.app.core.database.entity.NoteUsageStatEntity>> =
        kotlinx.coroutines.flow.flowOf(emptyList())
}
