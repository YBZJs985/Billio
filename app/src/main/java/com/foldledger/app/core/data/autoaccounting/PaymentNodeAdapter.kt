package com.foldledger.app.core.data.autoaccounting

import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo

internal object PaymentNodeAdapter {
    /** 微信容器页：类名本身只说明“可能承载付款结果”，不能单独作为付款证据。 */
    private val WECHAT_CONTAINER_PAGES = setOf(
        "com.tencent.mm.plugin.appbrand.ui.AppBrandUI00",
        "com.tencent.mm.plugin.lite.ui.WxaLiteAppTransparentLiteUI",
        "com.tencent.mm.plugin.lite.ui.WxaLiteAppLiteUI"
    )

    /** 微信钱包中转、订单结果页；必须由强回执字段或通知佐证。 */
    private val WECHAT_WALLET_PAGES = setOf(
        "com.tencent.mm.plugin.wallet_index.ui.WalletBrandUI",
        "com.tencent.mm.plugin.wallet_core.ui.WalletOrderInfoNewUI",
        "com.tencent.mm.plugin.wallet_index.ui.OrderHandlerUI"
    )

    /** 支付宝按收银台读取的两个 MSP 容器。 */
    private val ALIPAY_MSP_PAGES = setOf(
        "com.alipay.android.msp.ui.views.MspContainerActivity",
        "com.alipay.android.msp.ui.views.MspUniRenderActivity"
    )

    private val amountLabels = setOf("实付金额", "实付", "实际支付", "付款金额", "支付金额",
        "转账金额", "红包金额", "红包总额", "总金额")
    private val merchantLabels = setOf("商户名称", "商户全称", "商户", "商家名称", "商家",
        "收款方", "收款人", "收款商户", "交易对方", "付款给")
    private val idLabels = setOf("支付单号", "支付订单号", "交易单号", "交易号")
    private val timeLabels = setOf("支付时间", "付款时间", "交易时间")
    private val excluded = mapOf(
        ReceiptExclusion.FAILURE to setOf("支付失败", "付款失败", "支付取消", "付款取消", "已取消", "交易关闭"),
        ReceiptExclusion.UNPAID to setOf("待支付", "未支付", "支付中", "付款中", "处理中", "支付处理中", "交易处理中"),
        ReceiptExclusion.HISTORY to setOf("支付详情", "账单详情", "交易详情", "历史订单", "订单详情", "我的账单"),
        ReceiptExclusion.UNSUPPORTED to setOf("红包", "转账", "退款", "收款", "收款成功", "转账成功", "退款成功"),
        ReceiptExclusion.AUTHENTICATION to setOf("付款码", "支付密码", "确认付款", "身份验证", "验证指纹", "指纹支付")
    )
    private val excludedLabels = excluded.values.flatten().toSet()
    private val resultClass = Regex("(result|success|receipt)", RegexOption.IGNORE_CASE)
    private val splitAmount = Regex("""[0-9]{1,10}[.][0-9]{2}""")
    private val currencyText = Regex("""[¥￥]\s*[0-9][0-9,.]*""")
    private val successLabels = PaymentSource.entries.flatMap { it.success }.toSet()
    private val directSuccessLabels = successLabels + setOf("付款完成", "已付款", "转账完成", "转账已成功", "转账成功", "已转账", "转账已发出", "已转出",
        "已发起转账", "待对方确认收款") + sentPacketMarkers
    private val labelledStateKeys = setOf("当前状态", "交易状态", "支付状态", "订单状态", "交易结果")
    private val directOrReturnLabels = directSuccessLabels + setOf("返回商家")
    private val checkoutMerchantPatterns = listOf(
        Regex("""^向([^¥￥\r\n]{2,32}?)(?:付款|支付)$"""),
        Regex("""^(?:付款给|收款方|收款人|商户名称|商户全称|商户|商家)[：:\s]*(.+)$""")
    )
    private val ignoredDescriptions = setOf(
        "返回", "关闭", "更多", "分享", "收藏", "搜索", "头像", "图标", "图片", "按钮",
        "清除", "删除", "确认", "取消", "下一步", "上一步", "刷新", "展开", "收起", "查看"
    )
    private val sensitiveDescription = Regex("""\d{7,}|密码|验证码|卡号|手机号|身份证|https?://""")

