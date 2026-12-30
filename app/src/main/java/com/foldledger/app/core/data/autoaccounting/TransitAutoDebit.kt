package com.foldledger.app.core.data.autoaccounting

import android.app.Notification
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.model.TransactionType

internal data class TransitNoticeEvidence(
    val amountMinor: Long,
    val merchant: String,
    val paymentChannel: String,
    val sourcePackage: String,
    val isHangzhouTransit: Boolean,
    val note: String? = null
) {
    fun toSignal(effectiveSource: PaymentSource, identitySeed: String, atEpochMs: Long): ParsedPaymentSignal =
        ParsedPaymentSignal(
            ruleId = if (isHangzhouTransit) "transit-hzsmk-auto-v1" else "transit-nfc-auto-v1",
            sourcePackage = effectiveSource.packageName,
            detectedType = TransactionType.EXPENSE,
            amountMinor = amountMinor,
            merchant = merchant,
            product = note,
            paymentChannel = paymentChannel,
            dedupKey = PaymentReceiptRules.identityKey(effectiveSource, "transit:$sourcePackage:$identitySeed"),
            capturedAtEpochMs = atEpochMs
        )
}

/**
 * 杭州市民卡 / 杭州通 / 杭州地铁 / 杭州公交 / 杭州水上巴士 自动扣款与 NFC 刷卡识别。
 *
 * 覆盖四类真实扣款来源：
 * 1. 杭州市民卡 App (com.smk) / 杭州地铁 App (com.dtdream.hzmetro)
 * 2. 主流手机厂商钱包 NFC 交通卡刷卡通知 (OPPO/荣耀/华为/小米/vivo)
 * 3. 微信支付 / 支付宝乘车码与免密代扣通知（复用规范化商户提取）
 * 4. 银行卡 / 云闪付 / 杭州银行刷卡或闪付扣款通知（复用商户兜底）
 *
 * 仅对明确属于公共交通乘车场景、金额 <= 200 元且非疑似重复的杭州交通扣款启用直接无感入账至「交通」；
 * 市民卡在医院、药店、食堂、商超等非交通消费绝不误无感入账为交通。
 */
internal object TransitAutoDebit {
    private const val MAX_AUTO_SILENT_MINOR = 20_000L // 200.00 元，防止大额非交通消费误无感记为交通

    private val dedicatedTransitPackages: Map<String, String> = mapOf(
        "com.smk" to "杭州市民卡",
        "com.dtdream.hzmetro" to "杭州地铁"
    )

    private val nfcWalletPackages: Map<String, String> = mapOf(
        "com.finshell.wallet" to "OPPO钱包 NFC",
        "com.hihonor.wallet" to "荣耀钱包 NFC",
        "com.huawei.wallet" to "华为钱包 NFC",
        "com.mipay.wallet" to "小米钱包 NFC",
        "com.vivo.wallet" to "vivo钱包 NFC"
    )

    private val hangzhouTransitKeywords = listOf(
        "杭州市民卡", "杭州通", "杭州地铁", "杭州公交", "杭州水上巴士",
        "杭州市公共交通", "杭州市地铁", "杭州轨道交通", "钱塘通", "市民卡"
    )

    private val transitSceneMarkers = listOf(
        "地铁", "公交", "水上巴士", "轨道交通", "公共交通",
        "乘车", "过闸", "出站", "杭州通", "钱塘通", "交通卡", "公交卡", "刷码乘车", "刷卡乘车"
    )

    private val nonTransitConsumerKeywords = listOf(
        "医院", "门诊", "挂号", "药店", "药房", "诊所", "医保", "体检",
        "食堂", "超市", "便利店", "餐饮", "饭店", "餐厅", "外卖", "咖啡", "奶茶",
        "商场", "百货", "物业", "水电", "学费", "公园", "景区", "健身", "电影"
    )

