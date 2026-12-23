package com.foldledger.app.core.data.autoaccounting

import com.foldledger.app.core.data.assets.pocketReceipt

import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.model.PendingAutoRecordStatus
import com.foldledger.app.core.model.TransactionType

/** Room serializes decisions across services, including after a process restart. */
internal class PaymentRecognitionEngine(
    private val db: FoldLedgerDatabase,
    private val clock: () -> Long,
    private val recommend: suspend (ParsedPaymentSignal) -> Pair<Long?, Long?>
) {
    private val rows = db.pendingAutoRecordDao()
    enum class Reason(val label: String) {
        INVALID("不符合记账规则"), EVENT("重复事件"), MATCH("同一交易 · 已关联"),
        NEW("独立候选"), REVIEW("疑似重复 · 等待核对")
    }
    data class Decision(val reason: Reason, val row: PendingAutoRecordEntity? = null) {
        val summary get() = reason.label + when {
            row == null -> ""
            row.possibleId != null -> " · 相似记录 ${row.possibleCount} 条"
            row.tradeKey != null -> " · 有平台单号"
            row.sessionKey != null -> " · 有支付会话"
            else -> " · 通知"
        }
    }

    suspend fun accept(signal: ParsedPaymentSignal): Decision = db.withTransaction {
        val s = if (com.foldledger.app.core.data.TransactionIconMatcher.isChannel(signal.merchant))
            signal.copy(merchant = null, paymentChannel = signal.paymentChannel ?: signal.merchant)
        else signal
        val source = PaymentSource.fromPackage(s.sourcePackage)
        if (source == null || !validPaymentDirection(s.sourcePackage,s.ruleId,s.amountMinor,s.detectedType) || s.dedupKey.isBlank() ||
            s.amountMinor < 0 || (s.amountMinor == 0L && !s.manualAmount)
        ) return@withTransaction Decision(Reason.INVALID)

        val receipt = listOfNotNull(s.merchant, s.product, s.paymentChannel).joinToString(" ")
        if (s.detectedType == TransactionType.EXPENSE &&
            com.foldledger.app.core.data.assets.AssetAccountRepository(db, clock)
                .pocketReceipt(receipt, s.capturedAtEpochMs, s.amountMinor)) return@withTransaction Decision(Reason.MATCH)

        // TransactionType is the ledger direction. PaymentKind is only a classifier hint:
        // a bank/merchant notice may label the same transfer as a purchase.
        val scope = "${s.detectedType}:${s.accountKey.orEmpty()}"
        // Only a labelled Idle Fish order ID is shared by the seller and wallet notifications.
        val tradeSource = if (s.ruleId == IncomeNotice.SALE) PaymentSource.MERCHANT_APP else source
        val trade = s.reference?.let { PaymentReceiptRules.identityKey(tradeSource, "trade:$scope:$it") }
        val event = PaymentReceiptRules.identityKey(source, "event:$scope:${s.dedupKey}:${trade.orEmpty()}")
        val session = s.sessionKey?.let { PaymentReceiptRules.identityKey(source, "flow:$it") }
        val sameTrade = trade?.let { rows.byTrade(it) }
        val sameSession = session?.let { rows.bySession(it) }.orEmpty().filter {
            it.detectedType == s.detectedType && it.accountKey == s.accountKey && (trade == null || it.tradeKey == null || it.tradeKey == trade)
        }
        val match = sameTrade ?: sameSession.singleOrNull()
        if (match != null) {
            // A late strong reference can complete a session, including a resolved tombstone.
            // Never overwrite an edit, reopen a resolved record or present a second window.
            val pending = match.status == PendingAutoRecordStatus.PENDING
            val filled = pending && match.amountMinor == 0L && s.amountMinor > 0
            val merged = match.copy(
                tradeKey = match.tradeKey ?: trade,
                sessionKey = match.sessionKey ?: session,
                amountMinor = if (filled) s.amountMinor else match.amountMinor,
                originalMinor = if (filled) s.amountMinor else match.originalMinor,
                paymentChannel = match.paymentChannel ?: s.paymentChannel,
                merchant = if (pending) match.merchant ?: s.merchant else match.merchant
            )
            if (merged != match) rows.updateEvidence(merged)
            return@withTransaction Decision(if (sameTrade != null) Reason.MATCH else Reason.EVENT)
        }
        if (sameSession.isNotEmpty() || rows.containsKey(event) || db.transactionDao().hasAutomaticPayment(event) ||
            rows.containsKey(s.dedupKey) || db.transactionDao().hasAutomaticPayment(s.dedupKey) ||
            (s.reference != null && rows.containsKey(s.reference))
        ) return@withTransaction Decision(Reason.EVENT)

        val time = s.capturedAtEpochMs
        val nearby = rows.candidates(time - SEARCH_MS, time + SEARCH_MS)
        val possible = nearby.filter { compatible(it, s, trade) }
        // 银行卡动账与电商回执是同一笔交易的两半证据：商户 App 给出“买了什么”（店铺/商品），
        // 银行通知给出“哪张卡付的”。只有同额、10 分钟窗内、且候选唯一时才融合为一条记录；
        // 有多个候选时仍走下面的“疑似重复 · 等待核对”，绝不按时间远近猜测归属。
        val bankPkg = PaymentSource.BANK_CARD.packageName
        val merchantPkg = PaymentSource.MERCHANT_APP.packageName
        if (s.detectedType == TransactionType.EXPENSE && s.sourcePackage == bankPkg && s.merchant == null) {
            val target = possible.singleOrNull {
                it.sourcePackage == merchantPkg && it.status == PendingAutoRecordStatus.PENDING &&
                    it.linkedId == null && it.merchant != null
            }
            if (target != null) {
                val merged = target.copy(
                    paymentChannel = target.paymentChannel ?: s.paymentChannel,
                    viaPackage = target.viaPackage ?: s.viaPackage,
                    updatedAtEpochMs = clock()
                )
                if (merged != target) rows.updateEvidence(merged)
                return@withTransaction Decision(Reason.MATCH, merged)
            }
        }
        if (s.detectedType == TransactionType.EXPENSE && s.sourcePackage == merchantPkg && s.merchant != null) {
            val target = possible.singleOrNull {
                it.sourcePackage == bankPkg && it.status == PendingAutoRecordStatus.PENDING &&
                    it.linkedId == null && it.merchant == null && it.possibleId == null
            }
            if (target != null) {
                val (primary, child) = recommend(s)
                val note = s.product?.let { listOfNotNull(it, s.merchant).distinct().joinToString(" · ").take(80) }.orEmpty()
                val merged = target.copy(
                    merchant = s.merchant,
                    paymentChannel = s.paymentChannel ?: target.paymentChannel,
                    suggestedNote = note.ifEmpty { target.suggestedNote },
                    suggestedPrimaryCategoryId = primary ?: target.suggestedPrimaryCategoryId,
                    suggestedSubCategoryId = if (primary != null) child else target.suggestedSubCategoryId,
                    updatedAtEpochMs = clock()
                )
                if (merged != target) rows.updateEvidence(merged)
                return@withTransaction Decision(Reason.MATCH, merged)
            }
        }
        // A display reference is not an association. Never allocate one of several payments by proximity.
        val previous = possible.firstOrNull { it.status == PendingAutoRecordStatus.CONFIRMED }
            ?: possible.firstOrNull { it.status == PendingAutoRecordStatus.PENDING } ?: possible.firstOrNull()
        val (primary, child) = recommend(s)
        val row = PendingAutoRecordEntity(
            sourcePackage = s.sourcePackage, ruleId = s.ruleId, detectedType = s.detectedType,
            amountMinor = s.amountMinor, originalMinor = s.amountMinor, merchant = s.merchant, paymentChannel = s.paymentChannel,
            suggestedNote = s.product?.let { listOfNotNull(it, s.merchant).distinct().joinToString(" · ").take(80) }.orEmpty(),
            suggestedPrimaryCategoryId = primary, suggestedSubCategoryId = child,
            dedupKey = event, tradeKey = trade, sessionKey = session, accountKey = s.accountKey,
            viaPackage = s.viaPackage, possibleId = previous?.id,
            possibleCount = possible.size.toLong(), detectedAtEpochMs = time, updatedAtEpochMs = clock()
        )
        Decision(if (previous == null) Reason.NEW else Reason.REVIEW, row.copy(id = rows.insert(row)))
    }

    private fun compatible(row: PendingAutoRecordEntity, s: ParsedPaymentSignal, trade: String?): Boolean {
        if (row.detectedType != s.detectedType || row.linkedId != null) return false
        val oldAmount = row.originalMinor?.takeIf { it > 0 } ?: row.amountMinor
        if (oldAmount != 0L && s.amountMinor != 0L && oldAmount != s.amountMinor) return false
        val bank = PaymentSource.BANK_CARD.packageName
        if (row.sourcePackage != s.sourcePackage) {
            if (PaymentSource.MERCHANT_APP.packageName in listOf(row.sourcePackage, s.sourcePackage)) return true
            if (bank !in listOf(row.sourcePackage, s.sourcePackage)) return false
            if (row.viaPackage != null && row.viaPackage != s.sourcePackage) return false
            if (s.viaPackage != null && s.viaPackage != row.sourcePackage) return false
            return true
        }
        if (row.accountKey != null && s.accountKey != null && row.accountKey != s.accountKey) return false
        if (trade != null && row.tradeKey != null) return false
        if (row.sourcePackage == bank) {
            if (row.viaPackage != null && s.viaPackage != null && row.viaPackage != s.viaPackage) return false
            val left = (row.paymentChannel ?: row.merchant)?.let { tail.find(it)?.value }
            val right = (s.paymentChannel ?: s.merchant)?.let { tail.find(it)?.value }
            return left == null || right == null || left == right
        }
        if (s.verifiedFlow && s.sessionKey != null && row.sessionKey != null &&
            "notice" !in row.ruleId && "notice" !in s.ruleId) return false
        return compatiblePayment(row.ruleId, row.merchant, s.ruleId, s.merchant)
    }

    /** Only a user's explicit same-payment choice can link weak evidence. */
    suspend fun linkIfUnique(row: PendingAutoRecordEntity) {
        val id = row.possibleId ?: return
        if (row.possibleCount != 1L) return
        val target = rows.getById(id) ?: return
        if (target.detectedType != row.detectedType || target.status == PendingAutoRecordStatus.DISMISSED) return
        if (rows.alreadyLinked(id, row.ruleId)) return
        rows.updateEvidence(row.copy(linkedId = id))
        if (target.status == PendingAutoRecordStatus.PENDING && target.amountMinor == 0L && row.amountMinor > 0) {
            rows.updateEvidence(target.copy(amountMinor = row.amountMinor))
        }
    }

    private companion object {
        const val SEARCH_MS = 10 * 60_000L
        val tail = Regex("尾号[0-9]{4}")
    }
}

private val genericParties = setOf("微信转账", "支付宝转账", "微信红包", "支付宝红包", "支付宝", "微信支付")

internal fun compatiblePayment(firstRule: String, first: String?, secondRule: String, second: String?): Boolean {
    val a = PaymentKind.fromRule(firstRule)
    val b = PaymentKind.fromRule(secondRule)
    val left = first?.takeUnless { it in genericParties }
    val right = second?.takeUnless { it in genericParties }
    if (a != b && (PaymentKind.RED_PACKET in listOf(a, b) ||
            (if (a == PaymentKind.MERCHANT) left else right) != null && left != right)) return false
    return left == null || right == null ||
        PaymentReceiptRules.merchantKey(left) == PaymentReceiptRules.merchantKey(right)
}