    private fun ownsRoute(source: PaymentSource, name: String): Boolean = when (source) {
            PaymentSource.WECHAT -> name.startsWith("com.tencent.mm.plugin.wallet") || name.startsWith("com.tencent.mm.plugin.wxpay")
            PaymentSource.ALIPAY -> name.startsWith("com.alipay.mobile.cashier") ||
                name.startsWith("com.alipay.android.app") || name.startsWith("com.eg.android.alipaygphone") ||
                name.startsWith("com.alipay.android.msp.")
            PaymentSource.MERCHANT_APP, PaymentSource.BANK_CARD, PaymentSource.CREDIT_NOTICE -> false
    }

    fun isCheckoutRoute(source: PaymentSource, route: String): Boolean {
        val name = route.lowercase()
        if (!ownsRoute(source, name) || resultClass.containsMatchIn(name)) return false
        val leaf = name.substringAfterLast('.')
        if (listOf("login", "history", "detail", "setting", "transfer", "refund", "redpacket").any { it in leaf }) return false
        return listOf("pay", "cashier", "checkout", "verify").any { it in leaf }
    }

    fun isPaymentRoute(source: PaymentSource, route: String): Boolean {
        val name = route.lowercase()
        return ownsRoute(source, name) && resultClass.containsMatchIn(name) &&
            listOf("history", "detail", "verify", "password", "fingerprint", "refund").none { it in name }
    }

    fun classify(source: PaymentSource, windowState: Boolean, className: String): PaymentRoute = when {
        !windowState -> PaymentRoute.VIEW
        source.packageName == "lab.billio.wallet" && className == "lab.billio.sim.Checkout" -> PaymentRoute.CHECKOUT
        source.packageName == "lab.billio.wallet" && className == "lab.billio.sim.PayResult" -> PaymentRoute.RESULT
        source == PaymentSource.WECHAT && className == "com.tencent.mm.ui.chatting.ChattingUI" -> PaymentRoute.CHAT
        source == PaymentSource.WECHAT && className in WECHAT_CONTAINER_PAGES -> PaymentRoute.WECHAT_CONTAINER
        source == PaymentSource.WECHAT && className in WECHAT_WALLET_PAGES -> PaymentRoute.WECHAT_WALLET
        source == PaymentSource.ALIPAY && className in ALIPAY_MSP_PAGES -> PaymentRoute.ALIPAY_MSP
        source == PaymentSource.WECHAT && className.startsWith("com.tencent.mm.") &&
            className.endsWith(".RemittanceDetailUI") -> PaymentRoute.TRANSFER_DETAIL
        source == PaymentSource.WECHAT && className == "com.tencent.mm.plugin.webview.ui.tools.MMWebViewUI" ->
            PaymentRoute.BILL
        source == PaymentSource.WECHAT && className.startsWith("com.tencent.mm.") &&
            className.endsWith(".RemittanceUI") -> PaymentRoute.TRANSFER
        source == PaymentSource.WECHAT && className.startsWith("com.tencent.mm.plugin.luckymoney.") &&
            isWechatRedPacketSendActivity(className.substringAfterLast('.')) -> PaymentRoute.RED_PACKET
        source == PaymentSource.WECHAT && className.startsWith("com.tencent.mm.") &&
            className.endsWith(".WalletMerchantPayUI") -> PaymentRoute.MERCHANT
        source == PaymentSource.WECHAT && className.startsWith("com.tencent.mm.") &&
            className.endsWith(".WalletOfflineEntranceUI") -> PaymentRoute.PAY_CODE
        source == PaymentSource.WECHAT && className.startsWith("com.tencent.mm.") &&
            className.endsWith(".UIPageFragmentActivity") -> PaymentRoute.FRAGMENT
        source == PaymentSource.WECHAT && className == "com.tencent.mm.plugin.scanner.ui.BaseScanUI" -> PaymentRoute.SCAN
        source == PaymentSource.ALIPAY && className.startsWith(source.packageName + ".") &&
            className.endsWith(".AlipayLogin") -> PaymentRoute.APP_ENTRY
        source == PaymentSource.ALIPAY && className.startsWith("com.alipay.mobile.") &&
            className.endsWith(".SchemeLauncherActivity") -> PaymentRoute.APP_RETURN
        source == PaymentSource.ALIPAY && className == "com.alipay.mobile.scan.as.main.MainCaptureActivity" -> PaymentRoute.SCAN
        source == PaymentSource.ALIPAY && className.startsWith("com.alipay.mobile.") &&
            className.substringAfterLast('.') == "FingerprintCheckActivity" -> PaymentRoute.VERIFY
        isPaymentRoute(source, className) -> PaymentRoute.RESULT
        isCheckoutRoute(source, className) -> PaymentRoute.CHECKOUT
        className == "android.app.Dialog" -> PaymentRoute.NATIVE_RESULT
        className.startsWith(source.packageName + ".") ||
            (source == PaymentSource.ALIPAY && (className.startsWith("com.alipay.mobile.") ||
                className.startsWith("com.alipay.android.app.") || className.startsWith("com.alipay.android.msp."))) -> PaymentRoute.OTHER
        else -> PaymentRoute.VIEW
    }

