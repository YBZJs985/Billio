package com.foldledger.app.core.data.lifecycle

import androidx.room.withTransaction
import com.foldledger.app.core.data.ImportedRefunds
import com.foldledger.app.core.data.RefundRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.dao.LifecycleBill
import com.foldledger.app.core.database.entity.LifecycleItemEntity
import com.foldledger.app.core.database.entity.LifecycleLinkEntity
import com.foldledger.app.core.database.entity.LifecyclePhotoEntity
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId

internal const val LIFECYCLE_PHOTO_LIMIT = 256 * 1024
internal const val LIFECYCLE_PHOTO_TOTAL_LIMIT = 16 * 1024 * 1024L

internal sealed interface LifecyclePhotoChange {
    data object Keep : LifecyclePhotoChange
    data object Remove : LifecyclePhotoChange
    data class Replace(val image: ByteArray) : LifecyclePhotoChange
}

internal data class LifecycleAllocation(val id: String, val bill: LifecycleBill, val kind: ItemCost, val amount: Long)
internal data class LifecycleBillCursor(val time: Long, val id: Long)
internal data class LifecycleBillPage(val rows: List<LifecycleBill>, val next: LifecycleBillCursor?)

internal class LifecycleRepository(private val database: FoldLedgerDatabase) {
    private val dao = database.lifecycleDao()
    private val refunds = RefundRepository(database)

    fun observePurchaseRecommendations() = database.invalidationTracker.createFlow("transactions", "categories", "lifecycle_links", "refund_links", "claims", "claim_prefs")
        .map {
            database.withTransaction {
                val projection = refunds.read()
                dao.purchaseRecommendations(minimum = 10_000L, asOf = System.currentTimeMillis(), diningIcons = diningIcons)
                    .asSequence().filterNot { it.isPrincipalPayment }
                    .filter { projection.netFor(it.transaction) >= 10_000L }.take(3).toList()
            }
        }
        .distinctUntilChanged().flowOn(Dispatchers.Default)

    private val diningIcons = listOf("dining", "meal", "lunch_box", "group_meal", "takeout", "drink", "coffee", "milk_tea", "cake", "snack")

    fun observe(today: LocalDate, zone: ZoneId) = database.invalidationTracker.createFlow(
        "lifecycle_items", "lifecycle_links", "lifecycle_photos", "transactions", "categories", "refund_links", "claims", "claim_prefs"
    ).map { read() }.distinctUntilChanged().map { (items, links, bills, credits, photos) ->
        LifecycleEngine(today.toEpochDay(), zone).project(items, links, bills, credits, photos)
    }.flowOn(Dispatchers.Default)

    internal suspend fun snapshot(today: LocalDate, zone: ZoneId): LifecycleSnapshot {
        val (items, links, bills, credits, photos) = read()
        return LifecycleEngine(today.toEpochDay(), zone).project(items, links, bills, credits, photos)
    }

    private suspend fun read(): Input = database.withTransaction {
        val items = dao.items()
        if (items.isEmpty()) return@withTransaction Input(items, emptyList(), emptyList(), emptyList(), emptySet())
        val links = dao.links()
        val bills = links.map { it.billId }.distinct().chunked(350).flatMap { dao.bills(it) }
        val linkedIds = bills.mapTo(HashSet()) { it.transaction.id }
        val credits = refunds.read().refunds.filter { it.original.id in linkedIds }.map { it.credit to it.original }
        Input(items, links, bills, credits, dao.photoIds().toSet())
    }

    private data class Input(
        val items: List<LifecycleItemEntity>, val links: List<LifecycleLinkEntity>, val bills: List<LifecycleBill>,
        val credits: List<Pair<com.foldledger.app.core.database.entity.TransactionEntity, com.foldledger.app.core.database.entity.TransactionEntity>>,
        val photos: Set<String>
    )

    suspend fun preview(objects: ItemPreview) = objects.excludeExisting(dao.items())

