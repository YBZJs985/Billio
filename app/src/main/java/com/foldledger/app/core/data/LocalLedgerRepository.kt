package com.foldledger.app.core.data

import androidx.room.RoomRawQuery
import com.foldledger.app.core.database.dao.StatsBucketTotal
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.dao.PrimaryCategoryTotalProjection
import com.foldledger.app.core.database.dao.SubCategoryTotalProjection
import com.foldledger.app.core.database.dao.TypeTotalProjection
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.NoteUsageStatEntity
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.NoteSuggestionItem
import com.foldledger.app.core.model.NoteSuggestionResolver
import com.foldledger.app.core.model.PendingAutoRecordStatus
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.StatsDetailCursor
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.YearMonth
import java.time.ZoneId

/**
 * 基于本地 Room 数据库的离线仓储实现。
 */
class LocalLedgerRepository(
    internal val database: FoldLedgerDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zoneIdProvider: () -> ZoneId = ZoneId::systemDefault
) : LedgerRepository {

    private val categoryDao = database.categoryDao()
    private val transactionDao = database.transactionDao()
    private val noteUsageStatDao = database.noteUsageStatDao()
    private val pendingAutoRecordDao = database.pendingAutoRecordDao()
    private val refunds = RefundRepository(database, clock, zoneIdProvider)

    override fun observePrimaryCategories(type: TransactionType): Flow<List<CategoryEntity>> =
        categoryDao.observePrimaryCategories(type)

    override fun observeSubCategories(parentId: Long): Flow<List<CategoryEntity>> =
        categoryDao.observeSubCategories(parentId)

    override fun observeAllActiveCategories(): Flow<List<CategoryEntity>> =
        categoryDao.observeAllActive()

    override fun observeAllCategories(): Flow<List<CategoryEntity>> =
        categoryDao.observeAllCategories()

    override fun observeRecentTransactions(limit: Int): Flow<List<TransactionEntity>> =
        transactionDao.observeRecent(limit)

    override suspend fun getTransactionById(id: Long): TransactionEntity? = transactionDao.getById(id)

    override fun observeMonthTransactions(yearMonth: YearMonth): Flow<List<TransactionEntity>> {
        val zone = zoneIdProvider()
        val startMs = yearMonth.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = yearMonth.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return transactionDao.observeByDateRange(startMs, endMs)
    }

    override fun observeTransactionsByDateRange(startEpochMs: Long, endEpochMs: Long): Flow<List<TransactionEntity>> =
        transactionDao.observeByDateRange(startEpochMs, endEpochMs)

    override fun observeLedgerMonth(
        boundariesEpochMs: List<Long>,
        previousStart: Long,
        previousEnd: Long
    ): Flow<LedgerMonthData> {
        val ranges = boundariesEpochMs.zipWithNext()
        val previousRange = listOf(previousStart to previousEnd)
        return database.invalidationTracker.createFlow("transactions", "refund_links", "claims", "claim_prefs").map {
            database.withTransaction {
                val refundData = refunds.read()
                val monthRefunds = refundData.overrides(boundariesEpochMs.first(), boundariesEpochMs.last(), includeExpenses = false)
                val priorRefunds = refundData.overrides(previousStart, previousEnd, includeExpenses = false)
                val netByBill = refundData.overrides(boundariesEpochMs.first(), boundariesEpochMs.last()) - monthRefunds.keys
                val rows = transactionDao.readMonthRows(boundariesEpochMs.first(), boundariesEpochMs.last())
                val netExpense = if (netByBill.isEmpty()) null else rows.sumMinorOf {
                    if (it.includeInTotals && it.type == TransactionType.EXPENSE) netByBill[it.id] ?: it.amountMinor else 0L
                }
                LedgerMonthData(
                    rows,
                    transactionDao.readStatsBuckets(statsBucketQuery(ranges, countedOnly = true, refundOverrides = monthRefunds + refundData.personal(boundariesEpochMs.first(), boundariesEpochMs.last()))).map { it.toTotal() },
                    transactionDao.readStatsBuckets(statsBucketQuery(previousRange, countedOnly = true, refundOverrides = priorRefunds + refundData.personal(previousStart, previousEnd))).map { it.toTotal() }.groupBy { it.type }
                        .map { (type, rows) ->
                            TypeTotalProjection(type, rows.sumMinorOf { it.totalMinor }, rows.sumOf { it.txCount })
                        },
                    monthRefunds.keys,
                    refundData.markedIncome.filter { it.id in monthRefunds && it.includeInTotals }.sumMinorOf { it.amountMinor },
                    netByBill,
                    netExpense,
                    refundData.refunds.mapTo(mutableSetOf()) { it.credit.id },
                    refundData.personal(boundariesEpochMs.first(), boundariesEpochMs.last())
                )
            }
        }.distinctUntilChanged()
    }

    // Same gross, counted expense as the bill header. Net buckets belong to reports.
    override fun observeMonthSpend(boundariesEpochMs: List<Long>): Flow<List<StatsBucketTotal>> =
        database.invalidationTracker.createFlow("transactions", "claims", "claim_prefs").map {
            database.withTransaction {
                val costs = refunds.read().personal(boundariesEpochMs.first(), boundariesEpochMs.last())
                transactionDao.readStatsBuckets(statsBucketQuery(boundariesEpochMs.zipWithNext(), countedOnly = true,
                    refundOverrides = costs)).map { it.toTotal() }
            }
        }.distinctUntilChanged()

    override fun observeStatsBuckets(boundariesEpochMs: List<Long>): Flow<List<StatsBucketTotal>> =
        database.invalidationTracker.createFlow("transactions", "refund_links", "claims", "claim_prefs").map {
            database.withTransaction {
                val overrides = refunds.read().overrides(boundariesEpochMs.first(), boundariesEpochMs.last())
                transactionDao.readStatsBuckets(statsBucketQuery(boundariesEpochMs.zipWithNext(), refundOverrides = overrides))
                    .map { it.toTotal() }
            }
        }.distinctUntilChanged()

    override fun observeStatsDetails(
        start: Long, end: Long, type: TransactionType?, primaryId: Long?, subId: Long?,
        limit: Int, cursor: StatsDetailCursor?, directOnly: Boolean
    ): Flow<List<TransactionEntity>> = database.invalidationTracker.createFlow("transactions", "refund_links", "claims", "claim_prefs").map {
        database.withTransaction {
            val net = RefundSql(refunds.read().overrides(start, end))
            val prefix = if (net.cte.isEmpty()) "" else "WITH ${net.cte.removeSuffix(",")}"
            val query = RoomRawQuery("""
                $prefix SELECT transactions.* FROM transactions ${net.join}
                WHERE is_deleted = 0 AND include_in_totals = 1 ${net.filter}
                  AND occurred_at_epoch_ms >= ? AND occurred_at_epoch_ms < ?
                  AND (COALESCE(?, type) = type) AND (COALESCE(?, primary_category_id) = primary_category_id)
                  AND (? IS NULL OR sub_category_id = ?) AND (? = 0 OR sub_category_id IS NULL)
                  AND (? IS NULL OR occurred_at_epoch_ms < ? OR (occurred_at_epoch_ms = ? AND id < ?))
                ORDER BY occurred_at_epoch_ms DESC, id DESC LIMIT ?
            """.trimIndent()) { statement ->
                statement.bindLong(1, start)
                statement.bindLong(2, end)
                if (type == null) statement.bindNull(3) else statement.bindText(3, type.name)
                fun number(index: Int, value: Long?) {
                    if (value == null) statement.bindNull(index) else statement.bindLong(index, value)
                }
                number(4, primaryId)
                number(5, subId)
                number(6, subId)
                statement.bindLong(7, if (directOnly) 1L else 0L)
                for (index in 8..10) number(index, cursor?.occurredAtEpochMs)
                number(11, cursor?.id)
                statement.bindLong(12, limit.toLong())
            }
            transactionDao.readRows(query)
        }
    }.distinctUntilChanged()

    override fun observeYearTransactions(year: Int): Flow<List<TransactionEntity>> {
        val zone = zoneIdProvider()
        val startMs = java.time.LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = java.time.LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        return transactionDao.observeByDateRange(startMs, endMs)
    }

    override fun observeTypeTotals(startEpochMs: Long, endEpochMs: Long): Flow<List<TypeTotalProjection>> =
        transactionDao.observeTypeTotalsByDateRange(startEpochMs, endEpochMs)

    override fun observePrimaryCategoryTotals(
        type: TransactionType,
        startEpochMs: Long,
        endEpochMs: Long
    ): Flow<List<PrimaryCategoryTotalProjection>> =
        transactionDao.observePrimaryCategoryTotals(type, startEpochMs, endEpochMs)

    override fun observeSubCategoryTotals(
        type: TransactionType,
        primaryCategoryId: Long,
        startEpochMs: Long,
        endEpochMs: Long
    ): Flow<List<SubCategoryTotalProjection>> =
        transactionDao.observeSubCategoryTotals(type, primaryCategoryId, startEpochMs, endEpochMs)

    override fun observeSearchTransactions(keyword: String, limit: Int): Flow<List<TransactionEntity>> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return observeRecentTransactions(limit)
        return transactionDao.observeSearch(trimmed, limit)
    }

    override fun observeFilteredTransactions(
        startEpochMs: Long?,
        endEpochMs: Long?,
        type: TransactionType?,
        primaryCategoryId: Long?,
        subCategoryId: Long?,
        minAmountMinor: Long?,
        maxAmountMinor: Long?,
        keyword: String?,
        limit: Int
    ): Flow<List<TransactionEntity>> {
        val cleanKeyword = keyword?.trim()?.ifEmpty { null }
        return transactionDao.observeFiltered(
            startEpochMs = startEpochMs,
            endEpochMs = endEpochMs,
            type = type,
            primaryCategoryId = primaryCategoryId,
            subCategoryId = subCategoryId,
            minAmountMinor = minAmountMinor,
            maxAmountMinor = maxAmountMinor,
            keyword = cleanKeyword,
            limit = limit
        )
    }

    override fun observeSearchRefunds(): Flow<SearchRefunds> =
        database.invalidationTracker.createFlow("transactions", "refund_links", "claims", "claim_prefs").map {
            database.withTransaction {
                val snapshot = refunds.read()
                val credits = snapshot.markedIncome.mapTo(mutableSetOf()) { it.id }
                val linkedCredits = snapshot.refunds.mapTo(mutableSetOf()) { it.credit.id }
                SearchRefunds(credits, snapshot.overrides(Long.MIN_VALUE, Long.MAX_VALUE) - credits, linkedCredits,
                    snapshot.personal(Long.MIN_VALUE, Long.MAX_VALUE))
            }
        }.distinctUntilChanged()

    override fun observeActiveTransactionCount(): Flow<Int> =
        transactionDao.observeActiveCount()

    override fun observeNoteSuggestions(
        categoryId: Long,
        limit: Int
    ): Flow<List<NoteUsageStatEntity>> =
        noteUsageStatDao.observeSuggestions(categoryId, limit)

    override fun observeMergedNoteSuggestions(
        primaryCategoryId: Long,
        subCategoryId: Long?,
        limit: Int
    ): Flow<List<NoteSuggestionItem>> {
        val queryIds = listOfNotNull(subCategoryId, primaryCategoryId).distinct()
        return noteUsageStatDao.observeSuggestionsByCategories(queryIds, limit = (limit * 3).coerceAtLeast(16))
            .map { stats ->
                val subItems = if (subCategoryId != null) {
                    stats.filter { it.categoryId == subCategoryId }.map {
                        NoteSuggestionItem(text = it.displayNote, frequency = it.useCount, fromSubCategory = true)
                    }
                } else {
                    emptyList()
                }
                val primaryItems = stats.filter { it.categoryId == primaryCategoryId }.map {
                    NoteSuggestionItem(text = it.displayNote, frequency = it.useCount, fromSubCategory = false)
                }
                NoteSuggestionResolver.resolve(
                    subCategorySuggestions = subItems,
                    primaryCategorySuggestions = primaryItems,
                    limit = limit
                )
            }
    }

    override fun observePendingAutoRecords(
        status: PendingAutoRecordStatus
    ): Flow<List<PendingAutoRecordEntity>> =
        pendingAutoRecordDao.observeByStatus(status)

    override suspend fun getActiveCategoryCount(): Int =
        categoryDao.countActive()

    override suspend fun ensureDefaultCategoriesSeeded() {
        DefaultCategorySeeder.ensureSeeded(database, clock)
    }

    // Check against the same transaction as the write. An archived category may stay
    // on an old bill, but must never be substituted or offered for a new purchase.
    private suspend fun validateEntryCategory(
        type: TransactionType, primaryId: Long, subId: Long?, existing: TransactionEntity? = null
    ) {
        val parent = categoryDao.getById(primaryId)
        require(parent != null && parent.type == type && parent.parentId == null &&
            (!parent.isArchived || existing?.primaryCategoryId == primaryId)) { "一级分类已变化，请重新选择" }
        if (subId != null) {
            val child = categoryDao.getById(subId)
            require(child != null && child.type == type && child.parentId == primaryId &&
                ((!child.isArchived && !parent.isArchived) || existing?.subCategoryId == subId)) {
                "二级分类已变化，请重新选择"
            }
        }
    }

    override suspend fun recordTransaction(
        type: TransactionType,
        amountMinor: Long,
        primaryCategoryId: Long,
        subCategoryId: Long?,
        note: String,
        occurredAtEpochMs: Long,
        source: TransactionSource,
        iconChoice: IconChoice?
    ): Long {
        require(amountMinor > 0L) { "金额必须大于 0 分" }
        val trimmedNote = note.trim()
        val now = clock()
        return database.withTransaction {
            validateEntryCategory(type, primaryCategoryId, subCategoryId)
            val icon = TransactionIconMatcher.resolve(database, null, trimmedNote, iconChoice, now)
            val id = transactionDao.insert(
                TransactionEntity(
                    customIconType = icon?.type, customIconValue = icon?.value, iconLocked = iconChoice != null,
                    type = type,
                    amountMinor = amountMinor,
                    occurredAtEpochMs = occurredAtEpochMs,
                    primaryCategoryId = primaryCategoryId,
                    subCategoryId = subCategoryId,
                    note = trimmedNote,
                    source = source,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now
                )
            )
            if (trimmedNote.isNotEmpty()) {
                val statCategoryId = subCategoryId ?: primaryCategoryId
                upsertNoteUsage(statCategoryId, trimmedNote, now)
            }
            id
        }
    }

    override suspend fun updateTransaction(
        id: Long,
        type: TransactionType,
        amountMinor: Long,
        primaryCategoryId: Long,
        subCategoryId: Long?,
        note: String,
        occurredAtEpochMs: Long,
        iconChoice: IconChoice?
    ) {
        require(amountMinor >= 0L) { "金额不能为负数" }
        val trimmedNote = note.trim()
        val now = clock()
        database.withTransaction {
            val existing = transactionDao.getById(id)
                ?: throw IllegalArgumentException("未找到待更新账单 id=$id")
            require(!existing.isDeleted) { "已删除的账单无法直接修改，请先恢复" }
            validateEntryCategory(type, primaryCategoryId, subCategoryId, existing)
            val allowZero = existing.amountMinor == 0L || existing.source == TransactionSource.IMPORT
            require(amountMinor > 0L || (amountMinor == 0L && allowZero)) { "金额必须大于 0 分" }
            val refresh = iconChoice != null || (!existing.iconLocked && trimmedNote != existing.note)
            val icon = if (refresh) TransactionIconMatcher.resolve(database, existing.merchant, trimmedNote, iconChoice, now) else null
            val updated = existing.copy(
                customIconType = if (refresh) icon?.type else existing.customIconType,
                customIconValue = if (refresh) icon?.value else existing.customIconValue,
                iconLocked = iconChoice != null || existing.iconLocked,
                type = type,
                amountMinor = amountMinor,
                occurredAtEpochMs = occurredAtEpochMs,
                primaryCategoryId = primaryCategoryId,
                subCategoryId = subCategoryId,
                note = trimmedNote,
                updatedAtEpochMs = now
            )
            refunds.checkBillChange(existing, updated)
            if (existing.amountMinor != amountMinor || existing.type != type) {
                com.foldledger.app.core.reimbursement.ClaimRepository(database).billChanged(existing,
                    type != TransactionType.EXPENSE || amountMinor == 0L)
            }
            transactionDao.update(updated)
            val categoryChanged = primaryCategoryId != existing.primaryCategoryId ||
                subCategoryId != existing.subCategoryId
            if (trimmedNote.isNotEmpty() && (trimmedNote != existing.note || categoryChanged)) {
                val statCategoryId = subCategoryId ?: primaryCategoryId
                upsertNoteUsage(statCategoryId, trimmedNote, now)
            }
        }
    }

    override suspend fun softDeleteTransaction(id: Long): Boolean =
        database.withTransaction {
            database.claimDao().find(id)?.let { com.foldledger.app.core.reimbursement.ClaimRepository(database).change(listOf(it), null) }
            transactionDao.softDelete(id, clock()) > 0
        }

    override suspend fun restoreTransaction(id: Long): Boolean = database.withTransaction {
        val row = transactionDao.getById(id)?.takeIf { it.isDeleted } ?: return@withTransaction false
        refunds.checkRestore(row)
        transactionDao.restoreDeleted(id, clock()) > 0
    }

    override suspend fun softDeleteActiveIds(ids: List<Long>): List<Long> = database.withTransaction {
        val now = clock()
        ids.distinct().chunked(900).flatMap { batch ->
            val active = transactionDao.activeIds(batch)
            if (active.isNotEmpty()) {
                val chosen = active.toSet()
                val claims = database.claimDao().claims().filter { it.transactionId in chosen }
                if (claims.isNotEmpty()) com.foldledger.app.core.reimbursement.ClaimRepository(database).change(claims, null)
                transactionDao.softDeleteByIds(active, now)
            }
            active
        }
    }

    override suspend fun restoreTransactionsBatch(ids: List<Long>): Int = database.withTransaction {
        val batches = ids.distinct().chunked(350)
        val constrained = batches.flatMap { database.refundDao().linkedCreditIds(it) }.toSet()
        val ordinary = batches.sumOf { batch ->
            val restore = batch.filterNot { it in constrained }
            if (restore.isEmpty()) 0 else transactionDao.restoreByIds(restore, clock())
        }
        ordinary + constrained.count { restoreTransaction(it) }
    }

    override suspend fun batchUpdateTransactionCategory(
        ids: List<Long>,
        primaryCategoryId: Long,
        subCategoryId: Long?
    ): Int {
        val distinct = ids.distinct()
        if (distinct.isEmpty()) return 0
        val now = clock()
        return database.withTransaction {
            val targetPrimary = categoryDao.getById(primaryCategoryId)
                ?: throw IllegalArgumentException("目标一级分类不存在 id=$primaryCategoryId")
            require(targetPrimary.parentId == null && !targetPrimary.isArchived) {
                "目标必须为活跃一级分类"
            }
            if (subCategoryId != null) {
                val targetSub = categoryDao.getById(subCategoryId)
                    ?: throw IllegalArgumentException("目标二级分类不存在 id=$subCategoryId")
                require(
                    targetSub.parentId == targetPrimary.id &&
                        targetSub.type == targetPrimary.type &&
                        !targetSub.isArchived
                ) { "二级分类与所选一级分类不匹配" }
            }
            val existing = transactionDao.getByIds(distinct).filter { !it.isDeleted }
            require(existing.size == distinct.size) { "部分账单不存在或已删除" }
            require(existing.all { it.type == targetPrimary.type }) {
                "所选账单收支类型必须与目标分类一致"
            }
            transactionDao.batchUpdateCategory(
                ids = distinct,
                primaryCategoryId = primaryCategoryId,
                subCategoryId = subCategoryId,
                updatedAtEpochMs = now
            )
        }
    }

    override suspend fun createCategory(
        type: TransactionType,
        parentId: Long?,
        name: String,
        iconKey: String,
        colorToken: String
    ): Long {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "分类名称不能为空" }
        val now = clock()
        return database.withTransaction {
            require(categoryDao.findDuplicateActiveByName(type, parentId, cleanName) == null) {
                "同级已存在名为「$cleanName」的分类"
            }
            val sortOrder = if (parentId == null) {
                (categoryDao.getMaxPrimarySortOrder(type) ?: 0) + 1
            } else {
                val parent = categoryDao.getById(parentId)
                    ?: throw IllegalArgumentException("父分类不存在 id=$parentId")
                require(parent.parentId == null) { "仅支持二级分类层级" }
                require(parent.type == type) { "二级分类收支类型必须与一级分类一致" }
                (categoryDao.getMaxSubSortOrder(type, parentId) ?: 0) + 1
            }
            categoryDao.insert(
                CategoryEntity(
                    parentId = parentId,
                    type = type,
                    name = cleanName,
                    iconKey = iconKey.trim().ifEmpty { "custom" },
                    colorToken = colorToken.trim().ifEmpty { "default" },
                    sortOrder = sortOrder,
                    isArchived = false,
                    isSystemDefault = false,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now
                )
            )
        }
    }

    override suspend fun renameCategory(id: Long, newName: String, iconKey: String?) {
        val cleanName = newName.trim()
        require(cleanName.isNotEmpty()) { "分类名称不能为空" }
        val now = clock()
        database.withTransaction {
            val existing = categoryDao.getById(id)
                ?: throw IllegalArgumentException("分类不存在 id=$id")
            require(
                categoryDao.findDuplicateActiveByName(
                    type = existing.type,
                    parentId = existing.parentId,
                    name = cleanName,
                    excludeId = id
                ) == null
            ) { "同级已存在名为「$cleanName」的分类" }
            categoryDao.update(
                existing.copy(
                    name = cleanName,
                    iconKey = iconKey?.trim()?.ifEmpty { existing.iconKey } ?: existing.iconKey,
                    updatedAtEpochMs = now
                )
            )
        }
    }

    override suspend fun updateCategory(id: Long, newName: String, iconKey: String) {
        val cleanName = newName.trim()
        require(cleanName.isNotEmpty()) { "分类名称不能为空" }
        val cleanIconKey = iconKey.trim().ifEmpty { "custom" }
        val now = clock()
        database.withTransaction {
            val existing = categoryDao.getById(id)
                ?: throw IllegalArgumentException("分类不存在 id=$id")
            require(
                categoryDao.findDuplicateActiveByName(
                    type = existing.type,
                    parentId = existing.parentId,
                    name = cleanName,
                    excludeId = id
                ) == null
            ) { "同级已存在名为「$cleanName」的分类" }
            categoryDao.update(
                existing.copy(
                    name = cleanName,
                    iconKey = cleanIconKey,
                    updatedAtEpochMs = now
                )
            )
        }
    }

    override suspend fun reorderCategories(orderedIds: List<Long>) {
        if (orderedIds.size <= 1) return
        val distinctIds = orderedIds.distinct()
        require(distinctIds.size == orderedIds.size) { "排序列表存在重复分类 ID" }
        val now = clock()
        database.withTransaction {
            val entities = distinctIds.map { id ->
                categoryDao.getById(id) ?: throw IllegalArgumentException("分类不存在 id=$id")
            }
            val first = entities.first()
            require(entities.all { it.type == first.type && it.parentId == first.parentId && !it.isArchived }) {
                "仅支持同类型同层级活跃分类重排"
            }
            entities.forEachIndexed { index, entity ->
                categoryDao.updateSortOrder(
                    id = entity.id,
                    sortOrder = index + 1,
                    updatedAtEpochMs = now
                )
            }
        }
    }

    override suspend fun getCategoryDeleteImpact(categoryId: Long): CategoryDeleteImpact {
        val source = categoryDao.getById(categoryId)
            ?: return CategoryDeleteImpact(activeTxCount = 0, totalTxCount = 0, subCategoryCount = 0)
        val activeTxCount = transactionDao.countActiveReferencesToCategory(categoryId)
        val totalTxCount = transactionDao.countReferencesToCategory(categoryId)
        // 统计全部子分类（含已归档），防止删除一级时因存在隐藏子分类触犯外键 RESTRICT
        val subCount = if (source.parentId == null) categoryDao.countAllSubCategories(categoryId) else 0
        return CategoryDeleteImpact(
            activeTxCount = activeTxCount,
            totalTxCount = totalTxCount,
            subCategoryCount = subCount
        )
    }

    override suspend fun deleteCategorySafely(
        sourceCategoryId: Long,
        reassignTargetPrimaryId: Long?,
        reassignTargetSubId: Long?
    ) {
        val now = clock()
        database.withTransaction {
            val source = categoryDao.getById(sourceCategoryId)
                ?: throw IllegalArgumentException("待删除分类不存在 id=$sourceCategoryId")
            if (source.parentId != null) {
                if (reassignTargetSubId != null) {
                    require(reassignTargetSubId != sourceCategoryId) { "迁移目标分类不能为自身" }
                    val targetSub = categoryDao.getById(reassignTargetSubId)
                        ?: throw IllegalArgumentException("迁移目标二级分类不存在 id=$reassignTargetSubId")
                    require(targetSub.parentId == source.parentId && targetSub.type == source.type && !targetSub.isArchived) {
                        "仅支持迁移至同一一级分类下的其他二级分类"
                    }
                    transactionDao.reassignSubCategory(
                        sourceSubId = sourceCategoryId,
                        targetSubId = reassignTargetSubId,
                        updatedAtEpochMs = now
                    )
                } else {
                    transactionDao.reassignSubCategory(
                        sourceSubId = sourceCategoryId,
                        targetSubId = null,
                        updatedAtEpochMs = now
                    )
                }
                categoryDao.deleteById(sourceCategoryId)
                return@withTransaction
            }

            val refCount = transactionDao.countReferencesToCategory(sourceCategoryId)
            val subCount = categoryDao.countAllSubCategories(sourceCategoryId)
            if (refCount > 0 || subCount > 0) {
                // 一级分类可能挂载子分类与历史账单，必须先迁移或归并同名子分类后再删除
                val targetId = reassignTargetPrimaryId
                    ?: throw IllegalArgumentException("删除已有账单或子分类的一级分类前必须指定迁移目标分类")
                require(targetId != sourceCategoryId) { "迁移目标分类不能为自身" }
                val target = categoryDao.getById(targetId)
                    ?: throw IllegalArgumentException("迁移目标分类不存在 id=$targetId")
                require(target.parentId == null && !target.isArchived) { "迁移目标必须为活跃一级分类" }
                require(target.type == source.type) { "迁移目标分类收支类型必须与原分类一致" }

                migrateOrMergeSubCategoriesIntoTarget(
                    sourcePrimary = source,
                    targetPrimary = target,
                    nowEpochMs = now
                )
                transactionDao.migratePrimaryCategoryPreservingSub(
                    sourcePrimaryId = sourceCategoryId,
                    targetPrimaryId = targetId,
                    updatedAtEpochMs = now
                )
            }
            categoryDao.deleteById(sourceCategoryId)
        }
    }

    override suspend fun applyPersonalCategoryTemplate(): PersonalTemplateImportResult {
        val template = PersonalCategoryTemplateCatalog.xiaoheiPersonalTemplate
        val now = clock()
        var createdPrimaries = 0
        var reusedPrimaries = 0
        var createdSubs = 0
        var reusedSubs = 0

        database.withTransaction {
            val allActive = categoryDao.getAllActiveOnce()
            val activePrimaries = allActive.filter { it.parentId == null }
            val activeSubs = allActive.filter { it.parentId != null }

            val templatePrimaryKeys = template.map { it.type to it.name.trim().lowercase() }.toHashSet()
            // 保留不在模板中的既有通用分类，但将排序排在模板之后（>=100），确保模板分类保持原始顺序
            TransactionType.entries.forEach { t ->
                var tailIdx = 100
                activePrimaries
                    .filter { it.type == t && (t to it.name.trim().lowercase()) !in templatePrimaryKeys }
                    .forEach { extra ->
                        if (extra.sortOrder < 100) {
                            categoryDao.updateSortOrder(extra.id, tailIdx, now)
                        }
                        tailIdx++
                    }
            }

            val primaryIdMap = HashMap<Pair<TransactionType, String>, Long>(template.size)
            for (primaryTpl in template) {
                val normName = primaryTpl.name.trim().lowercase()
                val existingPrimary = categoryDao.findDuplicateActiveByName(
                    type = primaryTpl.type,
                    parentId = null,
                    name = primaryTpl.name
                )
                val primaryId = if (existingPrimary != null) {
                    reusedPrimaries++
                    // 仅当既有分类图标为空白时补全模板图标，绝不覆盖用户任何已有或手动修改的 iconKey
                    val preservedPrimaryIcon = existingPrimary.iconKey.ifBlank { primaryTpl.iconKey }
                    categoryDao.update(
                        existingPrimary.copy(
                            iconKey = preservedPrimaryIcon,
                            sortOrder = primaryTpl.sortOrder,
                            updatedAtEpochMs = now
                        )
                    )
                    existingPrimary.id
                } else {
                    createdPrimaries++
                    categoryDao.insert(
                        CategoryEntity(
                            parentId = null,
                            type = primaryTpl.type,
                            name = primaryTpl.name,
                            iconKey = primaryTpl.iconKey,
                            colorToken = "default",
                            sortOrder = primaryTpl.sortOrder,
                            isArchived = false,
                            isSystemDefault = false,
                            createdAtEpochMs = now,
                            updatedAtEpochMs = now
                        )
                    )
                }
                primaryIdMap[primaryTpl.type to normName] = primaryId

                val tplSubNames = primaryTpl.subCategories.map { it.name.trim().lowercase() }.toHashSet()
                var extraSubSort = 100
                activeSubs
                    .filter { it.parentId == primaryId && it.name.trim().lowercase() !in tplSubNames }
                    .forEach { extraSub ->
                        if (extraSub.sortOrder < 100) {
                            categoryDao.updateSortOrder(extraSub.id, extraSubSort, now)
                        }
                        extraSubSort++
                    }

                for (subTpl in primaryTpl.subCategories) {
                    val existingSub = categoryDao.findDuplicateActiveByName(
                        type = primaryTpl.type,
                        parentId = primaryId,
                        name = subTpl.name
                    )
                    if (existingSub != null) {
                        reusedSubs++
                        val preservedSubIcon = existingSub.iconKey.ifBlank { subTpl.iconKey }
                        categoryDao.update(
                            existingSub.copy(
                                iconKey = preservedSubIcon,
                                sortOrder = subTpl.sortOrder,
                                updatedAtEpochMs = now
                            )
                        )
                    } else {
                        createdSubs++
                        categoryDao.insert(
                            CategoryEntity(
                                parentId = primaryId,
                                type = primaryTpl.type,
                                name = subTpl.name,
                                iconKey = subTpl.iconKey,
                                colorToken = "default",
                                sortOrder = subTpl.sortOrder,
                                isArchived = false,
                                isSystemDefault = false,
                                createdAtEpochMs = now,
                                updatedAtEpochMs = now
                            )
                        )
                    }
                }
            }
        }

        return PersonalTemplateImportResult(
            createdPrimaries = createdPrimaries,
            reusedPrimaries = reusedPrimaries,
            createdSubs = createdSubs,
            reusedSubs = reusedSubs,
            totalTemplatePrimaries = template.size,
            totalTemplateSubs = template.sumOf { it.subCategories.size }
        )
    }

    override suspend fun getCategoryActiveTxCounts(): Map<Long, Int> {
        val result = HashMap<Long, Int>()
        for (item in transactionDao.countActiveTransactionsByPrimary()) {
            result[item.categoryId] = (result[item.categoryId] ?: 0) + item.txCount
        }
        for (item in transactionDao.countActiveTransactionsBySub()) {
            result[item.categoryId] = (result[item.categoryId] ?: 0) + item.txCount
        }
        return result
    }

    override suspend fun previewHideCategory(categoryId: Long): CategoryOperationPreview {
        val source = categoryDao.getById(categoryId)
            ?: throw IllegalArgumentException("分类不存在 id=$categoryId")
        val activeTxCount = transactionDao.countActiveReferencesToCategory(categoryId)
        val subCount = if (source.parentId == null) categoryDao.countSubCategories(categoryId) else 0
        return CategoryOperationPreview(
            actionLabel = if (source.isArchived) "恢复显示「${source.name}」" else "隐藏分类「${source.name}」",
            affectedActiveTxCount = activeTxCount,
            affectedSubCategoryCount = subCount,
            summaryNote = if (source.isArchived) {
                "恢复后将在记账与管理列表重新显示，共关联 $activeTxCount 笔历史账单。"
            } else {
                "隐藏后不出现在记账选择与管理列表；现有 $activeTxCount 笔账单及全部月度/年度统计正常保留，可随时恢复。"
            }
        )
    }

    override suspend fun setCategoryArchived(categoryId: Long, archived: Boolean) {
        val now = clock()
        database.withTransaction {
            val source = categoryDao.getById(categoryId)
                ?: throw IllegalArgumentException("分类不存在 id=$categoryId")
            if (source.isArchived == archived) return@withTransaction
            if (archived && source.parentId == null) {
                val activePrimaries = categoryDao.getAllActiveOnce()
                    .filter { it.type == source.type && it.parentId == null && it.id != source.id }
                require(activePrimaries.isNotEmpty()) { "至少需保留 1 个可见的一级分类" }
            }
            if (!archived) {
                val parent = source.parentId?.let { categoryDao.getById(it) }
                if (source.parentId != null) {
                    require(parent != null && !parent.isArchived) { "请先恢复所属一级分类，再恢复该二级分类" }
                }
                val dup = categoryDao.findDuplicateActiveByName(
                    type = source.type,
                    parentId = source.parentId,
                    name = source.name,
                    excludeId = source.id
                )
                require(dup == null) { "同级已存在活跃分类「${source.name}」，请先合并或重命名" }
            }
            categoryDao.setArchived(categoryId, archived, now)
        }
    }

    override suspend fun previewMoveSubCategory(
        subCategoryId: Long,
        targetPrimaryId: Long
    ): CategoryOperationPreview {
        val sub = categoryDao.getById(subCategoryId)
            ?: throw IllegalArgumentException("二级分类不存在 id=$subCategoryId")
        val targetPrimary = categoryDao.getById(targetPrimaryId)
            ?: throw IllegalArgumentException("目标一级分类不存在 id=$targetPrimaryId")
        require(sub.parentId != null) { "仅支持二级分类跨一级迁移" }
        require(targetPrimary.parentId == null && !targetPrimary.isArchived) { "目标必须是活跃一级分类" }
        require(targetPrimary.type == sub.type) { "仅支持同收支类型迁移" }
        val activeTxCount = transactionDao.countActiveReferencesToCategory(subCategoryId)
        val duplicate = categoryDao.findDuplicateActiveByName(
            type = sub.type,
            parentId = targetPrimary.id,
            name = sub.name,
            excludeId = sub.id
        )
        return CategoryOperationPreview(
            actionLabel = "迁入「${targetPrimary.name}」",
            affectedActiveTxCount = activeTxCount,
            affectedSubCategoryCount = 0,
            nameConflictSubNames = if (duplicate != null) listOf(sub.name) else emptyList(),
            summaryNote = if (duplicate != null) {
                "「${targetPrimary.name}」下已存在同名「${sub.name}」，可使用合并功能归并账单。"
            } else {
                "将「${sub.name}」及其关联的 $activeTxCount 笔账单迁入「${targetPrimary.name}」，账单金额、日期与备注保持不变。"
            }
        )
    }

    override suspend fun moveSubCategoryToPrimary(subCategoryId: Long, targetPrimaryId: Long) {
        val now = clock()
        database.withTransaction {
            val sub = categoryDao.getById(subCategoryId)
                ?: throw IllegalArgumentException("二级分类不存在 id=$subCategoryId")
            require(sub.parentId != null) { "仅支持二级分类跨一级迁移" }
            require(sub.parentId != targetPrimaryId) { "该二级分类已属于目标一级分类" }
            val targetPrimary = categoryDao.getById(targetPrimaryId)
                ?: throw IllegalArgumentException("目标一级分类不存在 id=$targetPrimaryId")
            require(targetPrimary.parentId == null && !targetPrimary.isArchived) { "目标必须是活跃一级分类" }
            require(targetPrimary.type == sub.type) { "仅支持同收支类型之间迁移" }
            val duplicate = categoryDao.findDuplicateActiveByName(
                type = sub.type,
                parentId = targetPrimaryId,
                name = sub.name,
                excludeId = sub.id
            )
            require(duplicate == null) { "「${targetPrimary.name}」下已存在同名「${sub.name}」，请改用合并操作" }
            val nextOrder = (categoryDao.getMaxSubSortOrder(sub.type, targetPrimaryId) ?: 0) + 1
            categoryDao.updateParentCategory(subCategoryId, targetPrimaryId, nextOrder, now)
            transactionDao.updatePrimaryCategoryForSubCategory(subCategoryId, targetPrimaryId, now)
        }
    }

    override suspend fun previewMergeCategories(
        sourceCategoryId: Long,
        targetCategoryId: Long
    ): CategoryOperationPreview {
        require(sourceCategoryId != targetCategoryId) { "源分类与目标分类不能相同" }
        val source = categoryDao.getById(sourceCategoryId)
            ?: throw IllegalArgumentException("待合并分类不存在 id=$sourceCategoryId")
        val target = categoryDao.getById(targetCategoryId)
            ?: throw IllegalArgumentException("目标分类不存在 id=$targetCategoryId")
        require(!target.isArchived) { "目标分类不能处于隐藏状态" }
        require(source.type == target.type) { "仅支持同收支类型分类合并" }
        require((source.parentId == null) == (target.parentId == null)) { "仅支持一级合入一级或二级合入二级" }

        val activeTxCount = transactionDao.countActiveReferencesToCategory(sourceCategoryId)
        val allCats = categoryDao.getAllOnce()
        val conflictSubNames = if (source.parentId == null) {
            val sourceSubs = allCats.filter { it.parentId == source.id }
            val targetSubNames = allCats.filter { it.parentId == target.id && !it.isArchived }
                .map { it.name.trim().lowercase() }
                .toHashSet()
            sourceSubs.filter { it.name.trim().lowercase() in targetSubNames }.map { it.name }
        } else {
            emptyList()
        }
        val sourceSubCount = if (source.parentId == null) allCats.count { it.parentId == source.id } else 0
        return CategoryOperationPreview(
            actionLabel = "合并「${source.name}」→「${target.name}」",
            affectedActiveTxCount = activeTxCount,
            affectedSubCategoryCount = sourceSubCount,
            nameConflictSubNames = conflictSubNames,
            summaryNote = buildString {
                append("将「${source.name}」关联的 $activeTxCount 笔账单安全迁移至「${target.name}」并删除原重复分类，不改动金额与备注。")
                if (sourceSubCount > 0) {
                    append(" 包含 $sourceSubCount 个子分类")
                    if (conflictSubNames.isNotEmpty()) {
                        append("（同名子分类 ${conflictSubNames.joinToString("、")} 将自动归并）")
                    }
                    append("。")
                }
            }
        )
    }

    override suspend fun mergeCategoriesSafely(sourceCategoryId: Long, targetCategoryId: Long) {
        val now = clock()
        database.withTransaction {
            require(sourceCategoryId != targetCategoryId) { "源分类与目标分类不能相同" }
            val source = categoryDao.getById(sourceCategoryId)
                ?: throw IllegalArgumentException("待合并分类不存在 id=$sourceCategoryId")
            val target = categoryDao.getById(targetCategoryId)
                ?: throw IllegalArgumentException("目标分类不存在 id=$targetCategoryId")
            require(!target.isArchived) { "目标分类必须为可见分类" }
            require(source.type == target.type) { "仅支持同收支类型分类合并" }
            require((source.parentId == null) == (target.parentId == null)) { "仅支持一级合入一级或二级合入二级" }

            if (source.parentId != null) {
                val targetPrimaryId = target.parentId!!
                transactionDao.reassignSubCategoryWithPrimary(
                    sourceSubId = source.id,
                    targetPrimaryId = targetPrimaryId,
                    targetSubId = target.id,
                    updatedAtEpochMs = now
                )
                categoryDao.deleteById(source.id)
                return@withTransaction
            }

            migrateOrMergeSubCategoriesIntoTarget(
                sourcePrimary = source,
                targetPrimary = target,
                nowEpochMs = now
            )

            transactionDao.migratePrimaryCategoryPreservingSub(
                sourcePrimaryId = source.id,
                targetPrimaryId = target.id,
                updatedAtEpochMs = now
            )
            categoryDao.deleteById(source.id)
        }
    }

    private suspend fun migrateOrMergeSubCategoriesIntoTarget(
        sourcePrimary: CategoryEntity,
        targetPrimary: CategoryEntity,
        nowEpochMs: Long
    ) {
        val allCats = categoryDao.getAllOnce()
        val sourceSubs = allCats.filter { it.parentId == sourcePrimary.id }
        val targetSubsByKey = allCats
            .filter { it.parentId == targetPrimary.id && !it.isArchived }
            .associateBy { it.name.trim().lowercase() }
            .toMutableMap()
        var nextSort = (categoryDao.getMaxSubSortOrder(targetPrimary.type, targetPrimary.id) ?: 0) + 1

        for (srcSub in sourceSubs) {
            val matchedTargetSub = targetSubsByKey[srcSub.name.trim().lowercase()]
            if (matchedTargetSub != null) {
                transactionDao.reassignSubCategoryWithPrimary(
                    sourceSubId = srcSub.id,
                    targetPrimaryId = targetPrimary.id,
                    targetSubId = matchedTargetSub.id,
                    updatedAtEpochMs = nowEpochMs
                )
                categoryDao.deleteById(srcSub.id)
            } else {
                categoryDao.updateParentCategory(
                    subCategoryId = srcSub.id,
                    targetParentId = targetPrimary.id,
                    sortOrder = nextSort++,
                    updatedAtEpochMs = nowEpochMs
                )
                transactionDao.updatePrimaryCategoryForSubCategory(
                    subCategoryId = srcSub.id,
                    targetPrimaryId = targetPrimary.id,
                    updatedAtEpochMs = nowEpochMs
                )
                if (!srcSub.isArchived) {
                    targetSubsByKey[srcSub.name.trim().lowercase()] = srcSub.copy(parentId = targetPrimary.id)
                }
            }
        }
    }

    internal suspend fun upsertNoteUsage(
        categoryId: Long,
        displayNote: String,
        usedAtEpochMs: Long
    ) {
        val normalized = NoteSuggestionResolver.normalize(displayNote)
        if (normalized.isEmpty()) return
        val existing = noteUsageStatDao.findByCategoryAndNormalizedNote(categoryId, normalized)
        if (existing != null) {
            noteUsageStatDao.incrementUsage(existing.id, displayNote, usedAtEpochMs)
        } else {
            noteUsageStatDao.insert(
                NoteUsageStatEntity(
                    categoryId = categoryId,
                    normalizedNote = normalized,
                    displayNote = displayNote,
                    useCount = 1,
                    lastUsedAtEpochMs = usedAtEpochMs
                )
            )
        }
    }

    override fun observeTopNoteCategoryStats(limit: Int): Flow<List<NoteUsageStatEntity>> =
        noteUsageStatDao.observeTopGlobalStats(limit)
}