    private fun isWechatRedPacketSendActivity(leaf: String): Boolean {
        if (leaf in setOf("LuckyMoneyPrepareUI", "LuckyMoneyPrepareUIV2", "LuckyMoneyNewYearSendUI", "LuckyMoneySendUI", "LuckyMoneyExclusiveSendUI")) {
            return true
        }
        val lower = leaf.lowercase()
        if (!lower.contains("luckymoney")) return false
        if (listOf("detail", "receive", "history", "record", "nothook", "pick", "open").any { it in lower }) return false
        return "prepare" in lower || "send" in lower
    }

    fun routeForDiagnostics(source: PaymentSource, windowState: Boolean, className: String): String {
        if (!windowState) return "内容变更"
        val family = when {
            className.startsWith("com.tencent.mm.plugin.wallet") -> "wallet"
            className.startsWith("com.tencent.mm.plugin.wxpay") -> "wxpay"
            className.startsWith("com.tencent.mm.plugin.appbrand") -> "appbrand"
            className.startsWith("com.tencent.mm.plugin.webview") -> "webview"
            className.startsWith("com.tencent.mm.plugin.lite.") -> "lite"
            className.startsWith(source.packageName + ".") -> "应用自有页面"
            className.startsWith("com.alipay.android.msp.") -> "alipay.msp"
            className.startsWith("com.alipay.mobile.") -> "alipay.mobile"
            className.startsWith("com.alipay.android.app.") -> "alipay.android.app"
            className.startsWith("android.") || className.startsWith("androidx.") -> "系统视图"
            else -> return "其他命名空间"
        }
        val leaf = className.substringAfterLast('.').substringAfterLast('$')
        return if (leaf.matches(Regex("[A-Za-z]{2,64}(?:[0-9]{1,2})?"))) "$family/$leaf" else family
    }

    fun hasSuccessAnchor(root: AccessibilityNodeInfo, source: PaymentSource): Boolean =
        hasAnchor(root, source.success)

    /** 购物/生活服务 App 的已支付订单页锚点（已支付、商家已接单、待取货等）。是否采纳还须 MerchantReceipts 的强字段校验。 */
    fun hasMerchantPaidAnchor(root: AccessibilityNodeInfo): Boolean =
        hasAnchor(root, MerchantReceipts.paidStates)

