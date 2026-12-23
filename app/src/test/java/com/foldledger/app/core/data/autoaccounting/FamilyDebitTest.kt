package com.foldledger.app.core.data.autoaccounting

import android.app.Notification
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class FamilyDebitTest {
    private val ali = PaymentSource.ALIPAY
    private fun notice(head: String, body: String) = Notification().apply {
        `when` = 10_000
        extras.putCharSequence(Notification.EXTRA_TITLE, head)
        extras.putCharSequence(Notification.EXTRA_TEXT, body)
    }
    private fun read(head: String, body: String) =
        PaymentNoticeParser.read(ali, notice(head, body), 10_005, 10_018, 5_000, true)
    private fun bank(body: String) = BankNoticeParser.parse("cmb.pb", "招商银行", body)

    @Test fun cmbAfterAmount() {
        val n = notice("招商银行", "信用卡通知：您尾号8812的招行信用卡消费31.65人民币。")
        val (reason, debit) = BankNoticeParser.readNotification("cmb.pb", n, 10_005, 10_018, 5_000, true)
        assertTrue("币种后置" in reason)
        assertEquals(3165L, debit?.amountMinor)
        assertEquals("招商银行 尾号8812", debit?.displayMerchant())
        assertNull(BankNoticeParser.readNotification("cmb.pb", n, 10_005, 999999, 5_000, true).second)
        n.flags = Notification.FLAG_GROUP_SUMMARY
        assertNull(BankNoticeParser.readNotification("cmb.pb", n, 10_005, 10_018, 5_000, true).second)
        assertEquals(160820L, bank("您尾号8812的招行信用卡消费1,608.20人民币，可用额度5000.00人民币。")?.amountMinor)
        assertEquals(160820L, bank("您尾号8812的招行信用卡消费人民币1608.20元。")?.amountMinor)
        assertEquals(160820L, bank("消费 1608.20 CNY。")?.amountMinor)
        assertEquals(160800L, bank("信用卡消费1608人民币。")?.amountMinor)
    }

    @Test fun refuseNonDebitAndMalformed() {
        listOf("信用卡消费31.65人民币已撤销", "支出31.65人民币，另消费28人民币", "消费31.65人民币已退回",
            "消费失败，31.65人民币", "预计消费31.65人民币", "验证码116238，消费31.65人民币",
            "消费31.65人民币，消费31.65人民币", "消费31.650人民币", "消费11,23.60人民币",
            "消费提醒：可用额度1000人民币", "消费人民币1,22.50元", "消费-12人民币", "信用卡消费满31.65人民币").forEach {
            assertNull(it, bank(it))
        }
        assertNull(BankNoticeParser.parse("com.miui.mms", "小李", "【招商银行】尾号1234消费31.65人民币"))
    }

    @Test fun distinguishPayerFromUser() {
        val parsed = read("亲情卡消费提醒","家人使用了你赠送的亲情卡，在星光超市消费18.60元，本月剩余额度481.40元，交易号：LABTESTFAMILY001")
        assertEquals(1860L, parsed.amountMinor)
        assertEquals("星光超市", parsed.merchant)
        assertEquals(AlipayFamily.PAYER, parsed.familyRule)
        assertEquals(parsed.reference, read("亲情卡","家人使用了你的亲情卡，消费18.60元，交易号：LABTESTFAMILY001").reference)
        assertNotNull(parsed.reference)
        assertEquals(2380L, read("亲密付","亲密付已扣款￥23.80，商户：星光超市，剩余额度476.20元").amountMinor)
        assertEquals(AlipayFamily.REVIEW, read("亲情卡","你使用家人的亲情卡支付成功12元，商家：小吃店").familyRule)
        assertEquals(830L, read("支付宝","支付成功，付款方式：亲情卡，付款金额：8.30元").amountMinor)
        assertEquals(1920L, read("亲情卡","本次实付19.20元，剩余额度280元").amountMinor)
    }

    @Test fun rejectRequestsAndHiddenMessages() {
        listOf("申请你代付20元", "你收到一张亲情卡，额度200元", "亲情卡额度已调整为500元",
            "亲密付消费18.60元已退款", "亲情卡支付成功，实付20元，实际扣款40元", "消费失败12元",
            "验证身份，验证码112233，亲情卡消费12元", "家人请你付款10元", "亲情卡支付成功，剩余额度30元",
            "亲情卡扣款20元已取消", "消费12美元", "亲情卡消费12.355元").forEach {
            val result = read("亲情卡", it)
            assertNull(it, result.amountMinor)
            assertFalse(result.manualAmount)
        }
        assertNull(IncomeNotice.parse(ali.packageName, "支付宝", "亲情卡已到账20元","1", 10_005))
        val n = notice("亲密付", "已扣款12元").apply { category = Notification.CATEGORY_MESSAGE }
        assertEquals(1200L, PaymentNoticeParser.read(ali,n,10005,10018,5000,true).amountMinor)
        assertNull(PaymentNoticeParser.read(PaymentSource.WECHAT,n,10005,10018,5000,true).amountMinor)
        n.extras.putString(Notification.EXTRA_CONVERSATION_TITLE,"聊天")
        assertNull(PaymentNoticeParser.read(ali,n,10005,10018,5000,true).amountMinor)
    }

    @Test fun screenRetainsFamilyChannel() {
        val screen = ScreenPaymentParser.parse(ali,
            ReceiptFields(listOf("支付成功"), listOf("11.89"), listOf("便利店"),
                nativeCompletion=true, visibleTokens=listOf("支付成功","便利店","￥11.89","付款方式","亲情卡","完成")),
            null, ReceiptVisit(PaymentWindow(ali,1),1,true,true),"test",10005,10018)
        assertEquals(1189L,screen?.amountMinor)
        assertEquals("亲情卡",screen?.paymentChannel)
        assertEquals(AlipayFamily.SCREEN,screen?.ruleId)
        val ordinary = requireNotNull(screen).copy(ruleId = "alipay-screen-merchant-out-v1", paymentChannel = "余额")
        assertEquals(ordinary, AlipayFamily.screen(ordinary, listOf("付款方式","余额","亲情卡","开通亲情卡")))
        assertEquals(ordinary, AlipayFamily.screen(ordinary, listOf("商品名：亲情卡套","余额支付")))
    }

    @Test fun maskedSampleAndLegacyJournalHideAmounts() {
        val event = SampleEvent(1,"NOTICE",amount=23165, reason="识别结果 facts[渠道=招商银行 尾号8812;金额=231.65] · 币种后置",
            nodes=listOf(SafeNode(0,0,"body",listOf("实付金额：231.65","¥231.65","231.65元"))))
        val sample = PaymentSample(SampleHeader("x",1,"",emptyList(),"","",true,false,"","",SAMPLE_FORMAT,""),listOf(event))
        val masked = sample.forExport(false).events.single()
        assertNull(masked.amount)
        assertTrue("尾号8812" in masked.reason && "币种后置" in masked.reason)
        assertFalse("231.65" in masked.toString())
        assertEquals(event,sample.forExport(true).events.single())
    }

    @Test fun optInJournalAndReportHideAmounts() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("auto_payment_diagnostics", Context.MODE_PRIVATE).edit().clear().commit()
        val diag = PaymentDiagnostics(context)
        diag.updateSources(setOf(PaymentSource.BANK_CARD))
        val trace = DiagnosticTrace(DiagnosticOrigin.LIVE, 65, "cmb.pb")
        val n = notice("招商银行","信用卡通知：您尾号8812的招行信用卡消费31.65人民币，剩余额度３,３２１.０５元。")
        diag.noticeDetail(trace,n,true)
        assertTrue(diag.state.value.entries.isEmpty())
        diag.setNoticeDetails(true)
        diag.noticeDetail(trace,n,false)
        assertTrue(diag.state.value.entries.isEmpty())
        diag.noticeDetail(trace,n,true)
        diag.log(trace,PaymentStep.RULE, "银行卡通知 · 已匹配银行卡支出动账 · 币种后置 facts[渠道=招商银行 尾号8812;金额=31.65]")
        diag.log(trace,PaymentStep.ACTION, "无感记账已完成")
        val report = FeedbackDiagnostics.report(calculateAdaptiveLayoutSpec(400,900),true,AutoAccountingMode.SILENT,
            setOf(PaymentSource.BANK_CARD),PaymentSystemStatus(true,false,false,false,false,true,true,true,false),diag.state.value)
        for (text in listOf(report,diag.state.value.entries.toString())) {
            assertTrue(text, "消费***人民币" in text && "尾号8812" in text && "币种后置" in text)
            assertFalse(text, "31.65" in text || "3321" in text || "3,321" in text || "３２１" in text)
        }
        assertNull(NoticeDiagnostics.excerpt(notice("招商银行","付款验证码113355，消费21元"),"cmb.pb",true))
        diag.setFeedbackEnabled(false)
        assertFalse(diag.state.value.noticeDetails)
        assertTrue(diag.state.value.entries.none { it.step == PaymentStep.NOTICE_TEXT })
        diag.clear()
    }
}
