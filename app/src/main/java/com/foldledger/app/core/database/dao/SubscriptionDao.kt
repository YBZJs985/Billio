package com.foldledger.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.foldledger.app.core.database.entity.SubscriptionBrandUsageEntity
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.SubscriptionRenewalEntity
import com.foldledger.app.core.database.entity.SubscriptionUsageNote
import com.foldledger.app.core.database.entity.TransactionEntity
import kotlinx.coroutines.flow.Flow

data class SubscriptionPayment(val paidDay: Long, val amountMinor: Long)

@Dao
interface SubscriptionDao {
    @Query("SELECT * FROM subscriptions ORDER BY next_due_day, id")
    fun observeSubscriptions(): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions ORDER BY next_due_day, id")
    suspend fun subscriptions(): List<SubscriptionEntity>

    @Query("SELECT * FROM subscriptions WHERE id = :id")
    suspend fun get(id: Long): SubscriptionEntity?

    @Query("SELECT id FROM subscriptions WHERE notification_key = :key")
    suspend fun idForNotificationKey(key: String): Long?

    @Insert
    suspend fun insert(subscription: SubscriptionEntity): Long

    @Insert
    suspend fun insertSubscriptions(subscriptions: List<SubscriptionEntity>)

    @Update
    suspend fun update(subscription: SubscriptionEntity): Int

    @Query("DELETE FROM subscriptions WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM subscriptions")
    suspend fun deleteAllSubscriptions()

    @Query("SELECT * FROM subscription_renewals ORDER BY id")
    suspend fun renewals(): List<SubscriptionRenewalEntity>

    @Query("SELECT * FROM subscription_usage_notes ORDER BY subscription_id")
    suspend fun usageNotes(): List<SubscriptionUsageNote>

    @Upsert
    suspend fun saveUsageNote(note: SubscriptionUsageNote)

    @Upsert
    suspend fun restoreUsageNotes(notes: List<SubscriptionUsageNote>)

    @Query("DELETE FROM subscription_usage_notes WHERE subscription_id = :id")
    suspend fun removeUsageNote(id: Long)

    @Query("SELECT * FROM subscription_renewals WHERE subscription_id = :id ORDER BY due_day DESC, id DESC")
    fun observeRenewals(id: Long): Flow<List<SubscriptionRenewalEntity>>

    @Query("SELECT * FROM subscription_renewals WHERE subscription_id = :id AND due_day = :due")
    suspend fun renewalForDue(id: Long, due: Long): SubscriptionRenewalEntity?

    @Query("SELECT * FROM subscription_renewals WHERE transaction_id = :transactionId")
    suspend fun renewalForTransaction(transactionId: Long): SubscriptionRenewalEntity?

    @Insert
    suspend fun insertRenewal(renewal: SubscriptionRenewalEntity): Long

    @Insert
    suspend fun insertRenewals(renewals: List<SubscriptionRenewalEntity>)

    @Query("""
        SELECT r.paid_day AS paidDay, t.amount_minor AS amountMinor
        FROM subscription_renewals r JOIN transactions t ON r.transaction_id = t.id
        WHERE t.is_deleted = 0 AND t.type = 'EXPENSE' AND t.currency_code = 'CNY' AND r.paid_day IS NOT NULL
    """)
    suspend fun payments(): List<SubscriptionPayment>

    @Query("""
        SELECT t.* FROM transactions t
        WHERE t.is_deleted = 0 AND t.type = 'EXPENSE' AND t.currency_code = 'CNY'
          AND t.amount_minor > 0
          AND NOT EXISTS (SELECT 1 FROM subscription_renewals r WHERE r.transaction_id = t.id)
          AND (t.note LIKE '%' || :term || '%' ESCAPE '\' OR t.merchant LIKE '%' || :term || '%' ESCAPE '\')
        ORDER BY t.occurred_at_epoch_ms DESC, t.id DESC LIMIT 60
    """)
    fun observeLinkableTransactions(term: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM subscription_brand_usage ORDER BY pinned DESC, use_count DESC, last_used_epoch_ms DESC, brand_id ASC")
    fun observeBrandUsage(): Flow<List<SubscriptionBrandUsageEntity>>

    @Query("SELECT * FROM subscription_brand_usage ORDER BY pinned DESC, use_count DESC, last_used_epoch_ms DESC, brand_id ASC")
    suspend fun brandUsage(): List<SubscriptionBrandUsageEntity>

    @Query("SELECT * FROM subscription_brand_usage WHERE brand_id = :brandId")
    suspend fun brandUsageById(brandId: String): SubscriptionBrandUsageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBrandUsage(usage: SubscriptionBrandUsageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBrandUsages(usages: List<SubscriptionBrandUsageEntity>)

    @Query("DELETE FROM subscription_brand_usage")
    suspend fun deleteAllBrandUsage()

    @Query("""
        SELECT r.paid_minor FROM subscription_renewals r
        JOIN subscriptions s ON r.subscription_id = s.id
        WHERE s.brand_id = :brandId AND r.skipped = 0 AND r.paid_minor IS NOT NULL AND r.paid_minor > 0
        ORDER BY COALESCE(r.paid_day, r.due_day) DESC, r.id DESC LIMIT 1
    """)
    suspend fun latestPaidMinorForBrand(brandId: String): Long?

    @Query("""
        SELECT expected_minor FROM subscriptions
        WHERE brand_id = :brandId AND expected_minor > 0
        ORDER BY id DESC LIMIT 1
    """)
    suspend fun latestExpectedMinorForBrand(brandId: String): Long?

    @Query("SELECT DISTINCT custom_image_id FROM subscriptions WHERE icon_source_type = 'CUSTOM_IMAGE' AND custom_image_id != ''")
    suspend fun referencedCustomImageIds(): List<String>
}
