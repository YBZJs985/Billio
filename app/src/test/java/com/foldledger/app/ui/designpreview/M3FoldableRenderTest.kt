package com.foldledger.app.ui.designpreview

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.CutoutBoundsDp
import com.foldledger.app.core.adaptive.DisplayCutoutInfo
import com.foldledger.app.core.adaptive.LocalDisplayCutoutInfo
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.data.CalendarAggregator
import com.foldledger.app.core.data.CategoryDeleteImpact
import com.foldledger.app.core.data.StatisticsAggregator
import com.foldledger.app.core.database.dao.TypeTotalProjection
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.DateRangePreset
import com.foldledger.app.core.model.LedgerDataMapper
import com.foldledger.app.core.model.StatsPeriodMode
import com.foldledger.app.core.model.TransactionFilter
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.core.model.TrendGranularity
import com.foldledger.app.ui.calendar.CalendarBillOverlay
import com.foldledger.app.ui.designpreview.redesign.RedesignAdaptiveLedgerScreen
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import com.foldledger.app.ui.ledger.CategoryManagementSection
import com.foldledger.app.ui.ledger.HistoryFilterBatchOverlay
import com.foldledger.app.ui.statistics.StatisticsWorkspace
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

private object M3RenderFixtures {
    private val utc = ZoneOffset.UTC

    val categoryEntities: List<CategoryEntity> = listOf(
        cat(1L, null, TransactionType.EXPENSE, "餐饮", "dining", 1),
        cat(2L, 1L, TransactionType.EXPENSE, "咖啡", "coffee", 1),
        cat(3L, 1L, TransactionType.EXPENSE, "外卖", "takeout", 2),
        cat(4L, null, TransactionType.EXPENSE, "交通", "transport", 2),
        cat(5L, 4L, TransactionType.EXPENSE, "打车", "taxi", 1),
        cat(6L, null, TransactionType.EXPENSE, "居住", "home", 3),
        cat(7L, 6L, TransactionType.EXPENSE, "房租", "rent", 1),
        cat(8L, null, TransactionType.EXPENSE, "购物", "shopping", 4),
        cat(9L, 8L, TransactionType.EXPENSE, "数码", "digital", 1),
        cat(20L, null, TransactionType.INCOME, "工资", "salary", 1),
        cat(21L, null, TransactionType.INCOME, "理财", "finance", 2)
    )
    val categoryById = categoryEntities.associateBy { it.id }
    val expenseTree = LedgerDataMapper.buildCategoryTrees(categoryEntities, TransactionType.EXPENSE)
    val incomeTree = LedgerDataMapper.buildCategoryTrees(categoryEntities, TransactionType.INCOME)

    val monthTxs: List<TransactionEntity> = listOf(
        tx(101L, TransactionType.EXPENSE, 3800L, 1L, 2L, "手冲燕麦拿铁", ts(2026, 12, 1)),
        tx(102L, TransactionType.EXPENSE, 4500L, 1L, 3L, "轻食午餐外卖", ts(2026, 12, 1)),
        tx(103L, TransactionType.EXPENSE, 145000L, 6L, 7L, "12月房租", ts(2026, 12, 2)),
        tx(104L, TransactionType.EXPENSE, 12800L, 4L, 5L, "虹桥机场打车", ts(2026, 12, 3)),
        tx(105L, TransactionType.EXPENSE, 79900L, 8L, 9L, "机械键盘", ts(2026, 12, 5)),
        tx(106L, TransactionType.EXPENSE, 6800L, 1L, 3L, "加班晚餐", ts(2026, 12, 8)),
        tx(107L, TransactionType.EXPENSE, 3200L, 1L, 2L, "冰美式", ts(2026, 12, 11)),
        tx(108L, TransactionType.EXPENSE, 21000L, 4L, null, "高铁往返", ts(2026, 12, 15)),
        tx(109L, TransactionType.INCOME, 1850000L, 20L, null, "12月薪资", ts(2026, 12, 10))
    )

    val yearTxs: List<TransactionEntity> = monthTxs + listOf(
        tx(201L, TransactionType.EXPENSE, 198000L, 6L, 7L, "1月房租", ts(2026, 1, 5)),
        tx(202L, TransactionType.EXPENSE, 165000L, 6L, 7L, "2月房租", ts(2026, 2, 5)),
        tx(203L, TransactionType.EXPENSE, 224000L, 8L, 9L, "3月数码升级", ts(2026, 3, 12)),
        tx(204L, TransactionType.EXPENSE, 189000L, 1L, 3L, "6月聚餐采购", ts(2026, 6, 18)),
        tx(205L, TransactionType.EXPENSE, 242000L, 6L, 7L, "11月账单", ts(2026, 11, 10)),
        tx(206L, TransactionType.INCOME, 1850000L, 20L, null, "1月薪资", ts(2026, 1, 10)),
        tx(207L, TransactionType.INCOME, 1850000L, 20L, null, "6月薪资", ts(2026, 6, 10)),
        tx(208L, TransactionType.INCOME, 1850000L, 20L, null, "11月薪资", ts(2026, 11, 10))
    )

