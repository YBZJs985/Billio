package com.foldledger.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import com.foldledger.app.core.database.entity.ConsumptionReview

@Dao
interface ConsumptionReviewDao {
    @Query("SELECT * FROM consumption_reviews WHERE bill_id = :id")
    suspend fun review(id: Long): ConsumptionReview?

    @Query("SELECT * FROM consumption_reviews ORDER BY bill_id")
    suspend fun all(): List<ConsumptionReview>

    @Query("""
        SELECT r.* FROM transactions t JOIN consumption_reviews r ON t.id = r.bill_id
        WHERE t.is_deleted = 0 AND t.type = 'EXPENSE' AND t.currency_code = 'CNY'
          AND t.occurred_at_epoch_ms >= :start AND t.occurred_at_epoch_ms < :end
        ORDER BY t.occurred_at_epoch_ms DESC, t.id DESC
    """)
    suspend fun inPeriod(start: Long, end: Long): List<ConsumptionReview>

    @Query("""
        SELECT COUNT(*) FROM transactions WHERE is_deleted = 0 AND type = 'EXPENSE'
        AND currency_code = 'CNY'
        AND occurred_at_epoch_ms >= :start AND occurred_at_epoch_ms < :end
    """)
    suspend fun eligibleCount(start: Long, end: Long): Int

    @Upsert
    suspend fun save(review: ConsumptionReview)

    @Insert
    suspend fun restore(reviews: List<ConsumptionReview>)

    @Query("DELETE FROM consumption_reviews WHERE bill_id = :id")
    suspend fun remove(id: Long)

    @Query("DELETE FROM consumption_reviews")
    suspend fun clear()
}
