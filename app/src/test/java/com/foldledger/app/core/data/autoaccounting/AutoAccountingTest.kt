package com.foldledger.app.core.data.autoaccounting

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.model.PendingAutoRecordStatus
import com.foldledger.app.core.model.TransactionType
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AutoAccountingTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val now = Instant.parse("2026-12-08T07:00:00Z").toEpochMilli()
    private val zone = ZoneId.of("Asia/Shanghai")

    @Test fun capturedReceiptRequiresCleanStateExactAmountRecentTimeAndIdentity() {
        val source = PaymentSource.WECHAT
        val receipt = listOf("支付成功", "原价：30.00", "实付金额", "¥26.00", "商户：松岚咖啡",
            "交易单号：SYNTHETIC-1002", "支付时间：2026-12-08 14:59:56")
        fun parse(lines: List<String>) = PaymentReceiptRules.match(source, PaymentNodeAdapter.fromText(lines), now, zone)
        assertEquals(2600L, parse(receipt)?.amountMinor)
        assertEquals("松岚咖啡", parse(receipt)?.merchant)
        assertNull(parse(receipt + "支付密码"))
        assertNull(parse(receipt + "交易详情"))
        assertNull(parse(receipt + "实付金额：¥27.00"))
        assertNull(parse(receipt.filterNot { it.startsWith("交易单号") }))
        assertNull(parse(receipt.filterNot { it.startsWith("支付时间") }))
        assertNull(parse(receipt.map { it.replace("14:59:56", "14:47:56") }))
        assertFalse(PaymentNodeAdapter.isPaymentRoute(source, "com.tencent.mm.ui.LauncherUI"))
        assertFalse(PaymentNodeAdapter.isPaymentRoute(source, "com.tencent.mm.plugin.wallet.PayResultHistory"))
        assertTrue(PaymentNodeAdapter.isPaymentRoute(source, "com.tencent.mm.plugin.wallet.SyntheticPayResultUI"))
        assertTrue(PaymentNodeAdapter.isPaymentRoute(PaymentSource.ALIPAY, "com.alipay.mobile.cashier.SyntheticResultActivity"))
    }

    @Test fun replayThirtyExistingCasesThroughMatcherAndQueue() = runBlocking {
        val file = listOf(File("../docs/m6.1a/fixtures/payment-pages.json"), File("docs/m6.1a/fixtures/payment-pages.json")).first { it.isFile }
        val document = JSONObject(file.readText())
        val cases = document.getJSONArray("cases").objects()
        assertEquals(30, cases.size)
        for (case in cases) {
            Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java).build().withDb { db ->
                val repo = AutoAccountingRepository(db, LocalLedgerRepository(db)) { now }
                val setup = case.getJSONObject("setup")
                val expected = case.getJSONObject("expected")
                val allowed = (setup.optJSONArray("enabledPackages")
                    ?: document.getJSONObject("defaults").getJSONArray("enabledPackages")).strings()
                setup.optJSONArray("persisted")?.objects()?.forEach {
                    db.pendingAutoRecordDao().insert(PendingAutoRecordEntity(
                        sourcePackage = PaymentSource.WECHAT.packageName,
                        ruleId = "synthetic-replay", detectedType = TransactionType.EXPENSE, amountMinor = 2600,
                        dedupKey = PaymentReceiptRules.identityKey(PaymentSource.WECHAT, "id:${it.getString("id")}"),
                        detectedAtEpochMs = now, updatedAtEpochMs = now,
                        status = PendingAutoRecordStatus.valueOf(it.getString("status"))
                    ))
                }
                if (setup.has("history")) {
                    val parent = db.categoryDao().insert(category("餐饮"))
                    val child = db.categoryDao().insert(category("咖啡", parent))
                    val seed = signal("learn-case")
                    assertTrue(repo.submitSignal(seed))
                    val seedId = db.pendingAutoRecordDao().getAllOnce().single().id
                    assertTrue(repo.confirm(seedId, PaymentDraft("自定义备注", parent, child)))
                }
                val amounts = mutableListOf<Long>()
                for (event in case.getJSONArray("events").objects()) {
                    if (!setup.optBoolean("enabled", true) || event.optString("channel") != "accessibility" ||
                        event.optString("window") != "receipt" || event.optBoolean("blockedWindow")) continue
                    val pkg = event.optString("package")
                    if (pkg !in allowed) continue
                    val source = PaymentSource.fromPackage(pkg) ?: continue
                    val nodes = event.getJSONArray("nodes").objects()
                    fun field(name: String) = nodes.filter {
                        it.optString("field") == name && it.optString("role") == "value"
                    }.map { it.getString("text") }
                    val session = if (event.optBoolean("liveTransition")) event.optString("session").takeUnless {
                        it.isBlank() || it == "null"
                    } else null
                    val signal = PaymentReceiptRules.match(
                        source, ReceiptFields(
                            statuses = nodes.filter { it.optString("role") == "status" }.map { it.getString("text") },
                            amounts = field("amount"), merchants = field("merchant"),
                            paymentIds = field("syntheticPaymentId")
                        ), now, zone, session
                    ) ?: continue
                    if (repo.submitSignal(signal)) amounts += signal.amountMinor
                }
                val target = expected.getJSONArray("newDraftAmountsMinor")
                assertEquals(case.getString("id"), (0 until target.length()).map(target::getLong), amounts)
                if (setup.has("history")) {
                    val row = db.pendingAutoRecordDao().getAllOnce().last()
                    assertNotNull(row.suggestedSubCategoryId)
                }
            }
        }
    }

    @Test fun singleWriteAndIndependentDisplayNameSurviveRestartAndIgnore() = runBlocking {
        val file = "payment-restart-test.db"
        context.deleteDatabase(file)
        fun open() = Room.databaseBuilder(context, FoldLedgerDatabase::class.java, file).build()
        val first = signal("a")
        val second = signal("b")
        var firstId = 0L
        var parent = 0L
        try {
            open().withDb { db ->
                parent = db.categoryDao().insert(category("餐饮"))
                val repo = AutoAccountingRepository(db, LocalLedgerRepository(db)) { now }
                val insertions = coroutineScope { List(4) { async { repo.submitSignal(first) } }.awaitAll() }
                assertEquals(1, insertions.count { it })
                firstId = db.pendingAutoRecordDao().getAllOnce().single().id
                val original = db.pendingAutoRecordDao().getById(firstId)!!
                assertEquals("松岚咖啡", PaymentDraft(original).note)
                assertEquals("旧名", PaymentDraft(original.copy(displayName = "旧名")).note)
                assertEquals("旧备注", PaymentDraft(original.copy(displayName = "旧名", suggestedNote = "旧备注")).note)
                repo.save(firstId, PaymentDraft("", parent, null))
                assertEquals("", PaymentDraft(db.pendingAutoRecordDao().getById(firstId)!!).note)
                repo.save(firstId, PaymentDraft("带走", parent, null))
            }
            open().withDb { db ->
                val repo = AutoAccountingRepository(db, LocalLedgerRepository(db)) { now + 100 }
                assertFalse(repo.submitSignal(first))
                val row = db.pendingAutoRecordDao().getById(firstId)!!
                assertEquals("松岚咖啡", row.merchant)
                val draft = PaymentDraft(row)
                assertEquals("带走", draft.note)
                val confirms = coroutineScope { List(4) { async { repo.confirm(firstId, draft) } }.awaitAll() }
                assertEquals(1, confirms.count { it })
                val tx = db.transactionDao().getAllIncludingDeleted().single()
                assertEquals(row.merchant, tx.merchant)
                assertEquals(row.merchant, JSONObject(tx.extraMetadataJson!!).getString("recognizedMerchant"))
                assertEquals("带走", tx.note)
                assertTrue(repo.submitSignal(second))
                val id = db.pendingAutoRecordDao().getAllOnce().last().id
                assertEquals(parent, db.pendingAutoRecordDao().getById(id)?.suggestedPrimaryCategoryId)
                assertTrue(repo.ignore(id))
                assertFalse(repo.submitSignal(second))
                assertFalse(repo.confirm(id, draft))
            }
        } finally { context.deleteDatabase(file) }
    }

    @Test fun inboxSnapshotSkipsEditedResolvedAndIncomingPayments() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java).build().withDb { db ->
            val repo = AutoAccountingRepository(db, LocalLedgerRepository(db)) { now }
            val dining = db.categoryDao().insert(category("餐饮"))
            val rows = (1..4).map { requireNotNull(repo.enqueue(signal("batch$it"))) }
            val extra = requireNotNull(repo.enqueue(signal("arrival")))
            assertTrue(repo.confirm(rows[0].id, PaymentDraft("已记账", dining, null)))
            repo.save(rows[1].id, PaymentDraft("新备注", dining, null))
            val ignored = repo.ignoreFromInbox(rows)
            assertEquals(rows.drop(2), ignored.rows)
            assertTrue(repo.ignoreFromInbox(rows).rows.isEmpty())
            assertEquals(2, repo.undoIgnore(ignored))
            assertEquals(0, repo.undoIgnore(ignored))
            assertEquals(rows.drop(2), repo.ignoreFromInbox(rows).rows)
            assertEquals("新备注", repo.pendingRow(rows[1].id)?.suggestedNote)
            assertEquals(extra, repo.pendingRow(extra.id))
            assertEquals(1, db.transactionDao().getAllIncludingDeleted().size)
            assertTrue(repo.ignoreFromInbox(rows.take(1)).rows.isEmpty())
            assertFalse(repo.submitSignal(signal("batch4")))
        }
    }

    @Test fun quickIgnoreDoesNotLinkOtherDraftsOrOverwriteLaterEvidence() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java).build().withDb { db ->
            val repo = AutoAccountingRepository(db, LocalLedgerRepository(db)) { now }
            val dao = db.pendingAutoRecordDao()
            val first = requireNotNull(repo.enqueue(signal("first"))).copy(amountMinor = 0)
            dao.updateEvidence(first)
            val possible = requireNotNull(repo.enqueue(signal("duplicate"))).copy(possibleId = first.id, possibleCount = 1)
            dao.updateEvidence(possible)
            val change = repo.ignoreFromInbox(listOf(possible))
            assertNull(repo.pendingRow(possible.id))
            assertEquals(first, repo.pendingRow(first.id))
            assertNull(dao.getById(possible.id)?.linkedId)
            assertEquals(1, repo.undoIgnore(change))
            assertEquals(first, repo.pendingRow(first.id))
            assertEquals(possible, repo.pendingRow(possible.id))
            assertEquals(0, repo.undoIgnore(change))
            val again = repo.ignoreFromInbox(listOf(possible))
            dao.updateEvidence(requireNotNull(dao.getById(possible.id)).copy(tradeKey = "late-evidence"))
            assertEquals(0, repo.undoIgnore(again))
            assertEquals("late-evidence", dao.getById(possible.id)?.tradeKey)
            assertTrue(db.transactionDao().getAllIncludingDeleted().isEmpty())
        }
    }

    @Test fun jdConfirmationStartsWithDiningAndRespectsSavedDraftAndSilentMode() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java).build().withDb { db ->
            val repo = AutoAccountingRepository(db, LocalLedgerRepository(db)) { now }
            val dining = db.categoryDao().insert(category("餐饮"))
            val shopping = db.categoryDao().insert(category("购物"))
            val digital = db.categoryDao().insert(category("数码", shopping))
            val all = db.categoryDao().getAllActiveOnce()
            val jd = signal("jd").copy(merchant = "京东", product = "蓝牙耳机")
            val row = requireNotNull(repo.enqueue(jd))
            assertTrue(row.prefersDining())
            assertFalse(row.copy(merchant = "淘宝").prefersDining())
            assertFalse(row.copy(detectedType = TransactionType.INCOME).prefersDining())
            val original = PaymentDraft(row)
            assertEquals(digital, original.childId)
            assertEquals(dining, original.diningDefault(all).primaryId)
            assertNull(original.diningDefault(all).childId)
            assertEquals(original, original.diningDefault(all.filter { it.id != dining }))
            repo.save(row.id, original)
            assertFalse(requireNotNull(repo.pendingRow(row.id)).prefersDining())
            assertEquals("购物", repo.confirmSilently(row.id)?.primaryName)
        }
    }

    @Test fun expenseAndClaimCommitTogetherAndCannotRepeat() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java).build().withDb { db ->
            val repo = AutoAccountingRepository(db, LocalLedgerRepository(db)) { now }
            val category = db.categoryDao().insert(category("餐饮"))
            assertTrue(repo.submitSignal(signal("expense-claim")))
            val id = db.pendingAutoRecordDao().getAllOnce().single().id
            val draft = PaymentDraft("外拍午餐", category, null)
            val claim = PaymentClaim(null, "外拍", 1L)
            assertTrue(runCatching { repo.confirm(id, draft, claim = claim.copy(categoryId = -1L)) }.isFailure)
            assertTrue(db.claimDao().projects().isEmpty())
            assertTrue(db.transactionDao().getAllIncludingDeleted().isEmpty())
            assertEquals(PendingAutoRecordStatus.PENDING, db.pendingAutoRecordDao().getById(id)?.status)
            assertTrue(repo.confirm(id, draft, claim = claim))
            assertFalse(repo.confirm(id, draft, claim = claim))
            val row = db.claimDao().claims().single()
            assertEquals(db.transactionDao().getAllIncludingDeleted().single().id, row.transactionId)
            assertEquals(db.claimDao().projects().single().id, row.projectId)
            assertEquals("外拍午餐", row.note)
            assertEquals(1L, row.categoryId)
        }
    }

    private fun signal(key: String) = ParsedPaymentSignal(
        "synthetic-test", PaymentSource.WECHAT.packageName, TransactionType.EXPENSE,
        2600, "松岚咖啡", key, now
    )
    private fun category(name: String, parent: Long? = null) = CategoryEntity(
        parentId = parent, type = TransactionType.EXPENSE, name = name, iconKey = "dining",
        colorToken = "default", sortOrder = 0, isArchived = false, isSystemDefault = false,
        createdAtEpochMs = now, updatedAtEpochMs = now
    )
    private inline fun <T> FoldLedgerDatabase.withDb(block: (FoldLedgerDatabase) -> T): T =
        try { block(this) } finally { close() }

    private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)
    private fun JSONArray.strings() = (0 until length()).map(::getString)
}
