package com.foldledger.app.core.data.autoaccounting

import com.foldledger.app.core.model.TransactionType
import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 第一层按真实页面类名放行只读候选，第二层仍由页面内容决定能否记账。
 *
 * Billio 的入口驱动规则继续负责付款进行中的页面（含没有成功字样的微信小程序完成页）。
 * 本对象只处理没有前置入口、但页面自身已经给出强回执的已适配候选页：
 *  - 微信小程序 / 轻应用 / 钱包 / 订单结果页：复用严格收据或“返回商家”规则；
 *  - 微信钱包订单结果：额外接受“当前状态：支付成功 + 唯一金额 + 近期付款时间 + 交易单号”；
 *  - 支付宝 MSP 收银台：只在出现明确成功与唯一实付金额时采纳，不把收银台当作结果。
 *
 * 历史页面不会因为类名命中就记账：订单详情分支必须带可解析的近期付款时间；
 * 多金额、失败/退款/转账/红包、旧时间、缺少唯一金额一律拒绝。
 */
internal object PaymentStandaloneRules {
    private val amountLabels = setOf(
        "实付金额", "实付", "实际支付", "付款金额", "支付金额", "转账金额", "红包金额", "红包总额", "总金额"
    )
    private val stateLabels = setOf("当前状态", "交易状态", "支付状态", "订单状态", "交易结果")
    private val successStates = setOf("支付成功", "付款成功", "交易成功")
    private val timeLabels = setOf("支付时间", "付款时间", "交易时间")
    private val primaryIdLabels = setOf("支付单号", "支付订单号", "交易单号", "交易号")
    private val merchantIdLabels = setOf("商户单号")
    private val idLabels = primaryIdLabels + merchantIdLabels
    private val merchantLabels = setOf("商户名称", "商户全称", "商户", "商家名称", "商家", "收款方", "收款人", "收款商户", "交易对方")
    private val signedDecimalAmount = Regex("""^[-−－]((?:0|[1-9][0-9]{0,2}(?:,[0-9]{3})+|[1-9][0-9]*)\.[0-9]{2})$""")
    private val receiptAnchors = setOf(
        "返回商家", "查看账单详情", "交易单号", "支付单号", "商户单号", "支付时间", "付款时间",
        "交易时间", "付款方式", "支付方式", "商品", "商品名称", "商户名称", "商户全称"
    )
    private val currencyInline = Regex("""(?:[¥￥]|人民币)\s*((?:0|[1-9][0-9]{0,2}(?:,[0-9]{3})+|[1-9][0-9]*)(?:\.[0-9]{1,2})?)""")
    private val yuanInline = Regex("""((?:0|[1-9][0-9]{0,2}(?:,[0-9]{3})+|[1-9][0-9]*)(?:\.[0-9]{1,2})?)元""")
    private val plainAmount = Regex("""(?:0|[1-9][0-9]{0,2}(?:,[0-9]{3})+|[1-9][0-9]*)(?:\.[0-9]{1,2})?""")
    private val transactionId = Regex("[A-Za-z0-9-]{8,80}")
    private val dateParts = Regex("""(\d{4})\s*[-/.年]\s*(\d{1,2})\s*[-/.月]\s*(\d{1,2})(?:\s*日\s*|\s+)(\d{1,2})\s*[:：时点]\s*(\d{1,2})(?:\s*[:：分]\s*(\d{1,2})\s*秒?)?""")
    private val discountMarkers = listOf("优惠", "立减", "原价", "积分", "折扣", "节省", "返现", "红包", "券", "奖励")
    private val failures = listOf(
        "支付失败", "付款失败", "交易失败", "已取消", "取消支付", "支付取消", "付款取消", "已撤销",
        "交易关闭", "退款成功", "已退款", "全额退款", "部分退款", "待支付", "未支付", "待付款", "未完成", "处理中"
    )
    private val incoming = listOf(
        "收款成功", "收款到账", "已收款", "已收钱", "收到转账", "转账到账", "收到红包", "领取红包", "已领取"
    )
    private val authentication = listOf("支付密码", "付款码", "身份验证", "验证指纹", "指纹支付", "验证码")
    private val moneyWords = listOf("转账", "红包", "群收款", "退款", "收款")

