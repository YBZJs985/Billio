package com.foldledger.app.core.data.autoaccounting

/** Only called for verified outgoing transfers. Never use an arbitrary nearby text node. */
internal object TransferRecipient {
    private val label = Regex("""^(?:收款方|收款人|转账给|转给)[：:]?(.*)$""")
    private val directed = Regex("""(?:向|给)([^，。,:：¥￥]{1,40}?)转账""")
    private val named = Regex("""(?:转账给|转给|收款方|收款人)[：:]?([^，。,:：¥￥]{1,40}?)(?=人民币|[¥￥，。,：:]|[0-9,.]+元|$)""")
    private val duplicate = Regex("""^(.+?)[（(]\1[）)]$""")
    private val invalid = Regex("""[¥￥:：@/]|[0-9]{5}|金额|付款|支付|收款|转账|确认|成功|完成|账户|银行|卡号|尾号|订单|备注|详情|对方|交易|验证码|余额|返回""")

    private fun clean(value: String): String? {
        val text = value.trim()
        val name = duplicate.matchEntire(text)?.groupValues?.get(1) ?: text
        return name.takeIf { it.length in 1..40 && it.any(Char::isLetter) &&
            !invalid.containsMatchIn(it) && it.none(Char::isISOControl) }
    }

    fun screen(tokens: List<String>): String? = tokens.mapIndexedNotNull { i, line ->
        val field = label.matchEntire(line)?.groupValues?.get(1)
        val candidate = when {
            field == null -> directed.find(line)?.groupValues?.get(1)
            field.isEmpty() -> tokens.getOrNull(i + 1)
            else -> field
        }
        candidate?.let(::clean)
    }.distinct().singleOrNull()

    fun notice(text: String): String? = (directed.findAll(text) + named.findAll(text))
        .mapNotNull { clean(it.groupValues[1]) }.distinct().singleOrNull()
}
