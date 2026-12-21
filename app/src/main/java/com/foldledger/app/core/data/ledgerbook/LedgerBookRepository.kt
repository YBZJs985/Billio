package com.foldledger.app.core.data.ledgerbook

import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.LedgerBookCategoryEntity
import com.foldledger.app.core.database.entity.LedgerBookEntity
import com.foldledger.app.core.database.entity.TransactionLedgerEntity
import com.foldledger.app.ui.designpreview.PreviewCategory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class LedgerBookOverview(
    val book: LedgerBookEntity,
    val categoryIds: Set<Long>,
    val txCount: Int,
    val expenseMinor: Long,
    val incomeMinor: Long
)

data class LedgerBookScenePreset(
    val id: String,
    val name: String,
    val iconKey: String,
    val colorToken: String,
    val useAllCategories: Boolean,
    val suggestedPrimaryNames: Set<String>
)

object LedgerBookPresets {
    val all: List<LedgerBookScenePreset> = listOf(
        LedgerBookScenePreset("daily", "日常账本", "home", "gold", true, emptySet()),
        LedgerBookScenePreset("travel", "旅行账本", "luggage", "blue", false, setOf("交通", "餐饮", "饮品", "购物", "娱乐", "其他")),
        LedgerBookScenePreset("renovation", "装修账本", "renovation", "coral", false, setOf("居住", "购物", "日用", "其他")),
        LedgerBookScenePreset("car", "养车账本", "sedan", "slate", false, setOf("交通", "日用", "其他")),
        LedgerBookScenePreset("pet", "宠物账本", "cat", "green", false, setOf("购物", "日用", "医疗", "其他")),
        LedgerBookScenePreset("work", "办公报销", "work_badge", "violet", false, setOf("餐饮", "饮品", "交通", "学习", "其他", "工资")),
        LedgerBookScenePreset("social", "人情往来", "gift", "coral", false, setOf("餐饮", "购物", "其他"))
    )

    fun filterPreviewCategories(
        categories: List<PreviewCategory>,
        overview: LedgerBookOverview?
    ): List<PreviewCategory> {
        if (overview == null || overview.book.useAllCategories || overview.categoryIds.isEmpty()) {
            return categories
        }
        val filtered = categories.filter { it.id in overview.categoryIds }
        return filtered.ifEmpty { categories }
    }

