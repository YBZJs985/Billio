package com.foldledger.app.core.database.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.foldledger.app.core.database.entity.LedgerBookCategoryEntity
import com.foldledger.app.core.database.entity.LedgerBookEntity
import com.foldledger.app.core.database.entity.TransactionLedgerEntity
import kotlinx.coroutines.flow.Flow

data class LedgerTxStatsProjection(
    @ColumnInfo(name = "ledger_id") val ledgerId: Long,
    @ColumnInfo(name = "tx_count") val txCount: Int,
    @ColumnInfo(name = "expense_minor") val expenseMinor: Long,
    @ColumnInfo(name = "income_minor") val incomeMinor: Long
)

@Dao
interface LedgerBookDao {

    @Query("SELECT * FROM ledger_books WHERE is_archived = 0 ORDER BY is_default DESC, sort_order ASC, id ASC")
    fun observeActiveBooks(): Flow<List<LedgerBookEntity>>

    @Query("SELECT * FROM ledger_books ORDER BY is_default DESC, sort_order ASC, id ASC")
    fun observeAllBooks(): Flow<List<LedgerBookEntity>>

    @Query("SELECT * FROM ledger_books ORDER BY is_default DESC, sort_order ASC, id ASC")
    suspend fun getAllBooksOnce(): List<LedgerBookEntity>

    @Query("SELECT * FROM ledger_books WHERE id = :id LIMIT 1")
    suspend fun getBookById(id: Long): LedgerBookEntity?

    @Query("SELECT * FROM ledger_books WHERE is_default = 1 LIMIT 1")
    suspend fun getDefaultBook(): LedgerBookEntity?

    @Query("SELECT COUNT(*) FROM ledger_books")
    suspend fun countAll(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBook(book: LedgerBookEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBooks(books: List<LedgerBookEntity>)

    @Update
    suspend fun updateBook(book: LedgerBookEntity)

    @Query("UPDATE ledger_books SET is_default = CASE WHEN id = :bookId THEN 1 ELSE 0 END, updated_at_epoch_ms = :now")
    suspend fun setDefaultBook(bookId: Long, now: Long)

    @Query("UPDATE ledger_books SET is_archived = :archived, updated_at_epoch_ms = :now WHERE id = :bookId")
    suspend fun setArchived(bookId: Long, archived: Boolean, now: Long)

    @Query("DELETE FROM ledger_books WHERE id = :bookId")
    suspend fun deleteBook(bookId: Long)

    @Query("SELECT * FROM ledger_book_categories")
    fun observeAllCategoryBindings(): Flow<List<LedgerBookCategoryEntity>>

    @Query("SELECT * FROM ledger_book_categories")
    suspend fun getAllCategoryBindingsOnce(): List<LedgerBookCategoryEntity>

    @Query("SELECT category_id FROM ledger_book_categories WHERE ledger_id = :ledgerId")
    suspend fun getCategoryIdsForBook(ledgerId: Long): List<Long>

    @Query("DELETE FROM ledger_book_categories WHERE ledger_id = :ledgerId")
    suspend fun clearBookCategories(ledgerId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookCategories(bindings: List<LedgerBookCategoryEntity>)

    @Query("SELECT * FROM transaction_ledgers")
    fun observeAllTransactionLedgers(): Flow<List<TransactionLedgerEntity>>

    @Query("SELECT * FROM transaction_ledgers")
    suspend fun getAllTransactionLedgersOnce(): List<TransactionLedgerEntity>

    @Query("SELECT ledger_id FROM transaction_ledgers WHERE transaction_id = :transactionId LIMIT 1")
    suspend fun getLedgerIdForTransaction(transactionId: Long): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun bindTransactionLedger(binding: TransactionLedgerEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun bindTransactionLedgers(bindings: List<TransactionLedgerEntity>)

    @Query("DELETE FROM transaction_ledgers WHERE transaction_id = :transactionId")
    suspend fun unbindTransactionLedger(transactionId: Long)

    @Query("UPDATE transaction_ledgers SET ledger_id = :targetLedgerId WHERE ledger_id = :sourceLedgerId")
    suspend fun migrateTransactionsToLedger(sourceLedgerId: Long, targetLedgerId: Long)

    @Query(
        """
        SELECT COALESCE(tl.ledger_id, :defaultLedgerId) AS ledger_id,
               COUNT(*) AS tx_count,
               COALESCE(SUM(CASE WHEN t.type = 'EXPENSE' AND t.include_in_totals = 1 THEN t.amount_minor ELSE 0 END), 0) AS expense_minor,
               COALESCE(SUM(CASE WHEN t.type = 'INCOME' AND t.include_in_totals = 1 THEN t.amount_minor ELSE 0 END), 0) AS income_minor
        FROM transactions t
        LEFT JOIN transaction_ledgers tl ON tl.transaction_id = t.id
        WHERE t.is_deleted = 0
        GROUP BY COALESCE(tl.ledger_id, :defaultLedgerId)
        """
    )
    fun observeLedgerStats(defaultLedgerId: Long): Flow<List<LedgerTxStatsProjection>>

    @Query("DELETE FROM transaction_ledgers")
    suspend fun deleteAllTransactionLedgers()

    @Query("DELETE FROM ledger_book_categories")
    suspend fun deleteAllBookCategories()

    @Query("DELETE FROM ledger_books")
    suspend fun deleteAllBooks()
}
