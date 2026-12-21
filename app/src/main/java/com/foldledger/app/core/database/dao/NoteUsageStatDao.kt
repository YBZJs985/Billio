package com.foldledger.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.foldledger.app.core.database.entity.NoteUsageStatEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteUsageStatDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(stat: NoteUsageStatEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(stats: List<NoteUsageStatEntity>): List<Long>

    @Update
    suspend fun updateAll(stats: List<NoteUsageStatEntity>)

    @Query("DELETE FROM note_usage_stats")
    suspend fun deleteAll()

    @Query(
        """
        SELECT * FROM note_usage_stats
        WHERE category_id = :categoryId AND normalized_note = :normalizedNote
        LIMIT 1
        """
    )
    suspend fun findByCategoryAndNormalizedNote(
        categoryId: Long,
        normalizedNote: String
    ): NoteUsageStatEntity?

    @Query(
        """
        UPDATE note_usage_stats
        SET use_count = use_count + 1,
            display_note = :displayNote,
            last_used_at_epoch_ms = :usedAtEpochMs
        WHERE id = :id
        """
    )
    suspend fun incrementUsage(id: Long, displayNote: String, usedAtEpochMs: Long)

    @Query(
        """
        UPDATE note_usage_stats
        SET use_count = use_count + :delta,
            display_note = :displayNote,
            last_used_at_epoch_ms = :usedAtEpochMs
        WHERE id = :id
        """
    )
    suspend fun addUsageCount(id: Long, delta: Int, displayNote: String, usedAtEpochMs: Long)

    @Query("SELECT * FROM note_usage_stats ORDER BY id ASC")
    suspend fun getAllOnce(): List<NoteUsageStatEntity>

    @Query(
        """
        SELECT * FROM note_usage_stats
        WHERE category_id = :categoryId
        ORDER BY use_count DESC, last_used_at_epoch_ms DESC
        LIMIT :limit
        """
    )
    fun observeSuggestions(categoryId: Long, limit: Int = 8): Flow<List<NoteUsageStatEntity>>

    @Query(
        """
        SELECT * FROM note_usage_stats
        WHERE category_id IN (:categoryIds)
        ORDER BY use_count DESC, last_used_at_epoch_ms DESC
        LIMIT :limit
        """
    )
    fun observeSuggestionsByCategories(
        categoryIds: List<Long>,
        limit: Int = 24
    ): Flow<List<NoteUsageStatEntity>>

    @Query(
        """
        SELECT * FROM note_usage_stats
        ORDER BY use_count DESC, last_used_at_epoch_ms DESC
        LIMIT :limit
        """
    )
    fun observeTopGlobalStats(limit: Int = 300): Flow<List<NoteUsageStatEntity>>
}
