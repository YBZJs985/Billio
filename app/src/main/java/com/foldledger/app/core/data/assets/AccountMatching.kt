package com.foldledger.app.core.data.assets

import com.foldledger.app.core.database.entity.*
import com.foldledger.app.core.model.MoneyFormatter

// Unambiguous bank-only abbreviations that never collide with ordinary shops or place names.
internal val bankAliasGroups: List<Set<String>> = listOf(
    setOf("中国工商银行", "工商银行", "工行"),
    setOf("中国农业银行", "农业银行", "农行"),
    setOf("中国银行", "中行"),
    setOf("中国建设银行", "建设银行", "建行"),
    setOf("交通银行", "交行"),
    setOf("中国邮政储蓄银行", "邮政储蓄银行", "邮政银行", "邮储银行", "邮储"),
    setOf("招商银行", "招行"),
    setOf("上海浦东发展银行", "浦发银行", "浦发"),
    setOf("中信银行"),
    setOf("中国光大银行", "光大银行"),
    setOf("华夏银行"),
    setOf("中国民生银行", "民生银行"),
    setOf("广发银行"),
    setOf("兴业银行"),
    setOf("平安银行"),
    setOf("浙商银行"),
    setOf("恒丰银行"),
    setOf("渤海银行"),
    setOf("北京银行", "京行"),
    setOf("上海银行"),
    setOf("江苏银行", "苏行"),
    setOf("宁波银行"),
    setOf("南京银行"),
    setOf("杭州银行"),
    setOf("徽商银行"),
    setOf("成都银行"),
    setOf("重庆银行"),
    setOf("长沙银行"),
    setOf("农村商业银行", "农商银行", "农商行"),
    setOf("农村信用社", "农信社", "农信"),
    setOf("网商银行", "网商"),
    setOf("微众银行", "微众"),
    setOf("百信银行"),
    setOf("汇丰银行"),
    setOf("渣打银行"),
    setOf("花旗银行"),
    setOf("京东白条", "白条"),
    setOf("支付宝花呗", "花呗"),
    setOf("微信分付", "分付"),
    setOf("抖音月付"),
    setOf("美团月付")
)

private val cardSuffixes = listOf("卡", "银行卡", "借记卡", "储蓄卡", "信用卡")

// Prefixes that may collide with shops/cities unless accompanied by 银行/卡/借记卡/储蓄卡/信用卡.
private val bankCardOnlySpecs: List<Pair<Set<String>, String>> = listOf(
    setOf("中国工商银行", "工商银行", "工行") to "工商",
    setOf("中国农业银行", "农业银行", "农行") to "农业",
    setOf("中国建设银行", "建设银行", "建行") to "建设",
    setOf("交通银行", "交行") to "交通",
    setOf("招商银行", "招行") to "招商",
    setOf("中国邮政储蓄银行", "邮政储蓄银行", "邮政银行", "邮储银行", "邮储") to "邮政",
    setOf("中信银行") to "中信",
    setOf("中国光大银行", "光大银行") to "光大",
    setOf("华夏银行") to "华夏",
    setOf("中国民生银行", "民生银行") to "民生",
    setOf("广发银行") to "广发",
    setOf("兴业银行") to "兴业",
    setOf("平安银行") to "平安",
    setOf("浙商银行") to "浙商",
    setOf("恒丰银行") to "恒丰",
    setOf("渤海银行") to "渤海",
    setOf("北京银行", "京行") to "北京",
    setOf("上海银行") to "上海",
    setOf("江苏银行", "苏行") to "江苏",
    setOf("宁波银行") to "宁波",
    setOf("南京银行") to "南京",
    setOf("杭州银行") to "杭州",
    setOf("徽商银行") to "徽商",
    setOf("成都银行") to "成都",
    setOf("重庆银行") to "重庆",
    setOf("长沙银行") to "长沙",
    setOf("农村商业银行", "农商银行", "农商行") to "农商",
    setOf("百信银行") to "百信",
    setOf("汇丰银行") to "汇丰",
    setOf("渣打银行") to "渣打",
    setOf("花旗银行") to "花旗"
)

internal val bankCardOnlyAliasGroups: List<Set<String>> = bankCardOnlySpecs.map { (banks, prefix) ->
    banks + cardSuffixes.map { prefix + it }
}

internal val bankAliases = mapOf(
    "建设银行" to "建行", "招商银行" to "招行", "工商银行" to "工行",
    "农业银行" to "农行", "中国银行" to "中行", "京东白条" to "白条", "支付宝花呗" to "花呗",
    "交通银行" to "交行", "邮政储蓄银行" to "邮储", "浦发银行" to "浦发", "中信银行" to "中信",
    "广发银行" to "广发", "光大银行" to "光大", "兴业银行" to "兴业", "民生银行" to "民生",
    "华夏银行" to "华夏", "平安银行" to "平安", "浙商银行" to "浙商", "恒丰银行" to "恒丰",
    "渤海银行" to "渤海", "徽商银行" to "徽商", "农商银行" to "农商行", "农村信用社" to "农信",
    "网商银行" to "网商", "微众银行" to "微众", "汇丰银行" to "汇丰", "渣打银行" to "渣打",
    "花旗银行" to "花旗", "微信分付" to "分付"
)

internal fun AssetAccountEntity.canMatchPayments(): Boolean = !isArchived &&
    (!(note.startsWith(QIANJI_ACCOUNT_NOTE) || note.startsWith(XIAOXING_ACCOUNT_NOTE)) || includeInNetWorth || !autoMatchKeywords.isNullOrBlank())