    /** 合并购物/支付成功/已支付订单三组锚点，单次有界遍历替代数十次跨进程 IPC。 */
    fun hasMerchantPageAnchor(root: AccessibilityNodeInfo, isShopping: Boolean, source: PaymentSource): Boolean {
        val labels = if (isShopping) ShoppingReceipt.states + source.success + MerchantReceipts.paidStates
        else source.success + MerchantReceipts.paidStates
        return hasAnchor(root, labels, shopping = isShopping)
    }

    fun hasDiagnosticOutcome(root: AccessibilityNodeInfo, pkg: String): Boolean {
        var found = false
        walkBounded(root, maxVisited = 140) { node ->
            if (node.packageName?.toString() != pkg || !node.isVisibleToUser ||
                node.isPassword || node.isEditable ||
                (Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive)
            ) return@walkBounded false
            val hit = listOf(node.text, node.contentDescription).any { text ->
                text != null && text.length <= 48 && PaymentSnapshot.result.matches(text.toString().trim())
            }
            if (hit) found = true
            hit
        }
        return found
    }

    fun hasDirectSuccessAnchor(root: AccessibilityNodeInfo): Boolean =
        hasAnchor(root, directSuccessLabels, allowLabelledState = true)

    /** 微信小程序支付结果页可没有“支付成功”，但会有“返回商家”完成入口。 */
    fun hasReturnToMerchantAnchor(root: AccessibilityNodeInfo): Boolean = hasAnchor(root, setOf("返回商家"))

    /** 单次有界遍历同时检查成功状态与“返回商家”，将 23 次跨进程 IPC 降为 1 次有界扫描。 */
    fun hasDirectOrReturnAnchor(root: AccessibilityNodeInfo): Boolean =
        hasAnchor(root, directOrReturnLabels, allowLabelledState = true)

    fun hasShoppingAnchor(root: AccessibilityNodeInfo): Boolean =
        hasAnchor(root, ShoppingReceipt.states + PaymentSource.MERCHANT_APP.success, shopping = true)

    /**
     * 微信收银台轻量化商户名预提取（仅内存暂存给同一次支付结果页兜底，不落盘、不读密码/敏感节点）。
     */
    fun readCheckoutMerchant(root: AccessibilityNodeInfo, expectedPackage: String): String? {
        val lines = mutableListOf<String>()
        var aborted = false
        walkBounded(root, maxVisited = 90) { node ->
            if (node.packageName?.toString() != expectedPackage) return@walkBounded false
            if (node.isPassword || (Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive)) {
                aborted = true
                return@walkBounded true
            }
            if (!node.isVisibleToUser || node.isEditable) return@walkBounded false
            val primary = node.text?.takeIf { it.length in 1..48 }?.toString()?.trim()?.takeIf(String::isNotEmpty)
            val desc = node.contentDescription?.takeIf { it.length in 1..48 }?.toString()?.trim()?.takeIf(String::isNotEmpty)
            if (primary != null) lines += primary
            else if (desc != null && desc !in ignoredDescriptions && !sensitiveDescription.containsMatchIn(desc)) lines += desc
            false
        }
        if (aborted || lines.isEmpty()) return null
        return extractCheckoutMerchantFromLines(lines)
    }