    private fun compact(raw: String) = raw.filterNot {
        it.isWhitespace() || it == '\u200B' || it == '\u00A0'
    }

    private fun tokens(fields: ReceiptFields): List<String> =
        fields.visibleTokens.flatMap { it.lines() }.map(::compact).filter(String::isNotEmpty)

    private fun labelledValues(tokens: List<String>, labels: Set<String>): List<String> {
        val values = mutableListOf<String>()
        for (index in tokens.indices) {
            val token = tokens[index]
            val colon = token.indexOfAny(charArrayOf('：', ':'))
            if (colon > 0) {
                val key = token.substring(0, colon).trim()
                if (key in labels) {
                    val same = token.substring(colon + 1).trimStart(' ', '\u3000', '：', ':')
                    if (same.isNotEmpty()) values += same else tokens.getOrNull(index + 1)?.takeUnless { it in labels }?.let { values += it }
                    continue
                }
            }
            if (token in labels) {
                tokens.getOrNull(index + 1)?.takeUnless { it in labels }?.let { values += it }
                continue
            }
            for (label in labels) {
                if (!token.startsWith(label) || token.length <= label.length) continue
                val boundary = token[label.length]
                if (boundary == ' ' || boundary == '\u3000' || boundary == '：' || boundary == ':') {
                    val value = token.substring(label.length).trimStart(' ', '\u3000', '：', ':')
                    if (value.isNotEmpty()) values += value
                    break
                }
            }
        }
        return values.map { it.trim() }.filter(String::isNotEmpty).distinct()
    }

    /** 只认同轴/独立节点的“标签 + 成功状态”，且标签后的值必须完整等于成功。 */
    private fun labelledSuccess(tokens: List<String>): Boolean {
        for (index in tokens.indices) {
            val token = tokens[index]
            if (token in successStates) continue
            val colon = token.indexOfAny(charArrayOf('：', ':'))
            if (colon > 0) {
                val key = token.substring(0, colon).trim()
                if (key in stateLabels) {
                    val value = token.substring(colon + 1).trimStart(' ', '\u3000', '：', ':')
                    if (value in successStates) return true
                    if (value.isEmpty() && tokens.getOrNull(index + 1) in successStates) return true
                }
                continue
            }
            if (token in stateLabels) {
                val next = tokens.getOrNull(index + 1)?.takeIf { it in successStates } ?: continue
                if (next.isNotEmpty()) return true
                continue
            }
            for (label in stateLabels) {
                if (!token.startsWith(label) || token.length <= label.length) continue
                val rest = token.substring(label.length)
                if (rest.firstOrNull() in setOf(' ', '\u3000', '：', ':')) {
                    if (rest.trimStart(' ', '\u3000', '：', ':') in successStates) return true
                }
            }
        }
        return false
    }

    private fun hasReceiptAnchor(tokens: List<String>): Boolean = tokens.any { token ->
        token in receiptAnchors || receiptAnchors.any { anchor ->
            token.startsWith("$anchor：") || token.startsWith("$anchor:") || token.startsWith("$anchor ") ||
                token.startsWith("$anchor\u3000")
        }
    }

    private fun looksLikeMetadata(value: String): Boolean {
        val prefix = value.substringBefore('：').substringBefore(':').trim()
        return prefix in amountLabels || prefix in timeLabels || prefix in idLabels || prefix in stateLabels ||
            prefix in receiptAnchors || prefix in setOf("付款方式", "支付方式", "交易方式", "优惠", "商品", "商品名称", "订单编号")
    }

