package com.foldledger.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.data.CategoryDeleteImpact
import com.foldledger.app.core.data.LedgerRepository
import com.foldledger.app.core.database.dao.PrimaryCategoryTotalProjection
import com.foldledger.app.core.database.dao.SubCategoryTotalProjection
import com.foldledger.app.core.database.dao.TypeTotalProjection
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.NoteUsageStatEntity
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.designsystem.FoldLedgerTheme
import com.foldledger.app.core.model.NoteSuggestionItem
import com.foldledger.app.core.model.PendingAutoRecordStatus
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class AdaptiveAppShellTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun createViewModel(): MainShellViewModel {
        return MainShellViewModel(
            savedStateHandle = SavedStateHandle(),
            ledgerRepository = FakeLedgerRepository()
        )
    }

    @Test
    fun outerScreenPortrait_showsBottomBarAndExpandableQuickEntry() {
        val vm = createViewModel()
        composeRule.setContent {
            val uiState by vm.uiState.collectAsStateWithLifecycle()
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(390.dp, 571.dp))
            ) {
                val spec = calculateAdaptiveLayoutSpec(390, 571, navRailSide = uiState.navRailSide)
                FoldLedgerTheme(adaptiveSpec = spec) {
                    AdaptiveAppShell(
                        uiState = uiState,
                        onSelectDestination = vm::selectDestination,
                        onToggleQuickEntry = vm::setPanelExpanded,
                        onDraftTypeChange = vm::updateDraftType,
                        onDraftAmountChange = vm::updateDraftAmount,
                        onDraftNoteChange = vm::updateDraftNote,
                        onClearDraft = vm::clearDraft,
                        onNavRailSideChange = vm::setNavRailSide
                    )
                }
            }
        }

        composeRule.onNodeWithTag("nav_bottom_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("fab_quick_entry").assertIsDisplayed()
        composeRule.onNodeWithTag("dual_pane_container").assertDoesNotExist()

        composeRule.onNodeWithTag("fab_quick_entry").performClick()
        composeRule.onNodeWithTag("quick_entry_overlay_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_draft_ready").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun innerScreenLandscape_defaultsToRightNavRailAndDynamicComplementaryDualPane() {
        val vm = createViewModel()
        composeRule.setContent {
            val uiState by vm.uiState.collectAsStateWithLifecycle()
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(946.dp, 669.dp))
            ) {
                val spec = calculateAdaptiveLayoutSpec(946, 669, navRailSide = uiState.navRailSide)
                FoldLedgerTheme(adaptiveSpec = spec) {
                    AdaptiveAppShell(
                        uiState = uiState,
                        onSelectDestination = vm::selectDestination,
                        onToggleQuickEntry = vm::setPanelExpanded,
                        onDraftTypeChange = vm::updateDraftType,
                        onDraftAmountChange = vm::updateDraftAmount,
                        onDraftNoteChange = vm::updateDraftNote,
                        onClearDraft = vm::clearDraft,
                        onNavRailSideChange = vm::setNavRailSide
                    )
                }
            }
        }

        composeRule.onNodeWithTag("nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("dual_pane_container").assertIsDisplayed()
        composeRule.onNodeWithTag("secondary_pane_quick_entry").assertIsDisplayed()

        // 验证默认导航栏位于内容双栏区域的右侧
        val railBoundsDefault: Rect = composeRule.onNodeWithTag("nav_rail").fetchSemanticsNode().boundsInRoot
        val dualBoundsDefault: Rect = composeRule.onNodeWithTag("dual_pane_container").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected nav_rail on RIGHT, rail=$railBoundsDefault dual=$dualBoundsDefault",
            railBoundsDefault.left >= dualBoundsDefault.right - 1f
        )

        // 切换到统计：右栏动态变为统计详细分析
        composeRule.onNodeWithTag(AppDestination.STATS.testTag).performClick()
        composeRule.onNodeWithTag("secondary_pane_stats_detail").assertIsDisplayed()
        composeRule.onNodeWithTag("secondary_pane_quick_entry").assertDoesNotExist()

        // 切换到设置：右栏动态变为设置详情，并将侧边导航栏切换至左侧
        composeRule.onNodeWithTag(AppDestination.SETTINGS.testTag).performClick()
        composeRule.onNodeWithTag("secondary_pane_settings_detail").assertIsDisplayed()
        composeRule.onNodeWithTag("toggle_nav_rail_left").performClick()

        val railBoundsLeft: Rect = composeRule.onNodeWithTag("nav_rail").fetchSemanticsNode().boundsInRoot
        val dualBoundsLeft: Rect = composeRule.onNodeWithTag("dual_pane_container").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected nav_rail switched to LEFT, rail=$railBoundsLeft dual=$dualBoundsLeft",
            railBoundsLeft.right <= dualBoundsLeft.left + 1f
        )
    }

    @Test
    fun innerScreenPortrait_usesMediumPortraitReorganizedLayout() {
        val vm = createViewModel()
        composeRule.setContent {
            val uiState by vm.uiState.collectAsStateWithLifecycle()
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(669.dp, 946.dp))
            ) {
                val spec = calculateAdaptiveLayoutSpec(669, 946, navRailSide = uiState.navRailSide)
                FoldLedgerTheme(adaptiveSpec = spec) {
                    AdaptiveAppShell(
                        uiState = uiState,
                        onSelectDestination = vm::selectDestination,
                        onToggleQuickEntry = vm::setPanelExpanded,
                        onDraftTypeChange = vm::updateDraftType,
                        onDraftAmountChange = vm::updateDraftAmount,
                        onDraftNoteChange = vm::updateDraftNote,
                        onClearDraft = vm::clearDraft,
                        onNavRailSideChange = vm::setNavRailSide
                    )
                }
            }
        }

        composeRule.onNodeWithTag("nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("dual_pane_container").assertDoesNotExist()
        composeRule.onNodeWithTag("adaptive_metrics_card").assertTextContains("分类列数: 6", substring = true)
    }

    @Test
    fun compactPhoneWithLargeFont_keepsActionsReachable_andUnfoldPreservesDraft() {
        val vm = createViewModel()
        var windowSize by mutableStateOf(DpSize(360.dp, 640.dp))

        composeRule.setContent {
            val uiState by vm.uiState.collectAsStateWithLifecycle()
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(windowSize) then
                    DeviceConfigurationOverride.FontScale(1.3f)
            ) {
                val spec = calculateAdaptiveLayoutSpec(
                    windowWidthDp = windowSize.width.value.toInt(),
                    windowHeightDp = windowSize.height.value.toInt(),
                    navRailSide = uiState.navRailSide
                )
                FoldLedgerTheme(adaptiveSpec = spec) {
                    AdaptiveAppShell(
                        uiState = uiState,
                        onSelectDestination = vm::selectDestination,
                        onToggleQuickEntry = vm::setPanelExpanded,
                        onDraftTypeChange = vm::updateDraftType,
                        onDraftAmountChange = vm::updateDraftAmount,
                        onDraftNoteChange = vm::updateDraftNote,
                        onClearDraft = vm::clearDraft,
                        onNavRailSideChange = vm::setNavRailSide
                    )
                }
            }
        }

        composeRule.onNodeWithTag("fab_quick_entry").performClick()
        composeRule.onNodeWithTag("input_draft_amount").performTextInput("38.50")
        composeRule.onNodeWithTag("input_draft_note").performTextInput("手冲咖啡")
        composeRule.onNodeWithTag("btn_draft_ready").performScrollTo().assertIsDisplayed()

        // 模拟从外屏/直板竖屏展开为内屏横屏
        windowSize = DpSize(946.dp, 669.dp)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("dual_pane_container").assertIsDisplayed()
        composeRule.onNodeWithTag("input_draft_amount").assertTextContains("38.50")
        composeRule.onNodeWithTag("input_draft_note").assertTextContains("手冲咖啡")
    }

    private class FakeLedgerRepository : LedgerRepository {
        override fun observePrimaryCategories(type: TransactionType): Flow<List<CategoryEntity>> =
            flowOf(emptyList())

        override fun observeSubCategories(parentId: Long): Flow<List<CategoryEntity>> =
            flowOf(emptyList())

        override fun observeAllActiveCategories(): Flow<List<CategoryEntity>> =
            flowOf(emptyList())

        override fun observeRecentTransactions(limit: Int): Flow<List<TransactionEntity>> =
            flowOf(emptyList())

        override fun observeMonthTransactions(yearMonth: YearMonth): Flow<List<TransactionEntity>> =
            flowOf(emptyList())

        override fun observeTransactionsByDateRange(startEpochMs: Long, endEpochMs: Long): Flow<List<TransactionEntity>> =
            flowOf(emptyList())

        override fun observeLedgerMonth(boundariesEpochMs: List<Long>, previousStart: Long, previousEnd: Long) =
            flowOf(com.foldledger.app.core.data.LedgerMonthData(emptyList(), emptyList(), emptyList()))

        override fun observeMonthSpend(boundariesEpochMs: List<Long>) = observeStatsBuckets(boundariesEpochMs)
        override fun observeStatsBuckets(boundariesEpochMs: List<Long>) =
            flowOf(emptyList<com.foldledger.app.core.database.dao.StatsBucketTotal>())

        override fun observeStatsDetails(
            start: Long, end: Long, type: TransactionType?, primaryId: Long?, subId: Long?,
            limit: Int, cursor: com.foldledger.app.core.model.StatsDetailCursor?, directOnly: Boolean
        ) = flowOf(emptyList<TransactionEntity>())

        override fun observeYearTransactions(year: Int): Flow<List<TransactionEntity>> =
            flowOf(emptyList())

        override fun observeTypeTotals(startEpochMs: Long, endEpochMs: Long): Flow<List<TypeTotalProjection>> =
            flowOf(emptyList())

        override fun observePrimaryCategoryTotals(
            type: TransactionType,
            startEpochMs: Long,
            endEpochMs: Long
        ): Flow<List<PrimaryCategoryTotalProjection>> = flowOf(emptyList())

        override fun observeSubCategoryTotals(
            type: TransactionType,
            primaryCategoryId: Long,
            startEpochMs: Long,
            endEpochMs: Long
        ): Flow<List<SubCategoryTotalProjection>> = flowOf(emptyList())

        override fun observeSearchTransactions(keyword: String, limit: Int): Flow<List<TransactionEntity>> =
            flowOf(emptyList())

        override fun observeFilteredTransactions(
            startEpochMs: Long?,
            endEpochMs: Long?,
            type: TransactionType?,
            primaryCategoryId: Long?,
            subCategoryId: Long?,
            minAmountMinor: Long?,
            maxAmountMinor: Long?,
            keyword: String?,
            limit: Int
        ): Flow<List<TransactionEntity>> = flowOf(emptyList())

        override fun observeActiveTransactionCount(): Flow<Int> = flowOf(0)

        override fun observeNoteSuggestions(categoryId: Long, limit: Int): Flow<List<NoteUsageStatEntity>> =
            flowOf(emptyList())

        override fun observeMergedNoteSuggestions(
            primaryCategoryId: Long,
            subCategoryId: Long?,
            limit: Int
        ): Flow<List<NoteSuggestionItem>> = flowOf(emptyList())

        override fun observePendingAutoRecords(
            status: PendingAutoRecordStatus
        ): Flow<List<PendingAutoRecordEntity>> = flowOf(emptyList())

        override suspend fun getActiveCategoryCount(): Int = 0

        override suspend fun ensureDefaultCategoriesSeeded() = Unit

        override suspend fun recordTransaction(
            type: TransactionType,
            amountMinor: Long,
            primaryCategoryId: Long,
            subCategoryId: Long?,
            note: String,
            occurredAtEpochMs: Long,
            source: TransactionSource,
            iconChoice: com.foldledger.app.core.data.IconChoice?
        ): Long = 0L

        override suspend fun updateTransaction(
            id: Long,
            type: TransactionType,
            amountMinor: Long,
            primaryCategoryId: Long,
            subCategoryId: Long?,
            note: String,
            occurredAtEpochMs: Long,
            iconChoice: com.foldledger.app.core.data.IconChoice?
        ) = Unit

        override suspend fun softDeleteTransaction(id: Long): Boolean = false

        override suspend fun restoreTransaction(id: Long): Boolean = false

        override suspend fun softDeleteActiveIds(ids: List<Long>): List<Long> = emptyList()

        override suspend fun restoreTransactionsBatch(ids: List<Long>): Int = 0

        override suspend fun batchUpdateTransactionCategory(
            ids: List<Long>,
            primaryCategoryId: Long,
            subCategoryId: Long?
        ): Int = 0

        override suspend fun createCategory(
            type: TransactionType,
            parentId: Long?,
            name: String,
            iconKey: String,
            colorToken: String
        ): Long = 0L

        override suspend fun renameCategory(id: Long, newName: String, iconKey: String?) = Unit

        override suspend fun updateCategory(id: Long, newName: String, iconKey: String) = Unit

        override suspend fun reorderCategories(orderedIds: List<Long>) = Unit

        override suspend fun getCategoryDeleteImpact(categoryId: Long): CategoryDeleteImpact =
            CategoryDeleteImpact(0, 0, 0)

        override suspend fun deleteCategorySafely(
            sourceCategoryId: Long,
            reassignTargetPrimaryId: Long?,
            reassignTargetSubId: Long?
        ) = Unit
    }
}