    internal fun extractCheckoutMerchantFromLines(lines: List<String>): String? {
        val blocked = setOf(
            "微信支付", "付款", "支付", "立即支付", "确认支付", "确认付款", "付款给", "收款方", "收款人",
            "商户", "商户名称", "商户全称", "零钱", "零钱通", "微信零钱", "银行卡", "支付方式", "付款方式",
            "更换", "添加备注", "备注", "请核实收款方信息", "请输入支付密码", "使用指纹", "刷脸支付", "取消", "完成"
        )
        fun clean(raw: String?): String? {
            val v = raw?.trim()?.trimStart('：', ':')?.trim() ?: return null
            if (v.length !in 2..36) return null
            if (v in blocked || v in successLabels || v in excludedLabels) return null
            if (!v.any(Char::isLetter)) return null
            if (v.any { it in "¥￥" } || v.matches(Regex("""[0-9.,%-]+"""))) return null
            if (sensitiveDescription.containsMatchIn(v)) return null
            if (listOf("支付方式", "付款方式", "余额", "密码", "指纹", "确认支付", "立即支付", "零钱", "银行卡", "尾号", "备注").any { it in v }) return null
            return v
        }
        for (i in lines.indices) {
            val line = lines[i].trim()
            if (line in setOf("付款给", "收款方", "收款人", "商户名称", "商户全称", "商户", "商家")) {
                clean(lines.getOrNull(i + 1))?.let { return it }
            }
            for (pattern in checkoutMerchantPatterns) {
                val matched = pattern.matchEntire(line)?.groupValues?.getOrNull(1)
                clean(matched)?.let { return it }
            }
        }
        // 微信扫码收银台常见布局：顶部直接展示商户名称，紧跟金额输入框或金额文本
        for (i in lines.indices) {
            val line = lines[i].trim()
            if (line == "付款金额" || line == "金额" || currencyText.matches(line) || line == "¥" || line == "￥") {
                for (back in 1..2) {
                    clean(lines.getOrNull(i - back))?.let { return it }
                }
            }
        }
        return null
    }

    private fun walkBounded(
        root: AccessibilityNodeInfo,
        maxVisited: Int,
        onNode: (AccessibilityNodeInfo) -> Boolean
    ) {
        class Frame(val node: AccessibilityNodeInfo, var next: Int = 0, var count: Int = -1)
        val stack = ArrayDeque<Frame>()
        var visited = 0
        try {
            stack.addLast(Frame(root))
            while (stack.isNotEmpty() && visited < maxVisited) {
                val frame = stack.last()
                if (frame.count < 0) {
                    visited++
                    val node = frame.node
                    val shown = try { node.isVisibleToUser } catch (_: RuntimeException) { false }
                    val childCount = try { node.childCount } catch (_: RuntimeException) { 0 }
                    if (!shown && childCount == 0) {
                        stack.removeLast()
                        if (stack.isNotEmpty()) node.releaseNode()
                        continue
                    }
                    if (onNode(node)) return
                    frame.count = childCount
                }
                if (frame.next >= frame.count) {
                    stack.removeLast()
                    if (stack.isNotEmpty()) frame.node.releaseNode()
                    continue
                }
                val child = try { frame.node.getChild(frame.next++) } catch (_: RuntimeException) { null }
                if (child != null) stack.addLast(Frame(child))
            }
        } finally {
            while (stack.size > 1) stack.removeLast().node.releaseNode()
        }
    }

    private fun hasAnchor(
        root: AccessibilityNodeInfo,
        labels: Set<String>,
        shopping: Boolean = false,
        allowLabelledState: Boolean = false
    ): Boolean {
        fun matchesValue(value: CharSequence?): Boolean {
            val raw = value?.toString()?.trim()?.takeIf { it.length in 1..64 } ?: return false
            val normalized = raw.trimEnd('！', '!', '。', '.')
            if (raw in labels || normalized in labels) return true
            if (shopping && ShoppingReceipt.splitResult(raw) != null) return true
            if (allowLabelledState) {
                val colon = raw.indexOfAny(charArrayOf('：', ':'))
                if (colon > 0) {
                    val key = raw.substring(0, colon).trim()
                    val tail = raw.substring(colon + 1).trim().trimEnd('！', '!', '。', '.')
                    if (key in labelledStateKeys && tail in labels) return true
                }
            }
            return false
        }
        var found = false
        walkBounded(root, maxVisited = 140) { node ->
            val ok = try {
                node.isVisibleToUser && !node.isPassword && !node.isEditable &&
                    (Build.VERSION.SDK_INT < 34 || !node.isAccessibilityDataSensitive) &&
                    (matchesValue(node.text) || matchesValue(node.contentDescription))
            } catch (_: RuntimeException) {
                false
            }
            if (ok) found = true
            ok
        }
        return found
    }

    data class ReadResult(
        val fields: ReceiptFields?, val visited: Int, val reason: String,
        val refreshNeeded: Boolean = false
    )

