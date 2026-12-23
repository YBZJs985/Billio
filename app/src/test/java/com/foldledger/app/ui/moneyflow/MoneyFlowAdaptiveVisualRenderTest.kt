package com.foldledger.app.ui.moneyflow

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.AppLayoutMode
import com.foldledger.app.core.adaptive.FoldingPosture
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.data.moneyflow.AllocationDraft
import com.foldledger.app.core.data.moneyflow.MoneyFlowRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.MoneyFlowContactKind
import com.foldledger.app.core.database.entity.MoneyFlowItemKind
import com.foldledger.app.core.database.entity.MoneyFlowSubType
import com.foldledger.app.core.database.entity.SettlementEventType
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerDesignTheme
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewScreenshotHelper
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/**
 * 覆盖三种折叠屏形态（P0 外屏竖屏 / P1 内屏横屏 / P2 内屏竖屏）与深浅色模式的真实原生 UI 渲染与交互验收测试。
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class MoneyFlowAdaptiveVisualRenderTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: FoldLedgerDatabase
    private lateinit var repo: MoneyFlowRepository
    private lateinit var vm: MoneyFlowViewModel
    private val screenshotDir = File("build/test-renders/money-flow")
    private val today = LocalDate.now()
    private val nowMs = System.currentTimeMillis()
    private var incomeCategories: List<CategoryEntity> = emptyList()
    private var clientContactId: Long = 0L
    private var wangContactId: Long = 0L

    @Before
    fun setUp() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            db = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
                .allowMainThreadQueries()
                .build()
            repo = MoneyFlowRepository(db)
            val catId = db.categoryDao().insert(
                CategoryEntity(
                    parentId = null,
                    type = TransactionType.INCOME,
                    name = "商业合作",
                    iconKey = "finance",
                    colorToken = "gold",
                    sortOrder = 1,
                    createdAtEpochMs = nowMs,
                    updatedAtEpochMs = nowMs
                )
            )
            incomeCategories = db.categoryDao().getAllOnce()

            // 构造真实多场景数据：商业多项目甲方 + 同人双向往来 + 分批还款与免除 + 逾期 + 已结清归档
            clientContactId = repo.createContact("某某科技", nickname = "品牌市场部 · 李总监", kind = MoneyFlowContactKind.CLIENT, avatarToken = "gold")
            val p1 = repo.createProject(clientContactId, "产品测评项目")
            val p2 = repo.createProject(clientContactId, "品牌宣传片项目")
            val p3 = repo.createProject(clientContactId, "短视频合作项目")
            val rec1 = repo.createItem(
                clientContactId, MoneyFlowItemKind.RECEIVABLE, MoneyFlowSubType.COMMERCIAL, 1_500_000L,
                nowMs - 86_400_000L * 12, projectId = p1, title = "尾款", dueDay = today.minusDays(3).toEpochDay(),
                reminderEnabled = true, autoRecordIncome = true, incomePrimaryCategoryId = catId, note = "上线验收后 7 个工作日结款"
            )
            repo.createItem(
                clientContactId, MoneyFlowItemKind.RECEIVABLE, MoneyFlowSubType.COMMERCIAL, 800_000L,
                nowMs - 86_400_000L * 8, projectId = p2, title = "阶段款", dueDay = today.plusDays(4).toEpochDay(),
                reminderEnabled = true, autoRecordIncome = true, incomePrimaryCategoryId = catId
            )
            repo.createItem(
                clientContactId, MoneyFlowItemKind.RECEIVABLE, MoneyFlowSubType.COMMERCIAL, 500_000L,
                nowMs - 86_400_000L * 3, projectId = p3, title = "项目款", dueDay = today.plusDays(14).toEpochDay(),
                autoRecordIncome = true, incomePrimaryCategoryId = catId
            )
            repo.recordSettlement(
                clientContactId, MoneyFlowItemKind.RECEIVABLE, SettlementEventType.RECEIPT, 500_000L,
                nowMs - 86_400_000L * 2, customAllocations = listOf(AllocationDraft(rec1, 500_000L)),
                recordAsIncome = true, incomePrimaryCategoryId = catId, note = "对公转账首笔"
            )

            wangContactId = repo.createContact("小王", nickname = "大学室友", kind = MoneyFlowContactKind.PERSON, avatarToken = "green")
            val wangLoan = repo.createItem(
                wangContactId, MoneyFlowItemKind.LENT_OUT, MoneyFlowSubType.LOAN, 500_000L,
                nowMs - 86_400_000L * 20, title = "搬家周转", dueDay = today.plusDays(2).toEpochDay(), reminderEnabled = true
            )
            repo.recordSettlement(wangContactId, MoneyFlowItemKind.LENT_OUT, SettlementEventType.REPAYMENT, 100_000L, nowMs - 86_400_000L * 10, note = "第一次微信归还")
            repo.recordSettlement(wangContactId, MoneyFlowItemKind.LENT_OUT, SettlementEventType.REPAYMENT, 50_000L, nowMs - 86_400_000L * 4, note = "第二次归还")
            repo.recordSettlement(
                wangContactId, MoneyFlowItemKind.LENT_OUT, SettlementEventType.WAIVER, 20_000L, nowMs - 86_400_000L * 3,
                customAllocations = listOf(AllocationDraft(wangLoan, 20_000L)), note = "顺路请客抵扣免除"
            )
            // 同人双向债务（绝不自动抵消）
            repo.createItem(wangContactId, MoneyFlowItemKind.BORROWED_IN, MoneyFlowSubType.PROXY_PAY, 128_000L, nowMs - 86_400_000L * 5, title = "日本代购耳机")

            val chenId = repo.createContact("阿陈", nickname = "摄影搭档", kind = MoneyFlowContactKind.PERSON, avatarToken = "blue")
            repo.createItem(chenId, MoneyFlowItemKind.LENT_OUT, MoneyFlowSubType.ADVANCE, 42_000L, nowMs - 86_400_000L * 15, title = "聚餐垫付")
            repo.recordSettlement(chenId, MoneyFlowItemKind.LENT_OUT, SettlementEventType.REPAYMENT, 42_000L, nowMs - 86_400_000L * 14)

            vm = MoneyFlowViewModel(repo)
        }
    }

    @After
    fun tearDown() {
        FoldLedgerColors.darkMode.value = false
        // The test constructs the VM directly, outside the Activity's ViewModelStore.
        if (::vm.isInitialized) stopCollecting(vm)
        if (::db.isInitialized) db.close()
    }

    private fun awaitRoom(condition: () -> Boolean) {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.runOnUiThread {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            }
            condition()
        }
    }

    private fun stopCollecting(model: MoneyFlowViewModel) {
        val job = model.viewModelScope.coroutineContext.job
        composeRule.runOnIdle { job.cancel() }
        awaitRoom { job.isCompleted }
    }

    private fun renderPosture(
        widthDp: Int,
        heightDp: Int,
        dark: Boolean,
        outputName: String,
        preAction: () -> Unit = {},
        afterRender: () -> Unit = {}
    ) {
        FoldLedgerColors.darkMode.value = dark
        val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
        val spec = calculateAdaptiveLayoutSpec(widthDp, heightDp, FoldingPosture.Flat)
        preAction()
        composeRule.setContent {
            CompositionLocalProvider(LocalPreviewFontSet provides fonts) {
                FoldLedgerDesignTheme(darkTheme = dark) {
                    Box(Modifier.fillMaxSize()) {
                        MoneyFlowWorkspace(
                            spec = spec,
                            clearance = LocalizedCutoutClearance(),
                            viewModel = vm,
                            imageStore = null,
                            incomeCategories = incomeCategories,
                            assets = emptyList(),
                            books = emptyList(),
                            notificationAvailable = true,
                            onEnableNotifications = {},
                            onExportCsv = {},
                            onBack = {}
                        )
                    }
                }
            }
        }
        // Compose idle does not imply that Room has emitted the initial snapshot.
        awaitRoom { vm.snapshot.value != null }
        composeRule.waitForIdle()
        afterRender()
        composeRule.waitForIdle()
        PreviewScreenshotHelper.captureActivityContentScreenshot(
            composeRule = composeRule,
            activity = composeRule.activity,
            outputFileName = outputName,
            targetDir = screenshotDir
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h571dp-xxhdpi")
    fun renderP0CompactLightDirectory() {
        val spec = calculateAdaptiveLayoutSpec(390, 571, FoldingPosture.Flat)
        assertEquals(AppLayoutMode.COMPACT_PORTRAIT, spec.layoutMode)
        renderPosture(
            widthDp = 390,
            heightDp = 571,
            dark = false,
            outputName = "p0_compact_light_directory.png",
            preAction = { vm.selectContact(null) },
            afterRender = {
                composeRule.onNodeWithTag("money_flow_hero_stage").assertIsDisplayed()
                composeRule.onNodeWithText("某某科技").assertIsDisplayed()
            }
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h571dp-xxhdpi")
    fun renderP0CompactDarkDetailAndTimeline() {
        renderPosture(
            widthDp = 390,
            heightDp = 571,
            dark = true,
            outputName = "p0_compact_dark_detail.png",
            preAction = { vm.selectContact(clientContactId) },
            afterRender = {
                composeRule.onNodeWithTag("contact_detail_header").assertIsDisplayed()
                composeRule.onNodeWithText("产品测评项目").assertIsDisplayed()
            }
        )
        composeRule.onNodeWithTag("detail_tab_timeline").performClick()
        composeRule.waitForIdle()
        PreviewScreenshotHelper.captureActivityContentScreenshot(
            composeRule, composeRule.activity, "p0_compact_dark_timeline.png", screenshotDir
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w860dp-h608dp-xhdpi")
    fun renderP1ExpandedDualPaneLight() {
        val spec = calculateAdaptiveLayoutSpec(860, 608, FoldingPosture.Flat)
        assertTrue("P1 内屏横屏应激活双栏布局", spec.isDualPane)
        renderPosture(
            widthDp = 860,
            heightDp = 608,
            dark = false,
            outputName = "p1_dualpane_light.png",
            preAction = { vm.selectContact(clientContactId) },
            afterRender = {
                composeRule.onNodeWithTag("money_flow_left_list").assertIsDisplayed()
                composeRule.onNodeWithTag("money_flow_right_detail").assertIsDisplayed()
                composeRule.onNodeWithText("产品测评项目").assertIsDisplayed()
            }
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w860dp-h608dp-xhdpi")
    fun renderP1ExpandedDualPaneDarkBidirectional() {
        renderPosture(
            widthDp = 860,
            heightDp = 608,
            dark = true,
            outputName = "p1_dualpane_dark.png",
            preAction = { vm.selectContact(wangContactId) },
            afterRender = {
                composeRule.onNodeWithTag("money_flow_left_list").assertIsDisplayed()
                composeRule.onNodeWithTag("money_flow_right_detail").assertIsDisplayed()
            }
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w620dp-h876dp-xhdpi")
    fun renderP2MediumPortraitLight() {
        val spec = calculateAdaptiveLayoutSpec(620, 876, FoldingPosture.Flat)
        assertEquals(AppLayoutMode.MEDIUM_PORTRAIT, spec.layoutMode)
        renderPosture(
            widthDp = 620,
            heightDp = 876,
            dark = false,
            outputName = "p2_medium_portrait_light.png",
            preAction = { vm.selectContact(null) },
            afterRender = {
                composeRule.onNodeWithTag("money_flow_hero_stage").assertIsDisplayed()
                composeRule.onNodeWithText("某某科技").assertIsDisplayed()
                composeRule.onNodeWithText("小王").assertIsDisplayed()
            }
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w390dp-h571dp-xxhdpi")
    fun renderP0CreateSheetAndEmptyState() {
        runBlocking {
            val emptyDb = Room.inMemoryDatabaseBuilder(
                ApplicationProvider.getApplicationContext(),
                FoldLedgerDatabase::class.java
            ).allowMainThreadQueries().build()
            val emptyVm = MoneyFlowViewModel(MoneyFlowRepository(emptyDb))
            try {
                FoldLedgerColors.darkMode.value = false
                val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
                val spec = calculateAdaptiveLayoutSpec(390, 571, FoldingPosture.Flat)
                composeRule.setContent {
                    CompositionLocalProvider(LocalPreviewFontSet provides fonts) {
                        FoldLedgerDesignTheme(darkTheme = false) {
                            Box(Modifier.fillMaxSize()) {
                                MoneyFlowWorkspace(
                                    spec = spec,
                                    clearance = LocalizedCutoutClearance(),
                                    viewModel = emptyVm,
                                    imageStore = null,
                                    incomeCategories = incomeCategories,
                                    assets = emptyList(),
                                    books = emptyList(),
                                    notificationAvailable = true,
                                    onEnableNotifications = {},
                                    onExportCsv = {},
                                    onBack = {}
                                )
                            }
                        }
                    }
                }
                awaitRoom { emptyVm.snapshot.value != null }
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("money_flow_empty_state").assertIsDisplayed()
                PreviewScreenshotHelper.captureActivityContentScreenshot(
                    composeRule, composeRule.activity, "p0_empty_light.png", screenshotDir
                )
                composeRule.onNodeWithTag("money_flow_add_btn").performClick()
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("save_item_btn").assertIsDisplayed()
            } finally {
                stopCollecting(emptyVm)
                emptyDb.close()
            }
        }
    }
}
