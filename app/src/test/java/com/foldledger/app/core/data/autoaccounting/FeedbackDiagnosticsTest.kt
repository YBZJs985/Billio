package com.foldledger.app.core.data.autoaccounting

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class FeedbackDiagnosticsTest {
    private val leaks = listOf("6222-0202-8823-1499", "1499", "￥9,827.54", "１３８-００１３-８０００", "诸葛 示例",
        "long-reservation-ab98761234", "未标记的私密金额9927.46", "https://payment.example/x")
    private val input = "卡号 ${leaks[0]}，银行卡尾号 ${leaks[1]}，账户余额=${leaks[2]}，" +
        "手 机 号：${leaks[3]}；姓名：${leaks[4]}；完整订单号：${leaks[5]}；${leaks[6]}；${leaks[7]}"

    @Test
    fun neverCopiesRawTextOrUnknownPackages() {
        val snapshot = FeedbackDiagnostics.safeDetail(PaymentStep.EVENT, "支付成功，$input")
        assertTrue("支付成功" in snapshot)
        listOf("银行卡号或尾号", "账户余额", "手机号", "姓名", "完整订单号").forEach {
            assertTrue("$it missing", "$it=***" in snapshot)
        }
        leaks.forEach { assertFalse(it in snapshot) }
        assertNull(FeedbackDiagnostics.trustedPackage("com.fullname.ab98761234"))
        assertEquals("com.eg.android.AlipayGphone", FeedbackDiagnostics.trustedPackage("com.eg.android.AlipayGphone"))
        listOf("merchant-app-receipt", "bank-notice-direct-v1-sms", "bank-notice-thirdparty-v1-sms").forEach { rule ->
            assertEquals(rule, FeedbackDiagnostics.publicRuleId(rule))
            assertTrue(rule in FeedbackDiagnostics.safeDetail(PaymentStep.RULE, "命中 $rule $input"))
        }
    }

    @Test
    fun groupsRecentAttemptsAndKeepsRuleDecisionAndResultWithinBudget() {
        val entries = (1L..12L).flatMap { attempt ->
            val id = attempt * 3
            val trace = DiagnosticTrace(DiagnosticOrigin.LIVE, attempt, PaymentSource.ALIPAY.packageName)
            listOf(
                DiagnosticEntry(id, 1_800_000_000_000L + id, trace, PaymentStep.RULE, "命中 alipay-screen-merchant-out-v1 $input"),
                DiagnosticEntry(id + 1, 1_800_000_000_001L + id, trace, PaymentStep.DEDUP, "独立候选 · $input"),
                DiagnosticEntry(id + 2, 1_800_000_000_002L + id, trace, PaymentStep.QUEUE, "待确认支出已保存，$input")
            )
        }
        val system = PaymentSystemStatus(true, false, false, false, false, true, true, true, false)
        val report = FeedbackDiagnostics.report(
            calculateAdaptiveLayoutSpec(400, 900), true, AutoAccountingMode.CONFIRM,
            setOf(PaymentSource.ALIPAY), system, PaymentDiagnosticState(entries = entries)
        )
        assertTrue(report.length <= 4_000)
        assertEquals(8, Regex("(?m)^\\d+\\. ").findAll(report).count())
        assertTrue("命中规则：alipay-screen-merchant-out-v1" in report)
        assertTrue("去重：独立候选" in report)
        assertTrue("结果：待确认支出已保存" in report)
        assertTrue("来源包：com.eg.android.AlipayGphone" in report)
        leaks.forEach { assertFalse(it in report) }
    }

    @Test
    fun defaultsToSanitizedLoggingWithoutGrantingRawCapture() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("auto_payment_diagnostics", Context.MODE_PRIVATE).edit().clear().commit()
        val diagnostics = PaymentDiagnostics(context)
        val trace = DiagnosticTrace(DiagnosticOrigin.LIVE, 12, PaymentSource.ALIPAY.packageName)
        diagnostics.updateSources(setOf(PaymentSource.ALIPAY))
        assertTrue(diagnostics.state.value.feedbackEnabled)
        assertFalse(diagnostics.recording())
        diagnostics.log(trace, PaymentStep.EVENT, "支付成功 $input")
        val recorded = diagnostics.state.value.entries.single()
        assertTrue("姓名=***" in recorded.detail)
        leaks.forEach { assertFalse(it in recorded.detail) }
        diagnostics.setFeedbackEnabled(false)
        diagnostics.log(trace, PaymentStep.RULE, "支付成功 $input")
        assertEquals(listOf(recorded), diagnostics.state.value.entries)
        assertFalse(diagnostics.recording())
    }
}