private fun accountCoreName(name: String): String? {
    val core = name.trim().replace(Regex("(?:银行卡|借记卡|储蓄卡|信用卡|账户|账号|零钱|钱包|余额|支付|卡)$"), "")
    return core.takeIf { it.length >= 2 && it !in setOf("银行", "我的", "工资", "备用", "默认", "日常", "常用") }
}

private fun aliasesForAccount(accountName: String): List<String> {
    val result = LinkedHashSet<String>()
    for (group in bankAliasGroups) {
        if (group.any { accountName.contains(it, ignoreCase = true) }) result.addAll(group)
    }
    for (group in bankCardOnlyAliasGroups) {
        if (group.any { accountName.contains(it, ignoreCase = true) }) result.addAll(group)
    }
    return result.toList()
}

private fun explicitCardKind(clean: String): AssetAccountKind? = when {
    "信用卡" in clean -> AssetAccountKind.CREDIT_CARD
    "借记卡" in clean || "储蓄卡" in clean -> AssetAccountKind.BANK_CARD
    else -> null
}

internal fun resolvePaymentAccount(accounts: List<AssetAccountEntity>, hint: String): AssetAccountEntity? {
    val clean = hint.trim()
    if (clean.isEmpty()) return null
    val active = accounts.filter {
        it.canMatchPayments() && it.pocket == null && it.accountGroup != AccountGroup.SAVINGS_POCKET
    }
    val requiredCardKind = explicitCardKind(clean)
    val matched = matchingAccounts(active, clean)
    if (matched.isNotEmpty()) {
        val narrowed = if (requiredCardKind != null) {
            matched.filter { it.kind == requiredCardKind.name }
        } else matched
        return narrowed.singleOrNull()
    }
    val kind = when (clean.lowercase()) {
        "银行卡", "借记卡", "储蓄卡" -> AssetAccountKind.BANK_CARD
        "信用卡" -> AssetAccountKind.CREDIT_CARD
        "支付宝", "支付宝余额", "支付宝钱包" -> AssetAccountKind.ALIPAY
        "微信", "微信支付", "微信零钱", "微信钱包", "微信余额" -> AssetAccountKind.WECHAT
        "现金" -> AssetAccountKind.CASH
        else -> null
    } ?: return null
    return active.filter { it.kind == kind.name }.singleOrNull()
}

internal fun matchingAccounts(accounts: List<AssetAccountEntity>, raw: String): List<AssetAccountEntity> {
    val text = raw.filterNot(Char::isWhitespace)
        .replace(Regex("""[（(](\d{4})[）)]?"""), "尾号$1")
    val tail = Regex("""(?:尾号|尾数|[*＊]|卡号)[为是]*(\d{4})(?!\d)""").find(text)?.groupValues?.get(1)
        ?: Regex("""(?<!\d)(\d{4})(?!\d|\s*[元块角毛分钱])""").find(text)?.takeIf {
            val before = text.substring(0, it.range.first)
            before.isNotEmpty() && Regex("(?:银行|借记卡|储蓄卡|信用卡|卡|行|邮储|浦发|中信|广发|光大|兴业|华夏|浙商|恒丰|渤海|徽商|农商|农信|网商|微众|百信|汇丰|渣打|花旗|平安|民生)$").containsMatchIn(before)
        }?.groupValues?.get(1)
    val eligible = accounts.filter { it.canMatchPayments() }
    val allBankAliases = bankAliasGroups.flatten().toSet()
    val allBankGroups = bankAliasGroups + bankCardOnlyAliasGroups
    val inputSpecifiesBank = allBankGroups.any { group -> group.any { text.contains(it, true) } }
    val rawCandidates = eligible.mapNotNull { a ->
        val words = a.autoMatchKeywords.orEmpty().split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }
        val suffixes = (words + a.lastFour).filter { it.length == 4 && it.all(Char::isDigit) }
        val aliases = aliasesForAccount(a.name)
        val core = accountCoreName(a.name)
        val candidates = buildList {
            add(a.name)
            addAll(aliases)
            if (core != null && (core in allBankAliases || text.equals(core, ignoreCase = true))) add(core)
            addAll(words.filterNot { it.all(Char::isDigit) })
        }
        val nameScore = candidates.filter { it.isNotBlank() && text.contains(it, true) }.maxOfOrNull { it.length } ?: 0
        val tailMatched = tail != null && (tail in suffixes || suffixes.any { text == it })
        val tailConflict = tail != null && suffixes.isNotEmpty() && !tailMatched
        if (inputSpecifiesBank && nameScore == 0) return@mapNotNull null
        if (nameScore > 0 || tailMatched) {
            Triple(a, nameScore + (if (tailMatched) 100 else 0) + (if (words.any { it !in suffixes && it in text }) 30 else 0), tailConflict)
        } else null
    }
    // If the user gave a 4-digit tail and at least one matched-by-name account has a conflicting tail
    // while none matched that tail, do not silently fall back to an untailed account of the same bank.
    val hasTailHit = tail != null && rawCandidates.any { !it.third && it.second >= 100 }
    val hasTailConflict = tail != null && rawCandidates.any { it.third }
    if (tail != null && hasTailConflict && !hasTailHit) return emptyList()
    val scores = rawCandidates.filterNot { it.third }.map { it.first to it.second }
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