    fun read(root: AccessibilityNodeInfo, source: PaymentSource, outgoing: WechatOutgoing? = null,
        transferBill: Boolean = false, inspectOnly: Boolean = false, confirm: ((String?) -> Boolean)? = null,
        allowWebView: Boolean = false, expectedPackage: String = source.packageName): ReadResult {
        // Detail inspection can only return field presence, never amounts or payment signals.
        if (inspectOnly && !transferBill) return ReadResult(null, 0, "非转账详情，停止检查")
        if (transferBill && (source != PaymentSource.WECHAT || outgoing != WechatOutgoing.TRANSFER)) {
            return ReadResult(null, 0, "详情来源不匹配")
        }
        val indicators = if (inspectOnly) TransferBill.Indicators() else null
        val text = mutableListOf<String>()
        val groups = mutableListOf<Int>()
        var visited = 0
        var descriptions = 0
        var visible = 0
        var missing = 0
        val rootState = "根可见=${root.isVisibleToUser}，根子项=${root.childCount}"
        var blocked = ""
        var nativeCompletion = false
        // Layout wrappers can be much deeper than the payment fields. Keep the
        // total work bounded without using the call stack or cutting off at depth 12.
        class Frame(val node: AccessibilityNodeInfo, val parent: Int, val clickableAncestor: Boolean) {
            var next = 0
            var count = 0
            var group = 0
            var clickable = false
        }
        var deepest = 0
        val stack = ArrayDeque<Frame>()
        fun enter(frame: Frame): Boolean {
            val node = frame.node
            visited++
            deepest = maxOf(deepest, stack.size - 1)
            // Some window wrappers have no visible bounds even when their children do.
            // Never consume an invisible node's own text, description or clickability.
            val shown = node.isVisibleToUser
            if (!shown && node.childCount == 0) return true
            if (node.packageName?.toString() != expectedPackage ||
                (!transferBill && !allowWebView && node.className?.contains("WebView", ignoreCase = true) == true)
            ) {
                blocked = "含网页或其他来源节点，停止读取"
                return false
            }
            if (node.isPassword ||
                (Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive)
            ) {
                blocked = "发现密码、可编辑或系统标记敏感节点，停止读取"
                return false
            }
            if (node.isEditable) {
                // 电商/生活服务订单成功页顶部常带搜索框：跳过该输入框自身及子树，不整树作废；
                // 支付平台页面及根节点可编辑仍严格停止读取，避免接触支付输入态。
                if (source == PaymentSource.MERCHANT_APP && stack.size > 1) {
                    frame.group = visited
                    frame.clickable = false
                    frame.count = 0
                    return true
                }
                blocked = "发现密码、可编辑或系统标记敏感节点，停止读取"
                return false
            }
            if (shown) {
                visible++
                val description = node.contentDescription?.takeIf { it.length in 1..48 }?.toString()?.trim()
                if (!node.contentDescription.isNullOrEmpty()) descriptions++
                val clickable = frame.clickableAncestor || node.isClickable
                val primary = node.text?.takeIf { it.length in 1..120 }?.toString()?.trim()?.takeIf(String::isNotEmpty)
                val tokens = if (transferBill) listOfNotNull(primary, description).distinct()
                    .flatMap { it.lines() }.map { it.trim() }.filter { it.isNotBlank() }
                    .map(TransferBill::structuredToken)
                    else if (source == PaymentSource.MERCHANT_APP && description != null &&
                        (description in ShoppingReceipt.states || ShoppingReceipt.splitResult(description) != null ||
                            description in setOf("查看订单", "查看订单详情", "查看拼单详情", "返回拼多多", "返回京东") ||
                            description.startsWith("订单号：") || description.startsWith("订单编号：")))
                        listOfNotNull(primary, description).distinct()
                    else nodeLines(primary, description, outgoing, text.lastOrNull())
                for (line in tokens) {
                    if (indicators != null) {
                        indicators.observe(line)
                        continue
                    }
                    text += line
                    groups += frame.parent
                    nativeCompletion = nativeCompletion || (node.isEnabled && clickable && line == "完成")
                }
            }
            frame.group = visited
            frame.clickable = shown && node.isClickable
            frame.count = node.childCount
            return true
        }
        val maxNodes = if (outgoing != null) 160 else 240
        fun walk(): Boolean {
            stack.addLast(Frame(root, 0, false))
            if (!enter(stack.last())) return false
            while (stack.isNotEmpty()) {
                val frame = stack.last()
                if (frame.next >= frame.count) {
                    stack.removeLast()
                    if (stack.isNotEmpty()) frame.node.releaseNode()
                    continue
                }
                if (visited >= maxNodes) {
                    blocked = "节点数达到 $maxNodes，仍有未读子项"
                    return false
                }
                val child = frame.node.getChild(frame.next++)
                if (child == null) {
                    if (++missing > 16) {
                        blocked = "子节点缺失过多，停止读取"
                        return false
                    }
                    continue
                }
                stack.addLast(Frame(child, frame.group, frame.clickable))
                if (!enter(stack.last())) return false
            }
            return true
        }
        val complete = try {
            walk()
        } finally {
            // The service owns the root even on an exception or early rejection.
            while (stack.size > 1) stack.removeLast().node.releaseNode()
        }
        val summary = "$rootState，最深层级=$deepest，可见节点=$visible，缺失=$missing，文本=${indicators?.count ?: text.size}，描述=$descriptions"
        if (!complete) return ReadResult(null, visited, "$summary · $blocked", missing > 16)
        if (indicators != null) return ReadResult(null, visited, "$summary · ${indicators.summary()}")
        if (text.isEmpty() || missing > 3) {
            val reason = if (missing > 3) "窗口节点不完整" else "无可用的可见字段"
            return ReadResult(null, visited, "$summary · $reason", true)
        }
        val stable = !transferBill && outgoing == WechatOutgoing.TRANSFER &&
            confirm?.invoke(WechatOutgoing.candidate(text, nativeCompletion)) == true
        val fields = if (transferBill) {
            TransferBill.fields(text) ?: return ReadResult(null, visited, "$summary · " + TransferBill.shape(text))
        } else outgoing?.fields(text, nativeCompletion, groups, stable) ?: fromText(text, nativeCompletion, groups)
        if (missing > 0) {
            val highConfidencePartial = !fields.excluded && (fields.amounts.isNotEmpty() || (outgoing != null && fields.nativeCompletion))
            if (!highConfidencePartial) {
                return ReadResult(null, visited, "$summary · 窗口节点不完整", true)
            }
        }
        val shape = if (!transferBill && outgoing == WechatOutgoing.TRANSFER) {
            " · 成功标题=${fields.statuses.any { it in source.success }}，待收款提示=${text.any { WechatOutgoing.waitingForRecipient(it) }}" +
                "，复核=$stable，结构=" + WechatOutgoing.shape(text) + "，币符独立=${text.any { it == "￥" || it == "¥" }}，金额冲突=${fields.multipleCurrencyNodes}"
        } else ""
        return ReadResult(fields, visited, summary + shape, refreshNeeded = missing > 0)
    }

