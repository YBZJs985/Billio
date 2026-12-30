package com.foldledger.app.core.data.autoaccounting

import android.app.Notification
import com.foldledger.app.core.model.TransactionType

internal data class BankNoticeEvidence(
    val amountMinor: Long,
    val bankName: String?,
    val cardTail: String?,
    val viaThirdParty: Boolean,
    val sourcePackage: String,
    val viaPackage: String? = null,
    val merchant: String? = null
) {
    fun displayMerchant(): String = buildString {
        append(bankName?.takeIf { it.isNotBlank() } ?: "银行卡")
        if (!cardTail.isNullOrBlank()) {
            append(" 尾号")
            append(cardTail)
        }
    }

    fun toSignal(identitySeed: String, atEpochMs: Long): ParsedPaymentSignal = ParsedPaymentSignal(
        ruleId = (if (viaThirdParty) "bank-notice-thirdparty-v1" else "bank-notice-direct-v1") +
            if (BankNoticeParser.isSms(sourcePackage)) "-sms" else "",
        sourcePackage = PaymentSource.BANK_CARD.packageName,
        detectedType = TransactionType.EXPENSE,
        amountMinor = amountMinor,
        merchant = merchant,
        paymentChannel = displayMerchant(),
        dedupKey = PaymentReceiptRules.identityKey(PaymentSource.BANK_CARD, "$sourcePackage:$identitySeed"),
        capturedAtEpochMs = atEpochMs,
        viaPackage = viaPackage
    )
}

/**
 * 纯本地银行动账通知解析器（支持主流商业银行 App、云闪付及系统短信银行动账通知）。
 * 严禁保存通知原文、严禁上传数据，仅提取确定性的单笔消费金额与脱敏发卡行/尾号信息。
 */
internal object BankNoticeParser {
    private val bankAppPackages: Map<String, String> = mapOf(
        "com.unionpay" to "云闪付",
        "com.icbc" to "工商银行",
        "com.icbc.im" to "工商银行",
        "com.chinamworld.main" to "建设银行",
        "com.android.bankabc" to "农业银行",
        "com.chinamworld.bocmbci" to "中国银行",
        "cmb.pb" to "招商银行",
        "com.cmbchina.ccd.pluto.cmbActivity" to "招商银行",
        "com.bankcomm.Bankcomm" to "交通银行",
        "com.yitong.mbank.psbc" to "邮储银行",
        "com.pingan.paces.ccms" to "平安银行",
        "cn.com.spdb.mobilebank.per" to "浦发银行",
        "com.ecitic.bank.mobile" to "中信银行",
        "com.cib.cibmb" to "兴业银行",
        "com.cebbank.mobile.cemb" to "光大银行",
        "cn.com.cmbc.newmbank" to "民生银行",
        "com.cgbchina.xpt" to "广发银行",
        "com.hxb.mobilebank" to "华夏银行",
        "com.bankofbeijing.mobilebanking" to "北京银行",
        "com.hzbank.hzbank.per" to "杭州银行"
    )

    private val smsPackages: Set<String> = setOf(
        "com.android.mms",
        "com.google.android.apps.messaging",
        "com.miui.mms",
        "com.samsung.android.messaging",
        "com.hihonor.mms",
        "com.huawei.mms"
    )

    private val bankServiceNumbers = listOf(
        "95588" to "工商银行",
        "95533" to "建设银行",
        "95599" to "农业银行",
        "95566" to "中国银行",
        "95555" to "招商银行",
        "95559" to "交通银行",
        "95580" to "邮储银行",
        "95511" to "平安银行",
        "95528" to "浦发银行",
        "95558" to "中信银行",
        "95561" to "兴业银行",
        "95595" to "光大银行",
        "95568" to "民生银行",
        "95508" to "广发银行",
        "95577" to "华夏银行",
        "95526" to "北京银行",
        "95398" to "杭州银行",
        "95516" to "云闪付"
    )

    private val bankNamePatterns = listOf(
        "工商银行", "工行", "建设银行", "建行", "农业银行", "农行", "中国银行", "中行",
        "招商银行", "招行", "交通银行", "交行", "邮储银行", "邮政储蓄", "平安银行",
        "浦发银行", "中信银行", "兴业银行", "光大银行", "民生银行", "广发银行",
        "华夏银行", "北京银行", "杭州银行", "上海银行", "宁波银行", "南京银行", "云闪付", "银联"
    )

