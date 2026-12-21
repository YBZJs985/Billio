package com.foldledger.app.core.data.subscriptions

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.data.UserPreferencesStore
import com.foldledger.app.core.data.backup.BackupEnvelope
import com.foldledger.app.core.data.backup.BackupInspectionResult
import com.foldledger.app.core.data.backup.BackupRestoreRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.SubscriptionIconSource
import com.foldledger.app.core.model.TransactionType
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SubscriptionR4BDataTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.parse("2025-12-07")
    private lateinit var context: Context
    private lateinit var db: FoldLedgerDatabase
    private lateinit var ledger: LocalLedgerRepository
    private lateinit var imageStore: SubscriptionCustomImageStore
    private lateinit var repository: SubscriptionRepository
    private lateinit var brandRegistry: SubscriptionBrandRegistry
    private var categoryId: Long = 0

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
            .addCallback(FoldLedgerDatabase.ForeignKeyEnableCallback)
            .allowMainThreadQueries()
            .build()
        ledger = LocalLedgerRepository(db, zoneIdProvider = { zone })
        ledger.ensureDefaultCategoriesSeeded()
        categoryId = ledger.observePrimaryCategories(TransactionType.EXPENSE).first().first().id
        imageStore = SubscriptionCustomImageStore(context)
        imageStore.pruneUnused(emptySet())
        repository = SubscriptionRepository(db, ledger, imageStore)
        brandRegistry = SubscriptionBrandRegistry(context)
    }

    @After
    fun tearDown() {
        imageStore.pruneUnused(emptySet())
        db.close()
    }

    @Test
    fun brandRegistryHas100PlusTemplatesRespectsLicenseAndSupportsAliases() {
        assertTrue(brandRegistry.brands.size >= 100)
        assertEquals(brandRegistry.brands.size, brandRegistry.brands.map { it.id }.toSet().size)

        val approved = brandRegistry.brands.filter { it.approvedAssetPath != null }
        assertEquals(setOf("windsurf", "openrouter", "elevenlabs", "huggingface", "manus", "v0"), approved.map { it.id }.toSet())
        approved.forEach { item ->
            context.assets.open(requireNotNull(item.approvedAssetPath)).use { stream ->
                assertTrue(stream.readBytes().isNotEmpty())
            }
        }

        assertTrue(brandRegistry.search("b站").any { it.id == "bilibili" })
        assertTrue(brandRegistry.search("ds").any { it.id == "deepseek" })
        assertTrue(brandRegistry.search("mj").any { it.id == "midjourney" })
        assertTrue(brandRegistry.search("88").any { it.id == "vip88" })
        assertTrue(brandRegistry.search("wps").any { it.id == "wps" })
        assertTrue(brandRegistry.search("jm").any { it.id == "jimeng" })
    }

    @Test
    fun brandUsagePinningMultiSubAndHistoryPriceSuggestionsWork() = runTest {
        assertNull(repository.suggestedAmountMinorForBrand("deepseek"))

        val s1 = SubscriptionEntity(
            name = "ChatGPT 个人",
            iconKey = "ai_agent",
            themeKey = "sand",
            expectedMinor = 14500L,
            primaryCategoryId = categoryId,
            subCategoryId = null,
            startDay = today.minusDays(30).toEpochDay(),
            nextDueDay = today.toEpochDay(),
            anchorDay = today.dayOfMonth,
            cycle = SubscriptionCycle.MONTH.name,
            customDays = null,
            autoRenew = true,
            reminderDays = "3,1,0",
            reminderMinute = 540,
            note = "",
            status = SubscriptionStatus.ACTIVE.name,
            iconSourceType = SubscriptionIconSource.BRAND.name,
            brandId = "openai"
        )
        val id1 = repository.save(s1, nowEpochMs = 1000L)
        repository.renew(
            RenewalRequest(
                subscriptionId = id1,
                expectedDue = today,
                amountMinor = 14800L,
                paidOn = today,
                nextDue = today.plusMonths(1),
                primaryCategoryId = categoryId,
                subCategoryId = null,
                note = "实付涨价"
            ),
            zone = zone
        )
        assertEquals(14800L, repository.suggestedAmountMinorForBrand("openai"))

        val s2 = s1.copy(
            name = "ChatGPT 工作账号",
            notificationKey = java.util.UUID.randomUUID().toString(),
            nextDueDay = today.plusDays(15).toEpochDay()
        )
        repository.save(s2, nowEpochMs = 2000L)
        assertEquals(2, db.subscriptionDao().subscriptions().count { it.brandId == "openai" })

        repository.toggleBrandPin("cursor", nowEpochMs = 3000L)
        val frequent = brandRegistry.sortFrequent(repository.brandUsage.first())
        assertEquals("cursor", frequent.first().id)
        assertEquals("openai", frequent[1].id)
    }

    @Test
    fun customImageStoreCropsDeduplicatesAndProtectsSharedImagesOnDelete() = runTest {
        val raw = Bitmap.createBitmap(240, 120, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.argb(180, 255, 210, 30))
        }
        val imgId = imageStore.saveCroppedBitmap(
            raw,
            SubscriptionCustomImageStore.CropTransform(scale = 1.2f, paddingFraction = 0.1f, bgArgb = Color.WHITE)
        )
        assertTrue(imageStore.isValidId(imgId))
        val loaded = requireNotNull(imageStore.loadBitmap(imgId))
        assertEquals(192, loaded.width)
        assertEquals(192, loaded.height)

        val imgIdSame = imageStore.saveCroppedBitmap(
            raw,
            SubscriptionCustomImageStore.CropTransform(scale = 1.2f, paddingFraction = 0.1f, bgArgb = Color.WHITE)
        )
        assertEquals(imgId, imgIdSame)

        val base = SubscriptionEntity(
            name = "共享图标A",
            iconKey = "other",
            themeKey = "gray",
            expectedMinor = 1000L,
            primaryCategoryId = categoryId,
            subCategoryId = null,
            startDay = today.toEpochDay(),
            nextDueDay = today.plusMonths(1).toEpochDay(),
            anchorDay = today.dayOfMonth,
            cycle = SubscriptionCycle.MONTH.name,
            customDays = null,
            autoRenew = false,
            reminderDays = "1",
            reminderMinute = 540,
            note = "",
            status = SubscriptionStatus.ACTIVE.name,
            iconSourceType = SubscriptionIconSource.CUSTOM_IMAGE.name,
            customImageId = imgId
        )
        val idA = repository.save(base)
        val idB = repository.save(
            base.copy(
                name = "共享图标B",
                notificationKey = java.util.UUID.randomUUID().toString()
            )
        )

        repository.delete(idA)
        assertTrue(imgId in imageStore.listStoredIds())
        assertNotNull(imageStore.loadBitmap(imgId))

        repository.delete(idB)
        assertFalse(imgId in imageStore.listStoredIds())
    }

    @Test
    fun backupAndRestorePreservesCustomImagesAndBrandUsage() = runTest {
        val prefs = object : UserPreferencesStore {
            override val isAutoAccountingEnabled = MutableStateFlow(false)
            override val navRailSide = MutableStateFlow(NavRailSide.RIGHT)
            override suspend fun setAutoAccountingEnabled(enabled: Boolean) { isAutoAccountingEnabled.value = enabled }
            override suspend fun setNavRailSide(side: NavRailSide) { navRailSide.value = side }
        }
        val backupRepo = BackupRestoreRepository(db, prefs, imageStore)

        val src = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(32, 160, 120))
        }
        val imgId = imageStore.saveCroppedBitmap(src)
        repository.toggleBrandPin("deepseek", nowEpochMs = 5000L)
        repository.save(
            SubscriptionEntity(
                name = "自定义图服务",
                iconKey = "membership",
                themeKey = "sand",
                expectedMinor = 2900L,
                primaryCategoryId = categoryId,
                subCategoryId = null,
                startDay = today.toEpochDay(),
                nextDueDay = today.plusDays(10).toEpochDay(),
                anchorDay = today.dayOfMonth,
                cycle = SubscriptionCycle.MONTH.name,
                customDays = null,
                autoRenew = true,
                reminderDays = "3,0",
                reminderMinute = 540,
                note = "含图备份测试",
                status = SubscriptionStatus.ACTIVE.name,
                iconSourceType = SubscriptionIconSource.CUSTOM_IMAGE.name,
                customImageId = imgId
            )
        )

        val use = com.foldledger.app.core.database.entity.SubscriptionUsageNote(db.subscriptionDao().subscriptions().single().id,
            count = 2, days = 30, low = false)
        SubscriptionRadarRepository(db).saveUsage(use)
        val bytes = backupRepo.createBackupBytes("0.1.0-test")
        val inspection = backupRepo.inspectBackup(bytes)
        assertTrue(inspection is BackupInspectionResult.Valid)
        assertEquals(BackupEnvelope.CURRENT_DB_SCHEMA_VERSION, (inspection as BackupInspectionResult.Valid).preview.dbSchemaVersion)

        // 模拟全新安装/恢复前清空本地库与图片目录
        db.subscriptionDao().deleteAllBrandUsage()
        db.subscriptionDao().deleteAllSubscriptions()
        imageStore.pruneUnused(emptySet())
        assertTrue(imageStore.listStoredIds().isEmpty())

        backupRepo.restoreFromBackup(bytes)
        val restoredSubs = db.subscriptionDao().subscriptions()
        assertEquals(1, restoredSubs.size)
        assertEquals(imgId, restoredSubs.single().customImageId)
        assertEquals(listOf(use), db.subscriptionDao().usageNotes())
        assertTrue(imgId in imageStore.listStoredIds())
        assertNotNull(imageStore.loadBitmap(imgId))

        val restoredUsage = db.subscriptionDao().brandUsage()
        assertEquals(1, restoredUsage.size)
        assertEquals("deepseek", restoredUsage.single().brandId)
        assertTrue(restoredUsage.single().pinned)
    }
}
