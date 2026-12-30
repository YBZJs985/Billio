package com.foldledger.app.core.data.autoaccounting

import android.app.Application
import android.app.Notification
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.DefaultCategorySeeder
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.model.PendingAutoRecordStatus
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TransitAutoDebitTest {
    private lateinit var app: Application
    private lateinit var db: FoldLedgerDatabase
    private lateinit var repo: AutoAccountingRepository
    private var now = 1_767_100_000_000L

    @Before
    fun setup() = runBlocking {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, FoldLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val ledger = LocalLedgerRepository(db)
        DefaultCategorySeeder.ensureSeeded(db)
        repo = AutoAccountingRepository(db, ledger) { now }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun notice(title: String, text: String, posted: Long = now): Notification =
        Notification.Builder(app, "pay")
            .setContentTitle(title)
            .setContentText(text)
            .setWhen(posted)
            .build()

    @Test
    fun hangzhouSmkAppAndNfcWalletParseAndAutoSilentClassifyAsTransport() = runBlocking {
        val smk = TransitAutoDebit.readNotification(
            "com.smk",
            notice("杭州市民卡", "杭州地铁乘车扣款成功，实付3.00元，卡内余额42.50元，更多乘车活动请查看详情"),
            now, now + 500, now - 10_000, true
        ).second!!
        assertEquals(300L, smk.amountMinor)
        assertEquals("杭州地铁", smk.merchant)
        assertTrue(smk.isHangzhouTransit)

        val signal = smk.toSignal(PaymentSource.BANK_CARD, "smk-1", now)
        val row = repo.recognize(signal).row!!
        assertTrue(TransitAutoDebit.shouldAutoSilent(row, AutoAccountingMode.CONFIRM))
        assertFalse(TransitAutoDebit.shouldAutoSilent(row, AutoAccountingMode.MANUAL_AMOUNT))

        val receipt = repo.confirmSilently(row.id)!!
        assertEquals("交通", receipt.primaryName)
        assertEquals("地铁", receipt.secondaryName)
        assertEquals(300L, receipt.amountMinor)
        assertEquals(PendingAutoRecordStatus.CONFIRMED, db.pendingAutoRecordDao().getById(row.id)?.status)

        // OPPO Wallet NFC bus card swipe with transfer discount & remaining balance
        val nfc = TransitAutoDebit.readNotification(
            "com.finshell.wallet",
            notice("OPPO钱包", "杭州通公交卡刷卡成功，实付1.82元，换乘优惠0.18元，卡内余额38.18元"),
            now + 180_000, now + 180_500, now - 10_000, true
        ).second!!
        assertEquals(182L, nfc.amountMinor)
        assertEquals("杭州公交", nfc.merchant)
        assertEquals("OPPO钱包 NFC", nfc.paymentChannel)
        val nfcRow = repo.recognize(nfc.toSignal(PaymentSource.ALIPAY, "nfc-1", now + 180_000)).row!!
        assertTrue(TransitAutoDebit.shouldAutoSilent(nfcRow, AutoAccountingMode.CONFIRM))
        val nfcReceipt = repo.confirmSilently(nfcRow.id)!!
        assertEquals("交通", nfcReceipt.primaryName)
        assertNull(nfcReceipt.secondaryName) // Default seed has no 公交 child, must not misclassify as 地铁
        assertEquals(182L, nfcReceipt.amountMinor)
    }

    @Test
    fun alipayWechatAndBankHangzhouTransitNoticesNormalizeAndAutoSilent() = runBlocking {
        // 1. Alipay auto-debit for 杭州市民卡有限公司
        val alipay = PaymentNoticeParser.read(
            PaymentSource.ALIPAY,
            notice("免密支付", "你有一笔2.00元的免密/自动扣款支付，收款方：杭州市民卡有限公司"),
            now, now + 200, now - 10_000, true
        )
        assertEquals(200L, alipay.amountMinor)
        assertEquals("杭州市民卡", alipay.merchant)
        val alipayRow = repo.recognize(
            ParsedPaymentSignal(
                ruleId = "alipay-notice-merchant-v1",
                sourcePackage = PaymentSource.ALIPAY.packageName,
                detectedType = TransactionType.EXPENSE,
                amountMinor = alipay.amountMinor!!,
                merchant = alipay.merchant,
                dedupKey = "hz-alipay-1",
                capturedAtEpochMs = now
            )
        ).row!!
        assertTrue(TransitAutoDebit.shouldAutoSilent(alipayRow, AutoAccountingMode.CONFIRM))
        val alipayReceipt = repo.confirmSilently(alipayRow.id)!!
        assertEquals("交通", alipayReceipt.primaryName)

        // 2. WeChat Pay transit code for 杭州市地铁集团有限责任公司
        val wechat = PaymentNoticeParser.read(
            PaymentSource.WECHAT,
            notice("微信支付", "微信支付凭证：已支付¥4.00，收款方：杭州市地铁集团有限责任公司"),
            now + 180_000, now + 180_200, now - 10_000, true
        )
        assertEquals(400L, wechat.amountMinor)
        assertEquals("杭州地铁", wechat.merchant)
        val wechatRow = repo.recognize(
            ParsedPaymentSignal(
                ruleId = "wechat-notice-merchant-v1",
                sourcePackage = PaymentSource.WECHAT.packageName,
                detectedType = TransactionType.EXPENSE,
                amountMinor = wechat.amountMinor!!,
                merchant = wechat.merchant,
                dedupKey = "hz-wechat-1",
                capturedAtEpochMs = now + 180_000
            )
        ).row!!
        assertTrue(TransitAutoDebit.shouldAutoSilent(wechatRow, AutoAccountingMode.CONFIRM))
        val wechatReceipt = repo.confirmSilently(wechatRow.id)!!
        assertEquals("交通", wechatReceipt.primaryName)
        assertEquals("地铁", wechatReceipt.secondaryName)

        // 3. Bank card / Hangzhou Bank transit debit
        val bank = BankNoticeParser.parse(
            "com.hzbank.hzbank.per",
            "杭州银行",
            "您尾号6688的储蓄卡在杭州公交刷卡消费2.00元，活期余额1200.00元"
        )!!
        assertEquals(200L, bank.amountMinor)
        assertEquals("杭州银行", bank.bankName)
        assertEquals("杭州公交", bank.merchant)
    }

    @Test
    fun crossChannelTransitDeduplicatesWithoutDoubleRecordingWhileSameChannelAllowsTwoSwipes() = runBlocking {
        // NFC/SMK records and silently confirms 3.00 CNY Hangzhou Metro ride
        val smkEvidence = TransitAutoDebit.parse("com.smk", "杭州市民卡", "杭州地铁过闸扣款3.00元，余额40.00元")!!
        val firstDecision = repo.recognize(smkEvidence.toSignal(PaymentSource.ALIPAY, "smk-dedup-1", now))
        assertEquals(PaymentRecognitionEngine.Reason.NEW, firstDecision.reason)
        assertNotNull(repo.confirmSilently(firstDecision.row!!.id))

        // 5 seconds later, WeChat/Alipay/Bank auto-debit notice for the same 3.00 CNY ride arrives -> must MATCH & not create a duplicate row
        val crossChannel = repo.recognize(
            ParsedPaymentSignal(
                ruleId = "wechat-notice-merchant-v1",
                sourcePackage = PaymentSource.WECHAT.packageName,
                detectedType = TransactionType.EXPENSE,
                amountMinor = 300L,
                merchant = "杭州地铁",
                dedupKey = "wx-dedup-1",
                capturedAtEpochMs = now + 5_000
            )
        )
        assertEquals(PaymentRecognitionEngine.Reason.MATCH, crossChannel.reason)
        assertNull(crossChannel.row)

        // Same-channel second swipe (e.g., swiping for a companion via Alipay twice in 20s) must still create a second record
        val ride1 = repo.recognize(
            ParsedPaymentSignal(
                ruleId = "alipay-notice-merchant-v1",
                sourcePackage = PaymentSource.ALIPAY.packageName,
                detectedType = TransactionType.EXPENSE,
                amountMinor = 200L,
                merchant = "杭州公交",
                dedupKey = "ali-bus-1",
                capturedAtEpochMs = now + 300_000
            )
        )
        assertEquals(PaymentRecognitionEngine.Reason.NEW, ride1.reason)
        val ride2 = repo.recognize(
            ParsedPaymentSignal(
                ruleId = "alipay-notice-merchant-v1",
                sourcePackage = PaymentSource.ALIPAY.packageName,
                detectedType = TransactionType.EXPENSE,
                amountMinor = 200L,
                merchant = "杭州公交",
                dedupKey = "ali-bus-2",
                capturedAtEpochMs = now + 315_000
            )
        )
        assertNotNull(ride2.row)
        assertNotEquals(ride1.row!!.id, ride2.row!!.id)
    }

    @Test
    fun rejectsTopUpAdsNonTransitSmkChargesAndBlocksAutoSilentForLargeCharges() = runBlocking {
        // Top-up & card fees must NEVER be recorded as transit expense
        assertNull(TransitAutoDebit.parse("com.smk", "杭州市民卡", "杭州通充值成功，充值50.00元，当前余额86.00元"))
        assertNull(TransitAutoDebit.parse("com.smk", "杭州市民卡", "杭州通开卡工本费支付成功20.00元"))
        assertNull(TransitAutoDebit.parse("com.hihonor.wallet", "荣耀钱包", "杭州通圈存成功，金额100.00元"))
        // Non-transit SMK spending (hospital / cafeteria / pharmacy) must NOT be forced into transit auto-silent
        assertNull(TransitAutoDebit.parse("com.smk", "杭州市民卡", "浙一医院门诊缴费成功，扣款45.00元"))
        assertNull(TransitAutoDebit.parse("com.smk", "杭州市民卡", "市民食堂刷卡消费18.00元"))
        // Non-transit wallet promo must be rejected
        assertNull(TransitAutoDebit.parse("com.finshell.wallet", "OPPO钱包", "支付成功立减5.00元优惠券已发放，消费满20元可用"))
        assertNull(TransitAutoDebit.parse("com.huawei.wallet", "华为钱包", "招商银行信用卡消费128.00元，积分已到账"))

        // Large non-transit SMK charge (> 200 CNY) must NOT auto-silent under CONFIRM mode
        val largeRow = repo.recognize(
            ParsedPaymentSignal(
                ruleId = "alipay-notice-merchant-v1",
                sourcePackage = PaymentSource.ALIPAY.packageName,
                detectedType = TransactionType.EXPENSE,
                amountMinor = 35_000L,
                merchant = "杭州市民卡",
                dedupKey = "hz-large-1",
                capturedAtEpochMs = now + 240_000
            )
        ).row!!
        assertFalse(TransitAutoDebit.shouldAutoSilent(largeRow, AutoAccountingMode.CONFIRM))
    }

    @Test
    fun resolvesEffectiveSourceAcrossEnabledChannels() {
        assertEquals(PaymentSource.BANK_CARD, TransitAutoDebit.resolveEffectiveSource(setOf(PaymentSource.WECHAT, PaymentSource.BANK_CARD)))
        assertEquals(PaymentSource.ALIPAY, TransitAutoDebit.resolveEffectiveSource(setOf(PaymentSource.ALIPAY)))
        assertEquals(PaymentSource.WECHAT, TransitAutoDebit.resolveEffectiveSource(setOf(PaymentSource.WECHAT)))
        assertNull(TransitAutoDebit.resolveEffectiveSource(emptySet()))
    }
}
