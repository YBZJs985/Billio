package com.foldledger.app.core.data.assets

import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.*
import java.time.*
import java.time.temporal.ChronoUnit

data class InterestPeriod(val statement: LocalDate, val due: LocalDate, val days: Long)
private fun YearMonth.clamp(day: Int): LocalDate {
    require(day in 1..31)
    return atDay(minOf(day, lengthOfMonth()))
}

fun nextDue(today: LocalDate, day: Int): LocalDate {
    val month = YearMonth.from(today)
    return if (today.dayOfMonth <= day) month.clamp(day) else month.plusMonths(1).clamp(day)
}

fun interestPeriod(today: LocalDate, billingDay: Int, repaymentDay: Int): InterestPeriod {
    val statement = nextDue(today, billingDay)
    val month = YearMonth.from(statement)
    val due = (if (repaymentDay > billingDay) month else month.plusMonths(1)).clamp(repaymentDay)
    return InterestPeriod(statement, due, ChronoUnit.DAYS.between(today, due))
}

fun AssetPortfolioSnapshot.ranking(today: LocalDate) = accounts.mapNotNull { row ->
    val a = row.account
    if (!row.isCreditCard || a.isArchived || a.billingDay !in 1..31 || a.repaymentDay !in 1..31) null
    else a to interestPeriod(today, requireNotNull(a.billingDay), requireNotNull(a.repaymentDay))
}.sortedByDescending { it.second.days }

internal fun cycleOf(date: LocalDate) = YearMonth.from(date).toString()
internal fun AssetAccountEntity.processed(cycle: String) =
    lastSettledCycleKey == cycle || lastExecutedCycleKey == cycle

data class Upcoming(val row: AssetAccountOverview, val date: LocalDate, val source: AssetAccountEntity?) {
    val card get() = row.account
    val automatic get() = card.autoRepayEnabled && source != null && card.autoRepayMode != AutoRepayMode.REMINDER_ONLY
    val amount get() = if (automatic && card.autoRepayMode == AutoRepayMode.FIXED_AMOUNT)
        minOf(card.autoRepayFixedAmountMinor ?: 0L, row.creditDebtMinor) else row.creditDebtMinor
}

fun AssetPortfolioSnapshot.upcoming(today: LocalDate) = accounts.mapNotNull { row ->
    val card = row.account
    if (row.creditDebtMinor <= 0 || card.isArchived || card.repaymentDay !in 1..31) return@mapNotNull null
    val day = requireNotNull(card.repaymentDay)
    val due = nextDue(today, day)
    val date = if (card.processed(cycleOf(due))) nextDue(due.plusDays(1), day) else due
    Upcoming(row, date, accounts.firstOrNull {
        it.account.id == card.autoRepaySourceAccountId && it.account.accountGroup == AccountGroup.FUND
    }?.account)
}.sortedBy { it.date }

internal data class RepaymentNotice(val payment: Upcoming, val days: Long, val hidden: Boolean, val executed: Boolean)

internal class Repayments(private val db: FoldLedgerDatabase, clock: () -> Long = System::currentTimeMillis) {
    private val assets = AssetAccountRepository(db, clock)
    private val dao = db.assetAccountDao()

    suspend fun run(today: LocalDate, notify: Boolean): List<RepaymentNotice> = db.withTransaction {
        val snapshot = assets.snapshot()
        val notices = mutableListOf<RepaymentNotice>()
        for (p in snapshot.upcoming(today)) {
            val card = p.card
            val days = ChronoUnit.DAYS.between(today, p.date)
            if (!card.autoRepayEnabled || (days != 0L && days != card.remindDaysBefore.toLong())) continue
            val key = "${p.date}:$days"
            val execute = days == 0L && p.automatic && p.amount > 0
            if (notify && card.lastReminderKey != key) {
                notices += RepaymentNotice(p, days, snapshot.prefs.hidden, execute)
                dao.updateAccount(card.copy(lastReminderKey = key))
            }
            if (execute) assets.recordTransfer(requireNotNull(p.source).id, card.id, p.amount,
                note = "到期自动还款", origin = "due:${card.id}:${cycleOf(today)}", today = today)
        }
        notices
    }

    // A late notification cannot debit a changed amount, a new funding account or another cycle.
    suspend fun confirm(today: LocalDate, due: LocalDate, cardId: Long, source: Long, amount: Long): Boolean =
        db.withTransaction {
            val p = assets.snapshot().upcoming(today).firstOrNull { it.card.id == cardId } ?: return@withTransaction false
            if (p.date != due || !p.card.autoRepayEnabled || p.card.autoRepayMode != AutoRepayMode.REMINDER_ONLY ||
                p.source?.id != source || p.amount != amount) return@withTransaction false
            assets.recordTransfer(source, cardId, amount, note = "通知确认还款", today = today,
                origin = "notice:$cardId:${cycleOf(due)}")
            true
        }
}