    suspend fun importItems(preview: ItemPreview): Int = database.withTransaction {
        val fresh = preview.excludeExisting(dao.items())
        require(fresh.rows.isNotEmpty()) { "这些物品已经存在" }
        val photos = fresh.rows.mapNotNull { row ->
            row.photo?.let {
                require(it.size in 1..LIFECYCLE_PHOTO_LIMIT) { "照片体积过大" }
                LifecyclePhotoEntity(row.item.id, it)
            }
        }
        require(dao.otherPhotoBytes("") + photos.sumOf { it.image.size.toLong() } <= LIFECYCLE_PHOTO_TOTAL_LIMIT) {
            "本地照片已达容量上限"
        }
        dao.insertItems(fresh.rows.map { it.item })
        if (photos.isNotEmpty()) dao.insertPhotos(photos)
        fresh.rows.size
    }

    fun photo(id: String) = dao.observePhoto(id).map { it?.image }
    suspend fun bill(id: Long) = dao.bills(listOf(id)).singleOrNull()
    suspend fun available(bill: LifecycleBill, exclude: String? = null): Long {
        val row = bill.transaction
        val claims = dao.linksForBill(row.id).filter { it.id != exclude && it.billCreatedAt == row.createdAtEpochMs }
        return (row.amountMinor.toBigInteger() - claims.fold(java.math.BigInteger.ZERO) { sum, link -> sum + link.amountMinor.toBigInteger() })
            .max(java.math.BigInteger.ZERO).toLong()
    }

    suspend fun search(type: TransactionType, term: String, cursor: LifecycleBillCursor?, minDay: Long? = null,
        excludeItem: String? = null): LifecycleBillPage = database.withTransaction {
        val zone = ZoneId.systemDefault()
        val minTime = minDay?.let { LocalDate.ofEpochDay(it).atStartOfDay(zone).toInstant().toEpochMilli() } ?: Long.MIN_VALUE
        val rows = dao.search(type, minTime, System.currentTimeMillis() + 1, term.trim(), cursor?.time ?: Long.MAX_VALUE,
            cursor?.id ?: Long.MAX_VALUE)
        val existing = excludeItem?.let { dao.linksForItem(it).map { row -> row.billId }.toSet() }.orEmpty()
        val candidates = rows.filter { bill -> bill.transaction.id !in existing &&
            (type != TransactionType.INCOME || (!ImportedRefunds.hasRefundMarker(bill.transaction) &&
                database.refundDao().link(bill.transaction.id) == null)) && available(bill) > 0L }
        val last = rows.lastOrNull()?.transaction
        LifecycleBillPage(candidates, if (rows.size == 40 && last != null) LifecycleBillCursor(last.occurredAtEpochMs, last.id) else null)
    }

