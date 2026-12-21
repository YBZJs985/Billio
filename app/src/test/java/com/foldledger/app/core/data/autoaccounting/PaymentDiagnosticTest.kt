package com.foldledger.app.core.data.autoaccounting

import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import org.robolectric.Shadows.shadowOf
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PaymentDiagnosticTest {
    @Suppress("DEPRECATION")
    private fun receiptNode(value: String?, visible: Boolean = true) = AccessibilityNodeInfo.obtain().apply {
        packageName = PaymentSource.WECHAT.packageName
        className = "android.view.View"
        isVisibleToUser = visible
        isEnabled = true
        text = value
    }

    @Test fun nestedTransferResultBeyondTwelveLevelsStillChecksEverySibling() {
        val root = receiptNode(null)
        shadowOf(root).addChild(receiptNode(null, false))
        var parent = root
        repeat(24) {
            val child = receiptNode(null)
            shadowOf(parent).addChild(child)
            parent = child
        }
        for (line in listOf("转账成功", "￥10.00", "完成")) shadowOf(parent).addChild(receiptNode(line))
        val result = PaymentNodeAdapter.read(root, wechat, WechatOutgoing.TRANSFER)
        assertEquals(29, result.visited)
        assertTrue(result.reason.contains("最深层级=25"))
        val signal = PaymentReceiptRules.match(wechat, requireNotNull(result.fields), now, zone,
            nativeSession = "test", requireNative = true, outgoing = WechatOutgoing.TRANSFER)
        assertEquals(1000L, signal?.amountMinor)
        shadowOf(root).addChild(receiptNode(null).apply { isPassword = true })
        assertNull(PaymentNodeAdapter.read(root, wechat, WechatOutgoing.TRANSFER).fields)
    }

    @Test fun oversizedTreeNeverYieldsPartialPayment() {
        val root = receiptNode(null)
        for (line in listOf("转账成功", "￥10.00", "完成")) shadowOf(root).addChild(receiptNode(line))
        repeat(156) { shadowOf(root).addChild(receiptNode(null)) }
        assertNotNull(PaymentNodeAdapter.read(root, wechat, WechatOutgoing.TRANSFER).fields)
        shadowOf(root).addChild(receiptNode("转账失败"))
        val rejected = PaymentNodeAdapter.read(root, wechat, WechatOutgoing.TRANSFER)
        assertNull(rejected.fields)
        assertEquals(160, rejected.visited)
        assertTrue(rejected.reason.contains("仍有未读子项"))
    }

    @Test fun invisibleWrapperStillExposesVisibleReceiptButNeverItsOwnText() {
        val root = receiptNode("￥999.00", false)
        for (value in listOf("转账成功", "￥10.00", "完成")) shadowOf(root).addChild(receiptNode(value))
        val result = PaymentNodeAdapter.read(root, wechat, WechatOutgoing.TRANSFER)
        val fields = requireNotNull(result.fields)
        assertEquals(4, result.visited)
        assertEquals(1000L, PaymentReceiptRules.match(wechat, fields, now, zone,
            nativeSession = "local", requireNative = true, outgoing = WechatOutgoing.TRANSFER)?.amountMinor)
        assertFalse(result.reason.contains("999") || result.reason.contains("10.00"))
    }

    @Test fun emptyWindowRetriesAndSensitiveWrapperIsNeverRead() {
        val empty = PaymentNodeAdapter.read(receiptNode(null), wechat)
        assertTrue(empty.refreshNeeded)
        assertNull(empty.fields)
        for (kind in listOf("password", "sensitive", "web", "foreign", "editable")) {
            val root = receiptNode(null, false)
            when (kind) {
                "password" -> root.isPassword = true
                "sensitive" -> root.isAccessibilityDataSensitive = true
                "web" -> root.className = "android.webkit.WebView"
                "foreign" -> root.packageName = "other.app"
                "editable" -> root.isEditable = true
            }
            shadowOf(root).addChild(receiptNode("支付成功"))
            val result = PaymentNodeAdapter.read(root, wechat)
            assertNull(kind, result.fields)
            assertFalse(kind, result.refreshNeeded)
            assertEquals(kind, 1, result.visited)
        }
    }

    @Test fun alipayVerificationReturnWithoutCashierHasOneShortLivedIdentity() {
        val source = PaymentSource.ALIPAY
        val gate = PaymentEventGate()
        fun event(id: Int, route: PaymentRoute, ms: Long) = gate.evaluate(PaymentWindow(source, id), route, ms).visit
        assertNull(event(4878, PaymentRoute.VIEW, 0))
        assertNull(event(4879, PaymentRoute.VERIFY, 100))
        assertNull(event(4879, PaymentRoute.VIEW, 101))
        val dialog = requireNotNull(event(4881, PaymentRoute.NATIVE_RESULT, 400))
        val returned = requireNotNull(event(4878, PaymentRoute.VIEW, 3000))
        val key = requireNotNull(returned.nativeKey("test"))
        assertEquals(dialog.nativeKey("test"), key)
        val fields = PaymentNodeAdapter.fromText(listOf("交易成功", "￥10.00", "商家：测试店", "完成"), true)
        assertEquals(1000L, PaymentReceiptRules.match(source, fields, now, zone,
            nativeSession = key, requireNative = true)?.amountMinor)
        gate.claim(returned)
        assertTrue(gate.isClaimed(dialog))
        event(4879, PaymentRoute.VERIFY, 4000)
        val repeat = requireNotNull(event(4878, PaymentRoute.VIEW, 4001))
        assertTrue(gate.isClaimed(repeat))
        assertFalse(gate.isCurrent(repeat, 20101))
        event(4873, PaymentRoute.OTHER, 20102)
        assertNull(event(4878, PaymentRoute.VIEW, 20103))
    }

    @Test fun labelledDescriptionsCanCorroborateButNeverOverrideFailureOrConflictingAmounts() {
        val lines = PaymentNodeAdapter.nodeLines("图标", "支付成功") +
            PaymentNodeAdapter.nodeLines("金额", "实付金额：￥109.00") +
            PaymentNodeAdapter.nodeLines(null, "商家：测试店") + "完成"
        for (source in PaymentSource.entries) {
            fun parse(tokens: List<String>) = PaymentReceiptRules.match(source,
                PaymentNodeAdapter.fromText(tokens), now, zone, nativeSession = "sample", requireNative = true)
            assertEquals(10900L, parse(lines)?.amountMinor)
            assertNull(parse(lines.dropLast(1)))
            assertNull(parse(lines + PaymentNodeAdapter.nodeLines(null, "支付时间：2020-01-01 10:00:00")))
            assertNull(parse(listOf("支付成功", "商家", "实付金额：￥10", "完成")))
            assertNull(parse(lines + "实付金额：10.00"))
            for (term in listOf("支付失败", "已取消", "转账", "账单详情", "支付密码", "红包")) {
                assertNull(parse(lines + PaymentNodeAdapter.nodeLines("图标", term)))
            }
        }
        assertEquals(listOf("支付成功"), PaymentNodeAdapter.nodeLines("支付成功", "支付成功"))
        assertTrue(PaymentNodeAdapter.nodeLines(null, "普通聊天金额 100").isEmpty())
    }

    @Test fun xiaomiMerchantFlowSurvivesVerificationAndCannotReplayAfterMiniProgram() {
        val gate = PaymentEventGate()
        fun event(id: Int, leaf: String, time: Long) = gate.evaluate(PaymentWindow(wechat, id),
            PaymentNodeAdapter.classify(wechat, true, "com.tencent.mm.fixture.$leaf"), time)
        assertNull(event(5350, "UIPageFragmentActivity", 0).visit)
        event(5346, "RemittanceAdapterUI", 1)
        event(5045, "LauncherUI", 2)
        val entry = event(5347, "WalletMerchantPayUI", 3)
        assertNull(entry.visit)
        event(5348, "Unknown", 4)
        event(5347, "WalletMerchantPayUI", 5)
        val visit = requireNotNull(event(5350, "UIPageFragmentActivity", 6).visit)
        assertTrue(visit.merchantFlow)
        assertTrue(gate.isCurrent(visit, 7))
        gate.claim(visit)
        event(5347, "WalletMerchantPayUI", 8)
        assertTrue(gate.isClaimed(requireNotNull(event(5350, "UIPageFragmentActivity", 9).visit)))
        event(5351, "AppBrandLaunchProxyUI", 10)
        assertNull(event(5350, "UIPageFragmentActivity", 11).visit)
        assertNull(event(5347, "WalletMerchantPayUI", 12).attempt)
        event(5400, "WalletMerchantPayUI", 13)
        assertNull(event(5401, "UIPageFragmentActivity", 20_014).visit)
        event(5402, "WalletMerchantPayUI", 21_000)
        event(5402, "WalletMerchantPayUI", 40_000)
        assertNotNull(event(5403, "UIPageFragmentActivity", 42_000).visit)
        assertNull(event(5347, "WalletMerchantPayUI", 42_001).attempt)
    }

    @Test fun compactMerchantReceiptRequiresLiveContextAndUnambiguousSuccess() {
        fun match(lines: List<String>, done: Boolean = true, live: Boolean = true) =
            PaymentReceiptRules.match(wechat, PaymentNodeAdapter.fromText(lines, done), now, zone,
                nativeSession = if (live) "sample" else null, requireNative = true, merchantFlow = true)
        val payment = listOf("支付成功", "合成商户", "￥12.34", "完成")
        assertEquals(1234L, match(payment)?.amountMinor)
        assertNull(match(payment, done = false))
        assertNull(match(payment, live = false))
        assertNull(match(listOf("支付成功", "本次优惠", "￥12.34", "完成")))
        assertNull(PaymentNodeAdapter.fromText(payment, true, listOf(1, 1, 2, 2)).singleCurrency)
        for (extra in listOf("账单详情", "付款失败", "转账", "已取消", "¥20", "实付：¥16")) {
            assertNull(match(payment + extra))
        }
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val wechat = PaymentSource.WECHAT
    private val window = PaymentWindow(wechat, 8)
    private val now = Instant.parse("2026-12-09T12:00:00Z").toEpochMilli()
    private val zone = ZoneId.of("Asia/Shanghai")

    @Test fun checkoutThenResultRequiredAndGenericViewsDoNotClearTheVisit() {
        val gate = PaymentEventGate()
        assertNull(gate.evaluate(window, PaymentRoute.RESULT, 100).visit)
        gate.evaluate(PaymentWindow(wechat, 7), PaymentRoute.CHECKOUT, 110)
        assertEquals(PaymentRoute.VIEW, PaymentNodeAdapter.classify(wechat, true, "android.widget.FrameLayout"))
        gate.evaluate(window, PaymentRoute.VIEW, 120)
        val visit = requireNotNull(gate.evaluate(window, PaymentRoute.RESULT, 125).visit)
        assertEquals(110L, visit.attempt)
        assertEquals(visit, gate.evaluate(window, PaymentRoute.VIEW, 126).visit)
        assertNull(gate.evaluate(PaymentWindow(wechat, 10), PaymentRoute.VIEW, 127).visit)
        assertTrue(gate.isCurrent(visit, 128))
        val chat = PaymentNodeAdapter.classify(wechat, true, "com.tencent.mm.ui.LauncherUI")
        assertEquals(PaymentRoute.OTHER, chat)
        gate.evaluate(window, chat, 130)
        assertFalse(gate.isCurrent(visit, 131))
        assertNull(gate.evaluate(window, PaymentRoute.RESULT, 135).visit)
    }

    @Test fun serviceResetExpiredCheckoutAndOtherSourcesCannotReactivateOldResult() {
        val gate = PaymentEventGate()
        gate.evaluate(window, PaymentRoute.CHECKOUT, 10)
        assertNull(gate.evaluate(PaymentWindow(PaymentSource.ALIPAY, 8), PaymentRoute.RESULT, 50).visit)
        assertNull(gate.evaluate(window, PaymentRoute.RESULT, 120_011).visit)
        gate.evaluate(window, PaymentRoute.CHECKOUT, 120_020)
        val first = requireNotNull(gate.evaluate(window, PaymentRoute.RESULT, 120_030).visit)
        gate.reset()
        assertFalse(gate.isCurrent(first, 120_040))
        assertNull(gate.evaluate(window, PaymentRoute.RESULT, 120_041).visit)
        gate.evaluate(window, PaymentRoute.CHECKOUT, 120_045)
        val next = requireNotNull(gate.evaluate(window, PaymentRoute.RESULT, 120_050).visit)
        assertNotEquals(first.attempt, next.attempt)
        assertNull(PaymentSource.fromPackage("com.tencent.mm.clone"))
    }

    @Test fun consecutiveCheckoutWindowsHaveIndependentDiagnosticAttempts() {
        val gate = PaymentEventGate()
        val firstCheckout = PaymentWindow(wechat, 7)
        gate.evaluate(firstCheckout, PaymentRoute.CHECKOUT, 100)
        gate.evaluate(firstCheckout, PaymentRoute.CHECKOUT, 101)
        assertEquals(100L, gate.evaluate(window, PaymentRoute.RESULT, 105).visit?.attempt)
        gate.evaluate(PaymentWindow(wechat, 9), PaymentRoute.CHECKOUT, 110)
        assertEquals(110L, gate.evaluate(PaymentWindow(wechat, 10), PaymentRoute.RESULT, 120).visit?.attempt)
    }

    @Test fun nativeDialogsRequireARecentSeparateProviderWindow() {
        val alipay = PaymentSource.ALIPAY
        val verification = PaymentWindow(alipay, 4879)
        val dialog = PaymentWindow(alipay, 4878)
        val gate = PaymentEventGate()
        val auth = PaymentNodeAdapter.classify(alipay, true, "com.alipay.mobile.verifyidentity.FingerprintCheckActivity")
        val candidate = PaymentNodeAdapter.classify(alipay, true, "android.app.Dialog")
        assertEquals(PaymentRoute.VERIFY, auth)
        assertEquals(PaymentRoute.NATIVE_RESULT, candidate)
        assertNull(gate.evaluate(dialog, candidate, 10).visit)
        assertNull(gate.evaluate(verification, auth, 100).visit)
        assertNull(gate.evaluate(verification, candidate, 101).visit)
        val visit = requireNotNull(gate.evaluate(dialog, candidate, 1_000).visit)
        assertTrue(visit.native)
        gate.claim(visit)
        assertTrue(gate.isClaimed(requireNotNull(gate.evaluate(dialog, candidate, 1_001).visit)))
        val web = PaymentNodeAdapter.classify(alipay, true, "com.alipay.mobile.nebulax.XRiverActivity")
        assertEquals(PaymentRoute.OTHER, web)
        gate.evaluate(dialog, web, 2_000)
        assertNull(gate.evaluate(dialog, candidate, 2_001).visit)
        gate.evaluate(verification, auth, 3_000)
        assertNull(gate.evaluate(dialog, candidate, 23_001).visit)
    }

    @Test fun scannersProvideContextButContactAndChatTerminateIt() {
        val gate = PaymentEventGate()
        val scanner = PaymentWindow(wechat, 7)
        val scan = PaymentNodeAdapter.classify(wechat, true, "com.tencent.mm.plugin.scanner.ui.BaseScanUI")
        assertEquals(PaymentRoute.SCAN, scan)
        assertEquals(PaymentRoute.SCAN, PaymentNodeAdapter.classify(PaymentSource.ALIPAY, true,
            "com.alipay.mobile.scan.as.main.MainCaptureActivity"))
        assertNull(gate.evaluate(scanner, scan, 100).visit)
        val first = requireNotNull(gate.evaluate(window, PaymentRoute.NATIVE_RESULT, 101).visit)
        gate.claim(first)
        gate.evaluate(scanner, scan, 200)
        val second = requireNotNull(gate.evaluate(window, PaymentRoute.NATIVE_RESULT, 201).visit)
        assertNotEquals(first.attempt, second.attempt)
        assertFalse(gate.isClaimed(second))
        for (activity in listOf("com.tencent.mm.plugin.profile.ui.ContactInfoUI", "com.tencent.mm.ui.chatting.ChattingUI")) {
            gate.evaluate(scanner, scan, 300)
            gate.evaluate(window, PaymentNodeAdapter.classify(wechat, true, activity), 301)
            assertNull(gate.evaluate(window, PaymentRoute.NATIVE_RESULT, 302).visit)
        }
    }

    @Test fun shortReceiptsNeedStrongOutgoingNativeEvidenceInBothProviders() {
        val logs = mutableListOf<String>()
        for (source in PaymentSource.entries) {
            val evidence = listOf("支付成功", "¥18.50", "商家：合成商户", "完成")
            fun match(lines: List<String>, done: Boolean = true, session: String = "attempt-one") =
                PaymentReceiptRules.match(source, PaymentNodeAdapter.fromText(lines, done), now, zone,
                    nativeSession = session, requireNative = true, trace = { _, message -> logs += message })
            val first = requireNotNull(match(evidence))
            assertEquals(1850L, first.amountMinor)
            assertEquals(first.dedupKey, match(evidence)?.dedupKey)
            assertNotEquals(first.dedupKey, match(evidence, session = "attempt-two")?.dedupKey)
            assertNull(match(evidence, done = false))
            assertNull(match(evidence.filterNot { it.startsWith("商家") }))
            assertNull(match(evidence + "¥9.99"))
            assertNull(match(evidence + listOf("¥9.99", "实付金额：¥9.99")))
            assertNull(PaymentReceiptRules.match(source, PaymentNodeAdapter.fromText(evidence, true),
                now, zone, requireNative = true))
            assertNull(match(evidence + "实付金额：¥9.99"))
            assertNull(match(evidence + "商家：其他商户"))
            listOf("账单详情", "转账", "红包", "已取消", "支付失败", "付款码").forEach {
                assertNull(match(evidence + it))
            }
            assertNull(match(evidence + "支付时间：2026-12-09 18:00:00"))
        }
        assertFalse(logs.any { "18.50" in it || "合成商户" in it })
    }

    @Test fun paymentFailuresReportTheBlockedStageWithoutExportingReceiptValues() {
        val seed = listOf("支付成功", "实付金额：¥26.51", "商户：私密商家",
            "交易单号：SYNTHETIC-SECRET-8800", "支付时间：2026-12-09 19:59:59")
        val log = mutableListOf<Pair<PaymentStep, String>>()
        fun check(lines: List<String>): ParsedPaymentSignal? {
            log.clear()
            return PaymentReceiptRules.match(wechat, PaymentNodeAdapter.fromText(lines), now, zone,
                trace = { step, detail -> log += step to detail })
        }
        assertEquals(2651L, check(seed)?.amountMinor)
        assertTrue(log.any { it.first == PaymentStep.SUCCESS })
        assertTrue(log.any { it.first == PaymentStep.AMOUNT })
        val trace = log.joinToString()
        assertFalse(trace.contains("26.51") || trace.contains("私密商家") || trace.contains("SECRET"))
        for (blocked in listOf("支付失败", "交易详情", "红包", "转账", "支付密码")) {
            assertNull(check(seed + blocked))
            assertEquals(PaymentStep.SUCCESS, log.last().first)
        }
        assertNull(check(seed.filterNot { it.startsWith("实付金额") }))
        assertEquals(PaymentStep.AMOUNT, log.last().first)
        assertNull(check(seed.map { it.replace("26.51", "非法金额") }))
        assertTrue(log.last().second.contains("格式无效"))
        assertNull(check(seed.filterNot { it.startsWith("交易单号") }))
        assertEquals(PaymentStep.RULE, log.last().first)
        assertNull(check(seed.map { it.replace("19:59:59", "19:00:00") }))
        assertTrue(log.last().second.contains("时效"))
    }

    @Test fun journalIsOptInBoundedRedactedRestartableAndCanBeCleared() {
        val diagnostics = PaymentDiagnostics(context)
        diagnostics.clear()
        val live = DiagnosticTrace(DiagnosticOrigin.LIVE, 42)
        diagnostics.log(live, PaymentStep.EVENT, "ignored when off")
        assertTrue(diagnostics.state.value.entries.isEmpty())
        diagnostics.updateSources(setOf(wechat))
        diagnostics.consent(true)
        diagnostics.error(live, "识别", IllegalStateException("PRIVATE-ACCOUNT-1234"))
        assertTrue(diagnostics.state.value.entries.last().detail.contains("IllegalStateException"))
        assertFalse(diagnostics.state.value.entries.last().detail.contains("PRIVATE-ACCOUNT-1234"))
        repeat(240) { diagnostics.log(live, PaymentStep.PAGE, "检查 ${it + 1}") }
        assertEquals(200, diagnostics.state.value.entries.size)
        diagnostics.consent(false)
        val restarted = PaymentDiagnostics(context)
        assertFalse(restarted.recording())
        assertFalse(restarted.state.value.connected)
        assertEquals(200, restarted.state.value.entries.size)
        val report = restarted.report(calculateAdaptiveLayoutSpec(425, 623), true, setOf(wechat))
        assertTrue(report.contains("425×623 dp") && report.contains("微信支付") && report.contains("Git "))
        assertFalse(report.contains("PRIVATE-ACCOUNT"))
        restarted.clear()
        assertTrue(restarted.state.value.entries.isEmpty())
        assertTrue(PaymentDiagnostics(context).state.value.entries.isEmpty())
    }

    @Test fun detailedRecordingFollowsSourcesAndExplicitSyntheticTestRemainsTraceable() {
        val diagnostics = PaymentDiagnostics(context)
        diagnostics.clear()
        diagnostics.updateSources(setOf(wechat))
        diagnostics.consent(true)
        assertTrue(diagnostics.recording())
        ShadowSystemClock.advanceBy(Duration.ofMillis(3_600_001L))
        assertTrue(diagnostics.recording())
        diagnostics.updateSources(emptySet())
        assertFalse(diagnostics.recording())
        diagnostics.updateSources(setOf(wechat))
        assertTrue(diagnostics.recording())
        diagnostics.consent(false)
        assertFalse(diagnostics.recording())
        val synthetic = DiagnosticTrace(DiagnosticOrigin.POPUP_TEST, SystemClock.elapsedRealtime())
        diagnostics.log(synthetic, PaymentStep.REQUEST, "测试窗口")
        assertEquals(synthetic, diagnostics.state.value.entries.last().trace)
        diagnostics.clear()
    }

    @Test fun freshBillUsesVirtualChildrenWithoutTextSearch() {
        val root = receiptNode(null).apply { className = "android.webkit.WebView" }
        val rows = listOf("转账-转给测试", "-12.34", "当前状态 等待对方确认收钱",
            "转账时间", "2026年12月12日 12:00:00", "转账单号：12345678901234567890")
        for (line in rows) shadowOf(root).addChild(receiptNode(line))
        assertNull(PaymentNodeAdapter.read(root, wechat, WechatOutgoing.TRANSFER).fields)
        val result = PaymentNodeAdapter.read(root, wechat, WechatOutgoing.TRANSFER, true)
        assertEquals(listOf("12.34"), result.fields?.amounts)
        assertFalse(result.reason.contains("123456"))
        shadowOf(root).addChild(receiptNode("已退回"))
        assertNull(PaymentNodeAdapter.read(root, wechat, WechatOutgoing.TRANSFER, true).fields)
    }

    @Test fun emptyActivityCanRecoverOnTheSameForegroundWindowBeforeLeaving() {
        val active = receiptNode(null, false)
        val target = PaymentWindow(wechat, active.windowId)
        val other = receiptNode(null)
        for (line in listOf("支付成功", "待示例确认收款", "¥12.34", "完成")) {
            shadowOf(other).addChild(receiptNode(line).apply { isClickable = line == "完成" })
        }
        val root = requireNotNull(ReceiptRoots.select(target, active, {}) { other })
        val fields = requireNotNull(PaymentNodeAdapter.read(root, wechat, WechatOutgoing.TRANSFER).fields)
        val signal = PaymentReceiptRules.match(wechat, fields, now, zone,
            nativeSession = "test", requireNative = true, outgoing = WechatOutgoing.TRANSFER)
        assertEquals(1234L, signal?.amountMinor)
        assertSame(other, ReceiptRoots.select(target, other, {}) { error("unexpected extra query") })
    }

    @Test fun alternateRootCannotOverrideProtectionOrBelongToDifferentAppOrWindow() {
        val active = receiptNode(null, false)
        val window = PaymentWindow(wechat, active.windowId)
        val protected = receiptNode(null, false).apply { isPassword = true }
        assertNull(ReceiptRoots.select(window, protected, {}) { error("must not retry") })
        assertNull(ReceiptRoots.select(window.copy(id = window.id + 1), active, {}) { error("wrong window") })
        assertNull(ReceiptRoots.select(window, active, {}) { receiptNode(null).apply { packageName = "other.app" } })
        assertNull(ReceiptRoots.select(window, null, {}) { protected })
    }

    @Test fun v45EmptyTreeTraceThroughNativeAndWebUsingSyntheticReceipt() {
        val gate = PaymentEventGate()
        fun step(route: PaymentRoute, id: Int, ms: Long) = gate.evaluate(PaymentWindow(wechat, id), route, ms).visit
        step(PaymentRoute.TRANSFER, 1, 1)
        val visit = requireNotNull(step(PaymentRoute.FRAGMENT, 2, 18))
        repeat(12) {
            val read = PaymentNodeAdapter.read(receiptNode(null, false), wechat, visit.outgoing)
            assertNull(read.fields)
            assertEquals(1, read.visited)
            assertTrue(gate.awaitingDetails(visit, 26L + it * 800))
        }
        assertNull(step(PaymentRoute.CHAT, 3, 8955))
        assertNull(step(PaymentRoute.OTHER, 4, 13321))
        val detail = requireNotNull(step(PaymentRoute.TRANSFER_DETAIL, 5, 13548))
        val bill = requireNotNull(step(PaymentRoute.BILL, 6, 14494))
        assertFalse(gate.isCurrent(detail, 14494))
        assertTrue(gate.isCurrent(bill, 14494))
        val rows = listOf("转账-转给样例", "-12.34", "当前状态", "等待对方确认收钱",
            "转账时间", "2026年12月12日 12:00:00", "转账单号", "12345678901234567890")
        val root = receiptNode(null).apply { className = "android.webkit.WebView" }
        for (line in rows) shadowOf(root).addChild(receiptNode(line))
        val inspection = PaymentNodeAdapter.read(root, wechat, bill.outgoing, transferBill = true, inspectOnly = true)
        assertNull(inspection.fields)
        assertTrue(inspection.reason.contains("时间标签=true"))
        for (value in listOf("样例", "12.34", "123456789", "12:00:00")) assertFalse(inspection.reason.contains(value))
        val fields = requireNotNull(PaymentNodeAdapter.read(root, wechat, bill.outgoing, transferBill = true).fields)
        val wall = Instant.parse("2026-12-12T04:00:00Z").toEpochMilli()
        val signal = PaymentReceiptRules.match(wechat, fields, wall + 14494, ZoneId.of("Asia/Shanghai"),
            nativeSession = bill.nativeKey("test"), requireNative = true, outgoing = bill.outgoing,
            transferResultAt = wall + requireNotNull(bill.billFor))
        assertEquals(1234L, signal?.amountMinor)
        gate.claim(bill)
        assertNull(step(PaymentRoute.BILL, 6, 14500))
    }
}
