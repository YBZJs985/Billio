package com.foldledger.app.core.data.autoaccounting

import android.app.Notification
import android.os.Build

/**
 * 独立的通知栏支付回执解析。
 *
 * 支持微信支付/支付宝服务通知中的金额、少数带商户名的句式，转账转出和明确到账的现金红包。
 * 只读取新通知的标题和正文，不读取历史通知列表、不保存通知原文。
 */
internal object PaymentNoticeParser {
    data class Result(
        val reason: String,
        val amountMinor: Long? = null,
        val merchant: String? = null,
        val kind: PaymentKind = PaymentKind.MERCHANT,
        val manualAmount: Boolean = false,
        val reference: String? = null,
        val product: String? = null,
        val packetIncome: Boolean = false,
        val familyRule: String? = null
    )

    private val referenceLabel = Regex(
        """(?:^|[\s，,。；;])(?:支付单号|支付订单号|交易单号|交易号|转账单号|红包单号)\s*[：:]\s*([A-Za-z0-9-]{8,80})(?=$|[\s，,。；;])"""
    )
    private val wechatTitles = setOf("微信支付", "微信支付凭证", "微信支付助手", "微信支付通知")
    private val alipayTitles = setOf(
        "支付宝", "支付宝通知", "支付宝支付", "支付宝账单", "支付宝消息",
        "支付助手", "支付消息", "付款成功", "支付成功", "交易成功", "扣款成功",
        "支出提醒", "支出通知", "交易提醒", "交易通知", "账单提醒", "账单通知",
        "消费提醒", "消费通知", "付款提醒", "付款通知", "支付提醒", "支付通知",
        "扣款提醒", "扣款通知", "自动扣款提醒", "动账提醒", "动账通知",
        "花呗", "花呗支付", "花呗扣款", "花呗消费提醒", "花呗消费通知", "蚂蚁花呗",
        "免密支付", "自动扣款", "乘车扣款", "公交乘车", "地铁乘车"
    )
    private val titleHints = setOf("支付", "付款", "支出", "扣款", "交易", "账单", "转账", "红包", "消费", "动账", "花呗")
    private val incoming = listOf("闲鱼交易收款", "钱款已打入", "卖出到账", "货款到账", "已入账", "成功收款", "收款成功", "收款到账", "已收款", "已收钱", "收到转账", "向您转账", "向你转账", "转账给您", "转账给你", "已到账", "转账到账",
        "向你付款", "向您付款", "向我付款", "收到红包", "领取红包", "已领取", "领取成功", "抢红包", "转入")
    private val failure = listOf("支付失败", "付款失败", "交易失败", "扣款失败", "代扣失败", "未成功", "扣款异常",
        "转账失败", "发送失败", "红包发送失败",
        "已取消", "取消支付", "取消付款", "取消转账", "支付取消", "付款取消", "已撤销", "交易关闭",
        "已退款", "退款成功", "退回", "退还", "返还", "退钱", "冲正",
        "待支付", "未支付", "支付中", "付款中", "处理中", "等待支付", "待付款", "未完成", "验证码")
    private val nonPayment = listOf(
        "领取优惠", "领优惠券", "领取优惠券", "送优惠券", "优惠券到账", "优惠券已到账", "优惠券即将过期",
        "专享优惠券", "满减券", "代金券", "红包到账", "抽奖", "立享", "享最高", "可享", "元起", "最高", "返现",
        "收入", "退款", "退货", "提现",
        "借款", "贷款", "还款成功", "还款已成功", "成功还款", "还款提醒",
        "即将", "预计", "将于", "将在", "将会", "将扣", "将从", "明日", "明天", "次日",
        "待扣款", "待扣", "扣款中", "可消费", "可支付", "消费满", "满额", "请支付", "请付款", "申请你代付", "请你付款",
        "开通免密", "签约免密", "免密签约", "关闭免密", "已关闭", "取消免密", "取消自动扣款", "解约",
        "账单已出", "本期账单", "账单金额", "账单详情", "历史账单", "累计", "共支出", "合计", "汇总", "月报", "周报", "限额",
        "余额不足", "理财", "基金"
    )
    private val bodyOnlyNonPayment = listOf("自动续费提醒", "自动扣款提醒", "扣款提醒")
    private val successMarkers = listOf(
        "支付成功", "付款成功", "交易成功", "已支付", "已付款", "付款完成", "完成支付", "成功支付", "成功付款",
        "支出", "扣款成功", "已扣款", "代扣成功", "已代扣", "消费成功", "已消费", "花呗消费", "余额宝消费",
        "免密/自动扣款支付", "自动扣款支付", "免密扣款", "已自动扣款", "自动续费成功", "续费成功", "付款给",
        "乘车扣款", "过闸扣款", "出站扣款", "刷卡扣款", "刷卡消费", "刷码乘车", "乘车支出", "乘车支付",
        "转账成功", "转账完成", "转账已成功", "已转账", "转账已发出", "转账给", "红包已发出", "红包已发送",
        "已向"
    ) + sentPacketMarkers
    private val autoDebitPaid = Regex(
        """有一笔[0-9,.]+元的?(?:免密|自动扣款|代扣|消费|付款|支付|扣款|支出|交易)|""" +
            """(?:通过|使用)[^，。]{1,16}(?:付款|支付|消费|扣款)了?(?:人民币|[¥￥])?[0-9]|""" +
            """(?:向|给)[^，。¥￥]{1,24}(?:付款|支付)了?(?:人民币|[¥￥])?[0-9]|""" +
            """在[^，。]{1,24}(?:消费|付款|支付)了?(?:人民币|[¥￥])?[0-9]|""" +
            """(?:消费|扣款|付款|支付)(?:了(?:人民币|[¥￥])?|(?:人民币|[¥￥]))[0-9]+(?:\.[0-9]{1,2})?元?"""
    )
    private val packetExcluded = Regex("待领取|未领取|已领完|待收|未到账|将到账|待到账|已退|退还|退回|退款|退钱|返还|撤回|过期|失效|待发|失败|优惠|立减|抵扣|消费红包|商家红包|代金券|活动红包|返现|奖励|广告|抽奖|最高|美元|港元|日元|积分|元起|转账|外币|[$€]")
    private val credited = Regex("^(?:你|您)?(?:已)?(?:收到(?:了)?(?:微信|支付宝|现金|普通|群)?红包|(?:微信|支付宝|现金|普通|群)?红包(?:已到账|已存入零钱|已存入余额|已入账)|(?:领取|抢到)了?[^，。；:：]{0,20}红包.*(?:已到账|已存入零钱|已存入余额))")
    private val packetMoney = Regex("""(?<![0-9.,+-])(?:人民币|[¥￥])?[0-9]+(?:\.[0-9]{1,2})?(?:元|(?<=[0-9])(?![0-9.]))""")
    private val yuanAmount = Regex("""((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?)元""")
    private val labelledAmount = Regex("""(?:实付金额|付款金额|支付金额|转账金额|红包金额|红包总额|总金额|实际扣款|扣款金额|消费金额|交易金额|支出|扣款|消费|金额)[：:\s]*(?:人民币|[¥￥])?\s*((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?)""")
    private val amountToken = Regex("""(?:[¥￥]|人民币)\s*((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?)""")

