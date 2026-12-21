package com.foldledger.app.core.data.autoaccounting

import android.os.Build
import android.view.accessibility.AccessibilityEvent
import com.foldledger.app.core.model.TransactionType

/** A complete, single-source receipt. Never retain titles, event text, contacts or notification bodies. */
internal data class ReceiptEvidence(val minor: Long, val outgoing: WechatOutgoing?, val notification: Boolean) {
    fun signal(visit: ReceiptVisit, session: String, at: Long): ParsedPaymentSignal? {
        if (minor <= 0 || visit.outgoing != outgoing || visit.billFor != null || visit.detailRoute != null ||
            (!notification && visit.noticeOnly) || (!visit.checkout && !visit.verifiedReturn && !visit.noticeOnly) ||
            (outgoing != null && visit.window.source != PaymentSource.WECHAT)) return null
        val source = visit.window.source
        val channel = if (notification) "notice" else "event"
        return ParsedPaymentSignal(
            outgoing?.rule ?: "merchant-receipt-${source.name.lowercase()}-$channel-v1",
            source.packageName, TransactionType.EXPENSE, minor, outgoing?.label ?: source.label,
            PaymentReceiptRules.identityKey(source, "session:$session:${visit.attempt}"), at
        )
    }
}

internal object ReceiptEvidenceParser {
    private const val DECIMAL = """(?:0|[1-9]\d{0,9})\.\d{2}"""
    private const val PRICE = """(?:[¥￥]\s*($DECIMAL)(?:元)?|($DECIMAL)元)"""
    private val transfer = Regex("""(?:微信支付|微信转账)?(?:支付成功|转账成功)(待.{1,84}确认收款)${PRICE}完成""")
    private val packet = Regex("""(?:微信红包)?(?:红包发送成功|红包已发出|红包已发送)(?:红包总额|总金额)?[：:]?${PRICE}完成""")
    private val merchant = Regex("""(?:微信支付|支付宝)?(?:支付成功|付款成功)(?:实付金额|实付|付款金额|支付金额)?[：:]?${PRICE}完成""")
    private val transferNotice = Regex("""(?:微信转账|转账)(?:成功|已发出)[：:]?$PRICE[。]?""")
    private val packetNotice = Regex("""(?:微信)?红包(?:已发送|已发出|发送成功)[：:]?$PRICE[。]?""")
    private val debit = Regex("""(?:你|您)有一笔${PRICE}的支出[。]?""")
    private val charge = Regex("""(?:支付成功|付款成功)[：:]?(?:实付金额|付款金额)?[：:]?$PRICE[。]?""")
    private val paidTo = Regex("""(?:你|您)?(?:已|成功)?向[^¥￥\d，,。:：]{1,32}(?:成功付款|付款成功|付款)$PRICE[。]?""")
    private val invalid = listOf("失败", "未完成", "待付款", "取消", "撤回", "退款", "转入", "余额", "验证码", "待付",
        "密码", "历史", "订单", "收款成功", "未支付", "账单详情", "优惠", "退回", "关闭", "向你", "向您", "向我", "向本人", "向商家收款")
    private val titles = mapOf(
        PaymentSource.WECHAT to setOf("微信支付", "微信支付凭证"),
        PaymentSource.ALIPAY to setOf("支付宝", "支付宝支付", "付款成功", "支付成功", "支出提醒")
    )

    private fun amount(match: MatchResult): Long? =
        match.groupValues.takeLast(2).singleOrNull(String::isNotEmpty)?.let(PaymentReceiptRules::parseMinor)

    fun veto(event: AccessibilityEvent): Boolean {
        if (event.isPassword || (Build.VERSION.SDK_INT >= 34 && event.isAccessibilityDataSensitive) ||
            event.className?.contains("EditText", true) == true) return true
        val deny = listOf("付款失败", "支付失败", "转账失败", "发送失败", "已取消", "取消支付", "取消付款",
            "支付取消", "未支付", "支付密码", "身份验证", "交易关闭", "已退款", "已撤销", "待付款", "重新支付")
        fun negative(value: CharSequence?) = value != null && (value.length > 180 || deny.any { value.contains(it) })
        return event.text.size > 10 || event.text.any(::negative) || negative(event.contentDescription)
    }

