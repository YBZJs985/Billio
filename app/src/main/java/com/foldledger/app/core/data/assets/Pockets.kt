package com.foldledger.app.core.data.assets

import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.*
import com.foldledger.app.core.model.*
import java.time.*
import java.time.temporal.ChronoUnit

private fun YearMonth.onDay(day: Int) = atDay(minOf(day, lengthOfMonth()))

fun PocketRule.dueOnOrAfter(day: LocalDate): LocalDate? = when (payoutCycle) {
    PayoutCycle.FLEXIBLE -> null
    PayoutCycle.MONTHLY -> nextDue(day, payoutDayOfMonth)
    PayoutCycle.YEARLY -> YearMonth.of(day.year, payoutMonth).let {
        it.onDay(payoutDayOfMonth).takeUnless { d -> d < day } ?: it.plusYears(1).onDay(payoutDayOfMonth)
    }
}

fun PocketRule.depositAfter(date: LocalDate, count: Long = 1): LocalDate = when (autoDepositFrequency) {
    ScheduleFrequency.DAILY -> date.plusDays(count)
    ScheduleFrequency.WEEKLY -> date.plusWeeks(count)
    ScheduleFrequency.MONTHLY -> YearMonth.from(date).plusMonths(count).onDay(LocalDate.ofEpochDay(anchor).dayOfMonth)
    else -> error("不支持此划转周期")
}

internal fun PocketRule.valid(source: AssetAccountEntity?): Boolean =
    payoutMonth in 1..12 && payoutDayOfMonth in 1..31 &&
        autoDepositFrequency in listOf(ScheduleFrequency.DAILY, ScheduleFrequency.WEEKLY, ScheduleFrequency.MONTHLY) &&
        autoDepositAmountMinor in 0..99999999999L &&
        listOfNotNull(targetAmountMinor, payoutAmountMinor).all { it in 1..99999999999L } &&
        (!autoDepositEnabled || autoDepositAmountMinor > 0) &&
        (autoDepositAmountMinor == 0L || source?.let { it.accountGroup == AccountGroup.FUND &&
            it.includeInNetWorth && !it.isArchived } == true) &&
        (!autoPayoutEnabled || payoutCycle != PayoutCycle.FLEXIBLE && payoutCategoryId != null &&
            (payoutAmountMinor ?: targetAmountMinor) != null) &&
        listOfNotNull(anchor, nextDeposit, nextPayout).all { it in -25567L..84370L }

internal fun PocketRule.start(old: PocketRule?, today: LocalDate): PocketRule {
    val restart = old == null || old.autoDepositEnabled != autoDepositEnabled ||
        old.autoDepositFrequency != autoDepositFrequency
    val resetDue = old == null || old.payoutCycle != payoutCycle || old.payoutMonth != payoutMonth ||
        old.payoutDayOfMonth != payoutDayOfMonth
    return copy(
        anchor = if (restart) today.toEpochDay() else old.anchor,
        nextDeposit = if (!autoDepositEnabled) null else if (restart) today.toEpochDay() else old.nextDeposit,
        nextPayout = if (resetDue) dueOnOrAfter(today)?.toEpochDay() else old.nextPayout,
        reminderKey = if (resetDue) null else old.reminderKey
    )
}

internal data class PocketNotice(val id: Long, val name: String, val days: Long)
internal class Pockets(private val db: FoldLedgerDatabase, private val clock: () -> Long = System::currentTimeMillis) {
    private val dao = db.assetAccountDao()
    private val assets = AssetAccountRepository(db, clock)

    private suspend fun categoryValid(primary: Long?, sub: Long?): Boolean {
        val parent = primary?.let { db.categoryDao().getById(it) } ?: return false
        if (parent.isArchived || parent.parentId != null || parent.type != TransactionType.EXPENSE) return false
        return sub == null || db.categoryDao().getById(sub)?.let {
            !it.isArchived && it.parentId == primary && it.type == TransactionType.EXPENSE
        } == true
    }

