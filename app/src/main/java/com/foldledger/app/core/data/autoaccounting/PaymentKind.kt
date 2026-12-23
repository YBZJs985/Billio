package com.foldledger.app.core.data.autoaccounting

import com.foldledger.app.core.model.TransactionType

internal val sentPacketMarkers = setOf("红包已发出", "红包已发送", "红包发送成功", "发红包成功",
    "已发红包", "已发出红包", "成功发出红包", "发出红包成功", "红包已成功发出", "已发送红包", "红包发放成功")

internal fun PaymentSource.packetRule() = "${name.lowercase()}-notice-redpacket-in-v1"

internal fun validPaymentDirection(pkg: String, rule: String, amount: Long, type: TransactionType): Boolean {
    if (type == TransactionType.EXPENSE) return true
    val source = PaymentSource.fromPackage(pkg) ?: return false
    return type == TransactionType.INCOME && amount > 0 &&
        (IncomeNotice.allowed(source, rule) ||
            (source in setOf(PaymentSource.WECHAT, PaymentSource.ALIPAY) && rule == source.packetRule()))
}

internal enum class PaymentKind(val label: String, val ruleWord: String) {
    MERCHANT("消费", "merchant"),
    TRANSFER("转账", "transfer"),
    RED_PACKET("红包", "redpacket");

    companion object {
        fun fromRule(ruleId: String): PaymentKind = when {
            "red-packet" in ruleId || "redpacket" in ruleId -> RED_PACKET
            "transfer" in ruleId -> TRANSFER
            else -> MERCHANT
        }
    }
}

internal fun ParsedPaymentSignal.paymentKind(): PaymentKind = PaymentKind.fromRule(ruleId)
