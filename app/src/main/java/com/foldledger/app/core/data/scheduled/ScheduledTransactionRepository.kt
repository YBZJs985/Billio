package com.foldledger.app.core.data.scheduled

import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.ScheduleFrequency
import com.foldledger.app.core.database.entity.ScheduledRunEntity
import com.foldledger.app.core.database.entity.ScheduledRunStatus
import com.foldledger.app.core.database.entity.ScheduledTransactionEntity
import com.foldledger.app.core.database.entity.TransactionAssetEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.database.entity.TransactionLedgerEntity
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

data class ScheduledCatchUpResult(
    val autoPostedCount: Int = 0,
    val pendingConfirmCount: Int = 0,
    val postedTitles: List<String> = emptyList(),
    val pendingTitles: List<String> = emptyList()
)

object ScheduledScheduleMath {

    private const val MAX_CATCHUP_STEPS = 36

    fun computeFirstRunDate(
        frequency: ScheduleFrequency,
        intervalValue: Int,
        dayOfMonth: Int?,
        dayOfWeek: Int?,
        monthOfYear: Int?,
        executionMinute: Int,
        now: Instant,
        zone: ZoneId
    ): LocalDate {
        val zonedNow = now.atZone(zone)
        val today = zonedNow.toLocalDate()
        val nowMinute = zonedNow.hour * 60 + zonedNow.minute
        val safeMinute = executionMinute.coerceIn(0, 1439)

        val candidate = when (frequency) {
            ScheduleFrequency.DAILY, ScheduleFrequency.CUSTOM_DAYS -> today
            ScheduleFrequency.WEEKLY -> {
                val targetDow = DayOfWeek.of((dayOfWeek ?: today.dayOfWeek.value).coerceIn(1, 7))
                val diff = (targetDow.value - today.dayOfWeek.value + 7) % 7
                today.plusDays(diff.toLong())
            }
            ScheduleFrequency.MONTHLY -> {
                val targetDay = (dayOfMonth ?: today.dayOfMonth).coerceIn(1, 31)
                val ym = YearMonth.from(today)
                val thisMonthDate = ym.atDay(minOf(targetDay, ym.lengthOfMonth()))
                if (thisMonthDate < today) {
                    val nextYm = ym.plusMonths(intervalValue.coerceAtLeast(1).toLong())
                    nextYm.atDay(minOf(targetDay, nextYm.lengthOfMonth()))
                } else thisMonthDate
            }
            ScheduleFrequency.YEARLY -> {
                val targetMonth = (monthOfYear ?: today.monthValue).coerceIn(1, 12)
                val targetDay = (dayOfMonth ?: today.dayOfMonth).coerceIn(1, 31)
                val thisYearYm = YearMonth.of(today.year, targetMonth)
                val thisYearDate = thisYearYm.atDay(minOf(targetDay, thisYearYm.lengthOfMonth()))
                if (thisYearDate < today) {
                    val nextYm = YearMonth.of(today.year + intervalValue.coerceAtLeast(1), targetMonth)
                    nextYm.atDay(minOf(targetDay, nextYm.lengthOfMonth()))
                } else thisYearDate
            }
        }
        return if (candidate == today && nowMinute > safeMinute) {
            advanceDate(candidate, frequency, intervalValue, dayOfMonth, dayOfWeek, monthOfYear)
        } else {
            candidate
        }
    }

