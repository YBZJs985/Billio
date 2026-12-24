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
    private val alipayTitles = setOf("支付宝", "支付宝支付", "付款成功", "支付成功", "支出提醒", "交易提醒", "账单提醒")
    private val titleHints = setOf("支付", "付款", "支出", "扣款", "交易", "账单", "转账", "红包")
    private val incoming = listOf("闲鱼交易收款", "钱款已打入", "卖出到账", "货款到账", "已入账", "成功收款", "收款成功", "收款到账", "已收款", "已收钱", "收到转账", "向您转账", "向你转账", "转账给您", "转账给你", "已到账", "转账到账",
        "向你付款", "向您付款", "向我付款", "收到红包", "领取红包", "已领取", "领取成功", "抢红包", "转入")
    private val failure = listOf("支付失败", "付款失败", "交易失败", "扣款失败", "代扣失败", "未成功", "扣款异常",
        "转账失败", "发送失败", "红包发送失败",
        "已取消", "取消支付", "取消付款", "支付取消", "付款取消", "已撤销", "交易关闭", "已退款", "退款成功",
        "待支付", "未支付", "支付中", "付款中", "处理中", "等待支付", "待付款", "未完成", "验证码")
    private val nonPayment = listOf("优惠券", "领取优惠", "红包到账", "收入", "退款", "退货", "提现",
        "借款", "贷款", "还款成功", "还款已成功", "成功还款", "还款提醒", "即将", "预计",
        "待扣款", "待扣", "扣款中", "自动续费提醒", "自动扣款提醒", "扣款提醒",
        "开通免密", "签约免密", "免密签约", "关闭免密", "已关闭", "取消免密", "取消自动扣款", "解约",
        "账单已出", "本期账单", "账单金额", "累计", "共支出", "合计", "汇总", "月报", "周报", "限额",
        "余额不足", "理财", "基金")
    private val successMarkers = listOf("支付成功", "付款成功", "交易成功", "已支付", "已付款", "付款完成",
        "支出", "扣款成功", "免密/自动扣款支付", "自动扣款支付", "免密扣款", "已自动扣款",
        "转账成功", "转账完成", "转账已成功", "已转账", "转账已发出", "转账给", "红包已发出", "红包已发送",
        "已向") + sentPacketMarkers
    private val autoDebitPaid = Regex("""有一笔[0-9,.]+元的?(?:免密|自动扣款|代扣)""")
    private val packetExcluded = Regex("待领取|未领取|已领完|待收|未到账|将到账|待到账|已退|退还|退回|退款|退钱|返还|撤回|过期|失效|待发|失败|优惠|立减|抵扣|消费红包|商家红包|代金券|活动红包|返现|奖励|广告|抽奖|最高|美元|港元|日元|积分|元起|转账|外币|[$€]")
    private val credited = Regex("^(?:你|您)?(?:已)?(?:收到(?:了)?(?:微信|支付宝|现金|普通|群)?红包|(?:微信|支付宝|现金|普通|群)?红包(?:已到账|已存入零钱|已存入余额|已入账)|(?:领取|抢到)了?[^，。；:：]{0,20}红包.*(?:已到账|已存入零钱|已存入余额))")
    private val packetMoney = Regex("""(?<![0-9.,+-])(?:人民币|[¥￥])?[0-9]+(?:\.[0-9]{1,2})?(?:元|(?<=[0-9])(?![0-9.]))""")
    private val yuanAmount = Regex("""((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?)元""")
    private val labelledAmount = Regex("""(?:实付金额|付款金额|支付金额|转账金额|红包金额|红包总额|总金额|支出|扣款|金额)[：:\s]*(?:人民币|[¥￥])?\s*((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?)""")
    private val amountToken = Regex("""(?:[¥￥]|人民币)\s*((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?)""")

    private fun compact(value: CharSequence?) = value?.toString().orEmpty()
        .filterNot { it.isWhitespace() || it == '\u200B' || it == '\u00A0' }

    private fun titleAccepted(source: PaymentSource, raw: String): Boolean {
        val title = compact(raw)
        if (strictTitle(source, title)) return true
        return title.length <= 20 && titleHints.any { it in title } && !title.contains("聊天") && !title.contains("群聊")
    }

    private fun strictTitle(source: PaymentSource, raw: String): Boolean {
        val title = compact(raw)
        if (source == PaymentSource.ALIPAY && AlipayFamily.serviceTitle(title)) return true
        if (title in wechatTitles || title in alipayTitles) return true
        if (source == PaymentSource.ALIPAY && title.contains("支付宝")) return true
        return source == PaymentSource.WECHAT && title.contains("微信支付")
    }

    internal fun visibleBody(n: Notification): String? {
        if (n.visibility == Notification.VISIBILITY_SECRET) return null
        val extras = n.extras ?: return null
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
        val outgoingPacket = sentPacketMarkers
            .any { it in text }
        val outgoingTransfer = Regex("""已向[^，。¥￥]{1,40}转账""").containsMatchIn(text) ||
            listOf("转账成功", "转账完成", "转账已成功", "已转账", "转账已发出", "转账给", "待对方确认收款",
            "待对方收钱", "已转出", "向对方转账").any { it in text }
        return when {
            outgoingPacket -> PaymentKind.RED_PACKET
            outgoingTransfer -> PaymentKind.TRANSFER
            else -> PaymentKind.MERCHANT
        }
    }

    private val discountClause = Regex("""(?:优惠|立减|节省|原价|积分|红包|折扣)[：:]?\s*(?:[¥￥]|人民币)?\s*[0-9][0-9,.]*(?:元)?""")

    private fun amountsFrom(text: String, kind: PaymentKind): List<Long> {
        val cleaned = if (kind == PaymentKind.RED_PACKET) text else text.replace(discountClause, "")
        val values = linkedSetOf<String>()
        labelledAmount.findAll(cleaned).forEach { values += it.groupValues[1] }
        amountToken.findAll(cleaned).forEach { values += it.groupValues[1] }
        yuanAmount.findAll(cleaned).forEach { values += it.groupValues[1] }
        return values.mapNotNull { PaymentReceiptRules.parseMinor(it) }.distinct()
    }

    private val excludedMerchantTokens = setOf("支付宝", "微信", "微信支付", "花呗", "借呗", "余额", "余额宝", "零钱", "银行卡")
    private val dateLikeMerchant = Regex("""\d{2,4}年|\d{1,2}月\d{1,2}[日号]|\d{1,2}[点时分]""")

    private fun merchantFrom(source: PaymentSource, text: String): String? {
        val patterns = listOf(
            Regex("""(?:商户|商家|收款方|付款给)[：:\s]([^，。,！!\r\n]{1,40})"""),
            Regex("""(?:向|给)([^，。,！!\s¥￥]{1,30}?)(?:付款|支付|转账)"""),
            Regex("""(?<![现存])在([^，。,！!\r\n]{1,40}?)有一笔"""),
            Regex("""(?<![现存])在([^，。,！!\r\n]{1,40}?)(?:消费|付款|支付)"""),
            Regex("""(?:已支付|付款给)([^，。,！!\s¥￥]{1,30})""")
        )
        val found = patterns.firstNotNullOfOrNull { pattern ->
            pattern.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf {
                it.length in 2..40 && it !in excludedMerchantTokens && !dateLikeMerchant.containsMatchIn(it)
            }
        }
        if (found != null && !found.matches(Regex("""[0-9.元人民币]+"""))) return found
        return listOf("美团外卖", "美团", "饿了么", "盒马", "瑞幸咖啡", "星巴克", "滴滴出行", "京东", "淘宝",
            "拼多多", "抖音", "携程", "12306").plus(MerchantReceipts.apps.values).firstOrNull { it in text }
    }

    internal fun isNew(n: Notification, posted: Long, now: Long, connectedAt: Long, fresh: Boolean): Boolean =
        fresh && posted >= connectedAt && now - posted in 0..600_000L &&
            (n.`when` == 0L || n.`when` in (posted - 600_000)..(posted + 1_000)) &&
            n.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT or
                Notification.FLAG_FOREGROUND_SERVICE) == 0

    fun read(source: PaymentSource, n: Notification, posted: Long, now: Long, connectedAt: Long, fresh: Boolean): Result {
        if (!isNew(n, posted, now, connectedAt, fresh)) return Result("忽略旧通知或重复更新")
        if (n.visibility == Notification.VISIBILITY_SECRET || (Build.VERSION.SDK_INT >= 29 && n.shortcutId != null)) {
            return Result("跳过敏感或会话通知")
        }
        val title = n.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: return Result("没有通知标题")
        val familyTitle = source == PaymentSource.ALIPAY && AlipayFamily.trusted(compact(title)) &&
            AlipayFamily.contains(compact(visibleBody(n)))
        if (!familyTitle && !titleAccepted(source, title)) return Result("标题不是支付服务通知")
        val categoryAllowed = n.category == null || n.category in setOf(
            Notification.CATEGORY_STATUS, Notification.CATEGORY_EVENT, Notification.CATEGORY_REMINDER
        )
        // 部分系统把服务通知归到 message；只在标题严格命中支付服务名时放行，避免读成好友聊天。
        if (!categoryAllowed && !(n.category in setOf(Notification.CATEGORY_MESSAGE, Notification.CATEGORY_SOCIAL) &&
                (familyTitle || strictTitle(source, title)))
        ) return Result("跳过会话或非支付通知类型")
        val body = visibleBody(n) ?: return Result("通知正文缺失或属于会话")
        val reference = referenceLabel.findAll(body).map { it.groupValues[1] }.distinct().singleOrNull()
            ?.let { PaymentReceiptRules.identityKey(source, "id:$it") }
        val combined = compact("$title " + referenceLabel.replace(body, " "))
        if (combined.length > 360 || combined.any { it == '\u0000' }) return Result("通知正文超限")
        if (source == PaymentSource.ALIPAY && AlipayFamily.contains(combined)) {
            if (n.extras.containsKey(Notification.EXTRA_TEXT_LINES)) return Result("亲情卡多条通知不合并")
            return AlipayFamily.parse(compact(title), compact(referenceLabel.replace(body, " ")), reference)
        }
        if (failure.any { it in combined }) return Result("命中失败、取消、待支付或验证码")
        val packetBody = compact(referenceLabel.replace(body," "))
        if ("红包" in packetBody && (credited.containsMatchIn(packetBody) || sentPacketMarkers.any { it in packetBody })) {
            val trusted = when (source) {
                PaymentSource.WECHAT -> compact(title) in wechatTitles
                PaymentSource.ALIPAY -> compact(title) in alipayTitles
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
        if (nonPayment.any { it in combined }) return Result("通知属于非支出或非支付提醒")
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
        val labelSource = if (kind == PaymentKind.RED_PACKET) combined else combined.replace(discountClause, "")
        val labelHint = labelledAmount.find(labelSource)?.groupValues?.getOrNull(1)
        val selected = when {
            labelHint != null -> PaymentReceiptRules.parseMinor(labelHint)?.let { listOf(it) }
            amounts.size == 1 -> amounts
            else -> emptyList()
        }
        if (amounts.size > 1 && (kind == PaymentKind.TRANSFER || selected?.size != 1)) return Result("通知出现多个金额，未自动采用")
        val merchant = when (kind) {
            PaymentKind.MERCHANT -> merchantFrom(source, combined)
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
