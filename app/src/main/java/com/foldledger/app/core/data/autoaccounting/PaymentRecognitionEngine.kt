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
            val newMerchant = if (pending) match.merchant ?: s.merchant else match.merchant
            val noteFromSignal = s.product?.let { listOfNotNull(it, newMerchant).distinct().joinToString(" · ").take(80) }.orEmpty()
            val newNote = if (pending && match.suggestedNote.isBlank() && noteFromSignal.isNotBlank()) noteFromSignal else match.suggestedNote
            val enrichedMerchant = pending && match.merchant == null && newMerchant != null
            val (recPrimary, recChild) = if (enrichedMerchant || (pending && match.suggestedNote.isBlank() && noteFromSignal.isNotBlank())) {
                recommend(s.copy(merchant = newMerchant))
            } else null to null
            val merged = match.copy(
                tradeKey = match.tradeKey ?: trade,
                sessionKey = match.sessionKey ?: session,
                amountMinor = if (filled) s.amountMinor else match.amountMinor,
                originalMinor = if (filled) s.amountMinor else match.originalMinor,
                paymentChannel = match.paymentChannel ?: s.paymentChannel,
                merchant = newMerchant,
                suggestedNote = newNote,
                suggestedPrimaryCategoryId = recPrimary ?: match.suggestedPrimaryCategoryId,
                suggestedSubCategoryId = if (recPrimary != null) recChild else match.suggestedSubCategoryId,
                updatedAtEpochMs = if (enrichedMerchant || filled) clock() else match.updatedAtEpochMs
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
        val exactAmountPossible = possible.filter { sameExactAmount(it, s) }
        // 杭州市民卡/地铁公交跨渠道同额回执（如市民卡/NFC 与支付宝/微信/银行卡免密通知并发）120 秒内自动去重归并，
        // 防止重复无感入账或二次弹出“疑似重复”打扰；同渠道连续刷两次（如替家人刷一次）不误吞。
        if (TransitAutoDebit.isHangzhouTransitSignal(s)) {
            val transitDuplicate = nearby.firstOrNull { row ->
                row.linkedId == null &&
                    row.status != PendingAutoRecordStatus.DISMISSED &&
                    row.status != PendingAutoRecordStatus.DUPLICATE_SKIPPED &&
                    kotlin.math.abs(row.detectedAtEpochMs - time) <= TRANSIT_CROSS_CHANNEL_MS &&
                    sameExactAmount(row, s) &&
                    TransitAutoDebit.isHangzhouTransitRecord(row) &&
                    (row.sourcePackage != s.sourcePackage ||
                        row.ruleId.startsWith("transit-") != s.ruleId.startsWith("transit-"))
            }
            if (transitDuplicate != null) {
                if (transitDuplicate.status == PendingAutoRecordStatus.PENDING) {
                    val merged = transitDuplicate.copy(
                        merchant = transitDuplicate.merchant ?: s.merchant,
                        paymentChannel = transitDuplicate.paymentChannel ?: s.paymentChannel,
                        viaPackage = transitDuplicate.viaPackage ?: s.viaPackage,
                        tradeKey = transitDuplicate.tradeKey ?: trade,
                        updatedAtEpochMs = clock()
                    )
                    if (merged != transitDuplicate) rows.updateEvidence(merged)
                    return@withTransaction Decision(Reason.MATCH, merged)
                }
                return@withTransaction Decision(Reason.MATCH)
            }
        }
        // 银行卡/微信/支付宝动账与电商回执是同一笔交易的两半证据：
        // 1) 同额 10 分钟窗唯一候选自动融合（补齐商户、商品、支付渠道与推荐分类）；
        // 2) 30 秒内跨渠道层级小额随机立减（上游订单价 > 下游实付价，差额 0.01~5.00 元且 <30%）自动合并为下游实付。
        val bankPkg = PaymentSource.BANK_CARD.packageName
        val merchantPkg = PaymentSource.MERCHANT_APP.packageName
        val walletPkgs = setOf(PaymentSource.WECHAT.packageName, PaymentSource.ALIPAY.packageName)
        if (s.detectedType == TransactionType.EXPENSE && s.sourcePackage == bankPkg && s.merchant == null) {
            val target = exactAmountPossible.singleOrNull {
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
            // 电商回执后到：可融合进银行卡、微信或支付宝的唯一待确认记录，补全店铺/商品名与分类。
            val target = exactAmountPossible.singleOrNull {
                (it.sourcePackage == bankPkg || it.sourcePackage in walletPkgs) &&
                    it.status == PendingAutoRecordStatus.PENDING &&
                    it.linkedId == null && it.possibleId == null &&
                    (it.merchant == null || it.suggestedNote.isBlank())
            }
            if (target != null) {
                val (primary, child) = recommend(s)
                val note = s.product?.let { listOfNotNull(it, s.merchant).distinct().joinToString(" · ").take(80) }
                    ?: s.merchant
                val merged = target.copy(
                    merchant = target.merchant ?: s.merchant,
                    paymentChannel = target.paymentChannel ?: s.paymentChannel,
                    suggestedNote = if (target.suggestedNote.isBlank()) note else target.suggestedNote,
                    suggestedPrimaryCategoryId = primary ?: target.suggestedPrimaryCategoryId,
                    suggestedSubCategoryId = if (primary != null) child else target.suggestedSubCategoryId,
                    updatedAtEpochMs = clock()
                )
                if (merged != target) rows.updateEvidence(merged)
                return@withTransaction Decision(Reason.MATCH, merged)
            }
        }
        // 同渠道（微信/支付宝）通知与屏幕页互补：双方已有相同正金额、原待确认记录缺商户而新信号带商户/商品时原地融合补全。
        if (s.detectedType == TransactionType.EXPENSE && s.sourcePackage in walletPkgs && s.amountMinor > 0L) {
            val sameChannelTarget = exactAmountPossible.singleOrNull {
                it.sourcePackage == s.sourcePackage && it.status == PendingAutoRecordStatus.PENDING &&
                    it.linkedId == null && it.possibleId == null &&
                    it.amountMinor > 0L && it.amountMinor == s.amountMinor &&
                    it.merchant == null && (s.merchant != null || s.product != null)
            }
            if (sameChannelTarget != null) {
                val newMerchant = sameChannelTarget.merchant ?: s.merchant
                val noteFromSignal = s.product?.let { listOfNotNull(it, newMerchant).distinct().joinToString(" · ").take(80) }.orEmpty()
                val shouldReclassify = sameChannelTarget.merchant == null && newMerchant != null
                val (primary, child) = if (shouldReclassify) recommend(s.copy(merchant = newMerchant)) else null to null
                val merged = sameChannelTarget.copy(
                    tradeKey = sameChannelTarget.tradeKey ?: trade,
                    sessionKey = sameChannelTarget.sessionKey ?: session,
                    merchant = newMerchant,
                    paymentChannel = sameChannelTarget.paymentChannel ?: s.paymentChannel,
                    suggestedNote = if (sameChannelTarget.suggestedNote.isBlank() && noteFromSignal.isNotBlank()) noteFromSignal else sameChannelTarget.suggestedNote,
                    suggestedPrimaryCategoryId = primary ?: sameChannelTarget.suggestedPrimaryCategoryId,
                    suggestedSubCategoryId = if (primary != null) child else sameChannelTarget.suggestedSubCategoryId,
                    updatedAtEpochMs = clock()
                )
                if (merged != sameChannelTarget) rows.updateEvidence(merged)
                return@withTransaction Decision(Reason.MATCH, merged)
            }
            // 微信/支付宝后到，融合进先到的唯一 PENDING 电商记录（保留店铺/商品，升级支付渠道）。
            val merchantTarget = exactAmountPossible.singleOrNull {
                it.sourcePackage == merchantPkg && it.status == PendingAutoRecordStatus.PENDING &&
                    it.linkedId == null && it.merchant != null
            }
            if (merchantTarget != null) {
                val merged = merchantTarget.copy(
                    paymentChannel = merchantTarget.paymentChannel ?: s.paymentChannel,
                    viaPackage = merchantTarget.viaPackage ?: s.sourcePackage,
                    tradeKey = merchantTarget.tradeKey ?: trade,
                    sessionKey = merchantTarget.sessionKey ?: session,
                    updatedAtEpochMs = clock()
                )
                if (merged != merchantTarget) rows.updateEvidence(merged)
                return@withTransaction Decision(Reason.MATCH, merged)
            }
        }
        // 短时（30 秒内）跨渠道层级小额随机立减自动合并（如电信 49.90 → 支付实付 49.89）：
        // 仅在唯一 PENDING 候选且下游实付 < 上游订单价（立减 0.01~5.00 元且 <30%）时自动合并为下游实付。
        if (s.detectedType == TransactionType.EXPENSE && s.amountMinor > 0L) {
            val discountTarget = possible.singleOrNull { row ->
                row.status == PendingAutoRecordStatus.PENDING && row.linkedId == null &&
                    isSmallCrossTierDiscount(row, s)
            }
            if (discountTarget != null) {
                val targetUpper = channelTier(discountTarget.sourcePackage) < channelTier(s.sourcePackage)
                val upperAmount = if (targetUpper) (discountTarget.originalMinor?.takeIf { it > 0 } ?: discountTarget.amountMinor) else s.amountMinor
                val actualPaid = if (targetUpper) s.amountMinor else discountTarget.amountMinor
                val newMerchant = discountTarget.merchant ?: s.merchant
                val noteFromSignal = s.product?.let { listOfNotNull(it, newMerchant).distinct().joinToString(" · ").take(80) }.orEmpty()
                val shouldReclassify = discountTarget.merchant == null && newMerchant != null
                val (primary, child) = if (shouldReclassify) recommend(s.copy(merchant = newMerchant, amountMinor = actualPaid)) else null to null
                val merged = discountTarget.copy(
                    amountMinor = actualPaid,
                    originalMinor = upperAmount,
                    merchant = newMerchant,
                    paymentChannel = if (targetUpper) (s.paymentChannel ?: discountTarget.paymentChannel) else (discountTarget.paymentChannel ?: s.paymentChannel),
                    viaPackage = discountTarget.viaPackage ?: s.viaPackage,
                    tradeKey = discountTarget.tradeKey ?: trade,
                    suggestedNote = if (discountTarget.suggestedNote.isBlank() && noteFromSignal.isNotBlank()) noteFromSignal else discountTarget.suggestedNote,
                    suggestedPrimaryCategoryId = primary ?: discountTarget.suggestedPrimaryCategoryId,
                    suggestedSubCategoryId = if (primary != null) child else discountTarget.suggestedSubCategoryId,
                    updatedAtEpochMs = clock()
                )
                if (merged != discountTarget) rows.updateEvidence(merged)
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

    private fun channelTier(pkg: String): Int = when (pkg) {
        PaymentSource.MERCHANT_APP.packageName -> 1
        PaymentSource.WECHAT.packageName, PaymentSource.ALIPAY.packageName -> 2
        PaymentSource.BANK_CARD.packageName -> 3
        else -> 0
    }

    private fun sameExactAmount(row: PendingAutoRecordEntity, s: ParsedPaymentSignal): Boolean {
        val oldAmount = row.originalMinor?.takeIf { it > 0 } ?: row.amountMinor
        return oldAmount == 0L || s.amountMinor == 0L || oldAmount == s.amountMinor || row.amountMinor == s.amountMinor
    }

    private fun crossTierDiscountDiff(row: PendingAutoRecordEntity, s: ParsedPaymentSignal): Long? {
        if (row.detectedType != TransactionType.EXPENSE || s.detectedType != TransactionType.EXPENSE) return null
        val t1 = channelTier(row.sourcePackage)
        val t2 = channelTier(s.sourcePackage)
        if (t1 == 0 || t2 == 0 || t1 == t2) return null
        if (kotlin.math.abs(row.detectedAtEpochMs - s.capturedAtEpochMs) > DISCOUNT_WINDOW_MS) return null
        val bank = PaymentSource.BANK_CARD.packageName
        if (bank in listOf(row.sourcePackage, s.sourcePackage)) {
            if (row.viaPackage != null && row.viaPackage != s.sourcePackage && s.sourcePackage != PaymentSource.MERCHANT_APP.packageName) return null
            if (s.viaPackage != null && s.viaPackage != row.sourcePackage && row.sourcePackage != PaymentSource.MERCHANT_APP.packageName) return null
        }
        // 双方均带有明确的非通用商户名且互不匹配时，视为两笔不同消费，绝不按立减合并。
        val leftParty = row.merchant?.takeUnless { it in genericParties }?.let(PaymentReceiptRules::merchantKey)
        val rightParty = s.merchant?.takeUnless { it in genericParties }?.let(PaymentReceiptRules::merchantKey)
        if (leftParty != null && rightParty != null && leftParty != rightParty &&
            leftParty !in rightParty && rightParty !in leftParty
        ) return null
        val rowAmount = row.originalMinor?.takeIf { it > 0 } ?: row.amountMinor
        val sigAmount = s.amountMinor
        if (rowAmount <= 0L || sigAmount <= 0L) return null
        val upper = if (t1 < t2) rowAmount else sigAmount
        val lower = if (t1 < t2) sigAmount else rowAmount
        val diff = upper - lower
        if (diff <= 0L) return null
        // 允许最大 50 元以内且不超过原价 50% 的跨渠道立减进入关联/核对
        return diff.takeIf { it <= MAX_REVIEW_DISCOUNT_MINOR && it * 2 < upper }
    }

    private fun isSmallCrossTierDiscount(row: PendingAutoRecordEntity, s: ParsedPaymentSignal): Boolean {
        val diff = crossTierDiscountDiff(row, s) ?: return false
        val upper = maxOf(row.originalMinor?.takeIf { it > 0 } ?: row.amountMinor, s.amountMinor)
        return diff in 1L..AUTO_MERGE_DISCOUNT_MINOR && diff * 100 < upper * 30
    }

    private fun compatible(row: PendingAutoRecordEntity, s: ParsedPaymentSignal, trade: String?): Boolean {
        if (row.detectedType != s.detectedType || row.linkedId != null) return false
        val exact = sameExactAmount(row, s)
        val discountMatch = !exact && crossTierDiscountDiff(row, s) != null
        if (!exact && !discountMatch) return false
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
        const val TRANSIT_CROSS_CHANNEL_MS = 120_000L
        const val DISCOUNT_WINDOW_MS = 30_000L
        const val AUTO_MERGE_DISCOUNT_MINOR = 500L
        const val MAX_REVIEW_DISCOUNT_MINOR = 5_000L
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
