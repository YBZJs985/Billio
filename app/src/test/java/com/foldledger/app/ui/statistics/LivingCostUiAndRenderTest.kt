package com.foldledger.app.ui.statistics

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.DisplayCutoutInfo
import com.foldledger.app.core.adaptive.LocalDisplayCutoutInfo
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.data.UserPreferencesStore
import com.foldledger.app.core.data.cost.LivingCostRepository
import com.foldledger.app.core.data.subscriptions.SubscriptionCycle
import com.foldledger.app.core.data.subscriptions.SubscriptionStatus
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.CostNecessity
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.SubscriptionRenewalEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.designsystem.CategoryIconCatalog
import com.foldledger.app.core.designsystem.FoldLedgerLightDesignTheme
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.FoldLedgerSegmentedPill
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewScreenshotHelper
import com.foldledger.app.ui.designpreview.redesign.RedesignAdaptiveLedgerScreen
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private val FIXED_TODAY: LocalDate = LocalDate.of(2026, 12, 7)
private val FIXED_ZONE: ZoneOffset = ZoneOffset.UTC
private val FIXED_CLOCK: Clock = Clock.fixed(Instant.parse("2026-12-07T08:30:00Z"), FIXED_ZONE)

private class InMemoryCostPrefs : UserPreferencesStore {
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

private data class SeededLivingCostEnv(
    val db: FoldLedgerDatabase,
    val vmStore: ViewModelStore,
    val viewModel: LivingCostViewModel,
    val catIds: Map<String, Long>
) {
    fun close() {
        vmStore.clear()
        runCatching { Thread.sleep(40L) }
        db.close()
    }
}

private fun seedLivingCostEnv(sparseOnly: Boolean = false): SeededLivingCostEnv {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
        .allowMainThreadQueries()
        .addCallback(FoldLedgerDatabase.ForeignKeyEnableCallback)
        .build()
    val prefs = InMemoryCostPrefs()
    val repo = LivingCostRepository(db, prefs)

    val catIds = mutableMapOf<String, Long>()
    runBlocking {
        val now = FIXED_TODAY.atTime(10, 0).toInstant(FIXED_ZONE).toEpochMilli()
        val defs = listOf(
            Triple("居住", "home", CostNecessity.ESSENTIAL to true),
            Triple("餐饮", "dining", CostNecessity.ESSENTIAL to false),
            Triple("购物", "shopping", CostNecessity.DISCRETIONARY to false),
            Triple("娱乐", "entertainment", CostNecessity.DISCRETIONARY to false),
            Triple("饮品", "coffee", CostNecessity.DISCRETIONARY to false),
            Triple("交通", "transport", CostNecessity.ESSENTIAL to false),
            Triple("软件", "software", CostNecessity.DISCRETIONARY to false),
            Triple("日用", "daily", CostNecessity.ESSENTIAL to false),
            Triple("人情礼物", "gift", CostNecessity.UNCLASSIFIED to false)
        )
        defs.forEachIndexed { idx, (name, icon, prof) ->
            val id = db.categoryDao().insert(
                CategoryEntity(
                    type = TransactionType.EXPENSE,
                    name = name,
                    iconKey = icon,
                    colorToken = "default",
                    sortOrder = idx + 1,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now
                )
            )
            catIds[name] = id
            if (!sparseOnly) {
                repo.setCategoryNecessity(id, prof.first)
                if (prof.second) repo.setCategoryRecurring(id, true)
            }
        }

        if (sparseOnly) {
            for (d in 0L..4L) {
                val ms = FIXED_TODAY.minusDays(d).atTime(12, 0).toInstant(FIXED_ZONE).toEpochMilli()
                db.transactionDao().insert(
                    TransactionEntity(
                        type = TransactionType.EXPENSE,
                        amountMinor = 3_800L + d * 400L,
                        occurredAtEpochMs = ms,
                        primaryCategoryId = catIds.getValue("餐饮"),
                        note = "简餐",
                        createdAtEpochMs = ms,
                        updatedAtEpochMs = ms
                    )
                )
            }
            db.subscriptionDao().insert(
                SubscriptionEntity(
                    name = "千兆宽带",
                    iconKey = "communication",
                    themeKey = "graphite",
                    expectedMinor = 7_900L,
                    primaryCategoryId = catIds.getValue("软件"),
                    subCategoryId = null,
                    startDay = FIXED_TODAY.minusDays(30).toEpochDay(),
                    nextDueDay = FIXED_TODAY.plusDays(10).toEpochDay(),
                    anchorDay = 1,
                    cycle = SubscriptionCycle.MONTH.name,
                    customDays = null,
                    autoRenew = true,
                    reminderDays = "3,1",
                    reminderMinute = 540,
                    note = "",
                    status = SubscriptionStatus.ACTIVE.name
                )
            )
        } else {
            for (offset in -179L..0L) {
                val date = FIXED_TODAY.plusDays(offset)
                val ms = date.atTime(12, 0).toInstant(FIXED_ZONE).toEpochMilli()
                if (date.dayOfMonth == 1) {
                    db.transactionDao().insert(
                        TransactionEntity(type = TransactionType.EXPENSE, amountMinor = 360_000L, occurredAtEpochMs = ms, primaryCategoryId = catIds.getValue("居住"), note = "整租月付房租", createdAtEpochMs = ms, updatedAtEpochMs = ms)
                    )
                }
                db.transactionDao().insert(
                    TransactionEntity(type = TransactionType.EXPENSE, amountMinor = 2_800L + ((offset + 180L) % 5L) * 400L, occurredAtEpochMs = ms, primaryCategoryId = catIds.getValue("餐饮"), note = "工作餐", createdAtEpochMs = ms, updatedAtEpochMs = ms)
                )
                if (offset % 3L == 0L) {
                    db.transactionDao().insert(
                        TransactionEntity(type = TransactionType.EXPENSE, amountMinor = 1_800L, occurredAtEpochMs = ms, primaryCategoryId = catIds.getValue("交通"), note = "通勤地铁", createdAtEpochMs = ms, updatedAtEpochMs = ms)
                    )
                }
                if (offset % 4L == 0L) {
                    db.transactionDao().insert(
                        TransactionEntity(type = TransactionType.EXPENSE, amountMinor = 2_200L, occurredAtEpochMs = ms, primaryCategoryId = catIds.getValue("饮品"), note = "手冲咖啡", createdAtEpochMs = ms, updatedAtEpochMs = ms)
                    )
                }
                if (offset % 7L == 0L) {
                    db.transactionDao().insert(
                        TransactionEntity(type = TransactionType.EXPENSE, amountMinor = 9_600L, occurredAtEpochMs = ms, primaryCategoryId = catIds.getValue("购物"), note = "居家小物", createdAtEpochMs = ms, updatedAtEpochMs = ms)
                    )
                }
                if (offset % 10L == 0L) {
                    db.transactionDao().insert(
                        TransactionEntity(type = TransactionType.EXPENSE, amountMinor = 7_500L, occurredAtEpochMs = ms, primaryCategoryId = catIds.getValue("娱乐"), note = "周末电影", createdAtEpochMs = ms, updatedAtEpochMs = ms)
                    )
                }
                if (offset % 12L == 0L) {
                    db.transactionDao().insert(
                        TransactionEntity(type = TransactionType.EXPENSE, amountMinor = 5_800L, occurredAtEpochMs = ms, primaryCategoryId = catIds.getValue("日用"), note = "生活补货", createdAtEpochMs = ms, updatedAtEpochMs = ms)
                    )
                }
                if (offset % 25L == 0L) {
                    db.transactionDao().insert(
                        TransactionEntity(type = TransactionType.EXPENSE, amountMinor = 11_000L, occurredAtEpochMs = ms, primaryCategoryId = catIds.getValue("人情礼物"), note = "朋友聚会随手礼", createdAtEpochMs = ms, updatedAtEpochMs = ms)
                    )
                }
            }

            // 一次性大额消费
            val shock1Ms = FIXED_TODAY.minusDays(8).atTime(15, 0).toInstant(FIXED_ZONE).toEpochMilli()
            db.transactionDao().insert(
                TransactionEntity(type = TransactionType.EXPENSE, amountMinor = 649_900L, occurredAtEpochMs = shock1Ms, primaryCategoryId = catIds.getValue("购物"), note = "主力手机换新", createdAtEpochMs = shock1Ms, updatedAtEpochMs = shock1Ms)
            )
            val shock2Ms = FIXED_TODAY.minusDays(22).atTime(15, 0).toInstant(FIXED_ZONE).toEpochMilli()
            db.transactionDao().insert(
                TransactionEntity(type = TransactionType.EXPENSE, amountMinor = 120_000L, occurredAtEpochMs = shock2Ms, primaryCategoryId = catIds.getValue("人情礼物"), note = "好友婚礼份子钱", createdAtEpochMs = shock2Ms, updatedAtEpochMs = shock2Ms)
            )

            // 订阅 + 已记账去重关联
            val subAiId = db.subscriptionDao().insert(
                SubscriptionEntity(
                    name = "ChatGPT Plus",
                    iconKey = "software",
                    themeKey = "graphite",
                    expectedMinor = 14_500L,
                    primaryCategoryId = catIds.getValue("软件"),
                    subCategoryId = null,
                    startDay = FIXED_TODAY.minusDays(120).toEpochDay(),
                    nextDueDay = FIXED_TODAY.plusDays(10).toEpochDay(),
                    anchorDay = 5,
                    cycle = SubscriptionCycle.MONTH.name,
                    customDays = null,
                    autoRenew = true,
                    reminderDays = "3,1",
                    reminderMinute = 540,
                    note = "",
                    status = SubscriptionStatus.ACTIVE.name
                )
            )
            val linkedMs = FIXED_TODAY.minusDays(2).atTime(10, 0).toInstant(FIXED_ZONE).toEpochMilli()
            val linkedTxId = db.transactionDao().insert(
                TransactionEntity(type = TransactionType.EXPENSE, amountMinor = 14_500L, occurredAtEpochMs = linkedMs, primaryCategoryId = catIds.getValue("软件"), note = "ChatGPT Plus 月度续费", createdAtEpochMs = linkedMs, updatedAtEpochMs = linkedMs)
            )
            db.subscriptionDao().insertRenewal(
                SubscriptionRenewalEntity(
                    subscriptionId = subAiId,
                    dueDay = FIXED_TODAY.minusDays(2).toEpochDay(),
                    nextDueDay = FIXED_TODAY.plusDays(28).toEpochDay(),
                    expectedMinor = 14_500L,
                    paidMinor = 14_500L,
                    paidDay = FIXED_TODAY.minusDays(2).toEpochDay(),
                    transactionId = linkedTxId,
                    skipped = false
                )
            )
        }
    }

    val vmStore = ViewModelStore()
    val vm = ViewModelProvider(
        vmStore,
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return LivingCostViewModel(repo, SavedStateHandle(), FIXED_CLOCK) { FIXED_ZONE } as T
            }
        }
    )[LivingCostViewModel::class.java]
    return SeededLivingCostEnv(db, vmStore, vm, catIds)
}