    private val countPrefix = Regex("""^[\[【(（]\d+条[\]】)）]""")

    private fun compact(value: CharSequence?) = value?.toString().orEmpty()
        .filterNot { it.isWhitespace() || it == '\u200B' || it == '\u00A0' }

    private fun cleanTitle(raw: String): String = countPrefix.replace(compact(raw), "")

    internal fun isTrustedAlipayTitle(raw: String): Boolean {
        val title = cleanTitle(raw)
        return title in alipayTitles || AlipayFamily.serviceTitle(title) ||
            title in setOf("小荷包", "蚂蚁小荷包", "支付宝小荷包", "小荷包转入成功", "小荷包扣款成功", "花呗还款成功", "还款成功")
    }

    internal fun isAcceptedTitle(source: PaymentSource, raw: String): Boolean = titleAccepted(source, raw)

    private fun titleAccepted(source: PaymentSource, raw: String): Boolean {
        val title = cleanTitle(raw)
        if (strictTitle(source, title)) return true
        return title.length <= 20 && titleHints.any { it in title } && !title.contains("聊天") && !title.contains("群聊")
    }

    private fun strictTitle(source: PaymentSource, raw: String): Boolean {
        val title = cleanTitle(raw)
        if (title.contains("聊天") || title.contains("群聊")) return false
        if (source == PaymentSource.ALIPAY && AlipayFamily.serviceTitle(title)) return true
        return when (source) {
            PaymentSource.WECHAT -> title in wechatTitles
            PaymentSource.ALIPAY -> title in alipayTitles
            else -> false
        }
    }

