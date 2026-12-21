package com.foldledger.app.core.data.subscriptions

import androidx.room.withTransaction
import com.foldledger.app.core.data.LedgerRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.SubscriptionBrandUsageEntity
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.SubscriptionIconSource
import com.foldledger.app.core.database.entity.SubscriptionRenewalEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal data class RenewalRequest(
    val subscriptionId: Long,
    val expectedDue: LocalDate,
    val amountMinor: Long,
    val paidOn: LocalDate,
    val nextDue: LocalDate?,
    val primaryCategoryId: Long?,
    val subCategoryId: Long?,
    val note: String,
    val linkTransactionId: Long? = null,
    val updateExpectedPrice: Boolean = false
)

internal class SubscriptionRepository(
    private val database: FoldLedgerDatabase,
    private val ledger: LedgerRepository,
    private val customImageStore: SubscriptionCustomImageStore? = null
) {
    private val dao = database.subscriptionDao()
    private val categories = database.categoryDao()
    private val transactions = database.transactionDao()

    val subscriptions = dao.observeSubscriptions()
    val brandUsage = dao.observeBrandUsage()
    fun costs(today: LocalDate) = database.invalidationTracker.createFlow("subscriptions", "subscription_renewals", "transactions")
        .map {
            database.withTransaction { computeSubscriptionCosts(dao.subscriptions(), dao.payments(), today) }
        }.distinctUntilChanged()
    fun history(id: Long) = dao.observeRenewals(id)
    suspend fun idForNotificationKey(key: String) = dao.idForNotificationKey(key)

    fun linkableTransactions(query: String) = dao.observeLinkableTransactions(
        query.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
    )

    suspend fun fromTransaction(id: Long): TransactionEntity? = transactions.getById(id)?.takeIf {
        !it.isDeleted && it.type == TransactionType.EXPENSE && it.currencyCode == "CNY" && it.amountMinor > 0
    }

    suspend fun suggestedAmountMinorForBrand(brandId: String): Long? {
        if (brandId.isBlank()) return null
        return dao.latestPaidMinorForBrand(brandId) ?: dao.latestExpectedMinorForBrand(brandId)
    }

    suspend fun toggleBrandPin(brandId: String, nowEpochMs: Long = System.currentTimeMillis()) =
        database.withTransaction {
            if (brandId.isBlank()) return@withTransaction
            val current = dao.brandUsageById(brandId)
            val updated = if (current == null) {
                SubscriptionBrandUsageEntity(brandId = brandId, useCount = 0, lastUsedEpochMs = nowEpochMs, pinned = true)
            } else {
                current.copy(pinned = !current.pinned)
            }
            dao.upsertBrandUsage(updated)
        }

    suspend fun recordBrandUse(brandId: String, nowEpochMs: Long = System.currentTimeMillis()) {
        if (brandId.isBlank()) return
        val current = dao.brandUsageById(brandId)
        val updated = SubscriptionBrandUsageEntity(
            brandId = brandId,
            useCount = (current?.useCount ?: 0) + 1,
            lastUsedEpochMs = nowEpochMs,
            pinned = current?.pinned ?: false
        )
        dao.upsertBrandUsage(updated)
    }

    suspend fun pruneUnusedCustomImages(extraKeepIds: Set<String> = emptySet()): Int {
        val store = customImageStore ?: return 0
        val referenced = dao.referencedCustomImageIds().toHashSet()
        referenced.addAll(extraKeepIds)
        return store.pruneUnused(referenced)
    }

    suspend fun save(
        value: SubscriptionEntity,
        previousDueDay: Long? = null,
        firstPaymentId: Long? = null,
        zone: ZoneId = ZoneId.systemDefault(),
        nowEpochMs: Long = System.currentTimeMillis(),
        keepImageIds: Set<String> = emptySet()
    ): Long {
        val savedId = database.withTransaction {
            value.validateSchedule()
            checkCategories(value.primaryCategoryId, value.subCategoryId)
            if (value.id == 0L) {
                val initial = firstPaymentId?.let { id ->
                    val transaction = requireNotNull(fromTransaction(id)) { "原账单无法关联" }
                    require(dao.renewalForTransaction(id) == null) { "原账单已关联订阅" }
                    transaction
                }
                val id = dao.insert(value)
                if (initial != null) {
                    val paidDay = java.time.Instant.ofEpochMilli(initial.occurredAtEpochMs).atZone(zone).toLocalDate()
                    require(paidDay <= LocalDate.now(zone) && paidDay < value.dueDate && value.startDay < value.nextDueDay) {
                        "下一次到期日须晚于开始日和原账单的支付日"
                    }
                    dao.insertRenewal(SubscriptionRenewalEntity(subscriptionId = id,
                        dueDay = value.startDay, nextDueDay = value.nextDueDay, expectedMinor = value.expectedMinor,
                        paidMinor = initial.amountMinor, paidDay = paidDay.toEpochDay(), transactionId = initial.id))
                }
                if (SubscriptionIconSource.fromWire(value.iconSourceType) == SubscriptionIconSource.BRAND && value.brandId.isNotBlank()) {
                    recordBrandUse(value.brandId, nowEpochMs)
                }
                return@withTransaction id
            }
            val previous = requireNotNull(dao.get(value.id)) { "订阅已删除" }
            require(previous.nextDueDay == previousDueDay) { "到期日已更新，请重新打开订阅" }
            if (value.nextDueDay != previous.nextDueDay) {
                require(dao.renewalForDue(value.id, value.nextDueDay) == null) { "该日期的续费已处理" }
            }
            check(dao.update(value) == 1)
            value.id
        }
        pruneUnusedCustomImages(keepImageIds)
        return savedId
    }

    suspend fun delete(id: Long, keepImageIds: Set<String> = emptySet()) {
        database.withTransaction {
            dao.delete(id)
        }
        pruneUnusedCustomImages(keepImageIds)
    }

    suspend fun skip(id: Long, due: LocalDate): SubscriptionRenewalEntity = database.withTransaction {
        dao.renewalForDue(id, due.toEpochDay())?.let {
            require(it.skipped) { "该期已经续费，请重新打开订阅" }
            return@withTransaction it
        }
        val subscription = current(id, due)
        val next = subscription.cycleType.advance(due, subscription.anchorDay, subscription.customDays)
        val row = SubscriptionRenewalEntity(subscriptionId = id, dueDay = due.toEpochDay(), nextDueDay = next.toEpochDay(),
            expectedMinor = subscription.expectedMinor, paidMinor = null, paidDay = null, transactionId = null, skipped = true)
        val updated = subscription.copy(nextDueDay = row.nextDueDay, status = SubscriptionStatus.ACTIVE.name)
        updated.validateSchedule()
        val eventId = dao.insertRenewal(row)
        check(dao.update(updated) == 1)
        row.copy(id = eventId)
    }

    suspend fun renew(request: RenewalRequest, zone: ZoneId = ZoneId.systemDefault()): SubscriptionRenewalEntity =
        database.withTransaction {
            val dueDay = request.expectedDue.toEpochDay()
            dao.renewalForDue(request.subscriptionId, dueDay)?.let { existing ->
                val samePayment = if (request.linkTransactionId != null) {
                    existing.transactionId == request.linkTransactionId
                } else {
                    existing.paidMinor == request.amountMinor && existing.paidDay == request.paidOn.toEpochDay()
                }
                require(!existing.skipped && samePayment &&
                    (request.nextDue == null || existing.nextDueDay == request.nextDue.toEpochDay())) {
                    "该期续费已经处理，请重新打开订阅"
                }
                return@withTransaction existing
            }
            val subscription = current(request.subscriptionId, request.expectedDue)
            val linked = request.linkTransactionId?.let {
                val tx = requireNotNull(fromTransaction(it)) { "请选择一笔可关联的支出账单" }
                require(dao.renewalForTransaction(it) == null) { "这笔账单已关联一次续费" }
                tx
            }
            val paidOn = linked?.let { java.time.Instant.ofEpochMilli(it.occurredAtEpochMs).atZone(zone).toLocalDate() }
                ?: request.paidOn
            val amount = linked?.amountMinor ?: request.amountMinor
            require(amount > 0 && paidOn.year in 1900..2200 && paidOn <= LocalDate.now(zone)) { "请输入已实际支付的日期和金额" }
            val defaultNext = subscription.defaultNextDate(paidOn)
            val next = request.nextDue ?: defaultNext
            require(next.year in 1900..2200 && next > request.expectedDue && next > paidOn) { "新到期日须晚于原到期日和支付日" }
            val transactionId = linked?.id ?: run {
                checkCategories(request.primaryCategoryId, request.subCategoryId)
                ledger.recordTransaction(TransactionType.EXPENSE, amount, requireNotNull(request.primaryCategoryId),
                    request.subCategoryId, request.note,
                    paidOn.atTime(LocalTime.MIDNIGHT).atZone(zone).toInstant().toEpochMilli(), TransactionSource.MANUAL)
            }
            val renewal = SubscriptionRenewalEntity(subscriptionId = subscription.id, dueDay = dueDay,
                nextDueDay = next.toEpochDay(), expectedMinor = subscription.expectedMinor,
                paidMinor = amount, paidDay = paidOn.toEpochDay(), transactionId = transactionId)
            val eventId = dao.insertRenewal(renewal)
            check(dao.update(subscription.copy(nextDueDay = renewal.nextDueDay,
                anchorDay = if (next == defaultNext) subscription.anchorDay else next.dayOfMonth,
                expectedMinor = if (request.updateExpectedPrice) amount else subscription.expectedMinor,
                status = SubscriptionStatus.ACTIVE.name)) == 1)
            renewal.copy(id = eventId)
        }

    private suspend fun current(id: Long, due: LocalDate): SubscriptionEntity {
        val subscription = requireNotNull(dao.get(id)) { "订阅已删除" }
        require(subscription.dueDate == due) { "到期日已更新，请重新打开订阅" }
        require(subscription.statusType.scheduled) { "请先恢复此订阅" }
        return subscription
    }

    private suspend fun checkCategories(primaryId: Long?, subId: Long?) {
        require(primaryId != null) { "请选择一级支出分类" }
        val primary = categories.getById(primaryId)
        require(primary?.type == TransactionType.EXPENSE && primary.parentId == null && !primary.isArchived) {
            "请选择有效的一级支出分类"
        }
        if (subId != null) {
            val sub = categories.getById(subId)
            require(sub?.type == TransactionType.EXPENSE && sub.parentId == primaryId && !sub.isArchived) {
                "请重新选择二级支出分类"
            }
        }
    }
}
