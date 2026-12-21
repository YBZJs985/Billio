package com.foldledger.app.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.FoldingPosture
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.model.CalendarDayCell
import com.foldledger.app.core.model.DailyTrendPoint
import com.foldledger.app.core.model.MonthCalendarSnapshot
import com.foldledger.app.core.model.MonthlyStatsSnapshot
import com.foldledger.app.core.model.MonthlyTrendPoint
import com.foldledger.app.core.model.PeriodComparison
import com.foldledger.app.core.model.StatsPeriodMode
import com.foldledger.app.core.model.StatsUiState
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.core.model.TrendGranularity
import com.foldledger.app.core.model.YearMonthKey
import com.foldledger.app.core.model.YearlyStatsSnapshot
import com.foldledger.app.ui.calendar.CalendarBillOverlay
import com.foldledger.app.ui.statistics.StatisticsWorkspace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class EdgeScrollAndMotionIntegrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun roundedLazyList_keepsViewportBoundsAndLastItemReachable() {
        val state = LazyListState()
        val composed = mutableSetOf<String>()
        val rows = (1..1600).map { "账单条目 #$it" }

        composeRule.setContent {
            CompositionLocalProvider(LocalReduceMotion provides true) {
                Box(modifier = Modifier.size(360.dp, 320.dp)) {
                    EdgeAwareLazyListCard(
                        listState = state,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        bottomOuterMargin = 12.dp,
                        listTestTag = "edge_list_test"
                    ) {
                        items(rows, key = { it }) { label ->
                            SideEffect { composed += label }
                            Text(
                                text = label,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(34.dp)
                            )
                        }
                    }
                }
            }
        }

        val list = composeRule.onNodeWithTag("edge_list_test")
        val originalBounds = list.getBoundsInRoot()
        assertTrue(state.canScrollForward)
        composeRule.onNodeWithText("账单条目 #1").assertIsDisplayed()

        list.performScrollToIndex(rows.size / 2)
        assertEquals(originalBounds, list.getBoundsInRoot())
        list.performScrollToIndex(rows.lastIndex)
        val last = composeRule.onNodeWithText("账单条目 #1600")
        last.assertIsDisplayed()
        assertTrue(last.getBoundsInRoot().bottom <= originalBounds.bottom)
        composeRule.runOnIdle { assertTrue(composed.size < 100) }
        assertFalse(state.canScrollForward)
        assertEquals(originalBounds, list.getBoundsInRoot())

    }

    @Test
    @Config(sdk = [35], qualifiers = "w860dp-h608dp")
    fun managementToolbarKeepsControlsGroupedAtBothWidths() {
        var width by mutableStateOf(380.dp)
        composeRule.setContent {
            Box(Modifier.width(width)) {
                FoldLedgerWorkspaceToolbar(
                    title = { Text("分类管理") },
                    selector = { Text("收支", modifier = Modifier.width(120.dp)) }
                ) {
                    FoldLedgerToolbarAction("整理(5)", {})
                    FoldLedgerToolbarAction("模板", {})
                    FoldLedgerToolbarAction("排序", {})
                    FoldLedgerToolbarAction("+ 一级", {})
                }
            }
        }
        fun bounds(label: String) = composeRule.onNodeWithText(label).getBoundsInRoot()
        assertTrue(bounds("整理(5)").top > bounds("收支").bottom)
        assertEquals(bounds("整理(5)").top, bounds("模板").top)
        assertEquals(bounds("模板").top, bounds("+ 一级").top)
        width = 730.dp
        assertTrue(bounds("整理(5)").left > bounds("收支").right)
        assertTrue(bounds("收支").top < bounds("整理(5)").bottom)
        assertEquals(bounds("整理(5)").top, bounds("+ 一级").top)
    }

    @Test
    fun statisticsAndCalendarOverlays_switchPeriodsMonthsAndDatesSmoothly() {
        val p0Spec = calculateAdaptiveLayoutSpec(412, 915, FoldingPosture.Flat, NavRailSide.RIGHT)
        val ym = YearMonthKey(2026, 12)
        var periodMode by mutableStateOf(StatsPeriodMode.MONTHLY)
        var shiftedMonths = 0
        var selectedDate by mutableStateOf(LocalDate.of(2026, 12, 4))
        var showStats by mutableStateOf(true)

        val stats = StatsUiState(
            periodMode = periodMode,
            focusType = TransactionType.EXPENSE,
            selectedYear = 2026,
            trendGranularity = TrendGranularity.DAILY,
            monthlyStats = MonthlyStatsSnapshot(
                yearMonth = ym,
                totalIncomeMinor = 50000L,
                totalExpenseMinor = 12500L,
                netBalanceMinor = 37500L,
                dailyAvgExpenseMinor = 3125L,
                averageDivisorDays = 4,
                txCount = 4,
                comparison = PeriodComparison(
                    currentRangeLabel = "12月1日-4日",
                    previousRangeLabel = "11月1日-4日",
                    previousExpenseMinor = 10000L,
                    previousIncomeMinor = 40000L,
                    expenseDeltaMinor = 2500L,
                    expenseChangeRatio = 0.25,
                    incomeDeltaMinor = 10000L,
                    balanceDeltaMinor = 7500L,
                    isMonthToDate = true
                ),
                categoryRankings = emptyList(),
                dailyPoints = (1..4).map { d ->
                    DailyTrendPoint(LocalDate.of(2026, 12, d), d, 2500L * d, 0L, 1)
                }
            ),
            yearlyStats = YearlyStatsSnapshot(
                year = 2026,
                totalIncomeMinor = 300000L,
                totalExpenseMinor = 100000L,
                netBalanceMinor = 200000L,
                monthlyAvgExpenseMinor = 8333L,
                monthlyPoints = (1..12).map { m ->
                    MonthlyTrendPoint(YearMonth.of(2026, m), m, 8000L, 25000L, 17000L, 3)
                }
            )
        )

        val calCells = (1..35).map { idx ->
            val day = ((idx - 1) % 31) + 1
            CalendarDayCell(
                date = LocalDate.of(2026, 12, day),
                inCurrentMonth = idx <= 31,
                totalExpenseMinor = if (idx == 4) 6800L else 0L,
                totalIncomeMinor = 0L,
                txCount = if (idx == 4) 1 else 0,
                primaryExpenseEvent = null
            )
        }

        composeRule.setContent {
            CompositionLocalProvider(LocalReduceMotion provides false) {
                Box(modifier = Modifier.size(412.dp, 915.dp)) {
                    if (showStats) {
                        StatisticsWorkspace(
                            spec = p0Spec,
                            stats = stats.copy(periodMode = periodMode),
                            topCutoutClearance = LocalizedCutoutClearance(),
                            onMonthClick = {},
                            onSelectPeriodMode = { periodMode = it },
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
                    } else {
                        CalendarBillOverlay(
                            spec = p0Spec,
                            snapshot = MonthCalendarSnapshot(
                                yearMonth = ym,
                                cells = calCells,
                                selectedDate = selectedDate,
                                selectedDayExpenseMinor = 0L,
                                selectedDayIncomeMinor = 0L,
                                selectedDayGroups = emptyList(),
                                monthExpenseMinor = 6800L,
                                monthIncomeMinor = 0L
                            ),
                            topCutoutClearance = LocalizedCutoutClearance(),
                            onShiftMonth = { shiftedMonths += it.toInt() },
                            onSelectDate = { selectedDate = it },
                            onSelectTransaction = {},
                            onClose = {}
                        )
                    }
                }
            }
        }

        // 统计页分段器切换：月度 -> 年度 -> 趋势
        composeRule.onNodeWithText("年度").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(StatsPeriodMode.YEARLY, periodMode)

        composeRule.onNodeWithText("趋势").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(StatsPeriodMode.TREND, periodMode)

        // 切换验证日历页切月与选日期
        showStats = false
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("上个月").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(-1, shiftedMonths)

        composeRule.onNodeWithTag("calendar_day_2026-12-08").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(LocalDate.of(2026, 12, 8), selectedDate)
    }
}
