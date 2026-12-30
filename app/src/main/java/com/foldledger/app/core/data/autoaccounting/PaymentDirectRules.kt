package com.foldledger.app.core.data.autoaccounting

import com.foldledger.app.core.model.TransactionType
import java.time.ZoneId

/**
 * 支付成功页的宽松识别。
 *
 * 只接受一个明确的人民币金额（或用户明确选择了手动金额模式），并结合成功状态、
 * 去向和金额上下文判断。它不把历史页、收款页、失败页或聊天里的裸数字当作回执。
 */
internal object PaymentDirectRules {
    private val amountLabels = setOf("实付金额", "实付", "实际支付", "付款金额", "支付金额", "转账金额", "红包金额", "红包总额", "总金额")
    private val currencyText = Regex("""(?:[¥￥]|人民币)\s*((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?)""")
    private val yuanText = Regex("""((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?)元""")
    private val plainNumber = Regex("""(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?""")
    private val inlineAmount = Regex("""(?:实付金额|实付|实际支付|付款金额|支付金额|转账金额|红包金额|红包总额|总金额)[：:]\s*(?:人民币|[¥￥])?\s*((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?)""")
    private val waitingForPayment = Regex("""待[^¥￥元：:，,。.!！\r\n]{1,80}确认收款""")
    private val paymentId = Regex("[A-Za-z0-9-]{8,80}")

    private val merchantSuccess = setOf("支付成功", "付款成功", "交易成功", "付款完成", "已付款")
    private val transferSuccess = setOf("转账完成", "转账已成功", "转账成功", "已转账", "转账已发出", "已转出", "已发起转账", "转出成功", "待对方确认收款", "等待对方确认收钱")
    private val packetSuccess = sentPacketMarkers
    private val chrome = setOf("完成", "关闭", "返回", "支付成功", "付款成功", "交易成功", "付款完成", "已付款",
        "转账成功", "红包已发出", "微信支付", "微信支付凭证", "支付宝", "支付宝支付", "图标", "查看详情",
        "账单详情", "交易详情", "服务详情", "查看账单详情", "返回商家", "支付", "付款", "交易", "成功",
        "红包", "转账", "服务", "喜欢", "小程序", "收款方", "收款人", "商户", "商户名称", "商户全称",
        "商家", "商家名称", "商品", "商品名称", "当前状态", "交易状态", "支付状态", "订单状态",
        "付款方式", "支付方式", "交易方式", "零钱", "零钱通", "微信零钱", "亲属卡", "花呗", "余额宝",
        "信用卡", "储蓄卡", "借记卡", "银行卡", "支付有礼", "摇一摇", "收单机构", "交易服务",
        "对订单有疑惑", "发起群收款", "支付时间", "付款时间", "交易时间", "交易单号", "商户单号",
        "支付单号", "订单号", "订单编号", "实付金额", "付款金额", "支付金额", "总金额", "更多")
    private val metadataFragments = listOf(
        "支付成功", "付款成功", "交易成功", "实付金额", "付款金额", "支付金额", "优惠", "立减",
        "积分", "余额", "查看", "详情", "首页", "有礼", "免费领", "满减", "领券", "人喜欢",
        "支付时间", "付款时间", "交易时间", "付款方式", "支付方式", "当前状态", "收单机构",
        "财付通", "清算机构", "有疑惑", "群收款", "尾号", "零钱", "信用卡", "储蓄卡", "借记卡"
    )
    private val dateLikeToken = Regex("""\d{4}[-/.年]\d{1,2}[-/.月]\d{1,2}""")
    /** 微信小程序支付完成页常只显示“返回商家”，没有可见的“支付成功”字样。 */
    private val returnToMerchant = setOf("返回商家")
    private val incoming = listOf("收款成功", "收款到账", "已收款", "已收钱", "收到转账", "向您转账", "向你转账", "转账给您", "转账给你", "已到账", "转账到账",
        "收到红包", "领取红包", "已领取", "领取成功", "抢红包", "向您付款", "向你付款", "向我付款")
    private val failure = listOf("支付失败", "付款失败", "交易失败", "转账失败", "发送失败", "红包发送失败",
        "已取消", "取消支付", "取消付款", "支付取消", "付款取消", "已撤销", "交易关闭", "退款", "已退回", "已撤回",
        "待支付", "未支付", "待付款", "未完成")
    private val pendingState = Regex("""支付中(?!心)|付款中|处理中|等待支付|未完成""")
    private val sensitive = listOf("支付密码", "付款码", "身份验证", "验证指纹", "指纹支付", "验证码")
    private val history = listOf("历史订单", "我的账单", "交易记录", "支付记录", "订单详情", "历史账单",
        "账单详情", "交易详情", "支付详情")
    private val discountMarkers = listOf("优惠", "立减", "原价", "积分", "余额", "折扣", "节省", "返现")
    /** 支付成功页下方的优惠券/支付有礼卡片，卡片里的金额不是本次实付。 */
    private val promoMarkers = listOf("有礼", "免费领", "满减", "券", "可用", "分7天", "抽奖", "红包")

