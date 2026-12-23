package com.foldledger.app.core.data.cost

import androidx.room.withTransaction
import com.foldledger.app.core.data.UserPreferencesStore
import com.foldledger.app.core.data.RefundRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.CategoryCostProfileEntity
import com.foldledger.app.core.database.entity.CostNature
import com.foldledger.app.core.database.entity.CostNecessity
import com.foldledger.app.core.database.entity.TransactionCostTagEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId

interface LivingCostSource {
    fun observeReport(
        period: LivingCostPeriod,
        customStart: LocalDate?,
        customEnd: LocalDate?,
        anchorToday: LocalDate,
        zoneId: ZoneId
    ): Flow<LivingCostReport>

    val includeAllOneOff: Flow<Boolean>
    suspend fun setIncludeAllOneOff(include: Boolean)
    suspend fun setCategoryNecessity(categoryId: Long, necessity: CostNecessity)
    suspend fun cycleCategoryNecessity(categoryId: Long)
    suspend fun setCategoryRecurring(categoryId: Long, recurring: Boolean)
    suspend fun setTransactionNecessity(transactionId: Long, necessity: CostNecessity?)
    suspend fun cycleTransactionNecessity(transactionId: Long, fallbackCurrent: CostNecessity)
    suspend fun setTransactionNature(transactionId: Long, nature: CostNature?)
    suspend fun setTransactionIncludeInLivingCost(transactionId: Long, include: Boolean?)
}

