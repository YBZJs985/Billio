package com.foldledger.app.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "consumption_time_profile")
data class ConsumptionTimeProfile(
    @PrimaryKey val id: Int = 1,
    @ColumnInfo(name = "monthly_income_minor") val monthlyIncomeMinor: Long,
    @ColumnInfo(name = "work_days") val workDays: Int,
    @ColumnInfo(name = "daily_minutes") val dailyMinutes: Int
) {
    fun isValid() = id == 1 && monthlyIncomeMinor > 0 && workDays in 1..31 && dailyMinutes in 1..1440
}
