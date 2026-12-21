package com.foldledger.app.core.data.importer

import androidx.room.withTransaction
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.data.PersonalTemplateImportResult
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.ImportBatchEntity
import com.foldledger.app.core.database.entity.NoteUsageStatEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.designsystem.CategoryIconRegistry
import com.foldledger.app.core.model.ImportBatchStatus
import com.foldledger.app.core.model.NoteSuggestionResolver
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import java.time.ZoneId
import kotlin.coroutines.coroutineContext

data class ImportProgress(
    val stage: String,
    val processedRows: Int,
    val totalRows: Int
)

data class ImportExecutionPlan(
    val analysis: ImportAnalysisResult,
    val mappingDecisions: Map<CategoryMappingKey, CategoryMappingDecision>,
    val duplicateActions: Map<Int, DuplicateAction>,
    val rowMappingOverrides: Map<Int, CategoryMappingDecision> = emptyMap()
)

data class ImportCommitReport(
    val batchId: Long,
    val totalRows: Int,
    val importedCount: Int,
    val skippedDuplicateCount: Int,
    val skippedByMappingOrIssueCount: Int,
    val createdPrimaryCategories: Int,
    val createdSubCategories: Int,
    val importedExpenseMinor: Long,
    val importedIncomeMinor: Long,
    val transferCount: Int = 0,
    val repaymentCount: Int = 0
)

data class EditedBatchTransactionSummary(
    val transactionId: Long,
    val amountMinor: Long,
    val occurredAtEpochMs: Long,
    val notePreview: String
)

data class BatchRollbackPreview(
    val batch: ImportBatchEntity,
    val totalActiveInBatch: Int,
    val untouchedCount: Int,
    val editedTransactions: List<EditedBatchTransactionSummary>
)

data class BatchRollbackResult(
    val batchId: Long,
    val rolledBackCount: Int,
    val preservedEditedCount: Int
)

