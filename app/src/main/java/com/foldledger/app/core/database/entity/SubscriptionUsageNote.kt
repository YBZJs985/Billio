package com.foldledger.app.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "subscription_usage_notes",
    foreignKeys = [ForeignKey(SubscriptionEntity::class, ["id"], ["subscription_id"], onDelete = ForeignKey.CASCADE)]
)
data class SubscriptionUsageNote(
    @PrimaryKey @ColumnInfo(name = "subscription_id") val subscriptionId: Long,
    @ColumnInfo(name = "observed_count") val count: Int?,
    @ColumnInfo(name = "observed_days") val days: Int?,
    @ColumnInfo(name = "explicit_low") val low: Boolean
) {
    fun isValid() = subscriptionId > 0 &&
        ((count == null && days == null) || (count != null && count in 0..1_000_000 && days != null && days in 1..3650))
}
