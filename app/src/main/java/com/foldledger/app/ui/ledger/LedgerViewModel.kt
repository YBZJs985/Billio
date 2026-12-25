package com.foldledger.app.ui.ledger

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.data.CalendarAggregator
import com.foldledger.app.core.data.CategoryDeleteImpact
import com.foldledger.app.core.data.CategoryOperationPreview
import com.foldledger.app.core.data.LedgerRepository
import com.foldledger.app.core.data.SearchRefunds
import com.foldledger.app.core.data.StatisticsAggregator
import com.foldledger.app.core.data.UserPreferencesStore
import com.foldledger.app.core.data.assets.AssetAccountRepository
import com.foldledger.app.core.data.assets.AssetPortfolioSnapshot
import com.foldledger.app.core.data.ledgerbook.LedgerBookOverview
import com.foldledger.app.core.data.ledgerbook.LedgerBookPresets
import com.foldledger.app.core.data.ledgerbook.LedgerBookRepository
import com.foldledger.app.core.data.sumMinorOf
import com.foldledger.app.core.database.dao.TypeTotalProjection
import com.foldledger.app.core.database.dao.StatsBucketTotal
import com.foldledger.app.core.model.MonthlyStatsSnapshot
import com.foldledger.app.core.model.MonthlyTrendPoint
import com.foldledger.app.core.model.YearlyStatsSnapshot
import com.foldledger.app.core.model.StatsUiState
import com.foldledger.app.core.model.StatsDetailScope
import com.foldledger.app.core.model.StatsDetailCursor
import com.foldledger.app.core.model.StatsDetailPage
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewDayGroup
import com.foldledger.app.ui.designpreview.redesign.RedesignCategoryBreakdown
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.DateRangePreset
import com.foldledger.app.core.model.DeletedTransactionUndo
import com.foldledger.app.core.model.LedgerDataMapper
import com.foldledger.app.core.model.LedgerUiState
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.StatsPeriodMode
import com.foldledger.app.core.model.TransactionFilter
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.core.model.TrendGranularity
import com.foldledger.app.core.model.YearMonthKey
import com.foldledger.app.ui.designpreview.PreviewEntryDraft
import com.foldledger.app.ui.designpreview.PreviewTransaction
import com.foldledger.app.ui.designpreview.redesign.evaluateExpression
import com.foldledger.app.ui.designpreview.redesign.normalizeAmountInput
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

private const val STATS_PAGE_SIZE = 40
private const val KEY_SELECTED_YEAR = "ledger_selected_year"
private const val KEY_SELECTED_MONTH = "ledger_selected_month"
internal const val INSIGHTS_TAB = 4
private const val KEY_SELECTED_TAB = "ledger_selected_tab"
private const val KEY_ENTRY_ACTIVE = "ledger_entry_active"
private const val KEY_DRAFT_JSON = "ledger_draft_json"
private const val KEY_STATS_PERIOD_MODE = "stats_period_mode"
private const val KEY_STATS_FOCUS_TYPE = "stats_focus_type"
private const val KEY_STATS_YEAR = "stats_selected_year"
private const val KEY_STATS_TREND_GRANULARITY = "stats_trend_granularity"
private const val KEY_STATS_DRILL_PRIMARY_ID = "stats_drill_primary_id"
private const val KEY_CALENDAR_OPEN = "ledger_calendar_open"
private const val KEY_CALENDAR_DATE = "ledger_calendar_date"
private const val KEY_FILTER_PRESET = "history_filter_preset"
private const val KEY_FILTER_TYPE = "history_filter_type"
private const val KEY_FILTER_PRIMARY_ID = "history_filter_primary_id"
private const val KEY_FILTER_SUB_ID = "history_filter_sub_id"
private const val KEY_FILTER_KEYWORD = "history_filter_keyword"
private const val KEY_SEARCH_OPEN = "ledger_search_open"
private const val KEY_FILTER_CUSTOM_START = "history_filter_custom_start"
private const val KEY_FILTER_CUSTOM_END = "history_filter_custom_end"
private const val KEY_FILTER_MIN_MINOR = "history_filter_min_minor"
private const val KEY_FILTER_MAX_MINOR = "history_filter_max_minor"

