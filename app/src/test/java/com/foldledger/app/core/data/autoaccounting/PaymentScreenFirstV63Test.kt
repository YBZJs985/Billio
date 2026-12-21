package com.foldledger.app.core.data.autoaccounting

import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.DefaultCategorySeeder
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.model.TransactionType
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PaymentScreenFirstV63Test {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val wx = PaymentSource.WECHAT
    private val time = 1_800_000_000_000L
    private val zone = ZoneId.of("Asia/Shanghai")

    private fun direct(lines: List<String>, source: PaymentSource = wx, session: String? = "live") =
        PaymentDirectRules.match(
            source, PaymentNodeAdapter.fromText(lines), time, zone, session, null, false
        )

    @Test fun wechatMiniProgramReceiptWithoutSuccessLabelUsesReturnToMerchant() {
        val signal = requireNotNull(direct(listOf("包租婆管家", "¥100.60", "摇一摇，有优惠", "返回商家")))
        assertEquals(10060L, signal.amountMinor)
        assertEquals("包租婆管家", signal.merchant)
        assertEquals(PaymentKind.MERCHANT, signal.paymentKind())
        assertEquals("wechat-screen-merchant-out-v1", signal.ruleId)
        assertFalse(signal.manualAmount)
    }

    @Test fun returnToMerchantNeverOverridesFailureHistoryMultipleAmountsOrMissingMerchant() {
        assertNull(direct(listOf("包租婆管家", "¥100.60", "返回商家", "账单详情")))
        assertNull(direct(listOf("支付失败", "包租婆管家", "¥100.60", "返回商家")))
        assertNull(direct(listOf("已取消", "包租婆管家", "¥100.60", "返回商家")))
        assertNull(direct(listOf("收款成功", "包租婆管家", "¥100.60", "返回商家")))
        assertNull(direct(listOf("包租婆管家", "¥100.60", "¥98.00", "返回商家")))
        assertNull(direct(listOf("¥100.60", "返回商家")))
        assertNull(direct(listOf("包租婆管家", "¥100.60", "返回商家"), session = null))
        assertNull(direct(listOf("群收款", "¥88.00", "返回商家")))
        assertNull(direct(listOf("转账金额", "¥88.00", "返回商家")))
    }

    @Test fun groupPaymentPageIsClassifiedAsTransferOut() {
        val signal = requireNotNull(direct(listOf("付款成功", "群收款", "¥88.00", "完成")))
        assertEquals(8800L, signal.amountMinor)
        assertEquals(PaymentKind.TRANSFER, signal.paymentKind())
        assertEquals("wechat-screen-transfer-out-v1", signal.ruleId)
    }

    @Test fun gatedNativeWindowCanReadVisibleWebViewReceiptNodesButDefaultStaysBlocked() {
        fun node(value: String?) = AccessibilityNodeInfo.obtain().apply {
            packageName = wx.packageName
            className = "android.view.View"
            isVisibleToUser = true
            isEnabled = true
            text = value
        }
        val root = node(null).apply { className = "android.webkit.WebView" }
        listOf("包租婆管家", "¥100.60", "返回商家").forEach { shadowOf(root).addChild(node(it)) }

        assertNull(PaymentNodeAdapter.read(root, wx).fields)
        val fields = requireNotNull(PaymentNodeAdapter.read(root, wx, allowWebView = true).fields)
        val signal = requireNotNull(PaymentDirectRules.match(wx, fields, time, zone, "live", null, false))
        assertEquals(10060L, signal.amountMinor)
        assertEquals("包租婆管家", signal.merchant)
    }

    @Test fun checkoutFlowAcceptsFirstUnknownOrFragmentResultWindow() {
        val gate = PaymentEventGate()
        val checkout = PaymentWindow(wx, 11)
        gate.evaluate(checkout, PaymentRoute.CHECKOUT, 100)
        val miniProgram = PaymentWindow(wx, 12)
        val first = requireNotNull(gate.evaluate(miniProgram, PaymentRoute.OTHER, 120).visit)
        assertTrue(first.native && first.checkout)
        assertEquals(first, gate.evaluate(miniProgram, PaymentRoute.VIEW, 140).visit)
        assertTrue(gate.isCurrent(first, 150))
        // A second unrelated unknown page must not inherit the payment candidate.
        assertNull(gate.evaluate(PaymentWindow(wx, 13), PaymentRoute.OTHER, 160).visit)

        val fragmentGate = PaymentEventGate()
        fragmentGate.evaluate(PaymentWindow(wx, 21), PaymentRoute.CHECKOUT, 1)
        val fragment = requireNotNull(fragmentGate.evaluate(PaymentWindow(wx, 22), PaymentRoute.FRAGMENT, 2).visit)
        assertTrue(fragment.native && fragment.checkout)
        assertNull(fragment.outgoing)
        assertNotNull(fragment.nativeKey("v63"))
    }

    @Test fun utilityMiniProgramClassifiesAsHousingAndBankHistoryIsNotReused() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java).build()
        try {
            DefaultCategorySeeder.ensureSeeded(db) { time }
            val repo = AutoAccountingRepository(db, LocalLedgerRepository(db))
            val categories = db.categoryDao().getAllActiveOnce()
            val housing = requireNotNull(categories.firstOrNull { it.name == "居住" && it.parentId == null })
            val utilities = requireNotNull(categories.firstOrNull { it.name == "水电" && it.parentId == housing.id })
            val traffic = requireNotNull(categories.firstOrNull { it.name == "交通" && it.parentId == null })

            val page = ParsedPaymentSignal(
                "wechat-screen-merchant-out-v1", wx.packageName, TransactionType.EXPENSE,
                10060, "包租婆管家", "v63-utility-page", time, sessionKey = "v63-session"
            )
            val pageRow = requireNotNull(repo.enqueue(page))
            assertEquals(housing.id, pageRow.suggestedPrimaryCategoryId)
            assertEquals(utilities.id, pageRow.suggestedSubCategoryId)

            val bank = requireNotNull(
                BankNoticeParser.parse("cmb.pb", "消费提醒", "尾号4859财付通支出12.60元。")
            )
            val firstBank = requireNotNull(repo.enqueue(bank.toSignal("v63-bank-1", time)))
            assertTrue(repo.confirm(firstBank.id, PaymentDraft("第一笔", traffic.id, null)))
            // The second CMB notice has the same card display name but is a different purchase.
            // Using the previous card transaction as merchant history would copy 交通 to it.
            val second = bank.toSignal("v63-bank-2", time + 1_000).copy(amountMinor = 1261)
            val secondRow = requireNotNull(repo.enqueue(second))
            assertNull(secondRow.suggestedPrimaryCategoryId)
        } finally {
            db.close()
        }
    }

    @Test fun popupStyleDefaultsToSystemAndKeepsCardAsExplicitChoice() {
        assertEquals(PaymentPopupStyle.SYSTEM, PaymentPopupStyle.fromWire(null))
        assertEquals(PaymentPopupStyle.SYSTEM, PaymentPopupStyle.fromWire("unknown"))
        assertEquals(PaymentPopupStyle.CARD, PaymentPopupStyle.fromWire(PaymentPopupStyle.CARD.name))
    }
}
