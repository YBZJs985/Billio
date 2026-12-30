package com.foldledger.app.core.data.autoaccounting

import com.foldledger.app.core.data.assets.canMatchPayments

import androidx.room.withTransaction
import com.foldledger.app.core.data.TransactionIconMatcher
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.AssetAccountKind
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.database.entity.TransactionAssetEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.PendingAutoRecordStatus
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal data class PaymentClaim(val projectId: Long?, val newProject: String?, val categoryId: Long)

internal data class PaymentDraft(
    val note: String,
    val primaryId: Long?,
    val childId: Long?,
    val amountMinor: Long? = null
) {
    constructor(row: PendingAutoRecordEntity) : this(
        if (row.sourcePackage == PaymentSource.BANK_CARD.packageName) {
            row.suggestedNote.ifEmpty { row.displayName ?: row.merchant?.takeUnless(TransactionIconMatcher::isChannel).orEmpty() }
        } else {
            row.suggestedNote.ifEmpty { row.displayName ?: row.merchant.orEmpty() }
        },
        row.suggestedPrimaryCategoryId, row.suggestedSubCategoryId,
        row.amountMinor.takeIf { it > 0 }
    )
}

// saveDraft sets displayName to the empty string, even when the note was cleared.
// Apply this preference only on the first interactive opening, never on a silent save.
internal fun PendingAutoRecordEntity.prefersDining(): Boolean =
    displayName == null && detectedType == TransactionType.EXPENSE &&
        PaymentKind.fromRule(ruleId) == PaymentKind.MERCHANT &&
        merchant?.filterNot(Char::isWhitespace) in setOf("京东", "京东商城", "京东支付", "京东外卖", "京东自营")

internal fun PaymentDraft.diningDefault(categories: List<CategoryEntity>): PaymentDraft {
    val dining = categories.firstOrNull {
        it.type == TransactionType.EXPENSE && !it.isArchived && it.parentId == null && it.name.trim() == "餐饮"
    } ?: return this
    return copy(primaryId = dining.id, childId = childId.takeIf { primaryId == dining.id })
}

/** 无感入账后用于悬浮结果条的本地摘要，不包含付款原文。 */
internal data class AutoAccountingReceipt(
    val transactionId: Long,
    val amountMinor: Long,
    val primaryName: String,
    val secondaryName: String?,
    val note: String,
    val sourcePackage: String,
    val iconKey: String,
    val type: TransactionType = TransactionType.EXPENSE,
    val displayIcon: com.foldledger.app.core.data.DisplayIcon? = null
) {
    val category get() = listOfNotNull(primaryName, secondaryName).joinToString(" · ")
    val detail get() = note.takeIf { it.isNotBlank() && it != "自动记账" } ?: category
}

