package com.foldledger.app.core.data.autoaccounting

import com.foldledger.app.core.model.TransactionType

/** Only new, visible service notifications. No payer or raw text is kept. */
internal object IncomeNotice {
    const val FISH = "com.taobao.idlefish"
    const val SALE = "idlefish-notice-sale-in-v1"
    const val COLLECTION = "alipay-notice-collection-in-v1"
    const val BANK = "bank-notice-income-v1"
    const val SALARY = "bank-notice-salary-v1"
    const val INTEREST = "bank-notice-interest-v1"
    const val WALLET = "alipay-notice-income-v1"

    fun allowed(source: PaymentSource, rule: String) = when (source) {
        PaymentSource.BANK_CARD -> rule == BANK || rule == SALARY || rule == INTEREST
        PaymentSource.ALIPAY -> rule == COLLECTION || rule == WALLET || rule == SALE
        PaymentSource.MERCHANT_APP -> rule == SALE
        else -> false
    }

    private val aliTitles = setOf("支付宝", "支付宝通知", "支付宝收款", "支付宝收钱", "支付宝到账通知",
        "收钱到账通知", "收钱到账提醒", "收款到账通知", "收款成功", "收款通知", "到账通知", "到账提醒",
        "转账到账通知", "转账到账提醒", "转账通知", "收入提醒", "入账提醒", "账单提醒", "交易通知", "交易提醒",
        "资金到账通知", "收款提醒", "闲鱼交易收款", "闲鱼到账通知", "闲鱼收款", "交易收款")
    private val saleTitles = setOf("闲鱼", "闲鱼交易助手", "交易助手", "交易成功", "闲鱼交易通知", "交易通知",
        "系统通知", "交易提醒", "钱款到账通知", "到账通知", "收款通知", "闲鱼交易收款")
    private val reject = Regex("验证码|校验码|动态码|密码|登录|http|广告|优惠|红包|领券|活动|积分|奖励|最高|返现|元起|体验金|待领取|预估|预计|" +
        "小荷包|店员通|将会|即将|将于|尚未|未入账|将入账|将转入|待转入|即将到账|到账时间|到账后|尚在|" +
        "待到账|未到账|将到账|待入账|待结算|结算中|处理中|待确认|待收款|未收款|等待|待发货|冻结|解冻|保护中|延迟|延时|失败|取消|关闭|" +
        "撤销|撤回|退还|转账退|原路|冲正|退[回款货还钱]|已退|返还|" +
        "借款|贷款|放款|还款|信用卡|提现|充值|" +
        "本人账户|同名转账|本行互转|余额宝|理财|基金|赎回|" +
        "转出|支出|打给|转给|对方账户|向对方|转账成功|已转至对方|打入对方|向他人|" +
        "已向|您向|你向|对方已|已转给|已转账给|已汇给|给对方|付款给|转账给他|给卖家|打入卖家|您已转账|你已转账|已转出|您已付款|你已付款|付款成功|支付成功|" +
        "您已确认收货|你已确认收货|已支付|已付款|扣款|应收|待支付|应付|待付款|预到账|可到账|可得|赠送|可领|邀请|抽奖|抽取|满减|" +
        "总计|累计|共计|合计|汇总|本月收入|今日收入|昨日收入|本周收入|全年收入|月收入|年收入|日报|月报|周报|" +
        "外币|美元|港元|日元|欧元|美金|港币|USD|HKD|EUR|[$€]", RegexOption.IGNORE_CASE)
    private val posted = Regex("实际到账|实际入账|已到账|已入账|到账成功|入账成功|成功到账|已(?:经)?(?:转入|打入|存入|汇入|转至|打到)(?:您|你)?的?(?:支付宝|账户|余额)|成功收款|收款成功|收款到账|收钱到账|转账到账|(?:你|您)已?收到(?:了)?(?:一笔)?(?:转账|汇款|货款|钱款)")
    private val bankCredit = Regex("收入|入账|转入|到账|汇入|存入|贷记|收款成功|代发工资|结息")
    private val collection = Regex("成功收款|收款成功|收款到账|收钱到账|已收款|已收钱")
    private val balance = Regex("""(?:活期|账户|剩余|可用|当前)?(?:余额|可用额度|剩余额度)(?:人民币)?(?:为|是)?[:：]?(?:人民币|RMB|CNY|[¥￥])?[\d,]+(?:\.\d+)?元?""", RegexOption.IGNORE_CASE)
    private const val NUMBER = """(?:\d{1,3}(?:,\d{3})+|\d+)(?:\.\d{1,2})?"""
    private val money = Regex("""(?<![\d.,+\-−])(?:[+＋]?(?:人民币|RMB|CNY|[¥￥])[+＋]?($NUMBER)元?(?![\d.]|,\d)|[+＋]?($NUMBER)元)""", RegexOption.IGNORE_CASE)
    private val net = Regex("""(?:实际到账|实际入账|实收|净到账)(?:金额)?[:：]?$""")
    private val reference = Regex("""(?:交易号|交易单号|转账单号|银行流水号|订单编号|订单号|订单号码)\s*[:：]\s*([a-zA-Z0-9-]{8,64})(?![a-zA-Z0-9-])""")

