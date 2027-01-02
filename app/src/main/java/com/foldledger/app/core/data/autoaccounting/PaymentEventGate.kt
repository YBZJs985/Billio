package com.foldledger.app.core.data.autoaccounting

internal enum class PaymentRoute(val label: String) {
    SCAN("扫一扫"), VERIFY("付款验证"), CHECKOUT("收银台"), RESULT("付款结果页"),
    CHAT("微信聊天"), TRANSFER_DETAIL("微信转账详情"), BILL("微信网页容器"),
    TRANSFER("微信转账"), RED_PACKET("微信发红包"),
    APP_ENTRY("支付宝启动"), APP_RETURN("支付宝跳转"), PAY_CODE("微信付款码"), MERCHANT("微信商户收银台"), FRAGMENT("微信原生容器"),
    WECHAT_CONTAINER("微信小程序/轻应用候选"), WECHAT_WALLET("微信钱包/订单结果候选"), ALIPAY_MSP("支付宝 MSP 收银台"),
    NATIVE_RESULT("原生结果候选"), OTHER("其他应用页面"), VIEW("普通视图事件")
}

internal data class PaymentWindow(val source: PaymentSource, val id: Int)

internal data class ReceiptVisit(
    val window: PaymentWindow, val attempt: Long, val native: Boolean, val checkout: Boolean,
    val merchantFlow: Boolean = false,
    val verifiedReturn: Boolean = false,
    val outgoing: WechatOutgoing? = null,
    val billFor: Long? = null,
    val detailRoute: PaymentRoute? = null,
    val noticeOnly: Boolean = false,
    /**
     * 页面类名本身即可疑的独立候选：没有前置付款入口时可只读核对，
     * 只能由 PaymentStandaloneRules 的强回执规则采纳，不能走入口后的宽松分支。
     */
    val standalone: PaymentRoute? = null
) {
    fun nativeKey(prefix: String): String? =
        if (native && (checkout || verifiedReturn)) "$prefix:$attempt" else null
}

internal data class PaymentGateResult(
    val route: PaymentRoute,
    val reason: String,
    val attempt: Long? = null,
    val visit: ReceiptVisit? = null
)

/** A screen can only be considered during a fresh, same-app payment flow. */
internal class PaymentEventGate {
    private data class Entry(
        val window: PaymentWindow,
        val route: PaymentRoute,
        val attempt: Long,
        val at: Long,
        val checkout: Boolean
    ) {
        val lifetime: Long get() = when (route) {
            PaymentRoute.CHECKOUT, PaymentRoute.WECHAT_CONTAINER, PaymentRoute.WECHAT_WALLET,
            PaymentRoute.ALIPAY_MSP -> 120_000L
            else -> 20_000L
        }
    }

    private fun Entry.outgoing() = when (route) {
        PaymentRoute.TRANSFER -> WechatOutgoing.TRANSFER
        PaymentRoute.RED_PACKET -> WechatOutgoing.RED_PACKET
        else -> null
    }

    // Only retain the originating attempt and monotonic time, never chat or recipient data.
    private data class Recovery(
        val attempt: Long,
        val resultAt: Long,
        val detailAt: Long? = null,
        val detailWindow: PaymentWindow? = null
    )
    private var missed: Recovery? = null

    fun cancelRecovery(visit: ReceiptVisit, failed: Boolean) {
        if (!isStillResult(visit)) return
        missed = null
        if (failed) reset()
    }

    // A result window establishes only a clock for later correlation. It is never proof of payment.
    fun rememberIncompleteTransfer(visit: ReceiptVisit, now: Long): Boolean {
        if (visit.outgoing != WechatOutgoing.TRANSFER || visit.billFor != null ||
            !isCurrent(visit, now) || isClaimed(visit)) return false
        if (missed?.attempt != visit.attempt) missed = Recovery(visit.attempt, now)
        return true
    }

    private var entry: Entry? = null
    private var active: ReceiptVisit? = null
    private var claimedAttempt: Long? = null
    private var verifiedAttempt: Long? = null
    fun verified(visit: ReceiptVisit) = verifiedAttempt == visit.attempt
    private val resultParents = linkedMapOf<PaymentWindow, Long>()

    // RemittanceUI can be reused by WeChat. Remember the independent result instead.
    private val transferResults = linkedMapOf<PaymentWindow, Pair<Long, Long>>()

