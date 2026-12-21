package com.foldledger.app.core.data.autoaccounting

import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionType
import java.security.MessageDigest
import java.text.Normalizer
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

internal enum class PaymentSource(val packageName: String, val label: String, val success: Set<String>) {
    WECHAT(if (com.foldledger.app.BuildConfig.BUILD_TYPE == "paymentLab") "lab.billio.wallet" else "com.tencent.mm", "微信支付", setOf("支付成功", "付款成功")),
    ALIPAY("com.eg.android.AlipayGphone", "支付宝", setOf("支付成功", "付款成功", "交易成功")),
    MERCHANT_APP("merchant_app_receipt", "购物、出行与生活服务（待确认）", setOf("支付成功", "付款成功", "交易成功")),
    CREDIT_NOTICE("credit_repayment_notice", "白条、抖音月付、美团月付还款通知", setOf("支付成功")),
    BANK_CARD("bank_card_notice", "银行卡通知", setOf("支付成功", "付款成功"));

    companion object {
        fun fromPackage(name: String) = entries.firstOrNull { it.packageName == name }
    }
}

internal data class ReceiptFields(
    val statuses: List<String>,
    val amounts: List<String>,
    val merchants: List<String> = emptyList(),
    val paymentIds: List<String> = emptyList(),
    val paymentTimes: List<String> = emptyList(),
    val excluded: Boolean = false,
    val exclusion: ReceiptExclusion? = null,
    val multipleCurrencyNodes: Boolean = false,
    val singleCurrency: String? = null,
    val nativeCompletion: Boolean = false,
    val adjacentCurrencyAmount: String? = null,
    val completionLabel: Boolean = false,
    /** 仅用于成功页当前窗口的宽松规则，用完即弃，不落库、不写诊断。 */
    val visibleTokens: List<String> = emptyList()
)

internal enum class ReceiptExclusion(val label: String) {
    FAILURE("付款失败"), UNPAID("未支付"), HISTORY("历史或详情页"),
    UNSUPPORTED("红包、转账、收款或退款"), AUTHENTICATION("付款码或认证")
}

/** Receipt fields come from labelled nodes, never from the first number on a screen. */
internal object PaymentReceiptRules {
    private val amount = Regex("""(?:[¥￥]\s*)?((?:0|[1-9][0-9]*|[1-9][0-9]{0,2}(?:,[0-9]{3})+)(?:\.[0-9]{1,2})?)(?:\s*元)?""")
    private val paymentId = Regex("[A-Za-z0-9-]{8,80}")
    private val dateShape = Regex("""[0-9]{4}[-/][0-9]{2}[-/][0-9]{2} [0-9]{2}:[0-9]{2}:[0-9]{2}""")
    private val dateFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
        .withResolverStyle(ResolverStyle.STRICT)