    val dayGroups = LedgerDataMapper.mapTransactionsToDayGroups(monthTxs, categoryById, utc)
    val prevTotals = listOf(
        TypeTotalProjection(TransactionType.EXPENSE, 242000L, 1),
        TypeTotalProjection(TransactionType.INCOME, 1850000L, 1)
    )

    fun monthlyStatsState() = StatisticsAggregator.buildStatsUiState(
        periodMode = StatsPeriodMode.MONTHLY,
        focusType = TransactionType.EXPENSE,
        selectedMonth = YearMonth.of(2026, 12),
        selectedYear = 2026,
        trendGranularity = TrendGranularity.DAILY,
        selectedPrimaryCategoryId = 6L,
        selectedSubCategoryId = null,
        selectedTrendDay = null,
        selectedTrendMonth = null,
        monthTransactions = monthTxs,
        previousMonthTotals = prevTotals,
        yearTransactions = yearTxs,
        categoryById = categoryById,
        today = LocalDate.of(2026, 12, 16),
        zoneId = utc
    )

    fun yearlyStatsState() = StatisticsAggregator.buildStatsUiState(
        periodMode = StatsPeriodMode.YEARLY,
        focusType = TransactionType.EXPENSE,
        selectedMonth = YearMonth.of(2026, 12),
        selectedYear = 2026,
        trendGranularity = TrendGranularity.MONTHLY,
        selectedPrimaryCategoryId = 6L,
        selectedSubCategoryId = null,
        selectedTrendDay = null,
        selectedTrendMonth = 12,
        monthTransactions = monthTxs,
        previousMonthTotals = prevTotals,
        yearTransactions = yearTxs,
        categoryById = categoryById,
        today = LocalDate.of(2026, 12, 16),
        zoneId = utc
    )

    fun calendarSnapshot() = CalendarAggregator.buildMonthCalendar(
        yearMonth = YearMonth.of(2026, 12),
        monthTransactions = monthTxs,
        categoryById = categoryById,
        selectedDate = LocalDate.of(2026, 12, 1),
        zoneId = utc
    )

    fun sixWeekCalendarSnapshot(): com.foldledger.app.core.model.MonthCalendarSnapshot {
        val augTxs = listOf(
            tx(301L, TransactionType.EXPENSE, 3800L, 1L, 2L, "咖啡", ts(2026, 8, 1)),
            tx(302L, TransactionType.EXPENSE, 1800000L, 6L, 7L, "房租年付", ts(2026, 8, 5)),
            tx(303L, TransactionType.EXPENSE, 6800L, 1L, 3L, "外卖", ts(2026, 8, 15)),
            tx(304L, TransactionType.EXPENSE, 12800L, 4L, 5L, "打车", ts(2026, 8, 22)),
            tx(305L, TransactionType.EXPENSE, 4900L, 8L, 9L, "配件", ts(2026, 8, 31)),
            tx(306L, TransactionType.INCOME, 1850000L, 20L, null, "薪资", ts(2026, 8, 10))
        )
        return CalendarAggregator.buildMonthCalendar(
            yearMonth = YearMonth.of(2026, 8),
            monthTransactions = augTxs,
            categoryById = categoryById,
            selectedDate = LocalDate.of(2026, 8, 5),
            zoneId = utc
        )
    }

    private fun cat(
        id: Long,
        parentId: Long?,
        type: TransactionType,
        name: String,
        iconKey: String,
        sort: Int
    ) = CategoryEntity(
        id = id,
        parentId = parentId,
        type = type,
        name = name,
        iconKey = iconKey,
        colorToken = "default",
        sortOrder = sort,
        isArchived = false,
        isSystemDefault = true,
        createdAtEpochMs = 0L,
        updatedAtEpochMs = 0L
    )