    fun parse(pkg: String, title: String, body: String, event: String, time: Long): ParsedPaymentSignal? {
        if (title.length !in 1..36 || body.length !in 2..300) return null
        val head = title.trim()
        val source = when {
            pkg == FISH && head in saleTitles -> PaymentSource.MERCHANT_APP
            pkg == PaymentSource.ALIPAY.packageName && head in aliTitles -> PaymentSource.ALIPAY
            BankNoticeParser.isBankNoticePackage(pkg) -> PaymentSource.BANK_CARD
            else -> return null
        }
        val text = (head + "：" + body).filterNot { it.isWhitespace() || it == '\u200B' }
        if (source == PaymentSource.ALIPAY && AlipayFamily.contains(text)) return null
        if (Regex("未成功|未完成|到账中|收款中|入账中|待结清|待对方|待买家|待放款|未结算|结算单|确认收货后|未确认收货|待领取|收款码被|金额隐藏|[0-9]万元").containsMatchIn(text)) return null
        if (reject.containsMatchIn(text) || Regex("""\d+笔|[二三四五六七八九十]笔""").containsMatchIn(text)) return null
        val bank = source == PaymentSource.BANK_CARD
        val sale = !bank && (pkg == FISH || "闲鱼" in text)
        val credited = posted.containsMatchIn(text) ||
            Regex("""(?:支付宝到账|转账收入|已收到.{1,18}的转账|收到一笔转账|转账已收款|支付宝收款到账)(?!提醒|通知)""").containsMatchIn(body) ||
            (sale && Regex("钱款到账|货款到账|卖出到账|闲鱼交易到账|闲鱼交易收款[：:]?[+＋]").containsMatchIn(body))
        val rule = when {
            bank -> {
                if (!bankCredit.containsMatchIn(body) || Regex("消费|支付给|刷卡|转账给|汇出|预授权|待处理").containsMatchIn(text)) return null
                when {
                    Regex("工资|薪金|薪酬|薪资").containsMatchIn(text) -> SALARY
                    Regex("结息|利息收入").containsMatchIn(text) -> INTEREST
                    else -> BANK
                }
            }
            sale -> {
                if (!credited || !Regex("货款|钱款|卖出|售出|卖家|收款|闲鱼交易|订单款|闲鱼到账|闲鱼款").containsMatchIn(text)) return null
                SALE
            }
            collection.containsMatchIn(text) -> COLLECTION
            credited -> WALLET
            else -> return null
        }
        val clean = balance.replace(text, " ")
        if (Regex("""(?:余额|额度|限额|可用额)[^，。；;]{0,12}[0-9]""").containsMatchIn(clean)) return null
        val amounts = money.findAll(clean).toList()
        val one = amounts.singleOrNull() ?: (if (sale) {
            amounts.singleOrNull { net.containsMatchIn(clean.substring(0, it.range.first)) }
        } else null) ?: return null
        val raw = one.groupValues.drop(1).firstOrNull { it.isNotEmpty() } ?: return null
        if (Regex("手续费|服务费|技术费|运费|原价").containsMatchIn(clean) &&
            !net.containsMatchIn(clean.substring(0, one.range.first))) return null
        val minor = PaymentReceiptRules.parseMinor(raw) ?: return null
        val channel = when {
            bank -> BankNoticeParser.incomeChannel(pkg, head, body) ?: return null
            source == PaymentSource.ALIPAY || "支付宝" in text -> "支付宝"
            else -> null
        }
        val label = when (rule) {
            SALE -> "卖出"
            SALARY -> "工资到账"
            INTEREST -> "银行结息"
            BANK -> "银行卡入账"
            COLLECTION -> "支付宝收款"
            else -> "转账到账"
        }
        val ref = reference.findAll(head + "：" + body).singleOrNull()?.let { match ->
            val id = match.groupValues[1]
            if (sale && match.value.startsWith("订单")) {
                PaymentReceiptRules.identityKey(PaymentSource.MERCHANT_APP, "idlefish-order:$id")
            } else PaymentReceiptRules.identityKey(source, "income:$channel:$id")
        }
        return ParsedPaymentSignal(
            ruleId = rule, sourcePackage = source.packageName, detectedType = TransactionType.INCOME,
            amountMinor = minor, merchant = if (sale) "闲鱼" else null, paymentChannel = channel,
            product = label, reference = ref,
            dedupKey = PaymentReceiptRules.identityKey(source, "income:$pkg:$event:$minor"),
            capturedAtEpochMs = time
        )
    }
}