internal fun statsBucketQuery(ranges: List<Pair<Long, Long>>, countedOnly: Boolean = false,
    refundOverrides: Map<Long, Long> = emptyMap(), budgetOnly: Boolean = false): RoomRawQuery {
    require(ranges.size in 1..34)
    val countedPredicate = when {
        budgetOnly -> "AND include_in_budget = 1 AND type = 'EXPENSE'"
        countedOnly -> "AND include_in_totals = 1"
        else -> ""
    }
    val bucketValues = ranges.indices.joinToString(",") { "(?, ?, ?)" }
    val net = RefundSql(refundOverrides)
    return RoomRawQuery(
        sql = """
            WITH ${net.cte} buckets(bucket, start_ms, end_ms) AS (VALUES $bucketValues)
            SELECT bucket, type, primary_category_id, sub_category_id,
                   SUM(${net.amount} / 4294967296) AS total_high,
                   SUM(${net.amount} % 4294967296) AS total_low,
                   COUNT(*) AS tx_count,
                   SUM(CASE WHEN ${net.amount} > 0 THEN 1 ELSE 0 END) AS sample_count
            FROM buckets CROSS JOIN transactions ${net.join}
            WHERE is_deleted = 0 $countedPredicate ${net.filter}
              AND occurred_at_epoch_ms >= start_ms AND occurred_at_epoch_ms < end_ms
            GROUP BY bucket, type, primary_category_id, sub_category_id
            ORDER BY bucket, type, primary_category_id, sub_category_id
        """.trimIndent(),
        onBindStatement = { statement ->
            ranges.forEachIndexed { index, (start, end) ->
                statement.bindLong(index * 3 + 1, (index + 1).toLong())
                statement.bindLong(index * 3 + 2, start)
                statement.bindLong(index * 3 + 3, end)
            }
        }
    )
}
