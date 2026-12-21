package com.foldledger.app.core.data.subscriptions

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.data.UserPreferencesStore
import com.foldledger.app.core.data.backup.BackupInspectionResult
import com.foldledger.app.core.data.backup.BackupRestoreRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.dao.SubscriptionPayment
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.model.TransactionType
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.data.backup.CsvBillExporter
import com.foldledger.app.core.data.importer.ImportExecutionPlan
import com.foldledger.app.core.data.importer.ImportExecutionRepository
import com.foldledger.app.core.data.importer.DuplicateAction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SubscriptionRepositoryTest {
    private val zone = ZoneOffset.UTC
    private val currentDate = LocalDate.parse("2024-01-31")
    private lateinit var db: FoldLedgerDatabase
    private lateinit var ledger: LocalLedgerRepository
    private lateinit var repository: SubscriptionRepository
    private var category: Long = 0

    @Before
    fun initialize() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), FoldLedgerDatabase::class.java)
            .addCallback(FoldLedgerDatabase.ForeignKeyEnableCallback).build()
        ledger = LocalLedgerRepository(db, zoneIdProvider = { zone })
        ledger.ensureDefaultCategoriesSeeded()
        category = ledger.observePrimaryCategories(TransactionType.EXPENSE).first().first().id
        repository = SubscriptionRepository(db, ledger)
    }

    @After fun close() { db.close() }

    @Test
    fun groupedDisplayEditedPaymentSurvivesCsvRoundTrip() = runTest {
        val original = 123450L
        assertEquals("¥1,234.50", MoneyFormatter.formatDisplay(original))
        assertEquals("-¥1,234.50", MoneyFormatter.formatDisplay(-original))
        val edit = MoneyFormatter.formatEdit(original)
        assertEquals("1234.50", edit)
        val id = repository.save(subscription().copy(expectedMinor = requireNotNull(MoneyFormatter.parseYuanToMinorOrNull(edit))))
        val saved = requireNotNull(db.subscriptionDao().get(id))
        repository.save(saved.copy(name = "测试续费"), saved.nextDueDay)
        val prefill = MoneyFormatter.formatEdit(saved.expectedMinor)
        repository.renew(request(id).copy(amountMinor = requireNotNull(MoneyFormatter.parseYuanToMinorOrNull(prefill))), zone)
        val bills = db.transactionDao().getAllIncludingDeleted()
        assertEquals(original, bills.single().amountMinor)
        val csv = CsvBillExporter.exportToCsvBytes(bills, db.categoryDao().getAllOnce().associateBy { it.id }, zone)
        assertTrue(csv.toString(Charsets.UTF_8).contains(",1234.50,"))
        val importer = ImportExecutionRepository(db)
        val thirdParty = "日期,时间,类型,金额\n2024-01-27,2024-01-27 19:42:08,支出,12.34".toByteArray()
        val timestamp = importer.analyzeBytes(thirdParty, "third-party.csv", zoneId = zone).candidates.single()
        assertEquals(Instant.parse("2024-01-27T19:42:08Z").toEpochMilli(), timestamp.occurredAtEpochMs)
        val analysis = importer.analyzeBytes(csv, "roundtrip.csv", zoneId = zone)
        assertEquals(original, analysis.candidates.single().amountMinor)
        importer.commitImport(ImportExecutionPlan(analysis,
            analysis.categoryMappings.associate { it.key to it.recommendedDecision },
            analysis.candidates.associate { it.rowIndex to DuplicateAction.KEEP }))
        assertEquals(listOf(original, original), db.transactionDao().getAllIncludingDeleted().map { it.amountMinor })
    }

    @Test
    fun monthEndLeapAndLateRenewalRecoverTheOriginalAnchor() {
        val jan = LocalDate.parse("2024-01-31")
        val feb = SubscriptionCycle.MONTH.advance(jan, 31, null)
        assertEquals(LocalDate.parse("2024-02-29"), feb)
        assertEquals(LocalDate.parse("2024-03-31"), SubscriptionCycle.MONTH.advance(feb, 31, null))
        assertEquals(LocalDate.parse("2025-02-28"), SubscriptionCycle.YEAR.advance(feb, 29, null))
        assertEquals(LocalDate.parse("2024-05-31"), subscription().defaultNextDate(LocalDate.parse("2024-05-02")))
        assertEquals(LocalDate.parse("2024-02-29"), subscription().defaultNextDate(LocalDate.parse("2024-01-20")))
        assertEquals(jan.plusDays(17), SubscriptionCycle.CUSTOM.advance(jan, 31, 17))
    }

    @Test
    fun concurrentRenewalRecordsOneExpenseAndRetainsOriginalExpectedPrice() = runTest {
        val id = repository.save(subscription())
        val request = request(id).copy(updateExpectedPrice = true)
        val pair = coroutineScope {
            val first = async { repository.renew(request, zone) }
            val second = async { repository.renew(request, zone) }
            first.await() to second.await()
        }
        assertEquals(pair.first, pair.second)
        val txs = db.transactionDao().getAllIncludingDeleted()
        assertEquals(1, txs.size)
        assertEquals(25500L, txs.single().amountMinor)
        val events = db.subscriptionDao().renewals()
        assertEquals(1, events.size)
        assertEquals(19900L, events.single().expectedMinor)
        assertEquals(25500L, events.single().paidMinor)
        val saved = db.subscriptionDao().get(id)!!
        assertEquals(25500L, saved.expectedMinor)
        assertEquals(LocalDate.parse("2024-02-29"), saved.dueDate)
        assertTrue(runCatching { repository.skip(id, currentDate) }.isFailure)
    }

    @Test
    fun linkingExistingAndCreatingFromBillNeverDuplicateOrEraseLedgerEntries() = runTest {
        val id = repository.save(subscription())
        val tx = ledger.recordTransaction(TransactionType.EXPENSE, 21000, category, null, "Gemini",
            currentDate.atStartOfDay(zone).toInstant().toEpochMilli())
        val renewal = repository.renew(request(id).copy(linkTransactionId = tx), zone)
        assertEquals(tx, renewal.transactionId)
        val next = repository.save(subscription().copy(name = "Other"))
        assertTrue(runCatching { repository.renew(request(next).copy(linkTransactionId = tx), zone) }.isFailure)
        assertEquals(tx, db.transactionDao().getAllIncludingDeleted().single().id)
        repository.delete(id)
        assertNotNull(db.transactionDao().getById(tx))

        val first = repository.save(subscription().copy(nextDueDay = currentDate.plusMonths(1).toEpochDay()),
            firstPaymentId = tx, zone = zone)
        assertEquals(1, db.transactionDao().getAllIncludingDeleted().size)
        val history = db.subscriptionDao().observeRenewals(first).first().single()
        assertEquals(tx, history.transactionId)
        assertEquals(21000L, history.paidMinor)
    }

    @Test
    fun skipsWithoutPaymentAndValidatesBeforeWriting() = runTest {
        val id = repository.save(subscription())
        val invalid = request(id).copy(nextDue = currentDate.minusDays(1))
        assertTrue(runCatching { repository.renew(invalid, zone) }.isFailure)
        assertTrue(db.transactionDao().getAllIncludingDeleted().isEmpty())
        val skipped = repository.skip(id, currentDate)
        assertTrue(skipped.skipped)
        assertEquals(skipped, repository.skip(id, currentDate))
        assertEquals(LocalDate.parse("2024-02-29"), db.subscriptionDao().get(id)!!.dueDate)
        assertTrue(db.transactionDao().getAllIncludingDeleted().isEmpty())
        assertTrue(runCatching { repository.renew(request(id), zone) }.isFailure)
    }

    @Test
    fun expectedAndPaidCostsKeepSeparateBoundaries() {
        val today = LocalDate.parse("2024-02-02")
        val annual = subscription().copy(cycle = "YEAR", expectedMinor = 12000, nextDueDay = today.plusDays(10).toEpochDay())
        val monthly = subscription().copy(expectedMinor = 999, nextDueDay = today.plusDays(1).toEpochDay())
        val paused = monthly.copy(status = "PAUSED")
        val future = SubscriptionPayment(today.plusDays(1).toEpochDay(), 99999)
        val paid = SubscriptionPayment(today.toEpochDay(), 3500)
        val costs = computeSubscriptionCosts(listOf(annual, monthly, paused), listOf(future, paid), today)
        assertEquals(2, costs.activeCount)
        assertEquals(1999L, costs.monthlyEquivalentMinor)
        assertEquals(23988L, costs.expectedAnnualMinor)
        assertEquals(3500L, costs.paidThisMonthMinor)
        assertEquals(3500L, costs.paidThisYearMinor)
        assertEquals(12999L, costs.expectedNext30DaysMinor)
    }

    @Test
    fun remindersRespectUpcomingDaysLocalTimePauseAndCancellation() {
        val row = subscription().copy(reminderDays = "3,1,0", reminderMinute = 9 * 60 + 30)
        val shanghai = ZoneId.of("Asia/Shanghai")
        val now = Instant.parse("2024-01-28T01:30:00Z")
        val schedule = reminderCandidates(listOf(row, row.copy(status = "PAUSED"), row.copy(status = "STOPPED")), now, shanghai)
        assertEquals(listOf(3, 1, 0), schedule.map { it.lead })
        assertEquals(now, schedule.first().at)
        assertEquals(3, schedule.map { it.key }.toSet().size)
        assertTrue(reminderCandidates(listOf(row), Instant.parse("2024-02-01T00:00:00Z"), shanghai).isEmpty())
        assertEquals(listOf(3, 1, 0), parseReminderDays(" 3，0,1,3 "))
    }

    @Test
    fun backupRestoresSubscriptionRecordsAndAcceptsUnextendedV2Payload() = runTest {
        val id = repository.save(subscription())
        repository.renew(request(id), zone)
        val backup = BackupRestoreRepository(db, TestPreferences())
        val bytes = backup.createBackupBytes()
        repository.delete(id)
        backup.restoreFromBackup(bytes)
        val restored = db.subscriptionDao().get(id)!!
        assertEquals("3,1", restored.reminderDays)
        assertEquals(540, restored.reminderMinute)
        assertEquals(1, db.subscriptionDao().renewals().size)

        val inspected = backup.inspectBackup(bytes) as BackupInspectionResult.Valid
        val old = inspected.envelope.payload.copy(extensions = emptyMap())
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val checksum = MessageDigest.getInstance("SHA-256").digest(json.encodeToString(old).toByteArray())
            .joinToString("") { "%02x".format(it) }
        val legacy = inspected.envelope.copy(dbSchemaVersion = 2, payload = old, payloadSha256 = checksum)
        val oldBytes = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(json.encodeToString(legacy).toByteArray()) }
        }.toByteArray()
        assertTrue(backup.inspectBackup(oldBytes) is BackupInspectionResult.Valid)
        backup.restoreFromBackup(oldBytes)
        assertTrue(db.subscriptionDao().subscriptions().isEmpty())
        assertEquals(1, db.transactionDao().getAllIncludingDeleted().size)
    }

    private fun request(id: Long) = RenewalRequest(id, currentDate, 25500, currentDate.minusDays(4),
        null, category, null, "续费")

    private fun subscription() = SubscriptionEntity(name = "Gemini", iconKey = "gemini_3d", themeKey = "blue",
        expectedMinor = 19900, primaryCategoryId = category, subCategoryId = null,
        startDay = currentDate.minusMonths(1).toEpochDay(), nextDueDay = currentDate.toEpochDay(), anchorDay = 31,
        cycle = "MONTH", customDays = null, autoRenew = false, reminderDays = "3,1", reminderMinute = 540,
        note = "", status = "ACTIVE")

    private class TestPreferences : UserPreferencesStore {
        override val navRailSide = MutableStateFlow(NavRailSide.RIGHT)
        override val isAutoAccountingEnabled = MutableStateFlow(false)
        override suspend fun setNavRailSide(side: NavRailSide) { navRailSide.value = side }
        override suspend fun setAutoAccountingEnabled(enabled: Boolean) { isAutoAccountingEnabled.value = enabled }
    }
}
