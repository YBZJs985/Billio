package com.foldledger.app.core.data

import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.PriceObservation
import com.foldledger.app.core.database.entity.PriceProduct
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionType
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

internal enum class PriceDimension(val label: String, val basis: String, val baselineMilli: Long) {
    MASS("重量", "100 克", 100_000), VOLUME("容量", "100 毫升", 100_000), COUNT("件数", "件", 1000)
}

internal enum class PriceUnit(val label: String, val dimension: PriceDimension, private val multiplier: Long) {
    GRAM("克", PriceDimension.MASS, 1000), KILOGRAM("千克", PriceDimension.MASS, 1_000_000),
    MILLILITRE("毫升", PriceDimension.VOLUME, 1000), LITRE("升", PriceDimension.VOLUME, 1_000_000),
    ITEM("件", PriceDimension.COUNT, 1000);

    fun normalize(text: String): Long? = runCatching {
        val quantity = text.trim().takeIf { it.matches(Regex("[0-9]{1,14}(\\.[0-9]{1,3})?")) } ?: error("quantity")
        BigDecimal(quantity).multiply(BigDecimal.valueOf(multiplier)).longValueExact().takeIf { it > 0 }
    }.getOrNull()

    fun display(milli: Long) = BigDecimal.valueOf(milli).divide(BigDecimal.valueOf(multiplier)).stripTrailingZeros().toPlainString()
}

internal data class PriceSample(val observation: PriceObservation, val bill: TransactionEntity?, val unitMinor: BigInteger?, val issue: String?)
internal data class ProductPrices(val product: PriceProduct, val samples: List<PriceSample>, val icon: String? = null) {
    val eligible = samples.filter { it.issue == null }
    val latest get() = eligible.lastOrNull()
    val comparison get() = eligible.takeLast(2).takeIf { it.size == 2 }
    val minimum get() = if (comparison == null) null else eligible.minWithOrNull { a, b ->
        (a.observation.amountMinor.toBigInteger() * b.observation.quantityMilli.toBigInteger())
            .compareTo(b.observation.amountMinor.toBigInteger() * a.observation.quantityMilli.toBigInteger())
    }
}
internal data class PriceBill(val bill: TransactionEntity, val observation: PriceObservation?)
internal data class PriceBillPage(val rows: List<TransactionEntity>, val next: Pair<Long, Long>?)

internal class PriceTrackingRepository(private val db: FoldLedgerDatabase) {
    private val dao = db.priceDao()
    private val tx = db.transactionDao()
    private val refunds = RefundRepository(db)
    val products = dao.observeProducts()

    fun observeProduct(id: String) = db.invalidationTracker.createFlow("price_products", "price_observations", "transactions", "refund_links", "claims", "claim_prefs", "categories")
        .map { db.withTransaction { dao.product(id)?.let { prices(it, dao.forProduct(id), refunds.read()).let { group ->
            val bill = group.latest?.bill
            group.copy(icon = bill?.let { row -> db.categoryDao().getById(row.subCategoryId ?: row.primaryCategoryId)?.iconKey })
        } } } }
        .distinctUntilChanged().flowOn(Dispatchers.IO)

    fun purchasePhoto(sample: PriceSample) = with(requireNotNull(sample.bill)) {
        db.lifecycleDao().purchasePhoto(id, createdAtEpochMs, sample.observation.amountMinor)
    }

    fun observeBill(id: Long) = db.invalidationTracker.createFlow("transactions", "price_observations").map {
        db.withTransaction {
            tx.getById(id)?.let { PriceBill(it, dao.observation(id)) }
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    suspend fun create(name: String, specification: String, dimension: PriceDimension): String {
        val product = PriceProduct(UUID.randomUUID().toString(), name.trim(), specification.trim(), dimension.name)
        require(product.isValid()) { "填写商品名称与规格，各不超过 80 字" }
        dao.create(product)
        return product.id
    }

    suspend fun save(billId: Long, productId: String, amount: Long, milli: Long) = db.withTransaction {
        val bill = requireNotNull(tx.getById(billId)?.takeIf { valid(it) }) { "这笔支出已不可用" }
        require(dao.product(productId) != null) { "商品已不存在" }
        require(amount in 1..bill.amountMinor && milli > 0) { "数量须大于零，商品金额须在原扣款范围内" }
        dao.save(PriceObservation(billId, productId, amount, milli))
    }

    suspend fun remove(billId: Long) = dao.remove(billId)

    suspend fun candidates(query: String, cursor: Pair<Long, Long>?): PriceBillPage {
        val rows = dao.candidates(query.trim(), cursor?.first ?: Long.MAX_VALUE, cursor?.second ?: Long.MAX_VALUE, System.currentTimeMillis())
        return PriceBillPage(rows, rows.lastOrNull()?.takeIf { rows.size == 40 }?.let { it.occurredAtEpochMs to it.id })
    }

    suspend fun within(start: Long, end: Long): List<ProductPrices> = db.withTransaction {
        val projection = refunds.read()
        val observations = dao.observationsWithin(start, end).groupBy { it.productId }
        dao.products().mapNotNull { product -> observations[product.id]?.let { prices(product, it, projection) } }
    }

    private suspend fun prices(product: PriceProduct, records: List<PriceObservation>, projection: RefundProjection): ProductPrices {
        val sources = records.map { it.billId }.chunked(350).flatMap { tx.getByIds(it) }.associateBy { it.id }
        val samples = records.map { observation ->
            val bill = sources[observation.billId]
            val issue = when {
                bill == null || !valid(bill) -> "原支出已删除或不可用"
                observation.amountMinor > bill.amountMinor -> "商品金额超过当前账单原额"
                projection.creditsFor(observation.billId).sumOf { it.applied } >= bill.amountMinor -> "原支出已全额退款"
                else -> null
            }
            val dimension = PriceDimension.valueOf(product.dimension)
            PriceSample(observation, bill, if (issue == null) unitMinor(observation, dimension) else null, issue)
        }.sortedWith(compareBy<PriceSample> { it.bill?.occurredAtEpochMs }.thenBy { it.observation.billId })
        return ProductPrices(product, samples)
    }

    private fun valid(row: TransactionEntity) = row.type == TransactionType.EXPENSE && !row.isDeleted &&
        row.currencyCode == "CNY" && row.amountMinor > 0
}

internal fun unitMinor(row: PriceObservation, dimension: PriceDimension): BigInteger =
    (row.amountMinor.toBigDecimal() * dimension.baselineMilli.toBigDecimal())
        .divide(row.quantityMilli.toBigDecimal(), 0, RoundingMode.HALF_UP).toBigIntegerExact()

internal fun priceChangePercent(earlier: PriceObservation, latest: PriceObservation): BigDecimal {
    val priorScaled = earlier.amountMinor.toBigDecimal() * latest.quantityMilli.toBigDecimal()
    val currentScaled = latest.amountMinor.toBigDecimal() * earlier.quantityMilli.toBigDecimal()
    return ((currentScaled - priorScaled) * BigDecimal(100)).divide(priorScaled, 1, RoundingMode.HALF_UP)
}