    private val excludeKeywords = listOf(
        "验证码", "校验码", "动态码", "动态密码", "交易密码", "登录", "登入",
        "限额", "签约", "绑定", "解绑", "开通", "关闭", "变更", "修改",
        "处理中", "待支付", "支付中", "扣款中", "即将", "待扣款", "失败", "未成功", "未完成", "已取消", "取消", "撤销", "冲正", "退回", "退款", "退货",
        "收入", "入账", "转入", "收款", "到账", "工资", "代发", "分红", "结息", "返现", "奖励",
        "还款", "账单已出", "账单金额", "本期账单", "逾期", "额度调整", "提额",
        "优惠券", "抽奖", "立减金", "活动", "理财", "基金", "申购", "赎回"
    )

    private val expenseKeywords = listOf(
        "消费", "支出", "扣款", "付款", "快捷支付", "网上支付", "网上消费", "网银支付",
        "刷卡", "POS", "银联支付", "缴费", "转出", "扣划", "代扣", "乘车扣款", "过闸", "刷码"
    )

    private val thirdPartyKeywords = listOf(
        "支付宝", "财付通", "微信支付", "微信", "美团支付", "京东支付", "抖音支付", "网联", "云闪付"
    )

    // 先剔除“余额 / 可用余额(人民币) / 剩余额度 / 限额”等干扰数字，避免把卡内余额错当消费金额
    private val balanceSegmentRegex = Regex(
        """(?:活期|账户|卡内|当前|可用|账单|剩余|单笔|日累计)?(?:余额|额度|可用额|限额)[为是：:\s(（]*(?:人民币|RMB|CNY|[¥￥])?[)）\s]*[0-9,]+(?:\.[0-9]{1,2})?\s*元?""",
        RegexOption.IGNORE_CASE
    )
    private val tailRegex = Regex("""(?:尾号[为是\s*(\[]*(\d{4})|(?:卡号|账号)[^\d]{0,4}[0-9]{0,6}\*+(\d{4})|(?:账户|卡号|账号)[^\d]{0,6}(\d{4})(?!\d))""")
    private const val NUMBER = """(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?"""
    private const val UNIT = """(?:人民币|RMB|CNY)"""
    // 招行的 App 和信用卡短信都可能写成“消费 12.34 人民币”。保留完整数字边界，
    // 防止 1234 被截成 123，或把相邻的信用卡尾号当成交易金额。
    private val amountRegex = Regex(
        """(?<![\d.,+＋−-])(?:$UNIT|[¥￥])\s*($NUMBER)(?![\d.]|,\d)\s*元?""" +
            """|(?:消费|支出|扣款|付款|支付|刷卡|代扣|转出|缴费|金额)[^\d¥￥+＋−-]{0,6}($NUMBER)\s*(?:元|$UNIT(?:元)?)""" +
            """|(?<![\d.,+＋−-])((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)\.[0-9]{2})\s*元""",
        RegexOption.IGNORE_CASE
    )
    private val suffix = Regex("""\d\s*$UNIT""", RegexOption.IGNORE_CASE)
    private val unsafeSuffix = Regex("预授权|预扣|预计|将于|待确认|待付款|未付款|未消费|拟消费|尝试|不足|累计|合计|总计|共计|汇总|本月消费|本期消费|消费满|满额|可消费|美元|港元|日元|外币|元起|返还|退还|已退|拒绝|不成功|已失效|交易关闭|免单|广告|https?://")

    fun isSms(packageName: String) = packageName in smsPackages

    fun isBankNoticePackage(packageName: String): Boolean =
        packageName in bankAppPackages || packageName in smsPackages