    fun event(event: AccessibilityEvent, visit: ReceiptVisit, uptime: Long): ReceiptEvidence? {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return null
        if (visit.billFor != null || visit.noticeOnly || event.windowId != visit.window.id ||
            event.packageName?.toString() != visit.window.source.packageName ||
            uptime - event.eventTime !in 0..2_000L || event.isPassword ||
            (Build.VERSION.SDK_INT >= 34 && event.isAccessibilityDataSensitive) ||
            event.className?.contains("EditText", true) == true) return null
        val items = event.text
        if (items.size > 10 || items.any { it.length !in 1..180 }) return null
        val text = items.joinToString("").trim()
        val desc = event.contentDescription?.takeIf { it.length <= 180 }?.toString()?.trim().orEmpty()
        if (text.isNotEmpty() && desc.isNotEmpty() && text != desc) return null
        return eventLine(visit, text.ifEmpty { desc })
    }

    fun eventLine(visit: ReceiptVisit, raw: String): ReceiptEvidence? {
        if (raw.length !in 5..180 || visit.billFor != null || visit.noticeOnly) return null
        val line = raw.filterNot { it.isWhitespace() || it == '\u200B' }
        if (invalid.any { it in line }) return null
        val match = when (visit.outgoing) {
            WechatOutgoing.TRANSFER -> transfer.matchEntire(line)?.takeIf {
                WechatOutgoing.waitingForRecipient(it.groupValues[1])
            }
            WechatOutgoing.RED_PACKET -> packet.matchEntire(line)
            null -> merchant.matchEntire(line)
        } ?: return null
        return ReceiptEvidence(amount(match) ?: return null, visit.outgoing, false)
    }

    fun acceptsTitle(source: PaymentSource, title: String) = title in titles[source].orEmpty()

    fun notice(source: PaymentSource, title: String, raw: String): ReceiptEvidence? {
        if (!acceptsTitle(source, title) || raw.length !in 4..120 || raw.any { it == '\n' || it == '\r' }) return null
        val line = raw.filterNot(Char::isWhitespace)
        if (invalid.any { it in line }) return null
        if (source == PaymentSource.WECHAT) {
            transferNotice.matchEntire(line)?.let { return ReceiptEvidence(amount(it) ?: return null, WechatOutgoing.TRANSFER, true) }
            packetNotice.matchEntire(line)?.let { return ReceiptEvidence(amount(it) ?: return null, WechatOutgoing.RED_PACKET, true) }
        }
        val match = charge.matchEntire(line) ?: paidTo.matchEntire(line) ?:
            (if (source == PaymentSource.ALIPAY) debit.matchEntire(line) else null) ?: return null
        return ReceiptEvidence(amount(match) ?: return null, null, true)
    }
}

/** On the main thread. An early notice may precede its own result window by a few seconds. */
internal class ReceiptInbox {
    private data class Slot(val attempt: Long, val source: PaymentSource, val at: Long, val window: PaymentWindow?,
                            val evidence: ReceiptEvidence)
    private var notice: Slot? = null
    private var event: Slot? = null
    private var rejected: Long? = null

    fun discardNotice() { notice = null }
    fun reset() { notice = null; event = null; rejected = null }
    fun reject(attempt: Long) { rejected = attempt; notice = null; event = null }
    fun offer(source: PaymentSource, attempt: Long, at: Long, proof: ReceiptEvidence, window: PaymentWindow? = null) {
        val slot = Slot(attempt, source, at, window, proof)
        val previous = if (proof.notification) notice else event
        if (previous?.attempt == attempt && previous.evidence != proof) return reject(attempt)
        if (proof.notification) notice = slot else event = slot
    }

    fun takeFor(visit: ReceiptVisit, now: Long, allowNotice: Boolean): ReceiptEvidence? {
        if (rejected == visit.attempt || visit.billFor != null) return null
        fun valid(slot: Slot?) = slot?.takeIf {
            it.attempt == visit.attempt && it.source == visit.window.source && now - it.at in 0..4_000 &&
                (it.window == null || it.window == visit.window)
        }?.evidence
        val first = valid(event)
        val second = valid(notice).takeIf { allowNotice }
        if (first != null && second != null && (first.minor != second.minor || first.outgoing != second.outgoing)) {
            reject(visit.attempt)
            return null
        }
        return first ?: second
    }
}