    // Only allow structured receipt tokens from descriptions, never free-form alternatives.
    internal fun nodeLines(primary: String?, description: String?, outgoing: WechatOutgoing? = null, previous: String? = null): List<String> {
        val lines = mutableListOf<String>()
        if (!primary.isNullOrBlank()) lines += primary
        if (description.isNullOrBlank() || description == primary) return lines
        if (outgoing == WechatOutgoing.TRANSFER) {
            val compact = description.filterNot { it.isWhitespace() || it == '\u200B' || it == '\u00A0' }
            if (compact in PaymentSource.WECHAT.success && compact != primary) return lines + compact
            if (WechatOutgoing.waitingForRecipient(description) && primary?.let { WechatOutgoing.waitingForRecipient(it) } != true)
                return lines + description
            if (WechatOutgoing.currencyValue(description) != null) {
                if (primary != null && WechatOutgoing.currencyValue(primary) == WechatOutgoing.currencyValue(description))
                    return lines
                return lines + description
            }
            if (primary == null && (description in setOf("¥", "￥") ||
                    (previous in setOf("¥", "￥") && splitAmount.matches(description)))) return lines + description
        }
        val key = description.substringBefore('：').substringBefore(':').trim()
        val merchantValue = primary == null && outgoing == null &&
            description.length in 2..36 && description !in ignoredDescriptions &&
            description !in successLabels && description !in excludedLabels &&
            description.any(Char::isLetter) && !description.any(Char::isDigit) && !description.any(Char::isWhitespace) &&
            !sensitiveDescription.containsMatchIn(description) &&
            listOf("聊天", "金额", "余额", "消息", "通知", "点击", "按钮", "普通", "客服", "开票", "首页", "操作", "设置", "详情", "疑惑", "服务", "更多", "返回", "关闭").none { it in description }
        if ((primary == null && (description in setOf("¥", "￥", "收款方", "收款人", "商户名称", "商户全称") ||
                (previous in setOf("¥", "￥") && splitAmount.matches(description)) ||
                (previous in merchantLabels && description.length <= 40) ||
                merchantValue)) ||
            key in setOf("收款方", "收款人", "转账给") || description in directSuccessLabels ||
            (outgoing != null && WechatOutgoing.structured(key)) || description in successLabels || description == "完成" || currencyText.matches(description) ||
            key in excludedLabels || MerchantReceipts.product(listOf(description)) != null || (key != description && (key in amountLabels || key in merchantLabels || key in timeLabels || key in idLabels))
        ) lines += description
        return lines
    }