    fun readNotification(
        packageName: String,
        notification: Notification,
        posted: Long,
        now: Long,
        connectedAt: Long,
        newPost: Boolean
    ): Pair<String, BankNoticeEvidence?> {
        if (!isBankNoticePackage(packageName)) return "非银行通知来源" to null
        val whenAt = notification.`when`
        if (!newPost || posted < connectedAt || now - posted !in 0L..600_000L ||
            (whenAt > 0L && whenAt !in (posted - 600_000L)..(posted + 5_000L))
        ) {
            return "忽略旧银行通知或重复更新" to null
        }
        if (notification.flags and (
                Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE
                ) != 0 || notification.visibility == Notification.VISIBILITY_SECRET
        ) {
            return "跳过汇总、常驻或隐私隐藏通知" to null
        }
        val extras = notification.extras ?: return "通知无可用字段" to null
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val shortText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val body = if (bigText.length >= shortText.length) bigText else shortText
        if (body.length !in 6..360) return "银行通知正文长度不在有效范围" to null
        return analyze(packageName, title, body)
    }

    fun parse(packageName: String, title: String, body: String): BankNoticeEvidence? =
        analyze(packageName, title, body).second

    private fun analyze(packageName: String, title: String, body: String): Pair<String, BankNoticeEvidence?> {
        if (!isBankNoticePackage(packageName)) return "非银行通知来源" to null
        val combined = "$title $body".replace('\n', ' ').replace('\r', ' ').trim()
        if (combined.length < 6 || combined.length > 420) return "银行通知正文长度不在有效范围" to null

        // 1. 强排除验证码、入账、退款、失败、账单提醒、广告等非支出通知
        if (excludeKeywords.any { combined.contains(it, ignoreCase = true) }) return "非支出或交易未完成" to null

        // 2. 短信通道必须明确携带银行标识（955xx 服务号、银行名称或银行卡/尾号特征），彻底过滤普通短信
        val isSms = packageName in smsPackages
        val resolvedBank = detectBankName(packageName, title, body)
        val hasCardMarker = combined.contains("尾号") || combined.contains("储蓄卡") ||
            combined.contains("借记卡") || combined.contains("信用卡") || combined.contains("银行卡")
        if (isSms && resolvedBank == null && !hasCardMarker) return "短信来源不明确" to null

        // 3. 必须命中支出动账关键词
        if (expenseKeywords.none { combined.contains(it, ignoreCase = true) }) return "没有支出关键词" to null

        // 4. 剔除余额/额度数字片段后，在标题与正文中提取唯一消费金额
        val stripped = balanceSegmentRegex.replace(combined, " ")
        val postfixed = suffix.containsMatchIn(stripped)
        if (postfixed) {
            if (unsafeSuffix.containsMatchIn(stripped)) return "非支出或交易未完成" to null
            if (isSms && (resolvedBank == null || !hasCardMarker ||
                    (title.removePrefix("+86").removePrefix("86") !in bankServiceNumbers.map { it.first } &&
                        !(title in setOf("招商银行信用卡", "招商银行", "招行信用卡") && "【招商银行】" in body))))
                return "短信来源不明确" to null
            if (suffix.findAll(stripped).count() > 1 || amountRegex.findAll(stripped).count() > 1) return "存在多个消费金额" to null
        }
        val amounts = amountRegex.findAll(stripped)
            .mapNotNull { m ->
                val raw = m.groupValues.drop(1).firstOrNull { it.isNotBlank() } ?: return@mapNotNull null
                PaymentReceiptRules.parseMinor(raw)
            }
            .distinct()
            .toList()
        if (amounts.size > 1) return "存在多个消费金额" to null
        val minor = amounts.singleOrNull()?.takeIf { it > 0L } ?: return "缺少有效金额" to null

        val cardTail = tailRegex.find(combined)?.let { m ->
            m.groupValues.drop(1).firstOrNull { it.isNotBlank() }
        }
        val viaThirdParty = thirdPartyKeywords.any { combined.contains(it, ignoreCase = true) }
        val merchant = extractMerchant(stripped, resolvedBank)
        val format = if (postfixed) "币种后置" else "标准金额"
        return "已匹配银行卡支出动账 · $format" to BankNoticeEvidence(
            amountMinor = minor,
            bankName = resolvedBank,
            cardTail = cardTail,
            viaThirdParty = viaThirdParty,
            sourcePackage = packageName,
            viaPackage = listOfNotNull(
                PaymentSource.ALIPAY.takeIf { "支付宝" in combined },
                PaymentSource.WECHAT.takeIf { "微信" in combined || "财付通" in combined }
            ).singleOrNull()?.packageName,
            merchant = merchant
        )
    }