    private fun compact(raw: String) = raw.filterNot { it.isWhitespace() || it == '\u200B' || it == '\u00A0' }

    private fun containsAny(line: String, words: List<String>) = words.any { it in line }

    private fun normalizeTokens(fields: ReceiptFields): List<String> =
        fields.visibleTokens.flatMap { it.lines() }.map(::compact).filter { it.isNotEmpty() }

    private data class FoundAmount(val text: String, val tokenIndex: Int)
    private data class AmountScan(val found: List<FoundAmount>, val discountsMinor: List<Long>)

    private fun amountsIn(tokens: List<String>, kind: PaymentKind): AmountScan {
        val found = mutableListOf<FoundAmount>()
        val discounts = mutableListOf<Long>()

        fun isPromoContext(index: Int): Boolean {
            val lo = maxOf(0, index - 2)
            val hi = minOf(tokens.lastIndex, index + 1)
            return (lo..hi).any { j -> j != index && containsAny(tokens[j], promoMarkers) }
        }

        fun isDiscount(index: Int, token: String): Boolean {
            if (containsAny(token, discountMarkers)) return true
            if (kind != PaymentKind.RED_PACKET && "红包" in token) return true
            val lo = maxOf(0, index - 2)
            val hi = maxOf(0, index - 1)
            return (lo..hi).any { j ->
                containsAny(tokens[j], discountMarkers) ||
                    (kind != PaymentKind.RED_PACKET && "红包" in tokens[j])
            }
        }

        fun record(text: String, index: Int) {
            val minor = PaymentReceiptRules.parseMinor("¥$text") ?: return
            if (isPromoContext(index)) return
            if (isDiscount(index, tokens.getOrNull(index).orEmpty())) discounts += minor
            else found += FoundAmount(text, index)
        }

        var index = 0
        while (index < tokens.size) {
            val token = tokens[index]
            val previous = tokens.getOrNull(index - 1).orEmpty()
            when {
                token == "¥" || token == "￥" -> {
                    val next = tokens.getOrNull(index + 1).orEmpty().removeSuffix("元")
                    if (plainNumber.matches(next)) record(next, index + 1)
                    if (next.isNotEmpty()) index++
                }
                else -> {
                    val value = token.removePrefix("-").removePrefix("−").removePrefix("－")
                    val match = currencyText.matchEntire(value.removeSuffix("元"))
                        ?: yuanText.matchEntire(token)?.let { if (it.groupValues[1].isNotEmpty()) it else null }
                        ?: inlineAmount.matchEntire(token)
                    if (match != null) {
                        record(match.groupValues[1], index)
                    } else if (!isPromoContext(index) && !isDiscount(index, token) &&
                        kind == PaymentKind.TRANSFER && previous in transferSuccess &&
                        tokens.getOrNull(index + 1)?.substringBefore('：')?.substringBefore(':') in setOf("收款方", "收款人") &&
                        token.matches(Regex("""[0-9]{1,10}\.[0-9]{2}"""))) {
                        // Some Alipay builds paint the currency symbol separately, outside the node tree.
                        found += FoundAmount(token, index)
                    } else if (!isPromoContext(index) && !isDiscount(index, token) &&
                        previous in amountLabels && plainNumber.matches(token)) {
                        found += FoundAmount(token, index)
                    }
                }
            }
            index++
        }
        return AmountScan(found.distinctBy { it.text }, discounts.distinct())
    }

    /** 成功页同时展示原价与立减时（原价 - 立减 = 实付），用这个等式确认实付金额。 */
    private fun reconcileWithDiscounts(amounts: List<Long>, discounts: List<Long>): Long? {
        val candidates = discounts.filter { it > 0L }.flatMap { discount ->
            amounts.mapNotNull { amount -> (amount - discount).takeIf { it > 0L && it in amounts } }
        }.distinct()
        return candidates.singleOrNull()
    }

