package com.foldledger.app.core.data.autoaccounting

import android.app.Notification
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.DefaultCategorySeeder
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.model.PendingAutoRecordStatus
import com.foldledger.app.core.model.TransactionType
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AutoAccountingV54Test {
    private val now = Instant.parse("2026-12-15T04:00:00Z").toEpochMilli()
    private val zone = ZoneId.of("Asia/Shanghai")
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun direct(lines: List<String>, source: PaymentSource = PaymentSource.WECHAT, session: String = "session") =
        PaymentDirectRules.match(
            source, PaymentNodeAdapter.fromText(lines), now, zone, session,
            outgoing = null, allowMissingAmount = true
        )

    @Test fun readsWechatAndAlipaySuccessScreensFromTheProvidedExamples() {
        val wechat = requireNotNull(direct(listOf("支付成功", "12食堂", "¥", "17.82", "完成")))
        assertEquals(1782L, wechat.amountMinor)
        assertEquals("12食堂", wechat.merchant)
        assertEquals(PaymentKind.MERCHANT, wechat.paymentKind())
        assertFalse(wechat.manualAmount)

        val alipay = requireNotNull(direct(
            listOf("支付成功", "美宜佳（江苏）便利店有限公司", "¥4.00", "完成"),
            PaymentSource.ALIPAY
        ))
        assertEquals(400L, alipay.amountMinor)
        assertEquals("美宜佳（江苏）便利店有限公司", alipay.merchant)
        assertEquals(PaymentKind.MERCHANT, alipay.paymentKind())
    }

    @Test fun readsAlipaySuccessPageWithOriginalAmountDiscountAndPromoCards() {
        val signal = requireNotNull(direct(
            listOf(
                "支付成功", "回首页", "¥9.70",
                "停简单平台商户", "¥10.00", "支付宝立减", "-¥0.30",
                "付款方式", "招商银行储蓄卡(4859)",
                "支付有礼", "支付通用红包", "分7天，每天立减0.3元", "2.1元", "免费领",
                "外卖满减券", "淘宝闪购", "满30元可用", "15元", "免费领",
                "完成"
            ),
            PaymentSource.ALIPAY
        ))
        assertEquals(970L, signal.amountMinor)
        assertEquals("停简单平台商户", signal.merchant)
        assertEquals(PaymentKind.MERCHANT, signal.paymentKind())
        assertFalse(signal.manualAmount)
    }

    @Test fun picksPaidAmountBeforeDiscountLineOnCompactSuccessPage() {
        val signal = requireNotNull(direct(
            listOf("支付成功", "¥9.70", "支付宝立减", "¥0.30", "完成"),
            PaymentSource.ALIPAY
        ))
        assertEquals(970L, signal.amountMinor)
    }

    @Test fun directRulesReadTransferAndRedPacketButRejectIncomingAndFailure() {
        val transfer = requireNotNull(direct(listOf("转账成功", "¥", "12.00", "完成")))
        assertEquals(PaymentKind.TRANSFER, transfer.paymentKind())
        assertEquals(1200L, transfer.amountMinor)
        assertEquals("微信转账", transfer.merchant)

        val packet = requireNotNull(direct(listOf("红包已发出", "总金额：¥8.80", "完成")))
        assertEquals(PaymentKind.RED_PACKET, packet.paymentKind())
        assertEquals(880L, packet.amountMinor)
        assertEquals("微信红包", packet.merchant)

        assertNull(direct(listOf("已收款", "¥18.00", "完成")))
        assertNull(direct(listOf("支付成功", "¥18.00", "¥16.00", "完成")))
        assertNull(direct(listOf("支付失败", "¥18.00", "完成")))
        assertNull(direct(listOf("账单详情", "支付成功", "¥18.00", "完成")))
    }

    @Test fun directRulesAllowMissingAmountForManualMode() {
        val signal = requireNotNull(direct(listOf("支付成功", "松岚咖啡", "完成")))
        assertTrue(signal.manualAmount)
        assertEquals(0L, signal.amountMinor)
        assertEquals("松岚咖啡", signal.merchant)
        assertTrue(signal.ruleId.contains("manual"))
    }

    @Test fun classifierSupportsBothCategoryLevelsAcrossActualNames() {
        val categories = listOf(
            cat(1, "餐饮"), cat(2, "外卖", 1), cat(3, "正餐", 1), cat(4, "快餐", 1),
            cat(5, "日用"), cat(6, "超市", 5), cat(7, "购物"), cat(8, "日用", 7),
            cat(9, "人情"), cat(10, "人情往来", 9), cat(11, "其他"), cat(12, "礼物", 11)
        )
        val shop = PaymentCategoryClassifier.suggest(categories, "12食堂", PaymentKind.MERCHANT)
        assertEquals(1L, shop.primaryId)
        assertEquals(3L, shop.childId)

        val convenience = PaymentCategoryClassifier.suggest(categories, "美宜佳便利店", PaymentKind.MERCHANT)
        assertEquals(5L, convenience.primaryId)
        assertEquals(6L, convenience.childId)

        val packet = PaymentCategoryClassifier.suggest(categories, "微信红包", PaymentKind.RED_PACKET)
        assertEquals(9L, packet.primaryId)
        assertEquals(10L, packet.childId)
    }

    private fun notification(title: String, text: String) = Notification().apply {
        `when` = 10_000
        extras.putCharSequence(Notification.EXTRA_TITLE, title)
        extras.putCharSequence(Notification.EXTRA_TEXT, text)
    }

    @Test fun noticeParserReadsAmountsMerchantTransfersAndRejectsNegativeCases() {
        val wx = PaymentNoticeParser.read(PaymentSource.WECHAT, notification("微信支付", "已支付¥17.82"),
            10_005, 10_018, 5_000, true)
        assertEquals(1782L, wx.amountMinor)
        assertEquals(PaymentKind.MERCHANT, wx.kind)

        val ali = PaymentNoticeParser.read(PaymentSource.ALIPAY, notification("支付宝", "你有一笔4.00元的支出"),
            10_005, 10_018, 5_000, true)
        assertEquals(400L, ali.amountMinor)

        val merchant = PaymentNoticeParser.read(PaymentSource.WECHAT,
            notification("微信支付", "已向测试商户付款109.00元"), 10_005, 10_018, 5_000, true)
        assertEquals(10900L, merchant.amountMinor)
        assertEquals("测试商户", merchant.merchant)

        val transfer = PaymentNoticeParser.read(PaymentSource.WECHAT, notification("微信支付", "转账给小王¥12.00"),
            10_005, 10_018, 5_000, true)
        assertEquals(PaymentKind.TRANSFER, transfer.kind)
        assertEquals(1200L, transfer.amountMinor)

        val packet = PaymentNoticeParser.read(PaymentSource.WECHAT, notification("微信支付", "红包已发出¥8.80"),
            10_005, 10_018, 5_000, true)
        assertEquals(PaymentKind.RED_PACKET, packet.kind)
        assertEquals(880L, packet.amountMinor)

        for ((title, text) in listOf(
            "微信支付" to "收款到账¥10.00",
            "微信支付" to "转账成功：¥109.00，已退款",
            "支付宝" to "你有一笔10.00元的收入",
            "朋友" to "支付成功¥10.00"
        )) {
            val result = PaymentNoticeParser.read(PaymentSource.WECHAT, notification(title, text),
                10_005, 10_018, 5_000, true)
            assertNull("$title/$text", result.amountMinor)
            assertFalse(result.manualAmount)
        }

        val missing = PaymentNoticeParser.read(PaymentSource.WECHAT, notification("微信支付", "已支付成功"),
            10_005, 10_018, 5_000, true)
        assertNull(missing.amountMinor)
        assertTrue(missing.manualAmount)
    }

    @Test fun repositoryMergesScreenAndNotificationThenSilentlyPostsOneBill() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java).build()
        try {
            DefaultCategorySeeder.ensureSeeded(db) { now }
            val repo = AutoAccountingRepository(db, LocalLedgerRepository(db)) { now }
            val screen = ParsedPaymentSignal(
                "wechat-screen-merchant-out-v1", PaymentSource.WECHAT.packageName, TransactionType.EXPENSE,
                1782, "12食堂", "screen-1", now
            )
            val notice = ParsedPaymentSignal(
                "wechat-notice-merchant-v1", PaymentSource.WECHAT.packageName, TransactionType.EXPENSE,
                1782, null, "notice-1", now + 1_000
            )
            val first = requireNotNull(repo.enqueue(screen.copy(reference = "proof")))
            assertNull(repo.enqueue(notice.copy(reference = "proof")))
            val merged = requireNotNull(repo.pendingRow(first.id))
            assertEquals(1, db.pendingAutoRecordDao().getAllOnce().size)
            val draft = PaymentDraft(merged)
            assertEquals("12食堂", draft.note)
            assertNotNull(draft.primaryId)

            val receipt = requireNotNull(repo.confirmSilently(first.id))
            assertEquals(1782L, receipt.amountMinor)
            assertEquals("餐饮", receipt.primaryName)
            assertEquals(1, db.transactionDao().getAllIncludingDeleted().size)
            val possible = requireNotNull(repo.enqueue(notice.copy(dedupKey = "notice-2", capturedAtEpochMs = now + 10_000)))
            assertEquals(first.id, possible.possibleId)
            assertNull(repo.confirmSilently(possible.id))
        } finally {
            db.close()
        }
    }

    @Test fun settledRedPacketNotificationsStaySeparateFromChatAndPromotions() {
        fun parse(text: String, title:String="微信支付") = PaymentNoticeParser.read(PaymentSource.WECHAT,
            notification(title,text),10005,10018,5000,true)
        for (s in listOf("微信红包已到账8.88元","收到微信红包¥8.88","你领取了甲的红包8.88元，已存入零钱")) {
            val hit=parse(s)
            assertTrue(s+hit,hit.packetIncome)
            assertEquals(888L,hit.amountMinor)
        }
        val ali=PaymentNoticeParser.read(PaymentSource.ALIPAY,notification("支付宝","收到现金红包8.88元"),10005,10018,5000,true)
        assertTrue(ali.packetIncome)
        assertEquals(888L,parse("成功发出红包¥8.88").amountMinor)
        assertEquals(PaymentKind.RED_PACKET,direct(listOf("成功发出红包","总金额：¥8.88","完成"))?.paymentKind())
        for (s in listOf("红包已发出待领取8元","微信红包已到账8元，已退回","红包已到账最高8元","领取红包8元",
            "收到红包8.88元和9元","收到红包8.88美元","收到红包8.88元优惠券","收到红包","收到转账8元")) {
            assertNull(s,parse(s).amountMinor)
        }
        assertNull(parse("收到红包8.88元","群聊").amountMinor)
    }

    @Test fun packetDirectionSurvivesConfirmationAndDedup()=runBlocking {
        val db=Room.inMemoryDatabaseBuilder(context,FoldLedgerDatabase::class.java).build()
        try {
            DefaultCategorySeeder.ensureSeeded(db) { now }
            val repo=AutoAccountingRepository(db,LocalLedgerRepository(db)) { now }
            val source=PaymentSource.WECHAT
            val income=ParsedPaymentSignal(source.packetRule(),source.packageName,TransactionType.INCOME,
                888,"微信红包","n1",now,reference="packet",sessionKey="one")
            assertNull(repo.enqueue(income.copy(ruleId="wechat-notice-merchant-v1")))
            val first=requireNotNull(repo.enqueue(income))
            assertEquals(TransactionType.INCOME,repo.confirmSilently(first.id)?.type)
            assertNull(repo.enqueue(income.copy(dedupKey="retry")))
            val weak = requireNotNull(repo.enqueue(income.copy(dedupKey="weak",reference=null,sessionKey=null)))
            assertEquals(first.id,weak.possibleId)
            assertNull(repo.confirmSilently(weak.id))
            val out=requireNotNull(repo.enqueue(income.copy(detectedType=TransactionType.EXPENSE,
                ruleId="wechat-notice-redpacket-v1",dedupKey="n2")))
            assertNull(out.possibleId)
            assertEquals(TransactionType.EXPENSE,repo.confirmSilently(out.id)?.type)
            assertEquals(setOf(TransactionType.INCOME,TransactionType.EXPENSE),db.transactionDao().getAllIncludingDeleted().map { it.type }.toSet())
        } finally { db.close() }
    }

    @Test fun manualAmountCanBeFilledAndConfirmedAfterNotification() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java).build()
        try {
            DefaultCategorySeeder.ensureSeeded(db) { now }
            val repo = AutoAccountingRepository(db, LocalLedgerRepository(db)) { now }
            val signal = ParsedPaymentSignal(
                "wechat-notice-manual-transfer-v1", PaymentSource.WECHAT.packageName, TransactionType.EXPENSE,
                0, "微信转账", "manual-1", now, manualAmount = true
            )
            val record = requireNotNull(repo.enqueue(signal))
            assertEquals(0L, record.amountMinor)
            assertFalse(repo.confirm(record.id, PaymentDraft(record)))
            val primary = record.suggestedPrimaryCategoryId
            if (primary != null) {
                assertTrue(repo.confirm(record.id, PaymentDraft(record).copy(amountMinor = 1234)))
                val tx = db.transactionDao().getAllIncludingDeleted().single()
                assertEquals(1234L, tx.amountMinor)
                assertEquals(PendingAutoRecordStatus.CONFIRMED.name, db.pendingAutoRecordDao().getById(record.id)?.status?.name)
            } else {
                fail("转账应至少推荐到一个人情或其他分类")
            }
        } finally {
            db.close()
        }
    }

    private fun cat(id: Long, name: String, parent: Long? = null) = CategoryEntity(
        id = id, parentId = parent, type = TransactionType.EXPENSE, name = name, iconKey = "other",
        colorToken = "default", sortOrder = id.toInt(), isArchived = false, isSystemDefault = true,
        createdAtEpochMs = now, updatedAtEpochMs = now
    )
}
