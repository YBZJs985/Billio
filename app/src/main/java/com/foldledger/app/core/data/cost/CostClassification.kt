package com.foldledger.app.core.data.cost

import com.foldledger.app.core.database.entity.CategoryCostProfileEntity
import com.foldledger.app.core.database.entity.CostNature
import com.foldledger.app.core.database.entity.CostNecessity
import com.foldledger.app.core.database.entity.TransactionCostTagEntity
import com.foldledger.app.core.database.entity.TransactionEntity

internal class CostClassification(
    private val profiles: Map<Long, CategoryCostProfileEntity>,
    private val tags: Map<Long, TransactionCostTagEntity>
) {
    private fun nature(tx: TransactionEntity) = CostNature.fromWireOrNull(tags[tx.id]?.natureOverride)

    fun recurring(tx: TransactionEntity): Boolean {
        val override = nature(tx)
        return if (override != null) override == CostNature.RECURRING
        else profiles[tx.subCategoryId]?.defaultRecurring ?: profiles[tx.primaryCategoryId]?.defaultRecurring ?: false
    }

    fun categoryNecessity(primaryId: Long, subId: Long?): CostNecessity =
        CostNecessity.fromWire(profiles[subId]?.necessity ?: profiles[primaryId]?.necessity)

    fun necessity(tx: TransactionEntity): CostNecessity = tags[tx.id]?.necessityOverride?.let(CostNecessity::fromWire)
        ?: categoryNecessity(tx.primaryCategoryId, tx.subCategoryId)

    fun oneOffThreshold(amounts: List<Long>): Long {
        val median = LivingCostEngine.medianInteger(amounts)
        return maxOf(50_000L, (median.exact() * 6L.exact()).asMinor())
    }

    fun oneOff(tx: TransactionEntity, threshold: Long): Boolean {
        val override = nature(tx)
        return override == CostNature.ONE_OFF || (override != CostNature.REGULAR && tx.amountMinor >= threshold)
    }
}