    private fun tx(
        id: Long,
        type: TransactionType,
        amountMinor: Long,
        primaryId: Long,
        subId: Long?,
        note: String,
        occurredAtEpochMs: Long
    ) = TransactionEntity(
        id = id,
        type = type,
        amountMinor = amountMinor,
        occurredAtEpochMs = occurredAtEpochMs,
        primaryCategoryId = primaryId,
        subCategoryId = subId,
        note = note,
        source = TransactionSource.MANUAL,
        isDeleted = false,
        createdAtEpochMs = occurredAtEpochMs,
        updatedAtEpochMs = occurredAtEpochMs
    )

    private fun ts(y: Int, m: Int, d: Int): Long =
        LocalDate.of(y, m, d).atTime(10, 30).atZone(utc).toInstant().toEpochMilli()
}

private fun renderM3Screenshot(
    composeRule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>,
    outputFileName: String,
    requiredTag: String,
    minWidthPx: Int,
    minHeightPx: Int,
    cutoutInfo: DisplayCutoutInfo = DisplayCutoutInfo.Empty,
    content: @androidx.compose.runtime.Composable () -> Unit
) {
    val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
    composeRule.setContent {
        CompositionLocalProvider(
            LocalPreviewFontSet provides fonts,
            LocalDisplayCutoutInfo provides cutoutInfo
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(RedesignTokens.CanvasBg)
            ) {
                content()
            }
        }
    }
    composeRule.onNodeWithTag(requiredTag).assertIsDisplayed()
    val outDir = PreviewScreenshotHelper.resolveOutputDir("design-review/M3.5")
    val file = PreviewScreenshotHelper.captureActivityContentScreenshot(
        composeRule = composeRule,
        activity = composeRule.activity,
        outputFileName = outputFileName,
        targetDir = outDir
    )
    assertTrue("Missing $outputFileName", file.exists())
    val (w, h) = PreviewScreenshotHelper.verifyBitmapNotBlank(file)
    assertTrue("Expected >=${minWidthPx}x${minHeightPx}, got ${w}x${h}", w >= minWidthPx && h >= minHeightPx)
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w389dp-h571dp-480dpi")
class M3P0OuterRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun renderM3P0OuterStatsMonthly() = renderM3Screenshot(
        composeRule = composeRule,
        outputFileName = "m3_p0_outer_stats_monthly.png",
        requiredTag = "stats_single_pane",
        minWidthPx = 1100,
        minHeightPx = 1700
    ) {
        val spec = calculateAdaptiveLayoutSpec(389, 571)
        RedesignAdaptiveLedgerScreen(
            spec = spec,
            isEntryActive = false,
            selectedTabIndex = 1,
            isPreviewMode = false,
            statsContentOverride = { s, c ->
                StatisticsWorkspace(
                    spec = s,
                    stats = M3RenderFixtures.monthlyStatsState(),
                    topCutoutClearance = c,
                    onMonthClick = {},
                    onSelectPeriodMode = {},
                    onSelectFocusType = {},
                    onShiftYear = {},
                    onSelectTrendGranularity = {},
                    onSelectDrillPrimary = {},
                    onSelectDrillSub = {},
                    onSelectTrendDay = {},
                    onSelectTrendMonth = {},
                    onDrillIntoMonth = { _, _ -> },
                    onSelectTransaction = {}
                )
            }
        )
    }

    @Test
    fun renderM3P0OuterCalendar() = renderM3Screenshot(
        composeRule = composeRule,
        outputFileName = "m3_p0_outer_calendar.png",
        requiredTag = "calendar_month_grid",
        minWidthPx = 1100,
        minHeightPx = 1700
    ) {
        val spec = calculateAdaptiveLayoutSpec(389, 571)
        val snap = M3RenderFixtures.calendarSnapshot()
        CalendarBillOverlay(
            spec = spec,
            snapshot = snap,
            monthlyExpenseMinor = snap.monthExpenseMinor,
            monthlyIncomeMinor = snap.monthIncomeMinor,
            topCutoutClearance = LocalizedCutoutClearance(),
            onShiftMonth = {},
            onSelectDate = {},
            onSelectTransaction = {},
            onClose = {}
        )
    }

    @Test
    fun renderM35P0OuterCalendarSixWeeks() = renderM3Screenshot(
        composeRule = composeRule,
        outputFileName = "m35_p0_outer_calendar_6weeks.png",
        requiredTag = "calendar_month_grid",
        minWidthPx = 1100,
        minHeightPx = 1700
    ) {
        val spec = calculateAdaptiveLayoutSpec(389, 571)
        val snap = M3RenderFixtures.sixWeekCalendarSnapshot()
        CalendarBillOverlay(
            spec = spec,
            snapshot = snap,
            monthlyExpenseMinor = snap.monthExpenseMinor,
            monthlyIncomeMinor = snap.monthIncomeMinor,
            topCutoutClearance = LocalizedCutoutClearance(),
            onShiftMonth = {},
            onSelectDate = {},
            onSelectTransaction = {},
            onClose = {}
        )
    }

    @Test
    fun renderM3P0OuterHistoryFilter() = renderM3Screenshot(
        composeRule = composeRule,
        outputFileName = "m3_p0_outer_history_filter.png",
        requiredTag = "history_filter_overlay",
        minWidthPx = 1100,
        minHeightPx = 1700
    ) {
        HistoryFilterBatchOverlay(
            filter = TransactionFilter(
                keyword = "",
                datePreset = DateRangePreset.CURRENT_MONTH,
                type = TransactionType.EXPENSE
            ),
            results = M3RenderFixtures.dayGroups,
            expenseCategories = M3RenderFixtures.expenseTree,
            incomeCategories = M3RenderFixtures.incomeTree,
            isBatchMode = true,
            selectedBatchIds = setOf(108L, 107L),
            onQueryChange = {},
            onUpdateFilter = {},
            onResetFilter = {},
            onSelectTx = {},
            onEnterBatchMode = {},
            onExitBatchMode = {},
            onToggleBatchSelect = {},
            onSelectAllBatch = {},
            onBatchSoftDelete = {},
            onBatchUpdateCategory = { _, _ -> },
            onClose = {}
        )
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w946dp-h669dp-400dpi")
class M3P1InnerLandRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val topRightCutout = DisplayCutoutInfo(
        boundingRectsDp = listOf(CutoutBoundsDp(leftDp = 900f, topDp = 8f, rightDp = 928f, bottomDp = 36f))
    )

    @Test
    fun renderM3P1InnerLandStatsMonthly() = renderM3Screenshot(
        composeRule = composeRule,
        outputFileName = "m3_p1_inner_land_stats_monthly.png",
        requiredTag = "stats_dual_pane",
        minWidthPx = 2300,
        minHeightPx = 1600,
        cutoutInfo = topRightCutout
    ) {
        val spec = calculateAdaptiveLayoutSpec(946, 669, navRailSide = NavRailSide.RIGHT)
        RedesignAdaptiveLedgerScreen(
            spec = spec,
            isEntryActive = false,
            selectedTabIndex = 1,
            cutoutInfo = topRightCutout,
            isPreviewMode = false,
            statsContentOverride = { s, c ->
                StatisticsWorkspace(
                    spec = s,
                    stats = M3RenderFixtures.monthlyStatsState(),
                    topCutoutClearance = c,
                    onMonthClick = {},
                    onSelectPeriodMode = {},
                    onSelectFocusType = {},
                    onShiftYear = {},
                    onSelectTrendGranularity = {},
                    onSelectDrillPrimary = {},
                    onSelectDrillSub = {},
                    onSelectTrendDay = {},
                    onSelectTrendMonth = {},
                    onDrillIntoMonth = { _, _ -> },
                    onSelectTransaction = {}
                )
            }
        )
    }

    @Test
    fun renderM3P1InnerLandStatsYearly() = renderM3Screenshot(
        composeRule = composeRule,
        outputFileName = "m3_p1_inner_land_stats_yearly.png",
        requiredTag = "stats_yearly_bar_chart",
        minWidthPx = 2300,
        minHeightPx = 1600,
        cutoutInfo = topRightCutout
    ) {
        val spec = calculateAdaptiveLayoutSpec(946, 669, navRailSide = NavRailSide.RIGHT)
        RedesignAdaptiveLedgerScreen(
            spec = spec,
            isEntryActive = false,
            selectedTabIndex = 1,
            cutoutInfo = topRightCutout,
            isPreviewMode = false,
            statsContentOverride = { s, c ->
                StatisticsWorkspace(
                    spec = s,
                    stats = M3RenderFixtures.yearlyStatsState(),
                    topCutoutClearance = c,
                    onMonthClick = {},
                    onSelectPeriodMode = {},
                    onSelectFocusType = {},
                    onShiftYear = {},
                    onSelectTrendGranularity = {},
                    onSelectDrillPrimary = {},
                    onSelectDrillSub = {},
                    onSelectTrendDay = {},
                    onSelectTrendMonth = {},
                    onDrillIntoMonth = { _, _ -> },
                    onSelectTransaction = {}
                )
            }
        )
    }

    @Test
    fun renderM3P1InnerLandCalendar() = renderM3Screenshot(
        composeRule = composeRule,
        outputFileName = "m3_p1_inner_land_calendar.png",
        requiredTag = "calendar_dual_pane",
        minWidthPx = 2300,
        minHeightPx = 1600,
        cutoutInfo = topRightCutout
    ) {
        val spec = calculateAdaptiveLayoutSpec(946, 669, navRailSide = NavRailSide.RIGHT)
        val snap = M3RenderFixtures.calendarSnapshot()
        CalendarBillOverlay(
            spec = spec,
            snapshot = snap,
            monthlyExpenseMinor = snap.monthExpenseMinor,
            monthlyIncomeMinor = snap.monthIncomeMinor,
            topCutoutClearance = LocalizedCutoutClearance(),
            onShiftMonth = {},
            onSelectDate = {},
            onSelectTransaction = {},
            onClose = {}
        )
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w669dp-h946dp-400dpi")
class M3P2InnerPortRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun renderM3P2InnerPortStatsMonthly() = renderM3Screenshot(
        composeRule = composeRule,
        outputFileName = "m3_p2_inner_port_stats_monthly.png",
        requiredTag = "stats_single_pane",
        minWidthPx = 1600,
        minHeightPx = 2300
    ) {
        val spec = calculateAdaptiveLayoutSpec(669, 946, navRailSide = NavRailSide.RIGHT)
        RedesignAdaptiveLedgerScreen(
            spec = spec,
            isEntryActive = false,
            selectedTabIndex = 1,
            isPreviewMode = false,
            statsContentOverride = { s, c ->
                StatisticsWorkspace(
                    spec = s,
                    stats = M3RenderFixtures.monthlyStatsState(),
                    topCutoutClearance = c,
                    onMonthClick = {},
                    onSelectPeriodMode = {},
                    onSelectFocusType = {},
                    onShiftYear = {},
                    onSelectTrendGranularity = {},
                    onSelectDrillPrimary = {},
                    onSelectDrillSub = {},
                    onSelectTrendDay = {},
                    onSelectTrendMonth = {},
                    onDrillIntoMonth = { _, _ -> },
                    onSelectTransaction = {}
                )
            }
        )
    }

    @Test
    fun renderM3P2InnerPortCalendar() = renderM3Screenshot(
        composeRule = composeRule,
        outputFileName = "m3_p2_inner_port_calendar.png",
        requiredTag = "calendar_medium_portrait",
        minWidthPx = 1600,
        minHeightPx = 2300
    ) {
        val spec = calculateAdaptiveLayoutSpec(669, 946, navRailSide = NavRailSide.RIGHT)
        val snap = M3RenderFixtures.calendarSnapshot()
        CalendarBillOverlay(
            spec = spec,
            snapshot = snap,
            monthlyExpenseMinor = snap.monthExpenseMinor,
            monthlyIncomeMinor = snap.monthIncomeMinor,
            topCutoutClearance = LocalizedCutoutClearance(),
            onShiftMonth = {},
            onSelectDate = {},
            onSelectTransaction = {},
            onClose = {}
        )
    }

    @Test
    fun renderM3P2InnerPortCategoryManager() = renderM3Screenshot(
        composeRule = composeRule,
        outputFileName = "m3_p2_inner_port_category_manager.png",
        requiredTag = "category_management_section",
        minWidthPx = 1600,
        minHeightPx = 2300
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            CategoryManagementSection(
                expenseCategories = M3RenderFixtures.expenseTree,
                incomeCategories = M3RenderFixtures.incomeTree,
                onCreateCategory = { _, _, _, _ -> },
                onUpdateCategory = { _, _, _ -> },
                onReorderCategories = {},
                onQueryDeleteImpact = { CategoryDeleteImpact(0, 0, 0) },
                onDeleteCategory = { _, _, _ -> }
            )
        }
    }

    @Test
    fun renderM35P2InnerPortCategoryManagerSortMode() = renderM3Screenshot(
        composeRule = composeRule,
        outputFileName = "m35_p2_inner_port_category_manager_sort.png",
        requiredTag = "category_management_section",
        minWidthPx = 1600,
        minHeightPx = 2300
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            CategoryManagementSection(
                expenseCategories = M3RenderFixtures.expenseTree,
                incomeCategories = M3RenderFixtures.incomeTree,
                onCreateCategory = { _, _, _, _ -> },
                onUpdateCategory = { _, _, _ -> },
                onReorderCategories = {},
                onQueryDeleteImpact = { CategoryDeleteImpact(0, 0, 0) },
                onDeleteCategory = { _, _, _ -> },
                initialSortMode = true
            )
        }
    }
}