@Composable
private fun LivingCostShellHost(
    widthDp: Int,
    heightDp: Int,
    viewModel: LivingCostViewModel
) {
    val spec = calculateAdaptiveLayoutSpec(widthDp, heightDp)
    val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
    CompositionLocalProvider(
        LocalPreviewFontSet provides fonts,
        LocalDisplayCutoutInfo provides DisplayCutoutInfo.Empty,
        LocalReduceMotion provides true
    ) {
        FoldLedgerLightDesignTheme {
            Box(Modifier.fillMaxSize().background(RedesignTokens.CanvasBg)) {
                RedesignAdaptiveLedgerScreen(
                    spec = spec,
                    isEntryActive = false,
                    selectedTabIndex = 1,
                    statsContentOverride = { currentSpec, _ ->
                        var subMode by remember { mutableIntStateOf(1) }
                        Column(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = RedesignSpacing.OuterHorizontal)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp, bottom = 10.dp),
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "统计",
                                    modifier = Modifier.wrapContentWidth(),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 24.sp,
                                    color = RedesignTokens.InkPrimary
                                )
                                FoldLedgerSegmentedPill(
                                    options = listOf("收支报表", "消费洞察"),
                                    selectedIndex = subMode,
                                    onSelect = { subMode = it },
                                    modifier = Modifier.width(176.dp).testTag("stats_sub_mode")
                                )
                            }
                            LivingCostWorkspace(
                                spec = currentSpec,
                                model = viewModel,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                )
            }
        }
    }
}

