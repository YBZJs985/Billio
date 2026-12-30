package com.foldledger.app.core.data.autoaccounting

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.ai.Record
import com.foldledger.app.core.ai.ToolGateway
import com.foldledger.app.core.data.DefaultCategorySeeder
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.designsystem.FoldLedgerDesignTheme
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.autoaccounting.PaymentConfirmation
import com.foldledger.app.ui.autoaccounting.deviceGuide
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AutoAccountingAndStabilityFixTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: FoldLedgerDatabase
    private lateinit var repo: AutoAccountingRepository
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = Instant.parse("2026-12-29T12:33:00Z").toEpochMilli()
    private val wx = PaymentSource.WECHAT

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java).allowMainThreadQueries().build()
        val ledger = LocalLedgerRepository(db, clock = { now })
        repo = AutoAccountingRepository(db, ledger) { now }
        runBlocking { DefaultCategorySeeder.ensureSeeded(db) { now } }
    }

    @After
    fun teardown() {
        db.close()
    }

    @Suppress("DEPRECATION")
    private fun node(text: String?, pkg: String = wx.packageName) = AccessibilityNodeInfo.obtain().apply {
        packageName = pkg
        className = "android.widget.TextView"
        isVisibleToUser = true
        isEnabled = true
        this.text = text
    }

    @Test
    fun accessibilityZombieDetectionAndBrandGuidesCoverOppoAndHonor() {
        val comp = ComponentName(context, com.google.android.accessibility.selecttospeak.SelectToSpeakService::class.java)
        assertTrue(PaymentSystemStatus.isComponentEnabledInSettings(comp.flattenToString(), 1, comp))
        assertTrue(PaymentSystemStatus.isComponentEnabledInSettings("a/b:${comp.flattenToShortString()}", 1, comp))
        assertFalse(PaymentSystemStatus.isComponentEnabledInSettings(comp.flattenToString(), 0, comp))
        assertFalse(PaymentSystemStatus.isComponentEnabledInSettings("other.pkg/.OtherService", 1, comp))

        val oppo = deviceGuide("OPPO", "OPPO").startup
        assertTrue(oppo.contains("允许完全后台行为"))
        assertTrue(oppo.contains("应用速冻"))
        assertTrue(oppo.contains("锁定"))

        val honor = deviceGuide("HONOR", "HONOR").startup
        assertTrue(honor.contains("应用启动管理"))
        assertTrue(honor.contains("允许关联启动"))
        assertTrue(honor.contains("电池优化"))
    }

    @Test
    fun wechatContainerAndSinglePassLabelledAnchorWork() {
        assertEquals(PaymentRoute.WECHAT_CONTAINER, PaymentNodeAdapter.classify(wx, true, "com.tencent.mm.plugin.appbrand.ui.AppBrandUI00"))
        assertEquals(PaymentRoute.OTHER, PaymentNodeAdapter.classify(wx, true, "com.tencent.mm.plugin.appbrand.ui.AppBrandUI01"))

        val root = node(null)
        shadowOf(root).addChild(node("当前状态：支付成功"))
        assertTrue(PaymentNodeAdapter.hasDirectOrReturnAnchor(root))
        assertTrue(PaymentNodeAdapter.hasDirectSuccessAnchor(root))

        val returnRoot = node(null)
        shadowOf(returnRoot).addChild(node("返回商家"))
        assertTrue(PaymentNodeAdapter.hasDirectOrReturnAnchor(returnRoot))
    }

    @Test
    fun wechatCheckoutConciseSuccessAndPddDualOrderIdsExtractMerchant() {
        // 1. 微信收银台轻量化商户提取
        assertEquals("瑞幸咖啡(万象城店)", PaymentNodeAdapter.extractCheckoutMerchantFromLines(
            listOf("付款给", "瑞幸咖啡(万象城店)", "付款金额", "¥19.90", "立即支付")
        ))
        assertEquals("全家便利店", PaymentNodeAdapter.extractCheckoutMerchantFromLines(
            listOf("向全家便利店付款", "¥12.50", "零钱")
        ))

        // 2. 微信钱包简洁支付成功页（WalletOrderInfoNewUI）
        val walletVisit = ReceiptVisit(PaymentWindow(wx, 12), 100L, native = true, checkout = true, standalone = PaymentRoute.WECHAT_WALLET)
        val concise = ScreenPaymentParser.parse(
            wx, PaymentNodeAdapter.fromText(listOf("支付成功", "星巴克咖啡", "¥32.00", "完成"), nativeCompletion = true),
            null, walletVisit, "p", now, 200L
        )
        assertNotNull(concise)
        assertEquals(3200L, concise!!.amountMinor)
        assertEquals("星巴克咖啡", concise.merchant)

        // 3. 飞书 #21：拼多多微信零钱账单页（同时含交易单号+商户单号、无币符负号金额 -1799.00、无显式商户标签）
        val paidTime = DateTimeFormatter.ofPattern("uuuu年MM月dd日 HH:mm:ss").withZone(zone)
            .format(Instant.ofEpochMilli(now - 55_000L))
        val pddLines = listOf(
            "拼多多", "等553万+人喜欢", "小程序", "服务", "交易详情",
            "-1799.00", "拼多多",
            "当前状态", "支付成功",
            "支付时间", paidTime,
            "商品", "商户单号 XP19261229201017560001",
            "收单机构", "财付通支付科技有限公司",
            "支付方式", "零钱",
            "交易单号", "450000042320261229370001",
            "商户单号", "XP19261229201017560001",
            "交易服务", "对订单有疑惑", "发起群收款"
        )
        val pddSignal = ScreenPaymentParser.parse(
            wx, PaymentNodeAdapter.fromText(pddLines), null, walletVisit, "p", now, 250L
        )
        assertNotNull("拼多多双单号+负号金额订单页应正确识别", pddSignal)
        assertEquals(179900L, pddSignal!!.amountMinor)
        assertEquals("拼多多", pddSignal.merchant)
    }

    @Test
    fun noticeMerchantExtractionAndCrossChannelDiscountMerge() = runBlocking {
        // 1. 微信带空格通知提取商户名
        val wxNotice = Notification.Builder(context, "pay")
            .setContentTitle("微信支付")
            .setContentText("支付成功 商户 瑞幸咖啡 实付¥18.50")
            .setWhen(now)
            .build()
        val wxParsed = PaymentNoticeParser.read(wx, wxNotice, now, now, now - 10_000L, fresh = true)
        assertEquals(1850L, wxParsed.amountMinor)
        assertEquals("瑞幸咖啡", wxParsed.merchant)

        // 2. 银行卡通知提取真实商户名（日期时间与通用地点词绝不误识为商户）
        val bankWithMerchant = BankNoticeParser.parse("cmb.pb", "消费提醒", "您尾号8812的招行信用卡在星巴克消费38.00元，余额500.00元。")
        assertNotNull(bankWithMerchant)
        assertEquals("星巴克", bankWithMerchant!!.merchant)
        val bankRow = requireNotNull(repo.enqueue(bankWithMerchant.toSignal("b-merchant", now)))
        assertEquals("星巴克", PaymentDraft(bankRow).note)

        val bankWithDate = BankNoticeParser.parse("cmb.pb", "消费提醒", "您尾号8812的招行信用卡于12月29日12:30消费38.00元，余额500.00元。")
        assertNotNull(bankWithDate)
        assertNull("日期时间不应误识为商户", bankWithDate!!.merchant)
        val bankOnline = BankNoticeParser.parse("cmb.pb", "消费提醒", "您尾号8812的招行信用卡在网上消费38.00元，余额500.00元。")
        assertNotNull(bankOnline)
        assertNull("通用词「网上」不应误识为商户", bankOnline!!.merchant)
        assertTrue(PaymentNodeAdapter.nodeLines(null, "联系客服").isEmpty())

        // 3. 同渠道空商户通知先到，随后屏幕抓到商户原地融合补全（不产生第二条记录）
        val emptyWxNotice = ParsedPaymentSignal(
            ruleId = "wechat-notice-merchant-out-v1", sourcePackage = wx.packageName,
            detectedType = TransactionType.EXPENSE, amountMinor = 2500L, merchant = null,
            dedupKey = "wx-notice-empty-1", capturedAtEpochMs = now
        )
        val first = repo.recognize(emptyWxNotice)
        assertEquals(PaymentRecognitionEngine.Reason.NEW, first.reason)
        assertNull(first.row!!.merchant)

        val wxScreen = ParsedPaymentSignal(
            ruleId = "wechat-screen-merchant-out-v1", sourcePackage = wx.packageName,
            detectedType = TransactionType.EXPENSE, amountMinor = 2500L, merchant = "霸王茶姬",
            dedupKey = "wx-screen-fill-1", capturedAtEpochMs = now + 800L
        )
        val second = repo.recognize(wxScreen)
        assertEquals(PaymentRecognitionEngine.Reason.MATCH, second.reason)
        val mergedWx = requireNotNull(second.row)
        assertEquals(requireNotNull(first.row).id, mergedWx.id)
        assertEquals("霸王茶姬", mergedWx.merchant)

        // 4. 飞书 #20：中国电信 49.90 随机立减 0.01，支付实付 49.89 自动合并为 49.89 并保留商户
        val telecomOrder = ParsedPaymentSignal(
            ruleId = "merchant-app-receipt-v1", sourcePackage = PaymentSource.MERCHANT_APP.packageName,
            detectedType = TransactionType.EXPENSE, amountMinor = 4990L, merchant = "中国电信",
            product = "话费充值", dedupKey = "telecom-4990", capturedAtEpochMs = now + 60_000L
        )
        val d1 = repo.recognize(telecomOrder)
        assertEquals(PaymentRecognitionEngine.Reason.NEW, d1.reason)

        val actualPay = ParsedPaymentSignal(
            ruleId = "alipay-notice-merchant-out-v1", sourcePackage = PaymentSource.ALIPAY.packageName,
            detectedType = TransactionType.EXPENSE, amountMinor = 4989L, merchant = null,
            paymentChannel = "支付宝", dedupKey = "alipay-4989", capturedAtEpochMs = now + 63_000L
        )
        val d2 = repo.recognize(actualPay)
        assertEquals(PaymentRecognitionEngine.Reason.MATCH, d2.reason)
        val mergedTelecom = requireNotNull(d2.row)
        assertEquals(requireNotNull(d1.row).id, mergedTelecom.id)
        assertEquals(4989L, mergedTelecom.amountMinor)
        assertEquals(4990L, mergedTelecom.originalMinor)
        assertEquals("中国电信", mergedTelecom.merchant)
        assertTrue(mergedTelecom.suggestedNote.contains("话费充值"))

        // 5. 不同商户 30 秒内差 1 元绝不误合并为立减
        val shopOrder = ParsedPaymentSignal(
            ruleId = "merchant-app-receipt-v1", sourcePackage = PaymentSource.MERCHANT_APP.packageName,
            detectedType = TransactionType.EXPENSE, amountMinor = 2000L, merchant = "淘宝",
            dedupKey = "diff-merchant-taobao", capturedAtEpochMs = now + 180_000L
        )
        val s1 = repo.recognize(shopOrder)
        assertEquals(PaymentRecognitionEngine.Reason.NEW, s1.reason)
        val coffeePay = ParsedPaymentSignal(
            ruleId = "wechat-screen-merchant-out-v1", sourcePackage = wx.packageName,
            detectedType = TransactionType.EXPENSE, amountMinor = 1900L, merchant = "瑞幸咖啡",
            dedupKey = "diff-merchant-luckin", capturedAtEpochMs = now + 185_000L
        )
        val s2 = repo.recognize(coffeePay)
        assertEquals(PaymentRecognitionEngine.Reason.NEW, s2.reason)
    }

    @Test
    fun aiToolGatewayToleratesNullFieldsNumericAmountAndBlankNote() {
        val today = LocalDate.of(2026, 12, 29)
        fun answerWith(entry: JSONObject): JSONObject = JSONObject().put(
            "tool_calls", JSONArray().put(
                JSONObject().put("id", "call_1").put("type", "function").put(
                    "function", JSONObject().put("name", "create_transactions").put(
                        "arguments", JSONObject().put("entries", JSONArray().put(entry)).toString()
                    )
                )
            )
        )

        // 飞书 #19 场景 1：模型返回 null 字段 + 数值型 amount + 概括词 note="用餐"
        val e1 = JSONObject()
            .put("note", "用餐")
            .put("direction", "EXPENSE")
            .put("amount", 10)
            .put("date", "")
            .put("hour", JSONObject.NULL)
            .put("offset", JSONObject.NULL)
            .put("aa", JSONObject.NULL)
            .put("category", "餐饮")
            .put("account", "中信银行")
        val gateway = ToolGateway()
        val r1 = gateway.decode(answerWith(e1), "吃饭花了10元 中信银行", today).intent as Record
        assertEquals(1, r1.entries.size)
        assertEquals(1000L, r1.entries[0].cents)
        assertEquals("中信银行", r1.entries[0].account)
        assertEquals("餐饮", r1.entries[0].category)

        // 飞书 #19 场景 2：模型把“餐饮”放入 category 而 note 留空
        val e2 = JSONObject()
            .put("note", "")
            .put("direction", "EXPENSE")
            .put("amount", "10.00")
            .put("date", JSONObject.NULL)
            .put("category", "餐饮")
            .put("account", "中信银行")
        val r2 = gateway.decode(answerWith(e2), "餐饮10元 中信银行", today).intent as Record
        assertEquals("餐饮", r2.entries[0].note)
        assertEquals(1000L, r2.entries[0].cents)
        assertEquals("中信银行", r2.entries[0].account)
    }

    @Test
    fun confirmationPopupRefillsLateMerchantAndDoesNotDismissOnBackdrop() {
        val row = PendingAutoRecordEntity(
            id = 99L,
            sourcePackage = wx.packageName,
            ruleId = "wechat-notice-merchant-out-v1",
            amountMinor = 1800L,
            detectedType = TransactionType.EXPENSE,
            merchant = null,
            dedupKey = "ui-refill-1",
            detectedAtEpochMs = now,
            updatedAtEpochMs = now
        )
        val liveRow = mutableStateOf(row)
        var closedCount = 0
        val diagnostics = PaymentDiagnostics(context)
        val spec = calculateAdaptiveLayoutSpec(390, 844)

        composeRule.setContent {
            FoldLedgerDesignTheme(darkTheme = false) {
                PaymentConfirmation(
                    record = liveRow.value,
                    categories = emptyList(),
                    repository = repo,
                    spec = spec,
                    diagnostics = diagnostics,
                    trace = DiagnosticTrace(DiagnosticOrigin.POPUP_TEST),
                    test = true,
                    embedded = true,
                    onClose = { closedCount++ }
                )
            }
        }
        composeRule.waitForIdle()
        // 1. 后台延迟补抓到商户后，已弹出的确认窗输入框自动实时回填
        liveRow.value = row.copy(merchant = "星巴克咖啡")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("星巴克咖啡").assertIsDisplayed()

        // 2. 点击弹窗外顶部空白遮罩区域不允许关闭
        composeRule.onRoot().performTouchInput { click(Offset(8f, 8f)) }
        composeRule.waitForIdle()
        assertEquals("点击空白遮罩处不应关闭确认窗", 0, closedCount)

        // 3. 点击右上角叉叉（关闭确认窗）才会关闭
        composeRule.onNodeWithContentDescription("关闭确认窗").performClick()
        composeRule.waitForIdle()
        assertEquals(1, closedCount)
    }
}
