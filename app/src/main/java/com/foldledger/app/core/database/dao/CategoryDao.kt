package com.foldledger.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(category: CategoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(categories: List<CategoryEntity>): List<Long>

    @Update
    suspend fun update(category: CategoryEntity)

    @Query("SELECT * FROM categories WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): CategoryEntity?

    @Query(
        """
        SELECT * FROM categories
        WHERE is_archived = 0
        ORDER BY type ASC, sort_order ASC, id ASC
        """
    )
    fun observeAllActive(): Flow<List<CategoryEntity>>

    @Query(
        """
        SELECT * FROM categories
        WHERE type = :type AND parent_id IS NULL AND is_archived = 0
        ORDER BY sort_order ASC, id ASC
        """
    )
    fun observePrimaryCategories(type: TransactionType): Flow<List<CategoryEntity>>

    @Query(
        """
        SELECT * FROM categories
        WHERE parent_id = :parentId AND is_archived = 0
        ORDER BY sort_order ASC, id ASC
        """
    )
    fun observeSubCategories(parentId: Long): Flow<List<CategoryEntity>>

    @Query(
        """
        SELECT * FROM categories
        WHERE type = :type
          AND is_archived = 0
          AND ((:parentId IS NULL AND parent_id IS NULL) OR parent_id = :parentId)
          AND LOWER(TRIM(name)) = LOWER(TRIM(:name))
          AND id != :excludeId
        LIMIT 1
        """
    )
    suspend fun findDuplicateActiveByName(
        type: TransactionType,
        parentId: Long?,
        name: String,
        excludeId: Long = -1L
    ): CategoryEntity?

    @Query("SELECT MAX(sort_order) FROM categories WHERE type = :type AND parent_id IS NULL AND is_archived = 0")
    suspend fun getMaxPrimarySortOrder(type: TransactionType): Int?

    @Query("SELECT MAX(sort_order) FROM categories WHERE type = :type AND parent_id = :parentId AND is_archived = 0")
    suspend fun getMaxSubSortOrder(type: TransactionType, parentId: Long): Int?

    @Query(
        """
        UPDATE categories
        SET parent_id = :targetParentId,
            updated_at_epoch_ms = :updatedAtEpochMs
        WHERE parent_id = :sourceParentId
        """
    )
    suspend fun reassignParentForSubCategories(
        sourceParentId: Long,
        targetParentId: Long,
        updatedAtEpochMs: Long
    ): Int

    @Query("SELECT COUNT(*) FROM categories WHERE parent_id = :parentId AND is_archived = 0")
    suspend fun countSubCategories(parentId: Long): Int

    @Query("SELECT COUNT(*) FROM categories WHERE parent_id = :parentId")
    suspend fun countAllSubCategories(parentId: Long): Int

    @Query(
        """
        SELECT * FROM categories
        WHERE parent_id = :parentId AND is_archived = 0
        ORDER BY sort_order ASC, id ASC
        """
    )
    suspend fun getSubCategories(parentId: Long): List<CategoryEntity>

    @Query(
        """
        UPDATE categories
        SET sort_order = :sortOrder,
            updated_at_epoch_ms = :updatedAtEpochMs
        WHERE id = :id
        """
    )
    suspend fun updateSortOrder(
        id: Long,
        sortOrder: Int,
        updatedAtEpochMs: Long
    ): Int

    @Query("SELECT COUNT(*) FROM categories WHERE is_archived = 0")
    suspend fun countActive(): Int

    @Query("SELECT * FROM categories ORDER BY id ASC")
    suspend fun getAllOnce(): List<CategoryEntity>

    @Query("SELECT * FROM categories ORDER BY type ASC, is_archived ASC, sort_order ASC, id ASC")
    fun observeAllCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE is_archived = 0 ORDER BY type ASC, sort_order ASC, id ASC")
    suspend fun getAllActiveOnce(): List<CategoryEntity>

    @Query(
        """
        UPDATE categories
        SET is_archived = :isArchived,
            updated_at_epoch_ms = :updatedAtEpochMs
        WHERE id = :id
        """
    )
    suspend fun setArchived(
        id: Long,
        isArchived: Boolean,
        updatedAtEpochMs: Long
    ): Int

    @Query(
        """
        UPDATE categories
        SET parent_id = :targetParentId,
            sort_order = :sortOrder,
            updated_at_epoch_ms = :updatedAtEpochMs
        WHERE id = :subCategoryId
        """
    )
    suspend fun updateParentCategory(
        subCategoryId: Long,
        targetParentId: Long,
        sortOrder: Int,
        updatedAtEpochMs: Long
    ): Int

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM categories WHERE parent_id IS NOT NULL")
    suspend fun deleteAllSubCategories()

    @Query("DELETE FROM categories WHERE parent_id IS NULL")
    suspend fun deleteAllPrimaryCategories()
}