    private fun uniqueAmount(tokens: List<String>, fields: ReceiptFields): Long? {
        val found = mutableListOf<Long>()
        fields.amounts.mapNotNull { PaymentReceiptRules.parseMinor(it) }.forEach { found += it }
        for (index in tokens.indices) {
            val token = tokens[index]
            val previous = tokens.getOrNull(index - 1).orEmpty()
            val discountContext = (maxOf(0, index - 2)..minOf(tokens.lastIndex, index + 1)).any { j ->
                j != index && discountMarkers.any { it in tokens[j] }
            }
            if (discountContext) continue
            if (token == "¥" || token == "￥" || token == "人民币") {
                val next = tokens.getOrNull(index + 1)?.removeSuffix("元") ?: continue
                if (plainAmount.matches(next)) PaymentReceiptRules.parseMinor("¥$next")?.let { found += it }
                continue
            }
            val hasDiscount = discountMarkers.any { it in token }
            if (hasDiscount) continue
            currencyInline.findAll(token).forEach { match ->
                PaymentReceiptRules.parseMinor("¥${match.groupValues[1]}")?.let { found += it }
            }
            yuanInline.matchEntire(token)?.let { match ->
                PaymentReceiptRules.parseMinor("¥${match.groupValues[1]}")?.let { found += it }
            }
            val previousKey = previous.substringBefore('：').substringBefore(':').trim()
            if (previousKey in amountLabels && plainAmount.matches(token)) {
                PaymentReceiptRules.parseMinor("¥$token")?.let { found += it }
            }
        }
        return found.distinct().singleOrNull()
    }

    /** 微信交易详情/订单结果页顶部常直接显示无币符负号金额（如 -1799.00），仅在带标签成功态与近期时间双重校验下兜底使用。 */
    private fun signedOutcomeAmount(tokens: List<String>): Long? {
        val found = mutableListOf<Long>()
        for (index in tokens.indices) {
            val token = tokens[index]
            val discountContext = (maxOf(0, index - 2)..minOf(tokens.lastIndex, index + 1)).any { j ->
                j != index && discountMarkers.any { it in tokens[j] }
            }
            if (discountContext) continue
            val match = signedDecimalAmount.matchEntire(token) ?: continue
            PaymentReceiptRules.parseMinor("¥${match.groupValues[1]}")?.let { found += it }
        }
        return found.distinct().singleOrNull()
    }

    private fun parseTime(raw: String, zone: ZoneId): Long? {
        val m = dateParts.find(raw) ?: return null
        val values = m.groupValues.drop(1)
        return try {
            LocalDateTime.of(
                values[0].toInt(), values[1].toInt(), values[2].toInt(), values[3].toInt(),
                values[4].toInt(), values.getOrNull(5)?.takeIf(String::isNotEmpty)?.toInt() ?: 0
            ).atZone(zone).toInstant().toEpochMilli()
        } catch (_: DateTimeException) {
            null
        } catch (_: NumberFormatException) {
            null
        }
    }

    private fun withRoute(signal: ParsedPaymentSignal, route: PaymentRoute) =
        signal.copy(ruleId = signal.ruleId + "-standalone")