    internal fun extractMerchant(fields: ReceiptFields): String? {
        val labelled = fields.merchants.map(String::trim)
            .filter { it.length in 2..40 && it !in chrome && !containsAny(it, metadataFragments) }
            .distinct().singleOrNull()
        if (labelled != null) return labelled
        val tokens = normalizeTokens(fields)
        if (tokens.isEmpty()) return null
        val scan = amountsIn(tokens, PaymentKind.MERCHANT)
        val amountIndices = scan.found.map { it.tokenIndex }.toMutableSet()
        // 也把独立负号金额（如 -1799.00）纳入锚点位置，便于紧邻商户提取
        tokens.forEachIndexed { idx, tok ->
            if (Regex("""^[-−－][0-9]{1,8}(?:,[0-9]{3})*\.[0-9]{2}$""").matches(tok)) amountIndices += idx
        }
        return candidateMerchant(tokens, amountIndices)
    }

    private fun candidateMerchant(tokens: List<String>, amountTokens: Set<Int>): String? {
        val anchorIndices = buildSet {
            addAll(amountTokens)
            tokens.forEachIndexed { idx, tok ->
                if (tok in merchantSuccess || tok in returnToMerchant) add(idx)
            }
        }
        val candidates = tokens.mapIndexedNotNull { index, token ->
            val keyPrefix = token.substringBefore('：').substringBefore(':').trim()
            when {
                index in amountTokens -> null
                token in chrome || keyPrefix in chrome || token in merchantSuccess || token in transferSuccess || token in packetSuccess -> null
                token.length !in 2..40 -> null
                !token.any(Char::isLetter) -> null
                token.contains("单号") || token.contains("交易号") || token.matches(paymentId) && token.any(Char::isDigit) -> null
                dateLikeToken.containsMatchIn(token) -> null
                token.any { it in "¥￥" } || token.matches(Regex("""[0-9.,%+\-−－]+""")) -> null
                containsAny(token, metadataFragments) -> null
                token.startsWith("实付") || token.startsWith("付款金额") || token.startsWith("支付金额") -> null
                else -> index to token
            }
        }
        if (candidates.isEmpty()) return null
        // 优先选择紧邻实付金额或成功状态的商户名（微信支付成功页：支付成功 -> 商户名 -> ¥金额 / -金额 -> 商户名）
        if (anchorIndices.isNotEmpty()) {
            val near = candidates.minByOrNull { (idx, _) ->
                anchorIndices.minOf { anchor -> kotlin.math.abs(idx - anchor) }
            }
            if (near != null && anchorIndices.minOf { kotlin.math.abs(near.first - it) } <= 2) {
                return near.second
            }
        }
        return candidates.first().second
    }