    private fun acceptResult(start: Entry, window: PaymentWindow, now: Long): Boolean {
        if (start.route != PaymentRoute.TRANSFER) {
            resultParents[start.window] = now
            return true
        }
        transferResults.entries.removeAll { now - it.value.second > 120_000L }
        val prior = transferResults[window]
        if (prior != null && prior.first != start.attempt) return false
        transferResults[window] = start.attempt to now
        return true
    }

    fun evaluate(window: PaymentWindow, route: PaymentRoute, now: Long): PaymentGateResult {
        if (entry?.window?.source != window.source) reset()
        if (route == PaymentRoute.BILL || route == PaymentRoute.TRANSFER_DETAIL) {
            active?.takeIf { it.detailRoute == route && it.window == window && isClaimed(it) }?.let {
                return PaymentGateResult(route, "该转出已处理，保持确认状态", it.attempt)
            }
        }
        val candidate = missed?.takeIf { window.source == PaymentSource.WECHAT && now - it.resultAt in 0..90_000L }
        missed = candidate
        val start = entry?.takeIf { now - it.at in 0..it.lifetime }
        // 微信小程序、群收款和生活缴费小程序的付款完成页经常沿用应用自有 Activity，
        // 类名不含 wallet/result/success。付款入口之后第一次出现的新窗口先作为候选页读取，
        // 由解析器用“成功状态/返回商家 + 唯一金额 + 商户”排除普通页面。只放行一个候选窗口；
        // 后续非支付页面仍会清除资格，避免在付款入口后持续读取无关页面。
        if (route == PaymentRoute.OTHER && start != null && active == null && window.id >= 0 &&
            window != start.window && start.route in GENERIC_RECEIPT_PARENTS
        ) {
            val visit = ReceiptVisit(
                window, start.attempt, native = true, checkout = true,
                merchantFlow = start.route == PaymentRoute.MERCHANT,
                verifiedReturn = start.route == PaymentRoute.VERIFY && window.source == PaymentSource.ALIPAY,
                outgoing = start.outgoing()
            )
            active = visit
            val armed = rememberIncompleteTransfer(visit, now)
            val path = when {
                start.outgoing() != null -> "核对本次转出"
                start.route == PaymentRoute.CHECKOUT -> "小程序/应用付款完成页"
                start.route == PaymentRoute.MERCHANT -> "商户付款完成页"
                else -> "${start.route.label}后的应用页"
            }
            return PaymentGateResult(
                route,
                if (armed) "$path · 保留现场时间 90 秒" else path,
                start.attempt, visit
            )
        }
        return when (route) {
            PaymentRoute.CHAT, PaymentRoute.TRANSFER_DETAIL, PaymentRoute.BILL -> {
                if (candidate == null || window.id < 0) {
                    reset()
                    return PaymentGateResult(route, "没有近期未识别的转出，跳过回看")
                }
                if (claimedAttempt == candidate.attempt) {
                    reset()
                    return PaymentGateResult(route, "同一次转出已经处理，不重复核对")
                }
                if (route == PaymentRoute.CHAT) {
                    if (candidate.detailAt != null) {
                        reset()
                        return PaymentGateResult(route, "已退出转账详情")
                    }
                    active = null
                    entry = Entry(window, route, candidate.attempt, candidate.resultAt, false)
                    return PaymentGateResult(route, "保留转出时间，不读取聊天", candidate.attempt)
                }
                if (candidate.detailAt != null && now - candidate.detailAt !in 0..10_000L) {
                    reset()
                    return PaymentGateResult(route, "转账详情核对超时")
                }
                if (route == PaymentRoute.TRANSFER_DETAIL) {
                    if ((candidate.detailWindow != null && candidate.detailWindow != window) ||
                        active?.detailRoute == PaymentRoute.BILL) {
                        reset()
                        return PaymentGateResult(route, "已切换详情，停止核对")
                    }
                    if (candidate.detailAt == null) missed = candidate.copy(detailAt = now, detailWindow = window)
                    entry = Entry(window, route, candidate.attempt, candidate.resultAt, false)
                } else if (entry?.route != PaymentRoute.TRANSFER_DETAIL || candidate.detailWindow == null ||
                    candidate.detailWindow == window ||
                    (active?.detailRoute == PaymentRoute.BILL && active?.window != window)) {
                    reset()
                    return PaymentGateResult(route, "缺少紧邻的转账详情，跳过普通网页")
                }
                val visit = ReceiptVisit(window, candidate.attempt, native = true, checkout = true,
                    outgoing = WechatOutgoing.TRANSFER, billFor = candidate.resultAt, detailRoute = route)
                active = visit
                val path = if (route == PaymentRoute.BILL) "账单网页" else "原生详情"
                PaymentGateResult(route, "核对本次转出 · $path · 距结果窗口 ${now - candidate.resultAt} ms", candidate.attempt, visit)
            }
            PaymentRoute.APP_ENTRY -> {
                // A launch is never a checkout. Do not inspect login or count it as a successful payment.
                reset()
                if (window.source == PaymentSource.ALIPAY && window.id >= 0) entry = Entry(window, route, now, now, false)
                PaymentGateResult(route, "普通启动，不读取登录页，只有新支出通知可以佐证后续跳转", entry?.attempt)
            }
            PaymentRoute.APP_RETURN -> {
                if (window.source != PaymentSource.ALIPAY || start?.route != PaymentRoute.APP_ENTRY ||
                    window.id < 0 || window == start.window || active?.let { it.window != window } == true) {
                    reset()
                    return PaymentGateResult(route, "没有匹配的近期启动，不核对通知")
                }
                val visit = ReceiptVisit(window, start.attempt, native = true, checkout = false, noticeOnly = true)
                active = visit
                PaymentGateResult(route, "已跳转，等待同次支付宝新支出通知，不读取页面", start.attempt, visit)
            }
            PaymentRoute.PAY_CODE -> {
                // Never scan a payment code. Only a fresh merchant receipt can qualify the next separate window.
                if (start?.route != route || start.window != window) {
                    reset()
                    if (window.source == PaymentSource.WECHAT && window.id >= 0)
                        entry = Entry(window, route, now, now, false)
                }
                PaymentGateResult(route, "仅等待新商户付款通知，不读取付款码", entry?.attempt)
            }
            PaymentRoute.WECHAT_CONTAINER, PaymentRoute.WECHAT_WALLET, PaymentRoute.ALIPAY_MSP -> {
                val validSource = (route == PaymentRoute.ALIPAY_MSP && window.source == PaymentSource.ALIPAY) ||
                    (route != PaymentRoute.ALIPAY_MSP && window.source == PaymentSource.WECHAT)
                if (!validSource || window.id < 0) {
                    reset()
                    return PaymentGateResult(route, "候选页面来源或窗口无效，跳过只读核对")
                }
                val previous = active?.takeIf { it.window == window && it.standalone == route }
                val visit = previous ?: ReceiptVisit(
                    window, now, native = true, checkout = true, standalone = route
                ).also { missed = null }
                active = visit
                // 候选页持续收到内容事件时，用当前前台事件为它续期；离页后的 OTHER/CHAT 会清空资格。
                entry = Entry(window, route, visit.attempt, now, checkout = true)
                return PaymentGateResult(
                    route,
                    if (previous == null) "已适配页面 · 尚无入口，先只读核对强回执"
                    else "已适配页面内容更新 · 继续核对强回执",
                    visit.attempt, visit
                )
            }
            PaymentRoute.TRANSFER, PaymentRoute.RED_PACKET, PaymentRoute.MERCHANT -> {
                if (start?.window != window || start?.route != route) missed = null
                if (window.source != PaymentSource.WECHAT) {
                    reset()
                    return PaymentGateResult(route, "付款来源不匹配")
                }
                // The cashier is reported again when verification closes and on back navigation.
                resultParents.entries.removeAll { now - it.value > 120_000L }
                if (window.id < 0 || (route != PaymentRoute.TRANSFER && window in resultParents && start?.window != window && start?.route != PaymentRoute.SCAN)) {
                    reset()
                    return PaymentGateResult(route, "已离开的付款窗口，跳过回看")
                }
                val payment = start?.takeIf {
                    it.route == route && it.window == window &&
                        !(route == PaymentRoute.TRANSFER && (claimedAttempt == it.attempt || missed?.attempt == it.attempt))
                }
                    ?: Entry(window, route, now, now, checkout = true)
                if (route == PaymentRoute.TRANSFER) missed = null
                if (start?.route == PaymentRoute.SCAN) verifiedAttempt = payment.attempt
                entry = payment.copy(at = now)
                active = null
                PaymentGateResult(route, "已关联${route.label}，等待独立结果窗口", payment.attempt)
            }
            PaymentRoute.FRAGMENT -> {
                if (start == null || start.route !in FRAGMENT_RESULT_PARENTS ||
                    start.window == window || window.id < 0) {
                    reset()
                    PaymentGateResult(route, "缺少近期微信付款入口，跳过普通容器")
                } else {
                    if (!acceptResult(start, window, now)) {
                        active = null
                        return PaymentGateResult(route, "已处理过的转账结果窗口，跳过回看", start.attempt)
                    }
                    val visit = ReceiptVisit(window, start.attempt, native = true, checkout = true,
                        merchantFlow = start.route == PaymentRoute.MERCHANT, outgoing = start.outgoing(),
                        noticeOnly = start.route == PaymentRoute.PAY_CODE)
                    active = visit
                    val armed = rememberIncompleteTransfer(visit, now)
                    val reason = if (armed) "已关联微信转账，保留现场时间 90 秒，等候结果或详情凭证"
                        else "已关联${start.route.label}，核对现场成功凭证"
                    PaymentGateResult(route, reason, visit.attempt, visit)
                }
            }
            PaymentRoute.SCAN, PaymentRoute.VERIFY, PaymentRoute.CHECKOUT -> {
                if ((route == PaymentRoute.CHECKOUT || route == PaymentRoute.VERIFY) && start?.outgoing() != null && active == null) {
                    return PaymentGateResult(route, "微信发送验证中，保留现场资格", start.attempt)
                }
                missed = null
                if (start == null || start.window != window || start.route != route || (active != null && route != PaymentRoute.VERIFY)) {
                    val ongoing = start?.takeIf {
                        active == null && (route == PaymentRoute.VERIFY ||
                            (route == PaymentRoute.CHECKOUT && it.route != route))
                    }
                    entry = Entry(window, route, ongoing?.attempt ?: now, now,
                        route == PaymentRoute.CHECKOUT || ongoing?.checkout == true)
                }
                active = null
                if (route == PaymentRoute.VERIFY && start?.checkout == true ||
                    route == PaymentRoute.CHECKOUT && start?.route == PaymentRoute.SCAN) {
                    verifiedAttempt = entry?.attempt
                }
                PaymentGateResult(route, "已记录付款入口，仅跟踪后续结果窗口", entry?.attempt)
            }
            PaymentRoute.RESULT, PaymentRoute.NATIVE_RESULT -> {
                val previous = active?.takeIf { it.window == window }
                val visit = when {
                    start == null || start.route in setOf(PaymentRoute.CHAT, PaymentRoute.TRANSFER_DETAIL) -> null
                    previous != null -> previous
                    start.route == PaymentRoute.APP_ENTRY -> null
                    start.route == PaymentRoute.PAY_CODE -> if (window == start.window || window.id < 0) null
                        else ReceiptVisit(window, start.attempt, native = true, checkout = false, noticeOnly = true)
                    start.outgoing() != null -> {
                        if (window.id < 0 || window == start.window) null else {
                            if (!acceptResult(start, window, now)) {
                                active = null
                                return PaymentGateResult(route, "已处理过的转账结果窗口，跳过回看", start.attempt)
                            }
                            ReceiptVisit(window, start.attempt, native = true, checkout = true, outgoing = start.outgoing())
                        }
                    }
                    route == PaymentRoute.NATIVE_RESULT && (start.window == window || window.id < 0) -> null
                    else -> ReceiptVisit(window, start.attempt, native = route == PaymentRoute.NATIVE_RESULT,
                        checkout = start.checkout, verifiedReturn = start.route == PaymentRoute.VERIFY && start.window.id >= 0 &&
                            window.source == PaymentSource.ALIPAY && window.id >= 0 && window != start.window)
                }
                active = visit
                if (route == PaymentRoute.RESULT && visit != null) rememberIncompleteTransfer(visit, now)
                PaymentGateResult(
                    route, if (visit == null) "缺少近期同应用的付款入口或仍在入口窗口" else "已关联现场付款入口",
                    start?.attempt, visit
                )
            }
            PaymentRoute.OTHER -> {
                if (candidate != null && candidate.detailAt == null && entry?.route == PaymentRoute.CHAT) {
                    active = null
                    return PaymentGateResult(route, "跳过过渡窗口，不读取内容", candidate.attempt)
                }
                reset()
                PaymentGateResult(route, "页面不属于付款流程，清除现场资格", start?.attempt)
            }
            PaymentRoute.VIEW -> {
                // Alipay may return from biometric verification by updating the underlying window.
                if (start?.route == PaymentRoute.VERIFY && start.window.id >= 0 && window != start.window &&
                    window.id >= 0 && active?.window != window
                ) {
                    active = ReceiptVisit(window, start.attempt, native = true, checkout = start.checkout,
                        verifiedReturn = window.source == PaymentSource.ALIPAY)
                }
                val visit = active?.takeIf { it.window == window }
                if (visit?.standalone != null && window.id >= 0 && window.source == visit.window.source) {
                    entry = Entry(window, visit.standalone, visit.attempt, now, checkout = true)
                }
                PaymentGateResult(
                    route, when {
                        visit == null -> "尚无当前窗口的付款结果页事件"
                        visit.verifiedReturn -> "支付宝验证后返回，核对原生商户回执"
                        else -> "付款结果页内容更新"
                    },
                    start?.attempt, visit
                )
            }
        }
    }

