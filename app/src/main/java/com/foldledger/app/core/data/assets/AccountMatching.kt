package com.foldledger.app.core.data.assets

import com.foldledger.app.core.database.entity.*
import com.foldledger.app.core.model.MoneyFormatter

private val bankAliases = mapOf("建设银行" to "建行", "招商银行" to "招行", "工商银行" to "工行",
    "农业银行" to "农行", "中国银行" to "中行", "京东白条" to "白条", "支付宝花呗" to "花呗",
    "交通银行" to "交行", "邮政储蓄银行" to "邮储", "浦发银行" to "浦发", "中信银行" to "中信",
    "广发银行" to "广发", "光大银行" to "光大", "兴业银行" to "兴业", "民生银行" to "民生",
    "华夏银行" to "华夏", "微信分付" to "分付")

internal fun AssetAccountEntity.canMatchPayments(): Boolean = !isArchived &&
    (!(note.startsWith(QIANJI_ACCOUNT_NOTE) || note.startsWith(XIAOXING_ACCOUNT_NOTE)) || includeInNetWorth || !autoMatchKeywords.isNullOrBlank())

internal fun matchingAccounts(accounts: List<AssetAccountEntity>, raw: String): List<AssetAccountEntity> {
    val text = raw.filterNot(Char::isWhitespace)
        .replace(Regex("""[（(](\d{4})[）)]?"""), "尾号$1")
    val tail = Regex("""(?:尾号|尾数|[*＊]|卡号)[为是]*(\d{4})(?!\d)""").find(text)?.groupValues?.get(1)
    val scores = accounts.filter { it.canMatchPayments() }.mapNotNull { a ->
        val words = a.autoMatchKeywords.orEmpty().split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }
        val suffixes = (words + a.lastFour).filter { it.length == 4 && it.all(Char::isDigit) }
        if (tail != null && suffixes.isNotEmpty() && tail !in suffixes) return@mapNotNull null
        val aliases = bankAliases.filter { (full, short) -> full in a.name || short in a.name }.flatMap { listOf(it.key, it.value) }
        val name = (listOf(a.name) + aliases + words.filterNot { it.all(Char::isDigit) })
            .filter { it.isNotBlank() && text.contains(it, true) }.maxOfOrNull { it.length } ?: 0
        val score = name + (if (tail in suffixes || suffixes.any { text == it }) 100 else 0) +
            (if (words.any { it !in suffixes && it in text }) 30 else 0)
        if (score > 0) a to score else null
    }
    val best = scores.maxOfOrNull { it.second }
    return scores.filter { it.second == best }.map { it.first }
}

internal fun paymentChannel(text: String): String? =
    Regex("""(?:付款方式|支付方式|扣款账户|支付渠道|付款账户)[：:\s]*([\u4e00-\u9fa5]{2,10}(?:\s*(?:尾号|[*＊]+|[（(])?\d{4})?)""").find(text)?.groupValues?.get(1)
        ?: Regex("""(?:[\u4e00-\u9fa5]{2,6}银行\s*)?(?:尾号|\*{2,})\s*\d{4}|京东白条|白条|花呗|微信零钱|抖音月付|美团月付|微信分付|唯品花|任性付|拿去花|分期乐""").find(text)?.value

internal fun repaymentAmount(text: String): Long? {
    if (!Regex("还款(?:已)?成功|成功还款").containsMatchIn(text) ||
        Regex("失败|待处理|撤销|退款|验证码|密码|优惠|未成功|提醒您|如已|如果|美元|港元|积分").containsMatchIn(text)) return null
    val values = Regex("""(?:[¥￥]\s*(\d+(?:\.\d{1,2})?)(?![\d.,])|(?<![\d.,])(\d+(?:\.\d{1,2})?)元)""")
        .findAll(text).map { it.groupValues[1].ifBlank { it.groupValues[2] } }.toList()
    return values.singleOrNull()?.let(MoneyFormatter::parseYuanToMinorOrNull)?.takeIf { it > 0 }
}