    fun match(
        source: PaymentSource,
        fields: ReceiptFields,
        observedAt: Long,
        zone: ZoneId,
        liveSession: String? = null,
        nativeSession: String? = null,
        requireNative: Boolean = false,
        merchantFlow: Boolean = false,
        outgoing: WechatOutgoing? = null,
        transferResultAt: Long? = null,
        trace: ((PaymentStep, String) -> Unit)? = null
    ): ParsedPaymentSignal? {
        fun reject(step: PaymentStep, reason: String): ParsedPaymentSignal? {
            trace?.invoke(step, reason)
            return null
        }
        if (outgoing != null && (source != PaymentSource.WECHAT || !requireNative || nativeSession == null ||
                merchantFlow || fields.merchants != listOf(outgoing.label))) {
            return reject(PaymentStep.RULE, "缺少微信发送现场凭证")
        }
        if (fields.visibleTokens.any { token ->
                listOf("支付失败", "付款失败", "交易失败", "已取消", "支付取消", "取消支付", "付款取消", "全额退款", "部分退款", "支付处理中",
                    "付款处理中", "交易处理中", "退款成功", "已退款", "支付已撤销").any { it in token }
            }) return reject(PaymentStep.SUCCESS, "失败、退款或未完成支付")
        if (fields.excluded) {
            return reject(PaymentStep.SUCCESS, "命中排除词 · ${fields.exclusion?.label ?: "非可确认的支付结果"}")
        }
        val debitDetail = transferResultAt != null && outgoing == WechatOutgoing.TRANSFER &&
            fields.statuses == listOf("已转出待对方收钱")
        val sentPending = outgoing == WechatOutgoing.TRANSFER && transferResultAt == null &&
            fields.statuses == listOf(WechatOutgoing.PENDING) && fields.nativeCompletion && fields.completionLabel
        if (!debitDetail && !sentPending && fields.statuses.none { it.trim() in source.success }) {
            return reject(PaymentStep.SUCCESS, "没有匹配完整的支付成功状态")
        }
        trace?.invoke(PaymentStep.SUCCESS, when {
            debitDetail -> "转出待对方收钱，核对时间与交易标识"
            sentPending -> "微信转出待确认收款，已核对独立结果窗与完成按钮"
            else -> "命中完整的支付成功状态"
        })
        val merchant = fields.merchants.map(String::trim).filter { it.length in 1..80 }
            .filterNot { it in source.success || it == "完成" || it.matches(Regex("[0-9* -]{7,}")) }
            .distinct().singleOrNull()
        val verifiedMerchant = merchantFlow && source == PaymentSource.WECHAT && nativeSession != null &&
            (fields.amounts.isNotEmpty() || fields.singleCurrency != null)
        // A non-clickable completion label needs a labelled amount and merchant evidence (field or live WeChat merchant route).
        val corroborated = fields.completionLabel && nativeSession != null && (merchant != null || verifiedMerchant) &&
            fields.amounts.isNotEmpty() && fields.statuses.count { it in source.success } == 1
        val nativeReceipt = requireNative && (fields.nativeCompletion || corroborated || debitDetail) &&
            (merchant != null || (verifiedMerchant && fields.merchants.isEmpty()))
        if (requireNative && !nativeReceipt) {
            return reject(PaymentStep.RULE, "原生窗口缺少完成凭证或唯一有效商户")
        }
        if (nativeReceipt && fields.multipleCurrencyNodes) {
            return reject(PaymentStep.AMOUNT, "原生窗口存在多个人民币金额")
        }
        val candidates = if (nativeReceipt && (verifiedMerchant || corroborated)) {
            fields.amounts + listOfNotNull(fields.singleCurrency)
        } else fields.amounts.ifEmpty {
            if (nativeReceipt) listOfNotNull(fields.adjacentCurrencyAmount) else emptyList()
        }
        if (candidates.isEmpty()) return reject(PaymentStep.AMOUNT, "缺少带标签的金额或紧邻成功提示的唯一人民币金额")
        val amounts = candidates.map { parseMinor(it) }.distinct()
        if (amounts.size != 1) return reject(PaymentStep.AMOUNT, "金额字段互相冲突")
        val minor = amounts.single() ?: return reject(PaymentStep.AMOUNT, "金额格式无效或金额不大于零")
        if (nativeReceipt && fields.adjacentCurrencyAmount?.let { parseMinor(it) != minor } == true) {
            return reject(PaymentStep.AMOUNT, "成功提示旁的金额与带标签金额冲突")
        }
        trace?.invoke(PaymentStep.AMOUNT, "已读到唯一有效实付金额")
        if (liveSession == null && !verifiedMerchant && merchant == null) {
            return reject(PaymentStep.RULE, "缺少唯一有效的商户字段")
        }
        val identity = fields.paymentIds.map(String::trim).distinct().singleOrNull()
        if (fields.paymentIds.isNotEmpty() && (identity == null || !paymentId.matches(identity))) {
            return reject(PaymentStep.RULE, "订单标识格式无效或存在多个标识")
        }
        val paidAt = fields.paymentTimes.map(String::trim).distinct().singleOrNull()?.let { raw ->
            if (!dateShape.matches(raw)) return reject(PaymentStep.RULE, "付款时间格式未匹配")
            runCatching { LocalDateTime.parse(raw.replace('/', '-'), dateFormat).atZone(zone).toInstant().toEpochMilli() }
                .getOrNull() ?: return reject(PaymentStep.RULE, "付款时间无法解析")
        }
        if (fields.paymentTimes.isNotEmpty() && paidAt == null) {
            return reject(PaymentStep.RULE, "付款时间字段互相冲突")
        }
        if (paidAt != null && paidAt !in (observedAt - 90_000)..(observedAt + 5_000)) {
            return reject(PaymentStep.RULE, "付款时间不在现场时效内")
        }
        if (transferResultAt != null && (!debitDetail || identity == null ||
                identity.length < 10 || paidAt == null || paidAt !in (transferResultAt - 5_000)..(transferResultAt + 2_000))) {
            return reject(PaymentStep.RULE, "单号缺失或账单时间与刚才的转出不一致")
        }
        val identityKey = when {
            identity != null && ((identity.length >= 10 && paidAt != null) || liveSession != null) -> "id:$identity"
            nativeReceipt && identity != null && identity.length >= 10 -> "id:$identity"
            nativeReceipt && nativeSession != null -> identity?.let { "id:$it" } ?: "session:$nativeSession"
            identity == null && liveSession != null -> "session:$liveSession"
            else -> return reject(PaymentStep.RULE, "缺少有效订单标识或近期付款时间")
        }
        val variant = if (nativeReceipt) "native-v2" else "v1"
        val rule = if (transferResultAt != null) "wechat-transfer-detail-v1" else if (sentPending) "wechat-transfer-pending-v1"
            else outgoing?.rule ?: "merchant-receipt-${source.name.lowercase()}-$variant"
        trace?.invoke(PaymentStep.RULE, "命中 $rule")
        val visible = fields.visibleTokens.joinToString(" ")
        if (Regex("还款(?:已)?成功|成功还款").containsMatchIn(visible))
            return reject(PaymentStep.RULE, "信用还款不计入消费")
        return ParsedPaymentSignal(
            paymentChannel = com.foldledger.app.core.data.assets.paymentChannel(visible),
            ruleId = rule,
            sourcePackage = source.packageName,
            detectedType = TransactionType.EXPENSE,
            amountMinor = minor,
            merchant = merchant,
            dedupKey = identityKey(source, identityKey),
            reference = identity?.let { PaymentReceiptRules.identityKey(source, "id:$it") },
            capturedAtEpochMs = paidAt ?: observedAt
        )
    }

    internal fun identityKey(source: PaymentSource, identity: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("${source.packageName}:$identity".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    internal fun merchantKey(name: String): String =
        Normalizer.normalize(name, Normalizer.Form.NFKC).trim().replace(Regex("\\s+"), " ").lowercase()

    internal fun parseMinor(value: String): Long? {
        if (value.length > 48) return null
        val decimal = amount.matchEntire(value.trim())?.groupValues?.get(1) ?: return null
        return MoneyFormatter.parseYuanToMinorOrNull(decimal.replace(",", ""))?.takeIf { it > 0 }
    }
}
