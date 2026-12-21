package com.foldledger.app.core.data.autoaccounting

import android.app.Notification
import android.content.Context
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

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TransferV57Test {
    private val source = PaymentSource.ALIPAY
    private val now = 10000L
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun page(vararg lines: String) = PaymentDirectRules.match(
        source, PaymentNodeAdapter.fromText(lines.toList()), now, ZoneId.of("Asia/Shanghai"),
        "visit", null, true
    )
    private val missing = requireNotNull(page("转账成功", "收款方", "李小禾(李小禾)", "完成"))
    private val notice = ParsedPaymentSignal("alipay-notice-merchant-v1", source.packageName,
        TransactionType.EXPENSE, 1100L, null, "notice", now)

    @Test fun transferReadsOnlyExplicitPayeeAndAmount() {
        for (lines in listOf(listOf("¥11.00"), listOf("￥", "11.00元"), listOf("−¥11.00元"), listOf("11.00"))) {
            val signal = requireNotNull(page("转账成功", *lines.toTypedArray(), "收款方：李小禾（李小禾）", "完成"))
            assertEquals(1100L, signal.amountMinor)
            assertEquals("李小禾", signal.merchant)
            assertEquals(PaymentKind.TRANSFER, signal.paymentKind())
        }
        assertEquals("支付宝转账", page("转账成功", "收款方", "付款账户", "¥11.00")?.merchant)
        assertNull(page("转账成功", "¥11.00", "¥12.00", "完成"))
        assertNull(page("转账成功", "转账金额：11.00", "¥12.00"))
        assertNull(page("转账失败", "收款方", "李小禾", "¥11.00"))
        assertNull(page("小杨向您转账成功", "¥11.00"))
        assertNull(page("收到转账", "支付成功", "¥11.00"))
    }

    @Test fun expandedTransferNoticeCarriesAmountAndRecipient() {
        val n = Notification().apply {
            extras.putCharSequence(Notification.EXTRA_TITLE, "支付宝")
            extras.putCharSequence(Notification.EXTRA_TEXT, "转账成功")
            extras.putCharSequence(Notification.EXTRA_BIG_TEXT, "已向李小禾转账11.00元")
        }
        val result = PaymentNoticeParser.read(source, n, 5, 10, 0, true)
        assertEquals(PaymentKind.TRANSFER, result.kind)
        assertEquals("李小禾", result.merchant)
        assertEquals(1100L, result.amountMinor)
        assertEquals("李小禾", TransferRecipient.notice("转账给李小禾¥11.00"))
    }

    private fun replay(block: suspend (AutoAccountingRepository) -> Unit) = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java).build()
        try {
            DefaultCategorySeeder.ensureSeeded(db) { now }
            block(AutoAccountingRepository(db, LocalLedgerRepository(db)) { now })
        } finally { db.close() }
    }

    @Test fun noticeAndPageResolveOnceInEitherOrder() {
        for (first in listOf(true, false)) replay { repo ->
            val page = missing.copy(reference = "same")
            val proof = notice.copy(reference = "same", ruleId = "alipay-notice-transfer-v1")
            val initial = requireNotNull(repo.enqueue(if (first) proof else page))
            assertNull(repo.enqueue(if (first) page else proof))
            val row = requireNotNull(repo.pendingRow(initial.id))
            assertEquals(1100L, row.amountMinor)
            assertEquals("李小禾", row.merchant)
            assertEquals(PaymentKind.TRANSFER, PaymentKind.fromRule(row.ruleId))
        }
    }

    @Test fun platformSpecificBankReceiptCanCompletePageWithConsent() = replay { repo ->
        val bank = requireNotNull(BankNoticeParser.parse("cmb.pb", "消费提醒", "您尾号1234卡支付宝快捷支付支出11.00元。"))
        val page = requireNotNull(repo.enqueue(missing))
        val proof = requireNotNull(repo.enqueue(bank.toSignal("n", now)))
        assertEquals(page.id, proof.possibleId)
        assertNull(repo.confirmSilently(proof.id))
        assertTrue(repo.ignore(proof.id))
        assertEquals(1100L, repo.pendingRow(page.id)?.amountMinor)
    }

    @Test fun conflictingOrUnrelatedSignalsStaySeparate() {
        for (other in listOf(notice.copy(sourcePackage = PaymentSource.WECHAT.packageName),
            notice.copy(capturedAtEpochMs = now + 800000), notice.copy(merchant = "超市"),
            notice.copy(merchant = "小杨", ruleId = "alipay-notice-transfer-v1"))) replay { repo ->
            assertNotNull(repo.enqueue(other))
            assertNull(requireNotNull(repo.enqueue(missing)).possibleId)
        }
    }

    @Test fun ambiguousAmountsAreNeverBorrowed() = replay { repo ->
        repo.enqueue(notice)
        repo.enqueue(notice.copy(dedupKey = "n2", amountMinor = 2200))
        val row = requireNotNull(repo.enqueue(missing))
        assertEquals(2L, row.possibleCount)
        assertEquals(0L, row.amountMinor)
        assertNull(repo.confirmSilently(row.id))
    }

    @Test fun lateAmountCompletesOnlyTheExistingDraft() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java).build()
        try {
            DefaultCategorySeeder.ensureSeeded(db) { now }
            val repo = AutoAccountingRepository(db, LocalLedgerRepository(db)) { now }
            val draft = requireNotNull(repo.enqueue(missing))
            assertNull(repo.confirmSilently(draft.id))
            val ready = requireNotNull(repo.enqueue(notice.copy(capturedAtEpochMs = now + 2200)))
            assertEquals(draft.id, ready.possibleId)
            assertNull(repo.confirmSilently(ready.id))
            assertTrue(repo.ignore(ready.id))
            assertEquals(1100L, PaymentDraft(ready).amountMinor)
            assertEquals("李小禾", requireNotNull(repo.confirmSilently(draft.id)).note)
            assertEquals(2, db.pendingAutoRecordDao().getAllOnce().size)
            assertEquals(1, db.transactionDao().getAllIncludingDeleted().size)
        } finally {
            db.close()
        }
    }

    @Test fun onePostedTransferHasRecipientNoteAndCategoryIcon() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java).build()
        try {
            DefaultCategorySeeder.ensureSeeded(db) { now }
            val repo = AutoAccountingRepository(db, LocalLedgerRepository(db)) { now }
            val full = requireNotNull(page("转账成功", "收款方", "小禾餐厅", "¥11.00"))
            val row = requireNotNull(repo.enqueue(full))
            val receipt = requireNotNull(repo.confirmSilently(row.id))
            assertNotEquals("餐饮", receipt.primaryName)
            assertTrue(receipt.iconKey.isNotBlank())
            assertEquals("小禾餐厅", receipt.detail)
            val possible = requireNotNull(repo.enqueue(notice))
            assertEquals(row.id, possible.possibleId)
            assertNull(repo.confirmSilently(possible.id))
            assertTrue(repo.ignore(possible.id))
            assertNull(repo.enqueue(notice))
            val tx = db.transactionDao().getAllIncludingDeleted().single()
            assertEquals(1100L, tx.amountMinor)
            assertEquals("小禾餐厅", tx.note)
            assertNull(repo.confirmSilently(row.id))
        } finally {
            db.close()
        }
    }
}
