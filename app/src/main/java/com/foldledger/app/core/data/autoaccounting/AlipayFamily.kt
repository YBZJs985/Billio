package com.foldledger.app.core.data.autoaccounting

/** Alipay's family card can be used by either side. Only explicit payer evidence permits silent entry. */
internal object AlipayFamily {
    const val PAYER = "alipay-notice-family-debit-v1"
    const val REVIEW = "alipay-notice-family-review-v1"
    const val SCREEN = "alipay-screen-family-review-v1"
    private const val CARD = "(?:亲密付|亲情卡|亲情付|亲情号支付|亲情号付款)"
    private val card = Regex(CARD)
    private val title = Regex("(?:支付宝)?$CARD(?:消费|扣款|支付|付款|支出|交易|动账|代扣)?(?:成功|提醒|通知|消息|服务)?")
    private val common = setOf("支付宝", "支付宝通知", "支付宝支付", "付款成功", "支付成功", "支出提醒", "交易提醒",
        "账单提醒", "消费提醒", "扣款提醒", "付款通知", "支付通知", "交易通知", "扣款通知", "消费通知")
    private val stop = Regex("失败|取消|撤销|冲正|退[款回还货]|已退|返还|返现|还款|转入|到账|收入|收款成功|领取|验证码|校验码|密码|登录|邀请|申请|开通(?!的亲)|绑定|解绑|调整|赠送成功|赠卡|设置|已关闭|解除|广告|活动|预授权|可消费|可支付|满减|消费满|限时|抽奖|最高|元起|将于|即将|预计|待付|待支|待扣|待确|未支|未付|未扣|未成功|未完成|处理中|支付中|不足|请支付|请付款|请[你您]|请求|正在|使用后|未使用|将使用|将扣|将代付|可代付|请代付|帮我付|待您|待你|等待|预估|预计扣款|扣款中|待代付|未代付|待消费|未消费|将支付|将付款|可用额度提醒|累计|汇总|合计|共计|月报|周报|账单日|亲情卡额度提醒|外币|美元|日元|港元|欧元|http|[+＋−-]")
    private val paid = Regex("(?:支付|付款|消费|扣款|交易|代付)(?:已)?(?:成功|完成)|(?:已|成功)(?:支付|付款|消费|扣款|代付|支出)|实付|实际扣款")
    private val action = Regex("""(?:消费|支付|扣款|支出|付款|代付)(?:了|金额)?[:：]?(?:人民币|[￥¥])?\d""")
    private val owner = Regex("""(?:用|使用|通过)了?(?:您|你)(?:为.{1,12})?(?:赠送|开通|送出|送给.{1,12})?的?$CARD|(?:从|扣除)(?:你|您)的?.{0,12}(?:扣款|扣除)|(?:你|您)(?:已)?为.{1,16}代付""")
    private const val NUMBER = """(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?"""
    private val extra = Regex("""(?:余额|额度|可用额|原价|节省|立减|优惠|折扣|剩余)(?:金额)?(?:为|是)?[:：]?(?:人民币|[¥￥])?$NUMBER(?:元|人民币)?""")
    private val money = Regex("""(?<![\d.,])(?:(?:[¥￥]|人民币)($NUMBER)元?(?![\d.]|,\d)|($NUMBER)(?:元|人民币)|(?:实付|扣款|支付|消费|付款|支出)金额[:：]($NUMBER)(?![\d.]|,\d))""")
    private val merchant = Regex("""(?:商户|商家|收款方)[:：]([^，,。；;！!¥￥]{2,32})|在([^，,。；;！!¥￥]{2,28}?)(?:消费|支付|付款)""")

    private val channel = Regex("""(?:付款方式|支付方式|扣款账户|支付渠道|付款账户)[:：]?，?[^，,。；;]{0,14}?$CARD|(?:使用|通过)了?[^，,。；;]{0,12}?$CARD(?:支付|付款|消费)""")
    fun serviceTitle(head: String) = title.matches(head)
    fun trusted(head: String) = serviceTitle(head) || head in common
    fun contains(text: String?) = text != null && card.containsMatchIn(text)

    fun parse(head: String, body: String, reference: String?): PaymentNoticeParser.Result {
        val text = "$head，$body"
        fun reject(reason: String) = PaymentNoticeParser.Result(reason)
        if (!trusted(head)) return reject("亲情卡标题不匹配")
        if (stop.containsMatchIn(text)) return reject("亲情卡非扣款或交易未完成")
        val clean = extra.replace(text, "，")
        if (!paid.containsMatchIn(clean) && !action.containsMatchIn(clean))
            return reject("亲情卡缺少已消费依据")
        val values = money.findAll(clean).toList()
        if (values.size > 1) return reject("亲情卡存在多个消费金额")
        val raw = values.singleOrNull()?.groupValues?.drop(1)?.firstOrNull(String::isNotEmpty)
        val minor = raw?.let(PaymentReceiptRules::parseMinor) ?: return reject("亲情卡缺少有效金额")
        val payer = owner.containsMatchIn(body)
        val store = merchant.find(body)?.groupValues?.drop(1)?.firstOrNull(String::isNotEmpty)
        return PaymentNoticeParser.Result(
            if (payer) "亲情卡本人扣款" else "亲情卡需核对付款人",
            minor, store, reference = reference, product = if (payer) "亲情卡代付" else "亲情卡消费",
            familyRule = if (payer) PAYER else REVIEW
        )
    }

    fun screen(signal: ParsedPaymentSignal, tokens: List<String>): ParsedPaymentSignal {
        if (signal.sourcePackage != PaymentSource.ALIPAY.packageName || signal.paymentKind() != PaymentKind.MERCHANT ||
            !contains(signal.paymentChannel) &&
            !channel.containsMatchIn(tokens.joinToString("，").filterNot(Char::isWhitespace))) return signal
        return signal.copy(ruleId = SCREEN, paymentChannel = "亲情卡", product = signal.product ?: "亲情卡消费")
    }
}
