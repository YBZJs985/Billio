package com.foldledger.app.core.data.autoaccounting

import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 六个真实支付页面专项适配与 Billio 原有严格边界的回归样本（全部合成）。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PaymentPageAdaptationTest {
    private val wx = PaymentSource.WECHAT
    private val alipay = PaymentSource.ALIPAY
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = LocalDateTime.of(2026, 12, 27, 10, 0, 30).atZone(zone).toInstant().toEpochMilli()
    private val timeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val moneyTime = DateTimeFormatter.ofPattern("yyyy年MM月dd日 HH:mm:ss")

    private fun ago(seconds: Long) = Instant.ofEpochMilli(now - seconds * 1000)
    private fun paid(seconds: Long) = timeFormat.format(ago(seconds).atZone(zone))

    private fun visit(route: PaymentRoute, source: PaymentSource = wx, windowId: Int = 12, attempt: Long = 100L) =
        ReceiptVisit(PaymentWindow(source, windowId), attempt, native = true, checkout = true, standalone = route)

    private fun standalone(route: PaymentRoute, lines: List<String>, source: PaymentSource = wx, secondsAgo: Long = 20) =
        PaymentStandaloneRules.match(
            source, PaymentNodeAdapter.fromText(lines), now, zone, "standalone-session",
            visit(route, source, attempt = now - secondsAgo * 1000), null
        )

    private fun walletLines(state: String = "支付成功", time: String = paid(25), amount: String = "¥56.00") = listOf(
        "当前状态", state, "交易单号", "WX42000000000000000001", "商户名称", "合成超市",
        "交易时间", time, "商品", "日用品", amount, "订单详情"
    )

    // --- 页面路由：六个页面成为一等候选/收银台，不靠泛化的类名包含关系 ---

    @Test fun sixPagesFromOneMuAreClassifiedFirstClass() {
        val containers = listOf(
            "com.tencent.mm.plugin.appbrand.ui.AppBrandUI00",
            "com.tencent.mm.plugin.lite.ui.WxaLiteAppTransparentLiteUI",
            "com.tencent.mm.plugin.lite.ui.WxaLiteAppLiteUI"
        )
        for (page in containers) {
            assertEquals(page, PaymentRoute.WECHAT_CONTAINER, PaymentNodeAdapter.classify(wx, true, page))
            assertEquals(page, PaymentRoute.VIEW, PaymentNodeAdapter.classify(wx, false, page))
        }
        val wallets = listOf(
            "com.tencent.mm.plugin.wallet_index.ui.WalletBrandUI",
            "com.tencent.mm.plugin.wallet_core.ui.WalletOrderInfoNewUI",
            "com.tencent.mm.plugin.wallet_index.ui.OrderHandlerUI"
        )
        for (page in wallets) assertEquals(page, PaymentRoute.WECHAT_WALLET, PaymentNodeAdapter.classify(wx, true, page))
        val msp = listOf(
            "com.alipay.android.msp.ui.views.MspContainerActivity",
            "com.alipay.android.msp.ui.views.MspUniRenderActivity"
        )
        for (page in msp) {
            assertEquals(page, PaymentRoute.ALIPAY_MSP, PaymentNodeAdapter.classify(alipay, true, page))
            assertEquals(page, PaymentRoute.VIEW, PaymentNodeAdapter.classify(alipay, false, page))
        }
        // 不扩大到普通聊天/启动器/其他 MSP 容器，也不把支付宝 MSP 页面误认成微信候选。
        assertEquals(PaymentRoute.OTHER, PaymentNodeAdapter.classify(wx, true, "com.tencent.mm.ui.LauncherUI"))
        assertEquals(PaymentRoute.OTHER, PaymentNodeAdapter.classify(wx, true, "com.tencent.mm.plugin.appbrand.ui.AppBrandUI01"))
        assertEquals(PaymentRoute.OTHER, PaymentNodeAdapter.classify(alipay, true, "com.alipay.android.msp.ui.views.MspOtherActivity"))
        assertEquals(PaymentRoute.VIEW, PaymentNodeAdapter.classify(wx, true, "com.alipay.android.msp.ui.views.MspContainerActivity"))
        // 原有入口路由保持。
        assertEquals(PaymentRoute.TRANSFER, PaymentNodeAdapter.classify(wx, true, "com.tencent.mm.plugin.remittance.ui.RemittanceUI"))
        assertEquals(PaymentRoute.CHECKOUT, PaymentNodeAdapter.classify(wx, true, "com.tencent.mm.plugin.wallet.pay.ui.WalletPayUI"))
        assertEquals(PaymentRoute.RESULT, PaymentNodeAdapter.classify(alipay, true, "com.alipay.mobile.cashier.PayResultActivity"))
        assertTrue(PaymentNodeAdapter.routeForDiagnostics(alipay, true, msp[0]).startsWith("alipay.msp/"))
        assertTrue(PaymentNodeAdapter.routeForDiagnostics(wx, true, "com.tencent.mm.plugin.lite.ui.WxaLiteAppLiteUI").startsWith("lite/"))
    }

    // --- 门控：允许无入口的只读候选，但仍按窗口/来源/生命周期隔离 ---

    @Test fun standaloneCandidateNeedsNoEntryButStaysWindowScopedAndExpires() {
        val gate = PaymentEventGate()
        val window = PaymentWindow(wx, 12)
        assertNull(gate.evaluate(window, PaymentRoute.RESULT, 50).visit) // 原严格结果页仍要求入口

        val first = requireNotNull(gate.evaluate(window, PaymentRoute.WECHAT_CONTAINER, 1_000).visit)
        assertEquals(PaymentRoute.WECHAT_CONTAINER, first.standalone)
        assertTrue(first.native && first.checkout)
        assertTrue(gate.isCurrent(first, 1_001))
        assertEquals(first, gate.currentResult(1_001))
        // 内容事件只复用本窗口的独立候选，不能把完全无关的 OTHER 页面升级成回执。
        val update = gate.evaluate(window, PaymentRoute.VIEW, 100_000).visit
        assertEquals(first, update)
        assertTrue(gate.isCurrent(first, 180_000)) // VIEW 刷新候选生命周期
        gate.evaluate(PaymentWindow(wx, 13), PaymentRoute.OTHER, 200_000)
        assertFalse(gate.isCurrent(first, 200_001))
        assertNull(gate.currentResult(200_001))

        val next = requireNotNull(gate.evaluate(PaymentWindow(wx, 13), PaymentRoute.WECHAT_WALLET, 200_100).visit)
        assertEquals(PaymentRoute.WECHAT_WALLET, next.standalone)
        assertTrue(next.attempt != first.attempt)
        // 同源不同页面类型不继承对方的 standalone 标记。
        val another = requireNotNull(gate.evaluate(PaymentWindow(wx, 14), PaymentRoute.WECHAT_CONTAINER, 200_200).visit)
        assertEquals(PaymentRoute.WECHAT_CONTAINER, another.standalone)
    }

    @Test fun candidateGateRejectsWrongSourceAndAlipayMspStillArmsCheckoutFlow() {
        val gate = PaymentEventGate()
        assertNull(gate.evaluate(PaymentWindow(alipay, 21), PaymentRoute.WECHAT_CONTAINER, 10).visit)
        assertNull(gate.evaluate(PaymentWindow(alipay, 21), PaymentRoute.WECHAT_WALLET, 11).visit)
        assertNull(gate.evaluate(PaymentWindow(wx, 22), PaymentRoute.ALIPAY_MSP, 12).visit)
        assertNull(gate.evaluate(PaymentWindow(wx, -1), PaymentRoute.WECHAT_CONTAINER, 13).visit)

        val msp = PaymentWindow(alipay, 23)
        val first = requireNotNull(gate.evaluate(msp, PaymentRoute.ALIPAY_MSP, 100).visit)
        assertEquals(PaymentRoute.ALIPAY_MSP, first.standalone)
        assertTrue(first.native && first.checkout)
        // MSP 收银台页面自身可以只读核对，同时也确实为后续真实结果窗口保留了入口会话。
        val result = requireNotNull(gate.evaluate(PaymentWindow(alipay, 24), PaymentRoute.RESULT, 200).visit)
        assertEquals(first.attempt, result.attempt)
        assertNull(result.standalone)
        assertTrue(result.checkout)
    }

    @Test fun alipayMspPageOnlyAcceptedWithExplicitSuccessReceipt() {
        val route = PaymentRoute.ALIPAY_MSP
        val ok = standalone(route, listOf(
            "付款成功", "实付金额：¥23.40", "商户名称：合成便利店", "付款方式：余额", "交易单号：MSP202612270001"
        ), source = alipay)
        val signal = requireNotNull(ok)
        assertEquals(2340L, signal.amountMinor)
        assertEquals("合成便利店", signal.merchant)
        assertTrue(signal.ruleId.endsWith("-standalone"))
        assertEquals(PaymentKind.MERCHANT, signal.paymentKind())
        assertTrue(signal.ruleId.startsWith("alipay-"))
        assertTrue(signal.reference != null)

        assertNull(standalone(route, listOf("确认付款", "实付金额：¥23.40", "商户名称：合成便利店", "交易单号：MSP202612270001"), alipay))
        assertNull(standalone(route, listOf("支付成功", "实付金额：¥23.40", "¥21.00", "商户名称：合成便利店", "交易单号：MSP202612270001"), alipay))
        assertNull(standalone(route, listOf("支付成功", "实付金额：¥23.40", "商户名称：合成便利店", "交易单号：MSP202612270001"), wx))
    }

    // --- 内容规则：普通成功页 / 返回商家 / 钱包订单强回执，三条路径分明 ---

    @Test fun wechatContainerAcceptsLabeledSuccessAndReturnToMerchant() {
        val labeled = requireNotNull(standalone(PaymentRoute.WECHAT_CONTAINER, listOf(
            "支付成功", "实付金额：¥12.50", "商户名称：合成便利店", "付款方式：零钱", "完成"
        )))
        assertEquals(1250L, labeled.amountMinor)
        assertEquals("合成便利店", labeled.merchant)
        assertEquals(now, labeled.capturedAtEpochMs)
        assertTrue(labeled.ruleId.endsWith("-standalone"))
        assertEquals(PaymentKind.MERCHANT, labeled.paymentKind())
        assertFalse(labeled.manualAmount)

        val returned = requireNotNull(standalone(PaymentRoute.WECHAT_CONTAINER, listOf("合成咖啡", "¥18.80", "返回商家")))
        assertEquals(1880L, returned.amountMinor)
        assertEquals("合成咖啡", returned.merchant)
        assertFalse(returned.manualAmount)
    }

    @Test fun wechatWalletOrderNeedsLabelledStateRecentTimeUniqueAmountAndIdentity() {
        val signal = requireNotNull(standalone(PaymentRoute.WECHAT_WALLET, walletLines()))
        assertEquals(5600L, signal.amountMinor)
        assertEquals("合成超市", signal.merchant)
        assertEquals("wechat-standalone-receipt-v1", signal.ruleId)
        assertEquals(PaymentKind.MERCHANT, signal.paymentKind())
        assertEquals(now - 25_000L, signal.capturedAtEpochMs)
        assertTrue(signal.reference?.length == 64)
        assertFalse(signal.manualAmount)

        // 合并样式“当前状态：支付成功”与中文日期格式也属于真实微信订单页形态。
        val combined = walletLines(time = moneyTime.format(ago(40).atZone(zone))).toMutableList().apply {
            removeAt(0); removeAt(0); add(0, "当前状态：支付成功")
        }
        val readable = requireNotNull(standalone(PaymentRoute.WECHAT_WALLET, combined))
        assertEquals(5600L, readable.amountMinor)
        assertEquals(now - 40_000L, readable.capturedAtEpochMs)
    }

    @Test fun walletHistoryPageIsRejectedWhenStaleUndatedUnlabelledOrAmbiguous() {
        val route = PaymentRoute.WECHAT_WALLET
        assertNull("旧账单重开不能当作本次消费", standalone(route, walletLines(time = paid(31 * 60))))
        assertNull("未来时间超出容差", standalone(route, walletLines(time = paid(-10))))
        assertNull("缺少付款时间无法确认现场", standalone(route, walletLines().filterIndexed { i, _ -> i != 6 && i != 7 }))
        assertNull("多金额冲突", standalone(route, walletLines() + "第二个金额 ¥66.00"))
        // 带“优惠券”上下文的小额是折扣而不是实付，不应被误判为第二笔金额。
        assertEquals(5600L, standalone(route, walletLines() + "优惠券 ¥5.00")?.amountMinor)
        assertNull("已退款/失败", standalone(route, walletLines(state = "已退款")))
        assertNull("处理中", standalone(route, walletLines(state = "处理中")))
        assertNull("仅裸文字支付成功，没有带标签的成功状态", standalone(route, walletLines(state = "已完成") + "支付成功"))
        assertNull("交易详情里普通支付成功文案不足以独立采纳", standalone(route, listOf(
            "交易详情", "支付成功", "¥12.00", "商户名称", "合成小店", "交易时间", paid(20)
        )))
        assertNull("单号无效", standalone(route, walletLines().map { it.replace("WX42000000000000000001", "1") }))
        assertNull("金额缺失", standalone(route, walletLines(amount = "金额待补录")))
        assertNull("会话缺失", PaymentStandaloneRules.match(
            wx, PaymentNodeAdapter.fromText(walletLines()), now, zone, null, visit(route), null
        ))
        // 转账、红包、收款不能被当作普通消费的独立回执。
        assertNull(standalone(PaymentRoute.WECHAT_WALLET, walletLines() + "转账给 张三"))
        assertNull(standalone(PaymentRoute.WECHAT_WALLET, walletLines() + "群收款"))
        assertNull(standalone(PaymentRoute.WECHAT_WALLET, walletLines() + "收款成功"))
    }

    @Test fun ordinaryMiniProgramCopyWithoutReceiptAnchorsNeverBecomesAPayment() {
        assertNull(standalone(PaymentRoute.WECHAT_CONTAINER, listOf("支付成功", "¥12.50", "完成")))
        assertNull(standalone(PaymentRoute.WECHAT_CONTAINER, listOf("支付成功率提升 99%", "¥12.50", "查看详情", "返回商家")))
        assertNull(standalone(PaymentRoute.WECHAT_CONTAINER, listOf("支付成功", "实付金额：¥12.50", "付款方式：零钱", "支付金额：¥10.00")))
        assertNull(standalone(PaymentRoute.WECHAT_CONTAINER, listOf("支付成功", "实付金额：¥12.50", "付款方式：零钱", "已退款")))
        // 独立候选不提供“成功但金额未知”的人工金额模式：该能力只属于真实入口后的页面。
        assertNull(PaymentStandaloneRules.match(
            wx, PaymentNodeAdapter.fromText(listOf("支付成功", "付款方式：零钱", "商户名称：合成商户", "交易时间", paid(10))),
            now, zone, "session", visit(PaymentRoute.WECHAT_CONTAINER), null
        ))
    }

    @Test fun standaloneResultFlowsThroughScreenParserAndKeepsChannelButNeverTransferKind() {
        val fields = PaymentNodeAdapter.fromText(walletLines())
        val parsed = ScreenPaymentParser.parse(wx, fields, null, visit(PaymentRoute.WECHAT_WALLET), "prefix", now, 500)
        val signal = requireNotNull(parsed)
        assertEquals(5600L, signal.amountMinor)
        assertNotEquals("服务入口后的宽松成功页规则不能接管独立候选", "wechat-screen-merchant-out-v1", signal.ruleId)
        assertEquals(PaymentKind.MERCHANT, signal.paymentKind())
    }

    private fun assertNotEquals(message: String, unexpected: Any?, actual: Any?) {
        assertFalse(message, unexpected == actual)
    }

    // --- 根节点补救：只在候选页走“活动根 → 前台窗口根 → 事件来源/同窗口根”，永远不绕过敏感节点 ---

    private fun node(text: String?, pkg: String = wx.packageName, winId: Int = 12): AccessibilityNodeInfo =
        AccessibilityNodeInfo.obtain().apply {
            packageName = pkg
            className = "android.widget.TextView"
            isVisibleToUser = true
            isEnabled = true
            this.text = text
            val host = android.view.accessibility.AccessibilityWindowInfo.obtain()
            shadowOf(host).setId(winId)
            shadowOf(this).setAccessibilityWindowInfo(host)
        }

    @Test fun candidateRootRecoveryUsesEventSourceOnlyAfterActiveAndForegroundFail() {
        val target = PaymentWindow(wx, 12)
        val active = node(null).apply { isVisibleToUser = false }
        val foreground = node(null).apply { isVisibleToUser = false }
        val fallback = node(null).apply { className = "android.widget.FrameLayout" }
        listOf("支付成功", "实付金额：¥12.50", "商户名称：合成便利店", "付款方式：零钱", "返回商家")
            .forEach { shadowOf(fallback).addChild(node(it)) }
        val notes = mutableListOf<String>()
        val selected = ReceiptRoots.select(
            target, active, { notes += it }, { foreground }, { fallback }
        )
        assertSame(fallback, selected)
        assertTrue(notes.any { "备用根" in it })
        // 非候选页不得走补救路径：保持原有拒绝行为。
        val strictNotes = mutableListOf<String>()
        assertNull(ReceiptRoots.select(target, node(null).apply { packageName = "other.app" }, { strictNotes += it }, { fallback }))
        assertTrue(strictNotes.any { "停止" in it })
    }

    @Test fun candidateRootRecoveryRejectsMismatchedOrProtectedRecovery() {
        val target = PaymentWindow(wx, 12)
        val notes = mutableListOf<String>()
        val wrongWindow = node("支付成功", winId = 99)
        assertNull(ReceiptRoots.select(target, null, { notes += it }, { null }, { wrongWindow }))
        val wrongPackage = node("支付成功", pkg = "other.app")
        assertNull(ReceiptRoots.select(target, null, { notes += it }, { null }, { wrongPackage }))

        val sensitive = node(null).apply { isAccessibilityDataSensitive = true }
        val fallback = node("¥12.50")
        assertNull("活动根一旦标记敏感，必须立即停止而不是补救", ReceiptRoots.select(target, sensitive, { notes += it }, { null }, { fallback }))

        val blockedRecovery = node("¥12.50").apply { isPassword = true }
        assertNull(ReceiptRoots.select(target, node(null).apply { isVisibleToUser = false }, { notes += it }, { null }, { blockedRecovery }))

        val editableRecovery = node("¥12.50").apply { isEditable = true }
        assertNull(ReceiptRoots.select(target, null, { notes += it }, { null }, { editableRecovery }))
    }

    @Test fun candidateRootRecoveryPrefersNormalForegroundRootAndOwnsFallback() {
        val target = PaymentWindow(wx, 12)
        val active = node(null).apply { isVisibleToUser = false }
        val foreground = node("支付成功")
        val fallback = node("不应被选中")
        val notes = mutableListOf<String>()
        val selected = ReceiptRoots.select(target, active, { notes += it }, { foreground }, { fallback })
        assertSame(foreground, selected)
        assertTrue(notes.none { "备用根" in it })
        val activeSelected = ReceiptRoots.select(target, active, { notes += it }, { null }, { null })
        assertSame(active, activeSelected)
    }
}