    fun advanceDate(
        current: LocalDate,
        frequency: ScheduleFrequency,
        intervalValue: Int,
        dayOfMonth: Int?,
        dayOfWeek: Int?,
        monthOfYear: Int?
    ): LocalDate {
        val step = intervalValue.coerceAtLeast(1).toLong()
        return when (frequency) {
            ScheduleFrequency.DAILY, ScheduleFrequency.CUSTOM_DAYS -> current.plusDays(step)
            ScheduleFrequency.WEEKLY -> {
                val targetDow = DayOfWeek.of((dayOfWeek ?: current.dayOfWeek.value).coerceIn(1, 7))
                val base = current.plusWeeks(step)
                val diff = targetDow.value - base.dayOfWeek.value
                base.plusDays(diff.toLong())
            }
            ScheduleFrequency.MONTHLY -> {
                val anchor = (dayOfMonth ?: current.dayOfMonth).coerceIn(1, 31)
                val nextYm = YearMonth.from(current).plusMonths(step)
                nextYm.atDay(minOf(anchor, nextYm.lengthOfMonth()))
            }
            ScheduleFrequency.YEARLY -> {
                val targetMonth = (monthOfYear ?: current.monthValue).coerceIn(1, 12)
                val anchor = (dayOfMonth ?: current.dayOfMonth).coerceIn(1, 31)
                val nextYm = YearMonth.of(current.year + step.toInt(), targetMonth)
                nextYm.atDay(minOf(anchor, nextYm.lengthOfMonth()))
            }
        }
    }

    fun formatMinute(minute: Int): String {
        val clamped = minute.coerceIn(0, 1439)
        return String.format(Locale.ROOT, "%02d:%02d", clamped / 60, clamped % 60)
    }

    fun weekdayCn(dow: Int): String = when (dow.coerceIn(1, 7)) {
        1 -> "周一"
        2 -> "周二"
        3 -> "周三"
        4 -> "周四"
        5 -> "周五"
        6 -> "周六"
        else -> "周日"
    }

    fun frequencySummary(rule: ScheduledTransactionEntity): String {
        val time = formatMinute(rule.executionMinute)
        return when (rule.frequencyType) {
            ScheduleFrequency.DAILY -> if (rule.intervalValue <= 1) "每天 $time" else "每 ${rule.intervalValue} 天 $time"
            ScheduleFrequency.WEEKLY -> {
                val dow = weekdayCn(rule.dayOfWeek ?: 1)
                if (rule.intervalValue <= 1) "每$dow $time" else "每 ${rule.intervalValue} 周$dow"
            }
            ScheduleFrequency.MONTHLY -> {
                val dom = (rule.dayOfMonth ?: 1).coerceIn(1, 31)
                if (rule.intervalValue <= 1) "每月 ${dom}日 $time" else "每 ${rule.intervalValue} 月 ${dom}日"
            }
            ScheduleFrequency.YEARLY -> {
                val m = (rule.monthOfYear ?: 1).coerceIn(1, 12)
                val d = (rule.dayOfMonth ?: 1).coerceIn(1, 31)
                "每年 ${m}月${d}日"
            }
            ScheduleFrequency.CUSTOM_DAYS -> "每 ${rule.intervalValue.coerceAtLeast(1)} 天 $time"
        }
    }

    fun relativeNextLabel(nextRunDay: Long, today: LocalDate): String {
        val due = LocalDate.ofEpochDay(nextRunDay)
        val diff = nextRunDay - today.toEpochDay()
        return when {
            diff < 0L -> "已到期"
            diff == 0L -> "今天"
            diff == 1L -> "明天"
            diff in 2L..6L -> "${diff}天后"
            due.year == today.year -> "${due.monthValue}月${due.dayOfMonth}日"
            else -> "${due.year}/${due.monthValue}/${due.dayOfMonth}"
        }
    }

    internal fun maxCatchUpSteps(): Int = MAX_CATCHUP_STEPS
}

