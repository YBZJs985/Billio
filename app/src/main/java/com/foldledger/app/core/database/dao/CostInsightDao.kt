package com.foldledger.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.foldledger.app.core.database.entity.CategoryCostProfileEntity
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.SubscriptionRenewalEntity
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.TransactionCostTagEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CostInsightDao {

    @Query("SELECT * FROM category_cost_profiles ORDER BY category_id ASC")
    fun observeCategoryCostProfiles(): Flow<List<CategoryCostProfileEntity>>

    @Query("SELECT * FROM category_cost_profiles ORDER BY category_id ASC")
    suspend fun getCategoryCostProfilesOnce(): List<CategoryCostProfileEntity>

    @Query("SELECT * FROM category_cost_profiles WHERE category_id = :categoryId LIMIT 1")
    suspend fun getCategoryCostProfile(categoryId: Long): CategoryCostProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategoryCostProfile(profile: CategoryCostProfileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategoryCostProfiles(profiles: List<CategoryCostProfileEntity>)

    @Query("DELETE FROM category_cost_profiles")
    suspend fun deleteAllCategoryCostProfiles()

    @Query("SELECT * FROM transaction_cost_tags ORDER BY transaction_id ASC")
    fun observeTransactionCostTags(): Flow<List<TransactionCostTagEntity>>

    @Query("SELECT * FROM transaction_cost_tags ORDER BY transaction_id ASC")
    suspend fun getTransactionCostTagsOnce(): List<TransactionCostTagEntity>

    @Query("SELECT * FROM transaction_cost_tags WHERE transaction_id = :transactionId LIMIT 1")
    suspend fun getTransactionCostTag(transactionId: Long): TransactionCostTagEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransactionCostTag(tag: TransactionCostTagEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransactionCostTags(tags: List<TransactionCostTagEntity>)

    @Query("DELETE FROM transaction_cost_tags WHERE transaction_id = :transactionId")
    suspend fun deleteTransactionCostTag(transactionId: Long)

    @Query("UPDATE transaction_cost_tags SET include_in_living_cost = NULL, updated_at_epoch_ms = :updatedAtEpochMs WHERE include_in_living_cost IS NOT NULL")
    suspend fun clearAllIncludeOverrides(updatedAtEpochMs: Long)

    @Query("DELETE FROM transaction_cost_tags")
    suspend fun deleteAllTransactionCostTags()

    @Query("SELECT * FROM categories ORDER BY type ASC, sort_order ASC, id ASC")
    fun observeAllCategories(): Flow<List<CategoryEntity>>

    @Query(
        """
        SELECT * FROM transactions
        WHERE is_deleted = 0
          AND type = 'EXPENSE'
          AND include_in_totals = 1
          AND currency_code = 'CNY'
          AND occurred_at_epoch_ms >= :startEpochMs
          AND occurred_at_epoch_ms < :endEpochMs
        ORDER BY occurred_at_epoch_ms DESC, id DESC
        """
    )
    fun observeValidExpensesInRange(startEpochMs: Long, endEpochMs: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM subscriptions ORDER BY next_due_day ASC, id ASC")
    fun observeAllSubscriptions(): Flow<List<SubscriptionEntity>>

    @Query("SELECT transaction_id FROM subscription_renewals WHERE transaction_id IS NOT NULL")
    fun observeLinkedSubscriptionTransactionIds(): Flow<List<Long>>

    @Query("""SELECT * FROM transactions WHERE is_deleted = 0 AND type = 'EXPENSE'
        AND include_in_totals = 1 AND currency_code = 'CNY' AND occurred_at_epoch_ms >= :start
        AND occurred_at_epoch_ms < :end ORDER BY occurred_at_epoch_ms DESC, id DESC""")
    suspend fun runwayExpenses(start: Long, end: Long): List<TransactionEntity>

    @Query("""SELECT * FROM transactions WHERE is_deleted = 0 AND type = 'INCOME'
        AND include_in_totals = 1 AND currency_code = 'CNY' AND occurred_at_epoch_ms >= :start
        AND occurred_at_epoch_ms < :end AND extra_metadata_json LIKE '%"refund_of_ref"%' ORDER BY occurred_at_epoch_ms, id""")
    suspend fun forecastRefunds(start: Long, end: Long): List<TransactionEntity>

    @Query("""SELECT * FROM transactions WHERE is_deleted = 0 AND type = 'EXPENSE'
        AND include_in_totals = 1 AND currency_code = 'CNY' AND external_ref IN (:refs)""")
    suspend fun forecastRefundSources(refs: List<String>): List<TransactionEntity>

    @Query("""SELECT MIN(occurred_at_epoch_ms) FROM transactions WHERE is_deleted = 0 AND type = 'EXPENSE'
        AND include_in_totals = 1 AND currency_code = 'CNY' AND amount_minor > 0""")
    suspend fun forecastEarliestExpense(): Long?

    @Query("""SELECT tags.* FROM transaction_cost_tags tags JOIN transactions t ON t.id = tags.transaction_id
        WHERE t.occurred_at_epoch_ms >= :start AND t.occurred_at_epoch_ms < :end""")
    suspend fun runwayTags(start: Long, end: Long): List<TransactionCostTagEntity>

    @Query("SELECT * FROM categories")
    suspend fun runwayCategories(): List<CategoryEntity>

    @Query("SELECT * FROM subscription_renewals WHERE transaction_id IN (:ids)")
    suspend fun forecastRenewalLinks(ids: List<Long>): List<SubscriptionRenewalEntity>

    @Query("""SELECT r.* FROM subscription_renewals r
        LEFT JOIN transactions t ON t.id = r.transaction_id
        JOIN subscriptions s ON s.id = r.subscription_id
        WHERE (t.occurred_at_epoch_ms >= :start AND t.occurred_at_epoch_ms < :end)
            OR r.due_day >= :today OR r.due_day = s.next_due_day""")
    suspend fun runwayRenewals(start: Long, end: Long, today: Long): List<SubscriptionRenewalEntity>
}