private fun waitForLivingCostReady(
    composeRule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>,
    targetTag: String = "living_cost_hero_card"
) {
    composeRule.waitUntil(3_000L) {
        composeRule.onAllNodesWithTag(targetTag).fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.waitForIdle()
}

private fun saveM61Shot(
    composeRule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>,
    fileName: String,
    captureAllWindows: Boolean = false,
    minW: Int,
    minH: Int
) {
    composeRule.waitForIdle()
    Thread.sleep(450L)
    composeRule.waitForIdle()
    val outDir = File(PreviewScreenshotHelper.resolveProjectRoot(), "design-review/M6.1/shots")
    val file = if (captureAllWindows) {
        PreviewScreenshotHelper.captureAllWindowsScreenshot(composeRule, composeRule.activity, fileName, outDir)
    } else {
        PreviewScreenshotHelper.captureActivityContentScreenshot(composeRule, composeRule.activity, fileName, outDir)
    }
    assertTrue("Missing $fileName", file.exists())
    val (w, h) = PreviewScreenshotHelper.verifyBitmapNotBlank(file)
    assertTrue("$fileName size ${w}x${h} < ${minW}x${minH}", w >= minW && h >= minH)
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w425dp-h623dp-440dpi")
class LivingCostP0OuterRenderAndUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun p0Outer_overviewInteractionsCustomPickerAndInsufficient_verifiedAndCaptured() {
        CategoryIconCatalog.preload(composeRule.activity)
        val env = seedLivingCostEnv(sparseOnly = false)
        try {
            composeRule.setContent { LivingCostShellHost(425, 623, env.viewModel) }
            waitForLivingCostReady(composeRule)
            composeRule.onNodeWithTag("living_cost_hero_card").assertIsDisplayed()
            composeRule.onNodeWithTag("living_cost_donut").assertIsDisplayed()
            composeRule.onNodeWithTag("living_cost_insights").assertIsDisplayed()

            saveM61Shot(composeRule, "p0_1168x1712_overview.png", captureAllWindows = false, minW = 1100, minH = 1650)

            composeRule.onNodeWithTag("living_cost_p0_scroll").performScrollToIndex(1)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("legend_UNCLASSIFIED").assertIsDisplayed()
            composeRule.onNodeWithTag("living_cost_p0_scroll").performScrollToIndex(0)
            composeRule.waitForIdle()

            // 1. 切换大额开关触发重算（等待 Room/DataStore 异步 Flow 刷新）
            composeRule.onNodeWithTag("living_cost_oneoff_chip").performClick()
            composeRule.waitUntil(3_000L) {
                composeRule.onAllNodesWithText("已计入 2 笔大额").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("已计入 2 笔大额").assertIsDisplayed()
            composeRule.onNodeWithTag("living_cost_oneoff_chip").performClick()
            composeRule.waitUntil(3_000L) {
                composeRule.onAllNodesWithText("已排除 2 笔大额").fetchSemanticsNodes().isNotEmpty()
            }

            // 2. 滚动至分类明细：验证 Top 4 展开、图例筛选隔离纯固定支出
            composeRule.onNodeWithTag("living_cost_p0_scroll").performScrollToIndex(3)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("living_cost_expand_cats").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("living_cost_p0_scroll").performScrollToIndex(1)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("legend_ESSENTIAL").performClick()
            composeRule.waitForIdle()
            // 纯固定分类「居住」不能出现在日常必要筛选结果中
            composeRule.onNodeWithTag("living_cost_p0_scroll").performScrollToIndex(3)
            composeRule.waitForIdle()
            composeRule.onAllNodesWithTag("cost_cat_${env.catIds.getValue("居住")}").assertCountEquals(0)
            composeRule.onNodeWithTag("living_cost_p0_scroll").performScrollToIndex(1)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("legend_ESSENTIAL").performClick()
            composeRule.waitForIdle()

            // 3. 打开算式详情面板并截图
            composeRule.onNodeWithTag("living_cost_p0_scroll").performScrollToIndex(0)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("living_cost_formula_btn").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("living_cost_detail_body").assertIsDisplayed()
            saveM61Shot(composeRule, "p0_1168x1712_detail_drawer.png", captureAllWindows = true, minW = 1100, minH = 1650)
            composeRule.onNodeWithContentDescription("关闭").performClick()
            composeRule.waitForIdle()

            // 4. 打开统一自定义日期选择器并应用「最近 14 天」
            composeRule.onNodeWithTag("living_cost_period_trigger").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("自定义").performClick()
            composeRule.waitForIdle()
            saveM61Shot(composeRule, "p0_1168x1712_custom_picker.png", captureAllWindows = true, minW = 1100, minH = 1650)
            composeRule.onNodeWithText("最近 14 天").performClick()
            composeRule.onNodeWithTag("period_apply_btn").performClick()
            composeRule.waitUntil(3_000L) {
                composeRule.onAllNodesWithText("14 天").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("14 天").assertIsDisplayed()
        } finally {
            env.close()
        }
    }

    @Test
    fun p0Outer_insufficientDataGuard_displaysHonestBanner() {
        CategoryIconCatalog.preload(composeRule.activity)
        val env = seedLivingCostEnv(sparseOnly = true)
        try {
            composeRule.setContent { LivingCostShellHost(425, 623, env.viewModel) }
            waitForLivingCostReady(composeRule, "living_cost_insufficient_banner")
            composeRule.onNodeWithTag("living_cost_insufficient_banner").assertIsDisplayed()
            saveM61Shot(composeRule, "p0_1168x1712_insufficient.png", captureAllWindows = false, minW = 1100, minH = 1650)
        } finally {
            env.close()
        }
    }

    @Test
    fun p0Outer_categoryDetailCyclingAndTargetSaver_persists() {
        CategoryIconCatalog.preload(composeRule.activity)
        val env = seedLivingCostEnv(sparseOnly = false)
        try {
            // 验证 LivingCostDetailTarget.Saver 往返
            val saverScope = androidx.compose.runtime.saveable.SaverScope { true }
            val targets = listOf(
                null,
                LivingCostDetailTarget.Formula,
                LivingCostDetailTarget.Recurring,
                LivingCostDetailTarget.OneOff,
                LivingCostDetailTarget.Category(42L)
            )
            targets.forEach { t ->
                val encoded = with(LivingCostDetailTarget.Saver) { saverScope.save(t) }!!
                assertEquals(t, LivingCostDetailTarget.Saver.restore(encoded))
            }

            composeRule.setContent { LivingCostShellHost(425, 623, env.viewModel) }
            waitForLivingCostReady(composeRule)
            composeRule.onNodeWithTag("living_cost_p0_scroll").performScrollToIndex(3)
            composeRule.waitForIdle()
            val diningId = env.catIds.getValue("餐饮")
            composeRule.onNodeWithTag("cost_cat_$diningId").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("living_cost_detail_body").assertIsDisplayed()
            composeRule.onNodeWithText("账单明细（共 90 笔，点标签可单笔调整）").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("查看全部剩余 60 笔").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithContentDescription("关闭").performClick()
            composeRule.waitForIdle()
        } finally {
            env.close()
        }
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w946dp-h669dp-400dpi")
class LivingCostP1InnerLandRenderTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun p1InnerLandscape_leftOverviewStickyAndRightScrollsIndependently() {
        CategoryIconCatalog.preload(composeRule.activity)
        val env = seedLivingCostEnv(sparseOnly = false)
        try {
            composeRule.setContent { LivingCostShellHost(946, 669, env.viewModel) }
            waitForLivingCostReady(composeRule, "living_cost_p1_dual")
            composeRule.onNodeWithTag("living_cost_p1_dual").assertIsDisplayed()
            composeRule.onNodeWithTag("living_cost_p1_left").assertIsDisplayed()
            composeRule.onNodeWithTag("living_cost_p1_right").assertIsDisplayed()
            composeRule.onNodeWithTag("living_cost_hero_card").assertIsDisplayed()
            composeRule.onNodeWithTag("living_cost_donut").assertIsDisplayed()

            saveM61Shot(composeRule, "p1_2364x1672_dual_pane.png", captureAllWindows = false, minW = 2300, minH = 1600)

            // 验证右栏独立滚动到底部「一次性大额消费」时，左栏「每日生活成本」依然常驻可见
            composeRule.onNodeWithTag("living_cost_p1_right").performScrollToIndex(3)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("living_cost_oneoff_card").assertIsDisplayed()
            composeRule.onNodeWithTag("living_cost_hero_daily").assertIsDisplayed()
        } finally {
            env.close()
        }
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w669dp-h946dp-400dpi")
class LivingCostP2InnerPortRenderTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun p2InnerPortrait_reorganizedDualColumns_captured() {
        CategoryIconCatalog.preload(composeRule.activity)
        val env = seedLivingCostEnv(sparseOnly = false)
        try {
            composeRule.setContent { LivingCostShellHost(669, 946, env.viewModel) }
            waitForLivingCostReady(composeRule, "living_cost_p2_scroll")
            composeRule.onNodeWithTag("living_cost_p2_scroll").assertIsDisplayed()
            composeRule.onNodeWithTag("living_cost_hero_card").assertIsDisplayed()
            composeRule.onNodeWithTag("living_cost_structure_card").assertIsDisplayed()
            composeRule.onNodeWithTag("living_cost_trend_card").assertIsDisplayed()

            saveM61Shot(composeRule, "p2_1672x2364_portrait_reorg.png", captureAllWindows = false, minW = 1600, minH = 2300)
        } finally {
            env.close()
        }
    }
}