    fun match(
        source: PaymentSource,
        fields: ReceiptFields,
        observedAt: Long,
        zone: ZoneId,
        session: String?,
        visit: ReceiptVisit,
        trace: ((PaymentStep, String) -> Unit)? = null
    ): ParsedPaymentSignal? {
        val route = visit.standalone ?: return null
        fun reject(step: PaymentStep, reason: String): ParsedPaymentSignal? {
            trace?.invoke(step, reason)
            return null
        }
        if (!visit.native || !visit.checkout || session == null) {
            return reject(PaymentStep.RULE, "独立候选缺少原生窗口会话")
        }
        val raw = tokens(fields)
        if (raw.isEmpty()) return reject(PaymentStep.NODES, "候选页没有可用的可见文字")
        val visibleAmount = uniqueAmount(raw, fields)
        if (route == PaymentRoute.ALIPAY_MSP) {
            if (source != PaymentSource.ALIPAY) return reject(PaymentStep.PAGE, "MSP 收银台不是支付宝")
            val direct = PaymentDirectRules.match(source, fields, observedAt, zone, session, null, false, trace)
            if (direct == null || direct.manualAmount || direct.amountMinor <= 0L) {
                return reject(PaymentStep.RULE, "MSP 收银台没有明确的成功状态与唯一实付金额")
            }
            if (visibleAmount == null || visibleAmount != direct.amountMinor) {
                return reject(PaymentStep.AMOUNT, "MSP 收银台出现多个不同金额或标签金额冲突")
            }
            if (direct.merchant == null) {
                return reject(PaymentStep.RULE, "MSP 收银台缺少可核对的商户或收款方")
            }
            // 同一收银台窗口出现交易成功时仍保留支付宝收银台身份，便于后续结果窗口关联。
            return withRoute(direct, route)
        }
        if (source != PaymentSource.WECHAT) return reject(PaymentStep.PAGE, "候选页不是微信")
        if (route != PaymentRoute.WECHAT_CONTAINER && route != PaymentRoute.WECHAT_WALLET) {
            return reject(PaymentStep.PAGE, "候选页路由未知")
        }
        val joined = raw.joinToString("")
        val rawMerchants = (fields.merchants + labelledValues(raw, merchantLabels)).map(String::trim)
            .filter { it.length in 1..80 }
            .filterNot { it in successStates || it in stateLabels || it in merchantLabels || it == "完成" || looksLikeMetadata(it) }
            .distinct()
        if (rawMerchants.size > 1) return reject(PaymentStep.RULE, "独立候选的商户字段互相冲突")
        val strongSuccess = raw.any { it.trimEnd('！', '!', '。', '.') in successStates + setOf("付款完成", "已付款") } ||
            labelledSuccess(raw) || raw.any { it == "返回商家" }
        if (!strongSuccess) return reject(PaymentStep.SUCCESS, "独立候选缺少完整的成功状态")

        // 先按页面提取文本，再由具体解析器要求“支付成功/付款成功/交易成功”等强状态。
        // 这里复用严格成功页分支，但要求存在回执锚点（返回商家、单号、付款方式、商户标签等），
        // 或微信专属钱包成功页（WECHAT_WALLET）中具备「支付成功 + 唯一金额 + 明确商户 + 完成」，
        // 且绝不允许缺金额的手动模式，避免把普通小程序宣传页里的“支付成功”文案当作回执。
        val direct = PaymentDirectRules.match(source, fields, observedAt, zone, session, null, false, trace)
        val conciseWalletSuccess = route == PaymentRoute.WECHAT_WALLET &&
            raw.any { it.trimEnd('！', '!', '。', '.') in successStates } &&
            ("完成" in raw || fields.nativeCompletion)
        if (direct != null && !direct.manualAmount && direct.amountMinor > 0L &&
            (hasReceiptAnchor(raw) || conciseWalletSuccess) && visibleAmount == direct.amountMinor
        ) {
            val candidate = direct.merchant
            val chosen = rawMerchants.singleOrNull()
                ?: candidate?.takeIf { !looksLikeMetadata(it) && (fields.merchants.isEmpty() || it in rawMerchants) }
            if (chosen != null) return withRoute(direct.copy(merchant = chosen), route)
        }

        // 钱包/订单结果页通常带“交易详情/订单详情/账单详情”这类历史标签，严格收据和普通成功页
        // 都会拒绝；仅对已适配候选开放下面的结构化分支，且只承认带标签的成功状态。
        if (fields.exclusion != null && fields.exclusion != ReceiptExclusion.HISTORY) {
            return reject(PaymentStep.SUCCESS, "候选页命中非历史排除条件")
        }
        if (failures.any { it in joined } || incoming.any { it in joined } || authentication.any { it in joined } ||
            "待领取" in joined || "未领取" in joined || "已过期" in joined || "已退回" in joined
        ) return reject(PaymentStep.SUCCESS, "候选页是失败、未完成、退款或入账页面")
        if (raw.any { it in moneyWords || it.contains("转账给") || (it != "发起群收款" && it.contains("群收款")) }) {
            return reject(PaymentStep.RULE, "候选页是转账、红包或收款，不按独立消费采纳")
        }
        if (!labelledSuccess(raw)) {
            return reject(PaymentStep.SUCCESS, "独立候选缺少带标签的支付成功状态")
        }
        val minor = visibleAmount ?: signedOutcomeAmount(raw)
            ?: return reject(PaymentStep.AMOUNT, "独立候选缺少唯一且带上下文的人民币实付金额")
        // 订单结果/详情页常被用户从历史里重新打开。只有近期发生且有近期付款时间的页面才可入候选。
        val rawTimes = (fields.paymentTimes + labelledValues(raw, timeLabels)).distinct()
        val parsedTimes = rawTimes.mapNotNull { parseTime(it, zone) }.distinct()
        if (parsedTimes.size > 1) return reject(PaymentStep.RULE, "独立候选的付款时间互相冲突")
        val paidAt = parsedTimes.singleOrNull()
            ?: return reject(PaymentStep.RULE, "订单结果候选缺少可核对的近期付款时间")
        if (paidAt !in (observedAt - STANDALONE_FRESH_MS)..(observedAt + 5_000L)) {
            return reject(PaymentStep.RULE, "订单结果候选的付款时间不在本次现场时效内")
        }
        // 微信账单详情页会同时展示「交易单号」和「商户单号」，属同一笔交易的主/辅单号，不判冲突：
        // 优先取主交易单号，无主单号时回退商户单号；同类单号出现多个不同值才拒绝。
        val primaryIds = (fields.paymentIds + labelledValues(raw, primaryIdLabels))
            .map { it.filterNot(Char::isWhitespace) }.filter(String::isNotEmpty).distinct()
        if (primaryIds.size > 1) return reject(PaymentStep.RULE, "独立候选的交易标识互相冲突")
        val merchantIds = labelledValues(raw, merchantIdLabels)
            .map { it.filterNot(Char::isWhitespace) }.filter(String::isNotEmpty).distinct()
        if (primaryIds.isEmpty() && merchantIds.size > 1) return reject(PaymentStep.RULE, "独立候选的商户单号互相冲突")
        val identity = primaryIds.singleOrNull() ?: merchantIds.singleOrNull()
        if (identity != null && !transactionId.matches(identity)) {
            return reject(PaymentStep.RULE, "独立候选的交易标识格式无效")
        }
        val merchant = rawMerchants.singleOrNull()
            ?: PaymentDirectRules.extractMerchant(fields)?.takeUnless(::looksLikeMetadata)
        val identityValue = identity?.let { "id:$it" }
            ?: "time:$paidAt:amount:$minor:merchant:${merchant.orEmpty()}"
        trace?.invoke(PaymentStep.SUCCESS, "已适配候选页命中带标签的支付成功状态")
        trace?.invoke(PaymentStep.AMOUNT, "独立候选已核对唯一的人民币实付金额")
        trace?.invoke(PaymentStep.RULE, "命中独立候选回执规则")
        return ParsedPaymentSignal(
            ruleId = "wechat-standalone-receipt-v1",
            sourcePackage = source.packageName,
            detectedType = TransactionType.EXPENSE,
            amountMinor = minor,
            merchant = merchant,
            dedupKey = PaymentReceiptRules.identityKey(source, identityValue),
            capturedAtEpochMs = paidAt,
            reference = identity?.let { PaymentReceiptRules.identityKey(source, "id:$it") },
            paymentChannel = com.foldledger.app.core.data.assets.paymentChannel(joined)
        )
    }

    /** 用户刚离开付款页时误触详情、或付款页自身刷新较慢的容忍范围；旧账单重开不能再次触发。 */
    private const val STANDALONE_FRESH_MS = 5 * 60_000L
}