    suspend fun pay(id: Long, expected: Long?, amount: Long, primary: Long, sub: Long?, budget: Boolean,
                    at: Long = clock(), automatic: Boolean = false, request: String? = null): Long = db.withTransaction {
        val row = assets.snapshot().accounts.singleOrNull { it.account.id == id }
        require(row != null && row.account.accountGroup == AccountGroup.SAVINGS_POCKET) { "荷包已变更" }
        val a = row.account
        val r = requireNotNull(a.pocket)
        require(r.nextPayout == expected) { "本期已核销或规则已变更" }
        if (request != null && expected != null) {
            val zone = ZoneId.systemDefault()
            val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
            require(!dao.paidToday(id, day.atStartOfDay(zone).toInstant().toEpochMilli(),
                day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())) { "今天已核销，请在荷包详情核对记录" }
        }
        val key = expected?.let { "pocket:$id:$it" } ?: request
        require(key == null || !dao.payoutExists(key)) { "本期已记账" }
        require(amount in 1..row.currentBalanceMinor) { "荷包余额不足，请先转入差额" }
        require(categoryValid(primary, sub)) { "请重新选择支出分类" }
        val now = clock()
        val tx = db.transactionDao().insert(TransactionEntity(
            type = TransactionType.EXPENSE, amountMinor = amount, occurredAtEpochMs = at,
            primaryCategoryId = primary, subCategoryId = sub, includeInBudget = budget,
            note = "专款支取 · ${a.name}", externalRef = key,
            source = if (automatic) TransactionSource.SCHEDULED else TransactionSource.MANUAL,
            createdAtEpochMs = now, updatedAtEpochMs = now
        ))
        dao.bindTransactionAsset(TransactionAssetEntity(tx, id))
        if (expected != null) {
            val next = r.dueOnOrAfter(LocalDate.ofEpochDay(expected).plusDays(1))
            dao.updateAccount(a.copy(pocket = r.copy(nextPayout = next?.toEpochDay(), reminderKey = null)))
        }
        tx
    }

    suspend fun run(today: LocalDate, notify: Boolean, zone: ZoneId = ZoneId.systemDefault()): List<PocketNotice> {
        val notices = mutableListOf<PocketNotice>()
        for (id in dao.getAllAccountsOnce().filter { it.pocket != null && !it.isArchived }.map { it.id }) {
            db.withTransaction {
                var a = dao.getById(id)?.takeUnless { it.isArchived } ?: return@withTransaction
                var r = a.pocket ?: return@withTransaction
                val source = r.autoDepositSourceAccountId?.let { dao.getById(it) }
                val canDeposit = r.autoDepositEnabled && source != null && r.valid(source)
                var deposit = r.nextDeposit?.takeIf { canDeposit }?.let(LocalDate::ofEpochDay)
                var due = r.nextPayout?.let(LocalDate::ofEpochDay)
                val canPay = r.autoPayoutEnabled && categoryValid(r.payoutCategoryId, r.payoutSubCategoryId)
                // Replay chronologically. A shortfall remains due until the first adequately funded day.
                var date = listOfNotNull(deposit, due?.takeIf { canPay }).minOrNull() ?: today
                fun time(d: LocalDate) = minOf(clock(), d.atTime(9, 0).atZone(zone).toInstant().toEpochMilli())
                while (date <= today) {
                    if (deposit == date) {
                        assets.recordTransfer(requireNotNull(source).id, id, r.autoDepositAmountMinor,
                            occurredAtEpochMs = time(date), note = "定时转入 · ${a.name}", today = date, recurring = true)
                        deposit = r.depositAfter(date)
                        r = r.copy(nextDeposit = deposit.toEpochDay())
                    }
                    if (canPay && due != null && due <= date) {
                        val amount = requireNotNull(r.payoutAmountMinor ?: r.targetAmountMinor)
                        val balance = assets.snapshot().accounts.single { it.account.id == id }.currentBalanceMinor
                        if (balance >= amount) {
                            pay(id, r.nextPayout, amount, requireNotNull(r.payoutCategoryId), r.payoutSubCategoryId,
                                r.payoutCountInBudget, time(date), true)
                            a = requireNotNull(dao.getById(id))
                            r = requireNotNull(a.pocket).copy(nextDeposit = r.nextDeposit)
                            due = r.nextPayout?.let(LocalDate::ofEpochDay)
                        }
                    }
                    val nextDue = due?.takeIf { canPay && it > date }
                    val next = listOfNotNull(deposit, nextDue).minOrNull()
                    date = when {
                        next != null && next <= today -> next
                        date < today && canPay && due != null && due <= today -> today
                        else -> break
                    }
                }
                if (notify && due != null) {
                    val days = ChronoUnit.DAYS.between(today, due)
                    val key = "$due:$days"
                    if (days in listOf(7L, 3L, 0L) && key != r.reminderKey) {
                        notices += PocketNotice(id, a.name, days)
                        r = r.copy(reminderKey = key)
                    }
                }
                if (a.pocket != r) dao.updateAccount(a.copy(pocket = r))
            }
        }
        return notices
    }
}