class ScheduledTransactionRepository(
    private val database: FoldLedgerDatabase,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val dao = database.scheduledTransactionDao()
    private val transactionDao = database.transactionDao()
    private val categoryDao = database.categoryDao()
    private val ledgerBookDao = database.ledgerBookDao()
    private val assetAccountDao = database.assetAccountDao()

    fun observeRules(): Flow<List<ScheduledTransactionEntity>> = dao.observeRules().distinctUntilChanged()

    fun observePendingRuns(): Flow<List<ScheduledRunEntity>> = dao.observePendingConfirmRuns().distinctUntilChanged()

    fun observeRecentRuns(limit: Int = 60): Flow<List<ScheduledRunEntity>> =
        dao.observeRecentRuns(limit).distinctUntilChanged()

    suspend fun createRule(
        title: String,
        type: TransactionType,
        amountMinor: Long,
        primaryCategoryId: Long,
        subCategoryId: Long?,
        ledgerId: Long?,
        assetId: Long?,
        note: String,
        frequency: ScheduleFrequency,
        intervalValue: Int,
        dayOfMonth: Int?,
        dayOfWeek: Int?,
        monthOfYear: Int?,
        executionMinute: Int,
        autoPost: Boolean,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty() && cleanTitle.length <= 40) { "请填写定时名称（1–40 字）" }
        require(amountMinor > 0L) { "金额必须大于 0" }
        val nowMs = clock()
        val safeInterval = intervalValue.coerceIn(1, 365)
        val safeMinute = executionMinute.coerceIn(0, 1439)
        val nextDay = ScheduledScheduleMath.computeFirstRunDate(
            frequency = frequency,
            intervalValue = safeInterval,
            dayOfMonth = dayOfMonth,
            dayOfWeek = dayOfWeek,
            monthOfYear = monthOfYear,
            executionMinute = safeMinute,
            now = Instant.ofEpochMilli(nowMs),
            zone = zone
        ).toEpochDay()

        return database.withTransaction {
            val primary = requireNotNull(categoryDao.getById(primaryCategoryId)) { "分类不存在" }
            require(primary.type == type && primary.parentId == null) { "一级分类与收支类型不匹配" }
            dao.insertRule(
                ScheduledTransactionEntity(
                    title = cleanTitle,
                    type = type,
                    amountMinor = amountMinor,
                    primaryCategoryId = primaryCategoryId,
                    subCategoryId = subCategoryId,
                    ledgerId = ledgerId,
                    assetId = assetId,
                    note = note.trim().take(200),
                    frequency = frequency.name,
                    intervalValue = safeInterval,
                    dayOfMonth = dayOfMonth?.coerceIn(1, 31),
                    dayOfWeek = dayOfWeek?.coerceIn(1, 7),
                    monthOfYear = monthOfYear?.coerceIn(1, 12),
                    executionMinute = safeMinute,
                    nextRunDay = nextDay,
                    autoPost = autoPost,
                    isEnabled = true,
                    createdAtEpochMs = nowMs,
                    updatedAtEpochMs = nowMs
                )
            )
        }
    }

    suspend fun updateRule(
        ruleId: Long,
        title: String,
        type: TransactionType,
        amountMinor: Long,
        primaryCategoryId: Long,
        subCategoryId: Long?,
        ledgerId: Long?,
        assetId: Long?,
        note: String,
        frequency: ScheduleFrequency,
        intervalValue: Int,
        dayOfMonth: Int?,
        dayOfWeek: Int?,
        monthOfYear: Int?,
        executionMinute: Int,
        autoPost: Boolean,
        zone: ZoneId = ZoneId.systemDefault()
    ) {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty() && cleanTitle.length <= 40) { "请填写定时名称（1–40 字）" }
        require(amountMinor > 0L) { "金额必须大于 0" }
        val nowMs = clock()
        val safeInterval = intervalValue.coerceIn(1, 365)
        val safeMinute = executionMinute.coerceIn(0, 1439)
        val nextDay = ScheduledScheduleMath.computeFirstRunDate(
            frequency = frequency,
            intervalValue = safeInterval,
            dayOfMonth = dayOfMonth,
            dayOfWeek = dayOfWeek,
            monthOfYear = monthOfYear,
            executionMinute = safeMinute,
            now = Instant.ofEpochMilli(nowMs),
            zone = zone
        ).toEpochDay()

        database.withTransaction {
            val existing = requireNotNull(dao.getRuleById(ruleId)) { "定时规则不存在" }
            dao.updateRule(
                existing.copy(
                    title = cleanTitle,
                    type = type,
                    amountMinor = amountMinor,
                    primaryCategoryId = primaryCategoryId,
                    subCategoryId = subCategoryId,
                    ledgerId = ledgerId,
                    assetId = assetId,
                    note = note.trim().take(200),
                    frequency = frequency.name,
                    intervalValue = safeInterval,
                    dayOfMonth = dayOfMonth?.coerceIn(1, 31),
                    dayOfWeek = dayOfWeek?.coerceIn(1, 7),
                    monthOfYear = monthOfYear?.coerceIn(1, 12),
                    executionMinute = safeMinute,
                    nextRunDay = nextDay,
                    autoPost = autoPost,
                    updatedAtEpochMs = nowMs
                )
            )
        }
    }

    suspend fun setEnabled(ruleId: Long, enabled: Boolean) {
        dao.setEnabled(ruleId, enabled, clock())
    }

    suspend fun deleteRule(ruleId: Long) {
        dao.deleteRule(ruleId)
    }

    suspend fun executeDueRules(
        now: Instant = Instant.ofEpochMilli(clock()),
        zone: ZoneId = ZoneId.systemDefault()
    ): ScheduledCatchUpResult {
        val zonedNow = now.atZone(zone)
        val today = zonedNow.toLocalDate()
        val todayEpoch = today.toEpochDay()
        val nowMinute = zonedNow.hour * 60 + zonedNow.minute
        var postedCount = 0
        var pendingCount = 0
        val postedTitles = mutableListOf<String>()
        val pendingTitles = mutableListOf<String>()

        database.withTransaction {
            val rules = dao.getAllRulesOnce().filter { it.isEnabled }
            for (initialRule in rules) {
                var rule = initialRule
                var steps = 0
                while (steps < ScheduledScheduleMath.maxCatchUpSteps()) {
                    val isDue = rule.nextRunDay < todayEpoch ||
                        (rule.nextRunDay == todayEpoch && nowMinute >= rule.executionMinute)
                    if (!isDue) break
                    steps++

                    val dueDay = rule.nextRunDay
                    val existingRun = dao.getRunForDay(rule.id, dueDay)
                    var updatedLastTxId = rule.lastTransactionId
                    var updatedLastRunDay = rule.lastRunDay

                    if (existingRun == null) {
                        if (rule.autoPost) {
                            val txId = postTransactionForRule(rule, LocalDate.ofEpochDay(dueDay), zone)
                            if (txId != null) {
                                dao.insertRunIgnore(
                                    ScheduledRunEntity(
                                        ruleId = rule.id,
                                        scheduledDay = dueDay,
                                        transactionId = txId,
                                        executedAtEpochMs = now.toEpochMilli(),
                                        status = ScheduledRunStatus.POSTED.name
                                    )
                                )
                                updatedLastTxId = txId
                                updatedLastRunDay = dueDay
                                postedCount++
                                postedTitles.add(rule.title)
                            }
                        } else {
                            dao.insertRunIgnore(
                                ScheduledRunEntity(
                                    ruleId = rule.id,
                                    scheduledDay = dueDay,
                                    transactionId = null,
                                    executedAtEpochMs = now.toEpochMilli(),
                                    status = ScheduledRunStatus.PENDING_CONFIRM.name
                                )
                            )
                            pendingCount++
                            pendingTitles.add(rule.title)
                        }
                    }

                    val nextDate = ScheduledScheduleMath.advanceDate(
                        current = LocalDate.ofEpochDay(dueDay),
                        frequency = rule.frequencyType,
                        intervalValue = rule.intervalValue,
                        dayOfMonth = rule.dayOfMonth,
                        dayOfWeek = rule.dayOfWeek,
                        monthOfYear = rule.monthOfYear
                    )
                    rule = rule.copy(
                        nextRunDay = nextDate.toEpochDay(),
                        lastRunDay = updatedLastRunDay,
                        lastTransactionId = updatedLastTxId,
                        updatedAtEpochMs = now.toEpochMilli()
                    )
                }
                if (steps > 0) {
                    dao.updateRule(rule)
                }
            }
        }
        return ScheduledCatchUpResult(postedCount, pendingCount, postedTitles, pendingTitles)
    }

    suspend fun confirmPendingRun(runId: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val nowMs = clock()
        return database.withTransaction {
            val run = dao.getRunById(runId) ?: return@withTransaction null
            if (run.statusType != ScheduledRunStatus.PENDING_CONFIRM) return@withTransaction run.transactionId
            val rule = dao.getRuleById(run.ruleId) ?: return@withTransaction null
            val txId = postTransactionForRule(rule, LocalDate.ofEpochDay(run.scheduledDay), zone)
                ?: return@withTransaction null
            dao.updateRun(
                run.copy(
                    transactionId = txId,
                    executedAtEpochMs = nowMs,
                    status = ScheduledRunStatus.POSTED.name
                )
            )
            dao.updateRule(
                rule.copy(
                    lastRunDay = run.scheduledDay,
                    lastTransactionId = txId,
                    updatedAtEpochMs = nowMs
                )
            )
            txId
        }
    }

    suspend fun skipPendingRun(runId: Long) {
        val nowMs = clock()
        database.withTransaction {
            val run = dao.getRunById(runId) ?: return@withTransaction
            if (run.statusType != ScheduledRunStatus.PENDING_CONFIRM) return@withTransaction
            dao.updateRun(run.copy(executedAtEpochMs = nowMs, status = ScheduledRunStatus.SKIPPED.name))
        }
    }

    /**
     * 手动立即按规则补记一笔（不跳过后续定时计划）。
     */
    suspend fun runRuleNow(ruleId: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val nowMs = clock()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        return database.withTransaction {
            val rule = requireNotNull(dao.getRuleById(ruleId)) { "定时规则不存在" }
            val txId = requireNotNull(postTransactionForRule(rule, today, zone, exactNowMs = nowMs)) {
                "关联分类已失效，请重新编辑规则"
            }
            dao.updateRule(rule.copy(lastRunDay = today.toEpochDay(), lastTransactionId = txId, updatedAtEpochMs = nowMs))
            txId
        }
    }

    private suspend fun postTransactionForRule(
        rule: ScheduledTransactionEntity,
        day: LocalDate,
        zone: ZoneId,
        exactNowMs: Long? = null
    ): Long? {
        val primary = categoryDao.getById(rule.primaryCategoryId) ?: return null
        if (primary.type != rule.type) return null
        val validSubId = rule.subCategoryId?.takeIf { subId ->
            val sub = categoryDao.getById(subId)
            sub != null && sub.parentId == primary.id && sub.type == rule.type
        }
        val occurredMs = exactNowMs ?: day.atTime(
            LocalTime.of((rule.executionMinute / 60).coerceIn(0, 23), (rule.executionMinute % 60).coerceIn(0, 59))
        ).atZone(zone).toInstant().toEpochMilli()
        val nowMs = clock()
        val noteText = rule.note.ifBlank { rule.title }
        val txId = transactionDao.insert(
            TransactionEntity(
                type = rule.type,
                amountMinor = rule.amountMinor,
                occurredAtEpochMs = occurredMs,
                primaryCategoryId = primary.id,
                subCategoryId = validSubId,
                note = noteText,
                source = TransactionSource.SCHEDULED,
                createdAtEpochMs = nowMs,
                updatedAtEpochMs = nowMs
            )
        )
        rule.ledgerId?.let { bookId ->
            if (ledgerBookDao.getBookById(bookId) != null) {
                ledgerBookDao.bindTransactionLedger(TransactionLedgerEntity(txId, bookId))
            }
        }
        rule.assetId?.let { assetId ->
            if (assetAccountDao.getById(assetId) != null) {
                assetAccountDao.bindTransactionAsset(TransactionAssetEntity(txId, assetId))
            }
        }
        return txId
    }
}