    fun noticeAttempt(source: PaymentSource, now: Long): Long? = entry?.takeIf {
        it.window.source == source && now - it.at in 0..it.lifetime && it.attempt != claimedAttempt &&
            it.route !in setOf(PaymentRoute.SCAN, PaymentRoute.CHAT, PaymentRoute.TRANSFER_DETAIL) &&
            active?.billFor == null
    }?.attempt

    fun currentResult(now: Long) = active?.takeIf { isCurrent(it, now) && !isClaimed(it) && it.billFor == null }

    fun isCurrent(visit: ReceiptVisit, now: Long): Boolean = isStillResult(visit) &&
        trackedSource(now) != null && (if (visit.billFor == null) entry?.let { now - it.at in 0..it.lifetime } == true
        else missed?.attempt == visit.attempt && now - visit.billFor in 0..90_000L && missed?.detailAt?.let { now - it in 0..10_000L } == true)

    fun awaitingDetails(visit: ReceiptVisit, now: Long): Boolean =
        visit.billFor == null && missed?.attempt == visit.attempt && !isClaimed(visit) && isCurrent(visit, now)

    fun isStillResult(visit: ReceiptVisit): Boolean = active == visit

    fun isClaimed(visit: ReceiptVisit): Boolean = claimedAttempt == visit.attempt