    private val excludeKeywords = listOf(
        "充值", "圈存", "开卡", "办卡", "退卡", "换卡", "领卡", "迁移", "绑卡", "解绑",
        "工本费", "押金", "次卡购买", "月卡购买", "购卡",
        "验证码", "校验码", "登录", "密码", "签约", "开通免密", "关闭免密", "解约",
        "余额不足", "欠费", "待补缴", "补缴提醒", "待支付", "未支付", "支付中", "扣款中", "处理中",
        "失败", "未成功", "未完成", "已取消", "取消", "撤销", "冲正", "退回", "退款", "退还", "返还",
        "收入", "入账", "转入", "收款", "到账", "还款",
        "领取优惠券", "优惠券到账", "优惠券即将过期", "优惠券已发放", "代金券", "立减金",
        "抽奖", "积分兑换", "积分已到账", "理财", "基金", "月报", "周报", "汇总", "合计", "累计"
    )

    private val debitSuccessMarkers = listOf(
        "扣款成功", "已扣款", "自动扣款", "免密扣款", "代扣成功", "已代扣",
        "乘车扣款", "过闸扣款", "出站扣款", "刷卡扣款", "刷卡消费", "刷卡成功",
        "消费成功", "支付成功", "付款成功", "交易成功", "乘车支出", "乘车支付",
        "刷码乘车", "出站成功", "实付", "扣费", "支出"
    )

    private val balanceSegmentRegex = Regex(
        """(?:卡内|卡片|账户|电子卡|当前|可用|剩余|单笔|日累计)?(?:余额|额度|可用额|限额)(?:金额)?(?:为|是)?[：:\s(（]*(?:人民币|RMB|CNY|[¥￥])?[)）\s]*[0-9,]+(?:\.[0-9]{1,2})?\s*元?""",
        RegexOption.IGNORE_CASE
    )
    private val discountSegmentRegex = Regex(
        """(?:优惠券抵扣|优惠券|随机立减|换乘优惠|乘车优惠|优惠|立减|抵扣|满减|节省|原价|折扣)[：:\s]*(?:人民币|[¥￥])?\s*[0-9][0-9,.]*(?:元)?"""
    )
    private const val NUMBER = """(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?"""
    private val labelledAmountRegex = Regex(
        """(?:实际扣款|实付金额|实付|扣款金额|消费金额|交易金额|乘车费用|车费|扣款|扣费|支出|消费|付款|支付|金额)[：:\s]*(?:人民币|RMB|CNY|[¥￥])?\s*($NUMBER)\s*元?""",
        RegexOption.IGNORE_CASE
    )
    private val currencyAmountRegex = Regex(
        """(?:人民币|RMB|CNY|[¥￥])\s*($NUMBER)\s*元?|(?<![\d.,+＋−-])($NUMBER)\s*元""",
        RegexOption.IGNORE_CASE
    )

    fun isTransitNoticePackage(packageName: String): Boolean =
        packageName in dedicatedTransitPackages || packageName in nfcWalletPackages

    fun resolveEffectiveSource(enabled: Set<PaymentSource>): PaymentSource? = when {
        PaymentSource.BANK_CARD in enabled -> PaymentSource.BANK_CARD
        PaymentSource.ALIPAY in enabled -> PaymentSource.ALIPAY
        PaymentSource.WECHAT in enabled -> PaymentSource.WECHAT
        else -> null
    }

    /**
     * 规范化杭州公共交通商户名，把冗长公司全称和乘车码后缀统一为简洁易读的名称。
     */
    fun normalizeHangzhouTransitMerchant(raw: String): String {
        val text = raw.trim()
        if (nonTransitConsumerKeywords.any { it in text }) return text
        return when {
            "杭州地铁" in text || "杭州市地铁" in text || ("杭州" in text && "轨道交通" in text) -> "杭州地铁"
            "水上巴士" in text && ("杭州" in text || "市民卡" in text || "杭州通" in text) -> "杭州水上巴士"
            "杭州公交" in text || "杭州市公共交通" in text || ("杭州通" in text && "公交" in text) -> "杭州公交"
            "杭州通" in text -> "杭州通"
            "杭州市民卡" in text -> "杭州市民卡"
            else -> text
        }
    }

