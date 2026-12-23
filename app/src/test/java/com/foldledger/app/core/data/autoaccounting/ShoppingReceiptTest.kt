package com.foldledger.app.core.data.autoaccounting

import org.junit.Assert.*
import org.junit.Test

class ShoppingReceiptTest {
    private fun notice(body: String, pkg: String = ShoppingReceipt.JD, title: String = "支付通知") =
        ShoppingReceipt.notice(pkg, title, body, "local", 123L)

    @Test fun jdAutoDebit() {
        val signal = requireNotNull(notice("订单号：202612345678，自动扣款成功，实付￥28.06"))
        assertEquals(2806L, signal.amountMinor)
        assertEquals("京东", signal.merchant)
        assertEquals(PaymentSource.MERCHANT_APP.packageName, signal.sourcePackage)
        val page = MerchantReceipts.match(ShoppingReceipt.JD,
            PaymentNodeAdapter.fromText(listOf("自动扣款成功", "实付：28.06", "订单号：202612345678")), 124, "v")
        assertNotNull(signal.reference)
        assertEquals(signal.reference, page?.reference)
    }

    @Test fun pdd() {
        assertEquals(199L, notice("多多支付成功，实付1.99元", ShoppingReceipt.PDD, "拼多多")?.amountMinor)
        val page = MerchantReceipts.match(ShoppingReceipt.PDD,
            PaymentNodeAdapter.fromText(listOf("免密支付成功 ￥1.99", "查看拼单详情")), 123, "v")
        assertEquals(199L, page?.amountMinor)
        assertEquals("拼多多", page?.merchant)
    }

    @Test fun unsafeAndAmbiguous() {
        listOf("即将扣款12元", "拼单成功12元", "自动扣款失败￥22", "待付款12元", "扣款成功后返现12元",
            "扣款成功12元，退款中", "白条还款成功，扣款成功12元", "扣款成功12元，另扣款成功13元", "支付成功￥0",
            "支付成功12.345元", "支付成功，订单号：1234567890", "付款成功后可领12元").forEach { assertNull(it, notice(it)) }
        assertNull(notice("支付成功12元", "other"))
        assertNull(notice("支付成功12元", title = "新消息"))
        listOf("待付款", "申请退款", "支付失败", "历史订单", "扣款中", "实付：15元").forEach {
            assertNull(it, MerchantReceipts.match(ShoppingReceipt.PDD,
                PaymentNodeAdapter.fromText(listOf("免密支付成功", "实付：13元", it, "查看拼单详情")), 123, "v"))
        }
    }
}
