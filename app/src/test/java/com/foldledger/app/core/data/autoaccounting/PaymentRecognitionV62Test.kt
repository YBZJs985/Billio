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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PaymentRecognitionV62Test {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val wx = PaymentSource.WECHAT
    private val time = 1_800_000_000_000L
    private fun signal(key: String, at: Long = time) = ParsedPaymentSignal(
        "wechat-screen-merchant-out-v1", wx.packageName, TransactionType.EXPENSE,
        1980, "松岚咖啡", key, at, sessionKey = key
    )
    private fun notice(key: String, at: Long = time) =
        signal(key, at).copy(ruleId = "wechat-notice-merchant-v1", sessionKey = null)
    private fun replay(test: suspend (FoldLedgerDatabase, AutoAccountingRepository) -> Unit) = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java).build()
        try {
            DefaultCategorySeeder.ensureSeeded(db) { time }
            test(db, AutoAccountingRepository(db, LocalLedgerRepository(db)))
        } finally { db.close() }
    }

    @Test fun hundredSuccessEventsRotateAndRefreshOneClaimOneBill() = replay { db, repo ->
        val gate = PaymentEventGate()
        val checkout = PaymentWindow(wx, 1)
        gate.evaluate(checkout, PaymentRoute.CHECKOUT, 1)
        val result = PaymentWindow(wx, 2)
        repeat(100) { i ->
            val window = result.copy(id = 2 + i / 25)
            val visit = requireNotNull(gate.evaluate(window,
                if (i % 25 == 0) PaymentRoute.RESULT else PaymentRoute.VIEW, i + 2L).visit)
            assertEquals(i > 0, gate.isClaimed(visit))
            gate.claim(visit)
            val parsed = requireNotNull(PaymentReceiptRules.match(wx, PaymentNodeAdapter.fromText(
                listOf("支付成功", "实付金额：¥19.80", "商户：松岚咖啡")), time + i,
                ZoneId.of("Asia/Shanghai"), liveSession = "flow-${visit.attempt}"))
            val decision = repo.recognize(parsed.copy(sessionKey = "flow-${visit.attempt}"))
            assertEquals(i == 0, decision.row != null)
            if (i == 0) assertNotNull(repo.confirmSilently(requireNotNull(decision.row).id))
        }
        assertEquals(1, db.transactionDao().getAllIncludingDeleted().size)
        assertNull(PaymentEventGate().evaluate(result, PaymentRoute.RESULT, 105).visit)
        assertNull(gate.evaluate(result, PaymentRoute.TRANSFER_DETAIL, 110).visit)
        assertNull(gate.evaluate(result, PaymentRoute.BILL, 120).visit)
    }

    @Test fun identicalPurchasesAllIntervalsAndExplicitReview() = replay { db, repo ->
        for ((index, seconds) in listOf(1,3,5,10,15,30,60).withIndex()) {
            val at = time + 1_000_000L * index
            val a = requireNotNull(repo.enqueue(notice("first-$seconds", at)))
            assertNotNull(repo.confirmSilently(a.id))
            val event = notice("second-$seconds", at + seconds * 1000L)
            val b = requireNotNull(repo.enqueue(event))
            assertEquals(a.id, b.possibleId)
            assertEquals(seconds * 1000L, repo.comparison(b)?.differenceMs)
            assertNull(repo.confirmSilently(b.id))
            assertFalse(repo.confirm(b.id, PaymentDraft(b)))
            assertTrue(repo.confirm(b.id, PaymentDraft(b), asNew = true))
            assertNull(repo.enqueue(event))
        }
        assertEquals(14, db.transactionDao().getAllIncludingDeleted().size)
    }

    @Test fun rapidVerifiedCheckoutFlowsQueueBeforeFirstCloses() = replay { db, repo ->
        val gate = PaymentEventGate()
        val orders = (1..4).map { n ->
            val window = PaymentWindow(wx, n)
            val start = n * 20L
            gate.evaluate(window, PaymentRoute.SCAN, start)
            gate.evaluate(window, PaymentRoute.CHECKOUT, start+1)
            val visit = requireNotNull(gate.evaluate(window, PaymentRoute.RESULT, start+2).visit)
            assertTrue(gate.verified(visit))
            gate.claim(visit)
            requireNotNull(repo.enqueue(signal("flow-${visit.attempt}", time + n).copy(verifiedFlow = true)))
        }
        assertEquals(orders.map { it.id }, repo.queue.first().map { it.id })
        orders.forEach { assertNotNull(repo.confirmSilently(it.id)) }
        assertEquals(4, db.transactionDao().getAllIncludingDeleted().size)
    }

    @Test fun sameReferenceAcrossSourcesAndConcurrentSave() = replay { db, repo ->
        val number = "LAB1234567890"
        val page = requireNotNull(PaymentReceiptRules.match(wx, PaymentNodeAdapter.fromText(
            listOf("支付成功", "实付金额：¥19.80", "商户：松岚咖啡", "交易单号：$number")),
            time, ZoneId.of("Asia/Shanghai"), liveSession = "flow"))
        val n = Notification().apply {
            `when` = time
            extras.putCharSequence(Notification.EXTRA_TITLE, "微信支付")
            extras.putCharSequence(Notification.EXTRA_TEXT, "已支付¥19.80，交易单号：$number")
        }
        val proof = PaymentNoticeParser.read(wx, n, time, time, time, true)
        assertNotNull(proof.reason, proof.reference)
        assertEquals(page.reference, proof.reference)
        val results = coroutineScope {
            List(16) { i -> async { repo.recognize(if (i % 2 == 0) page else notice("notice-$i").copy(reference = proof.reference)) } }.awaitAll()
        }
        val one = results.mapNotNull { it.row }.single()
        results.forEach { assertFalse(it.summary.contains("松岚") || it.summary.contains(number) || it.summary.contains("1980")) }
        val saved = coroutineScope { List(12) { async {
            if (it % 2 == 0) repo.confirm(one.id, PaymentDraft(one)) else repo.confirmSilently(one.id) != null
        } }.awaitAll() }
        assertEquals(1, saved.count { it })
        assertEquals(1, db.transactionDao().getAllIncludingDeleted().size)
    }

    @Test fun differentOrdersAccountsAndTypesInSameMillisecond() = replay { db, repo ->
        val a = signal("same-event").copy(reference = "A", accountKey = "a")
        for (event in listOf(a, a.copy(reference = "B"), a.copy(accountKey = "b"),
            a.copy(sourcePackage = PaymentSource.ALIPAY.packageName))) {
            val row = requireNotNull(repo.enqueue(event))
            assertNotNull(repo.confirmSilently(row.id))
            assertNull(repo.enqueue(event))
        }
        assertNull(repo.enqueue(a.copy(ruleId = "wechat-transfer-v1", dedupKey = "other-channel")))
        assertEquals(4, db.transactionDao().getAllIncludingDeleted().size)
    }

    @Test fun delayedOutOfOrderBankAndSmsNeverConsumeNearestOfTwo() = replay { db, repo ->
        val bank = requireNotNull(BankNoticeParser.parse("cmb.pb", "消费提醒", "尾号8812微信支付支出19.80元。"))
        val sms = requireNotNull(BankNoticeParser.parse("com.miui.mms", "95555", "【招商银行】尾号8812微信支付支出19.80元。"))
        val a = signal("a").copy(reference = "order-a")
        val b = signal("b", time + 20).copy(reference = "order-b")
        val first = requireNotNull(repo.enqueue(a))
        val second = requireNotNull(repo.enqueue(b))
        assertNull(repo.enqueue(notice("n2").copy(reference = b.reference)))
        val events = listOf(sms.toSignal("sms-two", time + 80000), bank.toSignal("bank-one", time + 1000),
            bank.toSignal("bank-two", time + 90000), sms.toSignal("sms-one", time + 3200))
        events.forEach {
            val row = requireNotNull(repo.enqueue(it))
            assertTrue(requireNotNull(row.possibleCount) >= 2L)
            assertNull(repo.confirmSilently(row.id))
            assertTrue(repo.ignore(row.id))
            assertNull(db.pendingAutoRecordDao().getById(row.id)?.linkedId)
            assertNull(repo.enqueue(it))
        }
        assertNull(repo.enqueue(notice("n1").copy(reference = a.reference)))
        assertTrue(repo.confirm(first.id, PaymentDraft(first)))
        assertTrue(repo.confirm(second.id, PaymentDraft(second)))
        assertEquals(2, db.transactionDao().getAllIncludingDeleted().size)
    }

    @Test fun openOverlayQueuesInOrderAndSkipsAlreadyResolved() = replay { _, repo ->
        val first = requireNotNull(repo.enqueue(signal("one")))
        val close = kotlinx.coroutines.CompletableDeferred<Unit>()
        val visible = mutableListOf<Long>()
        coroutineScope {
            val started = kotlinx.coroutines.CompletableDeferred<Unit>()
            val firstJob = async {
                repo.present(first.id) { visible += it.id; started.complete(Unit); close.await() }
            }
            started.await()
            val next = requireNotNull(repo.enqueue(signal("two")))
            val last = requireNotNull(repo.enqueue(signal("three")))
            val secondJob = async { repo.present(next.id) { visible += it.id } }
            val thirdJob = async { repo.present(last.id) { visible += it.id } }
            kotlinx.coroutines.yield()
            assertEquals(listOf(first.id), visible)
            assertEquals(3, repo.queue.first().size)
            assertTrue(repo.ignore(next.id))
            close.complete(Unit)
            awaitAll(firstJob, secondJob, thirdJob)
            assertEquals(listOf(first.id, last.id), visible)
        }
    }

    @Test fun lateEvidenceRespectsEditsAndReusedResultWindow() = replay { db, repo ->
        val gate = PaymentEventGate()
        val window = PaymentWindow(wx, 2)
        gate.evaluate(window, PaymentRoute.CHECKOUT, 1)
        val visit = requireNotNull(gate.evaluate(window, PaymentRoute.RESULT, 2).visit)
        val a = signal("flow")
        val row = requireNotNull(repo.enqueue(a))
        gate.claim(visit)
        val txId = requireNotNull(repo.confirmSilently(row.id)).transactionId
        val tx = requireNotNull(db.transactionDao().getById(txId))
        db.transactionDao().update(tx.copy(amountMinor = 2080, note = "edited"))
        gate.claim(visit, "A")
        assertNull(repo.enqueue(a.copy(reference = "A")))
        assertTrue(gate.hasReference(visit, "A"))
        assertFalse(gate.hasReference(visit, "B"))
        val b = requireNotNull(repo.enqueue(a.copy(reference = "B")))
        assertNotNull(repo.confirmSilently(b.id))
        assertNull(repo.enqueue(notice("n").copy(reference = "A")))
        assertEquals(2080L, db.transactionDao().getById(txId)?.amountMinor)
        assertEquals(2, db.transactionDao().getAllIncludingDeleted().size)
    }

    @Test fun interruptionAfterInsertRollsBackThenRetries() = replay { db, repo ->
        val row = requireNotNull(repo.enqueue(signal("retry")))
        val sql = db.openHelper.writableDatabase
        sql.execSQL("CREATE TRIGGER reject_once BEFORE UPDATE OF status ON pending_auto_records BEGIN SELECT RAISE(ABORT, 'test'); END")
        try {
            assertTrue(runCatching { repo.confirmSilently(row.id) }.isFailure)
            assertTrue(db.transactionDao().getAllIncludingDeleted().isEmpty())
            assertEquals(row.id, repo.queue.first().single().id)
        } finally { sql.execSQL("DROP TRIGGER reject_once") }
        assertNotNull(repo.confirmSilently(row.id))
        assertNull(repo.confirmSilently(row.id))
        assertEquals(1, db.transactionDao().getAllIncludingDeleted().size)
    }

    @Test fun restartDeletionAndDismissalKeepEvidence() = runBlocking {
        val file = "v62-restart.db"
        context.deleteDatabase(file)
        suspend fun withDb(block: suspend (FoldLedgerDatabase) -> Unit) {
            val db = Room.databaseBuilder(context, FoldLedgerDatabase::class.java, file).build()
            try { block(db) } finally { db.close() }
        }
        val event = signal("restart").copy(reference = "deleted")
        val ignored = notice("ignored")
        try {
            withDb { db ->
                DefaultCategorySeeder.ensureSeeded(db) { time }
                val repo = AutoAccountingRepository(db, LocalLedgerRepository(db))
                val bill = requireNotNull(repo.confirmSilently(requireNotNull(repo.enqueue(event)).id))
                val review = requireNotNull(repo.enqueue(ignored))
                assertTrue(repo.ignore(review.id))
                assertFalse(db.transactionDao().getAllIncludingDeleted().single().isDeleted)
                assertEquals(1, db.transactionDao().softDelete(bill.transactionId, time))
                assertEquals("已删除", repo.comparison(review)?.state)
            }
            withDb { db ->
                val repo = AutoAccountingRepository(db, LocalLedgerRepository(db))
                assertNull(repo.enqueue(event.copy(sessionKey = "reconnected")))
                assertNull(repo.enqueue(ignored))
                assertTrue(repo.queue.first().isEmpty())
                assertTrue(db.transactionDao().getAllIncludingDeleted().single().isDeleted)
            }
        } finally { context.deleteDatabase(file) }
    }

    @Test fun refundProcessingCancellationAndHistoryAreNotExpenses() = replay { db, repo ->
        for (state in listOf("支付失败","已取消","支付处理中","退款成功","账单详情")) {
            val fields = PaymentNodeAdapter.fromText(listOf(state, "¥19.80", "完成"))
            assertNull(PaymentDirectRules.match(wx, fields, time, ZoneId.systemDefault(), "session", null, true))
            val n = Notification().apply {
                `when` = time
                extras.putCharSequence(Notification.EXTRA_TITLE, "微信支付")
                extras.putCharSequence(Notification.EXTRA_TEXT, "$state ¥19.80")
            }
            assertNull(PaymentNoticeParser.read(wx,n,time,time,time,true).amountMinor)
        }
        assertNull(BankNoticeParser.parse("cmb.pb","消费提醒","扣款处理中19.80元。"))
        assertNull(repo.enqueue(signal("refund").copy(detectedType = TransactionType.INCOME)))
        assertTrue(db.pendingAutoRecordDao().getAllOnce().isEmpty())
    }
}
