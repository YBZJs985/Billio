package com.foldledger.app.core.database.entity

import androidx.room.TypeConverter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable enum class PayoutCycle(val label: String) { MONTHLY("按月攒"), YEARLY("按年攒"), FLEXIBLE("灵活攒钱") }

// Amounts use the ledger's integer minor units. The cursors advance in the same transaction as postings.
@Serializable
data class PocketRule(
    val targetAmountMinor: Long? = null,
    val payoutCycle: PayoutCycle = PayoutCycle.FLEXIBLE,
    val autoDepositEnabled: Boolean = false,
    val autoDepositSourceAccountId: Long? = null,
    val autoDepositFrequency: ScheduleFrequency = ScheduleFrequency.DAILY,
    val autoDepositAmountMinor: Long = 0,
    val autoPayoutEnabled: Boolean = false,
    val payoutDayOfMonth: Int = 1,
    val payoutMonth: Int = 1,
    val payoutAmountMinor: Long? = null,
    val payoutCategoryId: Long? = null,
    val payoutSubCategoryId: Long? = null,
    val payoutCountInBudget: Boolean = payoutCycle != PayoutCycle.YEARLY,
    val anchor: Long = 0,
    val nextDeposit: Long? = null,
    val nextPayout: Long? = null,
    val reminderKey: String? = null,
    val standalone: Boolean = false,
    val everyDays: Int = 1,
    val matchReceipts: Boolean = true,
    val depositNote: String = "",
    val openingDepositDay: Long? = null,
    // Keep a corrected or deleted automatic deposit from returning on a delayed notification.
    val correctedDays: Set<Long> = emptySet()
)

class PocketCodec {
    @TypeConverter fun encode(value: PocketRule?): String? = value?.let { Json.encodeToString(PocketRule.serializer(), it) }
    @TypeConverter fun decode(value: String?): PocketRule? = value?.let { Json.decodeFromString(PocketRule.serializer(), it) }
}
