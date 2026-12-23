package com.foldledger.app.core.data.autoaccounting

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.model.PendingAutoRecordStatus
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class BankNoticeAndDedupTest {

    private lateinit var db: FoldLedgerDatabase
    private lateinit var ledger: LocalLedgerRepository
    private lateinit var repo: AutoAccountingRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        ledger = LocalLedgerRepository(db)
        repo = AutoAccountingRepository(db, ledger)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun bankNoticeParser_extractsDirectBankAppAndSmsExpenses_andIgnoresBalanceAndOtp() {
        val directApp = BankNoticeParser.parse(
            packageName = "cmb.pb",
            title = "动账通知",
            body = "您尾号8812储蓄卡于12月14日消费人民币42.50元，活期余额12345.67元。"
        )
        assertNotNull(directApp)
        assertEquals(4250L, directApp?.amountMinor)
        assertEquals("招商银行 尾号8812", directApp?.displayMerchant())
        assertFalse(directApp!!.viaThirdParty)

        val smsAlipay = BankNoticeParser.parse(
            packageName = "com.miui.mms",
            title = "95533",
            body = "【建设银行】您尾号1098的龙卡12月14日12:05支付宝快捷支付支出19.70元，可用余额3600.00元。"
        )
        assertNotNull(smsAlipay)
        assertEquals(1970L, smsAlipay?.amountMinor)
        assertEquals("建设银行 尾号1098", smsAlipay?.displayMerchant())
        assertTrue(smsAlipay!!.viaThirdParty)

        // 验证码、入账、退款、绑卡限额、还款、非银行普通短信必须拦截
        assertNull(
            BankNoticeParser.parse(
                "com.miui.mms",
                "95555",
                "【招商银行】验证码882910，您正在消费19.70元，请勿泄露给他人。"
            )
        )
        assertNull(
            BankNoticeParser.parse(
                "cmb.pb",
                "签约通知",
                "您尾号8812卡已成功绑定支付宝，单笔限额5000.00元。"
            )
        )
        assertNull(
            BankNoticeParser.parse(
                "com.miui.mms",
                "95533",
                "【建设银行】您通过支付宝还款500.00元已成功。"
            )
        )
        // 标题金额 + 括号币种余额 + 脱敏卡号末尾 4 位准确提取
        val titleAmountAndMaskedCard = BankNoticeParser.parse(
            packageName = "com.icbc",
            title = "消费支出 ¥28.60",
            body = "卡号6222****1234消费成功，可用余额(人民币)1800.00元。"
        )
        assertNotNull(titleAmountAndMaskedCard)
        assertEquals(2860L, titleAmountAndMaskedCard?.amountMinor)
        assertEquals("工商银行 尾号1234", titleAmountAndMaskedCard?.displayMerchant())
        assertNull(
            BankNoticeParser.parse(
                "com.icbc",
                "动账提醒",
                "您尾号2211账户收入人民币5000.00元（工资代发），余额25000.00元。"
            )
        )
        assertNull(
            BankNoticeParser.parse(
                "com.miui.mms",
                "13800138000",
                "中午一起吃饭我花了35.00元"
            )
        )
    }

    @Test
    fun crossChannelEvidenceWithoutReferencesRequiresReviewInEitherOrder() = runBlocking {
        val t0 = 1_765_700_000_000L

        // 1. 支付宝先识别，5秒后银行卡快捷支付通知到达 -> 不可静默吞掉银行卡证据
        val alipaySignal = ParsedPaymentSignal(
            ruleId = "alipay-v1",
            sourcePackage = PaymentSource.ALIPAY.packageName,
            detectedType = TransactionType.EXPENSE,
            amountMinor = 1970L,
            merchant = "瑞幸咖啡",
            dedupKey = "alipay-key-1",
            capturedAtEpochMs = t0
        )
        val bankAfterAlipay = BankNoticeParser.parse(
            "com.miui.mms",
            "95533",
            "【建设银行】您尾号1098支付宝快捷支付19.70元，余额1000.00元。"
        )!!.toSignal("sms-1", t0 + 5_000L)

        assertNotNull(repo.enqueue(alipaySignal))
        val review = requireNotNull(repo.enqueue(bankAfterAlipay))
        assertNotNull(review.possibleId)
        assertTrue(repo.ignore(review.id))
        val queueAfter1 = repo.queue.first()
        assertEquals(1, queueAfter1.size)
        assertEquals(PaymentSource.ALIPAY.packageName, queueAfter1.single().sourcePackage)

        // 2. 银行卡通知抢先到达，2秒后微信支付结果（含商户名）到达 -> 保留两条等待核对
        val t2 = t0 + 600_000L
        val bankFirst = BankNoticeParser.parse(
            "cmb.pb",
            "消费提醒",
            "尾号8812财付通快捷支付支出38.00元，余额900.00元。"
        )!!.toSignal("cmb-2", t2)
        val wechatSecond = ParsedPaymentSignal(
            ruleId = "wechat-v1",
            sourcePackage = PaymentSource.WECHAT.packageName,
            detectedType = TransactionType.EXPENSE,
            amountMinor = 3800L,
            merchant = "星巴克咖啡",
            dedupKey = "wechat-key-2",
            capturedAtEpochMs = t2 + 2_000L
        )

        val bankRecord = repo.enqueue(bankFirst)
        assertNotNull(bankRecord)
        val wechatRecord = repo.enqueue(wechatSecond)
        assertNotNull(wechatRecord)

        assertEquals(bankRecord!!.id, wechatRecord!!.possibleId)
        assertEquals(PendingAutoRecordStatus.PENDING, db.pendingAutoRecordDao().getById(bankRecord.id)?.status)
        assertEquals(PaymentSource.BANK_CARD.packageName, db.pendingAutoRecordDao().getById(bankRecord.id)?.sourcePackage)
        val activePending = repo.queue.first()
        assertEquals(3, activePending.size)
        assertTrue(activePending.any { it.merchant == "星巴克咖啡" && it.amountMinor == 3800L })

        // 3. 同一银行卡 App + 短信双推送 -> 核对第二条；不同尾号卡同金额消费不互斥
        val t3 = t2 + 600_000L
        val appPush = BankNoticeParser.parse(
            "com.icbc",
            "工银动账",
            "尾号6620消费人民币66.00元，余额500.00元。"
        )!!.toSignal("icbc-app-3", t3)
        val smsPush = BankNoticeParser.parse(
            "com.miui.mms",
            "95588",
            "【工商银行】您尾号6620卡消费66.00元，可用余额500.00元。"
        )!!.toSignal("icbc-sms-3", t3 + 3_000L)
        val anotherCardPush = BankNoticeParser.parse(
            "cmb.pb",
            "消费通知",
            "尾号9988消费人民币66.00元，余额800.00元。"
        )!!.toSignal("cmb-app-4", t3 + 5_000L)

        assertNotNull(repo.enqueue(appPush))
        val sms = requireNotNull(repo.enqueue(smsPush))
        assertNotNull(sms.possibleId)
        assertNull(repo.confirmSilently(sms.id))
        assertNull(requireNotNull(repo.enqueue(anotherCardPush)).possibleId)
    }

    @Test fun familyDebitAppAndSmsNeverDoubleBook() = runBlocking {
        val now = System.currentTimeMillis()
        com.foldledger.app.core.data.DefaultCategorySeeder.ensureSeeded(db) { now }
        val app = requireNotNull(BankNoticeParser.parse("cmb.pb","招商银行","信用卡通知：您尾号8812的招行信用卡消费31.65人民币。"))
        val sms = requireNotNull(BankNoticeParser.parse("com.miui.mms","招商银行信用卡",
            "[4条]【招商银行】您尾号8812的招行信用卡12月23日07:37消费31.65人民币。★本提醒服务由招商银行提供"))
        for ((i, pair) in listOf(app to sms, sms to app).withIndex()) {
            val at = now + i * 900_000L
            val first = requireNotNull(repo.enqueue(pair.first.toSignal("first$i",at)))
            assertEquals(3165L,requireNotNull(repo.confirmSilently(first.id)).amountMinor)
            val second = requireNotNull(repo.enqueue(pair.second.toSignal("second$i",at + 1000)))
            assertEquals(first.id,second.possibleId)
            assertNull(repo.confirmSilently(second.id))
        }
        val review = ParsedPaymentSignal(ruleId=AlipayFamily.REVIEW,sourcePackage=PaymentSource.ALIPAY.packageName,
            detectedType=TransactionType.EXPENSE,amountMinor=1234L,merchant="早餐店",dedupKey="family-review",
            capturedAtEpochMs=now, paymentChannel="亲情卡")
        assertNull(repo.confirmSilently(requireNotNull(repo.enqueue(review)).id))
        val payer = review.copy(ruleId=AlipayFamily.PAYER, dedupKey="family-debit", amountMinor=2800L)
        assertNotNull(repo.confirmSilently(requireNotNull(repo.enqueue(payer)).id))
    }

    @Test fun bankDraftAndSilentReceiptKeepNoteBlankUnlessEdited() = runBlocking {
        val now = System.currentTimeMillis()
        com.foldledger.app.core.data.DefaultCategorySeeder.ensureSeeded(db) { now }
        val signal = BankNoticeParser.parse("cmb.pb", "消费提醒", "尾号8812消费人民币66.00元，余额500.00元。")!!
        val row = requireNotNull(repo.enqueue(signal.toSignal("blank", now)))
        assertNull(row.merchant)
        assertEquals("招商银行 尾号8812", row.paymentChannel)
        assertEquals("", PaymentDraft(row).note)
        val receipt = requireNotNull(repo.confirmSilently(row.id))
        assertEquals("", receipt.note)
        val bill = requireNotNull(db.transactionDao().getById(receipt.transactionId))
        assertNull(bill.merchant)
        assertTrue(bill.extraMetadataJson.orEmpty().contains("招商银行 尾号8812"))
        assertEquals("", db.transactionDao().getById(receipt.transactionId)?.note)
        val next = requireNotNull(repo.enqueue(signal.toSignal("edited", now + 900000)))
        repo.save(next.id, PaymentDraft(next).copy(note = "早餐"))
        assertEquals("早餐", requireNotNull(repo.confirmSilently(next.id)).note)
    }
}