    /**
     * 从微信/支付宝/银行/市民卡通知正文中兜底识别明确的杭州市民卡/地铁公交商户。
     */
    fun extractHangzhouTransitMerchant(text: String): String? {
        if (text.isBlank() || nonTransitConsumerKeywords.any { it in text }) return null
        return when {
            "杭州地铁" in text || "杭州市地铁" in text || ("杭州" in text && "轨道交通" in text) -> "杭州地铁"
            "杭州水上巴士" in text || (("杭州市民卡" in text || "杭州通" in text) && "水上巴士" in text) -> "杭州水上巴士"
            "杭州公交" in text || "杭州市公共交通" in text -> "杭州公交"
            ("杭州市民卡" in text || "杭州通" in text) && "地铁" in text -> "杭州地铁"
            ("杭州市民卡" in text || "杭州通" in text) && "公交" in text -> "杭州公交"
            "杭州通" in text -> "杭州通"
            "杭州市民卡" in text -> "杭州市民卡"
            "市民卡" in text && transitSceneMarkers.any { it in text } -> "杭州市民卡"
            else -> null
        }
    }

    fun isHangzhouTransitText(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        if (nonTransitConsumerKeywords.any { it in text }) return false
        return hangzhouTransitKeywords.any { it in text }
    }

    private fun hasNonTransitMarker(vararg texts: String?): Boolean =
        texts.any { text -> !text.isNullOrBlank() && nonTransitConsumerKeywords.any { it in text } }

    fun isHangzhouTransitSignal(signal: ParsedPaymentSignal): Boolean {
        if (signal.detectedType != TransactionType.EXPENSE) return false
        if (signal.amountMinor !in 1L..MAX_AUTO_SILENT_MINOR) return false
        if (hasNonTransitMarker(signal.merchant, signal.product, signal.paymentChannel)) return false
        if (signal.ruleId.startsWith("transit-hzsmk-")) return true
        return isHangzhouTransitText(signal.merchant) ||
            isHangzhouTransitText(signal.product) ||
            isHangzhouTransitText(signal.paymentChannel)
    }

    fun isHangzhouTransitRecord(record: PendingAutoRecordEntity): Boolean {
        if (record.detectedType != TransactionType.EXPENSE) return false
        if (record.amountMinor !in 1L..MAX_AUTO_SILENT_MINOR) return false
        if (hasNonTransitMarker(record.merchant, record.suggestedNote, record.paymentChannel)) return false
        if (record.ruleId.startsWith("transit-hzsmk-")) return true
        return isHangzhouTransitText(record.merchant) ||
            isHangzhouTransitText(record.suggestedNote) ||
            isHangzhouTransitText(record.paymentChannel)
    }

    /**
     * 杭州市民卡/杭州公共交通自动扣款默认直接无感记账（即使全局为确认模式，也不打断通勤刷卡体验）。
     * 保护条件：必须是支出、非疑似重复、金额处于合理公交地铁范围（<= 200 元）、非医院/商超等消费，且未处于手动金额模式。
     */
    fun shouldAutoSilent(record: PendingAutoRecordEntity, mode: AutoAccountingMode): Boolean {
        if (mode == AutoAccountingMode.MANUAL_AMOUNT) return false
        if (record.sourcePackage == PaymentSource.MERCHANT_APP.packageName) return false
        if (record.possibleId != null) return false
        return isHangzhouTransitRecord(record)
    }