    suspend fun saveItem(draft: LifecycleItemEntity, editing: Boolean, allocation: LifecycleAllocation?, photo: LifecyclePhotoChange) =
        database.withTransaction {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone).toEpochDay()
            require(draft.name.isNotBlank() && draft.name.length <= 60) { "请输入 1 至 60 个字符的名称" }
            validateDay(draft.acquiredDay, today)
            val old = dao.item(draft.id)
            if (!editing && old != null) return@withTransaction null
            require(!editing || old != null) { "物品已更改，请返回重试" }
            val next = draft.copy(name = draft.name.trim(), endDay = old?.endDay, endKind = old?.endKind, noProceeds = old?.noProceeds ?: false,
                milestoneFlags = old?.milestoneFlags ?: 0)
            require(next.endDay == null || next.acquiredDay <= next.endDay) { "取得日期不能晚于结束日期" }
            if (old != null && next.acquiredDay != old.acquiredDay) checkDateChange(old, next, LifecycleEngine(today, zone))
            require(!next.zeroCost || dao.linksForItem(next.id).none { it.kind == ItemCost.PURCHASE.key }) { "请先处理已关联的购入账单" }
            val stored = next.copy(zeroCost = next.zeroCost && allocation == null)
            dao.saveItem(stored)
            val engine = LifecycleEngine(today, zone)
            if (allocation != null) saveAllocation(stored, allocation, engine, requireExisting = false)
            when (photo) {
                LifecyclePhotoChange.Keep -> Unit
                LifecyclePhotoChange.Remove -> dao.deletePhoto(draft.id)
                is LifecyclePhotoChange.Replace -> {
                    require(photo.image.isNotEmpty() && photo.image.size <= LIFECYCLE_PHOTO_LIMIT) { "照片体积过大，请换一张" }
                    require(dao.otherPhotoBytes(draft.id) + photo.image.size <= LIFECYCLE_PHOTO_TOTAL_LIMIT) { "本地照片已达容量上限" }
                    dao.savePhoto(LifecyclePhotoEntity(draft.id, photo.image))
                }
            }
            takeMilestone(stored, engine, today)
        }

    suspend fun link(itemId: String, allocation: LifecycleAllocation, editing: Boolean) = database.withTransaction {
        val item = requireNotNull(dao.item(itemId)) { "物品已更改，请返回重试" }
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone).toEpochDay()
        val engine = LifecycleEngine(today, zone)
        saveAllocation(item, allocation, engine, editing)
        val stored = if (item.zeroCost && allocation.kind == ItemCost.PURCHASE) item.copy(zeroCost = false).also { dao.saveItem(it) } else item
        takeMilestone(stored, engine, today)
    }

    private suspend fun saveAllocation(item: LifecycleItemEntity, allocation: LifecycleAllocation, engine: LifecycleEngine, requireExisting: Boolean) {
        val before = allocation.bill.transaction
        val bill = requireNotNull(bill(before.id)) { LifecycleIssue.BILL_MISSING.label }
        require(bill.transaction.createdAtEpochMs == before.createdAtEpochMs) { LifecycleIssue.BILL_MISSING.label }
        require(allocation.kind != ItemCost.SALE || !refunds.isMarked(before.id)) { LifecycleIssue.REFUND_AS_SALE.label }
        val shares = dao.linksForBill(before.id)
        val existing = shares.firstOrNull { it.id == allocation.id }
        if (existing != null && !requireExisting && existing.itemId == item.id) return
        require(!requireExisting || existing?.itemId == item.id) { "关联已更改，请返回重试" }
        require(shares.none { it.itemId == item.id && it.id != allocation.id }) { "这件物品已关联该账单" }
        require(!bill.isPrincipalPayment || allocation.kind == ItemCost.INTEREST || existing?.kind == allocation.kind.key) { LifecycleIssue.LOAN.label }
        val link = LifecycleLinkEntity(allocation.id, item.id, before.id, before.createdAtEpochMs, allocation.kind.key, allocation.amount)
        val issue = engine.linkIssue(item, link, shares = shares.filterNot { it.id == link.id } + link, bill = bill)
        require(issue == null) { requireNotNull(issue).label }
        dao.saveLink(link)
    }

    suspend fun unlink(link: LifecycleLinkEntity) = database.withTransaction {
        require(dao.deleteLink(link.itemId, link.id) == 1) { "关联已更改，请返回重试" }
    }

    suspend fun restoreLink(link: LifecycleLinkEntity) = database.withTransaction {
        val item = requireNotNull(dao.item(link.itemId)) { "物品已更改" }
        val bill = bill(link.billId)
        val shares = dao.linksForBill(link.billId)
        require(shares.none { it.itemId == item.id }) { "这件物品已有该账单的关联" }
        val zone = ZoneId.systemDefault()
        val issue = LifecycleEngine(LocalDate.now(zone).toEpochDay(), zone).linkIssue(item, link, bill, shares + link)
        // A missing or invalid source can be restored as a tombstone, but cannot displace a new allocation.
        require(issue == null || issue == LifecycleIssue.BILL_MISSING || shares.isEmpty()) { requireNotNull(issue).label }
        dao.saveLink(link)
        if (item.zeroCost && link.kind == ItemCost.PURCHASE.key) dao.saveItem(item.copy(zeroCost = false))
    }

    suspend fun end(itemId: String, kind: ItemEnd, day: Long, noProceeds: Boolean, allocation: LifecycleAllocation?, detachSales: Boolean) =
        database.withTransaction {
            val item = requireNotNull(dao.item(itemId)) { "物品已更改" }
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone).toEpochDay()
            validateDay(day, today)
            require(day >= item.acquiredDay) { "结束日期不能早于取得日" }
            val next = item.copy(endKind = kind.key, endDay = day,
                importSaleMinor = item.importSaleMinor.takeIf { kind == ItemEnd.SALE && !detachSales }, noProceeds = kind == ItemEnd.SALE && noProceeds && allocation == null)
            if (detachSales || kind != ItemEnd.SALE) dao.deleteSales(item.id)
            val engine = LifecycleEngine(today, zone)
            checkDateChange(item, next, engine)
            dao.saveItem(next)
            if (kind == ItemEnd.SALE && allocation != null) saveAllocation(next, allocation, engine, requireExisting = false)
        }

    suspend fun reopen(itemId: String) = database.withTransaction {
        val item = requireNotNull(dao.item(itemId)) { "物品已更改" }
        dao.deleteSales(itemId)
        dao.saveItem(item.copy(endKind = null, endDay = null, noProceeds = false, importSaleMinor = null))
    }

    private suspend fun checkDateChange(old: LifecycleItemEntity, next: LifecycleItemEntity, engine: LifecycleEngine) {
        for (link in dao.linksForItem(old.id)) {
            val bill = bill(link.billId)
            val shares = dao.linksForBill(link.billId)
            if (engine.linkIssue(old, link, bill, shares) != null) continue
            require(engine.linkIssue(next, link, bill, shares) !in listOf(LifecycleIssue.BEFORE_START, LifecycleIssue.AFTER_END, LifecycleIssue.BEFORE_END)) {
                "日期与已关联费用或到账冲突，请先处理关联账单"
            }
        }
    }

    private suspend fun takeMilestone(item: LifecycleItemEntity, engine: LifecycleEngine, today: Long): String? {
        val links = dao.linksForItem(item.id)
        val eligible = links.filter { link ->
            link.kind != ItemCost.SALE.key && engine.linkIssue(item, link, bill(link.billId), dao.linksForBill(link.billId)) == null
        }
        val standaloneCost = item.importCostMinor?.takeUnless { item.zeroCost ||
            links.any { it.kind == ItemCost.PURCHASE.key } }
        if (!item.zeroCost && standaloneCost == null && eligible.none { it.kind == ItemCost.PURCHASE.key }) return null
        val days = (item.endDay ?: today) - item.acquiredDay + 1
        val marks = listOf(30L, 100L, 365L, 730L, 1000L)
        val dayFlags = marks.indices.filter { days >= marks[it] }.fold(0) { flags, index -> flags or (1 shl index) }
        val investmentFlag = 1 shl 5
        val cost = eligible.fold((standaloneCost ?: 0L).toBigInteger()) { sum, link -> sum + link.amountMinor.toBigInteger() }
        val reached = dayFlags or if (cost >= 1_000_000.toBigInteger()) investmentFlag else 0
        val new = reached and item.milestoneFlags.inv()
        if (new == 0) return null
        dao.saveItem(item.copy(milestoneFlags = item.milestoneFlags or reached))
        if (new and investmentFlag != 0) return "累计投入已达 ¥10,000"
        return marks.indices.lastOrNull { new and (1 shl it) != 0 }?.let { "持有已满 ${marks[it]} 天" }
    }

    private fun validateDay(day: Long, today: Long) {
        require(day in LocalDate.of(1900, 1, 1).toEpochDay()..today) { "请选择有效且不晚于今天的日期" }
    }
}
