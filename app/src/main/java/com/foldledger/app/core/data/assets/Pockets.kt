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
    ScheduleFrequency.DAILY -> date.plusDays(count * everyDays)
    ScheduleFrequency.WEEKLY -> date.plusWeeks(count)
    ScheduleFrequency.MONTHLY -> YearMonth.from(date).plusMonths(count).onDay(LocalDate.ofEpochDay(anchor).dayOfMonth)
    else -> error("不支持此划转周期")
}

internal fun PocketRule.valid(source: AssetAccountEntity?): Boolean =
    correctedDays.all { it in -25567L..84370L } && everyDays in 1..365 && depositNote.length <= 100 && (!standalone || autoDepositSourceAccountId == null) &&
    payoutMonth in 1..12 && payoutDayOfMonth in 1..31 &&
        autoDepositFrequency in listOf(ScheduleFrequency.DAILY, ScheduleFrequency.WEEKLY, ScheduleFrequency.MONTHLY) &&
        autoDepositAmountMinor in 0..99999999999L &&
        listOfNotNull(targetAmountMinor, payoutAmountMinor).all { it in 1..99999999999L } &&
        (!autoDepositEnabled || autoDepositAmountMinor > 0) &&
        (autoDepositAmountMinor == 0L || standalone || source?.let { it.accountGroup == AccountGroup.FUND &&
            it.includeInNetWorth && !it.isArchived } == true) &&
        (!autoPayoutEnabled || payoutCycle != PayoutCycle.FLEXIBLE && payoutCategoryId != null &&
            (payoutAmountMinor ?: targetAmountMinor) != null) &&
        listOfNotNull(anchor, nextDeposit, nextPayout, openingDepositDay).all { it in -25567L..84370L }

internal fun PocketRule.start(old: PocketRule?, today: LocalDate): PocketRule {
    val restart = old == null || old.autoDepositEnabled != autoDepositEnabled ||
        old.autoDepositFrequency != autoDepositFrequency || old.everyDays != everyDays
    val resetDue = old == null || old.payoutCycle != payoutCycle || old.payoutMonth != payoutMonth ||
        old.payoutDayOfMonth != payoutDayOfMonth
    return copy(
        anchor = if (restart) today.toEpochDay() else old.anchor,
        nextDeposit = when {
            !autoDepositEnabled -> null
            !restart -> old.nextDeposit
            openingDepositDay == today.toEpochDay() -> copy(anchor = today.toEpochDay()).depositAfter(today).toEpochDay()
            else -> today.toEpochDay()
        },
        nextPayout = if (resetDue) dueOnOrAfter(today)?.toEpochDay() else old.nextPayout,
        reminderKey = if (resetDue) null else old.reminderKey
    )
}

internal data class PocketNotice(val id: Long, val name: String, val days: Long)
internal class Pockets(private val db: FoldLedgerDatabase, private val clock: () -> Long = System::currentTimeMillis) {
    private val dao = db.assetAccountDao()
    private val assets = AssetAccountRepository(db, clock)

    suspend fun move(id: Long, amount: Long, note: String, at: Long = clock(),
                     day: LocalDate = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate(),
                     automatic: Boolean = false): Boolean = db.withTransaction {
        val jar = requireNotNull(dao.getById(id)?.takeUnless { it.isArchived }) { "存钱罐已变更" }
        val rule = requireNotNull(jar.pocket)
        require(amount != 0L && amount in -99999999999L..99999999999L && (!automatic || amount > 0L)) { "请输入有效金额" }
        if (automatic && (day.toEpochDay() in rule.correctedDays || day.toEpochDay() <= (rule.openingDepositDay ?: Long.MIN_VALUE) || dao.posted(id, day.toString(), amount))) return@withTransaction false
        val memo = note.trim().take(200)
        if (rule.standalone) {
            if (amount < 0) require(assets.snapshot().accounts.single { it.account.id == id }.currentBalanceMinor >= -amount) {
                "存钱罐余额不足"
            }
            dao.saveEntry(SavingEntry(jarId = id, amount = amount, atMs = at, note = memo,
                day = day.toString(), automatic = true.takeIf { automatic }))
        } else {
            require(amount > 0)
            val source = requireNotNull(rule.autoDepositSourceAccountId) { "请选择资金账户" }
            assets.recordTransfer(source, id, amount, occurredAtEpochMs = at, note = memo, today = day, recurring = automatic)
        }
        true
    }

    internal suspend fun suppress(jar: AssetAccountEntity, day: String) {
        val rule = requireNotNull(jar.pocket)
        dao.updateAccount(jar.copy(pocket = rule.copy(correctedDays = rule.correctedDays + LocalDate.parse(day).toEpochDay())))
    }

    // A null replacement deletes this one entry, leaving the schedule cursor untouched.
    suspend fun revise(expected: SavingEntry, amount: Long?, note: String = expected.note) = db.withTransaction {
        require(dao.saving(expected.id) == expected) { "记录已变化，请重新打开" }
        val jar = requireNotNull(dao.getById(expected.jarId)) { "存钱罐已删除" }
        val balance = assets.snapshot().accounts.single { it.account.id == expected.jarId }.currentBalanceMinor
        if (amount != null) require(amount in 1..99999999999L) { "请输入有效金额" }
        val signed = if (expected.amount > 0) amount else amount?.let { -it }
        val after = Math.addExact(Math.subtractExact(balance, expected.amount), signed ?: 0L)
        require(after >= 0L) { "修改后余额不足，请先核对已取出或支付的金额" }
        if (expected.automatic == true) suppress(jar, expected.day)
        if (signed == null) check(dao.deleteSaving(expected.id) == 1)
        else check(dao.updateSaving(expected.copy(amount = signed, note = note.trim().take(200))) == 1)
    }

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
        require(row != null && row.account.accountGroup == AccountGroup.SAVINGS_POCKET) { "存钱罐已变更" }
        val a = row.account
        val r = requireNotNull(a.pocket)
        require(r.nextPayout == expected) { "本期已核销或规则已变更" }
        if (request != null && expected != null) {
            val zone = ZoneId.systemDefault()
            val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
            require(!dao.paidToday(id, day.atStartOfDay(zone).toInstant().toEpochMilli(),
                day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())) { "今天已核销，请在存钱罐详情核对记录" }
        }
        val key = expected?.let { "pocket:$id:$it" } ?: request
        require(key == null || !dao.payoutExists(key)) { "本期已记账" }
        require(amount in 1..row.currentBalanceMinor) { "存钱罐余额不足，请先转入差额" }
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
                val canDeposit = r.autoDepositEnabled && r.valid(source)
                var deposit = r.nextDeposit?.takeIf { canDeposit }?.let(LocalDate::ofEpochDay)
                var due = r.nextPayout?.let(LocalDate::ofEpochDay)
                val canPay = r.autoPayoutEnabled && categoryValid(r.payoutCategoryId, r.payoutSubCategoryId)
                // Replay chronologically. A shortfall remains due until the first adequately funded day.
                var date = listOfNotNull(deposit, due?.takeIf { canPay }).minOrNull() ?: today
                fun time(d: LocalDate) = minOf(clock(), d.atTime(9, 0).atZone(zone).toInstant().toEpochMilli())
                while (date <= today) {
                    if (deposit == date) {
                        move(id, r.autoDepositAmountMinor, r.depositNote.ifBlank { "定时存入" },
                            at = time(date), day = date, automatic = true)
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
