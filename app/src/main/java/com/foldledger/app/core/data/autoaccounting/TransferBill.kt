package com.foldledger.app.core.data.autoaccounting

/** Only the verified WeChat transfer detail route can supply these fields. */
internal object TransferBill {
    private val debit = Regex("""[-−]\s*[¥￥]?\s*([0-9]{1,10}[.][0-9]{2})""")
    private val time = Regex("""([0-9]{4})年([0-9]{1,2})月([0-9]{1,2})日\s+([0-9]{2}:[0-9]{2}:[0-9]{2})""")
    private val number = Regex("[0-9]{10,48}")
    private val blocked = listOf("退还", "退款", "退回", "已过期", "失败", "撤回", "取消", "支付密码", "确认付款")

    private val tags = listOf("转账单号", "转账时间", "当前状态")
    private fun label(line: String) = tags.firstOrNull { line == it || line.startsWith("$it：") ||
        line.startsWith("$it:") || line.startsWith("$it ") }

    // Retain only the receipt grammar. Keep an opaque separator so a label cannot
    // accidentally borrow a value from a different row.
    fun structuredToken(line: String): String = when {
        blocked.any { it in line } || line.startsWith("+") -> "取消"
        line.startsWith("转账-转给") || line.startsWith("转账－转给") -> "转账-转给"
        label(line) != null || line == "等待对方确认收钱" || debit.matches(line) ||
            time.matches(line) || number.matches(line) -> line
        else -> "·"
    }

    class Indicators {
        var count = 0
            private set
        private var direction = false
        private var debits = 0
        private var waiting = false
        private var hasTime = false
        private var hasId = false
        private var excluded = false

        fun observe(token: String) {
            count++
            if (token.startsWith("转账-转给")) direction = true
            if (debit.matches(token)) debits++
            if (token.endsWith("等待对方确认收钱")) waiting = true
            if (label(token) == "转账时间") hasTime = true
            if (label(token) == "转账单号") hasId = true
            if (token == "取消") excluded = true
        }

        fun summary() = "方向=$direction，负金额数=$debits，待收=$waiting，时间标签=$hasTime，单号标签=$hasId，排除=$excluded"
    }

    fun shape(lines: List<String>): String {
        val indicators = Indicators()
        lines.forEach(indicators::observe)
        return "详情字段不完整或冲突 · " + indicators.summary()
    }

    fun fields(lines: List<String>): ReceiptFields? {
        val tokens = lines.flatMap { it.lines() }.map { it.trim() }.filter { it.isNotBlank() }
        if (tokens.any { line -> blocked.any { it in line } || line.startsWith("+") }) return null
        fun value(label: String): String? = tokens.mapIndexedNotNull { i, line ->
            when {
                line == label -> tokens.getOrNull(i + 1)
                line.startsWith("$label：") || line.startsWith("$label:") || line.startsWith("$label ") ->
                    line.drop(label.length + 1).trim()
                else -> null
            }
        }.distinct().singleOrNull()
        if (tokens.none { it.startsWith("转账-转给") || it.startsWith("转账－转给") }) return null
        if (value("当前状态") != "等待对方确认收钱") return null
        val amount = tokens.mapNotNull { debit.matchEntire(it)?.groupValues?.get(1) }.singleOrNull() ?: return null
        val id = value("转账单号")?.takeIf(number::matches) ?: return null
        val rawTime = value("转账时间") ?: return null
        val stamp = time.matchEntire(rawTime)?.destructured?.let { (year, month, day, clock) ->
            "$year-${month.padStart(2, '0')}-${day.padStart(2, '0')} $clock"
        } ?: return null
        // Outgoing debit only. The recipient's acknowledgement remains pending.
        return ReceiptFields(listOf("已转出待对方收钱"), listOf(amount), listOf(WechatOutgoing.TRANSFER.label),
            listOf(id), listOf(stamp))
    }
}
