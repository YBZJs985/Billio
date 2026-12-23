package com.foldledger.app.core.data.backup

import androidx.room.withTransaction
import com.foldledger.app.core.data.assets.valid
import com.foldledger.app.core.data.cost.RunwaySettings
import com.foldledger.app.core.data.moneyflow.MoneyFlowImageStore
import com.foldledger.app.core.data.subscriptions.SubscriptionCustomImageStore
import com.foldledger.app.core.data.subscriptions.validateSchedule
import com.foldledger.app.core.data.UserPreferencesStore
import com.foldledger.app.core.data.sumMinorOf
import com.foldledger.app.core.data.importer.StatementImportEngine
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.ConsumptionTimeProfile
import com.foldledger.app.core.database.entity.ConsumptionReview
import com.foldledger.app.core.database.entity.CostNature
import com.foldledger.app.core.database.entity.CostNecessity
import com.foldledger.app.core.database.entity.ImportBatchEntity
import com.foldledger.app.core.database.entity.NoteUsageStatEntity
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.database.entity.PriceObservation
import com.foldledger.app.core.database.entity.PriceProduct
import com.foldledger.app.core.database.entity.RefundLinkEntity
import com.foldledger.app.core.database.entity.SubscriptionIconSource
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.ExperimentalSerializationApi
import com.foldledger.app.core.reimbursement.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneId
import java.util.Base64
import com.foldledger.app.core.data.LocalBillIcons
import com.foldledger.app.core.data.TransactionIconMatcher
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

private const val RUNWAY_BACKUP_KEY = "runway_m62"
private const val REFUND_BACKUP_KEY = "refund_m71r1"
private const val TIME_PROFILE_KEY = "consumption_time_m72"
private const val PRICE_BACKUP_KEY = "price_tracking_m81"
private const val REVIEW_BACKUP_KEY = "consumption_review_m82"

@Serializable
private data class PriceBackup(val products: List<PriceProduct> = emptyList(), val observations: List<PriceObservation> = emptyList())

