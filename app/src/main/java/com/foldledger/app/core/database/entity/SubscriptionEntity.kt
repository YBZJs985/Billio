package com.foldledger.app.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

enum class SubscriptionIconSource {
    BRAND,
    CAT3D,
    CUSTOM_IMAGE;

    companion object {
        fun fromWire(raw: String?): SubscriptionIconSource = when (raw?.trim()?.uppercase()) {
            "BRAND" -> BRAND
            "CUSTOM_IMAGE" -> CUSTOM_IMAGE
            else -> CAT3D
        }
    }
}

@Serializable
@Entity(tableName = "subscription_brand_usage")
data class SubscriptionBrandUsageEntity(
    @PrimaryKey @ColumnInfo(name = "brand_id") val brandId: String,
    @ColumnInfo(name = "use_count", defaultValue = "0") val useCount: Int = 0,
    @ColumnInfo(name = "last_used_epoch_ms", defaultValue = "0") val lastUsedEpochMs: Long = 0L,
    @ColumnInfo(name = "pinned", defaultValue = "0") val pinned: Boolean = false
)

@Serializable
@Entity(
    tableName = "subscriptions",
    foreignKeys = [
        ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["primary_category_id"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["sub_category_id"], onDelete = ForeignKey.SET_NULL)
    ],
    indices = [Index("primary_category_id"), Index("sub_category_id"), Index("next_due_day"),
        Index(value = ["notification_key"], unique = true)]
)
data class SubscriptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "icon_key") val iconKey: String,
    @ColumnInfo(name = "theme_key") val themeKey: String,
    @ColumnInfo(name = "expected_minor") val expectedMinor: Long,
    @ColumnInfo(name = "primary_category_id") val primaryCategoryId: Long?,
    @ColumnInfo(name = "sub_category_id") val subCategoryId: Long?,
    @ColumnInfo(name = "start_day") val startDay: Long,
    @ColumnInfo(name = "next_due_day") val nextDueDay: Long,
    @ColumnInfo(name = "anchor_day") val anchorDay: Int,
    val cycle: String,
    @ColumnInfo(name = "custom_days") val customDays: Int?,
    @ColumnInfo(name = "auto_renew") val autoRenew: Boolean,
    @ColumnInfo(name = "reminder_days") val reminderDays: String,
    @ColumnInfo(name = "reminder_minute") val reminderMinute: Int,
    val note: String,
    val status: String,
    @ColumnInfo(name = "notification_key") val notificationKey: String = java.util.UUID.randomUUID().toString(),
    @ColumnInfo(name = "icon_source_type", defaultValue = "'CAT3D'") val iconSourceType: String = SubscriptionIconSource.CAT3D.name,
    @ColumnInfo(name = "brand_id", defaultValue = "''") val brandId: String = "",
    @ColumnInfo(name = "custom_image_id", defaultValue = "''") val customImageId: String = ""
)

@Serializable
@Entity(
    tableName = "subscription_renewals",
    foreignKeys = [
        ForeignKey(entity = SubscriptionEntity::class, parentColumns = ["id"], childColumns = ["subscription_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = TransactionEntity::class, parentColumns = ["id"], childColumns = ["transaction_id"], onDelete = ForeignKey.SET_NULL)
    ],
    indices = [Index(value = ["subscription_id", "due_day"], unique = true), Index(value = ["transaction_id"], unique = true)]
)
data class SubscriptionRenewalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "subscription_id") val subscriptionId: Long,
    @ColumnInfo(name = "due_day") val dueDay: Long,
    @ColumnInfo(name = "next_due_day") val nextDueDay: Long,
    @ColumnInfo(name = "expected_minor") val expectedMinor: Long,
    @ColumnInfo(name = "paid_minor") val paidMinor: Long?,
    @ColumnInfo(name = "paid_day") val paidDay: Long?,
    @ColumnInfo(name = "transaction_id") val transactionId: Long?,
    val skipped: Boolean = false
)
