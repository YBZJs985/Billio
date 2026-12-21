package com.foldledger.app.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "refund_links",
    foreignKeys = [
        ForeignKey(TransactionEntity::class, ["id"], ["refund_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(TransactionEntity::class, ["id"], ["original_id"], onDelete = ForeignKey.SET_NULL)
    ],
    indices = [Index("original_id"), Index("request_key", unique = true)]
)
data class RefundLinkEntity(
    @PrimaryKey @ColumnInfo(name = "refund_id") val refundId: Long,
    @ColumnInfo(name = "original_id") val originalId: Long?,
    @ColumnInfo(name = "created_credit") val createdCredit: Boolean,
    @ColumnInfo(name = "request_key") val requestKey: String? = null
)