class BackupRestoreRepository internal constructor(
    private val database: FoldLedgerDatabase,
    private val preferencesStore: UserPreferencesStore,
    private val customImageStore: SubscriptionCustomImageStore? = null,
    private val moneyFlowImageStore: MoneyFlowImageStore? = null,
    private val billIcons: LocalBillIcons? = null,
    private val receipts: ReceiptStore? = null
) {
    constructor(
        database: FoldLedgerDatabase,
        preferencesStore: UserPreferencesStore
    ) : this(database, preferencesStore, null, null)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val categoryDao = database.categoryDao()
    private val transactionDao = database.transactionDao()
    private val noteUsageStatDao = database.noteUsageStatDao()
    private val importBatchDao = database.importBatchDao()
    private val pendingAutoRecordDao = database.pendingAutoRecordDao()
    private val subscriptionDao = database.subscriptionDao()
    private val costInsightDao = database.costInsightDao()
    private val lifecycleDao = database.lifecycleDao()
    private val refundDao = database.refundDao()
    private val consumptionTimeDao = database.consumptionTimeDao()
    private val priceDao = database.priceDao()
    private val reviewDao = database.reviewDao()
    private val ledgerBookDao = database.ledgerBookDao()
    private val assetAccountDao = database.assetAccountDao()
    private val scheduledTransactionDao = database.scheduledTransactionDao()
    private val moneyFlowDao = database.moneyFlowDao()
    private val restoreLock = Mutex()

    suspend fun createBackupBytes(appVersionName: String = "0.1.0"): ByteArray {
        // A file is only ready for export or rollback if our normal reader accepts it.
        val bytes = encodeSnapshot(appVersionName)
        val inspection = inspectBackup(bytes)
        check(inspection is BackupInspectionResult.Valid) { "生成的备份未通过恢复校验，已停止写入" }
        return bytes
    }

    private suspend fun encodeSnapshot(appVersionName: String): ByteArray {
        val now = System.currentTimeMillis()
        val includeOneOff = preferencesStore.livingCostIncludeOneOff.first()
        val snapshot = database.withTransaction {
            val subs = subscriptionDao.subscriptions()
            val customIds = subs.asSequence()
                .filter { SubscriptionIconSource.fromWire(it.iconSourceType) == SubscriptionIconSource.CUSTOM_IMAGE && it.customImageId.isNotBlank() }
                .map { it.customImageId }
                .distinct()
                .toList()
            val encodedImages = customIds.mapNotNull { imgId ->
                customImageStore?.readEncodedBytes(imgId)?.let { raw ->
                    BackupCustomImageRecord(imgId, Base64.getEncoder().encodeToString(raw))
                }
            }
            val bills = transactionDao.getAllIncludingDeleted()
            val rules = database.icons().all()
            val accounts = assetAccountDao.getAllAccountsOnce()
            val files = bills.filter { it.customIconType == "LOCAL_IMAGE" }.mapNotNull { it.customIconValue } +
                rules.filter { it.iconType == "LOCAL_IMAGE" }.map { it.iconValue } +
                accounts.mapNotNull { it.brandIconKey }.filter(com.foldledger.app.core.data.DisplayIcon.filePattern::matches)
            SnapshotData(
                categories = categoryDao.getAllOnce(),
                transactions = bills,
                billImages = files.distinct().sorted().mapNotNull { name ->
                    billIcons?.encoded(name)?.let { name to Base64.getEncoder().encodeToString(it) }
                }.toMap(),
                noteStats = noteUsageStatDao.getAllOnce(),
                batches = importBatchDao.getAllOnce(),
                pendingRecords = pendingAutoRecordDao.getAllOnce(),
                iconRules = rules,
                subscriptionBackup = SubscriptionBackup(
                    subscriptions = subs,
                    renewals = subscriptionDao.renewals(),
                    brandUsage = subscriptionDao.brandUsage(),
                    customImages = encodedImages,
                    usageNotes = subscriptionDao.usageNotes()
                ),
                lifecycleBackup = LifecycleBackup(lifecycleDao.items(), lifecycleDao.links(), lifecycleDao.photos().map {
                    BackupCustomImageRecord(it.itemId, Base64.getEncoder().encodeToString(it.image))
                }),
                refunds = refundDao.links(),
                timeProfile = consumptionTimeDao.profile(),
                prices = PriceBackup(priceDao.products(), priceDao.observations()),
                reviews = reviewDao.all(),
                livingCostBackup = LivingCostBackup(
                    categoryProfiles = costInsightDao.getCategoryCostProfilesOnce(),
                    transactionTags = costInsightDao.getTransactionCostTagsOnce(),
                    includeOneOffInLivingCost = includeOneOff
                ),
                domainV13 = LedgersAssetsSchedulesBackup(
                    ledgerBooks = ledgerBookDao.getAllBooksOnce(),
                    ledgerBookCategories = ledgerBookDao.getAllCategoryBindingsOnce(),
                    transactionLedgers = ledgerBookDao.getAllTransactionLedgersOnce(),
                    assetPreferences = assetAccountDao.preferences(),
                    assetAccounts = accounts,
                    transactionAssets = assetAccountDao.getAllTransactionAssetsOnce(),
                    reimbursement = ClaimRepository(database).backup().let { receipts?.pack(it) ?: it },
                    assetTransfers = assetAccountDao.getAllTransfersOnce(),
                    savingEntries = assetAccountDao.entries(),
                    scheduledRules = scheduledTransactionDao.getAllRulesOnce(),
                    scheduledRuns = scheduledTransactionDao.getAllRunsOnce()
                ),
                moneyFlowBackup = run {
                    val mfContacts = moneyFlowDao.getAllContactsOnce()
                    val mfItems = moneyFlowDao.getAllItemsOnce()
                    val mfSettlements = moneyFlowDao.getAllSettlementsOnce()
                    val mfImageIds = (
                        mfContacts.map { it.avatarImageId } +
                            mfItems.map { it.voucherImageId } +
                            mfSettlements.map { it.voucherImageId }
                        ).filter { it.isNotBlank() }.distinct()
                    val mfImages = mfImageIds.mapNotNull { imgId ->
                        moneyFlowImageStore?.readEncodedBytes(imgId)?.let { raw ->
                            BackupCustomImageRecord(imgId, Base64.getEncoder().encodeToString(raw))
                        }
                    }
                    MoneyFlowBackup(
                        contacts = mfContacts,
                        projects = moneyFlowDao.getAllProjectsOnce(),
                        items = mfItems,
                        settlements = mfSettlements,
                        allocations = moneyFlowDao.getAllAllocationsOnce(),
                        titleHistory = moneyFlowDao.getAllTitleHistoryOnce(),
                        images = mfImages
                    )
                }
            )
        }
        val (categories, transactions, noteStats, batches, pendingRecords, subscriptionBackup) = snapshot
        val livingCostBackup = snapshot.livingCostBackup
        val autoEnabled = preferencesStore.isAutoAccountingEnabled.first()
        val navSide = preferencesStore.navRailSide.first()
        val runway = preferencesStore.runwaySettings.first()

        val payload = BackupPayload(
            categories = categories.map {
                BackupCategoryRecord(
                    id = it.id,
                    parentId = it.parentId,
                    type = it.type,
                    name = it.name,
                    iconKey = it.iconKey,
                    colorToken = it.colorToken,
                    sortOrder = it.sortOrder,
                    isArchived = it.isArchived,
                    isSystemDefault = it.isSystemDefault,
                    createdAtEpochMs = it.createdAtEpochMs,
                    updatedAtEpochMs = it.updatedAtEpochMs
                )
            },
            merchantIconRules = snapshot.iconRules,
            billIconImages = snapshot.billImages,
            transactions = transactions.map {
                BackupTransactionRecord(
                    id = it.id,
                    type = it.type,
                    amountMinor = it.amountMinor,
                    currencyCode = it.currencyCode,
                    occurredAtEpochMs = it.occurredAtEpochMs,
                    primaryCategoryId = it.primaryCategoryId,
                    subCategoryId = it.subCategoryId,
                    note = it.note,
                    merchant = it.merchant,
                    customIconType = it.customIconType,
                    customIconValue = it.customIconValue,
                    iconLocked = it.iconLocked,
                    source = it.source,
                    importBatchId = it.importBatchId,
                    dedupFingerprint = it.dedupFingerprint,
                    externalRef = it.externalRef,
                    includeInTotals = it.includeInTotals,
                    includeInBudget = it.includeInBudget,
                    extraMetadataJson = it.extraMetadataJson,
                    importedBaselineHash = it.importedBaselineHash,
                    isDeleted = it.isDeleted,
                    createdAtEpochMs = it.createdAtEpochMs,
                    updatedAtEpochMs = it.updatedAtEpochMs
                )
            },
            noteUsageStats = noteStats.map {
                BackupNoteUsageStatRecord(
                    id = it.id,
                    categoryId = it.categoryId,
                    normalizedNote = it.normalizedNote,
                    displayNote = it.displayNote,
                    useCount = it.useCount,
                    lastUsedAtEpochMs = it.lastUsedAtEpochMs
                )
            },
            importBatches = batches.map {
                BackupImportBatchRecord(
                    id = it.id,
                    sourceApp = it.sourceApp,
                    fileName = it.fileName,
                    fileSha256 = it.fileSha256,
                    status = it.status,
                    totalRows = it.totalRows,
                    importedRows = it.importedRows,
                    skippedDuplicateRows = it.skippedDuplicateRows,
                    failedRows = it.failedRows,
                    createdAtEpochMs = it.createdAtEpochMs,
                    rolledBackAtEpochMs = it.rolledBackAtEpochMs,
                    notes = it.notes
                )
            },
            pendingAutoRecords = pendingRecords.map {
                BackupPendingAutoRecord(
                    id = it.id,
                    sourcePackage = it.sourcePackage,
                    ruleId = it.ruleId,
                    detectedType = it.detectedType,
                    amountMinor = it.amountMinor,
                    merchant = it.merchant,
                    displayName = it.displayName,
                    paymentChannel = it.paymentChannel,
                    suggestedPrimaryCategoryId = it.suggestedPrimaryCategoryId,
                    suggestedSubCategoryId = it.suggestedSubCategoryId,
                    suggestedNote = it.suggestedNote,
                    dedupKey = it.dedupKey,
                    tradeKey = it.tradeKey,
                    sessionKey = it.sessionKey,
                    accountKey = it.accountKey,
                    viaPackage = it.viaPackage,
                    originalMinor = it.originalMinor,
                    possibleId = it.possibleId,
                    possibleCount = it.possibleCount,
                    linkedId = it.linkedId,
                    status = it.status,
                    confirmedTransactionId = it.confirmedTransactionId,
                    detectedAtEpochMs = it.detectedAtEpochMs,
                    updatedAtEpochMs = it.updatedAtEpochMs
                )
            },
            preferences = BackupPreferencesSnapshot(
                isAutoAccountingEnabled = autoEnabled,
                navRailSide = navSide,
                budget = preferencesStore.budget.first()
            ),
            extensions = mapOf(
                SubscriptionBackup.KEY to json.encodeToString(subscriptionBackup),
                LivingCostBackup.KEY to json.encodeToString(livingCostBackup),
                RUNWAY_BACKUP_KEY to json.encodeToString(runway),
                LifecycleBackup.KEY to json.encodeToString(snapshot.lifecycleBackup),
                REFUND_BACKUP_KEY to json.encodeToString(snapshot.refunds),
                TIME_PROFILE_KEY to json.encodeToString(snapshot.timeProfile),
                PRICE_BACKUP_KEY to json.encodeToString(snapshot.prices),
                REVIEW_BACKUP_KEY to json.encodeToString(snapshot.reviews),
                LedgersAssetsSchedulesBackup.KEY to json.encodeToString(snapshot.domainV13),
                MoneyFlowBackup.KEY to json.encodeToString(snapshot.moneyFlowBackup)
            )
        )

        val activeTxs = transactions.filter { !it.isDeleted }
        val activeExpense = activeTxs.filter { it.type == TransactionType.EXPENSE }.sumMinorOf { it.amountMinor }
        val activeIncome = activeTxs.filter { it.type == TransactionType.INCOME }.sumMinorOf { it.amountMinor }
        val summary = BackupSummaryMeta(
            totalTransactions = transactions.size,
            activeTransactions = activeTxs.size,
            categoryCount = categories.size,
            importBatchCount = batches.size,
            noteStatCount = noteStats.size,
            activeExpenseMinor = activeExpense,
            activeIncomeMinor = activeIncome,
            earliestEpochMs = activeTxs.minOfOrNull { it.occurredAtEpochMs },
            latestEpochMs = activeTxs.maxOfOrNull { it.occurredAtEpochMs }
        )

        val payloadSha = computePayloadSha256(payload)
        val envelope = BackupEnvelope(
            createdAtEpochMs = now,
            appVersionName = appVersionName,
            payloadSha256 = payloadSha,
            summary = summary,
            payload = payload
        )
        return writeEnvelopeGzipBytes(envelope)
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun computePayloadSha256(payload: BackupPayload): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val sink = object : OutputStream() {
            override fun write(b: Int) {
                digest.update(b.toByte())
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                digest.update(b, off, len)
            }
        }
        json.encodeToStream(payload, sink)
        return StatementImportEngine.bytesToHex(digest.digest())
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun writeEnvelopeGzipBytes(envelope: BackupEnvelope): ByteArray =
        ByteArrayOutputStream().use { baos ->
            GZIPOutputStream(baos).use { gzip ->
                var remaining = MAX_DECOMPRESSED_BYTES
                val limited = object : OutputStream() {
                    private fun reserve(count: Int) {
                        require(count <= remaining) { "备份解压体积超过安全上限，无法创建可恢复的备份" }
                        remaining -= count
                    }
                    override fun write(b: Int) { reserve(1); gzip.write(b) }
                    override fun write(b: ByteArray, offset: Int, length: Int) { reserve(length); gzip.write(b, offset, length) }
                }
                json.encodeToStream(envelope, limited)
            }
            baos.toByteArray()
        }

    @OptIn(ExperimentalSerializationApi::class)
    fun inspectBackup(bytes: ByteArray): BackupInspectionResult {
        if (bytes.isEmpty()) return BackupInspectionResult.Invalid("备份文件为空")
        if (bytes.size > MAX_BACKUP_BYTES) return BackupInspectionResult.Invalid("备份文件超过安全上限")

        val envelope = runCatching {
            val isGzip = bytes.size >= 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()
            if (isGzip) {
                GZIPInputStream(ByteArrayInputStream(bytes)).use { gzip ->
                    json.decodeFromStream<BackupEnvelope>(boundedInputStream(gzip, MAX_DECOMPRESSED_BYTES))
                }
            } else {
                ByteArrayInputStream(bytes).use { raw ->
                    json.decodeFromStream<BackupEnvelope>(boundedInputStream(raw, MAX_DECOMPRESSED_BYTES))
                }
            }
        }.getOrElse { err ->
            return if (err is SerializationException || err is IllegalArgumentException) {
                val msg = err.message.orEmpty()
                if (msg.contains("安全上限")) {
                    BackupInspectionResult.Invalid(msg)
                } else {
                    BackupInspectionResult.Invalid("备份内容结构不合法，非 Billio 折叠记账备份文件")
                }
            } else {
                BackupInspectionResult.Invalid("备份文件已损坏或无法解析：${err.message ?: "格式错误"}")
            }
        }

        if (envelope.format != BackupEnvelope.FORMAT_MAGIC) {
            return BackupInspectionResult.Invalid("未知备份格式标识：${envelope.format}")
        }
        if (envelope.formatVersion !in 1..BackupEnvelope.CURRENT_FORMAT_VERSION) {
            return BackupInspectionResult.Invalid(
                "备份版本 v${envelope.formatVersion} 高于当前应用支持范围（v1..v${BackupEnvelope.CURRENT_FORMAT_VERSION}），请升级应用后恢复"
            )
        }
        if (envelope.dbSchemaVersion !in 1..BackupEnvelope.CURRENT_DB_SCHEMA_VERSION) {
            return BackupInspectionResult.Invalid(
                "备份数据库版本 v${envelope.dbSchemaVersion} 不受支持（支持范围 v1..v${BackupEnvelope.CURRENT_DB_SCHEMA_VERSION}），请升级应用后再恢复"
            )
        }

        val actualSha = computePayloadSha256(envelope.payload)
        if (!actualSha.equals(envelope.payloadSha256, ignoreCase = true)) {
            return BackupInspectionResult.Invalid("备份完整性校验失败（SHA-256 不匹配），文件可能已损坏或被修改")
        }

        val payload = envelope.payload
        val catById = payload.categories.associateBy { it.id }
        if (catById.size != payload.categories.size) {
            return BackupInspectionResult.Invalid("备份存在重复分类 ID")
        }
        for (cat in payload.categories) {
            if (cat.name.isBlank()) {
                return BackupInspectionResult.Invalid("备份存在空分类名称")
            }
            if (cat.parentId != null) {
                val parent = catById[cat.parentId]
                    ?: return BackupInspectionResult.Invalid("备份分类「${cat.name}」的父分类缺失")
                if (cat.parentId == cat.id || parent.parentId != null) {
                    return BackupInspectionResult.Invalid("备份分类「${cat.name}」存在循环引用或超过两级深度")
                }
                if (parent.type != cat.type) {
                    return BackupInspectionResult.Invalid("备份分类「${cat.name}」与父分类收支类型不一致")
                }
            }
        }

        val batchIds = HashSet<Long>(payload.importBatches.size)
        for (batch in payload.importBatches) {
            if (!batchIds.add(batch.id)) {
                return BackupInspectionResult.Invalid("备份存在重复导入批次 ID（${batch.id}）")
            }
        }

        val rules = payload.merchantIconRules
        if (rules.distinctBy { it.keyword }.size != rules.size || rules.distinctBy { it.id }.size != rules.size ||
            rules.any { it.id <= 0 || it.keyword.isBlank() || it.keyword != TransactionIconMatcher.normalize(it.keyword) }) {
            return BackupInspectionResult.Invalid("商户图标规则无效")
        }
        val domainV13Check = runCatching { readDomainV13(payload) }.getOrElse {
            return BackupInspectionResult.Invalid("备份多账本/资产/定时记账配置无法解析")
        }
        val references = payload.transactions.filter { it.customIconType == "LOCAL_IMAGE" }.mapNotNullTo(hashSetOf()) { it.customIconValue }
        references += rules.filter { it.iconType == "LOCAL_IMAGE" }.map { it.iconValue }
        references += domainV13Check.assetAccounts.mapNotNull { it.brandIconKey }
            .filter(com.foldledger.app.core.data.DisplayIcon.filePattern::matches)
        for ((name, encoded) in payload.billIconImages) {
            if (name !in references || encoded.length > 700000 ||
                !runCatching { LocalBillIcons.valid(name, Base64.getDecoder().decode(encoded)) }.getOrDefault(false)) {
                return BackupInspectionResult.Invalid("账单图标文件无效")
            }
        }
        val txIds = HashSet<Long>(payload.transactions.size)
        for (tx in payload.transactions) {
            if (!txIds.add(tx.id)) {
                return BackupInspectionResult.Invalid("备份存在重复账单 ID（${tx.id}）")
            }
            if (tx.amountMinor < 0L) {
                return BackupInspectionResult.Invalid("备份存在负金额异常记录（ID=${tx.id}）")
            }
            val primary = catById[tx.primaryCategoryId]
                ?: return BackupInspectionResult.Invalid("备份账单（ID=${tx.id}）关联的一级分类缺失")
            if (primary.parentId != null) {
                return BackupInspectionResult.Invalid("备份账单（ID=${tx.id}）关联的一级分类必须是顶层分类")
            }
            if (primary.type != tx.type) {
                return BackupInspectionResult.Invalid("备份账单（ID=${tx.id}）收支类型与分类不一致")
            }
            if (tx.subCategoryId != null) {
                val sub = catById[tx.subCategoryId]
                    ?: return BackupInspectionResult.Invalid("备份账单（ID=${tx.id}）关联的二级分类缺失")
                if (sub.parentId != tx.primaryCategoryId) {
                    return BackupInspectionResult.Invalid("备份账单（ID=${tx.id}）二级分类不属于对应一级分类")
                }
            }
            if (tx.importBatchId != null && tx.importBatchId !in batchIds) {
                return BackupInspectionResult.Invalid("备份账单（ID=${tx.id}）关联的导入批次缺失")
            }
        }

        val reimbursement = domainV13Check.reimbursement
        if (runCatching {
            validateClaims(reimbursement, payload.transactions.asSequence().filter {
                !it.isDeleted && it.type == TransactionType.EXPENSE && it.amountMinor > 0 && it.currencyCode == "CNY"
            }.map { it.id }.toSet(), domainV13Check.assetAccounts.filter {
                it.accountGroup == com.foldledger.app.core.database.entity.AccountGroup.FUND
            }.map { it.id }.toSet())
        }.isFailure) return BackupInspectionResult.Invalid("项目报销记录、批次金额或收款账户无效")

        val noteStatKeys = HashSet<Pair<Long, String>>(payload.noteUsageStats.size)
        for (stat in payload.noteUsageStats) {
            if (stat.categoryId !in catById) {
                return BackupInspectionResult.Invalid("备份词频记录关联的分类缺失（categoryId=${stat.categoryId}）")
            }
            if (!noteStatKeys.add(stat.categoryId to stat.normalizedNote)) {
                return BackupInspectionResult.Invalid("备份存在重复的分类备注词频键")
            }
        }

        val pendingIds = HashSet<Long>(payload.pendingAutoRecords.size)
        val tradeKeys = hashSetOf<String>()
        for (pending in payload.pendingAutoRecords) {
            if (pending.tradeKey != null && !tradeKeys.add(pending.tradeKey)) {
                return BackupInspectionResult.Invalid("备份存在重复支付标识")
            }
            if (!pendingIds.add(pending.id)) {
                return BackupInspectionResult.Invalid("备份存在重复待确认记录 ID（${pending.id}）")
            }
            if (pending.confirmedTransactionId != null && pending.confirmedTransactionId !in txIds) {
                return BackupInspectionResult.Invalid("备份待确认记录（ID=${pending.id}）关联的已确认账单缺失")
            }
        }

        val subscriptions = runCatching { readSubscriptions(payload) }.getOrElse {
            return BackupInspectionResult.Invalid("备份订阅资料无法解析")
        }
        val subscriptionIds = subscriptions.subscriptions.mapTo(HashSet()) { it.id }
        if (subscriptionIds.size != subscriptions.subscriptions.size ||
            subscriptions.subscriptions.map { it.notificationKey }.toSet().size != subscriptions.subscriptions.size ||
            subscriptions.subscriptions.any { row ->
                row.id <= 0 || runCatching { row.validateSchedule() }.isFailure ||
                    (row.primaryCategoryId != null && row.primaryCategoryId !in catById) ||
                    (row.subCategoryId != null && row.subCategoryId !in catById)
            }) {
            return BackupInspectionResult.Invalid("备份的订阅日期、类别或标识无效")
        }
        val renewals = subscriptions.renewals
        val linked = renewals.mapNotNull { it.transactionId }
        if (renewals.map { it.id }.toSet().size != renewals.size ||
            renewals.map { it.subscriptionId to it.dueDay }.toSet().size != renewals.size ||
            linked.toSet().size != linked.size || linked.any { it !in txIds } ||
            renewals.any { row ->
                row.id <= 0 || row.subscriptionId !in subscriptionIds || row.nextDueDay <= row.dueDay ||
                    row.expectedMinor < 0 ||
                    !validSubscriptionDate(row.dueDay) || !validSubscriptionDate(row.nextDueDay) ||
                    (if (row.skipped) row.paidMinor != null || row.paidDay != null || row.transactionId != null
                     else row.paidMinor == null || row.paidMinor <= 0 || row.paidDay == null || !validSubscriptionDate(row.paidDay))
            }) {
            return BackupInspectionResult.Invalid("备份订阅续费记录存在重复或断开的关联")
        }
        val imageIds = HashSet<String>(subscriptions.customImages.size)
        for (img in subscriptions.customImages) {
            if (!CUSTOM_IMAGE_ID_REGEX.matches(img.imageId) || !imageIds.add(img.imageId)) {
                return BackupInspectionResult.Invalid("备份订阅自定义图标标识无效或重复")
            }
            val decoded = runCatching { Base64.getDecoder().decode(img.base64Data) }.getOrNull()
                ?: return BackupInspectionResult.Invalid("备份订阅自定义图标数据损坏")
            if (decoded.isEmpty() || decoded.size > SubscriptionCustomImageStore.MAX_IMAGE_BYTES) {
                return BackupInspectionResult.Invalid("备份订阅自定义图标体积超出限制")
            }
        }
        if (subscriptions.brandUsage.map { it.brandId }.toSet().size != subscriptions.brandUsage.size) {
            return BackupInspectionResult.Invalid("备份订阅常用品牌统计存在重复主键")
        }
        val usageIds = HashSet<Long>()
        if (subscriptions.usageNotes.any { !it.isValid() || it.subscriptionId !in subscriptionIds || !usageIds.add(it.subscriptionId) }) {
            return BackupInspectionResult.Invalid("订阅使用记录存在无效值或断开的关联")
        }
        val livingCost = runCatching { readLivingCostBackup(payload) }.getOrElse {
            return BackupInspectionResult.Invalid("备份生活成本配置无法解析")
        }
        if (livingCost.categoryProfiles.map { it.categoryId }.toSet().size != livingCost.categoryProfiles.size ||
            livingCost.categoryProfiles.any { it.categoryId !in catById || CostNecessity.entries.none { e -> e.name == it.necessity } }) {
            return BackupInspectionResult.Invalid("备份生活成本分类配置存在重复、无效属性或缺失关联")
        }
        if (livingCost.transactionTags.map { it.transactionId }.toSet().size != livingCost.transactionTags.size ||
            livingCost.transactionTags.any {
                it.transactionId !in txIds ||
                    (it.necessityOverride != null && CostNecessity.entries.none { e -> e.name == it.necessityOverride }) ||
                    (it.natureOverride != null && CostNature.entries.none { e -> e.name == it.natureOverride })
            }) {
            return BackupInspectionResult.Invalid("备份生活成本账单标签存在重复、无效属性或缺失关联")
        }

        if (!runCatching { readRunway(payload).isValid() }.getOrDefault(false)) {
            return BackupInspectionResult.Invalid("备份生活续航配置无效")
        }
        val activeTxs = payload.transactions.filter { !it.isDeleted }
        val preview = BackupPreview(
            createdAtEpochMs = envelope.createdAtEpochMs,
            appVersionName = envelope.appVersionName,
            formatVersion = envelope.formatVersion,
            dbSchemaVersion = envelope.dbSchemaVersion,
            totalTransactions = payload.transactions.size,
            activeTransactions = activeTxs.size,
            categoryCount = payload.categories.size,
            importBatchCount = payload.importBatches.size,
            noteStatCount = payload.noteUsageStats.size,
            activeExpenseMinor = activeTxs.filter { it.type == TransactionType.EXPENSE }.sumMinorOf { it.amountMinor },
            activeIncomeMinor = activeTxs.filter { it.type == TransactionType.INCOME }.sumMinorOf { it.amountMinor },
            earliestEpochMs = activeTxs.minOfOrNull { it.occurredAtEpochMs },
            latestEpochMs = activeTxs.maxOfOrNull { it.occurredAtEpochMs }
        )
        if (runCatching { readLifecycle(payload).validate() }.isFailure) {
            return BackupInspectionResult.Invalid("物品档案、账单关系或照片备份不合法")
        }
        if (runCatching { readRefunds(payload) }.isFailure) {
            return BackupInspectionResult.Invalid("退款账单关系无效或重复")
        }
        if (runCatching { readTimeProfile(payload) }.isFailure) {
            return BackupInspectionResult.Invalid("消费时间换算口径无效")
        }
        if (runCatching { readPrices(payload) }.isFailure) {
            return BackupInspectionResult.Invalid("价格追踪记录存在无效值或缺失关联")
        }
        if (runCatching { readReviews(payload) }.isFailure) {
            return BackupInspectionResult.Invalid("消费评价存在无效值或缺失关联")
        }
        val restoredAccounts = domainV13Check.assetAccounts.associateBy { it.id }
        val savings = domainV13Check.savingEntries
        val autoSavings = savings.filter { it.automatic == true }
        if (autoSavings.distinctBy { Triple(it.jarId, it.day, it.amount) }.size != autoSavings.size ||
            savings.distinctBy { it.id }.size != savings.size || savings.any {
                it.id <= 0 || restoredAccounts[it.jarId]?.pocket == null || it.amount == 0L ||
                    it.amount !in -99999999999L..99999999999L || it.note.length > 200 ||
                    (it.automatic != null && (it.automatic != true || it.amount < 0)) ||
                    runCatching { java.time.LocalDate.parse(it.day) }.isFailure
            }) return BackupInspectionResult.Invalid("存钱罐流水无效")
        if (domainV13Check.assetAccounts.any { a ->
                val p = a.pocket
                (p != null) != (a.accountGroup.name == "SAVINGS_POCKET") ||
                    (p != null && ((!p.standalone && !a.includeInNetWorth) || !p.valid(restoredAccounts[p.autoDepositSourceAccountId])))
            }) return BackupInspectionResult.Invalid("存钱罐配置无效")
        if (domainV13Check.assetAccounts.any { a ->
                a.installmentRemainingMinor < 0L || (a.autoRepayEnabled &&
                    (a.accountGroup.name != "CREDIT" || a.repaymentDay !in 1..31 || a.remindDaysBefore !in listOf(1, 3, 5) ||
                        restoredAccounts[a.autoRepaySourceAccountId]?.let { it.accountGroup.name == "FUND" && !it.isArchived } != true ||
                        (a.autoRepayMode.name == "FIXED_AMOUNT" && (a.autoRepayFixedAmountMinor ?: 0L) <= 0L)))
            }) return BackupInspectionResult.Invalid("信用账户还款配置无效")
        val mfBackup = runCatching { readMoneyFlow(payload) }.getOrElse {
            return BackupInspectionResult.Invalid("款项往来备份无法解析")
        }
        val mfValidationError = validateMoneyFlowBackup(
            backup = mfBackup,
            txIds = txIds,
            catIds = catById.keys,
            assetIds = domainV13Check.assetAccounts.mapTo(HashSet()) { it.id },
            ledgerIds = domainV13Check.ledgerBooks.mapTo(HashSet()) { it.id }
        )
        if (mfValidationError != null) {
            return BackupInspectionResult.Invalid(mfValidationError)
        }
        return BackupInspectionResult.Valid(preview = preview, envelope = envelope)
    }

    suspend fun restoreFromBackup(
        bytes: ByteArray,
        safetyBackupDir: File? = null,
        appVersionName: String = "0.1.0"
    ): RestoreResult {
        check(restoreLock.tryLock()) { "正在恢复另一份备份" }
        return try {
            restoreExclusive(bytes, safetyBackupDir, appVersionName)
        } finally {
            restoreLock.unlock()
        }
    }

    private suspend fun restoreExclusive(
        bytes: ByteArray, safetyBackupDir: File?, appVersionName: String
    ): RestoreResult {
        val inspection = inspectBackup(bytes)
        val valid = inspection as? BackupInspectionResult.Valid
            ?: throw IllegalArgumentException((inspection as BackupInspectionResult.Invalid).reason)

        val payload = valid.envelope.payload
        val subscriptionBackup = readSubscriptions(payload)
        val livingCostBackup = readLivingCostBackup(payload)
        val runway = readRunway(payload)
        val lifecycle = readLifecycle(payload)
        val refunds = readRefunds(payload)
        val timeProfile = readTimeProfile(payload)
        val prices = readPrices(payload)
        val reviews = readReviews(payload)
        val domainV13 = readDomainV13(payload)
        val moneyFlowBackup = readMoneyFlow(payload)
        val lifecyclePhotos = lifecycle.validate()
        val safetyPath = database.withTransaction {
            // Keep concurrent ledger writes out of the gap between snapshot and replacement.
            val path = safetyBackupDir?.let { directory ->
                val snapshot = createBackupBytes(appVersionName = appVersionName)
                SafetyBackups.write(directory, snapshot).absolutePath
            }
            // 按外键依赖逆序清理
            moneyFlowDao.deleteAllAllocations()
            moneyFlowDao.deleteAllSettlements()
            moneyFlowDao.deleteAllItems()
            moneyFlowDao.deleteAllProjects()
            moneyFlowDao.deleteAllContacts()
            moneyFlowDao.deleteAllTitleHistory()
            scheduledTransactionDao.deleteAllRuns()
            scheduledTransactionDao.deleteAllRules()
            ClaimRepository(database).clear()
            assetAccountDao.clearEntries()
            assetAccountDao.deleteAllTransfers()
            assetAccountDao.deleteAllTransactionAssets()
            assetAccountDao.deleteAllAccounts()
            ledgerBookDao.deleteAllTransactionLedgers()
            ledgerBookDao.deleteAllBookCategories()
            ledgerBookDao.deleteAllBooks()
            lifecycleDao.deleteItems()
            refundDao.clear()
            consumptionTimeDao.clear()
            priceDao.clear()
            reviewDao.clear()
            costInsightDao.deleteAllTransactionCostTags()
            costInsightDao.deleteAllCategoryCostProfiles()
            subscriptionDao.deleteAllBrandUsage()
            subscriptionDao.deleteAllSubscriptions()
            pendingAutoRecordDao.deleteAll()
            database.chatStore().detachAfterReplacement() // Old conversation pointers cannot refer to restored IDs.
            database.icons().clear()
            payload.merchantIconRules.forEach { database.icons().remember(it) }
            transactionDao.deleteAll()
            noteUsageStatDao.deleteAll()
            importBatchDao.deleteAll()
            categoryDao.deleteAllSubCategories()
            categoryDao.deleteAllPrimaryCategories()

            // 按外键依赖正序写入
            val primaryCategories = payload.categories
                .filter { it.parentId == null }
                .map { it.toEntity() }
            val subCategories = payload.categories
                .filter { it.parentId != null }
                .map { it.toEntity() }
            if (primaryCategories.isNotEmpty()) categoryDao.insertAll(primaryCategories)
            if (subCategories.isNotEmpty()) categoryDao.insertAll(subCategories)

            val batches = payload.importBatches.map {
                ImportBatchEntity(
                    id = it.id,
                    sourceApp = it.sourceApp,
                    fileName = it.fileName,
                    fileSha256 = it.fileSha256,
                    status = it.status,
                    totalRows = it.totalRows,
                    importedRows = it.importedRows,
                    skippedDuplicateRows = it.skippedDuplicateRows,
                    failedRows = it.failedRows,
                    createdAtEpochMs = it.createdAtEpochMs,
                    rolledBackAtEpochMs = it.rolledBackAtEpochMs,
                    notes = it.notes
                )
            }
            if (batches.isNotEmpty()) importBatchDao.insertAll(batches)

            val transactions = payload.transactions.map {
                TransactionEntity(
                    id = it.id,
                    type = it.type,
                    amountMinor = it.amountMinor,
                    currencyCode = it.currencyCode,
                    occurredAtEpochMs = it.occurredAtEpochMs,
                    primaryCategoryId = it.primaryCategoryId,
                    subCategoryId = it.subCategoryId,
                    note = it.note,
                    merchant = it.merchant,
                    customIconType = it.customIconType,
                    customIconValue = it.customIconValue,
                    iconLocked = it.iconLocked,
                    source = it.source,
                    importBatchId = it.importBatchId,
                    dedupFingerprint = it.dedupFingerprint,
                    externalRef = it.externalRef,
                    includeInTotals = it.includeInTotals,
                    includeInBudget = it.includeInBudget,
                    extraMetadataJson = it.extraMetadataJson,
                    importedBaselineHash = it.importedBaselineHash,
                    isDeleted = it.isDeleted,
                    createdAtEpochMs = it.createdAtEpochMs,
                    updatedAtEpochMs = it.updatedAtEpochMs
                )
            }
            for (start in transactions.indices step 500) {
                val end = minOf(start + 500, transactions.size)
                transactionDao.insertAll(transactions.subList(start, end))
            }

            val stats = payload.noteUsageStats.map {
                NoteUsageStatEntity(
                    id = it.id,
                    categoryId = it.categoryId,
                    normalizedNote = it.normalizedNote,
                    displayNote = it.displayNote,
                    useCount = it.useCount,
                    lastUsedAtEpochMs = it.lastUsedAtEpochMs
                )
            }
            if (stats.isNotEmpty()) noteUsageStatDao.insertAll(stats)

            val pending = payload.pendingAutoRecords.map {
                PendingAutoRecordEntity(
                    id = it.id,
                    sourcePackage = it.sourcePackage,
                    ruleId = it.ruleId,
                    detectedType = it.detectedType,
                    amountMinor = it.amountMinor,
                    merchant = it.merchant,
                    displayName = it.displayName,
                    paymentChannel = it.paymentChannel,
                    suggestedPrimaryCategoryId = it.suggestedPrimaryCategoryId,
                    suggestedSubCategoryId = it.suggestedSubCategoryId,
                    suggestedNote = it.suggestedNote,
                    dedupKey = it.dedupKey,
                    tradeKey = it.tradeKey,
                    sessionKey = it.sessionKey,
                    accountKey = it.accountKey,
                    viaPackage = it.viaPackage,
                    originalMinor = it.originalMinor,
                    possibleId = it.possibleId,
                    possibleCount = it.possibleCount,
                    linkedId = it.linkedId,
                    status = it.status,
                    confirmedTransactionId = it.confirmedTransactionId,
                    detectedAtEpochMs = it.detectedAtEpochMs,
                    updatedAtEpochMs = it.updatedAtEpochMs
                )
            }
            if (pending.isNotEmpty()) pendingAutoRecordDao.insertAll(pending)
            subscriptionDao.insertSubscriptions(subscriptionBackup.subscriptions)
            subscriptionDao.insertRenewals(subscriptionBackup.renewals)
            subscriptionDao.restoreUsageNotes(subscriptionBackup.usageNotes)
            if (subscriptionBackup.brandUsage.isNotEmpty()) {
                subscriptionDao.insertBrandUsages(subscriptionBackup.brandUsage)
            }
            if (livingCostBackup.categoryProfiles.isNotEmpty()) {
                costInsightDao.insertCategoryCostProfiles(livingCostBackup.categoryProfiles)
            }
            if (livingCostBackup.transactionTags.isNotEmpty()) {
                costInsightDao.insertTransactionCostTags(livingCostBackup.transactionTags)
            }
            lifecycleDao.insertItems(lifecycle.items)
            lifecycleDao.insertLinks(lifecycle.links)
            lifecycleDao.insertPhotos(lifecyclePhotos)
            refundDao.restore(refunds)
            timeProfile?.let { consumptionTimeDao.save(it) }
            priceDao.restoreProducts(prices.products)
            priceDao.restoreObservations(prices.observations)
            reviewDao.restore(reviews)
            if (domainV13.ledgerBooks.isNotEmpty()) ledgerBookDao.insertBooks(domainV13.ledgerBooks)
            if (domainV13.ledgerBookCategories.isNotEmpty()) ledgerBookDao.insertBookCategories(domainV13.ledgerBookCategories)
            if (domainV13.transactionLedgers.isNotEmpty()) ledgerBookDao.bindTransactionLedgers(domainV13.transactionLedgers)
            assetAccountDao.savePreferences(domainV13.assetPreferences ?: com.foldledger.app.core.database.entity.AssetPreferences())
            if (domainV13.assetAccounts.isNotEmpty()) assetAccountDao.insertAccounts(
                domainV13.assetAccounts.map { account ->
                    if (valid.envelope.dbSchemaVersion < 23 && account.pocket?.standalone == true)
                        account.copy(includeInNetWorth = false) else account
                })
            if (domainV13.transactionAssets.isNotEmpty()) assetAccountDao.bindTransactionAssets(domainV13.transactionAssets)
            if (domainV13.savingEntries.isNotEmpty()) assetAccountDao.restoreEntries(domainV13.savingEntries)
            if (domainV13.assetTransfers.isNotEmpty()) assetAccountDao.insertTransfers(domainV13.assetTransfers)
            ClaimRepository(database).restore(receipts?.unpack(domainV13.reimbursement) ?: domainV13.reimbursement)
            if (domainV13.scheduledRules.isNotEmpty()) scheduledTransactionDao.insertRules(domainV13.scheduledRules)
            if (domainV13.scheduledRuns.isNotEmpty()) scheduledTransactionDao.insertRuns(domainV13.scheduledRuns)
            if (moneyFlowBackup.contacts.isNotEmpty()) moneyFlowDao.insertContacts(moneyFlowBackup.contacts)
            if (moneyFlowBackup.projects.isNotEmpty()) moneyFlowDao.insertProjects(moneyFlowBackup.projects)
            if (moneyFlowBackup.items.isNotEmpty()) moneyFlowDao.insertItems(moneyFlowBackup.items)
            if (moneyFlowBackup.settlements.isNotEmpty()) moneyFlowDao.insertSettlements(moneyFlowBackup.settlements)
            if (moneyFlowBackup.allocations.isNotEmpty()) moneyFlowDao.insertAllocations(moneyFlowBackup.allocations)
            if (moneyFlowBackup.titleHistory.isNotEmpty()) moneyFlowDao.insertTitleHistoryAll(moneyFlowBackup.titleHistory)
            path
        }

        // Room is committed at this point. Image files and DataStore do not participate
        // in that transaction, so report partial completion explicitly.
        val missing = mutableListOf<String>()
        try {
            billIcons?.let { store ->
                for ((name, encoded) in payload.billIconImages) {
                    store.restore(name, Base64.getDecoder().decode(encoded))
                }
            }
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: Exception) {
            missing += "账单与账户图标"
        }
        try {
            customImageStore?.let { store ->
                val referenced = subscriptionBackup.subscriptions.asSequence()
                    .filter { SubscriptionIconSource.fromWire(it.iconSourceType) == SubscriptionIconSource.CUSTOM_IMAGE && it.customImageId.isNotBlank() }
                    .map { it.customImageId }
                    .toSet()
                for (img in subscriptionBackup.customImages) {
                    if (img.imageId in referenced) {
                        check(store.saveRawWebpBytes(img.imageId, Base64.getDecoder().decode(img.base64Data)))
                    }
                }
                if (subscriptionBackup.customImages.map { it.imageId }.containsAll(referenced)) {
                    store.pruneUnused(referenced)
                } else missing += "订阅图片"
            }
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: Exception) {
            missing += "订阅图片"
        }
        try {
            moneyFlowImageStore?.let { store ->
                val referenced = (
                    moneyFlowBackup.contacts.map { it.avatarImageId } +
                        moneyFlowBackup.items.map { it.voucherImageId } +
                        moneyFlowBackup.settlements.map { it.voucherImageId }
                    ).filter { it.isNotBlank() }.toSet()
                for (img in moneyFlowBackup.images) {
                    if (img.imageId in referenced) {
                        check(store.saveRawWebpBytes(img.imageId, Base64.getDecoder().decode(img.base64Data)))
                    }
                }
                if (moneyFlowBackup.images.map { it.imageId }.containsAll(referenced)) {
                    store.pruneUnused(referenced)
                } else missing += "款项凭证图片"
            }
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: Exception) {
            missing += "款项凭证图片"
        }
        try {
            preferencesStore.setAutoAccountingEnabled(payload.preferences.isAutoAccountingEnabled)
            preferencesStore.setNavRailSide(payload.preferences.navRailSide)
            preferencesStore.setLivingCostIncludeOneOff(livingCostBackup.includeOneOffInLivingCost)
            preferencesStore.replaceRunwaySettings(runway)
            payload.preferences.budget?.let { preferencesStore.saveBudget(it) }
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: Exception) {
            missing += "偏好设置"
        }

        return RestoreResult(
            restoredTransactions = payload.transactions.size,
            restoredCategories = payload.categories.size,
            restoredImportBatches = payload.importBatches.size,
            restoredNoteStats = payload.noteUsageStats.size,
            safetyBackupFilePath = safetyPath,
            warning = missing.takeIf { it.isNotEmpty() }?.let { "账本已恢复，${it.joinToString("和")}未完全恢复。" }
        )
    }

    suspend fun exportBillsCsvBytes(
        startDate: LocalDate? = null,
        endDate: LocalDate? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Pair<Int, ByteArray> {
        val startEpochMs = startDate?.atStartOfDay(zoneId)?.toInstant()?.toEpochMilli()
        val endEpochMs = endDate?.plusDays(1)?.atStartOfDay(zoneId)?.toInstant()?.toEpochMilli()
        val categories = categoryDao.getAllOnce().associateBy { it.id }
        val rows = transactionDao.getActiveByDateRangeOnce(startEpochMs, endEpochMs)
        val csvBytes = CsvBillExporter.exportToCsvBytes(rows, categories, zoneId)
        return rows.size to csvBytes
    }

    private fun boundedInputStream(input: java.io.InputStream, maxBytes: Int): java.io.InputStream =
        object : java.io.InputStream() {
            private var totalRead = 0

            override fun read(): Int {
                val b = input.read()
                if (b >= 0) {
                    totalRead++
                    require(totalRead <= maxBytes) { "备份解压体积超过安全上限" }
                }
                return b
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val count = input.read(b, off, len)
                if (count > 0) {
                    totalRead += count
                    require(totalRead <= maxBytes) { "备份解压体积超过安全上限" }
                }
                return count
            }
        }

    companion object {
        private const val MAX_DECOMPRESSED_BYTES = 64 * 1024 * 1024
        // Leave room for gzip overhead on a near-limit, incompressible payload.
        internal const val MAX_BACKUP_BYTES = 65L * 1024L * 1024L
        private val CUSTOM_IMAGE_ID_REGEX = Regex("^img_[0-9a-f]{16}$")
        private val MONEY_FLOW_IMAGE_ID_REGEX = Regex("^mf_[0-9a-f]{16}$")
    }

    private fun BackupCategoryRecord.toEntity() = CategoryEntity(
        id = id,
        parentId = parentId,
        type = type,
        name = name,
        iconKey = iconKey,
        colorToken = colorToken,
        sortOrder = sortOrder,
        isArchived = isArchived,
        isSystemDefault = isSystemDefault,
        createdAtEpochMs = createdAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs
    )

    private fun readSubscriptions(payload: BackupPayload): SubscriptionBackup =
        payload.extensions[SubscriptionBackup.KEY]?.let { json.decodeFromString<SubscriptionBackup>(it) }
            ?: SubscriptionBackup()

    private fun readLivingCostBackup(payload: BackupPayload): LivingCostBackup =
        payload.extensions[LivingCostBackup.KEY]?.let { json.decodeFromString<LivingCostBackup>(it) }
            ?: LivingCostBackup()

    private fun readRunway(payload: BackupPayload): RunwaySettings =
        payload.extensions[RUNWAY_BACKUP_KEY]?.let { json.decodeFromString<RunwaySettings>(it) } ?: RunwaySettings()

    private fun readLifecycle(payload: BackupPayload): LifecycleBackup =
        payload.extensions[LifecycleBackup.KEY]?.let { json.decodeFromString<LifecycleBackup>(it) } ?: LifecycleBackup()

    private fun readRefunds(payload: BackupPayload): List<RefundLinkEntity> {
        val entries = payload.extensions[REFUND_BACKUP_KEY]?.let { json.decodeFromString<List<RefundLinkEntity>>(it) }.orEmpty()
        if (entries.isEmpty()) return entries
        val bills = payload.transactions.associateBy { it.id }
        val ids = HashSet<Long>()
        val keys = HashSet<String>()
        val totalBySource = mutableMapOf<Long, java.math.BigInteger>()
        for (entry in entries) {
            require(ids.add(entry.refundId))
            require(entry.requestKey?.let { it.isNotBlank() && keys.add(it) } ?: !entry.createdCredit)
            val refund = requireNotNull(bills[entry.refundId])
            require(refund.type == TransactionType.INCOME && refund.amountMinor > 0L)
            val sourceId = entry.originalId ?: continue
            val original = requireNotNull(bills[sourceId])
            require(sourceId != entry.refundId)
            if (!refund.isDeleted && !original.isDeleted) {
                require(original.type == TransactionType.EXPENSE && original.currencyCode == refund.currencyCode)
                val current = totalBySource.getOrDefault(sourceId, java.math.BigInteger.ZERO) + refund.amountMinor.toBigInteger()
                require(current <= original.amountMinor.toBigInteger())
                totalBySource[sourceId] = current
            }
        }
        return entries
    }

    private fun readTimeProfile(payload: BackupPayload): ConsumptionTimeProfile? =
        payload.extensions[TIME_PROFILE_KEY]?.let { json.decodeFromString<ConsumptionTimeProfile?>(it) }
            ?.also { require(it.isValid()) }

    private fun readPrices(payload: BackupPayload): PriceBackup =
        payload.extensions[PRICE_BACKUP_KEY]?.let { json.decodeFromString<PriceBackup>(it) }?.also { prices ->
            val productIds = HashSet<String>()
            val observationIds = HashSet<Long>()
            val bills = payload.transactions.mapTo(HashSet()) { it.id }
            require(prices.products.all { it.isValid() && productIds.add(it.id) })
            require(prices.observations.all {
                it.billId in bills && observationIds.add(it.billId) && it.productId in productIds && it.amountMinor > 0L && it.quantityMilli > 0L
            })
        } ?: PriceBackup()

    private fun readReviews(payload: BackupPayload): List<ConsumptionReview> =
        payload.extensions[REVIEW_BACKUP_KEY]?.let { json.decodeFromString<List<ConsumptionReview>>(it) }?.also { reviews ->
            val ids = HashSet<Long>()
            val bills = payload.transactions.mapTo(HashSet()) { it.id }
            require(reviews.all { it.isValid() && it.billId in bills && ids.add(it.billId) })
        }.orEmpty()

    private fun readDomainV13(payload: BackupPayload): LedgersAssetsSchedulesBackup =
        payload.extensions[LedgersAssetsSchedulesBackup.KEY]
            ?.let { json.decodeFromString<LedgersAssetsSchedulesBackup>(it) }
            ?: LedgersAssetsSchedulesBackup()

    private fun readMoneyFlow(payload: BackupPayload): MoneyFlowBackup =
        payload.extensions[MoneyFlowBackup.KEY]
            ?.let { json.decodeFromString<MoneyFlowBackup>(it) }
            ?: MoneyFlowBackup()

    private fun validateMoneyFlowBackup(
        backup: MoneyFlowBackup,
        txIds: Set<Long>,
        catIds: Set<Long>,
        assetIds: Set<Long>,
        ledgerIds: Set<Long>
    ): String? {
        val contactIds = HashSet<Long>(backup.contacts.size)
        for (c in backup.contacts) {
            if (c.id <= 0L || c.name.isBlank() || !contactIds.add(c.id)) {
                return "备份款项往来人物存在无效或重复 ID"
            }
        }
        val projectIds = HashSet<Long>(backup.projects.size)
        for (p in backup.projects) {
            if (p.id <= 0L || p.name.isBlank() || p.contactId !in contactIds || !projectIds.add(p.id)) {
                return "备份款项往来项目存在无效或断开的人物关联"
            }
        }
        val itemIds = HashSet<Long>(backup.items.size)
        val notifKeys = HashSet<String>(backup.items.size)
        val itemRequestKeys = HashSet<String>()
        for (item in backup.items) {
            if (item.id <= 0L || item.contactId !in contactIds || item.principalMinor <= 0L ||
                (item.projectId != null && item.projectId !in projectIds) ||
                (item.incomePrimaryCategoryId != null && item.incomePrimaryCategoryId !in catIds) ||
                (item.incomeSubCategoryId != null && item.incomeSubCategoryId !in catIds) ||
                (item.defaultAssetId != null && item.defaultAssetId !in assetIds) ||
                (item.defaultLedgerId != null && item.defaultLedgerId !in ledgerIds) ||
                item.notificationKey.isBlank() || !itemIds.add(item.id) || !notifKeys.add(item.notificationKey) ||
                (!item.requestKey.isNullOrBlank() && !itemRequestKeys.add(item.requestKey))
            ) {
                return "备份款项往来明细存在无效金额、重复标识或断开关联"
            }
        }
        val settlementIds = HashSet<Long>(backup.settlements.size)
        val linkedTxSet = HashSet<Long>()
        val settlementRequestKeys = HashSet<String>()
        for (s in backup.settlements) {
            if (s.id <= 0L || s.contactId !in contactIds || s.amountMinor <= 0L || !settlementIds.add(s.id) ||
                (!s.requestKey.isNullOrBlank() && !settlementRequestKeys.add(s.requestKey))
            ) {
                return "备份款项往来还款/收款记录存在无效值或重复 ID"
            }
            if (s.linkedTransactionId != null && (s.linkedTransactionId !in txIds || !linkedTxSet.add(s.linkedTransactionId))) {
                return "备份款项往来关联的收入账单缺失或重复"
            }
        }
        val allocIds = HashSet<Long>(backup.allocations.size)
        val allocPairs = HashSet<Pair<Long, Long>>(backup.allocations.size)
        for (a in backup.allocations) {
            if (a.id <= 0L || !allocIds.add(a.id) ||
                a.settlementId !in settlementIds || a.itemId !in itemIds || a.amountMinor <= 0L ||
                !allocPairs.add(a.settlementId to a.itemId)
            ) {
                return "备份款项往来分配记录存在无效金额或断开关联"
            }
        }
        val imgIds = HashSet<String>(backup.images.size)
        for (img in backup.images) {
            if (!MONEY_FLOW_IMAGE_ID_REGEX.matches(img.imageId) || !imgIds.add(img.imageId)) {
                return "备份款项往来凭证图片标识无效或重复"
            }
            val decoded = runCatching { Base64.getDecoder().decode(img.base64Data) }.getOrNull()
                ?: return "备份款项往来凭证图片数据损坏"
            if (decoded.isEmpty() || decoded.size > MoneyFlowImageStore.MAX_IMAGE_BYTES) {
                return "备份款项往来凭证图片体积超出限制"
            }
        }
        return null
    }

    private fun validSubscriptionDate(epochDay: Long): Boolean =
        runCatching { LocalDate.ofEpochDay(epochDay).year in 1900..2200 }.getOrDefault(false)

    private data class SnapshotData(
        val categories: List<CategoryEntity>,
        val transactions: List<TransactionEntity>,
        val noteStats: List<NoteUsageStatEntity>,
        val batches: List<ImportBatchEntity>,
        val pendingRecords: List<PendingAutoRecordEntity>,
        val subscriptionBackup: SubscriptionBackup,
        val iconRules: List<com.foldledger.app.core.database.MerchantIconRule>,
        val billImages: Map<String, String>,
        val livingCostBackup: LivingCostBackup = LivingCostBackup(),
        val lifecycleBackup: LifecycleBackup = LifecycleBackup(),
        val refunds: List<RefundLinkEntity> = emptyList(),
        val timeProfile: ConsumptionTimeProfile? = null,
        val prices: PriceBackup = PriceBackup(),
        val reviews: List<ConsumptionReview> = emptyList(),
        val domainV13: LedgersAssetsSchedulesBackup = LedgersAssetsSchedulesBackup(),
        val moneyFlowBackup: MoneyFlowBackup = MoneyFlowBackup()
    )
}