    fun matchCategoryIds(
        allPrimaryCategories: List<CategoryEntity>,
        preset: LedgerBookScenePreset
    ): Set<Long> {
        if (preset.useAllCategories || preset.suggestedPrimaryNames.isEmpty()) return emptySet()
        return allPrimaryCategories
            .filter { it.parentId == null && !it.isArchived && it.name in preset.suggestedPrimaryNames }
            .mapTo(mutableSetOf()) { it.id }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LedgerBookRepository(
    private val database: FoldLedgerDatabase,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val dao = database.ledgerBookDao()
    private val seedMutex = Mutex()

    suspend fun ensureDefaultBookSeeded(): LedgerBookEntity {
        dao.getDefaultBook()?.let { return it }
        return seedMutex.withLock {
            database.withTransaction {
                dao.getDefaultBook()?.let { return@withTransaction it }
                val existing = dao.getAllBooksOnce()
                val now = clock()
                if (existing.isNotEmpty()) {
                    val first = existing.first()
                    dao.setDefaultBook(first.id, now)
                    return@withTransaction first.copy(isDefault = true, updatedAtEpochMs = now)
                }
                val id = dao.insertBook(
                    LedgerBookEntity(
                        name = DEFAULT_BOOK_NAME,
                        iconKey = "home",
                        colorToken = "gold",
                        useAllCategories = true,
                        isDefault = true,
                        sortOrder = 0,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now
                    )
                )
                requireNotNull(dao.getBookById(id))
            }
        }
    }

    fun observeActiveBooks(): Flow<List<LedgerBookEntity>> = dao.observeActiveBooks().distinctUntilChanged()

    fun observeAllBooks(): Flow<List<LedgerBookEntity>> = dao.observeAllBooks().distinctUntilChanged()

    fun observeTransactionLedgerMap(): Flow<Map<Long, Long>> =
        dao.observeAllTransactionLedgers()
            .map { rows -> rows.associate { it.transactionId to it.ledgerId } }
            .distinctUntilChanged()

    fun observeBookOverviews(includeArchived: Boolean = false): Flow<List<LedgerBookOverview>> {
        val booksFlow = if (includeArchived) dao.observeAllBooks() else dao.observeActiveBooks()
        return booksFlow.flatMapLatest { books ->
            val defaultId = books.firstOrNull { it.isDefault }?.id ?: books.firstOrNull()?.id ?: 1L
            if (books.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(
                    dao.observeAllCategoryBindings(),
                    dao.observeLedgerStats(defaultId)
                ) { bindings, stats ->
                    val catsByBook = bindings.groupBy({ it.ledgerId }, { it.categoryId })
                    val statsByBook = stats.associateBy { it.ledgerId }
                    books.map { book ->
                        val stat = statsByBook[book.id]
                        LedgerBookOverview(
                            book = book,
                            categoryIds = catsByBook[book.id]?.toSet().orEmpty(),
                            txCount = stat?.txCount ?: 0,
                            expenseMinor = stat?.expenseMinor ?: 0L,
                            incomeMinor = stat?.incomeMinor ?: 0L
                        )
                    }
                }
            }
        }.distinctUntilChanged()
    }

    suspend fun createBook(
        name: String,
        iconKey: String,
        colorToken: String,
        useAllCategories: Boolean,
        categoryIds: Set<Long>,
        defaultAssetId: Long? = null
    ): Long {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty() && cleanName.length <= 20) { "账本名称需在 1–20 字以内" }
        val now = clock()
        return database.withTransaction {
            ensureDefaultBookSeeded()
            val nextOrder = (dao.getAllBooksOnce().maxOfOrNull { it.sortOrder } ?: 0) + 1
            val bookId = dao.insertBook(
                LedgerBookEntity(
                    name = cleanName,
                    iconKey = iconKey.ifBlank { "home" },
                    colorToken = colorToken.ifBlank { "gold" },
                    useAllCategories = useAllCategories,
                    defaultAssetId = defaultAssetId,
                    isDefault = false,
                    sortOrder = nextOrder,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now
                )
            )
            if (!useAllCategories && categoryIds.isNotEmpty()) {
                dao.insertBookCategories(categoryIds.map { LedgerBookCategoryEntity(bookId, it) })
            }
            bookId
        }
    }

    suspend fun updateBook(
        bookId: Long,
        name: String,
        iconKey: String,
        colorToken: String,
        useAllCategories: Boolean,
        categoryIds: Set<Long>,
        defaultAssetId: Long? = null
    ) {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty() && cleanName.length <= 20) { "账本名称需在 1–20 字以内" }
        val now = clock()
        database.withTransaction {
            val existing = requireNotNull(dao.getBookById(bookId)) { "账本不存在" }
            dao.updateBook(
                existing.copy(
                    name = cleanName,
                    iconKey = iconKey.ifBlank { existing.iconKey },
                    colorToken = colorToken.ifBlank { existing.colorToken },
                    useAllCategories = useAllCategories,
                    defaultAssetId = defaultAssetId,
                    updatedAtEpochMs = now
                )
            )
            dao.clearBookCategories(bookId)
            if (!useAllCategories && categoryIds.isNotEmpty()) {
                dao.insertBookCategories(categoryIds.map { LedgerBookCategoryEntity(bookId, it) })
            }
        }
    }

    suspend fun setDefaultBook(bookId: Long) {
        val now = clock()
        database.withTransaction {
            val existing = requireNotNull(dao.getBookById(bookId)) { "账本不存在" }
            if (existing.isArchived) {
                dao.setArchived(bookId, false, now)
            }
            dao.setDefaultBook(bookId, now)
        }
    }

    suspend fun deleteBookSafely(bookId: Long) {
        database.withTransaction {
            val existing = requireNotNull(dao.getBookById(bookId)) { "账本不存在" }
            require(!existing.isDefault) { "默认账本不可删除，请先将其他账本设为默认" }
            val defaultBook = ensureDefaultBookSeeded()
            dao.migrateTransactionsToLedger(bookId, defaultBook.id)
            dao.deleteBook(bookId)
        }
    }

    suspend fun bindTransaction(transactionId: Long, ledgerId: Long?) {
        database.withTransaction {
            if (ledgerId == null) {
                dao.unbindTransactionLedger(transactionId)
            } else {
                val book = dao.getBookById(ledgerId)
                if (book != null) {
                    dao.bindTransactionLedger(TransactionLedgerEntity(transactionId, book.id))
                }
            }
        }
    }

    suspend fun getLedgerIdForTransaction(transactionId: Long): Long? =
        dao.getLedgerIdForTransaction(transactionId)

    companion object {
        const val DEFAULT_BOOK_NAME = "日常账本"
        const val ALL_BOOKS_FILTER_ID = 0L
    }
}
