package com.foldledger.app.core.data.autoaccounting

import java.time.ZoneId

internal object ScreenPaymentParser {
    fun parse(
        source: PaymentSource,
        fields: ReceiptFields,
        log: ((PaymentStep, String) -> Unit)?,
        visit: ReceiptVisit? = null,
        sessionPrefix: String, now: Long, elapsed: Long
    ): ParsedPaymentSignal? {
        val session = visit?.nativeKey(sessionPrefix.toString())
        if (visit?.standalone != null) {
            // 已适配独立候选页：没有真实付款入口时不再走入口后的宽松规则/人工金额模式。
            return PaymentStandaloneRules.match(
                source, fields, now, ZoneId.systemDefault(), session, visit, log
            )
        }
        val live = visit?.takeIf { !it.native && it.checkout }?.let { "$sessionPrefix:${it.attempt}" }
        val strict = PaymentReceiptRules.match(
            source, fields, now, ZoneId.systemDefault(),
            nativeSession = session, liveSession = live,
            requireNative = visit?.native == true,
            merchantFlow = visit?.merchantFlow == true,
            outgoing = visit?.outgoing,
            transferResultAt = visit?.billFor?.let { now - (elapsed - it) },
            trace = log
        )
        if (strict != null) {
            val tokens = fields.visibleTokens
            val transfer = strict.paymentKind() == PaymentKind.TRANSFER ||
                tokens.any { it.startsWith("转账金额") || it.startsWith("转账给") }
            val resolvedMerchant = strict.merchant ?: if (!transfer && strict.paymentKind() == PaymentKind.MERCHANT) {
                PaymentDirectRules.extractMerchant(fields)
            } else null
            val parsed = if (transfer) strict.copy(
                ruleId = if (strict.paymentKind() == PaymentKind.TRANSFER) strict.ruleId else "screen-transfer-out-v1",
                merchant = TransferRecipient.screen(tokens) ?: if (source == PaymentSource.WECHAT) "微信转账" else "支付宝转账"
            ) else strict.copy(
                merchant = resolvedMerchant,
                product = MerchantReceipts.product(tokens).takeIf { strict.paymentKind() == PaymentKind.MERCHANT }
            )
            return AlipayFamily.screen(parsed, tokens)
        }
        val directSession = session ?: visit?.takeIf {
            source == PaymentSource.ALIPAY && (it.checkout || it.verifiedReturn) &&
                fields.visibleTokens.any { text -> text in setOf("转账成功", "转账完成", "转账已成功") }
        }?.let { "$sessionPrefix:" + it.attempt }
        return PaymentDirectRules.match(
            source, fields, now, ZoneId.systemDefault(), directSession, visit?.outgoing,
            allowMissingAmount = true, trace = log
        )?.let { if (it.paymentKind() == PaymentKind.MERCHANT) it.copy(product = MerchantReceipts.product(fields.visibleTokens)) else it }
            ?.let { AlipayFamily.screen(it, fields.visibleTokens) }
    }

}