class ImportExecutionRepository(
    private val database: FoldLedgerDatabase
) {

    private val transactionDao = database.transactionDao()
    private val categoryDao = database.categoryDao()
    private val importBatchDao = database.importBatchDao()
    private val noteUsageStatDao = database.noteUsageStatDao()

    fun observeImportBatches(): Flow<List<ImportBatchEntity>> = importBatchDao.observeAll()

    suspend fun applyPersonalCategoryTemplate(): PersonalTemplateImportResult =
        LocalLedgerRepository(database).applyPersonalCategoryTemplate()

    suspend fun analyzeBytes(
        bytes: ByteArray,
        fileName: String,
        overrideMapping: ImportColumnMapping? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ImportAnalysisResult {
        val existingProjections = transactionDao.getAllActiveDedupProjections()
        val pending = database.pendingAutoRecordDao().pendingWithAmount()
        val existingCategories = categoryDao.getAllActiveOnce()
        val sha256 = StatementImportEngine.sha256Hex(bytes)
        val committedSameSha = importBatchDao.findCommittedByFileSha256(sha256)
        val committedShaSet = if (committedSameSha.isNotEmpty()) setOf(sha256) else emptySet()
        return StatementImportEngine.parseAndAnalyzeFromProjections(
            bytes = bytes,
            fileName = fileName,
            existingFlowRefs = database.assetAccountDao().qianjiOrigins()
                .mapTo(hashSetOf()) { it.substringAfter(':').substringAfter(':') },
            existingProjections = existingProjections,
            pendingPayments = pending.map { com.foldledger.app.core.database.dao.DedupTxProjection(
                it.detectedType,it.amountMinor,it.detectedAtEpochMs,"",null,null) },
            existingCategories = existingCategories,
            committedFileSha256s = committedShaSet,
            deletedRefs = if (committedSameSha.isEmpty()) emptySet() else transactionDao.deletedExternalRefs().toSet(),
            overrideMapping = overrideMapping,
            zoneId = zoneId
        )
    }

    /** Called after file selection only. Generic exports still go through the mapping wizard. */
    internal suspend fun importRecognizedStatement(
        bytes: ByteArray, selected: ImportAnalysisResult, zoneId: ZoneId, progress: (ImportProgress) -> Unit
    ): Pair<ImportAnalysisResult, ImportCommitReport> {
        require(selected.sourceApp in automaticImportSources)
        return database.withTransaction {
            // Re-evaluate overlaps inside the write transaction, including intervening automatic entries.
            val analysis = analyzeBytes(bytes,selected.fileName,zoneId=zoneId)
            check(analysis.fileSha256==selected.fileSha256 && analysis.sourceApp==selected.sourceApp)
            if (analysis.internalFlows.isEmpty() && analysis.candidates.none { it.defaultAction==DuplicateAction.KEEP }) {
                return@withTransaction analysis to ImportCommitReport(0,analysis.totalDataRows,0,
                    analysis.candidates.size + analysis.skippedFlows,analysis.issues.size,0,0,0,0)
            }
            if (analysis.sourceApp == QianjiProfile.SOURCE) {
                // CreateNew reuses exact parent/child names before inserting missing categories.
                val mappings = analysis.categoryMappings.associate { (key) ->
                    key to CategoryMappingDecision.CreateNew(key.rawPrimaryCategory, key.rawSubCategory)
                }
                return@withTransaction analysis to commitImport(ImportExecutionPlan(analysis, mappings, emptyMap()), progress)
            }
            val active = categoryDao.getAllActiveOnce()
            val decisions = analysis.categoryMappings.associate { group ->
                val key = group.key
                val parents = active.filter { it.type==key.type && it.parentId==null }
                val primary = parents.singleOrNull { it.name==key.rawPrimaryCategory }
                val decision = if (primary!=null) {
                    val child = active.singleOrNull { it.parentId==primary.id && it.type==key.type && it.name==key.rawSubCategory }
                    CategoryMappingDecision.MapToExisting(primary.id,child?.id)
                } else {
                    val fallback = parents.firstOrNull { it.name in setOf("其他","其它","其他收入","其他支出") }
                    if (fallback!=null) CategoryMappingDecision.MapToExisting(fallback.id,null)
                    else CategoryMappingDecision.CreateNewPrimary("其他","other")
                }
                key to decision
            }
            analysis to commitImport(ImportExecutionPlan(analysis,decisions,emptyMap()),progress)
        }
    }

    suspend fun commitImport(
        plan: ImportExecutionPlan,
        onProgress: (ImportProgress) -> Unit = {}
    ): ImportCommitReport {
        val analysis = plan.analysis
        val now = System.currentTimeMillis()
        onProgress(ImportProgress(stage = "准备导入事务", processedRows = 0, totalRows = analysis.candidates.size))

        return database.withTransaction {
            if (!analysis.isSameFilePreviouslyImported) {
                check(importBatchDao.findCommittedByFileSha256(analysis.fileSha256).isEmpty()) {
                    "此文件已在预览后导入，请重新核对"
                }
            }
            val batchId = importBatchDao.insert(
                ImportBatchEntity(
                    sourceApp = analysis.sourceApp,
                    fileName = analysis.fileName,
                    fileSha256 = analysis.fileSha256,
                    status = ImportBatchStatus.PREVIEWING,
                    totalRows = analysis.totalDataRows,
                    createdAtEpochMs = now
                )
            )

            val resolvedCategoryIds = HashMap<CategoryMappingKey, Pair<Long, Long?>>()
            var createdPrimaryCount = 0
            var createdSubCount = 0

            val nextPrimarySortByType = mutableMapOf(
                TransactionType.EXPENSE to ((categoryDao.getMaxPrimarySortOrder(TransactionType.EXPENSE) ?: 0) + 1),
                TransactionType.INCOME to ((categoryDao.getMaxPrimarySortOrder(TransactionType.INCOME) ?: 0) + 1)
            )

            // 第一步：按用户确认结果，优先解析映射到已有分类和新建一级分类
            val pendingSubCreations = ArrayList<Pair<CategoryMappingKey, CategoryMappingDecision.CreateNewSub>>()
            val pendingPairCreations = ArrayList<Pair<CategoryMappingKey, CategoryMappingDecision.CreateNew>>()

            for (group in analysis.categoryMappings) {
                coroutineContext.ensureActive()
                val decision = plan.mappingDecisions[group.key] ?: group.recommendedDecision
                when (decision) {
                    is CategoryMappingDecision.MapToExisting -> {
                        resolvedCategoryIds[group.key] = decision.primaryCategoryId to decision.subCategoryId
                    }
                    is CategoryMappingDecision.CreateNewPrimary -> {
                        val existing = categoryDao.findDuplicateActiveByName(
                            type = group.key.type,
                            parentId = null,
                            name = decision.name
                        )
                        val primaryId = if (existing != null) {
                            existing.id
                        } else {
                            val sort = nextPrimarySortByType.getValue(group.key.type)
                            nextPrimarySortByType[group.key.type] = sort + 1
                            val cleanIcon = CategoryIconRegistry.normalizeIconKey(decision.iconKey, decision.name)
                            createdPrimaryCount++
                            categoryDao.insert(
                                CategoryEntity(
                                    parentId = null,
                                    type = group.key.type,
                                    name = decision.name.trim(),
                                    iconKey = cleanIcon,
                                    colorToken = "default",
                                    sortOrder = sort,
                                    isSystemDefault = false,
                                    createdAtEpochMs = now,
                                    updatedAtEpochMs = now
                                )
                            )
                        }
                        resolvedCategoryIds[group.key] = primaryId to null
                    }
                    is CategoryMappingDecision.CreateNewSub -> {
                        pendingSubCreations.add(group.key to decision)
                    }
                    is CategoryMappingDecision.CreateNew -> {
                        pendingPairCreations.add(group.key to decision)
                    }
                    CategoryMappingDecision.SkipRow -> Unit
                }
            }

            // 第二步：处理 CreateNew(primary, sub?) 与 CreateNewSub
            for ((key, decision) in pendingPairCreations) {
                coroutineContext.ensureActive()
                val existingPrimary = categoryDao.findDuplicateActiveByName(
                    type = key.type,
                    parentId = null,
                    name = decision.primaryName
                )
                val primaryId = if (existingPrimary != null) {
                    existingPrimary.id
                } else {
                    val sort = nextPrimarySortByType.getValue(key.type)
                    nextPrimarySortByType[key.type] = sort + 1
                    createdPrimaryCount++
                    categoryDao.insert(
                        CategoryEntity(
                            parentId = null,
                            type = key.type,
                            name = decision.primaryName.trim(),
                            iconKey = CategoryAutoMatcher.suggestIconKey(decision.primaryName, "other"),
                            colorToken = "default",
                            sortOrder = sort,
                            isSystemDefault = false,
                            createdAtEpochMs = now,
                            updatedAtEpochMs = now
                        )
                    )
                }
                val subId = decision.subName?.trim()?.takeIf { it.isNotEmpty() }?.let { subName ->
                    val existingSub = categoryDao.findDuplicateActiveByName(
                        type = key.type,
                        parentId = primaryId,
                        name = subName
                    )
                    if (existingSub != null) {
                        existingSub.id
                    } else {
                        val subSort = (categoryDao.getMaxSubSortOrder(key.type, primaryId) ?: 0) + 1
                        createdSubCount++
                        categoryDao.insert(
                            CategoryEntity(
                                parentId = primaryId,
                                type = key.type,
                                name = subName,
                                iconKey = CategoryAutoMatcher.suggestIconKey(subName, "other"),
                                colorToken = "default",
                                sortOrder = subSort,
                                isSystemDefault = false,
                                createdAtEpochMs = now,
                                updatedAtEpochMs = now
                            )
                        )
                    }
                }
                resolvedCategoryIds[key] = primaryId to subId
            }

            for ((key, decision) in pendingSubCreations) {
                coroutineContext.ensureActive()
                val existingSub = categoryDao.findDuplicateActiveByName(
                    type = key.type,
                    parentId = decision.parentPrimaryId,
                    name = decision.name
                )
                val subId = if (existingSub != null) {
                    existingSub.id
                } else {
                    val subSort = (categoryDao.getMaxSubSortOrder(key.type, decision.parentPrimaryId) ?: 0) + 1
                    val cleanIcon = CategoryIconRegistry.normalizeIconKey(decision.iconKey, decision.name)
                    createdSubCount++
                    categoryDao.insert(
                        CategoryEntity(
                            parentId = decision.parentPrimaryId,
                            type = key.type,
                            name = decision.name.trim(),
                            iconKey = cleanIcon,
                            colorToken = "default",
                            sortOrder = subSort,
                            isSystemDefault = false,
                            createdAtEpochMs = now,
                            updatedAtEpochMs = now
                        )
                    )
                }
                resolvedCategoryIds[key] = decision.parentPrimaryId to subId
            }

            // 第三步：构建待入库实体与词频增量
            var skippedDuplicateCount = analysis.skippedFlows
            var skippedByMappingCount = 0
            var importedExpenseMinor = 0L
            var importedIncomeMinor = 0L

            val qianji = analysis.sourceApp == QianjiProfile.SOURCE
            val rowNumbers = arrayListOf<Int>()
            val importedIds = mutableMapOf<Int, Long>()
            val entitiesToInsert = ArrayList<TransactionEntity>(analysis.candidates.size)
            val noteCountAgg = HashMap<Pair<Long, String>, Pair<String, Int>>()

            for (candidate in analysis.candidates) {
                coroutineContext.ensureActive()
                val dupAction = plan.duplicateActions[candidate.rowIndex] ?: candidate.defaultAction
                if (dupAction == DuplicateAction.SKIP) {
                    skippedDuplicateCount++
                    continue
                }
                val key = CategoryMappingKey(
                    type = candidate.type,
                    rawPrimaryCategory = candidate.rawPrimaryCategory.trim().ifEmpty { "其他" },
                    rawSubCategory = candidate.rawSubCategory?.trim()?.takeIf { it.isNotEmpty() }
                )
                val rowOverride = plan.rowMappingOverrides[candidate.rowIndex]
                val resolvedPair = when (rowOverride) {
                    is CategoryMappingDecision.MapToExisting ->
                        rowOverride.primaryCategoryId to rowOverride.subCategoryId
                    CategoryMappingDecision.SkipRow -> null
                    is CategoryMappingDecision.CreateNewPrimary -> {
                        val existing = categoryDao.findDuplicateActiveByName(
                            type = candidate.type,
                            parentId = null,
                            name = rowOverride.name
                        )
                        val pId = existing?.id ?: run {
                            val sort = nextPrimarySortByType.getValue(candidate.type)
                            nextPrimarySortByType[candidate.type] = sort + 1
                            createdPrimaryCount++
                            categoryDao.insert(
                                CategoryEntity(
                                    parentId = null,
                                    type = candidate.type,
                                    name = rowOverride.name.trim(),
                                    iconKey = CategoryIconRegistry.normalizeIconKey(rowOverride.iconKey, rowOverride.name),
                                    colorToken = "default",
                                    sortOrder = sort,
                                    isSystemDefault = false,
                                    createdAtEpochMs = now,
                                    updatedAtEpochMs = now
                                )
                            )
                        }
                        pId to null
                    }
                    is CategoryMappingDecision.CreateNewSub -> {
                        val existing = categoryDao.findDuplicateActiveByName(
                            type = candidate.type,
                            parentId = rowOverride.parentPrimaryId,
                            name = rowOverride.name
                        )
                        val sId = existing?.id ?: run {
                            val subSort = (categoryDao.getMaxSubSortOrder(candidate.type, rowOverride.parentPrimaryId) ?: 0) + 1
                            createdSubCount++
                            categoryDao.insert(
                                CategoryEntity(
                                    parentId = rowOverride.parentPrimaryId,
                                    type = candidate.type,
                                    name = rowOverride.name.trim(),
                                    iconKey = CategoryIconRegistry.normalizeIconKey(rowOverride.iconKey, rowOverride.name),
                                    colorToken = "default",
                                    sortOrder = subSort,
                                    isSystemDefault = false,
                                    createdAtEpochMs = now,
                                    updatedAtEpochMs = now
                                )
                            )
                        }
                        rowOverride.parentPrimaryId to sId
                    }
                    is CategoryMappingDecision.CreateNew -> resolvedCategoryIds[key]
                    null -> resolvedCategoryIds[key]
                }
                if (resolvedPair == null) {
                    skippedByMappingCount++
                    continue
                }

                val (primaryId, subId) = resolvedPair
                val draftTx = TransactionEntity(
                    type = candidate.type,
                    amountMinor = candidate.amountMinor,
                    currencyCode = "CNY",
                    occurredAtEpochMs = candidate.occurredAtEpochMs,
                    primaryCategoryId = primaryId,
                    subCategoryId = subId,
                    note = candidate.note,
                    merchant = candidate.merchant,
                    source = TransactionSource.IMPORT,
                    importBatchId = batchId,
                    dedupFingerprint = candidate.dedupFingerprint,
                    externalRef = candidate.externalRef,
                    includeInTotals = candidate.includeInTotals,
                    includeInBudget = candidate.includeInBudget,
                    extraMetadataJson = candidate.extraMetadataJson,
                    importedBaselineHash = null,
                    isDeleted = false,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now
                )
                val baselineHash = computeTransactionBaselineHash(draftTx)
                if (qianji) rowNumbers.add(candidate.rowIndex)
                entitiesToInsert.add(draftTx.copy(importedBaselineHash = baselineHash))

                if (candidate.type == TransactionType.EXPENSE) {
                    importedExpenseMinor += candidate.amountMinor
                } else {
                    importedIncomeMinor += candidate.amountMinor
                }

                val cleanNote = candidate.note.trim()
                if (cleanNote.isNotEmpty()) {
                    val normNote = NoteSuggestionResolver.normalize(cleanNote)
                    val targetCatId = subId ?: primaryId
                    val mapKey = targetCatId to normNote
                    val prevCount = noteCountAgg[mapKey]?.second ?: 0
                    noteCountAgg[mapKey] = cleanNote to (prevCount + 1)
                }
            }

            // 第四步：500 条分块批量插入，兼顾万级性能与取消响应性
            val chunkSize = 500
            var processed = 0
            val totalToInsert = entitiesToInsert.size
            for (start in entitiesToInsert.indices step chunkSize) {
                coroutineContext.ensureActive()
                val end = minOf(start + chunkSize, totalToInsert)
                val ids = transactionDao.insertAll(entitiesToInsert.subList(start, end))
                if (qianji) ids.forEachIndexed { i, id -> importedIds[rowNumbers[start + i]] = id }
                processed = end
                onProgress(ImportProgress(stage = "写入账单数据", processedRows = processed, totalRows = totalToInsert))
            }

            if (qianji) database.writeQianjiLinks(analysis, importedIds, batchId, now)
            val importedCount = entitiesToInsert.size + analysis.internalFlows.size
            val repayments = analysis.internalFlows.count {
                it.kind == com.foldledger.app.core.database.entity.TransferKind.CREDIT_REPAYMENT
            }

            // 第五步：批量同步备注词频统计（预取全表后批量 updateAll / insertAll，避免事务内 N+1 查询）
            onProgress(ImportProgress(stage = "同步备注词频", processedRows = totalToInsert, totalRows = totalToInsert))
            if (noteCountAgg.isNotEmpty()) {
                val existingStatMap = noteUsageStatDao.getAllOnce()
                    .associateBy { it.categoryId to it.normalizedNote }
                val toUpdate = ArrayList<NoteUsageStatEntity>()
                val toInsert = ArrayList<NoteUsageStatEntity>()
                for ((catNoteKey, countPair) in noteCountAgg) {
                    coroutineContext.ensureActive()
                    val (catId, normNote) = catNoteKey
                    val (displayNote, delta) = countPair
                    val existingStat = existingStatMap[catNoteKey]
                    if (existingStat != null) {
                        toUpdate.add(
                            existingStat.copy(
                                useCount = existingStat.useCount + delta,
                                displayNote = displayNote,
                                lastUsedAtEpochMs = now
                            )
                        )
                    } else {
                        toInsert.add(
                            NoteUsageStatEntity(
                                categoryId = catId,
                                normalizedNote = normNote,
                                displayNote = displayNote,
                                useCount = delta,
                                lastUsedAtEpochMs = now
                            )
                        )
                    }
                }
                for (start in toUpdate.indices step 500) {
                    noteUsageStatDao.updateAll(toUpdate.subList(start, minOf(start + 500, toUpdate.size)))
                }
                for (start in toInsert.indices step 500) {
                    noteUsageStatDao.insertAll(toInsert.subList(start, minOf(start + 500, toInsert.size)))
                }
            }

            importBatchDao.updateSummary(
                id = batchId,
                status = ImportBatchStatus.COMMITTED,
                importedRows = importedCount,
                skippedDuplicateRows = skippedDuplicateCount,
                failedRows = analysis.issues.size + skippedByMappingCount
            )

            ImportCommitReport(
                batchId = batchId,
                totalRows = analysis.totalDataRows,
                importedCount = importedCount,
                skippedDuplicateCount = skippedDuplicateCount,
                skippedByMappingOrIssueCount = analysis.issues.size + skippedByMappingCount,
                createdPrimaryCategories = createdPrimaryCount,
                createdSubCategories = createdSubCount,
                importedExpenseMinor = importedExpenseMinor,
                importedIncomeMinor = importedIncomeMinor,
                transferCount = analysis.internalFlows.size - repayments,
                repaymentCount = repayments
            )
        }
    }

    private fun editedSinceImport(batch: ImportBatchEntity, tx: TransactionEntity): Boolean =
        (batch.sourceApp == QianjiProfile.SOURCE && tx.updatedAtEpochMs != tx.createdAtEpochMs) ||
            (tx.importedBaselineHash != null && computeTransactionBaselineHash(tx) != tx.importedBaselineHash)

    suspend fun inspectBatchRollback(batchId: Long): BatchRollbackPreview? {
        val batch = importBatchDao.getById(batchId) ?: return null
        val rows = transactionDao.getByImportBatchId(batchId).filter { !it.isDeleted }
        val edited = ArrayList<EditedBatchTransactionSummary>()
        val flows = if (batch.sourceApp == QianjiProfile.SOURCE)
            database.assetAccountDao().countImportedFlows(flowPrefix(batchId)) else 0
        var untouched = flows
        for (tx in rows) {
            val isEdited = editedSinceImport(batch, tx)
            if (isEdited) {
                edited.add(
                    EditedBatchTransactionSummary(
                        transactionId = tx.id,
                        amountMinor = tx.amountMinor,
                        occurredAtEpochMs = tx.occurredAtEpochMs,
                        notePreview = tx.note.take(20)
                    )
                )
            } else {
                untouched++
            }
        }
        return BatchRollbackPreview(
            batch = batch,
            totalActiveInBatch = rows.size + flows,
            untouchedCount = untouched,
            editedTransactions = edited
        )
    }

    suspend fun rollbackImportBatch(
        batchId: Long,
        includeEdited: Boolean = false
    ): BatchRollbackResult {
        val now = System.currentTimeMillis()
        return database.withTransaction {
            val batch = importBatchDao.getById(batchId)
                ?: throw IllegalArgumentException("未找到导入批次 id=$batchId")
            if (batch.status != ImportBatchStatus.COMMITTED) {
                return@withTransaction BatchRollbackResult(
                    batchId = batchId,
                    rolledBackCount = 0,
                    preservedEditedCount = 0
                )
            }
            val rows = transactionDao.getByImportBatchId(batchId).filter { !it.isDeleted }
            val toDeleteIds = ArrayList<Long>()
            var preservedEdited = 0
            for (tx in rows) {
                val isEdited = editedSinceImport(batch, tx)
                if (isEdited && !includeEdited) {
                    preservedEdited++
                } else {
                    toDeleteIds.add(tx.id)
                }
            }
            if (toDeleteIds.isNotEmpty()) {
                for (start in toDeleteIds.indices step 500) {
                    val end = minOf(start + 500, toDeleteIds.size)
                    transactionDao.softDeleteByIds(toDeleteIds.subList(start, end), now)
                }
            }
            val flows = if (batch.sourceApp == QianjiProfile.SOURCE)
                database.assetAccountDao().rollbackImportedFlows(flowPrefix(batchId)) else 0
            importBatchDao.markRolledBack(
                id = batchId,
                rolledBackAtEpochMs = now,
                notes = if (preservedEdited > 0) "保留 $preservedEdited 笔导入后已编辑账单" else null
            )
            BatchRollbackResult(
                batchId = batchId,
                rolledBackCount = toDeleteIds.size + flows,
                preservedEditedCount = preservedEdited
            )
        }
    }

    companion object {
        fun computeTransactionBaselineHash(tx: TransactionEntity): String {
            val payload = listOf(
                tx.type.name,
                tx.amountMinor.toString(),
                tx.occurredAtEpochMs.toString(),
                tx.primaryCategoryId.toString(),
                tx.subCategoryId?.toString().orEmpty(),
                tx.note,
                tx.merchant.orEmpty(),
                tx.includeInTotals.toString(),
                tx.includeInBudget.toString()
            ).joinToString("|")
            return StatementImportEngine.sha256Hex(payload.toByteArray())
        }
    }
}
