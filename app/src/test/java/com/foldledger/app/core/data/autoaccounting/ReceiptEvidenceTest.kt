package com.foldledger.app.core.data.autoaccounting

import android.app.Notification
import android.view.accessibility.AccessibilityEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ReceiptEvidenceTest {
    private val wx = PaymentSource.WECHAT
    private val ali = PaymentSource.ALIPAY
    private val gate = PaymentEventGate()
    private val box = ReceiptInbox()
    private fun window(n: Int) = PaymentWindow(wx, n)
    private fun result(flow: PaymentRoute = PaymentRoute.TRANSFER, start: Long = 100, id: Int = 2): ReceiptVisit {
        gate.evaluate(window(1), flow, start)
        return requireNotNull(gate.evaluate(window(id), PaymentRoute.FRAGMENT, start + 17).visit)
    }

    @Test fun completeEventOnIndependentResultSharesTheNodeKey() {
        val visit = result()
        val token = requireNotNull(ReceiptEvidenceParser.eventLine(visit, "支付成功\n待测试对象0683确认收款\n ¥ 0.01\n完成"))
        val signal = requireNotNull(token.signal(visit, "s", 1000))
        assertEquals(1L, signal.amountMinor)
        assertEquals("微信转账", signal.merchant)
        assertFalse(signal.toString().contains("测试对象"))
        val node = PaymentReceiptRules.match(wx, WechatOutgoing.TRANSFER.fields(
            listOf("支付成功", "待测试对象0683确认收款", "¥0.01", "完成"), true),
            1000, ZoneId.of("UTC"), nativeSession = visit.nativeKey("s"), requireNative = true, outgoing = visit.outgoing)
        assertEquals(signal.dedupKey, requireNotNull(node).dedupKey)
        gate.claim(visit)
        assertNull(gate.noticeAttempt(wx, 155))
        assertNull(gate.currentResult(155))
    }

    @Test fun platformEventOnlyConsumesCompleteNonSensitivePayload() {
        @Suppress("DEPRECATION")
        val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply {
            packageName = wx.packageName
            eventTime = 150
            text.addAll(listOf("支付成功", "待测试确认收款", "￥", "32.01", "完成"))
        }
        val visit = result().copy(window = window(event.windowId))
        fun proof() = ReceiptEvidenceParser.event(event, visit, 200)
        assertEquals(3201L, proof()?.minor)
        assertNull(ReceiptEvidenceParser.event(event, visit, 9999))
        event.isPassword = true
        assertNull(proof())
        event.isPassword = false
        event.isAccessibilityDataSensitive = true
        assertNull(proof())
        event.isAccessibilityDataSensitive = false
        event.contentDescription = "转账已取消"
        assertTrue(ReceiptEvidenceParser.veto(event))
        assertNull(proof())
        event.contentDescription = null
        event.packageName = ali.packageName
        assertNull(proof())
    }

    @Test fun rejectAmbiguousIncompleteAuthenticationAndHistory() {
        val visit = result()
        for (raw in listOf("支付成功", "待测试确认收款¥10.00完成", "支付成功待测试确认收款", "¥10.00完成",
            "支付成功待测试确认收款¥10.00¥9.00完成", "支付失败待测试确认收款¥10.00完成",
            "支付成功待测试确认收款¥0.00完成", "支付成功待测试确认收款¥10.00完成账单详情",
            "支付成功待测试确认收款¥10.00完成已取消", "支付成功待支付密码确认收款¥2.00完成")) {
            assertNull(raw, ReceiptEvidenceParser.eventLine(visit, raw))
        }
        val complete = "支付成功待测试确认收款¥2.00完成"
        assertNull(ReceiptEvidenceParser.eventLine(visit.copy(billFor = 1), complete))
        assertNull(ReceiptEvidenceParser.eventLine(visit.copy(noticeOnly = true), complete))
    }

    @Test fun independentPacketAndMerchantReceipts() {
        val packet = result(PaymentRoute.RED_PACKET)
        assertEquals(880L, ReceiptEvidenceParser.eventLine(packet,"红包已发出总金额：8.80元完成")?.minor)
        assertNull(ReceiptEvidenceParser.eventLine(packet,"红包已发出单个金额：8.80元完成"))
        val merchant = result(PaymentRoute.MERCHANT, 210, 3)
        assertEquals(10900L, ReceiptEvidenceParser.eventLine(merchant,"支付成功实付金额：￥109.00完成")?.minor)
        assertNull(ReceiptEvidenceParser.eventLine(merchant,"支付成功退款金额：￥109.00完成"))
    }

    private fun notification() = Notification().apply {
        `when` = 10_000
        extras.putCharSequence(Notification.EXTRA_TITLE, "微信支付")
        extras.putCharSequence(Notification.EXTRA_TEXT, "转账成功：￥0.01")
    }

    @Test fun newPaymentNotificationHasSingleOutgoingDirection() {
        val n = notification()
        val proof = requireNotNull(NoticeFilter.read(wx, n, 10_005, 10_018, 5000, true).proof)
        assertEquals(1L, proof.minor)
        assertNull(proof.signal(result(PaymentRoute.MERCHANT), "session", 300))
        assertNull(ReceiptEvidenceParser.notice(wx, "朋友", "支付成功￥109.00"))
        assertNull(ReceiptEvidenceParser.notice(wx, "微信支付", "向你付款10.00元"))
        assertNull(ReceiptEvidenceParser.notice(wx, "微信支付", "向我付款10.00元"))
        assertNull(ReceiptEvidenceParser.notice(wx, "微信支付", "转账成功：￥109.00，已退款"))
        assertNull(ReceiptEvidenceParser.notice(ali, "支付宝", "你有一笔10.00元的收入"))
        assertEquals(1000L, ReceiptEvidenceParser.notice(ali, "支付宝", "你有一笔10.00元的支出")?.minor)
        assertEquals(10900L, ReceiptEvidenceParser.notice(wx, "微信支付", "已向测试商户付款109.00元")?.minor)
    }

    @Test fun ignoreUpdatesSummariesChatsSensitiveAndOldReceipts() {
        fun check(n: Notification = notification(), fresh: Boolean = true, now: Long = 10_020, connected: Long = 5000) {
            assertNull(NoticeFilter.read(wx, n, 10_010, now, connected, fresh).proof)
        }
        check(fresh = false)
        check(now = 60_000)
        check(connected = 10_012)
        check(notification().apply { flags = Notification.FLAG_GROUP_SUMMARY })
        check(notification().apply { category = Notification.CATEGORY_MESSAGE })
        check(notification().apply { visibility = Notification.VISIBILITY_SECRET })
        check(notification().apply { extras.putCharSequence(Notification.EXTRA_CONVERSATION_TITLE, "微信支付") })
        check(notification().apply { extras.putCharSequence(Notification.EXTRA_BIG_TEXT, "付款失败") })
    }

    @Test fun paymentCodeAloneCannotTriggerEvenWithEventText() {
        assertEquals(PaymentRoute.PAY_CODE, PaymentNodeAdapter.classify(wx, true,
            "com.tencent.mm.plugin.offline.ui.WalletOfflineEntranceUI"))
        val visit = result(PaymentRoute.PAY_CODE)
        assertTrue(visit.noticeOnly)
        assertNull(ReceiptEvidence(100, null, false).signal(visit,"s",300))
        assertNull(ReceiptEvidence(100, WechatOutgoing.TRANSFER, true).signal(visit,"s",300))
        assertEquals(100L, ReceiptEvidence(100, null, true).signal(visit,"s",300)?.amountMinor)
        assertFalse(PaymentNodeAdapter.isCheckoutRoute(ali, "com.eg.android.AlipayGphone.AlipayLogin"))
        assertNull(gate.evaluate(window(40), PaymentRoute.CHAT, 400).visit)
        assertNull(gate.currentResult(420))
    }

    @Test fun appLaunchAndSchemeCannotQualifyAloneOrAsOrdinaryNodeResults() {
        val first = PaymentWindow(ali, 166)
        val next = PaymentWindow(ali, 167)
        val launch = PaymentNodeAdapter.classify(ali, true, "com.eg.android.AlipayGphone.AlipayLogin")
        val scheme = PaymentNodeAdapter.classify(ali, true, "com.alipay.mobile.quinox.SchemeLauncherActivity")
        assertNull(gate.evaluate(next, scheme, 10).visit)
        assertNull(gate.evaluate(first, launch, 100).visit)
        assertNull(gate.evaluate(first, scheme, 500).visit)
        gate.evaluate(first, launch, 1000)
        val result = requireNotNull(gate.evaluate(next, scheme, 9244).visit)
        assertTrue(result.noticeOnly)
        assertNull(ReceiptEvidence(123, null, false).signal(result,"s",9300))
        val notice = requireNotNull(ReceiptEvidenceParser.notice(ali, "支付宝", "你有一笔1.23元的支出"))
        assertEquals(123L, notice.signal(result,"s",9300)?.amountMinor)
        gate.claim(result)
        assertNull(gate.currentResult(9450))
        assertNull(gate.noticeAttempt(ali, 9450))
        assertNull(gate.evaluate(next, scheme, 21_001).visit)
    }

    @Test fun explicitResultsAfterCodeStillNeedAFreshNotice() {
        for (route in listOf(PaymentRoute.NATIVE_RESULT, PaymentRoute.RESULT)) {
            gate.reset()
            gate.evaluate(window(1), PaymentRoute.PAY_CODE, 10)
            assertNull(gate.evaluate(window(1), route, 20).visit)
            val visit = requireNotNull(gate.evaluate(window(2), route, 30).visit)
            assertTrue(visit.noticeOnly)
            assertNull(box.takeFor(visit, 31, true))
        }
    }

    @Test fun noticeBeforeResultExpiresAndIsBoundToOneAttempt() {
        gate.evaluate(window(1), PaymentRoute.TRANSFER, 100)
        val attempt = requireNotNull(gate.noticeAttempt(wx, 119))
        val proof = ReceiptEvidence(1, WechatOutgoing.TRANSFER, true)
        box.offer(wx, attempt, 119, proof)
        assertNull(gate.currentResult(120))
        val v = requireNotNull(gate.evaluate(window(2), PaymentRoute.FRAGMENT, 150).visit)
        assertEquals(proof, box.takeFor(v, 155, true))
        assertNull(box.takeFor(v, 155, false))
        assertNull(box.takeFor(v.copy(attempt = 101), 155, true))
        assertNull(box.takeFor(v, 4200, true))
        box.discardNotice()
        assertNull(box.takeFor(v, 155, true))
        gate.reset()
        assertNull(gate.noticeAttempt(wx, 160))
    }

    @Test fun conflictsAndLaterPaymentNeverReuseAmounts() {
        val v = result()
        box.offer(wx, v.attempt, 150, ReceiptEvidence(1, v.outgoing, true))
        box.offer(wx, v.attempt, 160, ReceiptEvidence(2, v.outgoing, false), v.window)
        assertNull(box.takeFor(v, 165, true))
        val next = result(start = 200, id = 5)
        assertNull(box.takeFor(next, 225, true))
        val exact = ReceiptEvidence(1, next.outgoing, false)
        box.offer(wx, next.attempt, 230, exact, next.window)
        assertEquals(exact, box.takeFor(next, 250, true))
        assertNull(box.takeFor(next.copy(window = window(99)), 250, true))
        box.reset()
        assertNull(box.takeFor(next, 250, true))
    }
}