    internal fun visibleBody(n: Notification): String? {
        if (n.visibility == Notification.VISIBILITY_SECRET) return null
        val extras = n.extras ?: return null
        if (Build.VERSION.SDK_INT >= 28 && extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return null
        if (extras.containsKey(Notification.EXTRA_MESSAGES) || extras.containsKey(Notification.EXTRA_CONVERSATION_TITLE) ||
            extras.containsKey(Notification.EXTRA_REMOTE_INPUT_HISTORY) ||
            n.actions?.any { !it.remoteInputs.isNullOrEmpty() } == true) return null
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)
            ?: return null
        val value = text.toString()
        if (value.length !in 2..300) return null
        return value
    }

    private fun kindOf(text: String): PaymentKind {
        val explicitPacketPayee = "收款方：微信红包" in text || "收款方:微信红包" in text ||
            "收款方：支付宝红包" in text || "收款方:支付宝红包" in text
        val otherMerchantPayee = !explicitPacketPayee &&
            (Regex("""(?:收款方|商户|商家)[：:]""").containsMatchIn(text) || Regex("""使用.{0,8}红包""").containsMatchIn(text))
        val outgoingPacket = sentPacketMarkers.any { it in text } ||
            (explicitPacketPayee && !packetExcluded.containsMatchIn(text)) ||
            (("微信红包" in text || "支付宝红包" in text) &&
                !otherMerchantPayee &&
                !packetExcluded.containsMatchIn(text) &&
                listOf("支付成功", "付款成功", "交易成功", "已支付", "已付款", "支出", "扣款成功").any { it in text })
        val outgoingTransfer = Regex("""已向[^，。¥￥]{1,40}转账""").containsMatchIn(text) ||
            listOf("转账成功", "转账完成", "转账已成功", "已转账", "转账已发出", "转账给", "待对方确认收款",
            "待对方收钱", "已转出", "向对方转账").any { it in text }
        return when {
            outgoingPacket -> PaymentKind.RED_PACKET
            outgoingTransfer -> PaymentKind.TRANSFER
            else -> PaymentKind.MERCHANT
        }
    }

    private val balanceSegment = Regex(
        """(?:活期|账户|卡内|当前|可用|账单|剩余|单笔|日累计|花呗)?(?:余额|额度|可用额|限额)(?:金额)?(?:为|是)?[：:\s(（]*(?:人民币|RMB|CNY|[¥￥])?[)）\s]*[0-9,]+(?:\.[0-9]{1,2})?\s*元?""",
        RegexOption.IGNORE_CASE
    )
    private val discountClause = Regex("""(?:优惠券抵扣|优惠券|随机立减|优惠|立减|抵扣|满减|节省|原价|积分|红包|折扣)[：:]?\s*(?:[¥￥]|人民币)?\s*[0-9][0-9,.]*(?:元)?""")

    private fun amountsFrom(text: String, kind: PaymentKind): List<Long> {
        val withoutBalance = balanceSegment.replace(text, " ")
        val cleaned = if (kind == PaymentKind.RED_PACKET) withoutBalance else withoutBalance.replace(discountClause, " ")
        val values = linkedSetOf<String>()
        labelledAmount.findAll(cleaned).forEach { values += it.groupValues[1] }
        amountToken.findAll(cleaned).forEach { values += it.groupValues[1] }
        yuanAmount.findAll(cleaned).forEach { values += it.groupValues[1] }
        return values.mapNotNull { PaymentReceiptRules.parseMinor(it) }.distinct()
    }

    private val excludedMerchantTokens = setOf(
        "支付宝", "微信", "微信支付", "花呗", "借呗", "余额", "余额宝", "零钱", "零钱通",
        "银行卡", "信用卡", "储蓄卡", "借记卡", "财付通", "云闪付", "付款", "支付", "消费", "支出"
    )
    private val dateLikeMerchant = Regex("""\d{2,4}年|\d{1,2}月\d{1,2}[日号]|\d{1,2}[点时分]""")

