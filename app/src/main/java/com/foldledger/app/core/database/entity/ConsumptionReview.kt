package com.foldledger.app.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "consumption_reviews",
    foreignKeys = [ForeignKey(TransactionEntity::class, ["id"], ["bill_id"], onDelete = ForeignKey.CASCADE)])
data class ConsumptionReview(
    @PrimaryKey @ColumnInfo(name = "bill_id") val billId: Long,
    val mood: String,
    val reason: String,
    @ColumnInfo(name = "updated_epoch_ms") val updatedEpochMs: Long
) {
    fun isValid() = billId > 0 && mood in setOf("SATISFIED", "NEUTRAL", "RECONSIDER") && reason.length <= 200
}
