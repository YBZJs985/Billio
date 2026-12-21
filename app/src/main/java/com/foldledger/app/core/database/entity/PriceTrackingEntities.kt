package com.foldledger.app.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "price_products")
data class PriceProduct(
    @PrimaryKey val id: String,
    val name: String,
    val specification: String,
    val dimension: String
) {
    fun isValid() = id.length in 1..64 && name.isNotBlank() && name.length <= 80 &&
        specification.isNotBlank() && specification.length <= 80 && dimension in setOf("MASS", "VOLUME", "COUNT")
}

@Serializable
@Entity(
    tableName = "price_observations",
    foreignKeys = [
        ForeignKey(TransactionEntity::class, ["id"], ["bill_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(PriceProduct::class, ["id"], ["product_id"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("product_id")]
)
data class PriceObservation(
    @PrimaryKey @ColumnInfo(name = "bill_id") val billId: Long,
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    @ColumnInfo(name = "quantity_milli") val quantityMilli: Long
)