    private fun merchantFrom(source: PaymentSource, text: String): String? {
        val cleaned = balanceSegment.replace(text, " ").replace(discountClause, " ")
        val patterns = listOf(
            Regex("""(?:商户全称|商户名称|商家名称|收款商户|交易对方|收款方|收款人|商户|商家|付款给)[：:\s]+([^，。,！!；;\s\r\n¥￥]{1,40})"""),
            Regex("""(?:向|给)\s*([^，。,！!；;\s¥￥]{1,30}?)\s*(?:付款|支付|转账|消费)"""),
            Regex("""(?<![现存])在\s*([^，。,！!；;\r\n¥￥]{1,40}?)\s*有一笔"""),
            Regex("""(?<![现存])在\s*([^，。,！!；;\r\n¥￥]{1,40}?)\s*(?:消费|付款|支付|扣款)"""),
            Regex("""(?:已支付|付款给)\s*([^，。,！!；;\s¥￥]{1,30})""")
        )
        val found = patterns.firstNotNullOfOrNull { pattern ->
            pattern.find(cleaned)?.groupValues?.getOrNull(1)?.trim()
                ?.replace(Regex("""(?:实付|付款|支付|金额|消费|扣款|支出).*$"""), "")
                ?.trimEnd('(', '（', '：', ':', ' ')
                ?.takeIf {
                    it.length in 2..40 && it !in excludedMerchantTokens && !dateLikeMerchant.containsMatchIn(it) &&
                        !it.matches(Regex("""[0-9.,元人民币¥￥]+""")) &&
                        listOf("支出", "消费", "付款", "支付", "扣款", "余额", "元").none { w -> it == w }
                }
        }
        if (found != null) return TransitAutoDebit.normalizeHangzhouTransitMerchant(found)
        TransitAutoDebit.extractHangzhouTransitMerchant(cleaned)?.let { return it }
        return listOf("美团外卖", "美团", "饿了么", "盒马", "瑞幸咖啡", "星巴克", "滴滴出行", "京东", "淘宝",
            "拼多多", "抖音", "携程", "12306", "麦当劳", "肯德基", "霸王茶姬", "喜茶", "奈雪", "蜜雪冰城").plus(MerchantReceipts.apps.values).firstOrNull { it in cleaned }
    }

