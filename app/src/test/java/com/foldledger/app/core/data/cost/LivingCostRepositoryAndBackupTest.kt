package com.foldledger.app.core.data.cost

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.data.UserPreferencesStore
import com.foldledger.app.core.data.backup.BackupEnvelope
import com.foldledger.app.core.data.backup.BackupInspectionResult
import com.foldledger.app.core.data.backup.BackupRestoreRepository
import com.foldledger.app.core.data.backup.LivingCostBackup
import com.foldledger.app.core.data.importer.StatementImportEngine
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.CategoryCostProfileEntity
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.CostNecessity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class LivingCostRepositoryAndBackupTest {

    private class FakePreferencesStore : UserPreferencesStore {
        private val auto = MutableStateFlow(false)
        private val rail = MutableStateFlow(NavRailSide.RIGHT)
        private val oneOff = MutableStateFlow(false)
        override val isAutoAccountingEnabled: Flow<Boolean> = auto
        override val navRailSide: Flow<NavRailSide> = rail
        override val livingCostIncludeOneOff: Flow<Boolean> = oneOff
        override suspend fun setAutoAccountingEnabled(enabled: Boolean) { auto.value = enabled }
        override suspend fun setNavRailSide(side: NavRailSide) { rail.value = side }
        override suspend fun setLivingCostIncludeOneOff(include: Boolean) { oneOff.value = include }
    }

    private lateinit var sourceDb: FoldLedgerDatabase
    private lateinit var targetDb: FoldLedgerDatabase
    private lateinit var sourcePrefs: FakePreferencesStore
    private lateinit var targetPrefs: FakePreferencesStore

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        sourceDb = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(FoldLedgerDatabase.ForeignKeyEnableCallback)
            .build()
        targetDb = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(FoldLedgerDatabase.ForeignKeyEnableCallback)
            .build()
        sourcePrefs = FakePreferencesStore()
        targetPrefs = FakePreferencesStore()
    }

    @After
    fun tearDown() {
        sourceDb.close()
        targetDb.close()
    }

    @Test
    fun repositoryMutations_persistInRoomAndBackupRoundTripsV5() = runTest {
        val today = LocalDate.of(2026, 12, 7)
        val zone = ZoneOffset.UTC
        val repo = LivingCostRepository(sourceDb, sourcePrefs)
        val now = today.atTime(12, 0).toInstant(zone).toEpochMilli()

        val diningId = sourceDb.categoryDao().insert(
            CategoryEntity(type = TransactionType.EXPENSE, name = "餐饮", iconKey = "dining", colorToken = "default", sortOrder = 1, createdAtEpochMs = now, updatedAtEpochMs = now)
        )
        val homeId = sourceDb.categoryDao().insert(
            CategoryEntity(type = TransactionType.EXPENSE, name = "居住", iconKey = "home", colorToken = "default", sortOrder = 2, createdAtEpochMs = now, updatedAtEpochMs = now)
        )
        val bigTxId = sourceDb.transactionDao().insert(
            TransactionEntity(type = TransactionType.EXPENSE, amountMinor = 150_000L, occurredAtEpochMs = now, primaryCategoryId = diningId, note = "聚餐大单", createdAtEpochMs = now, updatedAtEpochMs = now)
        )
        for (i in 1..15) {
            val ms = today.minusDays(i.toLong()).atTime(12, 0).toInstant(zone).toEpochMilli()
            sourceDb.transactionDao().insert(
                TransactionEntity(type = TransactionType.EXPENSE, amountMinor = 2_500L, occurredAtEpochMs = ms, primaryCategoryId = diningId, note = "工作餐$i", createdAtEpochMs = ms, updatedAtEpochMs = ms)
            )
        }

        // 1. 持久化分类必要属性、固定分类属性、单笔大额覆写及全局大额开关
        repo.setCategoryNecessity(diningId, CostNecessity.ESSENTIAL)
        repo.setCategoryRecurring(homeId, true)
        repo.setTransactionIncludeInLivingCost(bigTxId, true)

        val report1 = repo.observeReport(LivingCostPeriod.LAST_90_DAYS, null, null, today, zone).first()
        assertEquals(CostNecessity.ESSENTIAL, report1.categories.first { it.categoryId == diningId }.necessity)
        assertTrue(report1.oneOffItems.single().included)

        // 全局开关切换应统一清理单笔覆写并持久化
        repo.setIncludeAllOneOff(false)
        assertFalse(sourcePrefs.livingCostIncludeOneOff.first())
        val report2 = repo.observeReport(LivingCostPeriod.LAST_90_DAYS, null, null, today, zone).first()
        assertFalse(report2.oneOffItems.single().included)

        // 再设为 true 验证 v5 备份完整往返
        repo.setIncludeAllOneOff(true)
        repo.setTransactionNecessity(bigTxId, CostNecessity.DISCRETIONARY)

        val backupRepoSrc = BackupRestoreRepository(sourceDb, sourcePrefs)
        val backupRepoDst = BackupRestoreRepository(targetDb, targetPrefs)
        val bytes = backupRepoSrc.createBackupBytes("0.1.0-m6.1")
        val inspection = backupRepoDst.inspectBackup(bytes)
        assertTrue(inspection is BackupInspectionResult.Valid)
        assertEquals(BackupEnvelope.CURRENT_DB_SCHEMA_VERSION, (inspection as BackupInspectionResult.Valid).preview.dbSchemaVersion)

        backupRepoDst.restoreFromBackup(bytes)
        assertTrue(targetPrefs.livingCostIncludeOneOff.first())
        assertEquals(2, targetDb.costInsightDao().getCategoryCostProfilesOnce().size)
        assertEquals(1, targetDb.costInsightDao().getTransactionCostTagsOnce().size)
        val targetReport = LivingCostRepository(targetDb, targetPrefs)
            .observeReport(LivingCostPeriod.LAST_90_DAYS, null, null, today, zone).first()
        assertEquals(CostNecessity.ESSENTIAL, targetReport.categories.first { it.categoryId == diningId }.necessity)
        assertTrue(targetReport.oneOffItems.single().included)
    }

    @OptIn(ExperimentalSerializationApi::class)
    @Test
    fun atomicCycling_invalidBackupRejection_andV4Compatibility() = runTest {
        val today = LocalDate.of(2026, 12, 7)
        val zone = ZoneOffset.UTC
        val repo = LivingCostRepository(sourceDb, sourcePrefs)
        val now = today.atTime(12, 0).toInstant(zone).toEpochMilli()

        val catId = sourceDb.categoryDao().insert(
            CategoryEntity(type = TransactionType.EXPENSE, name = "交通", iconKey = "transport", colorToken = "default", sortOrder = 1, createdAtEpochMs = now, updatedAtEpochMs = now)
        )
        val txId = sourceDb.transactionDao().insert(
            TransactionEntity(type = TransactionType.EXPENSE, amountMinor = 4_200L, occurredAtEpochMs = now, primaryCategoryId = catId, note = "地铁", createdAtEpochMs = now, updatedAtEpochMs = now)
        )

        // 1. 原子循环：UNCLASSIFIED -> ESSENTIAL -> DISCRETIONARY -> UNCLASSIFIED
        repo.cycleCategoryNecessity(catId)
        assertEquals(CostNecessity.ESSENTIAL.name, sourceDb.costInsightDao().getCategoryCostProfile(catId)?.necessity)
        repo.cycleCategoryNecessity(catId)
        assertEquals(CostNecessity.DISCRETIONARY.name, sourceDb.costInsightDao().getCategoryCostProfile(catId)?.necessity)
        repo.cycleCategoryNecessity(catId)
        assertEquals(CostNecessity.UNCLASSIFIED.name, sourceDb.costInsightDao().getCategoryCostProfile(catId)?.necessity)

        repo.cycleTransactionNecessity(txId, CostNecessity.UNCLASSIFIED)
        assertEquals(CostNecessity.ESSENTIAL.name, sourceDb.costInsightDao().getTransactionCostTag(txId)?.necessityOverride)
        repo.cycleTransactionNecessity(txId, CostNecessity.ESSENTIAL)
        assertEquals(CostNecessity.DISCRETIONARY.name, sourceDb.costInsightDao().getTransactionCostTag(txId)?.necessityOverride)
        repo.cycleTransactionNecessity(txId, CostNecessity.DISCRETIONARY)
        assertEquals(CostNecessity.UNCLASSIFIED.name, sourceDb.costInsightDao().getTransactionCostTag(txId)?.necessityOverride)

        // 2. 检验非法枚举值的备份被 inspectBackup 拒绝
        val backupRepoSrc = BackupRestoreRepository(sourceDb, sourcePrefs)
        val backupRepoDst = BackupRestoreRepository(targetDb, targetPrefs)
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val validBytes = backupRepoSrc.createBackupBytes("0.1.0-m6.1")
        val env = GZIPInputStream(ByteArrayInputStream(validBytes)).use { gzip ->
            json.decodeFromStream<BackupEnvelope>(gzip)
        }

        fun repackage(modified: BackupEnvelope): ByteArray {
            val digest = MessageDigest.getInstance("SHA-256")
            json.encodeToStream(modified.payload, object : OutputStream() {
                override fun write(b: Int) = digest.update(b.toByte())
                override fun write(b: ByteArray, off: Int, len: Int) = digest.update(b, off, len)
            })
            val sha = StatementImportEngine.bytesToHex(digest.digest())
            return ByteArrayOutputStream().use { baos ->
                GZIPOutputStream(baos).use { gzip ->
                    json.encodeToStream(modified.copy(payloadSha256 = sha), gzip)
                }
                baos.toByteArray()
            }
        }

        val bogusExt = env.payload.extensions.toMutableMap().apply {
            put(
                LivingCostBackup.KEY,
                json.encodeToString(
                    LivingCostBackup(
                        categoryProfiles = listOf(
                            CategoryCostProfileEntity(
                                categoryId = catId,
                                necessity = "BOGUS_NECESSITY",
                                defaultRecurring = false,
                                updatedAtEpochMs = now
                            )
                        )
                    )
                )
            )
        }
        val invalidResult = backupRepoDst.inspectBackup(repackage(env.copy(payload = env.payload.copy(extensions = bogusExt))))
        assertTrue(invalidResult is BackupInspectionResult.Invalid)

        // 3. 模拟 v4（不含 LivingCostBackup.KEY，dbSchemaVersion=4）兼容恢复
        targetPrefs.setLivingCostIncludeOneOff(true)
        val v4Ext = env.payload.extensions.toMutableMap().apply { remove(LivingCostBackup.KEY) }
        val v4Bytes = repackage(env.copy(dbSchemaVersion = 4, payload = env.payload.copy(extensions = v4Ext)))
        val v4Inspect = backupRepoDst.inspectBackup(v4Bytes)
        assertTrue(v4Inspect is BackupInspectionResult.Valid)
        backupRepoDst.restoreFromBackup(v4Bytes)
        assertFalse(targetPrefs.livingCostIncludeOneOff.first())
        assertTrue(targetDb.costInsightDao().getCategoryCostProfilesOnce().isEmpty())
    }
}
