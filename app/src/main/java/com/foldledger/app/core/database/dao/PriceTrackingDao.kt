package com.foldledger.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import com.foldledger.app.core.database.entity.PriceObservation
import com.foldledger.app.core.database.entity.PriceProduct
import com.foldledger.app.core.database.entity.TransactionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PriceTrackingDao {
    @Query("SELECT * FROM price_products ORDER BY name, specification, id")
    fun observeProducts(): Flow<List<PriceProduct>>

    @Query("SELECT * FROM price_products ORDER BY name, specification, id")
    suspend fun products(): List<PriceProduct>

    @Query("SELECT * FROM price_products WHERE id = :id")
    suspend fun product(id: String): PriceProduct?

    @Insert
    suspend fun create(product: PriceProduct)

    @Insert
    suspend fun restoreProducts(products: List<PriceProduct>)

    @Query("DELETE FROM price_products")
    suspend fun clear()

    @Query("SELECT * FROM price_observations ORDER BY bill_id")
    suspend fun observations(): List<PriceObservation>

    @Query("SELECT * FROM price_observations WHERE product_id = :id")
    suspend fun forProduct(id: String): List<PriceObservation>

    @Query("SELECT * FROM price_observations WHERE bill_id = :billId")
    suspend fun observation(billId: Long): PriceObservation?

    @Query("""
        SELECT p.* FROM price_observations p JOIN transactions t ON t.id = p.bill_id
        WHERE t.occurred_at_epoch_ms >= :start AND t.occurred_at_epoch_ms < :end
    """)
    suspend fun observationsWithin(start: Long, end: Long): List<PriceObservation>

    @Upsert
    suspend fun save(observation: PriceObservation)

    @Insert
    suspend fun restoreObservations(observations: List<PriceObservation>)

    @Query("DELETE FROM price_observations WHERE bill_id = :billId")
    suspend fun remove(billId: Long)

    @Query("""
        SELECT * FROM transactions
        WHERE is_deleted = 0 AND type = 'EXPENSE' AND currency_code = 'CNY' AND amount_minor > 0
          AND occurred_at_epoch_ms <= :asOf
          AND (:query = '' OR INSTR(note, :query) > 0 OR INSTR(COALESCE(merchant, ''), :query) > 0)
          AND (occurred_at_epoch_ms < :before OR (occurred_at_epoch_ms = :before AND id < :beforeId))
        ORDER BY occurred_at_epoch_ms DESC, id DESC LIMIT 40
    """)
    suspend fun candidates(query: String, before: Long, beforeId: Long, asOf: Long): List<TransactionEntity>
}
