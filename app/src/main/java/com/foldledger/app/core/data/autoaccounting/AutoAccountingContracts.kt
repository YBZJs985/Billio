package com.foldledger.app.core.data.autoaccounting

import com.foldledger.app.core.model.TransactionType

/**
 * 支付事件识别源（M5 阶段接入 Android AccessibilityService 等合法系统能力）。
 * 严禁绕过系统安全限制或收集非支付相关敏感隐私数据。
 */
data class RawCaptureContext(
    val sourcePackage: String,
    val windowTitle: String?,
    val visibleTextTokens: List<String>,
    val capturedAtEpochMs: Long
)

data class ParsedPaymentSignal(
    val ruleId: String,
    val sourcePackage: String,
    val detectedType: TransactionType,
    val amountMinor: Long,
    val merchant: String?,
    val dedupKey: String,
    val capturedAtEpochMs: Long,
    /** 成功页/通知只能确认“发生过支付”但金额不可读时，等待用户手动填金额。 */
    val manualAmount: Boolean = false,
    /** Bank notice explicitly naming one payment platform. */
    val viaPackage: String? = null,
    /** Digest of a labelled platform reference, never an amount/time fingerprint. */
    val reference: String? = null,
    val accountKey: String? = null,
    val sessionKey: String? = null,
    val verifiedFlow: Boolean = false,
    val product: String? = null,
    val paymentChannel: String? = null
)

/**
 * 可扩展本地支付识别规则匹配器接口。
 */
interface PaymentRuleMatcher {
    val ruleId: String
    val targetPackages: Set<String>
    fun tryMatch(context: RawCaptureContext): ParsedPaymentSignal?
}

/**
 * 自动记账服务与主应用之间的本地桥梁接口：
 * 服务识别后仅落库待确认队列并发起确认提示，不直接替代用户记账。
 */
interface AutoAccountingBridge {
    suspend fun submitSignal(signal: ParsedPaymentSignal): Boolean
}