@OptIn(ExperimentalCoroutinesApi::class)
class LedgerViewModel(
    private val ledgerRepository: LedgerRepository,
    private val preferencesStore: UserPreferencesStore,
    private val savedStateHandle: SavedStateHandle,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val legacyYearStatistics: Boolean = true,
    private val ledgerBookRepository: LedgerBookRepository? = null,
    private val assetAccountRepository: AssetAccountRepository? = null
) : ViewModel() {

    private val json = Json { ignoreUnknownKeys = true }

    private val monthStartDayFlow = preferencesStore.budget
        .map { com.foldledger.app.core.model.BillingMonthCycle.clampFirstDay(it.firstDay) }
        .distinctUntilChanged()
    val monthStartDay: StateFlow<Int> = monthStartDayFlow.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        1
    )

    private val currentYearMonth: YearMonth
        get() = com.foldledger.app.core.model.BillingMonthCycle.monthOf(LocalDate.now(clock), monthStartDay.value)

    private val hadSavedMonth = savedStateHandle.get<Int>(KEY_SELECTED_YEAR) != null &&
        savedStateHandle.get<Int>(KEY_SELECTED_MONTH) != null
    private val selectedMonth = MutableStateFlow(restoreInitialMonth())
    private val selectedTab = MutableStateFlow((savedStateHandle.get<Int>(KEY_SELECTED_TAB) ?: 0).coerceIn(0, INSIGHTS_TAB))
    val activeTabIndex = selectedTab.asStateFlow()
    private val isEntryActive = MutableStateFlow(savedStateHandle.get<Boolean>(KEY_ENTRY_ACTIVE) ?: false)
    private val isImeNoteOpen = MutableStateFlow(false)
    private val isSearchOpen = MutableStateFlow(savedStateHandle.get<Boolean>(KEY_SEARCH_OPEN) ?: false)
    private val searchQuery = MutableStateFlow(savedStateHandle.get<String>(KEY_FILTER_KEYWORD) ?: "")
    private val isCalendarOpen = MutableStateFlow(savedStateHandle.get<Boolean>(KEY_CALENDAR_OPEN) ?: false)
    private val selectedCalendarDate = MutableStateFlow(restoreCalendarDate())
    private val historyFilterState = MutableStateFlow(restoreInitialFilter())
    private val isBatchSelectionMode = MutableStateFlow(false)
    private val selectedBatchTxIds = MutableStateFlow<Set<Long>>(emptySet())
    private val isSeeded = MutableStateFlow(false)
    private val isSubmitting = MutableStateFlow(false)
    private val savedEntries = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
    val changedBill = MutableStateFlow<Pair<Long, Long>?>(null)
    val entrySaved = savedEntries.asSharedFlow()
    private val recordedEntries = kotlinx.coroutines.channels.Channel<Long>(kotlinx.coroutines.channels.Channel.BUFFERED)
    val entryRecorded = recordedEntries.receiveAsFlow()
    private var lifecycleEntry = false
    private val restoredEntries = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val entryRestored = restoredEntries.asSharedFlow()
    private val deleteMutex = kotlinx.coroutines.sync.Mutex()
    private var deletionSequence = 0L
    private val undoBanner = MutableStateFlow<DeletedTransactionUndo?>(null)
    private val errorMessage = MutableStateFlow<String?>(null)
    private val draftState = MutableStateFlow(restoreInitialDraft())

    private val statsPeriodMode = MutableStateFlow(restoreStatsPeriodMode())
    private val statsFocusType = MutableStateFlow(restoreStatsFocusType())
    private val statsSelectedYear = MutableStateFlow(savedStateHandle.get<Int>(KEY_STATS_YEAR) ?: selectedMonth.value.year)
    private val statsTrendGranularity = MutableStateFlow(restoreStatsTrendGranularity())
    private val statsSelectedPrimaryId = MutableStateFlow(savedStateHandle.get<Long>(KEY_STATS_DRILL_PRIMARY_ID))
    private val statsSelectedSubId = MutableStateFlow<Long?>(null)
    private val statsSelectedDirectSub = MutableStateFlow(false)
    private val statsSelectedTrendDay = MutableStateFlow<Int?>(null)
    private val statsSelectedTrendMonth = MutableStateFlow<Int?>(null)

    private val allCategoriesFlow = ledgerRepository.observeAllCategories().distinctUntilChanged()
    val topNoteCategoryStats = ledgerRepository.observeTopNoteCategoryStats(300)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    private val categoryIndexFlow = allCategoriesFlow.map { categories ->
        val active = categories.filterNot { it.isArchived }
        CategoryIndex(
            categories, active, categories.associateBy { it.id },
            LedgerDataMapper.buildCategoryTrees(active, TransactionType.EXPENSE),
            LedgerDataMapper.buildCategoryTrees(active, TransactionType.INCOME)
        )
    }.flowOn(Dispatchers.Default).shareWhileObserved()

    private val monthDataFlow = combine(selectedMonth, monthStartDayFlow) { monthKey, firstDay ->
        monthKey to firstDay
    }.flatMapLatest { (monthKey, firstDay) ->
        val yearMonth = monthKey.toJavaYearMonth()
        val ranges = StatisticsAggregator.resolveComparisonRanges(yearMonth, LocalDate.now(clock), clock.zone, firstDay)
        val (periodStart, periodEndExclusive) = com.foldledger.app.core.model.BillingMonthCycle.bounds(yearMonth, firstDay)
        val totalDays = java.time.temporal.ChronoUnit.DAYS.between(periodStart, periodEndExclusive).toInt()
        ledgerRepository.observeLedgerMonth(
            (0..totalDays).map { startOfDay(periodStart.plusDays(it.toLong())) },
            ranges.previousStartEpochMs, ranges.previousEndEpochMs
        ).map { data -> MonthDataSlice(monthKey, data.transactions, data.previousTotals, data.totals,
            data.refundIds, data.refundMoney, data.netByBill, data.netExpense, data.linkedRefundIds, data.personalByBill, firstDay) }
    }

    private val ledgerAssetSliceFlow: Flow<LedgerAssetSlice> = combine(
        preferencesStore.activeLedgerId,
        ledgerBookRepository?.observeBookOverviews() ?: flowOf(emptyList()),
        ledgerBookRepository?.observeTransactionLedgerMap() ?: flowOf(emptyMap()),
        assetAccountRepository?.observePortfolio() ?: flowOf(AssetPortfolioSnapshot(emptyList(), 0L, 0L, 0L, emptyList())),
        assetAccountRepository?.observeTransactionAssetMap() ?: flowOf(emptyMap())
    ) { activeId, books, txLedgerMap, portfolio, txAssetMap ->
        val validActiveId = if (activeId != 0L && books.none { it.book.id == activeId }) 0L else activeId
        LedgerAssetSlice(validActiveId, books, txLedgerMap, portfolio, txAssetMap)
    }.flowOn(Dispatchers.Default).shareWhileObserved()

    private val monthPresentationFlow = combine(monthDataFlow, categoryIndexFlow, ledgerAssetSliceFlow) { month, categories, meta ->
        val today = LocalDate.now(clock)
        val defaultBookId = meta.books.firstOrNull { it.book.isDefault }?.book?.id ?: meta.books.firstOrNull()?.book?.id
        val bookNameById = meta.books.associate { it.book.id to it.book.name }
        val assetNameById = meta.portfolio.accounts.associate { it.account.id to it.account.name }
        val filteredTxs = if (meta.activeLedgerId != 0L) {
            month.transactions.filter { tx -> (meta.txLedgerMap[tx.id] ?: defaultBookId) == meta.activeLedgerId }
        } else {
            month.transactions
        }
        val ledgerByTx = filteredTxs.mapNotNull { tx ->
            val lid = meta.txLedgerMap[tx.id] ?: defaultBookId
            lid?.let { id -> bookNameById[id]?.let { name -> tx.id to (id to name) } }
        }.toMap()
        val assetByTx = filteredTxs.mapNotNull { tx ->
            meta.txAssetMap[tx.id]?.let { aid -> assetNameById[aid]?.let { name -> tx.id to (aid to name) } }
        }.toMap()
        val snapshots = TransactionType.entries.associateWith { type ->
            StatisticsAggregator.buildMonthlyFromTotals(
                month.key.toJavaYearMonth(), month.totals, month.previousTotals,
                type, categories.byId, today, clock.zone, month.firstDay
            )
        }
        val filteredExpense = if (meta.activeLedgerId != 0L) {
            filteredTxs.sumMinorOf { if (it.type == TransactionType.EXPENSE && it.includeInTotals) month.personalByBill[it.id] ?: it.amountMinor else 0L }
        } else {
            snapshots.getValue(TransactionType.EXPENSE).totalExpenseMinor
        }
        val filteredIncome = if (meta.activeLedgerId != 0L) {
            filteredTxs.sumMinorOf { if (it.type == TransactionType.INCOME && it.includeInTotals && it.id !in month.refundIds) it.amountMinor else 0L }
        } else {
            snapshots.getValue(TransactionType.EXPENSE).totalIncomeMinor
        }
        val filteredRefund = if (meta.activeLedgerId != 0L) {
            filteredTxs.sumMinorOf { if (it.id in month.refundIds && it.includeInTotals) it.amountMinor else 0L }
        } else {
            month.refundMoney
        }
        val filteredNetExpense = if (meta.activeLedgerId != 0L) {
            filteredTxs.takeIf { rows -> rows.any { it.id in month.netByBill } }?.sumMinorOf {
                if (it.type == TransactionType.EXPENSE && it.includeInTotals) month.netByBill[it.id] ?: it.amountMinor else 0L
            }
        } else {
            month.netExpense
        }
        MonthPresentation(
            month, categories,
            LedgerDataMapper.mapTransactionsToDayGroups(
                filteredTxs, categories.byId, clock.zone, month.refundIds, month.netByBill, ledgerByTx, assetByTx, month.linkedRefundIds, month.personalByBill
            ),
            LedgerDataMapper.buildExpenseBreakdown(filteredTxs.map { row -> month.netByBill[row.id]?.let { row.copy(amountMinor = it) } ?: row }.filter { it.amountMinor > 0 }, categories.byId),
            CalendarAggregator.buildMonthCalendar(month.key.toJavaYearMonth(), filteredTxs, categories.byId, null, clock.zone,
                month.refundIds, month.netByBill, month.linkedRefundIds, month.firstDay),
            snapshots,
            meta = meta,
            filteredExpenseMinor = filteredExpense,
            filteredIncomeMinor = filteredIncome,
            filteredRefundMinor = filteredRefund,
            filteredNetExpense = filteredNetExpense
        )
    }.flowOn(Dispatchers.Default).shareWhileObserved()

    // Keep only the current year's aggregate warm. A new year cancels its Room observer.
    fun pickerExpenses(year: Int): kotlinx.coroutines.flow.Flow<List<Long>> = monthStartDayFlow.flatMapLatest { firstDay ->
        val first = YearMonth.of(year, 1)
        val boundaries = (0..12).map {
            startOfDay(com.foldledger.app.core.model.BillingMonthCycle.anchor(first.plusMonths(it.toLong()), firstDay))
        }
        ledgerRepository.observeMonthSpend(boundaries).map { totals ->
            StatisticsAggregator.monthlyPoints(year, totals.filter { it.type == TransactionType.EXPENSE })
                .map { it.expenseMinor }
        }
    }.flowOn(Dispatchers.Default)

    internal fun pickerMonthSummaries(year: Int): kotlinx.coroutines.flow.Flow<List<com.foldledger.app.ui.components.MonthSummary>> = monthStartDayFlow.flatMapLatest { firstDay ->
        val first = YearMonth.of(year, 1)
        val boundaries = (0..12).map {
            startOfDay(com.foldledger.app.core.model.BillingMonthCycle.anchor(first.plusMonths(it.toLong()), firstDay))
        }
        ledgerRepository.observeMonthSpend(boundaries).map { totals ->
            StatisticsAggregator.monthlyPoints(year, totals).map { pt ->
                com.foldledger.app.ui.components.MonthSummary(
                    expenseMinor = pt.expenseMinor,
                    incomeMinor = pt.incomeMinor
                )
            }
        }
    }.flowOn(Dispatchers.Default)

    private val yearSnapshotFlow = statsSelectedYear.flatMapLatest { year ->
        if (!legacyYearStatistics) {
            return@flatMapLatest flowOf(TransactionType.entries.associateWith {
                YearPresentation(YearlyStatsSnapshot(year = year), emptyMap())
            })
        }
        val first = YearMonth.of(year, 1)
        val boundaries = (0..12).map { startOfDay(first.plusMonths(it.toLong()).atDay(1)) }
        val snapshots = combine(ledgerRepository.observeStatsBuckets(boundaries), categoryIndexFlow) { totals, categories ->
            val today = LocalDate.now(clock)
            TransactionType.entries.associateWith { type ->
                YearPresentation(
                    StatisticsAggregator.buildYearlyFromTotals(year, totals, type, categories.byId, today),
                    totals.filter { it.type == type }.groupBy { it.primaryCategoryId }.mapValues { (_, rows) ->
                        StatisticsAggregator.monthlyPoints(year, rows)
                    }
                )
            }
        }
        snapshots.onStart {
            emit(TransactionType.entries.associateWith { YearPresentation(YearlyStatsSnapshot(year = year), emptyMap()) })
        }
    }.flowOn(Dispatchers.Default)

    private val statsDetailRequest = MutableStateFlow<DetailRequest?>(null)
    val statsDetail: StateFlow<StatsDetailPage?> = statsDetailRequest.flatMapLatest { request ->
        if (request == null) flowOf(null)
        else {
            val detail = request.scope
            val page = request.cursors.lastIndex
            combine(
                ledgerRepository.observeStatsDetails(
                    startOfDay(detail.startDate), startOfDay(detail.endDateExclusive), detail.type,
                    detail.primaryId, detail.subId, STATS_PAGE_SIZE + 1, request.cursors.last(), detail.directOnly
                ),
                categoryIndexFlow,
                ledgerRepository.observeSearchRefunds(),
                ledgerAssetSliceFlow
            ) { rows, categories, refunds, meta ->
                val pageRows = rows.take(STATS_PAGE_SIZE)
                val defaultBookId = meta.books.firstOrNull { it.book.isDefault }?.book?.id ?: meta.books.firstOrNull()?.book?.id
                val bookNameById = meta.books.associate { it.book.id to it.book.name }
                val assetNameById = meta.portfolio.accounts.associate { it.account.id to it.account.name }
                val ledgerByTx = pageRows.mapNotNull { tx ->
                    val lid = meta.txLedgerMap[tx.id] ?: defaultBookId
                    lid?.let { id -> bookNameById[id]?.let { name -> tx.id to (id to name) } }
                }.toMap()
                val assetByTx = pageRows.mapNotNull { tx ->
                    meta.txAssetMap[tx.id]?.let { aid -> assetNameById[aid]?.let { name -> tx.id to (aid to name) } }
                }.toMap()
                StatsDetailPage(detail, page,
                    LedgerDataMapper.mapTransactionsToDayGroups(
                        pageRows, categories.byId, clock.zone, refunds.creditIds, refunds.netByBill, ledgerByTx, assetByTx, refunds.linkedRefundIds, refunds.personalByBill
                    ),
                    nextCursor = rows.getOrNull(STATS_PAGE_SIZE - 1)
                        ?.takeIf { rows.size > STATS_PAGE_SIZE }
                        ?.let { StatsDetailCursor(it.occurredAtEpochMs, it.id) },
                    loading = false)
            }.onStart { emit(StatsDetailPage(detail, page)) }
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), null)

    fun openStatsDetails(scope: StatsDetailScope) {
        statsDetailRequest.value = DetailRequest(scope, listOf(null))
    }

    fun closeStatsDetails() {
        statsDetailRequest.value = null
    }

    fun changeStatsDetailPage(delta: Int) {
        val current = statsDetail.value ?: return
        val request = statsDetailRequest.value ?: return
        if (current.loading || current.scope != request.scope || current.page != request.cursors.lastIndex) return
        val next = current.nextCursor
        when {
            delta < 0 && current.page > 0 -> statsDetailRequest.value = request.copy(cursors = request.cursors.dropLast(1))
            delta > 0 && next != null -> statsDetailRequest.value = request.copy(cursors = request.cursors + next)
        }
    }

    private fun startOfDay(day: LocalDate): Long = day.atStartOfDay(clock.zone).toInstant().toEpochMilli()

    private fun <T> Flow<T>.shareWhileObserved() =
        shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L, replayExpirationMillis = 0), replay = 1)

    private val searchTransactionsFlow = combine(
        isSearchOpen,
        historyFilterState,
        selectedMonth,
        monthStartDayFlow
    ) { open, filter, month, firstDay ->
        SearchScope(open, filter, month, firstDay)
    }.distinctUntilChanged().flatMapLatest { scope ->
        val (open, filter, month, firstDay) = scope
        if (!open) {
            flowOf(scope to emptyList<TransactionEntity>())
        } else {
            val (startMs, endMs) = resolveFilterDateRange(filter, month, firstDay)
            ledgerRepository.observeFilteredTransactions(
                startEpochMs = startMs,
                endEpochMs = endMs,
                type = filter.type,
                primaryCategoryId = filter.primaryCategoryId,
                subCategoryId = filter.subCategoryId,
                minAmountMinor = filter.minAmountMinor,
                maxAmountMinor = filter.maxAmountMinor,
                keyword = filter.keyword,
                limit = 500
            ).map { scope to it }
        }
    }

    private val noteSuggestionsFlow: Flow<List<String>> = combine(
        draftState.map { Triple(it.type, it.selectedPrimaryId, it.selectedSubCategoryId) }.distinctUntilChanged(),
        categoryIndexFlow, isEntryActive
    ) { (draftType, primaryId, subId), categories, editing ->
        if (editing) resolveValidPrimaryId(categories.all, draftType, primaryId) to subId else 0L to null
    }.distinctUntilChanged().flatMapLatest { (primaryId, subId) ->
        if (primaryId <= 0L) {
            flowOf(emptyList())
        } else {
            ledgerRepository.observeMergedNoteSuggestions(primaryId, subId, limit = 8)
                .map { items -> items.map { it.text } }
        }
    }

    private val headerFlows = combine(
        isSeeded,
        selectedTab,
        isEntryActive,
        isImeNoteOpen
    ) { seeded, tab, entry, ime ->
        HeaderSlice(seeded, tab, entry, ime)
    }

    private val searchRefundsFlow = isSearchOpen.flatMapLatest { open ->
        if (open) ledgerRepository.observeSearchRefunds() else flowOf(null)
    }
    private val searchPresentationFlow = combine(
        searchTransactionsFlow, categoryIndexFlow, searchRefundsFlow, ledgerAssetSliceFlow
    ) { (scope, rows), categories, refunds: SearchRefunds?, meta ->
        val defaultBookId = meta.books.firstOrNull { it.book.isDefault }?.book?.id ?: meta.books.firstOrNull()?.book?.id
        val bookNameById = meta.books.associate { it.book.id to it.book.name }
        val assetNameById = meta.portfolio.accounts.associate { it.account.id to it.account.name }
        val ledgerByTx = rows.mapNotNull { tx ->
            val lid = meta.txLedgerMap[tx.id] ?: defaultBookId
            lid?.let { id -> bookNameById[id]?.let { name -> tx.id to (id to name) } }
        }.toMap()
        val assetByTx = rows.mapNotNull { tx ->
            meta.txAssetMap[tx.id]?.let { aid -> assetNameById[aid]?.let { name -> tx.id to (aid to name) } }
        }.toMap()
        SearchPresentation(scope, if (!scope.open || refunds == null) emptyList() else
            LedgerDataMapper.mapTransactionsToDayGroups(rows, categories.byId, clock.zone, refunds.creditIds, refunds.netByBill, ledgerByTx, assetByTx, refunds.linkedRefundIds, refunds.personalByBill))
    }.flowOn(Dispatchers.Default)

    private val interactionFlows = combine(
        isSearchOpen,
        searchQuery,
        searchPresentationFlow,
        undoBanner,
        combine(isSubmitting, errorMessage) { saving, err -> saving to err }
    ) { searchOpen, query, searchGroups, undo, savingErr ->
        InteractionSlice(searchOpen, query, searchGroups, undo, savingErr.first, savingErr.second)
    }

    private val dataFlows = combine(
        monthPresentationFlow, draftState, noteSuggestionsFlow, preferencesStore.navRailSide
    ) { month, draft, suggestions, railSide ->
        DataSlice(month, draft, suggestions, railSide)
    }

    private val statsControlFlow = combine(
        combine(statsPeriodMode, statsFocusType, statsSelectedYear, statsTrendGranularity) { mode, focus, year, gran ->
            StatsControlPartA(mode, focus, year, gran)
        },
        combine(statsSelectedPrimaryId, statsSelectedSubId, statsSelectedTrendDay, statsSelectedTrendMonth, statsSelectedDirectSub) { pId, sId, day, month, direct ->
            StatsControlPartB(pId, sId, day, month, direct)
        }
    ) { partA, partB ->
        StatsControlSlice(
            periodMode = partA.periodMode,
            focusType = partA.focusType,
            selectedYear = partA.selectedYear,
            trendGranularity = partA.trendGranularity,
            selectedPrimaryCategoryId = partB.selectedPrimaryCategoryId,
            selectedSubCategoryId = partB.selectedSubCategoryId,
            selectedTrendDay = partB.selectedTrendDay,
            selectedTrendMonth = partB.selectedTrendMonth,
            selectedDirectSub = partB.selectedDirectSub
        )
    }

    private val statsDataFlow = combine(statsControlFlow, yearSnapshotFlow, ::StatsSelection)

    private fun resolveStats(selection: StatsSelection, month: MonthPresentation): StatsUiState {
        val (controls, years) = selection
        val type = controls.focusType
        val monthly = month.snapshots.getValue(type)
        // Ignore an old year's aggregate even if its last emission races the year stepper.
        val year = years.getValue(type).takeIf { it.snapshot.year == controls.selectedYear }
        val yearly = year?.snapshot ?: YearlyStatsSnapshot(year = controls.selectedYear)
        val yearScoped = controls.periodMode == StatsPeriodMode.YEARLY ||
            (controls.periodMode == StatsPeriodMode.TREND && controls.trendGranularity == TrendGranularity.MONTHLY)
        val rankings = if (yearScoped) yearly.categoryRankings else monthly.categoryRankings
        val primary = rankings.firstOrNull { it.primaryCategoryId == controls.selectedPrimaryCategoryId }
        return StatsUiState(
            periodMode = controls.periodMode,
            focusType = type,
            selectedYear = controls.selectedYear,
            trendGranularity = controls.trendGranularity,
            selectedPrimaryCategoryId = primary?.primaryCategoryId,
            selectedSubCategoryId = controls.selectedSubCategoryId?.takeIf { id ->
                primary?.subItems?.any { it.subCategoryId == id } == true
            },
            selectedTrendDay = controls.selectedTrendDay,
            selectedTrendMonth = controls.selectedTrendMonth,
            selectedDirectSub = controls.selectedDirectSub && primary?.subItems?.any { it.subCategoryId == null } == true,
            monthlyStats = monthly,
            yearlyStats = yearly,
            categoryMonthlyPoints = year?.categoryPoints.orEmpty(),
            yearPending = year == null || year.snapshot.monthlyPoints.isEmpty()
        )
    }

    private val calendarAndBatchFlow = combine(
        isCalendarOpen,
        selectedCalendarDate,
        historyFilterState,
        isBatchSelectionMode,
        selectedBatchTxIds
    ) { calOpen, calDate, filter, batchMode, batchIds ->
        CalendarAndBatchSlice(calOpen, calDate, filter, batchMode, batchIds)
    }

    val uiState: StateFlow<LedgerUiState> = combine(
        headerFlows,
        interactionFlows,
        dataFlows,
        statsDataFlow,
        calendarAndBatchFlow
    ) { header, inter, data, statsSelection, calBatch ->
        val month = data.month
        val categoryIndex = month.categories
        val meta = month.meta
        val baseChoices = if (header.isEntryActive && data.draft.editingTransactionId != null)
            categoryIndex.forEditing(data.draft) else categoryIndex
        val entryBook = if (header.isEntryActive) {
            meta.books.firstOrNull { it.book.id == data.draft.ledgerId }
                ?: meta.books.firstOrNull { it.book.id == meta.activeLedgerId }
        } else null
        val filteredExpense = if (header.isEntryActive && data.draft.editingTransactionId == null) {
            LedgerBookPresets.filterPreviewCategories(baseChoices.expense, entryBook)
        } else baseChoices.expense
        val filteredIncome = if (header.isEntryActive && data.draft.editingTransactionId == null) {
            LedgerBookPresets.filterPreviewCategories(baseChoices.income, entryBook)
        } else baseChoices.income
        val alignedDraft = alignDraftToCategories(data.draft, filteredExpense, filteredIncome)
        val stats = resolveStats(statsSelection, month)
        val calendar = CalendarAggregator.selectDate(month.calendar, calBatch.selectedCalendarDate, month.groups)
        val searchScope = SearchScope(inter.isSearchOpen, calBatch.historyFilter, month.data.key, month.data.firstDay)
        val searchGroups = if (inter.search.scope == searchScope) inter.search.groups else emptyList()
        val visibleSearchIds = if (calBatch.isBatchSelectionMode) {
            searchGroups.flatMap { it.items }.mapTo(HashSet()) { it.id }
        } else emptySet()
        val effectiveSelectedBatchIds = if (calBatch.isBatchSelectionMode) {
            calBatch.selectedBatchTxIds.intersect(visibleSearchIds)
        } else {
            emptySet()
        }

        LedgerUiState(
            isSeeded = header.isSeeded,
            selectedMonth = month.data.key,
            selectedTabIndex = header.selectedTab,
            isEntryActive = header.isEntryActive,
            isImeNoteOpen = header.isImeNoteOpen,
            isSearchOpen = inter.isSearchOpen,
            searchQuery = inter.searchQuery,
            searchResults = searchGroups,
            dayGroups = month.groups,
            monthlyExpenseMinor = month.filteredExpenseMinor,
            monthlyIncomeMinor = month.filteredIncomeMinor,
            monthlyRefundMinor = month.filteredRefundMinor,
            monthlyNetExpense = month.filteredNetExpense,
            breakdownEntries = month.breakdown,
            expenseCategories = filteredExpense,
            incomeCategories = filteredIncome,
            allActiveCategories = categoryIndex.active,
            allCategories = categoryIndex.all,
            archivedCategoryCount = categoryIndex.all.size - categoryIndex.active.size,
            draft = alignedDraft,
            noteSuggestions = data.noteSuggestions,
            navRailSide = data.navRailSide,
            undoBanner = inter.undoBanner,
            isSaving = inter.isSaving,
            errorMessage = inter.errorMessage,
            stats = stats,
            isCalendarOpen = calBatch.isCalendarOpen,
            calendarSnapshot = calendar,
            historyFilter = calBatch.historyFilter,
            isBatchSelectionMode = calBatch.isBatchSelectionMode,
            selectedBatchTxIds = effectiveSelectedBatchIds,
            activeLedgerId = meta.activeLedgerId,
            books = meta.books,
            assetPortfolio = meta.portfolio
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LedgerUiState(
            selectedMonth = selectedMonth.value,
            selectedTabIndex = selectedTab.value,
            isEntryActive = isEntryActive.value,
            draft = draftState.value
        )
    )

    init {
        viewModelScope.launch {
            var initialized = false
            monthStartDayFlow.collect { firstDay ->
                val today = LocalDate.now(clock)
                val todayMonth = YearMonthKey.from(com.foldledger.app.core.model.BillingMonthCycle.monthOf(today, firstDay))
                if (!initialized) {
                    initialized = true
                    if (!hadSavedMonth && selectedMonth.value != todayMonth) {
                        selectedMonth.value = todayMonth
                    }
                } else {
                    val anchorDate = if (isCalendarOpen.value) selectedCalendarDate.value ?: today else today
                    val target = YearMonthKey.from(com.foldledger.app.core.model.BillingMonthCycle.monthOf(anchorDate, firstDay))
                    if (selectedMonth.value != target) {
                        selectMonth(target)
                    }
                }
            }
        }
        viewModelScope.launch {
            runCatching {
                ledgerRepository.ensureDefaultCategoriesSeeded()
                ledgerBookRepository?.ensureDefaultBookSeeded()
                assetAccountRepository?.let { repo ->
                    val alreadySeeded = preferencesStore.starterAssetsSeeded.first()
                    repo.ensureStarterAccountsSeeded(alreadySeeded) {
                        preferencesStore.markStarterAssetsSeeded()
                    }
                }
            }
                .onSuccess { isSeeded.value = true }
                .onFailure { errorMessage.value = "默认分类初始化失败：${it.message}" }
        }
    }

    fun selectActiveLedger(ledgerId: Long) {
        viewModelScope.launch {
            preferencesStore.setActiveLedgerId(ledgerId)
        }
    }

    fun selectMonth(monthKey: YearMonthKey) {
        closeStatsDetails()
        selectedMonth.value = monthKey
        savedStateHandle[KEY_SELECTED_YEAR] = monthKey.year
        savedStateHandle[KEY_SELECTED_MONTH] = monthKey.month
        statsSelectedTrendDay.value = null
        statsSelectedSubId.value = null
        statsSelectedDirectSub.value = false
    }

    fun setStatsPeriodMode(mode: StatsPeriodMode) {
        closeStatsDetails()
        statsPeriodMode.value = mode
        savedStateHandle[KEY_STATS_PERIOD_MODE] = mode.name
        statsSelectedTrendDay.value = null
        statsSelectedTrendMonth.value = null
        statsSelectedSubId.value = null
        statsSelectedDirectSub.value = false
        selectStatsDrillPrimary(null)
    }

    fun setStatsFocusType(type: TransactionType) {
        closeStatsDetails()
        statsFocusType.value = type
        savedStateHandle[KEY_STATS_FOCUS_TYPE] = type.name
        statsSelectedPrimaryId.value = null
        savedStateHandle[KEY_STATS_DRILL_PRIMARY_ID] = null
        statsSelectedSubId.value = null
        statsSelectedDirectSub.value = false
    }

    fun selectStatsYear(year: Int) {
        closeStatsDetails()
        statsSelectedYear.value = year
        savedStateHandle[KEY_STATS_YEAR] = year
        statsSelectedTrendMonth.value = null
        statsSelectedSubId.value = null
        statsSelectedDirectSub.value = false
    }

    fun shiftStatsYear(delta: Int) {
        selectStatsYear(statsSelectedYear.value + delta)
    }

    fun setTrendGranularity(granularity: TrendGranularity) {
        closeStatsDetails()
        statsTrendGranularity.value = granularity
        savedStateHandle[KEY_STATS_TREND_GRANULARITY] = granularity.name
        statsSelectedTrendDay.value = null
        statsSelectedTrendMonth.value = null
        statsSelectedSubId.value = null
        statsSelectedDirectSub.value = false
    }

    fun selectStatsDrillPrimary(primaryCategoryId: Long?) {
        statsSelectedPrimaryId.value = primaryCategoryId
        savedStateHandle[KEY_STATS_DRILL_PRIMARY_ID] = primaryCategoryId
        statsSelectedSubId.value = null
        statsSelectedDirectSub.value = false
    }

    fun selectStatsDrillSub(subCategoryId: Long?) {
        statsSelectedDirectSub.value = false
        statsSelectedSubId.value = if (statsSelectedSubId.value == subCategoryId) null else subCategoryId
    }

    fun toggleStatsDirectSub() {
        statsSelectedSubId.value = null
        statsSelectedDirectSub.value = !statsSelectedDirectSub.value
    }

    fun selectStatsTrendDay(dayOfMonth: Int?) {
        statsSelectedTrendDay.value = if (statsSelectedTrendDay.value == dayOfMonth) null else dayOfMonth
    }

    fun selectStatsTrendMonth(monthValue: Int?) {
        statsSelectedTrendMonth.value = if (statsSelectedTrendMonth.value == monthValue) null else monthValue
    }

    fun drillIntoMonthFromYear(year: Int, month: Int) {
        selectMonth(YearMonthKey(year, month.coerceIn(1, 12)))
        setStatsPeriodMode(StatsPeriodMode.MONTHLY)
    }

    fun shiftMonth(deltaMonths: Long) {
        selectMonth(selectedMonth.value.shift(deltaMonths))
    }

    fun resetToCurrentMonth() {
        selectMonth(YearMonthKey.from(currentYearMonth))
    }

    fun selectTab(tabIndex: Int) {
        closeStatsDetails()
        val clamped = tabIndex.coerceIn(0, INSIGHTS_TAB)
        selectedTab.value = clamped
        savedStateHandle[KEY_SELECTED_TAB] = clamped
        if (isEntryActive.value) setEntryActive(false)
    }

    fun openNewEntry() = openNewEntry(TransactionType.EXPENSE)

    internal fun openNewEntry(type: TransactionType, suggestion: com.foldledger.app.widget.FrequentBill? = null) {
        lifecycleEntry = false
        val now = clock.millis()
        val state = uiState.value
        val activeBook = state.books.firstOrNull { it.book.id == (suggestion?.book ?: state.activeLedgerId) }
            ?: state.books.firstOrNull { it.book.isDefault }
            ?: state.books.firstOrNull()
        val defaultAssetId = activeBook?.book?.defaultAssetId
            ?: state.assetPortfolio.accounts.firstOrNull { it.account.isDefault }?.account?.id
        val categories = if (type == TransactionType.INCOME) state.incomeCategories else state.expenseCategories
        val scoped = LedgerBookPresets.filterPreviewCategories(categories, activeBook)
        val firstId = scoped.firstOrNull()?.id ?: categories.firstOrNull()?.id ?: 1L
        if (suggestion != null) {
            val tx = suggestion.transaction
            val parent = scoped.firstOrNull { it.id == tx.primaryCategoryId } ?: return
            if (activeBook?.book?.id != suggestion.book || isEntryActive.value) return
            val child = parent.subCategoryIds.entries.firstOrNull { it.value == tx.subCategoryId }?.key
            if (tx.subCategoryId != null && child == null) return
            updateDraft(LedgerDataMapper.createEmptyDraft(type = type, primaryCategoryId = parent.id,
                nowEpochMs = now, zoneId = clock.zone).copy(
                amountDisplay = MoneyFormatter.formatEdit(tx.amountMinor), noteText = tx.note, merchant = tx.merchant,
                selectedSubCategory = child, selectedSubCategoryId = tx.subCategoryId,
                ledgerId = suggestion.book, assetId = suggestion.asset))
            setEntryActive(true)
            return
        }
        updateDraft(
            LedgerDataMapper.createEmptyDraft(
                type = type,
                primaryCategoryId = firstId,
                nowEpochMs = now,
                zoneId = clock.zone
            ).copy(
                ledgerId = activeBook?.book?.id,
                assetId = defaultAssetId
            )
        )
        setEntryActive(true)
    }

    internal fun openTransferEntry() {
        openNewEntry()
        val draft = draftState.value
        val funds = uiState.value.assetPortfolio.accounts.map { it.account }.filter {
            it.accountGroup == com.foldledger.app.core.database.entity.AccountGroup.FUND && !it.isArchived
        }
        val from = funds.firstOrNull { it.id == draft.assetId }?.id ?: funds.firstOrNull()?.id
        updateDraft(draft.copy(transfer = true, transferFrom = from, transferTo = funds.firstOrNull { it.id != from }?.id))
    }

    fun openLifecycleEntry() {
        openNewEntry()
        lifecycleEntry = true
    }

    fun openEditEntry(tx: PreviewTransaction) {
        val occurredAt = tx.occurredAtEpochMs ?: clock.millis()
        val primaryId = tx.primaryCategoryId ?: resolvePrimaryIdByName(tx.type, tx.primaryCategory)
        updateDraft(
            PreviewEntryDraft(
                type = tx.type,
                amountDisplay = MoneyFormatter.formatEdit(tx.amountMinor),
                expressionHint = null,
                dateLabel = LedgerDataMapper.formatEntryDateLabel(occurredAt, clock.millis(), clock.zone),
                selectedPrimaryId = primaryId,
                selectedSubCategory = tx.subCategory,
                noteText = tx.note,
                merchant = tx.merchant,
                originalIcon = tx.displayIcon,
                originalLocked = tx.iconLocked,
                originalNote = tx.note,
                selectedSubCategoryId = tx.subCategoryId,
                occurredAtEpochMs = occurredAt,
                editingTransactionId = tx.id,
                ledgerId = tx.ledgerId,
                assetId = tx.assetId
            )
        )
        isSearchOpen.value = false
        savedStateHandle[KEY_SEARCH_OPEN] = false
        isCalendarOpen.value = false
        savedStateHandle[KEY_CALENDAR_OPEN] = false
        exitBatchSelection()
        selectedTab.value = 0
        savedStateHandle[KEY_SELECTED_TAB] = 0
        setEntryActive(true)
    }

    /** 悬浮结果条点击后按账本 id 打开同一编辑草稿；只读取当前有效账单。 */
    fun openEditEntryById(id: Long) {
        if (id <= 0L) return
        viewModelScope.launch {
            val tx = ledgerRepository.getTransactionById(id) ?: return@launch
            if (tx.isDeleted) return@launch
            val categories = ledgerRepository.observeAllActiveCategories().first().associateBy { it.id }
            val entry = LedgerDataMapper.mapTransactionsToDayGroups(listOf(tx), categories)
                .firstOrNull()?.items?.firstOrNull() ?: return@launch
            openEditEntry(entry)
        }
    }

    fun closeEntry() {
        lifecycleEntry = false
        isImeNoteOpen.value = false
        setEntryActive(false)
    }

    fun openImeNote(currentDraft: PreviewEntryDraft? = null) {
        if (currentDraft != null) updateDraft(currentDraft)
        isImeNoteOpen.value = true
    }

    fun closeImeNote(updatedNote: String) {
        updateDraft(draftState.value.copy(noteText = updatedNote))
        isImeNoteOpen.value = false
    }

    fun updateDraftNote(note: String) {
        val current = draftState.value
        if (current.noteText == note) return
        val updated = current.copy(noteText = note)
        draftState.value = updated
        savedStateHandle[KEY_DRAFT_JSON] = json.encodeToString(updated)
    }

    fun updateDraft(next: PreviewEntryDraft) {
        val epochMs = next.occurredAtEpochMs ?: clock.millis()
        val label = next.dateLabel.ifBlank {
            LedgerDataMapper.formatEntryDateLabel(epochMs, clock.millis(), clock.zone)
        }
        // Refund rows intentionally omit the display label. Preserve their ID even before
        // the edit-only tree exposes hidden categories, and never carry it to another parent.
        val state = uiState.value
        val child = next.selectedSubCategoryId?.let { id -> state.allCategories.firstOrNull { it.id == id } }
        val wrongParent = child != null && (child.parentId != next.selectedPrimaryId || child.type != next.type)
        val resolvedSubId = when {
            wrongParent -> null
            next.selectedSubCategoryId != null -> next.selectedSubCategoryId
            next.selectedSubCategory == null -> null
            else -> {
                val categories = if (next.type == TransactionType.EXPENSE) state.expenseCategories else state.incomeCategories
                categories.firstOrNull { it.id == next.selectedPrimaryId }?.subCategoryIds?.get(next.selectedSubCategory)
            }
        }
        val normalized = next.copy(
            dateLabel = label,
            occurredAtEpochMs = epochMs,
            selectedSubCategory = if (wrongParent) null else child?.name ?: next.selectedSubCategory,
            selectedSubCategoryId = resolvedSubId
        )
        draftState.value = normalized
        savedStateHandle[KEY_DRAFT_JSON] = json.encodeToString(normalized)
    }

    fun updateDraftDate(epochMs: Long) {
        updateDraft(
            draftState.value.copy(
                occurredAtEpochMs = epochMs,
                dateLabel = LedgerDataMapper.formatEntryDateLabel(epochMs, clock.millis(), clock.zone)
            )
        )
    }

    fun applyDraftCategorySelection(primaryId: Long, subCategoryName: String?, subCategoryId: Long?) {
        updateDraft(
            draftState.value.copy(
                selectedPrimaryId = primaryId,
                selectedSubCategory = subCategoryName,
                selectedSubCategoryId = subCategoryId
            )
        )
    }

    internal val transferAvailable get() = !lifecycleEntry && assetAccountRepository != null

    private fun saveTransfer(draft: PreviewEntryDraft, amount: Long, at: Long) {
        val repo = assetAccountRepository ?: return
        val from = draft.transferFrom
        val to = draft.transferTo
        val fee = if (draft.transferFee.isBlank()) 0L else MoneyFormatter.parseYuanToMinorOrNull(draft.transferFee)
        val problem = when {
            !transferAvailable || draft.editingTransactionId != null -> "请在新增记账时转账"
            from == null || to == null -> "请选择转出和转入账户"
            from == to -> "请选择两个不同的账户"
            fee == null || fee < 0 || amount > Long.MAX_VALUE - fee -> "请核对转账金额和手续费"
            else -> null
        }
        if (problem != null) { errorMessage.value = problem; return }
        isSubmitting.value = true
        errorMessage.value = null
        viewModelScope.launch {
            try {
                repo.recordTransfer(requireNotNull(from), requireNotNull(to), amount, requireNotNull(fee), at, draft.noteText)
                val transferDate = Instant.ofEpochMilli(at).atZone(clock.zone).toLocalDate()
                selectMonth(YearMonthKey.from(com.foldledger.app.core.model.BillingMonthCycle.monthOf(transferDate, monthStartDay.value)))
                if (uiState.value.activeLedgerId != 0L) selectActiveLedger(0L)
                closeEntry()
                savedEntries.tryEmit(false)
                updateDraft(LedgerDataMapper.createEmptyDraft(type = TransactionType.EXPENSE,
                    primaryCategoryId = uiState.value.expenseCategories.firstOrNull()?.id ?: 1L,
                    nowEpochMs = clock.millis(), zoneId = clock.zone))
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorMessage.value = error.message ?: "转账未保存"
            } finally { isSubmitting.value = false }
        }
    }

    private class ClaimReviewNeeded : Exception()
    internal val claimEdit = MutableStateFlow<PreviewEntryDraft?>(null)
    internal fun resolveClaimEdit(draft: PreviewEntryDraft?) {
        val requested = claimEdit.value
        claimEdit.value = null
        if (draft != null && draft == requested) saveEntry(draft, true)
    }
    fun confirmEntry(submittedDraft: PreviewEntryDraft = draftState.value) = saveEntry(submittedDraft, false)
    private fun saveEntry(submittedDraft: PreviewEntryDraft, reviewed: Boolean) {
        if (isSubmitting.value) return

        val resolvedDisplay = if (submittedDraft.pendingOperandReset) {
            normalizeAmountInput(submittedDraft.amountDisplay)
        } else {
            evaluateExpression(submittedDraft.expressionHint, submittedDraft.amountDisplay)
        }
        val editingId = submittedDraft.editingTransactionId
        val amountMinor = MoneyFormatter.parseYuanToMinorOrNull(resolvedDisplay)
        if (amountMinor == null || (editingId == null && amountMinor <= 0L) || amountMinor < 0L) {
            errorMessage.value = "请输入大于 0 的金额"
            return
        }

        if (submittedDraft.transfer) {
            saveTransfer(submittedDraft, amountMinor, submittedDraft.occurredAtEpochMs ?: clock.millis())
            return
        }
        val stateSnapshot = uiState.value
        val categoryList = if (submittedDraft.type == TransactionType.EXPENSE) {
            stateSnapshot.expenseCategories
        } else {
            stateSnapshot.incomeCategories
        }
        val selectedPrimary = categoryList.firstOrNull { it.id == submittedDraft.selectedPrimaryId }
        if (selectedPrimary == null) {
            errorMessage.value = if (categoryList.isEmpty()) "分类正在初始化，请稍后再试" else "分类已变化，请重新选择"
            return
        }
        val subId = submittedDraft.selectedSubCategoryId ?:
            submittedDraft.selectedSubCategory?.let { selectedPrimary.subCategoryIds[it] }
        if ((submittedDraft.selectedSubCategory != null && subId == null) ||
            (subId != null && subId !in selectedPrimary.subCategoryIds.values)) {
            errorMessage.value = "二级分类已变化，请重新选择"
            return
        }
        val occurredAt = submittedDraft.occurredAtEpochMs ?: clock.millis()

        errorMessage.value = null
        isSubmitting.value = true
        viewModelScope.launch {
            try {
                val result = runCatching {
                    val save: suspend () -> Long? = {
                        val db = (ledgerRepository as? com.foldledger.app.core.data.LocalLedgerRepository)?.database
                        val savedId = if (editingId != null) {
                            if (!reviewed && db?.claimDao()?.find(editingId)?.actual != null &&
                                (submittedDraft.type != TransactionType.EXPENSE || db.transactionDao().getById(editingId)?.amountMinor != amountMinor)) {
                                claimEdit.value = submittedDraft
                                throw ClaimReviewNeeded()
                            }
                            ledgerRepository.updateTransaction(
                                id = editingId,
                                type = submittedDraft.type,
                                amountMinor = amountMinor,
                                primaryCategoryId = selectedPrimary.id,
                                subCategoryId = subId,
                                note = submittedDraft.noteText,
                                iconChoice = submittedDraft.iconChoice,
                                occurredAtEpochMs = occurredAt
                            )
                            editingId
                        } else {
                            ledgerRepository.recordTransaction(
                                type = submittedDraft.type,
                                amountMinor = amountMinor,
                                primaryCategoryId = selectedPrimary.id,
                                subCategoryId = subId,
                                note = submittedDraft.noteText,
                                iconChoice = submittedDraft.iconChoice,
                                occurredAtEpochMs = occurredAt
                            )
                        }
                        val targetLedgerId = submittedDraft.ledgerId
                            ?: stateSnapshot.books.firstOrNull { it.book.isDefault }?.book?.id
                        if (targetLedgerId != null) {
                            ledgerBookRepository?.bindTransaction(savedId, targetLedgerId)
                        }
                        assetAccountRepository?.bindTransaction(savedId, submittedDraft.assetId)
                        if (editingId == null && submittedDraft.claim && submittedDraft.type == TransactionType.EXPENSE && db != null) {
                            require(preferencesStore.claimEntryEnabled.first()) { "请在洞察中开启报销" }
                            com.foldledger.app.core.reimbursement.ClaimRepository(db).mark(listOf(savedId), submittedDraft.claimProject,
                                submittedDraft.claimCategory, submittedDraft.claimReceipt, submittedDraft.claimNote)
                        }
                        if (editingId != null) null else savedId
                    }
                    if (assetAccountRepository == null) save() else assetAccountRepository.atomic(save)
                }
                if (result.exceptionOrNull() is ClaimReviewNeeded) return@launch
                result.onSuccess { recordedId ->
                    (recordedId ?: editingId)?.let { changedBill.value = it to System.nanoTime() }
                    savedEntries.tryEmit(editingId != null)
                    if (recordedId != null && lifecycleEntry) {
                        lifecycleEntry = false
                        recordedEntries.send(recordedId)
                    }
                    val targetMonth = YearMonthKey.from(
                        com.foldledger.app.core.model.BillingMonthCycle.monthOf(
                            Instant.ofEpochMilli(occurredAt).atZone(clock.zone).toLocalDate(),
                            monthStartDay.value
                        )
                    )
                    selectMonth(targetMonth)
                    isImeNoteOpen.value = false
                    setEntryActive(false)
                    val nextDefaultId = uiState.value.expenseCategories.firstOrNull()?.id ?: 1L
                    updateDraft(
                        LedgerDataMapper.createEmptyDraft(
                            type = TransactionType.EXPENSE,
                            primaryCategoryId = nextDefaultId,
                            nowEpochMs = clock.millis(),
                            zoneId = clock.zone
                        )
                    )
                }.onFailure { err ->
                    errorMessage.value = "保存账单失败：${err.message ?: "未知错误"}"
                }
            } finally {
                isSubmitting.value = false
            }
        }
    }

    fun softDeleteTransaction(tx: PreviewTransaction) {
        viewModelScope.launch {
            deleteMutex.withLock {
                runCatching { ledgerRepository.softDeleteTransaction(tx.id) }
                    .onSuccess { deleted ->
                        if (deleted) {
                            val label = buildString {
                                append(tx.primaryCategory)
                                tx.subCategory?.let { append("·$it") }
                                append(" ${MoneyFormatter.formatDisplay(tx.amountMinor)}")
                            }
                            undoBanner.value = DeletedTransactionUndo(
                                operation = ++deletionSequence,
                                transactionIds = listOf(tx.id),
                                summaryLabel = label
                            )
                            if (draftState.value.editingTransactionId == tx.id) {
                                closeEntry()
                            }
                        }
                    }
                    .onFailure { err ->
                        errorMessage.value = "删除失败：${err.message ?: "未知错误"}"
                    }
            }
        }
    }

    fun undoLastDelete(pending: DeletedTransactionUndo? = undoBanner.value) {
        if (pending == null || !undoBanner.compareAndSet(pending, null)) return
        viewModelScope.launch {
            deleteMutex.withLock {
                runCatching { ledgerRepository.restoreTransactionsBatch(pending.transactionIds) }
                    .onSuccess { if (it > 0) restoredEntries.tryEmit(Unit) }
                    .onFailure { err ->
                        if (deletionSequence == pending.operation) undoBanner.compareAndSet(null, pending)
                        errorMessage.value = "撤销失败：${err.message ?: "未知错误"}"
                    }
            }
        }
    }

    fun dismissUndoBanner(pending: DeletedTransactionUndo) {
        undoBanner.compareAndSet(pending, null)
    }

    fun clearError() {
        errorMessage.value = null
    }

    fun openCalendar() {
        isCalendarOpen.value = true
        savedStateHandle[KEY_CALENDAR_OPEN] = true
    }

    fun closeCalendar() {
        isCalendarOpen.value = false
        savedStateHandle[KEY_CALENDAR_OPEN] = false
        selectedCalendarDate.value = null
        savedStateHandle[KEY_CALENDAR_DATE] = null
        exitBatchSelection()
    }

    fun selectCalendarDate(date: LocalDate) {
        selectedCalendarDate.value = date
        savedStateHandle[KEY_CALENDAR_DATE] = date.toString()
        val ym = YearMonthKey.from(com.foldledger.app.core.model.BillingMonthCycle.monthOf(date, monthStartDay.value))
        if (ym != selectedMonth.value) {
            selectMonth(ym)
        }
    }

    fun openSearch() {
        isSearchOpen.value = true
        savedStateHandle[KEY_SEARCH_OPEN] = true
    }

    fun closeSearch() {
        isSearchOpen.value = false
        savedStateHandle[KEY_SEARCH_OPEN] = false
        exitBatchSelection()
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
        updateHistoryFilter { it.copy(keyword = query) }
    }

    fun updateHistoryFilter(transform: (TransactionFilter) -> TransactionFilter) {
        val next = transform(historyFilterState.value)
        historyFilterState.value = next
        searchQuery.value = next.keyword
        if (selectedBatchTxIds.value.isNotEmpty()) {
            selectedBatchTxIds.value = emptySet()
        }
        savedStateHandle[KEY_FILTER_KEYWORD] = next.keyword
        savedStateHandle[KEY_FILTER_PRESET] = next.datePreset.name
        savedStateHandle[KEY_FILTER_TYPE] = next.type?.name
        savedStateHandle[KEY_FILTER_PRIMARY_ID] = next.primaryCategoryId
        savedStateHandle[KEY_FILTER_SUB_ID] = next.subCategoryId
        savedStateHandle[KEY_FILTER_CUSTOM_START] = next.customStartDate?.toString()
        savedStateHandle[KEY_FILTER_CUSTOM_END] = next.customEndDate?.toString()
        savedStateHandle[KEY_FILTER_MIN_MINOR] = next.minAmountMinor
        savedStateHandle[KEY_FILTER_MAX_MINOR] = next.maxAmountMinor
    }

    fun resetHistoryFilter() {
        updateHistoryFilter { TransactionFilter() }
    }

    fun enterBatchSelection(initialTxId: Long? = null) {
        isBatchSelectionMode.value = true
        if (initialTxId != null) {
            selectedBatchTxIds.value = selectedBatchTxIds.value + initialTxId
        }
    }

    fun exitBatchSelection() {
        isBatchSelectionMode.value = false
        selectedBatchTxIds.value = emptySet()
    }

    fun toggleBatchSelectTx(txId: Long) {
        val current = selectedBatchTxIds.value
        selectedBatchTxIds.value = if (txId in current) current - txId else current + txId
    }

    fun selectAllBatchTx(ids: Collection<Long>) {
        selectedBatchTxIds.value = ids.toSet()
    }

    private fun eligibleBatchTransactionIds(): List<Long> {
        val selected = selectedBatchTxIds.value
        if (!isSearchOpen.value) return selected.toList()
        val current = uiState.value
        if (!current.isSearchOpen || current.historyFilter != historyFilterState.value ||
            current.selectedMonth != selectedMonth.value
        ) return emptyList()
        val visibleIds = current.searchResults.flatMap { it.items }.mapTo(HashSet()) { it.id }
        return selected.filter(visibleIds::contains)
    }

    fun batchSoftDeleteSelected() {
        val ids = eligibleBatchTransactionIds()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            deleteMutex.withLock {
                runCatching { ledgerRepository.softDeleteActiveIds(ids) }
                    .onSuccess { deleted ->
                        exitBatchSelection()
                        if (deleted.isNotEmpty()) {
                            undoBanner.value = DeletedTransactionUndo(
                                operation = ++deletionSequence,
                                transactionIds = deleted,
                                summaryLabel = "${deleted.size} 笔账单"
                            )
                        }
                    }
                    .onFailure { err ->
                        errorMessage.value = "批量删除失败：${err.message ?: "未知错误"}"
                    }
            }
        }
    }

    fun batchUpdateCategoryForSelected(primaryCategoryId: Long, subCategoryId: Long?) {
        val ids = eligibleBatchTransactionIds()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                ledgerRepository.batchUpdateTransactionCategory(
                    ids = ids,
                    primaryCategoryId = primaryCategoryId,
                    subCategoryId = subCategoryId
                )
            }.onSuccess {
                exitBatchSelection()
            }.onFailure { err ->
                errorMessage.value = err.message ?: "批量修改分类失败"
            }
        }
    }

    fun setNavRailSide(side: NavRailSide) {
        viewModelScope.launch {
            preferencesStore.setNavRailSide(side)
        }
    }

    fun createCategory(
        type: TransactionType,
        parentId: Long?,
        name: String,
        iconKey: String
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            errorMessage.value = "分类名称不能为空"
            return
        }
        viewModelScope.launch {
            runCatching {
                ledgerRepository.createCategory(
                    type = type,
                    parentId = parentId,
                    name = trimmed,
                    iconKey = iconKey
                )
            }.onFailure { err ->
                errorMessage.value = "创建分类失败：${err.message ?: "未知错误"}"
            }
        }
    }

    fun renameCategory(categoryId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            errorMessage.value = "分类名称不能为空"
            return
        }
        viewModelScope.launch {
            runCatching { ledgerRepository.renameCategory(categoryId, trimmed) }
                .onFailure { err -> errorMessage.value = "重命名失败：${err.message ?: "未知错误"}" }
        }
    }

    fun updateCategory(categoryId: Long, newName: String, iconKey: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            errorMessage.value = "分类名称不能为空"
            return
        }
        viewModelScope.launch {
            runCatching { ledgerRepository.updateCategory(categoryId, trimmed, iconKey) }
                .onFailure { err -> errorMessage.value = "更新分类失败：${err.message ?: "未知错误"}" }
        }
    }

    fun reorderCategories(orderedIds: List<Long>) {
        if (orderedIds.size <= 1) return
        viewModelScope.launch {
            runCatching { ledgerRepository.reorderCategories(orderedIds) }
                .onFailure { err -> errorMessage.value = "排序更新失败：${err.message ?: "未知错误"}" }
        }
    }

    suspend fun queryCategoryDeleteImpact(categoryId: Long): CategoryDeleteImpact =
        ledgerRepository.getCategoryDeleteImpact(categoryId)

    fun deleteCategorySafely(
        sourceCategoryId: Long,
        fallbackPrimaryId: Long?,
        fallbackSubId: Long? = null
    ) {
        viewModelScope.launch {
            runCatching {
                ledgerRepository.deleteCategorySafely(
                    sourceCategoryId = sourceCategoryId,
                    reassignTargetPrimaryId = fallbackPrimaryId,
                    reassignTargetSubId = fallbackSubId
                )
            }.onFailure { err ->
                errorMessage.value = err.message ?: "删除分类失败"
            }
        }
    }

    fun importPersonalCategoryTemplate(
        onComplete: ((com.foldledger.app.core.data.PersonalTemplateImportResult) -> Unit)? = null
    ) {
        viewModelScope.launch {
            runCatching {
                ledgerRepository.applyPersonalCategoryTemplate()
            }.onSuccess { result ->
                onComplete?.invoke(result)
            }.onFailure { err ->
                errorMessage.value = "导入个人分类模板失败：${err.message ?: "未知错误"}"
            }
        }
    }

    suspend fun loadCategoryTxCounts(): Map<Long, Int> =
        ledgerRepository.getCategoryActiveTxCounts()

    suspend fun previewHideCategory(categoryId: Long): CategoryOperationPreview =
        ledgerRepository.previewHideCategory(categoryId)

    suspend fun setCategoryArchived(categoryId: Long, archived: Boolean): Result<Unit> = runCatching {
        ledgerRepository.setCategoryArchived(categoryId, archived)
    }.onFailure { err ->
        errorMessage.value = err.message ?: if (archived) "隐藏分类失败" else "恢复分类失败"
    }

    suspend fun previewMoveSubCategory(subCategoryId: Long, targetPrimaryId: Long): CategoryOperationPreview =
        ledgerRepository.previewMoveSubCategory(subCategoryId, targetPrimaryId)

    suspend fun moveSubCategoryToPrimary(subCategoryId: Long, targetPrimaryId: Long): Result<Unit> = runCatching {
        ledgerRepository.moveSubCategoryToPrimary(subCategoryId, targetPrimaryId)
    }.onFailure { err ->
        errorMessage.value = err.message ?: "迁移二级分类失败"
    }

    suspend fun previewMergeCategories(sourceCategoryId: Long, targetCategoryId: Long): CategoryOperationPreview =
        ledgerRepository.previewMergeCategories(sourceCategoryId, targetCategoryId)

    suspend fun mergeCategoriesSafely(sourceCategoryId: Long, targetCategoryId: Long): Result<Unit> = runCatching {
        ledgerRepository.mergeCategoriesSafely(sourceCategoryId, targetCategoryId)
    }.onFailure { err ->
        errorMessage.value = err.message ?: "合并分类失败"
    }

    private fun setEntryActive(active: Boolean) {
        isEntryActive.value = active
        savedStateHandle[KEY_ENTRY_ACTIVE] = active
    }

    private fun restoreCalendarDate(): LocalDate? {
        val raw = savedStateHandle.get<String>(KEY_CALENDAR_DATE) ?: return null
        return runCatching { LocalDate.parse(raw) }.getOrNull()
    }

    private fun restoreInitialFilter(): TransactionFilter {
        val preset = savedStateHandle.get<String>(KEY_FILTER_PRESET)?.let { raw ->
            runCatching { DateRangePreset.valueOf(raw) }.getOrNull()
        } ?: DateRangePreset.ALL
        val type = savedStateHandle.get<String>(KEY_FILTER_TYPE)?.let { raw ->
            runCatching { TransactionType.valueOf(raw) }.getOrNull()
        }
        return TransactionFilter(
            keyword = savedStateHandle.get<String>(KEY_FILTER_KEYWORD) ?: "",
            datePreset = preset,
            customStartDate = savedStateHandle.get<String>(KEY_FILTER_CUSTOM_START)?.let {
                runCatching { LocalDate.parse(it) }.getOrNull()
            },
            customEndDate = savedStateHandle.get<String>(KEY_FILTER_CUSTOM_END)?.let {
                runCatching { LocalDate.parse(it) }.getOrNull()
            },
            type = type,
            primaryCategoryId = savedStateHandle.get<Long>(KEY_FILTER_PRIMARY_ID),
            subCategoryId = savedStateHandle.get<Long>(KEY_FILTER_SUB_ID),
            minAmountMinor = savedStateHandle.get<Long>(KEY_FILTER_MIN_MINOR),
            maxAmountMinor = savedStateHandle.get<Long>(KEY_FILTER_MAX_MINOR)
        )
    }

    private fun resolveFilterDateRange(filter: TransactionFilter, monthKey: YearMonthKey, firstDay: Int = 1): Pair<Long?, Long?> {
        val zone = clock.zone
        val today = LocalDate.now(clock)
        return when (filter.datePreset) {
            DateRangePreset.ALL -> null to null
            DateRangePreset.CURRENT_MONTH -> {
                val (startDate, endDate) = com.foldledger.app.core.model.BillingMonthCycle.bounds(monthKey.toJavaYearMonth(), firstDay)
                val startMs = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
                val endMs = endDate.atStartOfDay(zone).toInstant().toEpochMilli()
                startMs to endMs
            }
            DateRangePreset.LAST_30_DAYS -> {
                val startMs = today.minusDays(29).atStartOfDay(zone).toInstant().toEpochMilli()
                val endMs = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                startMs to endMs
            }
            DateRangePreset.CURRENT_YEAR -> {
                val y = monthKey.year
                val startMs = LocalDate.of(y, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
                val endMs = LocalDate.of(y + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
                startMs to endMs
            }
            DateRangePreset.CUSTOM -> {
                val startMs = filter.customStartDate?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
                val endMs = filter.customEndDate?.plusDays(1)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
                startMs to endMs
            }
        }
    }

    private fun restoreStatsPeriodMode(): StatsPeriodMode {
        val raw = savedStateHandle.get<String>(KEY_STATS_PERIOD_MODE) ?: return StatsPeriodMode.MONTHLY
        return runCatching { StatsPeriodMode.valueOf(raw) }.getOrDefault(StatsPeriodMode.MONTHLY)
    }

    private fun restoreStatsFocusType(): TransactionType {
        val raw = savedStateHandle.get<String>(KEY_STATS_FOCUS_TYPE) ?: return TransactionType.EXPENSE
        return runCatching { TransactionType.valueOf(raw) }.getOrDefault(TransactionType.EXPENSE)
    }

    private fun restoreStatsTrendGranularity(): TrendGranularity {
        val raw = savedStateHandle.get<String>(KEY_STATS_TREND_GRANULARITY) ?: return TrendGranularity.DAILY
        return runCatching { TrendGranularity.valueOf(raw) }.getOrDefault(TrendGranularity.DAILY)
    }

    private fun restoreInitialMonth(): YearMonthKey {
        val y = savedStateHandle.get<Int>(KEY_SELECTED_YEAR)
        val m = savedStateHandle.get<Int>(KEY_SELECTED_MONTH)
        return if (y != null && m != null && m in 1..12) {
            YearMonthKey(y, m)
        } else {
            YearMonthKey.from(currentYearMonth)
        }
    }

    private fun restoreInitialDraft(): PreviewEntryDraft {
        val raw = savedStateHandle.get<String>(KEY_DRAFT_JSON)
        if (!raw.isNullOrBlank()) {
            val decoded = runCatching { json.decodeFromString<PreviewEntryDraft>(raw) }.getOrNull()
            if (decoded != null) return decoded
        }
        return LedgerDataMapper.createEmptyDraft(nowEpochMs = clock.millis(), zoneId = clock.zone)
    }

    private fun resolvePrimaryIdByName(type: TransactionType, name: String): Long {
        val list = if (type == TransactionType.EXPENSE) {
            uiState.value.expenseCategories
        } else {
            uiState.value.incomeCategories
        }
        return list.firstOrNull { it.name == name }?.id ?: list.firstOrNull()?.id ?: 1L
    }

    private fun resolveValidPrimaryId(
        categories: List<CategoryEntity>,
        type: TransactionType,
        candidateId: Long
    ): Long {
        val match = categories.firstOrNull { it.id == candidateId && it.parentId == null && it.type == type }
        if (match != null) return match.id
        return categories.firstOrNull { it.parentId == null && it.type == type }?.id ?: candidateId
    }

    private fun alignDraftToCategories(
        draft: PreviewEntryDraft,
        expenseCategories: List<com.foldledger.app.ui.designpreview.PreviewCategory>,
        incomeCategories: List<com.foldledger.app.ui.designpreview.PreviewCategory>
    ): PreviewEntryDraft {
        val activeList = if (draft.type == TransactionType.EXPENSE) expenseCategories else incomeCategories
        if (activeList.isEmpty()) return draft
        val matchedPrimary = activeList.firstOrNull { it.id == draft.selectedPrimaryId }
        if (matchedPrimary != null) {
            val validSub = if (draft.selectedSubCategoryId != null) {
                matchedPrimary.subCategoryIds.entries.firstOrNull { it.value == draft.selectedSubCategoryId }?.key
            } else draft.selectedSubCategory?.takeIf { matchedPrimary.subCategories.contains(it) }
            val validSubId = validSub?.let { matchedPrimary.subCategoryIds[it] }
            return if (validSub != draft.selectedSubCategory || validSubId != draft.selectedSubCategoryId) {
                draft.copy(selectedSubCategory = validSub, selectedSubCategoryId = validSubId)
            } else {
                draft
            }
        }
        return draft.copy(
            selectedPrimaryId = activeList.first().id,
            selectedSubCategory = null,
            selectedSubCategoryId = null
        )
    }

    private data class HeaderSlice(
        val isSeeded: Boolean,
        val selectedTab: Int,
        val isEntryActive: Boolean,
        val isImeNoteOpen: Boolean
    )

    private data class SearchScope(val open: Boolean, val filter: TransactionFilter, val month: YearMonthKey, val firstDay: Int = 1)

    private data class SearchPresentation(val scope: SearchScope, val groups: List<PreviewDayGroup>)

    private data class InteractionSlice(
        val isSearchOpen: Boolean,
        val searchQuery: String,
        val search: SearchPresentation,
        val undoBanner: DeletedTransactionUndo?,
        val isSaving: Boolean,
        val errorMessage: String?
    )

    private data class MonthDataSlice(
        val key: YearMonthKey,
        val transactions: List<TransactionEntity>,
        val previousTotals: List<TypeTotalProjection>,
        val totals: List<StatsBucketTotal>,
        val refundIds: Set<Long> = emptySet(),
        val refundMoney: Long = 0L,
        val netByBill: Map<Long, Long> = emptyMap(),
        val netExpense: Long? = null,
        val linkedRefundIds: Set<Long> = emptySet(),
        val personalByBill: Map<Long, Long> = emptyMap(),
        val firstDay: Int = 1
    )

    private data class DetailRequest(val scope: StatsDetailScope, val cursors: List<StatsDetailCursor?>)

    private data class StatsSelection(
        val controls: StatsControlSlice,
        val years: Map<TransactionType, YearPresentation>
    )

    private data class CategoryIndex(
        val all: List<CategoryEntity>,
        val active: List<CategoryEntity>,
        val byId: Map<Long, CategoryEntity>,
        val expense: List<PreviewCategory>,
        val income: List<PreviewCategory>
    ) {
        /** Only surface the bill's own hidden assignment, scoped to this edit. */
        fun forEditing(draft: PreviewEntryDraft): CategoryIndex {
            val parent = byId[draft.selectedPrimaryId]?.takeIf {
                it.type == draft.type && it.parentId == null
            } ?: return this
            val child = draft.selectedSubCategoryId?.let(byId::get)?.takeIf {
                it.type == draft.type && it.parentId == parent.id
            }
            if (!parent.isArchived && child?.isArchived != true) return this
            val source = if (draft.type == TransactionType.EXPENSE) expense else income
            val primary = source.firstOrNull { it.id == parent.id }
                ?: LedgerDataMapper.buildCategoryTrees(
                    listOf(parent.copy(isArchived = false, name = parent.name + "（已隐藏）")), draft.type
                ).single()
            val visible = if (child == null) primary else {
                var label = if (child.isArchived) child.name + "（已隐藏）" else child.name
                while (label in primary.subCategoryIds) label += "·"
                primary.copy(
                    subCategories = listOf(label) + primary.subCategories,
                    subCategoryIds = primary.subCategoryIds + (label to child.id),
                    subCategoryIconKeys = primary.subCategoryIconKeys + (label to child.iconKey)
                )
            }
            val updated = if (parent.isArchived) listOf(visible) + source else
                source.map { if (it.id == visible.id) visible else it }
            return if (draft.type == TransactionType.EXPENSE) copy(expense = updated) else copy(income = updated)
        }
    }

    private data class LedgerAssetSlice(
        val activeLedgerId: Long = 0L,
        val books: List<LedgerBookOverview> = emptyList(),
        val txLedgerMap: Map<Long, Long> = emptyMap(),
        val portfolio: AssetPortfolioSnapshot = AssetPortfolioSnapshot(emptyList(), 0L, 0L, 0L, emptyList()),
        val txAssetMap: Map<Long, Long> = emptyMap()
    )

    private data class MonthPresentation(
        val data: MonthDataSlice,
        val categories: CategoryIndex,
        val groups: List<PreviewDayGroup>,
        val breakdown: List<RedesignCategoryBreakdown>,
        val calendar: com.foldledger.app.core.model.MonthCalendarSnapshot,
        val snapshots: Map<TransactionType, MonthlyStatsSnapshot>,
        val meta: LedgerAssetSlice = LedgerAssetSlice(),
        val filteredExpenseMinor: Long = 0L,
        val filteredIncomeMinor: Long = 0L,
        val filteredRefundMinor: Long = 0L,
        val filteredNetExpense: Long? = null
    )

    private data class YearPresentation(
        val snapshot: YearlyStatsSnapshot,
        val categoryPoints: Map<Long, List<MonthlyTrendPoint>>
    )

    private data class DataSlice(
        val month: MonthPresentation,
        val draft: PreviewEntryDraft,
        val noteSuggestions: List<String>,
        val navRailSide: NavRailSide
    )

    private data class StatsControlPartA(
        val periodMode: StatsPeriodMode,
        val focusType: TransactionType,
        val selectedYear: Int,
        val trendGranularity: TrendGranularity
    )

    private data class StatsControlPartB(
        val selectedPrimaryCategoryId: Long?,
        val selectedSubCategoryId: Long?,
        val selectedTrendDay: Int?,
        val selectedTrendMonth: Int?,
        val selectedDirectSub: Boolean
    )

    private data class StatsControlSlice(
        val periodMode: StatsPeriodMode,
        val focusType: TransactionType,
        val selectedYear: Int,
        val trendGranularity: TrendGranularity,
        val selectedPrimaryCategoryId: Long?,
        val selectedSubCategoryId: Long?,
        val selectedTrendDay: Int?,
        val selectedTrendMonth: Int?,
        val selectedDirectSub: Boolean
    )

    private data class CalendarAndBatchSlice(
        val isCalendarOpen: Boolean,
        val selectedCalendarDate: LocalDate?,
        val historyFilter: TransactionFilter,
        val isBatchSelectionMode: Boolean,
        val selectedBatchTxIds: Set<Long>
    )

    companion object {
        fun provideFactory(
            ledgerRepository: LedgerRepository,
            preferencesStore: UserPreferencesStore,
            clock: Clock = Clock.systemDefaultZone(),
            legacyYearStatistics: Boolean = true,
            ledgerBookRepository: LedgerBookRepository? = null,
            assetAccountRepository: AssetAccountRepository? = null
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val handle = extras.createSavedStateHandle()
                return LedgerViewModel(
                    ledgerRepository = ledgerRepository,
                    preferencesStore = preferencesStore,
                    savedStateHandle = handle,
                    clock = clock,
                    legacyYearStatistics = legacyYearStatistics,
                    ledgerBookRepository = ledgerBookRepository,
                    assetAccountRepository = assetAccountRepository
                ) as T
            }
        }
    }
}
