package com.foldledger.app.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.foldledger.app.core.database.entity.ConsumptionTimeProfile
import kotlinx.coroutines.flow.Flow

@Dao
interface ConsumptionTimeDao {
    @Query("SELECT * FROM consumption_time_profile WHERE id = 1")
    fun observe(): Flow<ConsumptionTimeProfile?>

    @Query("SELECT * FROM consumption_time_profile WHERE id = 1")
    suspend fun profile(): ConsumptionTimeProfile?

    @Upsert
    suspend fun save(profile: ConsumptionTimeProfile)

    @Query("DELETE FROM consumption_time_profile")
    suspend fun clear()
}
