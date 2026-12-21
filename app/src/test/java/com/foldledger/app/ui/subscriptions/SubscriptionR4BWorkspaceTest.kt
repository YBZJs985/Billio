package com.foldledger.app.ui.subscriptions

import android.content.Context
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.data.subscriptions.SubscriptionBrandRegistry
import com.foldledger.app.core.data.subscriptions.SubscriptionCustomImageStore
import com.foldledger.app.core.data.subscriptions.SubscriptionCycle
import com.foldledger.app.core.data.subscriptions.SubscriptionRepository
import com.foldledger.app.core.data.subscriptions.SubscriptionStatus
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.SubscriptionIconSource
import com.foldledger.app.core.designsystem.FoldLedgerLightDesignTheme
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewIconKey
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SubscriptionR4BWorkspaceTest {
    @get:Rule val compose = createComposeRule()

    private val zone = ZoneOffset.UTC
    private lateinit var context: Context
    private lateinit var db: FoldLedgerDatabase
    private lateinit var ledger: LocalLedgerRepository
    private lateinit var imageStore: SubscriptionCustomImageStore
    private lateinit var repository: SubscriptionRepository
    private lateinit var brandRegistry: SubscriptionBrandRegistry
    private lateinit var viewModel: SubscriptionViewModel
    private lateinit var categories: List<PreviewCategory>

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
            .addCallback(FoldLedgerDatabase.ForeignKeyEnableCallback)
            .allowMainThreadQueries()
            .build()
        ledger = LocalLedgerRepository(db, zoneIdProvider = { zone })
        runBlocking {
            ledger.ensureDefaultCategoriesSeeded()
            val entities = ledger.observePrimaryCategories(TransactionType.EXPENSE).first()
            categories = entities.map { cat ->
                PreviewCategory(
                    id = cat.id,
                    name = cat.name,
                    icon = PreviewIconKey.OTHER,
                    iconKeyOverride = cat.iconKey
                )
            }
        }
        imageStore = SubscriptionCustomImageStore(context)
        imageStore.pruneUnused(emptySet())
        repository = SubscriptionRepository(db, ledger, imageStore)
        brandRegistry = SubscriptionBrandRegistry(context)
        viewModel = SubscriptionViewModel(repository, brandRegistry, imageStore, SavedStateHandle())
    }

    @After
    fun tearDown() {
        imageStore.pruneUnused(emptySet())
        db.close()
    }

    @Test
    fun applyKeypadToAmount_handlesDecimalsBackspaceAndBounds() {
        assertEquals("0.", applyKeypadToAmount("", "."))
        assertEquals("1", applyKeypadToAmount("0.00", "1"))
        assertEquals("", applyKeypadToAmount("0.00", "DEL"))
        assertEquals("1.", applyKeypadToAmount("1", "."))
        assertEquals("12.34", applyKeypadToAmount("12.34", "5"))
        assertEquals("12.3", applyKeypadToAmount("12.34", "DEL"))
        assertEquals("5", applyKeypadToAmount("0", "5"))
        assertEquals("", applyKeypadToAmount("", "DEL"))
    }

    @Test
    fun workspaceFiltersDueAndPausedInDualPaneP1() {
        val today = LocalDate.now()
        runBlocking {
            val catId = categories.first().id
            repository.save(
                SubscriptionEntity(
                    name = "Claude Pro",
                    iconKey = "claude",
                    themeKey = "sand",
                    expectedMinor = 14000,
                    primaryCategoryId = catId,
                    subCategoryId = null,
                    startDay = today.minusMonths(1).toEpochDay(),
                    nextDueDay = today.minusDays(2).toEpochDay(),
                    anchorDay = today.dayOfMonth,
                    cycle = SubscriptionCycle.MONTH.name,
                    customDays = null,
                    autoRenew = true,
                    reminderDays = "3,1",
                    reminderMinute = 540,
                    note = "",
                    status = SubscriptionStatus.ACTIVE.name,
                    iconSourceType = SubscriptionIconSource.BRAND.name,
                    brandId = "claude"
                )
            )
            repository.save(
                SubscriptionEntity(
                    name = "Apple Music",
                    iconKey = "membership",
                    themeKey = "mint",
                    expectedMinor = 1100,
                    primaryCategoryId = catId,
                    subCategoryId = null,
                    startDay = today.minusMonths(2).toEpochDay(),
                    nextDueDay = today.plusDays(15).toEpochDay(),
                    anchorDay = today.dayOfMonth,
                    cycle = SubscriptionCycle.MONTH.name,
                    customDays = null,
                    autoRenew = false,
                    reminderDays = "1",
                    reminderMinute = 540,
                    note = "",
                    status = SubscriptionStatus.PAUSED.name,
                    iconSourceType = SubscriptionIconSource.BRAND.name,
                    brandId = "apple_music"
                )
            )
        }

        compose.setContent {
            FoldLedgerLightDesignTheme {
                DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(1180.dp, 836.dp))) {
                    val spec = calculateAdaptiveLayoutSpec(1180, 836)
                    SubscriptionWorkspace(
                        spec = spec,
                        clearance = LocalizedCutoutClearance(),
                        model = viewModel,
                        expenseCategories = categories,
                        notificationAvailable = true,
                        requestNotification = {}
                    )
                }
            }
        }

        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Claude Pro").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("已逾期 2 天").assertIsDisplayed()
        compose.onNodeWithText("已暂停").assertIsDisplayed()

        compose.onNodeWithTag("subscription_filter_PAUSED").performClick()
        compose.onNodeWithText("Apple Music").assertIsDisplayed()
        compose.onAllNodesWithText("Claude Pro").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
    }

    @Test
    fun composerCreatesBrandSubscriptionViaFourStepsAndKeypadAndSupportsDraftStash() {
        compose.setContent {
            FoldLedgerLightDesignTheme {
                DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(584.dp, 856.dp))) {
                    val spec = calculateAdaptiveLayoutSpec(584, 856)
                    SubscriptionWorkspace(
                        spec = spec,
                        clearance = LocalizedCutoutClearance(),
                        model = viewModel,
                        expenseCategories = categories,
                        notificationAvailable = true,
                        requestNotification = {}
                    )
                }
            }
        }

        // 1. 打开新增四步拼装台 -> 触发暂存草稿保护
        compose.onNodeWithTag("subscription_add").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("新增订阅").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("subscription_name").performTextReplacement("临时草稿测试")
        compose.onNodeWithContentDescription("关闭").performClick()
        compose.onNodeWithText("尚未保存修改").assertIsDisplayed()
        compose.onNodeWithText("暂存草稿").performClick()

        // 2. 重新打开新增 -> 恢复草稿后再选品牌 ChatGPT（按别名 gpt 搜索）
        compose.onNodeWithTag("subscription_add").performClick()
        compose.onNodeWithTag("composer_restore_draft").performClick()
        compose.onNodeWithTag("subscription_name").performTextReplacement("")
        compose.onNodeWithTag("subscription_brand_search").performTextReplacement("gpt")
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("ChatGPT").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("brand_tile_openai").performScrollTo().performClick()

        // 3. 第 2 步：金额与数字键盘输入 150 并测试整数分 +1 元 -> 151
        compose.onNodeWithTag("composer_next_step").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("预计每次扣款金额").fetchSemanticsNodes().isNotEmpty()
        }
        val keypad = hasAnyAncestor(hasTestTag("redesign_numeric_keypad"))
        for (key in listOf("1", "5", "0", "+")) {
            compose.onNode(keypad and hasText(key) and hasClickAction()).performClick()
        }

        // 4. 第 3 步 -> 第 4 步 -> 保存入库
        compose.onNodeWithTag("composer_next_step").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("扣款与续费日期").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("composer_next_step").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("记账分类").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("subscription_save").performClick()

        compose.waitUntil(5_000) {
            runBlocking { repository.subscriptions.first().any { it.brandId == "openai" } }
        }
        val saved = runBlocking { repository.subscriptions.first().single { it.brandId == "openai" } }
        assertEquals("ChatGPT", saved.name)
        assertEquals(SubscriptionIconSource.BRAND.name, saved.iconSourceType)
        assertEquals(15100L, saved.expectedMinor)
    }
}
