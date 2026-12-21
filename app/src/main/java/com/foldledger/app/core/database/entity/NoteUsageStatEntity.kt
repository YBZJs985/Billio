package com.foldledger.app.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 分类维度智能备注推荐统计表。
 * 完全本地统计，按 (category_id, normalized_note) 唯一归并，兼顾频次与最近使用时间。
 */
@Entity(
    tableName = "note_usage_stats",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["category_id", "normalized_note"], unique = true),
        Index(value = ["category_id", "use_count", "last_used_at_epoch_ms"])
    ]
)
data class NoteUsageStatEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "category_id")
    val categoryId: Long,
    @ColumnInfo(name = "normalized_note")
    val normalizedNote: String,
    @ColumnInfo(name = "display_note")
    val displayNote: String,
    @ColumnInfo(name = "use_count")
    val useCount: Int = 1,
    @ColumnInfo(name = "last_used_at_epoch_ms")
    val lastUsedAtEpochMs: Long
)