    private val bankMerchantPatterns = listOf(
        Regex("""(?:交易商户|消费商户|特约商户|收款方|收款商户|商户名称|商户)[：:\s]+([^，。,！!；;\r\n¥￥]{2,36})"""),
        Regex("""(?:在|于)\s*([^，。,！!；;\s¥￥]{2,32}?)\s*(?:消费|付款|支付|刷卡|扣款|支出)"""),
        Regex("""向\s*([^，。,！!；;\s¥￥]{2,32}?)\s*(?:付款|支付|转账)""")
    )

    private val dateLikeInBank = Regex("""\d{2,4}年|\d{1,2}月\d{1,2}[日号]?|\d{1,2}[点时:]\d{0,2}|\d{4}[-/.]\d{1,2}""")
    private val genericBankLocations = setOf(
        "今日", "今天", "昨日", "昨天", "网上", "境外", "境内", "线上", "线下",
        "本行", "他行", "ATM", "柜面", "手机", "国内", "国外", "当地", "本地", "渠道"
    )

    private fun extractMerchant(text: String, bankName: String?): String? {
        val channelOnly = setOf(
            "支付宝", "微信", "微信支付", "财付通", "云闪付", "银联", "网联", "快捷支付",
            "网上支付", "网上消费", "网银支付", "银联支付", "银行卡", "信用卡", "储蓄卡", "借记卡",
            "美团支付", "京东支付", "抖音支付", "手机银行", "网上银行", "POS", "消费", "支出", "扣款"
        )
        for (pattern in bankMerchantPatterns) {
            val raw = pattern.find(text)?.groupValues?.getOrNull(1)?.trim()
                ?.trim('(', '（', ')', '）', '【', '】', ' ', '：', ':') ?: continue
            // 去掉前导支付渠道前缀（例如 "财付通-星巴克" / "支付宝-瑞幸咖啡" -> "星巴克" / "瑞幸咖啡"）
            val strippedPrefix = raw.replace(Regex("""^(?:财付通|支付宝|微信支付|微信|银联|网联|云闪付|美团支付|京东支付)[-—·/：\s]+"""), "").trim()
            val candidate = strippedPrefix.ifEmpty { raw }
            if (candidate.length !in 2..36) continue
            if (candidate in channelOnly || candidate in genericBankLocations || candidate == bankName || bankNamePatterns.any { candidate == it }) continue
            if (com.foldledger.app.core.data.TransactionIconMatcher.isChannel(candidate)) continue
            if (dateLikeInBank.containsMatchIn(candidate)) continue
            if (Regex("""\d{6,}|尾号|余额|额度|人民币|RMB|CNY|[¥￥]|\d+\.\d{2}""").containsMatchIn(candidate)) continue
            if (!candidate.any(Char::isLetter)) continue
            return TransitAutoDebit.normalizeHangzhouTransitMerchant(candidate)
        }
        return TransitAutoDebit.extractHangzhouTransitMerchant(text)
    }

    fun incomeChannel(pkg: String, title: String, body: String): String? {
        val bank = if (isSms(pkg)) {
            val number = title.removePrefix("+86").removePrefix("86")
            bankServiceNumbers.firstOrNull { it.first == number }?.second
        } else bankAppPackages[pkg]
        if (bank == null) return null
        val tail = tailRegex.find(body)?.groupValues?.drop(1)?.firstOrNull { it.length == 4 }
        return if (tail == null) bank else "$bank 尾号$tail"
    }

    private fun detectBankName(packageName: String, title: String, body: String): String? {
        bankAppPackages[packageName]?.let { return it }
        val combined = "$title $body"
        bankServiceNumbers.firstOrNull { (code, _) -> combined.contains(code) }?.let { return it.second }
        bankNamePatterns.firstOrNull { combined.contains(it) }?.let { return normalizeShortBankName(it) }
        return null
    }

    private fun normalizeShortBankName(name: String): String = when (name) {
        "工行" -> "工商银行"
        "建行" -> "建设银行"
        "农行" -> "农业银行"
        "中行" -> "中国银行"
        "招行" -> "招商银行"
        "交行" -> "交通银行"
        "邮政储蓄" -> "邮储银行"
        else -> name
    }
}
