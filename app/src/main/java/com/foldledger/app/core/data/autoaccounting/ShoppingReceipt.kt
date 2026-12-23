package com.foldledger.app.core.data.autoaccounting

import com.foldledger.app.core.model.TransactionType

/** Narrow opt-in for the two shopping apps. Never infer payment from an order or shipping status. */
internal object ShoppingReceipt {
    const val JD = "com.jingdong.app.mall"
    const val PDD = "com.xunmeng.pinduoduo"
    val packages = setOf(JD, PDD)
    private val titles = setOf("京东", "京东支付", "京东商城", "拼多多", "多多支付", "支付成功", "付款成功",
        "扣款成功", "自动扣款成功", "免密支付成功", "支付通知", "支付提醒", "扣款通知", "扣款提醒", "订单支付成功")
    val states = setOf("自动扣款成功", "扣款成功", "免密支付成功", "免密付款成功", "订单支付成功", "订单付款成功", "多多支付成功", "京东支付成功")
    private val settled = Regex("""(?:支付|付款|扣款)(?:已)?成功|成功(?:支付|付款|扣款)|已(?:自动)?扣款""")
    private val unsafe = Regex("""失败|未成功|未支付|未付款|未扣款|退款|退回|取消|撤销|关闭|待扣|待付|待支|待还|待收款|还款|白条|借款|转账|收款|返现|红包|优惠券|验证码|密码|处理中|预计|预扣|将于|即将|可获|有机会|后可|成功后|如已|如果|先用后付待|免单|奖励|广告|https?://""")
    private val number = Regex("""(?:[¥￥]\s*\d[\d,]*(?:\.\d+)?(?:\s*元)?|(?<![\d.,])\d[\d,]*(?:\.\d+)?\s*元)""")
    private val order = Regex("""(?:订单号|订单编号|支付单号|交易单号)\s*[:：]?\s*([A-Za-z0-9_-]{6,64})(?![A-Za-z0-9_-])""")
    private val inline = Regex("""(自动扣款成功|扣款成功|免密支付成功|免密付款成功|订单支付成功|订单付款成功|多多支付成功|京东支付成功|支付成功|付款成功)\s*[:：,，]?\s*(?:实付(?:款|金额)?\s*[:：]?\s*)?([¥￥]\s*\d+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?元)""")

    fun splitResult(token: String): List<String>? = inline.matchEntire(token)?.let {
        listOf(it.groupValues[1], "实付：" + it.groupValues[2].removeSuffix("元"))
    }

    fun notice(pkg: String, title: String, body: String, key: String, time: Long): ParsedPaymentSignal? {
        if (pkg !in packages || title !in titles + states || body.length !in 2..300) return null
        val text = "$title $body"
        if (!settled.containsMatchIn(text) || unsafe.containsMatchIn(text)) return null
        val value = number.findAll(text).singleOrNull()?.value ?: return null
        val amount = PaymentReceiptRules.parseMinor(value.removeSuffix("元").trim()) ?: return null
        val ids = order.findAll(text).map { it.groupValues[1] }.distinct().toList()
        if (ids.size > 1) return null
        val source = PaymentSource.MERCHANT_APP
        val ref = ids.singleOrNull()?.takeIf { id -> id.any(Char::isDigit) }
            ?.let { PaymentReceiptRules.identityKey(source, "$pkg:$it") }
        return ParsedPaymentSignal("merchant-app-notice", source.packageName, TransactionType.EXPENSE,
            amount, MerchantReceipts.apps[pkg], ref ?: PaymentReceiptRules.identityKey(source, "$pkg:$key:$amount"),
            time, reference = ref)
    }
}
