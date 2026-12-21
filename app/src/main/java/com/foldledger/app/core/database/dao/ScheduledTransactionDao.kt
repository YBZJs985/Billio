package com.foldledger.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.foldledger.app.core.database.entity.ScheduledRunEntity
import com.foldledger.app.core.database.entity.ScheduledTransactionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ScheduledTransactionDao {

    @Query("SELECT * FROM scheduled_transactions ORDER BY is_enabled DESC, next_run_day ASC, id ASC")
    fun observeRules(): Flow<List<ScheduledTransactionEntity>>

    @Query("SELECT * FROM scheduled_transactions ORDER BY is_enabled DESC, next_run_day ASC, id ASC")
    suspend fun getAllRulesOnce(): List<ScheduledTransactionEntity>

    @Query("SELECT * FROM scheduled_transactions WHERE id = :id LIMIT 1")
    suspend fun getRuleById(id: Long): ScheduledTransactionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRule(rule: ScheduledTransactionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRules(rules: List<ScheduledTransactionEntity>)

    @Update
    suspend fun updateRule(rule: ScheduledTransactionEntity)

    @Query("UPDATE scheduled_transactions SET is_enabled = :enabled, updated_at_epoch_ms = :now WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean, now: Long)

    @Query("DELETE FROM scheduled_transactions WHERE id = :id")
    suspend fun deleteRule(id: Long)

    @Query("SELECT * FROM scheduled_runs ORDER BY scheduled_day DESC, id DESC LIMIT :limit")
    fun observeRecentRuns(limit: Int = 80): Flow<List<ScheduledRunEntity>>

    @Query("SELECT * FROM scheduled_runs WHERE status = 'PENDING_CONFIRM' ORDER BY scheduled_day ASC, id ASC")
    fun observePendingConfirmRuns(): Flow<List<ScheduledRunEntity>>

    @Query("SELECT * FROM scheduled_runs WHERE rule_id = :ruleId ORDER BY scheduled_day DESC, id DESC LIMIT :limit")
    fun observeRunsForRule(ruleId: Long, limit: Int = 30): Flow<List<ScheduledRunEntity>>

    @Query("SELECT * FROM scheduled_runs ORDER BY id ASC")
    suspend fun getAllRunsOnce(): List<ScheduledRunEntity>

    @Query("SELECT * FROM scheduled_runs WHERE rule_id = :ruleId AND scheduled_day = :scheduledDay LIMIT 1")
    suspend fun getRunForDay(ruleId: Long, scheduledDay: Long): ScheduledRunEntity?

    @Query("SELECT * FROM scheduled_runs WHERE id = :runId LIMIT 1")
    suspend fun getRunById(runId: Long): ScheduledRunEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRunIgnore(run: ScheduledRunEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRuns(runs: List<ScheduledRunEntity>)

    @Update
    suspend fun updateRun(run: ScheduledRunEntity)

    @Query("DELETE FROM scheduled_runs")
    suspend fun deleteAllRuns()

    @Query("DELETE FROM scheduled_transactions")
    suspend fun deleteAllRules()
}