class LivingCostRepository(
    private val database: FoldLedgerDatabase,
    private val preferencesStore: UserPreferencesStore
) : LivingCostSource {

    private val dao = database.costInsightDao()
    private val refunds = RefundRepository(database)

    override val includeAllOneOff: Flow<Boolean> = preferencesStore.livingCostIncludeOneOff

    override fun observeReport(
        period: LivingCostPeriod,
        customStart: LocalDate?,
        customEnd: LocalDate?,
        anchorToday: LocalDate,
        zoneId: ZoneId
    ): Flow<LivingCostReport> {
        val (startDate, endDate) = LivingCostEngine.resolveRange(period, customStart, customEnd, anchorToday)
        val periodDays = LivingCostEngine.daysBetweenInclusive(startDate, endDate).toLong()
        val prevStartDate = startDate.minusDays(periodDays)
        val queryStartMs = prevStartDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val queryEndMs = endDate.plusDays(1L).atStartOfDay(zoneId).toInstant().toEpochMilli()

        val baseDataFlow = combine(
            database.invalidationTracker.createFlow("transactions", "refund_links", "claims", "claim_prefs").map {
                database.withTransaction {
                    refunds.read().netExpenses(dao.runwayExpenses(queryStartMs, queryEndMs)).filter { it.amountMinor > 0L }
                }
            },
            dao.observeAllSubscriptions(),
            dao.observeLinkedSubscriptionTransactionIds(),
            dao.observeAllCategories()
        ) { txs, subs, linkedIds, cats ->
            BaseLedgerSlice(txs, subs, linkedIds.toSet(), cats)
        }

        val configFlow = combine(
            dao.observeCategoryCostProfiles(),
            dao.observeTransactionCostTags(),
            preferencesStore.livingCostIncludeOneOff
        ) { profiles, tags, includeOneOff ->
            ConfigSlice(
                profiles = profiles.associateBy { it.categoryId },
                tags = tags.associateBy { it.transactionId },
                includeAllOneOff = includeOneOff
            )
        }

        return combine(baseDataFlow, configFlow) { base, cfg ->
            LivingCostEngine.analyze(
                LivingCostInput(
                    transactions = base.transactions,
                    subscriptions = base.subscriptions,
                    linkedSubscriptionTxIds = base.linkedIds,
                    categories = base.categories,
                    categoryProfiles = cfg.profiles,
                    txTags = cfg.tags,
                    includeAllOneOff = cfg.includeAllOneOff,
                    period = period,
                    customStart = customStart,
                    customEnd = customEnd,
                    anchorToday = anchorToday,
                    zoneId = zoneId
                )
            )
        }
    }

    override suspend fun setIncludeAllOneOff(include: Boolean) {
        preferencesStore.setLivingCostIncludeOneOff(include)
        val now = System.currentTimeMillis()
        database.withTransaction {
            dao.clearAllIncludeOverrides(now)
        }
    }

    override suspend fun setCategoryNecessity(categoryId: Long, necessity: CostNecessity) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            val existing = dao.getCategoryCostProfile(categoryId)
            dao.upsertCategoryCostProfile(
                CategoryCostProfileEntity(
                    categoryId = categoryId,
                    necessity = necessity.name,
                    defaultRecurring = existing?.defaultRecurring ?: false,
                    updatedAtEpochMs = now
                )
            )
        }
    }

    override suspend fun cycleCategoryNecessity(categoryId: Long) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            val existing = dao.getCategoryCostProfile(categoryId)
            val current = CostNecessity.fromWire(existing?.necessity)
            val next = nextNecessity(current)
            dao.upsertCategoryCostProfile(
                CategoryCostProfileEntity(
                    categoryId = categoryId,
                    necessity = next.name,
                    defaultRecurring = existing?.defaultRecurring ?: false,
                    updatedAtEpochMs = now
                )
            )
        }
    }

    override suspend fun setCategoryRecurring(categoryId: Long, recurring: Boolean) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            val existing = dao.getCategoryCostProfile(categoryId)
            dao.upsertCategoryCostProfile(
                CategoryCostProfileEntity(
                    categoryId = categoryId,
                    necessity = existing?.necessity ?: CostNecessity.UNCLASSIFIED.name,
                    defaultRecurring = recurring,
                    updatedAtEpochMs = now
                )
            )
        }
    }

    override suspend fun setTransactionNecessity(transactionId: Long, necessity: CostNecessity?) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            val existing = dao.getTransactionCostTag(transactionId)
            val next = TransactionCostTagEntity(
                transactionId = transactionId,
                necessityOverride = necessity?.name,
                natureOverride = existing?.natureOverride,
                includeInLivingCost = existing?.includeInLivingCost,
                updatedAtEpochMs = now
            )
            saveOrPruneTag(next)
        }
    }

    override suspend fun cycleTransactionNecessity(transactionId: Long, fallbackCurrent: CostNecessity) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            val existing = dao.getTransactionCostTag(transactionId)
            val current = existing?.necessityOverride?.let(CostNecessity::fromWire) ?: fallbackCurrent
            val next = nextNecessity(current)
            saveOrPruneTag(
                TransactionCostTagEntity(
                    transactionId = transactionId,
                    necessityOverride = next.name,
                    natureOverride = existing?.natureOverride,
                    includeInLivingCost = existing?.includeInLivingCost,
                    updatedAtEpochMs = now
                )
            )
        }
    }

    private fun nextNecessity(current: CostNecessity): CostNecessity = when (current) {
        CostNecessity.UNCLASSIFIED -> CostNecessity.ESSENTIAL
        CostNecessity.ESSENTIAL -> CostNecessity.DISCRETIONARY
        CostNecessity.DISCRETIONARY -> CostNecessity.UNCLASSIFIED
    }

    override suspend fun setTransactionNature(transactionId: Long, nature: CostNature?) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            val existing = dao.getTransactionCostTag(transactionId)
            val next = TransactionCostTagEntity(
                transactionId = transactionId,
                necessityOverride = existing?.necessityOverride,
                natureOverride = nature?.name,
                includeInLivingCost = existing?.includeInLivingCost,
                updatedAtEpochMs = now
            )
            saveOrPruneTag(next)
        }
    }

    override suspend fun setTransactionIncludeInLivingCost(transactionId: Long, include: Boolean?) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            val existing = dao.getTransactionCostTag(transactionId)
            val next = TransactionCostTagEntity(
                transactionId = transactionId,
                necessityOverride = existing?.necessityOverride,
                natureOverride = existing?.natureOverride,
                includeInLivingCost = include,
                updatedAtEpochMs = now
            )
            saveOrPruneTag(next)
        }
    }

    private suspend fun saveOrPruneTag(tag: TransactionCostTagEntity) {
        if (tag.necessityOverride == null && tag.natureOverride == null && tag.includeInLivingCost == null) {
            dao.deleteTransactionCostTag(tag.transactionId)
        } else {
            dao.upsertTransactionCostTag(tag)
        }
    }

    private data class BaseLedgerSlice(
        val transactions: List<com.foldledger.app.core.database.entity.TransactionEntity>,
        val subscriptions: List<com.foldledger.app.core.database.entity.SubscriptionEntity>,
        val linkedIds: Set<Long>,
        val categories: List<com.foldledger.app.core.database.entity.CategoryEntity>
    )

    private data class ConfigSlice(
        val profiles: Map<Long, CategoryCostProfileEntity>,
        val tags: Map<Long, TransactionCostTagEntity>,
        val includeAllOneOff: Boolean
    )
}