    internal fun isNew(n: Notification, posted: Long, now: Long, connectedAt: Long, fresh: Boolean): Boolean =
        fresh && posted >= connectedAt && now - posted in -5_000L..600_000L &&
            (n.`when` == 0L || n.`when` in (posted - 600_000L)..(posted + 15_000L)) &&
            n.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT or
                Notification.FLAG_FOREGROUND_SERVICE) == 0

    fun read(source: PaymentSource, n: Notification, posted: Long, now: Long, connectedAt: Long, fresh: Boolean): Result {
        if (!isNew(n, posted, now, connectedAt, fresh)) return Result("忽略旧通知或重复更新")
        if (n.visibility == Notification.VISIBILITY_SECRET) {
            return Result("跳过敏感或会话通知")
        }
        val title = n.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: return Result("没有通知标题")
        val strictService = strictTitle(source, title)
        val hasReplyAction = n.actions?.any { !it.remoteInputs.isNullOrEmpty() } == true
        // Android 11+ 上微信/支付宝服务号通知也可能带 shortcutId；仅对无回复入口的严格支付服务标题放行，普通聊天/群聊仍严格拦截。
        if (Build.VERSION.SDK_INT >= 29 && n.shortcutId != null && (!strictService || hasReplyAction)) {
            return Result("跳过敏感或会话通知")
        }
        val familyTitle = source == PaymentSource.ALIPAY && AlipayFamily.trusted(cleanTitle(title)) &&
            AlipayFamily.contains(compact(visibleBody(n)))
        if (!familyTitle && !titleAccepted(source, title)) return Result("标题不是支付服务通知")
        val categoryAllowed = n.category == null || n.category in setOf(
            Notification.CATEGORY_STATUS, Notification.CATEGORY_EVENT, Notification.CATEGORY_REMINDER
        )
        // 部分系统把服务通知归到 message；只在标题严格命中支付服务名时放行，避免读成好友聊天。
        if (!categoryAllowed && !(n.category in setOf(Notification.CATEGORY_MESSAGE, Notification.CATEGORY_SOCIAL) &&
                (familyTitle || strictService))
        ) return Result("跳过会话或非支付通知类型")
        val body = visibleBody(n) ?: return Result("通知正文缺失或属于会话")
        val reference = referenceLabel.findAll(body).map { it.groupValues[1] }.distinct().singleOrNull()
            ?.let { PaymentReceiptRules.identityKey(source, "id:$it") }
        val rawCombined = "$title " + referenceLabel.replace(body, " ")
        val combined = compact(rawCombined)
        if (combined.length > 360 || combined.any { it == '\u0000' }) return Result("通知正文超限")
        if (source == PaymentSource.ALIPAY && AlipayFamily.contains(combined)) {
            if (n.extras.containsKey(Notification.EXTRA_TEXT_LINES)) return Result("亲情卡多条通知不合并")
            return AlipayFamily.parse(cleanTitle(title), compact(referenceLabel.replace(body, " ")), reference)
        }
        if (failure.any { it in combined }) return Result("命中失败、取消、待支付或验证码")
        val packetBody = compact(referenceLabel.replace(body," "))
        if ("红包" in packetBody && (credited.containsMatchIn(packetBody) || sentPacketMarkers.any { it in packetBody })) {
            val trusted = when (source) {
                PaymentSource.WECHAT -> cleanTitle(title) in wechatTitles
                PaymentSource.ALIPAY -> cleanTitle(title) in alipayTitles
                else -> false
            }
            val credit = credited.containsMatchIn(packetBody)
            val sent = sentPacketMarkers.any { it in packetBody }
            if (!trusted || credit == sent || packetExcluded.containsMatchIn(packetBody) ||
                credit && Regex("支付成功|付款成功|支出|对方|扣款|领取你的").containsMatchIn(packetBody))
                return Result("红包状态或来源不明确")
            if (credit) {
                if (Regex("待领|还未|待拆|点击|去领|未领|未拆|可领|满减|限时|开通|过期|红包封面|[+−-]").containsMatchIn(packetBody))
                    return Result("非现金到账通知")
                val token = packetMoney.findAll(packetBody).singleOrNull()?.value
                val amount = token?.removePrefix("人民币")?.removePrefix("¥")?.removePrefix("￥")?.removeSuffix("元")
                    ?.let { PaymentReceiptRules.parseMinor(it) }
                if (token == null || amount == null || amount <= 0 ||
                    (!token.endsWith("元") && token.first() !in "¥￥人")) return Result("红包金额不明确")
                return Result("识别到红包收入",amount,if (source == PaymentSource.WECHAT) "微信红包" else "支付宝红包",
                    PaymentKind.RED_PACKET,reference=reference,packetIncome=true)
            }
        }
        if (incoming.any { it in combined }) return Result("收款、到账或领取方向，不记为支出")
        if (nonPayment.any { it in combined } || bodyOnlyNonPayment.any { it in packetBody }) {
            return Result("通知属于非支出或非支付提醒")
        }
        val compactTitle = compact(title)
        val titleHasCompleted = listOf("支付成功", "付款成功", "交易成功", "扣款成功").any { it in compactTitle }
        if (!titleHasCompleted && successMarkers.none { it in packetBody } && !autoDebitPaid.containsMatchIn(packetBody)) {
            return Result("缺少付款或转出成功语义")
        }
        val kind = kindOf(combined)
        if (kind == PaymentKind.TRANSFER && listOf("转账成功", "转账完成", "转账已成功", "已转账", "转账已发出", "转账给", "已向", "待对方确认收款").none { it in combined }) {
            return Result("无法确认转账为本人转出")
        }
        val amounts = amountsFrom(combined, kind)
        val withoutBalance = balanceSegment.replace(combined, " ")
        val labelSource = if (kind == PaymentKind.RED_PACKET) withoutBalance else withoutBalance.replace(discountClause, " ")
        val labelHint = labelledAmount.find(labelSource)?.groupValues?.getOrNull(1)
        val selected = when {
            labelHint != null -> PaymentReceiptRules.parseMinor(labelHint)?.let { listOf(it) }
            amounts.size == 1 -> amounts
            else -> emptyList()
        }
        if (amounts.size > 1 && (kind == PaymentKind.TRANSFER || selected?.size != 1)) return Result("通知出现多个金额，未自动采用")
        val merchant = when (kind) {
            PaymentKind.MERCHANT -> merchantFrom(source, rawCombined)
            PaymentKind.TRANSFER -> TransferRecipient.notice(combined) ?: if (source == PaymentSource.WECHAT) "微信转账" else "支付宝转账"
            PaymentKind.RED_PACKET -> if (source == PaymentSource.WECHAT) "微信红包" else "支付宝红包"
        }
        val product = if (kind == PaymentKind.MERCHANT)
            MerchantReceipts.product(body.split('，', '。', '；', ';', '\n').map { it.trim() }) else null
        if (selected?.size == 1) {
            return Result("识别到通知金额", selected.single(), merchant, kind, false, reference, product)
        }
        return Result("识别到支付通知但金额缺失，转手动金额", null, merchant, kind, true, reference, product)
    }
}