    fun match(
        source: PaymentSource,
        fields: ReceiptFields,
        observedAt: Long,
        zone: ZoneId,
        nativeSession: String?,
        outgoing: WechatOutgoing?,
        allowMissingAmount: Boolean,
        trace: ((PaymentStep, String) -> Unit)? = null
    ): ParsedPaymentSignal? {
        val tokens = normalizeTokens(fields)
        if (tokens.isEmpty() || fields.exclusion in setOf(ReceiptExclusion.AUTHENTICATION,
                ReceiptExclusion.HISTORY, ReceiptExclusion.FAILURE, ReceiptExclusion.UNPAID)) return null
        val joined = tokens.joinToString("")
        if (containsAny(joined, failure) || pendingState.containsMatchIn(joined)) {
            trace?.invoke(PaymentStep.SUCCESS, "失败、取消或未完成页面，停止识别")
            return null
        }
        if (containsAny(joined, incoming)) {
            trace?.invoke(PaymentStep.SUCCESS, "收款、到账或领取页面，不记为支出")
            return null
        }
        if (containsAny(joined, sensitive)) {
            trace?.invoke(PaymentStep.RULE, "付款码或认证页面，不读取为支出")
            return null
        }
        if (containsAny(joined, history)) {
            trace?.invoke(PaymentStep.RULE, "历史或订单详情页面，不记为现场支出")
            return null
        }

        val packetMarker = outgoing == WechatOutgoing.RED_PACKET || packetSuccess.any { it in joined }
        if (packetMarker && Regex("待领取|未领取|退还|已退|已过期|优惠红包|商家红包|消费红包").containsMatchIn(joined)) return null
        val transferMarker = outgoing == WechatOutgoing.TRANSFER || transferSuccess.any { it in joined } ||
            waitingForPayment.containsMatchIn(joined) || "转账给" in joined || "转账金额" in joined ||
            "已向" in joined && "转账" in joined || "向" in joined && "转账" in joined || "群收款" in joined
        if (packetMarker && transferMarker) {
            trace?.invoke(PaymentStep.RULE, "同时命中红包和转账，结构冲突")
            return null
        }
        val kind = when {
            packetMarker -> PaymentKind.RED_PACKET
            transferMarker -> PaymentKind.TRANSFER
            else -> PaymentKind.MERCHANT
        }

        val explicitSuccess = merchantSuccess.any { it in joined } ||
            transferSuccess.any { it in joined } || packetSuccess.any { it in joined } ||
            waitingForPayment.containsMatchIn(joined)
        // 微信小程序付款完成后会直接回到商家结果页：商户名 + 唯一金额 + “返回商家”，
        // 页面节点可能没有任何“支付成功”文字。只在返回商家结构完整时放行，不把
        // 普通“完成”页、历史详情或订单页当作回执。
        val structuralSuccess = returnToMerchant.any { it in tokens }
        if (!explicitSuccess && !structuralSuccess) {
            trace?.invoke(PaymentStep.SUCCESS, "没有可见的成功状态")
            return null
        }

        val scan = amountsIn(tokens, kind)
        val found = scan.found
        val foundMinor = found.mapNotNull { PaymentReceiptRules.parseMinor("¥${it.text}") }
        val labelled = fields.amounts.mapNotNull(PaymentReceiptRules::parseMinor).distinct()
        val chosen = when {
            kind == PaymentKind.TRANSFER && (labelled + foundMinor).distinct().size > 1 -> return null
            labelled.size > 1 -> return null
            labelled.size == 1 -> labelled.single()
            foundMinor.distinct().size == 1 -> foundMinor.distinct().single()
            foundMinor.distinct().size > 1 -> {
                val reconciled = reconcileWithDiscounts(foundMinor.distinct(), scan.discountsMinor)
                if (reconciled != null) {
                    trace?.invoke(PaymentStep.AMOUNT, "成功页含原价与立减，按实付金额识别")
                    reconciled
                } else {
                    trace?.invoke(PaymentStep.AMOUNT, "成功页出现多个不同金额，停止识别")
                    return null
                }
            }
            else -> null
        }
        if (chosen == null && !allowMissingAmount) {
            trace?.invoke(PaymentStep.AMOUNT, "成功页没有唯一金额，保留给手动金额模式")
            return null
        }

        val amountTokens = found.map { it.tokenIndex }.toSet()
        val merchant = when (kind) {
            PaymentKind.TRANSFER -> TransferRecipient.screen(tokens) ?: if (source == PaymentSource.WECHAT) "微信转账" else "支付宝转账"
            PaymentKind.RED_PACKET -> if (source == PaymentSource.WECHAT) "微信红包" else "支付宝红包"
            PaymentKind.MERCHANT -> fields.merchants.map(String::trim).filter { it.length in 1..40 }.distinct().singleOrNull()
                ?: candidateMerchant(tokens, amountTokens)
        }
        if (!explicitSuccess) {
            if (kind != PaymentKind.MERCHANT) {
                trace?.invoke(PaymentStep.RULE, "付款完成页缺少明确的转账或红包成功状态")
                return null
            }
            if (merchant == null) {
                trace?.invoke(PaymentStep.RULE, "付款完成页缺少可核对的商户")
                return null
            }
        }
        val identityValue = fields.paymentIds.map(String::trim).distinct().singleOrNull()
        if (fields.paymentIds.isNotEmpty() && (identityValue == null || !paymentId.matches(identityValue))) {
            trace?.invoke(PaymentStep.RULE, "订单标识冲突或无效")
            return null
        }
        val session = nativeSession ?: return null
        val identity = identityValue?.let { "id:$it" } ?: "session:$session"
        val manual = chosen == null
        val prefix = source.name.lowercase()
        val rule = if (manual) "${prefix}-screen-manual-${kind.ruleWord}-v1"
        else "${prefix}-screen-${kind.ruleWord}-out-v1"
        trace?.invoke(PaymentStep.AMOUNT, if (manual) "成功页缺少金额，等待手动填写" else "成功页已读到唯一金额")
        trace?.invoke(PaymentStep.RULE, "命中 $rule")
        return ParsedPaymentSignal(
            ruleId = rule,
            sourcePackage = source.packageName,
            detectedType = TransactionType.EXPENSE,
            amountMinor = chosen ?: 0L,
            merchant = merchant,
            dedupKey = PaymentReceiptRules.identityKey(source, identity),
            reference = identityValue?.let { PaymentReceiptRules.identityKey(source, "id:$it") },
            capturedAtEpochMs = observedAt,
            manualAmount = manual
        )
    }
}