    fun readNotification(
        packageName: String,
        notification: Notification,
        posted: Long,
        now: Long,
        connectedAt: Long,
        newPost: Boolean
    ): Pair<String, TransitNoticeEvidence?> {
        if (!isTransitNoticePackage(packageName)) return "非市民卡或NFC交通卡来源" to null
        val whenAt = notification.`when`
        if (!newPost || posted < connectedAt || now - posted !in -5_000L..600_000L ||
            (whenAt > 0L && whenAt !in (posted - 600_000L)..(posted + 15_000L))
        ) {
            return "忽略旧交通通知或重复更新" to null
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
        if (body.length !in 4..360) return "交通通知正文长度不在有效范围" to null
        return analyze(packageName, title, body)
    }

    fun parse(packageName: String, title: String, body: String): TransitNoticeEvidence? =
        analyze(packageName, title, body).second

    private fun analyze(packageName: String, title: String, body: String): Pair<String, TransitNoticeEvidence?> {
        if (!isTransitNoticePackage(packageName)) return "非市民卡或NFC交通卡来源" to null
        val combined = "$title $body".replace('\n', ' ').replace('\r', ' ').trim()
        if (combined.length < 4 || combined.length > 420) return "交通通知正文长度不在有效范围" to null
        if (excludeKeywords.any { combined.contains(it, ignoreCase = true) }) {
            return "命中充值、失败、退款或非扣款提醒" to null
        }
        if (nonTransitConsumerKeywords.any { it in combined }) {
            return "命中市民卡非交通消费场景" to null
        }
        val isMetroApp = packageName == "com.dtdream.hzmetro"
        if (!isMetroApp && transitSceneMarkers.none { it in combined }) {
            return "通知不属于公交地铁或交通卡乘车扣款" to null
        }
        if (debitSuccessMarkers.none { it in combined }) {
            return "缺少乘车或刷卡扣款成功语义" to null
        }

        val stripped = balanceSegmentRegex.replace(combined, " ").let { discountSegmentRegex.replace(it, " ") }
        val labelled = labelledAmountRegex.findAll(stripped)
            .mapNotNull { m -> m.groupValues.getOrNull(1)?.let(PaymentReceiptRules::parseMinor) }
            .filter { it > 0L }
            .distinct()
            .toList()
        val general = currencyAmountRegex.findAll(stripped)
            .mapNotNull { m -> m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.let(PaymentReceiptRules::parseMinor) }
            .filter { it > 0L }
            .distinct()
            .toList()
        val minor = when {
            labelled.size == 1 -> labelled.single()
            labelled.size > 1 -> return "存在多个扣款金额" to null
            general.size == 1 -> general.single()
            general.size > 1 -> return "存在多个消费金额" to null
            else -> return "缺少有效扣款金额" to null
        }

        val hzMerchant = extractHangzhouTransitMerchant(combined)
        val isHangzhou = hzMerchant != null || packageName in dedicatedTransitPackages
        val merchant = hzMerchant ?: when (packageName) {
            "com.dtdream.hzmetro" -> "杭州地铁"
            "com.smk" -> when {
                "地铁" in combined -> "杭州地铁"
                "水上巴士" in combined -> "杭州水上巴士"
                "公交" in combined -> "杭州公交"
                else -> "杭州市民卡"
            }
            else -> when {
                "地铁" in combined -> "地铁刷卡"
                "公交" in combined -> "公交刷卡"
                else -> "交通卡刷卡"
            }
        }
        val channel = dedicatedTransitPackages[packageName] ?: nfcWalletPackages[packageName] ?: "交通卡"
        val note = when {
            merchant == "杭州地铁" && ("市民卡" in combined || "杭州通" in combined || packageName == "com.smk") -> "杭州市民卡 · 地铁"
            merchant == "杭州公交" && ("市民卡" in combined || "杭州通" in combined || packageName == "com.smk") -> "杭州市民卡 · 公交"
            merchant == "杭州水上巴士" -> "杭州市民卡 · 水上巴士"
            else -> merchant
        }
        return "已匹配交通自动扣款" to TransitNoticeEvidence(
            amountMinor = minor,
            merchant = merchant,
            paymentChannel = channel,
            sourcePackage = packageName,
            isHangzhouTransit = isHangzhou,
            note = note
        )
    }
}
