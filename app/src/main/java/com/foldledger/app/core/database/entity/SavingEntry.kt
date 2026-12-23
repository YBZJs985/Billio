package com.foldledger.app.core.database.entity

import androidx.room.*
import kotlinx.serialization.Serializable

// Standalone movements do not create income, expenses or a fictitious source account.
@Serializable
@Entity(tableName = "saving_entries",
    foreignKeys = [ForeignKey(entity = AssetAccountEntity::class, parentColumns = ["id"],
        childColumns = ["jarId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index(value = ["jarId", "day", "amount", "automatic"], unique = true), Index("atMs")])
data class SavingEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val jarId: Long,
    val amount: Long,
    val atMs: Long,
    val note: String,
    val day: String,
    // Null keeps distinct manual entries even for identical amounts.
    val automatic: Boolean? = null
)
