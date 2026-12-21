package com.foldledger.app.core.data.autoaccounting

import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class WechatOutgoingTest {
    private val wechat = PaymentSource.WECHAT
    private val gate = PaymentEventGate()
    private val fragment = "com.tencent.mm.ui.UIPageFragmentActivity"
    private val transfer = "com.tencent.mm.plugin.remittance.ui.RemittanceUI"
    private val packet = "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyPrepareUI"

    private fun event(name: String, id: Int, ms: Long) = gate.evaluate(PaymentWindow(wechat, id),
        PaymentNodeAdapter.classify(wechat, true, name), ms).visit

    private fun parse(visit: ReceiptVisit, lines: List<String>) = PaymentReceiptRules.match(
        wechat, requireNotNull(visit.outgoing).fields(lines, false), 1_800_000_000_000L, ZoneId.of("Asia/Shanghai"),
        nativeSession = visit.nativeKey("local"), requireNative = visit.native, outgoing = visit.outgoing)

    @Test fun transferReplayAndTwoEqualPayments() {
        assertNull(event(transfer, 4557, 1))
        event("com.tencent.mm.plugin.wallet.pay.ui.WalletPayUI", 4558, 1)
        val first = requireNotNull(event(fragment, 4559, 2))
        val lines = listOf("转账成功", "￥10.00", "昵称示例", "完成")
        val signal = requireNotNull(parse(first, lines))
        assertEquals(1000L, signal.amountMinor)
        assertEquals("微信转账", signal.merchant)
        assertNotNull(parse(first, listOf("支付成功") + lines))
        assertNull(parse(first, listOf("转账成功", "昵称", "￥100", "转账金额：￥1")))
        gate.claim(first)
        val repeat = requireNotNull(event(fragment, 4559, 3))
        assertTrue(gate.isClaimed(repeat))
        assertEquals(signal.dedupKey, parse(repeat, lines)?.dedupKey)
        event("com.tencent.mm.ui.chatting.ChattingUI", 3, 4)
        event(transfer, 4557, 5)
        assertNull(event(fragment, 4559, 6))
        event(transfer, 4560, 7)
        assertNotEquals(signal.dedupKey, parse(requireNotNull(event(fragment, 4561, 8)), lines)?.dedupKey)
    }

    @Test fun senderPacketTotalAndDescription() {
        event(packet, 10, 1)
        val visit = requireNotNull(event("android.app.Dialog", 11, 2))
        val lines = PaymentNodeAdapter.nodeLines("图标", "红包已发出", visit.outgoing) +
            listOf("总金额：￥18.88", "恭喜发财")
        val signal = requireNotNull(parse(visit, lines))
        assertEquals("微信红包", signal.merchant)
        assertEquals(1888L, signal.amountMinor)
        assertNull(parse(visit, lines + "实付：10"))
        assertNull(parse(visit, listOf("红包已发出", "单个金额", "￥1.00")))
        assertNull(parse(visit, lines + "发送时间：2020-01-01 10:00:00"))
        assertNull(parse(visit, listOf("转账成功", "￥10.00", "完成")))
    }

    @Test fun genericSuccessNeedsCompletionAndFreshSendContext() {
        for ((index, name) in listOf(packet, transfer).withIndex()) {
            gate.reset()
            event(name, 10 * index + 1, 1)
            val visit = requireNotNull(event(fragment, 10 * index + 2, 2))
            val lines = listOf("支付成功", "¥10.00", "完成")
            assertNotNull(parse(visit, lines))
            assertNull(parse(visit, lines.dropLast(1)))
            assertNull(parse(visit, lines + "¥1.00"))
            assertNull(parse(visit, listOf("支付成功", "完成")))
            for (extra in listOf("转账详情", "账单详情", "领取成功", "收到红包", "已退款", "转账失败",
                "支付失败", "已取消", "已退回", "支付密码", "转账中", "收款成功", "支付时间：2020-01-01 10:00:00")) {
                assertNull(extra, parse(visit, lines + extra))
            }
            assertFalse(gate.isCurrent(visit, 20002))
        }
    }

    @Test fun stableTransactionKeyAndCrossGroupAmounts() {
        event(transfer, 1, 1)
        val first = requireNotNull(event(fragment, 2, 2))
        val rows = listOf("转账成功", "转账金额：￥10", "转账单号：SYNTHETIC-34567")
        val signal = requireNotNull(parse(first, rows))
        gate.reset()
        event(transfer, 3, 3)
        assertEquals(signal.dedupKey, parse(requireNotNull(event(fragment, 4, 4)), rows)?.dedupKey)
        val fields = WechatOutgoing.TRANSFER.fields(listOf("转账成功", "￥10"), true, listOf(1, 2))
        assertNull(PaymentReceiptRules.match(wechat, fields, 1_800_000_000_000L, ZoneId.of("Asia/Shanghai"),
            nativeSession = "case", requireNative = true, outgoing = WechatOutgoing.TRANSFER))
    }

    @Test fun chatAndReceiveScreensDoNotQualify() {
        for (leaf in listOf("ChattingUI", "LuckyMoneyReceiveUI", "LuckyMoneyDetailUI", "RemittanceDetailUI")) {
            event(packet, 1, 1)
            assertNull(event("com.tencent.mm.plugin.luckymoney.ui.$leaf", 2, 2))
            assertNull(event(fragment, 3, 3))
        }
        assertEquals(PaymentRoute.OTHER, PaymentNodeAdapter.classify(wechat, true,
            "com.tencent.mm.plugin.remittance.ui.RemittanceAdapterUI"))
    }

    private val detail = "com.tencent.mm.plugin.remittance.ui.RemittanceDetailUI"
    private val web = "com.tencent.mm.plugin.webview.ui.tools.MMWebViewUI"
    private fun missed() {
        event(transfer, 1, 1)
        val result = requireNotNull(event(fragment, 2, 2))
        assertTrue(gate.awaitingDetails(result, 3000))
        event("com.tencent.mm.ui.chatting.ChattingUI", 3, 40000)
        event("com.tencent.mm.foo.a", 4, 41000)
    }

    @Test fun limitedDetailRoute() {
        missed()
        val native = requireNotNull(event(detail, 5, 41500))
        assertEquals(PaymentRoute.TRANSFER_DETAIL, native.detailRoute)
        val bill = requireNotNull(event(web, 6, 43500))
        assertEquals(2L, bill.billFor)
        assertFalse(gate.isStillResult(native))
        assertTrue(gate.isCurrent(bill, 43501))
        gate.claim(bill)
        assertNull(event(web, 6, 44000))
        assertTrue(gate.isClaimed(bill))
        assertFalse(gate.isCurrent(bill, 51501))
        assertNull(event(web, 6, 52000))
        assertTrue(gate.isStillResult(bill))
        assertNull(event(web, 7, 53000))
        assertFalse(gate.isStillResult(bill))
    }

    @Test fun neverReadOrdinaryWebOrHistory() {
        event(detail, 5, 1)
        assertNull(event(web, 6, 2))
        missed()
        assertNull(event(web, 6, 42000))
        event(detail, 5, 42100)
        assertNull(event(web, 6, 42200))
    }

    @Test fun expiredAttempt() {
        missed()
        event(detail, 5, 89000)
        assertNull(event(web, 6, 90003))
    }

    @Test fun debitRequiresAllFieldsAndMatchingTime() {
        val lines = listOf("转账-转给测试", "-12.34", "当前状态", "等待对方确认收钱",
            "转账时间", "2026年12月12日 12:00:00", "转账单号", "12345678901234567890")
        val time = java.time.Instant.parse("2026-12-12T04:00:00Z").toEpochMilli()
        fun match(rows: List<String>, at: Long? = time) = TransferBill.fields(rows)?.let {
            PaymentReceiptRules.match(wechat, it, time + 40000, ZoneId.of("Asia/Shanghai"),
                nativeSession = "test", requireNative = true, outgoing = WechatOutgoing.TRANSFER,
                transferResultAt = at)
        }
        val signal = requireNotNull(match(lines))
        assertEquals(1234L, signal.amountMinor)
        assertEquals(signal.dedupKey, match(lines, time + 1000)?.dedupKey)
        assertFalse(signal.toString().contains(lines.last()))
        for (i in lines.indices) assertNull(match(lines.filterIndexed { index, _ -> index != i }))
        for (extra in listOf("已退款", "已取消", "+12.34", "-10.00", "-12.34")) assertNull(match(lines + extra))
        assertNull(match(lines, null))
        assertNull(match(lines, time + 6000))
        assertNull(match(lines, time - 3000))
    }

    @Test fun compactAcrossGroupsRequiresFullSuccessAndCurrency() {
        fun match(rows: List<String>) = PaymentReceiptRules.match(wechat,
            WechatOutgoing.TRANSFER.fields(rows, true, rows.indices.toList()),
            1800000000000L, ZoneId.of("Asia/Shanghai"), nativeSession = "test",
            requireNative = true, outgoing = WechatOutgoing.TRANSFER)
        val lines = listOf("支 付 成 功", "昵称", "¥", "10.00", "完成")
        assertEquals(1000L, match(lines)?.amountMinor)
        assertNull(match(lines.drop(1)))
        assertNull(match(lines + "优惠"))
        assertNull(match(lines + "￥9.00"))
    }

    @Test fun terminalFailureCannotRearmOrAcceptMixedAmounts() {
        event(transfer, 1, 1)
        val visit = requireNotNull(event(fragment, 2, 2))
        assertNull(parse(visit, listOf("支付成功", "￥10.00", "¥", "9.00", "完成")))
        gate.cancelRecovery(visit, true)
        assertNull(event(fragment, 2, 3))
        gate.rememberIncompleteTransfer(visit, 4)
        event(detail, 5, 5)
        assertNull(event(web, 6, 6))
    }

    private fun receipt(rows: List<String>, clickable: Boolean = true) = PaymentReceiptRules.match(
        wechat, WechatOutgoing.TRANSFER.fields(rows, clickable, rows.indices.toList()),
        1800000000000L, ZoneId.of("Asia/Shanghai"), nativeSession = "test",
        requireNative = true, outgoing = WechatOutgoing.TRANSFER)

    @Test fun numericNicknameDoesNotCompeteWithTransferAmount() {
        val pending = "待示例 用户1234确认收款"
        val rows = listOf(pending, "¥", "0.01", "完成")
        val first = requireNotNull(receipt(listOf("支付成功") + rows))
        assertEquals(1L, first.amountMinor)
        assertFalse(first.toString().contains("用户1234"))
        val second = requireNotNull(receipt(rows))
        assertEquals(first.dedupKey, second.dedupKey)
        assertEquals("wechat-transfer-pending-v1", second.ruleId)
        assertEquals(1L, receipt(listOf(pending, "￥0.01", "完成"))?.amountMinor)
        assertEquals(listOf(pending), PaymentNodeAdapter.nodeLines(null, pending, WechatOutgoing.TRANSFER))
        val descriptionOnly = rows.fold(emptyList<String>()) { result, line ->
            result + PaymentNodeAdapter.nodeLines(null, line, WechatOutgoing.TRANSFER, result.lastOrNull())
        }
        assertEquals(1L, receipt(descriptionOnly)?.amountMinor)
        assertTrue(PaymentNodeAdapter.nodeLines(null, "0.01", WechatOutgoing.TRANSFER).isEmpty())
    }

    @Test fun pendingTransferNeedsCompleteReceipt() {
        val rows = listOf("待测试1234确认收款", "¥", "0.01", "完成")
        assertNull(receipt(rows, false))
        for (index in rows.indices) assertNull(receipt(rows.filterIndexed { i, _ -> i != index }))
        for (bad in listOf("已取消", "转账失败", "支付中", "交易详情", "转账记录", "确认转账", "待支付",
            "收款成功", "支付密码", "昵称", "付款码", "¥2.00", "优惠", "2.00", "对方已退还")) {
            assertNull(bad, receipt(rows + bad))
        }
        for (status in listOf("待支付确认收款", "待   确认收款", "待对方支付中确认收款", "待已过期确认收款")) {
            assertNull(receipt(listOf(status) + rows.drop(1)))
        }
        assertNull(receipt(listOf("待￥1.00确认收款") + rows.drop(1)))
        assertNull(receipt(listOf("支付成功", "测试1234") + rows.drop(1)))
        val fields = WechatOutgoing.TRANSFER.fields(rows, true)
        assertNull(PaymentReceiptRules.match(wechat, fields, 1800000000000L, ZoneId.of("Asia/Shanghai")))
        assertNull(PaymentReceiptRules.match(wechat, fields, 1800000000000L, ZoneId.of("Asia/Shanghai"),
            requireNative = true, outgoing = WechatOutgoing.TRANSFER))
    }

    @Test fun reusedEntryCanVerifyAgainButPreviousResultCannotReplay() {
        event(transfer, 10, 1)
        val first = requireNotNull(event(fragment, 11, 10))
        gate.claim(first)
        event("com.tencent.mm.ui.chatting.ChattingUI", 5, 100)
        event(transfer, 10, 200)
        assertNull(event(fragment, 11, 250))
        event("com.tencent.mm.foo.a", 12, 300)
        event(transfer, 10, 400)
        val second = requireNotNull(event(fragment, 13, 415))
        assertFalse(gate.isClaimed(second))
        assertNotEquals(first.attempt, second.attempt)
        gate.claim(second)
        assertTrue(gate.isClaimed(requireNotNull(event(fragment, 13, 417))))
    }

    @Test fun stableTransferUsesOnlyOneExplicitAmountAndNoSensitiveLogs() {
        event(transfer, 1, 1)
        val visit = requireNotNull(event(fragment, 2, 2))
        val rows = listOf("返回", "图标", "待测试1234确认收款", "￥12.34", "完成", "更多")
        val candidate = requireNotNull(WechatOutgoing.candidate(rows, true))
        val check = TransferRescan()
        assertFalse(check.stable(visit, 10, candidate))
        assertFalse(check.stable(visit, 150, candidate))
        assertTrue(check.stable(visit, 220, candidate))
        assertFalse(check.stable(visit.copy(attempt = 9), 225, candidate))
        assertFalse(check.stable(visit, 230, "¥1.00"))
        assertFalse(check.stable(visit, 231, candidate))
        assertFalse(check.stable(visit, 3000, candidate))
        assertNull(receipt(rows))
        val fields = WechatOutgoing.TRANSFER.fields(rows, true, stableReceipt = true)
        val signal = PaymentReceiptRules.match(wechat, fields, 1800000000000L, ZoneId.of("Asia/Shanghai"),
            nativeSession = "test", requireNative = true, outgoing = WechatOutgoing.TRANSFER)
        assertEquals(1234L, signal?.amountMinor)
        assertFalse(WechatOutgoing.shape(rows).any { it.isDigit() })
        assertFalse(WechatOutgoing.shape(rows).contains("测试"))
        for (extra in listOf("支付中", "交易失败", "已取消", "历史订单", "¥12.34", "3.00", "优惠", "转账记录", "支付密码"))
            assertNull(extra, WechatOutgoing.candidate(rows + extra, true))
        assertNull(WechatOutgoing.candidate(rows - "￥12.34", true))
        assertNull(WechatOutgoing.candidate(rows, false))
    }

    @Test fun claimedTransferCanStartAgainWithoutVisitingChat() {
        event(transfer, 10, 1)
        gate.claim(requireNotNull(event(fragment, 11, 2)))
        event(transfer, 10, 3)
        assertNull(event(fragment, 11, 4))
        assertFalse(gate.isClaimed(requireNotNull(event(fragment, 12, 5))))
        val prefix = listOf("更多", "待测试确认收款", "完成")
        val desc = PaymentNodeAdapter.nodeLines(null, "12.34元", WechatOutgoing.TRANSFER)
        assertEquals("¥12.34", WechatOutgoing.candidate(prefix + desc, true))
        assertEquals("¥12.34", WechatOutgoing.candidate(prefix + listOf("￥", "12.34"), true))
        assertNull(WechatOutgoing.candidate(prefix + desc + listOf("￥", "12.34"), true))
    }

    @Test fun nativeClaimAndResultClaimEachPrecludeWebReplay() {
        missed()
        val native = requireNotNull(event(detail, 5, 41500))
        gate.claim(native)
        assertNull(event(detail, 5, 41501))
        assertTrue(gate.isStillResult(native))
        assertNull(event(web, 6, 42000))
        event(transfer, 7, 50000)
        gate.claim(requireNotNull(event(fragment, 8, 51000)))
        assertNull(event(detail, 9, 52000))
        assertNull(event(web, 10, 53000))
    }

    @Test fun noRecoveryOnAuthenticationDialogResetOrUnrelatedApp() {
        event(transfer, 1, 1)
        val auth = requireNotNull(event("android.app.Dialog", 2, 2))
        assertFalse(gate.awaitingDetails(auth, 3))
        assertNull(event(detail, 3, 4))
        event(transfer, 4, 5)
        event(fragment, 5, 6)
        gate.reset()
        assertNull(event(detail, 6, 7))
        event(transfer, 7, 8)
        event(fragment, 8, 9)
        gate.evaluate(PaymentWindow(PaymentSource.ALIPAY, 20), PaymentRoute.OTHER, 10)
        assertNull(event(detail, 9, 11))
    }

    @Test fun resultAndDetailRepeatsCannotRefreshCorrelationClock() {
        event(transfer, 1, 1000)
        event(fragment, 2, 2000)
        event(fragment, 2, 9000)
        val native = requireNotNull(event(detail, 3, 12000))
        assertEquals(2000L, native.billFor)
        assertEquals(native, event(detail, 3, 21000))
        assertNull(event(web, 4, 22001))
        assertFalse(gate.isCurrent(native, 22002))
    }

    @Test fun probeRequiresRecordingAndNativeDetailAndCannotCrossSessions() {
        val probe = TransferDetailProbe()
        val first = PaymentWindow(wechat, 1)
        val second = PaymentWindow(wechat, 2)
        assertNull(probe.select(first, PaymentRoute.TRANSFER_DETAIL, 1, 0))
        assertNull(probe.select(second, PaymentRoute.BILL, 2, 12))
        val native = requireNotNull(probe.select(first, PaymentRoute.TRANSFER_DETAIL, 3, 12))
        assertFalse(probe.valid(native, 4, 13))
        val page = requireNotNull(probe.select(second, PaymentRoute.BILL, 5, 12))
        assertFalse(probe.valid(native, 6, 12))
        assertTrue(probe.valid(page, 6, 12))
        assertNull(probe.select(first, PaymentRoute.CHAT, 7, 12))
        assertFalse(probe.valid(page, 8, 12))
        probe.select(first, PaymentRoute.TRANSFER_DETAIL, 20, 12)
        assertNull(probe.select(second, PaymentRoute.BILL, 10021, 12))
    }

    @Test fun reusingEntryAfterEmptyResultReplacesRecoveryClock() {
        event(transfer, 10, 1)
        val first = requireNotNull(event(fragment, 11, 100))
        event(transfer, 10, 8000)
        assertFalse(gate.awaitingDetails(first, 8001))
        assertNull(event(fragment, 11, 8010))
        val next = requireNotNull(event(fragment, 12, 8100))
        assertNotEquals(first.attempt, next.attempt)
        val native = requireNotNull(event(detail, 13, 8500))
        assertEquals(next.attempt, native.attempt)
        assertEquals(8100L, native.billFor)
    }
}
