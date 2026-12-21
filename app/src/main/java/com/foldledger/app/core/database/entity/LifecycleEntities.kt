package com.foldledger.app.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "lifecycle_items")
data class LifecycleItemEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val icon: String,
    @ColumnInfo(name = "acquired_day") val acquiredDay: Long,
    @ColumnInfo(name = "zero_cost") val zeroCost: Boolean,
    @ColumnInfo(name = "end_kind") val endKind: String? = null,
    @ColumnInfo(name = "end_day") val endDay: Long? = null,
    @ColumnInfo(name = "no_proceeds") val noProceeds: Boolean = false,
    @ColumnInfo(name = "milestone_flags") val milestoneFlags: Int = 0,
    @ColumnInfo(name = "import_cost_minor") val importCostMinor: Long? = null,
    @ColumnInfo(name = "import_sale_minor") val importSaleMinor: Long? = null
)

@Serializable
@Entity(
    tableName = "lifecycle_links",
    foreignKeys = [ForeignKey(entity = LifecycleItemEntity::class, parentColumns = ["id"],
        childColumns = ["item_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["item_id", "bill_id"], unique = true), Index(value = ["bill_id"])]
)
data class LifecycleLinkEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "item_id") val itemId: String,
    @ColumnInfo(name = "bill_id") val billId: Long,
    @ColumnInfo(name = "bill_created_at") val billCreatedAt: Long,
    val kind: String,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long
)

@Entity(tableName = "lifecycle_photos", foreignKeys = [ForeignKey(entity = LifecycleItemEntity::class,
    parentColumns = ["id"], childColumns = ["item_id"], onDelete = ForeignKey.CASCADE)])
data class LifecyclePhotoEntity(
    @PrimaryKey @ColumnInfo(name = "item_id") val itemId: String,
    val image: ByteArray
)
