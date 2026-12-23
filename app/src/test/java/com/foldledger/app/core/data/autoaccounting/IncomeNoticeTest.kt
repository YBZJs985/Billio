package com.foldledger.app.core.data.autoaccounting

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.DefaultCategorySeeder
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class IncomeNoticeTest {
    private val ali = PaymentSource.ALIPAY.packageName
    private val fish = IncomeNotice.FISH
    private val bank = "com.icbc"
    private val sms = "com.android.mms"
    private val time = 1_800_000_000_000L
    private fun parse(pkg: String, title: String, body: String, key: String = "a") =
        IncomeNotice.parse(pkg, title, body, key, time)

    @Test fun bankUsesOnlyReceivedAmountAndSanitizedTail() {
        val salary = requireNotNull(parse(bank, "工商银行", "您有一笔薪金收入1,530元，请查收！"))
        assertEquals(153000L, salary.amountMinor)
        assertEquals(IncomeNotice.SALARY, salary.ruleId)
        val credit = requireNotNull(parse(sms, "95533", "尾号1234储蓄卡转入人民币200.30元，活期余额12,000.00元。付款人测试甲"))
        assertEquals(20030L, credit.amountMinor)
        assertEquals("建设银行 尾号1234", credit.paymentChannel)
        assertFalse(credit.toString().contains("测试甲"))
        assertEquals(IncomeNotice.INTEREST, parse(bank, "动账提醒", "尾号8888存款结息入账0.08元")?.ruleId)
    }

    @Test fun collectionIsNotAnExpenseOrAnIncomingPacket() {
        val receipt = requireNotNull(parse(ali, "收钱到账通知", "支付宝成功收款10.00元，点击查看。"))
        assertEquals(1000L, receipt.amountMinor)
        assertEquals(TransactionType.INCOME, receipt.detectedType)
        assertEquals(IncomeNotice.COLLECTION, receipt.ruleId)
        assertEquals(IncomeNotice.WALLET, parse(ali, "转账通知", "你收到一笔转账，金额￥55.20，已到账")?.ruleId)
        assertNull(parse(ali, "支付宝", "收到红包30元"))
        assertNull(parse(ali, "某位好友", "支付宝成功收款10元"))
        assertNull(parse("com.example.fake", "支付宝", "成功收款12元"))
        assertFalse(validPaymentDirection(ali, IncomeNotice.SALARY, 300, TransactionType.INCOME))
        assertFalse(validPaymentDirection(ali, IncomeNotice.SALE, 0, TransactionType.INCOME))
    }

    @Test fun neverInferFromAmountAloneOrAnAccountBalance() {
        assertNull(parse(bank, "收入通知", "可用余额￥1,500.00"))
        assertNull(parse(bank, "银行", "收入***元，余额为¥888.00"))
        assertNull(parse(bank, "银行", "本月收入200元，点击查看流水"))
        assertNull(parse(ali, "收钱到账通知", "预计24小时后到账12元"))
        assertNull(parse(fish, "交易通知", "买家确认收货后，货款100元已到账"))
        assertNull(parse(fish, "交易成功", "你已确认收货，货款50元已到账"))
        assertEquals(5300L, parse(ali, "支付宝", "支付宝到账53元")?.amountMinor)
    }

    @Test fun netSettlementBeatsGrossPriceAndFee() {
        val result = requireNotNull(parse(fish, "交易助手", "你卖出的商品交易成功，货款100元，服务费0.60元，实际到账99.40元"))
        assertEquals(9940L, result.amountMinor)
        assertEquals(IncomeNotice.SALE, result.ruleId)
        assertNull(result.paymentChannel)
        assertEquals("支付宝", parse(fish, "闲鱼", "钱款188.00元已打入你的支付宝账户")?.paymentChannel)
        assertEquals(IncomeNotice.SALE, parse(ali, "闲鱼交易收款", "订单款项已到账，+88.00元")?.ruleId)
    }

    @Test fun unsettledAmbiguousOrOutboundNoticesAreRejected() {
        for (s in listOf("买家已付款100元，请发货", "闲鱼交易成功100元", "闲鱼货款已到账100元，资金冻结",
            "交易成功，闲鱼卖出100元，待结算", "闲鱼货款预计到账100元", "闲鱼货款已到账100元，另有20元",
            "闲鱼货款100元已到账，服务费0.60元", "闲鱼货款已打入卖家账户30元", "闲鱼退款30元已到账",
            "闲鱼货款到账-10元", "闲鱼货款已到账9.999元", "闲鱼货款已到账8美元")) {
            assertNull(s, parse(fish, "闲鱼", s))
            assertNull(s, parse(ali, "支付宝", s))
        }
        for (s in listOf("收入金额已隐藏，可用余额200元", "本月收入合计100元", "信用卡还款已入账20元",
            "贷款发放到账50元", "提现到账60元", "您转出90元，对方已到账", "验证码1234，收入18.00元",
            "充值到账50元", "转入失败40元", "转账已冲正，入账30元", "账户收入50元、80元", "消费支出90元")) {
            assertNull(s, parse(bank, "动账通知", s))
        }
        assertNull(parse(sms, "朋友", "工商银行 尾号1234收入30元"))
        assertNull(parse(sms, "95500", "工商银行 尾号1234收入30元"))
    }

    @Test fun confirmedIncomeSharesOnlyStrongReferencesAndUsesIncomeCategories() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),
            FoldLedgerDatabase::class.java).allowMainThreadQueries().build()
        try {
            DefaultCategorySeeder.ensureSeeded(db) { time }
            val repo = AutoAccountingRepository(db, LocalLedgerRepository(db)) { time }
            val signal = requireNotNull(parse(fish, "闲鱼", "钱款66元已打入支付宝账户，订单号：1234567890"))
            val sale = requireNotNull(repo.enqueue(signal))
            assertEquals("其他·二手", repo.categoryLabel(sale))
            assertNull(repo.confirmSilently(sale.id))
            assertNull(repo.enqueue(requireNotNull(parse(ali, "支付宝", "闲鱼货款已到账66元，订单号：1234567890"))))
            assertTrue(repo.confirm(sale.id, PaymentDraft(sale)))
            val bill = db.pendingAutoRecordDao().getById(sale.id)!!.confirmedTransactionId!!
            assertEquals(TransactionType.INCOME, db.transactionDao().getById(bill)?.type)
            val possible = requireNotNull(repo.enqueue(requireNotNull(parse(bank, "银行", "银行卡收入66元"))))
            assertEquals(sale.id, possible.possibleId)
            assertNull(repo.confirmSilently(possible.id))
            val salary = requireNotNull(repo.enqueue(requireNotNull(parse(bank, "银行", "代发工资收入5600.00元", "b"))))
            assertEquals("工资", repo.categoryLabel(salary))
            assertEquals(TransactionType.INCOME, repo.confirmSilently(salary.id)?.type)
            assertNull(repo.enqueue(signal))
        } finally { db.close() }
    }
}