internal class AutoAccountingRepository(
    private val db: FoldLedgerDatabase,
    private val ledger: LocalLedgerRepository,
    private val clock: () -> Long = System::currentTimeMillis
) : AutoAccountingBridge {
    private val pending = db.pendingAutoRecordDao()
    private val categories = db.categoryDao()
    private val transactions = db.transactionDao()
    val queue = pending.observeByStatus(PendingAutoRecordStatus.PENDING)
    val inboxCategories = categories.observeAllActive()
    private val incomeCategories = inboxCategories.map { list -> list.filter { it.type == TransactionType.INCOME } }
    fun categoriesFor(record: PendingAutoRecordEntity) =
        if (record.detectedType == TransactionType.INCOME) incomeCategories else expenseCategories

    val expenseCategories = inboxCategories.map { list -> list.filter { it.type == TransactionType.EXPENSE } }

    override suspend fun submitSignal(signal: ParsedPaymentSignal): Boolean = enqueue(signal) != null

    private val engine = PaymentRecognitionEngine(db, clock, ::recommend)
    suspend fun recognize(signal: ParsedPaymentSignal): PaymentRecognitionEngine.Decision {
        // A short SQLite lock must not consume the receipt. Never retry an already committed save.
        for (attempt in 1..2) {
            try { return engine.accept(signal) }
            catch (locked: android.database.sqlite.SQLiteDatabaseLockedException) {
                kotlinx.coroutines.delay(80L * attempt)
            }
        }
        return engine.accept(signal)
    }

    // Shared across service instances. Persisting later payments does not wait for this lock.
    private val presentation = Mutex()
    suspend fun present(id: Long, showUntilClosed: suspend (PendingAutoRecordEntity) -> Unit) {
        presentation.withLock { pendingRow(id)?.let { showUntilClosed(it) } }
    }

    fun observeRow(id: Long) = pending.observeRow(id)
    suspend fun enqueue(signal: ParsedPaymentSignal) = recognize(signal).row

    data class Comparison(val amount: Long, val party: String?, val state: String, val differenceMs: Long)

    suspend fun comparison(row: PendingAutoRecordEntity): Comparison? = db.withTransaction {
        val previous = row.possibleId?.let { pending.getById(it) } ?: return@withTransaction null
        val bill = previous.confirmedTransactionId?.let { transactions.getById(it) }
        val state = when (previous.status) {
            PendingAutoRecordStatus.PENDING -> "待确认"
            PendingAutoRecordStatus.DUPLICATE_SKIPPED, PendingAutoRecordStatus.DISMISSED -> "已忽略"
            PendingAutoRecordStatus.CONFIRMED -> if (bill == null || bill.isDeleted) "已删除" else "已记账"
        }
        Comparison(bill?.amountMinor ?: previous.amountMinor, bill?.merchant ?: previous.merchant,
            state, kotlin.math.abs(previous.detectedAtEpochMs - row.detectedAtEpochMs))
    }

    suspend fun pendingRow(id: Long) =
        pending.getById(id)?.takeIf { it.status == PendingAutoRecordStatus.PENDING }

    /** 诊断用：把待确认记录上的分类建议 ID 还原成“一级·二级”名称（找不到时返回固定词）。 */
    suspend fun categoryLabel(row: PendingAutoRecordEntity): String {
        val all = categories.getAllActiveOnce()
        val primary = all.firstOrNull { it.id == row.suggestedPrimaryCategoryId }?.name
        val child = all.firstOrNull { it.id == row.suggestedSubCategoryId }?.name
        return listOfNotNull(primary, child).joinToString("·").ifEmpty { "未建议" }
    }

    suspend fun save(id: Long, draft: PaymentDraft) {
        val amount = draft.amountMinor?.takeIf { it > 0 }
        pending.saveDraft(id, draft.note.take(80), draft.primaryId, draft.childId, amount)
    }

    suspend fun confirm(id: Long, draft: PaymentDraft, asNew: Boolean = false,
                        claim: PaymentClaim? = null): Boolean = db.withTransaction {
        val record = pending.getById(id)?.takeIf { it.status == PendingAutoRecordStatus.PENDING }
            ?: return@withTransaction false
        if (record.possibleId != null && !asNew) return@withTransaction false
        if (claim != null && record.detectedType != TransactionType.EXPENSE) return@withTransaction false
        val saved = confirmLocked(record, draft, clock()) ?: return@withTransaction false
        if (claim != null) {
            val claims = com.foldledger.app.core.reimbursement.ClaimRepository(db, clock)
            val project = claim.newProject?.let {
                claims.project(com.foldledger.app.core.reimbursement.ClaimProject(name = it))
            } ?: claim.projectId
            claims.mark(listOf(saved.first), project, claim.categoryId, note = draft.note.trim().take(80))
        }
        true
    }

    /**
     * 无感模式专用：只在已有有效金额和可用分类时直接入账。
     * 返回 null 表示应由调用方回退到确认弹窗，不得写半条账单。
     */
    suspend fun confirmSilently(id: Long): AutoAccountingReceipt? = db.withTransaction {
        val record = pending.getById(id)?.takeIf { it.status == PendingAutoRecordStatus.PENDING }
            ?: return@withTransaction null
        if ((record.sourcePackage == PaymentSource.MERCHANT_APP.packageName && record.paymentChannel == null) || record.possibleId != null || record.amountMinor <= 0L) return@withTransaction null
        if (record.ruleId in setOf(AlipayFamily.REVIEW, AlipayFamily.SCREEN) ||
            (record.ruleId != AlipayFamily.PAYER && AlipayFamily.contains(record.paymentChannel))) return@withTransaction null
        // A transfer may be between one's own accounts. Marketplace settlements may have a second notice.
        if (record.ruleId in setOf(IncomeNotice.BANK, IncomeNotice.WALLET, IncomeNotice.SALE)) return@withTransaction null
        val all = categories.getAllActiveOnce()
        val initial = PaymentDraft(record)
        val primary = validCategory(initial.primaryId, null, record.detectedType)
            ?: (if (record.detectedType == TransactionType.INCOME) incomeCategory(all, record.ruleId)?.first
                else PaymentCategoryClassifier.fallbackPrimary(all))
            ?: return@withTransaction null
        val child = validCategory(initial.childId, primary.id, record.detectedType)
        val note = initial.note.ifBlank {
            if (record.sourcePackage == PaymentSource.BANK_CARD.packageName) {
                record.merchant?.takeUnless(TransactionIconMatcher::isChannel).orEmpty()
            } else record.merchant ?: "自动记账"
        }.take(80)
        val draft = initial.copy(note = note, primaryId = primary.id, childId = child?.id)
        val confirmed = confirmLocked(record, draft, clock()) ?: return@withTransaction null
        AutoAccountingReceipt(
            transactionId = confirmed.first,
            amountMinor = confirmed.second,
            primaryName = primary.name,
            secondaryName = child?.name,
            note = note,
            sourcePackage = record.sourcePackage,
            displayIcon = transactions.getById(confirmed.first)?.let {
                com.foldledger.app.core.data.DisplayIcon.from(it.customIconType, it.customIconValue)
            },
            iconKey = primary.iconKey, type = record.detectedType
        )
    }

    /** Must run inside a Room transaction. Returns transaction id and confirmed amount. */
    private suspend fun confirmLocked(record: PendingAutoRecordEntity, draft: PaymentDraft, now: Long): Pair<Long, Long>? {
        if (PaymentSource.fromPackage(record.sourcePackage) == null ||
            !validPaymentDirection(record.sourcePackage,record.ruleId,record.amountMinor,record.detectedType)
        ) return null
        val amount = draft.amountMinor ?: record.amountMinor
        if (amount <= 0L) return null
        val primary = validCategory(draft.primaryId, null, record.detectedType) ?: return null
        val child = validCategory(draft.childId, primary.id, record.detectedType)
        if (draft.childId != null && child == null) return null
        val note = draft.note.trim().take(80)
        val merchant = record.merchant?.takeUnless(TransactionIconMatcher::isChannel)
        val channel = record.paymentChannel ?: record.merchant?.takeIf(TransactionIconMatcher::isChannel)
        val icon = TransactionIconMatcher.resolve(db, merchant, note, null, now)
        val confirmed = transactions.insert(
            TransactionEntity(
                type = record.detectedType, amountMinor = amount,
                occurredAtEpochMs = record.detectedAtEpochMs, primaryCategoryId = primary.id,
                subCategoryId = child?.id, note = note, merchant = merchant,
                customIconType = icon?.type, customIconValue = icon?.value,
                source = TransactionSource.AUTO_ACCESSIBILITY, dedupFingerprint = record.dedupKey,
                extraMetadataJson = buildJsonObject {
                    put("autoAccountingSource", record.sourcePackage)
                    put("recognizedMerchant", merchant)
                    if (channel != null) put("paymentChannel", channel)
                }.toString(),
                createdAtEpochMs = now, updatedAtEpochMs = now
            )
        )
        if (note.isNotEmpty()) ledger.upsertNoteUsage(child?.id ?: primary.id, note, now)
        val matchedAssetKind = when (PaymentSource.fromPackage(record.sourcePackage)) {
            PaymentSource.WECHAT -> AssetAccountKind.WECHAT
            PaymentSource.ALIPAY -> AssetAccountKind.ALIPAY
            PaymentSource.BANK_CARD -> AssetAccountKind.BANK_CARD
            PaymentSource.MERCHANT_APP, PaymentSource.CREDIT_NOTICE -> null
            null -> null
        }
        val accounts = db.assetAccountDao().getAllAccountsOnce().filter { it.canMatchPayments() && it.pocket == null }
        val matches = com.foldledger.app.core.data.assets.matchingAccounts(accounts, channel.orEmpty())
        val matched = when {
            AlipayFamily.contains(channel) || record.ruleId in setOf(AlipayFamily.REVIEW, AlipayFamily.SCREEN) -> null
            matches.isNotEmpty() -> matches.singleOrNull()
            channel != null && Regex("尾号|银行|储蓄卡|信用卡|花呗|白条|月付|分付|唯品花|任性付|拿去花|分期乐").containsMatchIn(channel) -> null
            else -> accounts.singleOrNull { it.kindType == matchedAssetKind }
        }
        matched?.let { db.assetAccountDao().bindTransactionAsset(TransactionAssetEntity(confirmed, it.id)) }
        save(record.id, draft.copy(amountMinor = amount))
        pending.markResolved(record.id, PendingAutoRecordStatus.CONFIRMED, confirmed, now)
        return confirmed to amount
    }

    suspend fun ignore(id: Long): Boolean = db.withTransaction {
        val record = pending.getById(id) ?: return@withTransaction false
        if (record.status != PendingAutoRecordStatus.PENDING) return@withTransaction false
        // Only the detail action explicitly says two payments are the same.
        engine.linkIfUnique(record)
        pending.markResolved(record.id, PendingAutoRecordStatus.DISMISSED, null, clock())
        true
    }

    data class IgnoredPayments(val rows: List<PendingAutoRecordEntity>, val resolvedAt: Long)

    // Both list actions are reversible. Never merge a suspected duplicate without explicit review.
    suspend fun ignoreFromInbox(snapshot: List<PendingAutoRecordEntity>): IgnoredPayments = db.withTransaction {
        val resolvedAt = clock()
        val changed = snapshot.filter { row ->
            if (row.status != PendingAutoRecordStatus.PENDING || pending.getById(row.id) != row) false
            else {
                pending.markResolved(row.id, PendingAutoRecordStatus.DISMISSED, null, resolvedAt)
                true
            }
        }
        IgnoredPayments(changed, resolvedAt)
    }

    suspend fun undoIgnore(change: IgnoredPayments): Int = db.withTransaction {
        var restored = 0
        for (row in change.rows) {
            val expected = row.copy(status = PendingAutoRecordStatus.DISMISSED,
                confirmedTransactionId = null, updatedAtEpochMs = change.resolvedAt)
            if (pending.getById(row.id) != expected) continue
            pending.updateEvidence(row)
            restored++
        }
        restored
    }

    private fun incomeCategory(all: List<CategoryEntity>, rule: String): Pair<CategoryEntity,Long?>? {
        val income = all.filter { it.type == TransactionType.INCOME && !it.isArchived }
        val labels = when (rule) {
            IncomeNotice.SALARY -> listOf("工资", "薪资", "工资薪金")
            IncomeNotice.INTEREST -> listOf("利息", "结息")
            IncomeNotice.SALE -> listOf("二手", "闲置", "闲鱼")
            IncomeNotice.COLLECTION -> listOf("经营收入", "收款")
            IncomeNotice.WALLET, IncomeNotice.BANK -> emptyList()
            else -> listOf("红包", "礼金", "人情", "人情往来")
        }
        for (name in labels + listOf("其他", "其他收入")) {
            val hit = income.firstOrNull { it.name == name } ?: continue
            if (hit.parentId == null) return hit to null
            val parent = income.firstOrNull { it.id == hit.parentId && it.parentId == null } ?: continue
            return parent to hit.id
        }
        return null
    }

    private suspend fun recommend(signal: ParsedPaymentSignal): Pair<Long?, Long?> {
        if (signal.detectedType == TransactionType.INCOME) {
            val choice = incomeCategory(categories.getAllActiveOnce(), signal.ruleId)
            return choice?.first?.id to choice?.second
        }
        val merchant = signal.merchant
        if (signal.product != null) {
            // 消费内容（店铺/商品，如“袁记云饺(万象城店)”）比平台品牌更能说明钱花在哪：
            // 只把内容交给分类器，避免“京东”三字把餐饮消费带偏成购物。
            val categoriesNow = categories.getAllActiveOnce()
            val match = PaymentCategoryClassifier.suggest(categoriesNow, null, signal.paymentKind(), signal.product)
            if (match.primaryId != null) return match.primaryId to match.childId
        }
        // 银行卡渠道不参与商户历史分类，兼容旧待确认记录中的发卡行与尾号。
        if (signal.sourcePackage != PaymentSource.BANK_CARD.packageName &&
            merchant != null && signal.paymentKind() == PaymentKind.MERCHANT
        ) {
            val key = PaymentReceiptRules.merchantKey(merchant)
            val history = pending.recentMerchantHistory(signal.sourcePackage)
            for (record in history) {
                if (PaymentKind.fromRule(record.ruleId) != PaymentKind.MERCHANT) continue
                if (record.merchant?.let(PaymentReceiptRules::merchantKey) != key) continue
                val tx = record.confirmedTransactionId?.let { transactions.getById(it) } ?: continue
                val primary = validCategory(tx.primaryCategoryId, null) ?: continue
                return primary.id to validCategory(tx.subCategoryId, primary.id)?.id
            }
        }
        val choice = PaymentCategoryClassifier.suggest(
            categories.getAllActiveOnce(), merchant, signal.paymentKind(), merchant.orEmpty()
        )
        return choice.primaryId to choice.childId
    }

    private suspend fun validCategory(id: Long?, parent: Long?, type: TransactionType = TransactionType.EXPENSE): CategoryEntity? =
        id?.let { categories.getById(it) }?.takeIf {
            !it.isArchived && it.type == type && it.parentId == parent
        }
}
