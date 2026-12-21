package com.foldledger.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.foldledger.app.core.database.entity.MoneyFlowAllocationEntity
import com.foldledger.app.core.database.entity.MoneyFlowContactEntity
import com.foldledger.app.core.database.entity.MoneyFlowItemEntity
import com.foldledger.app.core.database.entity.MoneyFlowProjectEntity
import com.foldledger.app.core.database.entity.MoneyFlowSettlementEntity
import com.foldledger.app.core.database.entity.MoneyFlowTitleHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MoneyFlowDao {

    // --- Contacts ---
    @Query("SELECT * FROM money_flow_contacts ORDER BY updated_at_epoch_ms DESC, id DESC")
    fun observeAllContacts(): Flow<List<MoneyFlowContactEntity>>

    @Query("SELECT * FROM money_flow_contacts ORDER BY id ASC")
    suspend fun getAllContactsOnce(): List<MoneyFlowContactEntity>

    @Query("SELECT * FROM money_flow_contacts WHERE id = :id LIMIT 1")
    suspend fun getContactById(id: Long): MoneyFlowContactEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertContact(entity: MoneyFlowContactEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContacts(entities: List<MoneyFlowContactEntity>)

    @Update
    suspend fun updateContact(entity: MoneyFlowContactEntity)

    @Query("DELETE FROM money_flow_contacts WHERE id = :id")
    suspend fun deleteContactById(id: Long)

    @Query("DELETE FROM money_flow_contacts")
    suspend fun deleteAllContacts()

    // --- Projects ---
    @Query("SELECT * FROM money_flow_projects ORDER BY updated_at_epoch_ms DESC, id DESC")
    fun observeAllProjects(): Flow<List<MoneyFlowProjectEntity>>

    @Query("SELECT * FROM money_flow_projects ORDER BY id ASC")
    suspend fun getAllProjectsOnce(): List<MoneyFlowProjectEntity>

    @Query("SELECT * FROM money_flow_projects WHERE id = :id LIMIT 1")
    suspend fun getProjectById(id: Long): MoneyFlowProjectEntity?

    @Query("SELECT * FROM money_flow_projects WHERE contact_id = :contactId ORDER BY updated_at_epoch_ms DESC, id DESC")
    suspend fun getProjectsByContact(contactId: Long): List<MoneyFlowProjectEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertProject(entity: MoneyFlowProjectEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProjects(entities: List<MoneyFlowProjectEntity>)

    @Update
    suspend fun updateProject(entity: MoneyFlowProjectEntity)

    @Query("DELETE FROM money_flow_projects WHERE id = :id")
    suspend fun deleteProjectById(id: Long)

    @Query("DELETE FROM money_flow_projects")
    suspend fun deleteAllProjects()

    // --- Items ---
    @Query("SELECT * FROM money_flow_items ORDER BY occurred_at_epoch_ms DESC, id DESC")
    fun observeAllItems(): Flow<List<MoneyFlowItemEntity>>

    @Query("SELECT * FROM money_flow_items ORDER BY id ASC")
    suspend fun getAllItemsOnce(): List<MoneyFlowItemEntity>

    @Query("SELECT * FROM money_flow_items WHERE id = :id LIMIT 1")
    suspend fun getItemById(id: Long): MoneyFlowItemEntity?

    @Query("SELECT * FROM money_flow_items WHERE notification_key = :notificationKey LIMIT 1")
    suspend fun getItemByNotificationKey(notificationKey: String): MoneyFlowItemEntity?

    @Query("SELECT * FROM money_flow_items WHERE request_key = :requestKey LIMIT 1")
    suspend fun getItemByRequestKey(requestKey: String): MoneyFlowItemEntity?

    @Query("SELECT * FROM money_flow_items WHERE contact_id = :contactId ORDER BY occurred_at_epoch_ms ASC, id ASC")
    suspend fun getItemsByContact(contactId: Long): List<MoneyFlowItemEntity>

    @Query("SELECT * FROM money_flow_items WHERE contact_id = :contactId AND kind = :kind ORDER BY occurred_at_epoch_ms ASC, id ASC")
    suspend fun getItemsByContactAndKind(contactId: Long, kind: String): List<MoneyFlowItemEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItem(entity: MoneyFlowItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(entities: List<MoneyFlowItemEntity>)

    @Update
    suspend fun updateItem(entity: MoneyFlowItemEntity)

    @Query("DELETE FROM money_flow_items WHERE id = :id")
    suspend fun deleteItemById(id: Long)

    @Query("DELETE FROM money_flow_items")
    suspend fun deleteAllItems()

    // --- Settlements ---
    @Query("SELECT * FROM money_flow_settlements ORDER BY occurred_at_epoch_ms DESC, id DESC")
    fun observeAllSettlements(): Flow<List<MoneyFlowSettlementEntity>>

    @Query("SELECT * FROM money_flow_settlements ORDER BY id ASC")
    suspend fun getAllSettlementsOnce(): List<MoneyFlowSettlementEntity>

    @Query("SELECT * FROM money_flow_settlements WHERE id = :id LIMIT 1")
    suspend fun getSettlementById(id: Long): MoneyFlowSettlementEntity?

    @Query("SELECT * FROM money_flow_settlements WHERE request_key = :requestKey LIMIT 1")
    suspend fun getSettlementByRequestKey(requestKey: String): MoneyFlowSettlementEntity?

    @Query("SELECT * FROM money_flow_settlements WHERE contact_id = :contactId ORDER BY occurred_at_epoch_ms DESC, id DESC")
    suspend fun getSettlementsByContact(contactId: Long): List<MoneyFlowSettlementEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSettlement(entity: MoneyFlowSettlementEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSettlements(entities: List<MoneyFlowSettlementEntity>)

    @Update
    suspend fun updateSettlement(entity: MoneyFlowSettlementEntity)

    @Query("DELETE FROM money_flow_settlements WHERE id = :id")
    suspend fun deleteSettlementById(id: Long)

    @Query("DELETE FROM money_flow_settlements")
    suspend fun deleteAllSettlements()

    // --- Allocations ---
    @Query("SELECT * FROM money_flow_allocations ORDER BY id ASC")
    fun observeAllAllocations(): Flow<List<MoneyFlowAllocationEntity>>

    @Query("SELECT * FROM money_flow_allocations ORDER BY id ASC")
    suspend fun getAllAllocationsOnce(): List<MoneyFlowAllocationEntity>

    @Query("SELECT * FROM money_flow_allocations WHERE settlement_id = :settlementId ORDER BY id ASC")
    suspend fun getAllocationsBySettlement(settlementId: Long): List<MoneyFlowAllocationEntity>

    @Query("SELECT * FROM money_flow_allocations WHERE item_id = :itemId ORDER BY id ASC")
    suspend fun getAllocationsByItem(itemId: Long): List<MoneyFlowAllocationEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAllocations(entities: List<MoneyFlowAllocationEntity>)

    @Query("DELETE FROM money_flow_allocations WHERE settlement_id = :settlementId")
    suspend fun deleteAllocationsBySettlement(settlementId: Long)

    @Query("DELETE FROM money_flow_allocations")
    suspend fun deleteAllAllocations()

    // --- Title History ---
    @Query("SELECT * FROM money_flow_title_history ORDER BY use_count DESC, last_used_at_epoch_ms DESC LIMIT 20")
    fun observeTitleHistory(): Flow<List<MoneyFlowTitleHistoryEntity>>

    @Query("SELECT * FROM money_flow_title_history ORDER BY title ASC")
    suspend fun getAllTitleHistoryOnce(): List<MoneyFlowTitleHistoryEntity>

    @Query("SELECT * FROM money_flow_title_history WHERE title = :title LIMIT 1")
    suspend fun getTitleHistory(title: String): MoneyFlowTitleHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTitleHistory(entity: MoneyFlowTitleHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTitleHistoryAll(entities: List<MoneyFlowTitleHistoryEntity>)

    @Query("DELETE FROM money_flow_title_history")
    suspend fun deleteAllTitleHistory()
}