    internal fun fromText(
        text: List<String>, nativeCompletion: Boolean = false, groups: List<Int> = List(text.size) { 0 }
    ): ReceiptFields {
        val labels = amountLabels + merchantLabels + idLabels + timeLabels
        fun values(keys: Set<String>): List<String> = text.mapIndexedNotNull { index, line ->
            val key = line.substringBefore('：').substringBefore(':').trim()
            if (key !in keys) null
            else if (line == key) text.getOrNull(index + 1)?.takeUnless {
                val token = it.substringBefore('：').substringBefore(':').trim()
                token in labels || token in excludedLabels || it in successLabels || it == "完成" ||
                    (key in merchantLabels && currencyText.matches(it))
            }
            else line.drop(key.length).trimStart(' ', '：', ':').takeIf(String::isNotEmpty)
        }
        val exclusion = excluded.entries.firstOrNull { (_, terms) ->
            text.any { line -> line.substringBefore('：').substringBefore(':').trim() in terms }
        }?.key
        val currencyNodes = text.withIndex().filter { currencyText.matches(it.value) }
        val groupedAmount = currencyNodes.singleOrNull()?.takeIf { amount ->
            val status = text.indices.singleOrNull { text[it] in successLabels } ?: return@takeIf false
            amount.index - status in 1..2 && (status..amount.index).all { groups[it] == groups[status] } &&
                text.subList(status + 1, amount.index).none { line ->
                    listOf("优惠", "立减", "红包", "返现", "原价", "余额", "积分", "奖励", "节省", "折扣").any { it in line }
                }
        }?.value
        val adjacentAmount = currencyNodes.singleOrNull()?.takeIf {
            text.getOrNull(it.index - 1) in successLabels || text.getOrNull(it.index + 1) in successLabels
        }?.value
        return ReceiptFields(
            statuses = text, amounts = values(amountLabels), merchants = values(merchantLabels),
            paymentIds = values(idLabels), paymentTimes = values(timeLabels),
            excluded = exclusion != null, exclusion = exclusion,
            multipleCurrencyNodes = currencyNodes.size > 1, singleCurrency = groupedAmount,
            nativeCompletion = nativeCompletion, adjacentCurrencyAmount = adjacentAmount,
            completionLabel = "完成" in text,
            visibleTokens = text
        )
    }
}
