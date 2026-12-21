package com.foldledger.app.core.data.autoaccounting

/** Only used on a separate, foreground receipt after a WeChat send screen. */
internal enum class WechatOutgoing(
    val label: String, val rule: String,
    private val headings: Set<String>, private val sent: Set<String>, private val amounts: Set<String>
) {
    TRANSFER("微信转账", "wechat-transfer-out-v1", setOf("转账", "微信转账"),
        setOf("转账成功", "已转账", "转账已发出", "已发起转账"), setOf("转账金额")),
    RED_PACKET("微信红包", "wechat-red-packet-out-v1", setOf("红包", "微信红包", "发红包"),
        sentPacketMarkers,
        setOf("红包金额", "红包总额", "总金额"));

    fun fields(lines: List<String>, clickableDone: Boolean, groups: List<Int> = List(lines.size) { 0 },
        stableReceipt: Boolean = false): ReceiptFields {
        val cleaned = lines.map { line ->
            val compact = line.filterNot { it.isWhitespace() || it == '\u200B' || it == '\u00A0' }
            if (compact in PaymentSource.WECHAT.success || compact in sent) compact else line
        }
        val other = if (this == TRANSFER) RED_PACKET else TRANSFER
        val explicit = cleaned.any { it in sent }
        val normalized = cleaned.map { line ->
            val key = line.substringBefore('：').substringBefore(':').trim()
            when {
                key in other.headings || key in other.sent || key in other.amounts || key in incoming -> "收款"
                key in times -> "支付时间" + line.drop(key.length)
                key in ids -> "交易单号" + line.drop(key.length)
                key in failed -> "支付失败"
                key in history -> "账单详情"
                explicit && line in PaymentSource.WECHAT.success -> "支付结果"
                line in sent -> "支付成功"
                line in headings -> label + "支出"
                key in amounts -> "实付金额" + line.drop(key.length)
                else -> line
            }
        }
        val receipt = PaymentNodeAdapter.fromText(normalized, clickableDone, groups)
        val success = normalized.count { it in PaymentSource.WECHAT.success }
        val perPacket = this == RED_PACKET && lines.any { line -> units.any { line.startsWith(it) } }
        val joined = lines.mapIndexed { i, line ->
            if (lines.getOrNull(i - 1) in setOf("¥", "￥") && number.matches(line)) "¥$line" else line
        }
        // The payee label may include digits. Never interpret its contents as an amount.
        val waiting = this == TRANSFER && lines.count(::waitingForRecipient) == 1
        val stableAmount = if (stableReceipt && this == TRANSFER && success == 0) candidate(lines, clickableDone) else null
        val receiptOnly = waiting && clickableDone && lines.size <= 10 && lines.count { it == "完成" } == 1 &&
            joined.all { waitingForRecipient(it) || currency.matches(it) || it in receiptChrome }
        val compactTransfer = this == TRANSFER && clickableDone && (success == 1 || receiptOnly) && lines.size <= 10 &&
            joined.none { it.any { c -> c.isDigit() } && !currency.matches(it) && !(waiting && waitingForRecipient(it)) } &&
            lines.none { line -> discounts.any { it in line } }
        val single = if (compactTransfer) joined.singleOrNull { currency.matches(it) } else null
        val sentPending = success == 0 && ((receiptOnly && single != null) || stableAmount != null) && !receipt.excluded
        val amount = receipt.amounts + listOfNotNull(receipt.singleCurrency.takeUnless { perPacket }, single, stableAmount)
        // Neither a contact, a greeting nor the UI strings become merchant data.
        return receipt.copy(
            statuses = when {
                success == 1 -> listOf("支付成功")
                sentPending -> listOf(PENDING)
                else -> emptyList()
            },
            merchants = listOf(label),
            amounts = amount.distinct(),
            multipleCurrencyNodes = receipt.multipleCurrencyNodes ||
                (this == TRANSFER && joined.count { currencyNode.matches(it) } > 1),
            nativeCompletion = clickableDone || explicit,
            adjacentCurrencyAmount = receipt.adjacentCurrencyAmount.takeIf { receipt.amounts.isNotEmpty() }
        )
    }

    companion object {
        const val PENDING = "转出待确认收款"
        private val yuan = Regex("""(?:[¥￥]|人民币)\s*([0-9]{1,10}\.\d{2})\s*元?|([0-9]{1,10}\.\d{2})\s*元""")
        private val decimal = Regex("""[0-9]{1,10}\.\d{2}""")
        private val denyExtra = listOf("支付中", "处理中", "付款中", "未付", "失败", "撤销", "中止", "待付", "待转",
            "订单", "账单", "历史", "转账", "收款", "到账", "收钱", "领取", "退款", "退回", "退还", "退转",
            "确认", "验证", "密码", "撤回", "过期", "未完成", "支付码", "付款码", "取消", "关闭", "重新", "转出中")
        internal fun currencyValue(line: String): String? =
            yuan.matchEntire(line)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }

        // Fixed token names only. No lengths, values, names or arbitrary text in diagnostics.
        fun shape(lines: List<String>) = lines.take(12).joinToString("/") {
            when {
                waitingForRecipient(it) -> "待收"
                it == "完成" -> "完成"
                it in PaymentSource.WECHAT.success -> "成功"
                currencyValue(it) != null -> "人民币"
                it == "¥" || it == "￥" -> "币符"
                decimal.matches(it) -> "小数"
                it.any(Char::isDigit) -> "含数"
                it in receiptChrome -> "控件"
                denyExtra.any { word -> word in it } || discounts.any { word -> word in it } -> "排除"
                else -> "其他"
            }
        }

        fun candidate(lines: List<String>, clickable: Boolean): String? {
            if (!clickable || lines.size !in 3..10 || lines.count(::waitingForRecipient) != 1 ||
                lines.count { it == "完成" } != 1) return null
            var value: String? = null
            var index = 0
            while (index < lines.size) {
                val line = lines[index++]
                if (waitingForRecipient(line) || line == "完成" || line == "微信支付" || line == "图标" || line == "微信转账" || line == "转账") continue
                val amount = if (line == "¥" || line == "￥") {
                    lines.getOrNull(index++)?.takeIf(decimal::matches) ?: return null
                } else currencyValue(line)
                if (amount != null) {
                    if (value != null) return null
                    value = amount
                } else if (line.any(Char::isDigit) || line.length > 24 || line.any { it in "¥￥元$" } ||
                    unsafe.any { it in line } || denyExtra.any { it in line } || discounts.any { it in line }) return null
            }
            return value?.let { "¥$it" }
        }

        private val receiptChrome = setOf("微信支付", "转账", "微信转账", "完成", "¥", "￥", "图标")
        private val recipient = Regex("""待[^¥￥元+：:，,。.!！\r\n]{1,80}确认收款""")
        private val unsafe = listOf("失败", "取消", "退款", "退回", "撤回", "未支付", "待支付", "待付款", "待确认", "密码", "详情", "记录",
            "支付中", "付款中", "处理中", "过期", "待收款", "未付款", "转账中", "已退", "转账给")
        fun waitingForRecipient(line: String) = recipient.matches(line) && unsafe.none { it in line } &&
            line.drop(1).dropLast(4).any { !it.isWhitespace() && it.category != CharCategory.FORMAT }
        private val currencyNode = Regex("""[¥￥]\s*[0-9][0-9,.]*""")
        private val number = Regex("""[0-9][0-9,.]*""")
        private val currency = Regex("""[¥￥]\s*[0-9]{1,10}[.][0-9]{2}""")
        private val discounts = setOf("优惠", "余额", "原价", "积分", "返现", "红包", "立减", "折扣", "节省", "手续费")
        private val times = setOf("转账时间", "发送时间", "发放时间")
        private val ids = setOf("转账单号", "红包单号")
        private val units = setOf("单个金额", "每个红包", "单个红包")
        private val incoming = setOf("已收款", "已收钱", "收到转账", "已到账", "转账到账", "已领取", "领取红包",
            "领取成功", "收到红包", "抢红包", "已撤回", "退回", "已退回", "已退还", "退还", "已退款", "已过期", "红包已领完")
        private val failed = setOf("转账失败", "转账取消", "发送失败", "红包发送失败", "发送中", "处理中",
            "转账中", "转账处理中", "待确认", "确认转账", "塞钱进红包", "确认支付")
        private val history = setOf("转账详情", "红包详情", "红包记录", "转账记录", "查看领取详情", "账单记录")
        fun structured(key: String) = key in times || key in ids || key in units || key in incoming || key in failed || key in history ||
            entries.any { key in it.headings || key in it.sent || key in it.amounts }
    }
}

// Only a short-lived, same-window rescan can qualify a titleless receipt with extra controls.
internal class TransferRescan {
    private var first: Triple<ReceiptVisit, Long, String>? = null
    fun clear() { first = null }
    fun stable(visit: ReceiptVisit, now: Long, amount: String?): Boolean {
        if (amount == null || visit.outgoing != WechatOutgoing.TRANSFER || visit.billFor != null) {
            clear()
            return false
        }
        val previous = first
        if (previous == null || previous.first != visit || previous.third != amount || now - previous.second !in 0..2500) {
            first = Triple(visit, now, amount)
            return false
        }
        return now - previous.second >= 200
    }
}
