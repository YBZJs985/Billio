package com.foldledger.app.ui.insights

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.FoldingPosture
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.data.AnnualHistory
import com.foldledger.app.core.data.AnnualItems
import com.foldledger.app.core.data.AnnualReport
import com.foldledger.app.core.data.annual.AnnualSemanticAnalyzer
import com.foldledger.app.core.data.annual.AnnualTagEngine
import com.foldledger.app.core.data.cost.CostReliability
import com.foldledger.app.core.data.cost.LivingCostPeriod
import com.foldledger.app.core.data.cost.LivingCostReport
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.designsystem.FoldLedgerTheme
import com.foldledger.app.core.model.ReportComparison
import com.foldledger.app.core.model.ReportPoint
import com.foldledger.app.core.model.ReportRange
import com.foldledger.app.core.model.ReportTotals
import com.foldledger.app.core.model.StatisticsReport
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.FoldLedgerEntryDateTimePicker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class AnnualReportAdaptiveDarkModeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun buildSampleReport(): AnnualReport {
        val zone = ZoneId.systemDefault()
        val start = LocalDate.of(2026, 1, 1)
        val through = LocalDate.of(2026, 12, 31)
        val categories = mapOf(
            1L to CategoryEntity(id = 1L, name = "数码", type = TransactionType.EXPENSE, iconKey = "digital", colorToken = "gold", parentId = null, sortOrder = 1, createdAtEpochMs = 0L, updatedAtEpochMs = 0L),
            2L to CategoryEntity(id = 2L, name = "餐饮", type = TransactionType.EXPENSE, iconKey = "food", colorToken = "gold", parentId = null, sortOrder = 2, createdAtEpochMs = 0L, updatedAtEpochMs = 0L),
            3L to CategoryEntity(id = 3L, name = "旅行", type = TransactionType.EXPENSE, iconKey = "travel", colorToken = "gold", parentId = null, sortOrder = 3, createdAtEpochMs = 0L, updatedAtEpochMs = 0L)
        )
        val txs = mutableListOf<TransactionEntity>()
        var id = 1L
        for (m in 1..12) {
            txs += TransactionEntity(
                id = id++,
                type = TransactionType.EXPENSE,
                amountMinor = 180_000L,
                primaryCategoryId = 1L,
                subCategoryId = null,
                note = "Claude Pro 订阅",
                occurredAtEpochMs = LocalDateTime.of(2026, m, 8, 10, 30).atZone(zone).toInstant().toEpochMilli(),
                createdAtEpochMs = 0L,
                updatedAtEpochMs = 0L
            )
            txs += TransactionEntity(
                id = id++,
                type = TransactionType.EXPENSE,
                amountMinor = 3_800L,
                primaryCategoryId = 2L,
                subCategoryId = null,
                note = "瑞幸生椰拿铁",
                occurredAtEpochMs = LocalDateTime.of(2026, m, 15, 9, 15).atZone(zone).toInstant().toEpochMilli(),
                createdAtEpochMs = 0L,
                updatedAtEpochMs = 0L
            )
        }
        val totalExpense = txs.sumOf { it.amountMinor }
        val profile = AnnualSemanticAnalyzer.analyze(
            year = 2026,
            startDate = start,
            throughDate = through,
            zone = zone,
            netExpenseTransactions = txs,
            totalIncomeMinor = 18_000_000L,
            totalRefundMinor = 12_000L,
            refundTxCount = 1,
            categoriesById = categories,
            paidSubscriptions = emptyList(),
            subscriptionsById = emptyMap(),
            trackedLifecycleItems = 2,
            previousYearNetExpenses = emptyList()
        )
        val tags = AnnualTagEngine.evaluate(profile)
        val range = ReportRange.year(2026)
        val points = (1..12).map { m ->
            val ym = YearMonth.of(2026, m)
            ReportPoint(
                start = ym.atDay(1),
                end = ym.plusMonths(1).atDay(1),
                expense = 183_800L,
                income = 1_500_000L,
                expenseCount = 2,
                incomeCount = 1
            )
        }
        val totals = ReportTotals(expense = totalExpense, income = 18_000_000L)
        val prevRange = ReportRange.year(2025)
        val livingCost = LivingCostReport(
            period = LivingCostPeriod.CUSTOM,
            anchorToday = through,
            startDate = start,
            endDate = through,
            periodDays = 365,
            spanDays = 365,
            txCount = txs.size,
            reliability = CostReliability.RELIABLE,
            actualTotalMinor = totalExpense,
            actualDailyMinor = totalExpense / 365L,
            totalDailyMinor = totalExpense / 365L,
            totalMonthlyMinor = totalExpense / 12L,
            fixedDailyMinor = 0L,
            fixedMonthlyMinor = 0L,
            fixedYearlyMinor = 0L,
            subDailyTotal = 0L,
            subMonthlyTotal = 0L,
            subYearlyTotal = 0L,
            recurringTxDailyMinor = 0L,
            variableDailyMinor = totalExpense / 365L,
            essentialVarDaily = 125L,
            discretionaryVarDaily = totalExpense / 365L - 125L,
            unclassifiedVarDaily = 0L,
            deduplicatedSubCount = 0,
            deduplicatedSubMinor = 0L,
            oneOffThresholdMinor = 100_000L,
            oneOffItems = emptyList(),
            isolatedOneOffSumMinor = 0L,
            includedOneOffSumMinor = 0L,
            includedOneOffDailyMinor = 0L,
            categories = emptyList(),
            subRows = emptyList(),
            recurringTransactions = emptyList(),
            prevStartDate = LocalDate.of(2025, 1, 1),
            prevEndDate = LocalDate.of(2025, 12, 31),
            hasPrevComparison = false,
            prevDailyMinor = 0L,
            deltaDailyMinor = null,
            deltaPctTenths = null,
            trendPoints = emptyList(),
            trendBaselineDailyMinor = 0L,
            insights = emptyList()
        )
        return AnnualReport(
            year = 2026,
            through = through,
            ledger = StatisticsReport(
                range = range,
                totals = totals,
                averageExpense = totalExpense / 365L,
                rankings = emptyMap(),
                points = points,
                comparison = ReportComparison(
                    current = range,
                    previous = prevRange,
                    currentTotals = totals,
                    previousTotals = ReportTotals(0L, 0L),
                    currentCategories = emptyMap(),
                    previousCategories = emptyMap()
                )
            ),
            costs = livingCost,
            items = AnnualItems(acquisitions = 2, dispositions = 0, linkedExpenses = null, recovered = null, sampledItems = 2),
            history = AnnualHistory(
                visibleBills = txs.size,
                grossCashExpense = totalExpense,
                cashRefunds = 12_000L,
                refundTxCount = 1,
                workProfile = null,
                subscriptions = emptyList(),
                subscriptionsById = emptyMap(),
                prices = emptyList(),
                netExpenseTransactions = txs,
                prevYearNetExpenseTransactions = emptyList(),
                categoriesById = categories
            ),
            semantic = profile,
            tags = tags
        )
    }

    @Test
    fun annualPosterStudio_p0OuterPortraitLight_rendersAndShowsActions() {
        val report = buildSampleReport()
        val spec = calculateAdaptiveLayoutSpec(360, 640, FoldingPosture.Flat)
        composeRule.setContent {
            FoldLedgerTheme(adaptiveSpec = spec, darkTheme = false) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(360.dp, 640.dp))) {
                    Box(Modifier.fillMaxSize()) {
                        AnnualPosterStudioWorkspace(
                            report = report,
                            spec = spec,
                            clearance = LocalizedCutoutClearance(),
                            onBack = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("年度海报定制").assertIsDisplayed()
        composeRule.onNodeWithTag("annual_poster_preview_card").assertIsDisplayed()
        composeRule.onNodeWithTag("annual_poster_save").assertIsDisplayed()
    }

    @Test
    fun annualPosterStudio_p1InnerLandscapeDark_rendersSplitStudio() {
        val report = buildSampleReport()
        val spec = calculateAdaptiveLayoutSpec(840, 594, FoldingPosture.Flat)
        composeRule.setContent {
            FoldLedgerTheme(adaptiveSpec = spec, darkTheme = true) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(840.dp, 594.dp))) {
                    Box(Modifier.fillMaxSize()) {
                        AnnualPosterStudioWorkspace(
                            report = report,
                            spec = spec,
                            clearance = LocalizedCutoutClearance(),
                            onBack = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("年度海报定制").assertIsDisplayed()
        composeRule.onNodeWithTag("annual_poster_preview_card").assertIsDisplayed()
        composeRule.onNodeWithTag("annual_poster_save").assertIsDisplayed()
    }

    @Test
    fun annualPosterStudio_p2InnerPortraitDark_rendersAdaptiveGrid() {
        val report = buildSampleReport()
        val spec = calculateAdaptiveLayoutSpec(594, 840, FoldingPosture.Flat)
        composeRule.setContent {
            FoldLedgerTheme(adaptiveSpec = spec, darkTheme = true) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(594.dp, 840.dp))) {
                    Box(Modifier.fillMaxSize()) {
                        AnnualPosterStudioWorkspace(
                            report = report,
                            spec = spec,
                            clearance = LocalizedCutoutClearance(),
                            onBack = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("年度海报定制").assertIsDisplayed()
        composeRule.onNodeWithTag("annual_poster_preview_card").assertIsDisplayed()
        composeRule.onNodeWithTag("annual_poster_save").assertIsDisplayed()
    }

    @Test
    fun hierarchicalEntryDateTimePicker_drillsDownDayMonthYearAndSwitchesTime() {
        var picked: LocalDateTime? = null
        val initial = LocalDateTime.of(2026, 6, 15, 14, 30)
        val spec = calculateAdaptiveLayoutSpec(412, 820, FoldingPosture.Flat)
        composeRule.setContent {
            FoldLedgerTheme(adaptiveSpec = spec, darkTheme = true) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(412.dp, 820.dp))) {
                    FoldLedgerEntryDateTimePicker(
                        title = "记账时间",
                        initialDateTime = initial,
                        onPick = { picked = it },
                        onDismiss = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hierarchical_date_header_btn").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1月").assertIsDisplayed()

        composeRule.onNodeWithTag("hierarchical_date_header_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2026").assertIsDisplayed()

        composeRule.onNodeWithTag("entry_picker_time_tab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("12:30").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("确定").performClick()
        composeRule.waitForIdle()

        assertTrue(picked != null)
        assertEquals(12, picked?.hour)
        assertEquals(30, picked?.minute)
    }
}
