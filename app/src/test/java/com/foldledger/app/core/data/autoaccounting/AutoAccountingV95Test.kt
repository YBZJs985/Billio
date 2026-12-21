package com.foldledger.app.core.data.autoaccounting

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.data.DefaultCategorySeeder
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.model.PendingAutoRecordStatus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 0.1.95：电商已支付订单页/支付成功页的消费内容（店铺·商品）+ 银行免密扣款融合 + 可读反馈摘要。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class AutoAccountingV95Test {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val jd = "com.jingdong.app.mall"
    private val t0 = 1_800_000_000_000L

    private lateinit var db: FoldLedgerDatabase
    private lateinit var repo: AutoAccountingRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java).allowMainThreadQueries().build()
        kotlinx.coroutines.runBlocking { DefaultCategorySeeder.ensureSeeded(db) { t0 } }
        repo = AutoAccountingRepository(db, LocalLedgerRepository(db)) { t0 }
    }

    @After
    fun tearDown() { db.close() }

    private fun fields(vararg lines: String) = PaymentNodeAdapter.fromText(lines.toList())

    @Test
    fun successPage_extractsStoreAsContent_inlineAmountAndOrderId() {
        val signal = MerchantReceipts.match(jd, fields(
            "支付成功", "京东支付¥26.80", "店铺：袁记云饺(万象城店)", "订单号：JD202612210001", "查看订单"
        ), t0, "visit-1")
        assertNotNull(signal)
        assertEquals("merchant-app-receipt", signal!!.ruleId)
        assertEquals(2680L, signal.amountMinor)
        assertEquals("京东", signal.merchant)
        assertEquals("袁记云饺(万象城店)", signal.product)
        assertNotNull(signal.reference)
    }

    @Test
    fun paidOrderDetail_requiresOrderIdStoreAndPaidState() {
        val ok = MerchantReceipts.match(jd, fields(
            "订单详情", "商家已接单", "袁记云饺(万达店)", "实付金额：¥26.80", "订单编号：JD202612210002"
        ), t0, "visit-2")
        assertNotNull("已支付订单页：有单号+店铺+已支付状态+实付金额即可识别", ok)
        assertEquals(2680L, ok!!.amountMinor)
        assertEquals("袁记云饺(万达店)", ok.product)

        // 没有订单号：不能确认是新交易（避免历史订单页重复记账）
        assertNull(MerchantReceipts.match(jd, fields(
            "订单详情", "已支付", "店铺：袁记云饺(万达店)", "实付金额：¥26.80"
        ), t0, "visit-3"))
        // 订单列表被拒绝
        assertNull(MerchantReceipts.match(jd, fields(
            "全部订单", "实付金额：¥26.80", "店铺：袁记云饺(万达店)", "订单编号：JD202612210003"
        ), t0, "visit-4"))
        // 未支付/失败被拒绝
        assertNull(MerchantReceipts.match(jd, fields(
            "订单详情", "待支付", "店铺：袁记云饺(万达店)", "实付金额：¥26.80", "订单编号：JD202612210004"
        ), t0, "visit-5"))
        // 两个不同的实付数字视为冲突
        assertNull(MerchantReceipts.match(jd, fields(
            "支付成功", "实付金额：¥26.80", "实付款：¥36.80", "店铺：袁记云饺(万达店)", "订单号：JD202612210005"
        ), t0, "visit-6"))
    }

    @Test
    fun storeNameFromLabelledStoreOrNeighbourCue() {
        assertEquals("袁记云饺(万象城店)", MerchantReceipts.storeName(listOf("进店", "袁记云饺(万象城店)", "¥26.80")))
        assertEquals("袁记云饺", MerchantReceipts.storeName(listOf("商家名称：袁记云饺")))
        assertEquals("星巴克(国贸店)", MerchantReceipts.storeName(listOf("星巴克(国贸店)", "实付¥32.00")))
        assertNull(MerchantReceipts.storeName(listOf("查看订单", "支付成功", "¥26.80")))
    }

    private fun bankSignal(amount: String, at: Long) = BankNoticeParser.parse(
        "cmb.pb", "消费提醒", "您尾号8812的储蓄卡消费人民币${amount}元，京东支付。"
    )!!.toSignal("cmb-$at", at)

    private fun merchantSignal(at: Long) = requireNotNull(MerchantReceipts.match(jd, fields(
        "支付成功", "京东支付¥26.80", "店铺：袁记云饺(万象城店)", "订单号：JD202612210001", "查看订单"
    ), at, "visit-x"))

    @Test
    fun merchantFirst_thenBankFusesSameRecord_andSilentSaveKeepsStoreAndDiningCategory() = kotlinx.coroutines.runBlocking {
        val merchant = requireNotNull(repo.enqueue(merchantSignal(t0)))
        assertEquals("餐饮", db.categoryDao().getAllActiveOnce().first { it.id == merchant.suggestedPrimaryCategoryId }.name)
        assertTrue(merchant.suggestedNote.contains("袁记云饺(万象城店)"))
        assertEquals(PendingAutoRecordStatus.PENDING, merchant.status)

        // 银行卡免密扣款通知：同额、稍后到达 → 并入同一个商户回执
        val merged = requireNotNull(repo.enqueue(bankSignal("26.80", t0 + 1500)))
        assertEquals(merchant.id, merged.id)
        assertNull(merged.possibleId)
        assertEquals("招商银行 尾号8812", merged.paymentChannel)
        assertEquals("京东", merged.merchant)

        val receipt = requireNotNull(repo.confirmSilently(merged.id))
        assertEquals(2680L, receipt.amountMinor)
        val bill = requireNotNull(db.transactionDao().getById(receipt.transactionId))
        assertTrue(bill.note.orEmpty().contains("袁记云饺(万象城店)"))
        assertEquals("京东", bill.merchant)
        assertEquals("餐饮", db.categoryDao().getAllActiveOnce().first { it.id == bill.primaryCategoryId }.name)
        assertTrue(bill.extraMetadataJson.orEmpty().contains("招商银行 尾号8812"))
        assertEquals(1, db.transactionDao().getAllIncludingDeleted().size)
    }

    @Test
    fun bankFirst_thenMerchantFusesIntoBankRecord_andBackfillsContentCategory() = kotlinx.coroutines.runBlocking {
        val bank = requireNotNull(repo.enqueue(bankSignal("26.80", t0)))
        assertNull(bank.possibleId)
        assertEquals("", bank.suggestedNote)

        val merged = requireNotNull(repo.enqueue(merchantSignal(t0 + 1500)))
        assertEquals(bank.id, merged.id)
        assertTrue(merged.suggestedNote.contains("袁记云饺(万象城店)"))
        assertEquals("餐饮", db.categoryDao().getAllActiveOnce().first { it.id == merged.suggestedPrimaryCategoryId }.name)
        assertEquals("招商银行 尾号8812", merged.paymentChannel)

        val receipt = requireNotNull(repo.confirmSilently(merged.id))
        val bill = requireNotNull(db.transactionDao().getById(receipt.transactionId))
        assertTrue(bill.note.orEmpty().contains("袁记云饺(万象城店)"))
        assertEquals("餐饮", db.categoryDao().getAllActiveOnce().first { it.id == bill.primaryCategoryId }.name)
    }

    @Test
    fun ambiguousTwoMerchantRecords_areNotSilentlyFused() = kotlinx.coroutines.runBlocking {
        val a = requireNotNull(repo.enqueue(merchantSignal(t0)))
        val b = requireNotNull(repo.enqueue(merchantSignal(t0 + 1000).copy(dedupKey = "second-visit", reference = null)))
        assertTrue(a.id != b.id)
        val bank = requireNotNull(repo.enqueue(bankSignal("26.80", t0 + 2000)))
        // 两个同额商户回执：不能猜归属，保留为疑似重复等待核对
        assertNotNull(bank.possibleId)
        assertTrue(bank.id != a.id && bank.id != b.id)
        assertNull(repo.confirmSilently(bank.id))
    }

    @Test
    fun feedbackReportCarriesStructuredRecognitionSummary_withoutRawText() {
        val line = "识别结果 facts[rule=merchant-app-receipt;商户=京东;内容=袁记云饺(万象城店);渠道=招商银行 尾号8812;" +
            "金额=26.8;分类=餐饮·正餐;备注=袁记云饺(万象城店) · 京东;模式=SILENT;决策=MATCH]"
        val safe = FeedbackDiagnostics.safeDetail(PaymentStep.QUEUE, line)
        assertTrue(safe.contains("facts["))
        assertTrue(safe.contains("商户=京东"))
        assertTrue(safe.contains("内容=袁记云饺(万象城店)"))
        assertTrue(safe.contains("分类=餐饮·正餐"))
        assertTrue(safe.contains("原文=***"))
        // 未在允许列表里的键不进入摘要
        val injected = FeedbackDiagnostics.safeDetail(PaymentStep.QUEUE,
            "facts[rule=merchant-app-receipt;卡号=6222020200112233;商户=京东;内容=袁记云饺]")
        assertFalse("6222020200112233" in injected)

        val trace = DiagnosticTrace(DiagnosticOrigin.LIVE, 7, jd)
        val entries = listOf(
            DiagnosticEntry(1, t0, trace, PaymentStep.RULE, "命中 merchant-app-receipt"),
            DiagnosticEntry(2, t0 + 10, trace, PaymentStep.QUEUE, line),
            DiagnosticEntry(3, t0 + 20, trace, PaymentStep.ACTION, "独立交易 · 无感记账已完成")
        )
        val report = FeedbackDiagnostics.report(
            calculateAdaptiveLayoutSpec(400, 900), true, AutoAccountingMode.SILENT,
            setOf(PaymentSource.MERCHANT_APP), PaymentSystemStatus(true, false, false, false, false, true, true, true, false),
            PaymentDiagnosticState(entries = entries)
        )
        assertTrue(report.contains("识别摘要："))
        assertTrue(report.contains("内容=袁记云饺(万象城店)"))
        assertTrue(report.contains("分类=餐饮·正餐"))
        assertTrue(report.contains("识别摘要：rule=merchant-app-receipt"))
        assertTrue("命中规则：merchant-app-receipt" in report)
        assertTrue("结果：无感记账已完成" in report || "无感记账已完成" in report)
    }
}