    private val claimedReferences = mutableSetOf<String>()
    fun hasReference(visit: ReceiptVisit, reference: String) = isClaimed(visit) && reference in claimedReferences

    fun claim(visit: ReceiptVisit, reference: String? = null) {
        if (!isClaimed(visit)) claimedReferences.clear()
        if (reference != null) claimedReferences += reference
        if (visit.billFor == null) missed = null
        claimedAttempt = visit.attempt
    }

    fun release(visit: ReceiptVisit, reference: String? = null) {
        if (!isClaimed(visit)) return
        claimedReferences.remove(reference)
        if (claimedReferences.isEmpty()) claimedAttempt = null
    }

    fun trackedSource(now: Long): PaymentSource? =
        entry?.takeIf { now - it.at in 0..it.lifetime }?.window?.source
            ?: missed?.takeIf { now - it.resultAt in 0..90_000L }?.let { PaymentSource.WECHAT }

    /** O(1) 只读快判：当前是否存在未过期的支付入口、结果窗口或待回看转账。 */
    fun hasLiveSession(now: Long): Boolean =
        active != null || trackedSource(now) != null

    fun reset() {
        missed = null
        entry = null
        verifiedAttempt = null
        claimedReferences.clear()
        active = null
        claimedAttempt = null
    }

    private companion object {
        /** 这些入口之后的新窗口才允许作为“没有成功字样”的通用付款完成页候选。 */
        val GENERIC_RECEIPT_PARENTS = setOf(
            PaymentRoute.CHECKOUT, PaymentRoute.VERIFY, PaymentRoute.MERCHANT, PaymentRoute.ALIPAY_MSP
        )
        val FRAGMENT_RESULT_PARENTS = setOf(
            PaymentRoute.MERCHANT, PaymentRoute.PAY_CODE, PaymentRoute.CHECKOUT,
            PaymentRoute.VERIFY, PaymentRoute.TRANSFER, PaymentRoute.RED_PACKET
        )
    }
}
