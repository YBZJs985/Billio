package com.foldledger.app.ui.ledger

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.room.withTransaction
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.data.LedgerRepository
import com.foldledger.app.core.data.UserPreferencesStore
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.TransactionEntity
import java.util.concurrent.atomic.AtomicInteger
import com.foldledger.app.core.model.DateRangePreset
import com.foldledger.app.core.model.StatsDetailScope
import com.foldledger.app.core.model.StatsPeriodMode
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.core.model.TrendGranularity
import com.foldledger.app.core.model.YearMonthKey
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.YearMonth

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class LedgerViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val utcZone = ZoneId.of("UTC")
    private val fixedInstant = Instant.parse("2026-12-03T10:00:00Z")
    private val fixedClock = Clock.fixed(fixedInstant, utcZone)

    private lateinit var context: Context
    private lateinit var database: FoldLedgerDatabase
    private lateinit var repository: LocalLedgerRepository
    private lateinit var fakePreferences: FakeUserPreferencesStore
    private val models = mutableListOf<LedgerViewModel>()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
            .addCallback(FoldLedgerDatabase.ForeignKeyEnableCallback)
            .allowMainThreadQueries()
            .build()
        var seq = fixedInstant.toEpochMilli()
        repository = LocalLedgerRepository(
            database = database,
            clock = { seq++ },
            zoneIdProvider = { utcZone }
        )
        fakePreferences = FakeUserPreferencesStore()
    }

    @After
    fun tearDown() {
        val jobs = models.mapNotNull { it.viewModelScope.coroutineContext[Job] }
        jobs.forEach { it.cancel() }
        runBlocking {
            jobs.joinAll()
            database.withTransaction { }
        }
        database.close()
        Dispatchers.resetMain()
    }

    @Test
    fun pickerMatchesCountedGrossAcrossYearBoundaries() = runTest {
        val vm = createViewModel()
        val seeded = vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }
        val category = seeded.expenseCategories.first().id
        val time = Instant.parse("2026-12-02T09:00:00Z").toEpochMilli()
        repository.recordTransaction(TransactionType.EXPENSE, 12345L, category, null, "A", time)
        val ignored = repository.recordTransaction(TransactionType.EXPENSE, 456L, category, null, "B", time)
        database.openHelper.writableDatabase.execSQL("UPDATE transactions SET include_in_totals=0 WHERE id=$ignored")
        repository.recordTransaction(TransactionType.EXPENSE, 987L, category, null, "C",
            Instant.parse("2027-01-05T00:10:00Z").toEpochMilli())
        val picked = vm.pickerExpenses(2026).first()
        assertEquals(12, picked.size)
        assertEquals(12345L, picked.last())
        assertEquals(12345L, picked.sum())
        assertEquals(987L, vm.pickerExpenses(2027).first().first())
    }

    @Test
    fun undoThenImmediatelyDeleteAnotherBillKeepsNewUndoIdentity() = runTest {
        val vm = createViewModel()
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        val seeded = vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }
        val category = seeded.expenseCategories.first().id
        val time = Instant.parse("2026-12-02T09:00:00Z").toEpochMilli()
        val first = repository.recordTransaction(TransactionType.EXPENSE, 100, category, null, "A", time)
        val second = repository.recordTransaction(TransactionType.EXPENSE, 200, category, null, "B", time)
        val rows = vm.uiState.first { it.monthlyExpenseMinor == 300L }.dayGroups.flatMap { it.items }
        vm.softDeleteTransaction(rows.single { it.id == first })
        val a = requireNotNull(vm.uiState.first { it.undoBanner?.transactionId == first }.undoBanner)
        vm.undoLastDelete(a)
        vm.softDeleteTransaction(rows.single { it.id == second })
        val b = requireNotNull(vm.uiState.first { it.undoBanner?.transactionId == second && it.monthlyExpenseMinor == 100L }.undoBanner)
        vm.dismissUndoBanner(a)
        vm.undoLastDelete(a)
        vm.undoLastDelete(b)
        assertEquals(2, vm.uiState.first { it.monthlyExpenseMinor == 300L && it.undoBanner == null }.dayGroups.sumOf { it.items.size })
    }

    @Test
    fun init_seedsCategoriesAndStartsEmptyWithoutSampleDataLeak() = runTest {
        val vm = createViewModel()
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }

        val state = vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }
        assertTrue(state.expenseCategories.size >= 10)
        assertTrue(state.incomeCategories.size >= 3)
        assertTrue(state.dayGroups.isEmpty())
        assertEquals(0L, state.monthlyExpenseMinor)
        assertEquals(0L, state.monthlyIncomeMinor)
        assertTrue(state.breakdownEntries.isEmpty())
    }

    @Test
    fun saveReceiptOnlyFollowsCommittedTransaction() = runTest {
        val storage = object : LedgerRepository by repository {
            var reject = true
            override suspend fun recordTransaction(
                type: TransactionType, amountMinor: Long, primaryCategoryId: Long,
                subCategoryId: Long?, note: String, occurredAtEpochMs: Long,
                source: com.foldledger.app.core.model.TransactionSource,
                iconChoice: com.foldledger.app.core.data.IconChoice?
            ): Long {
                check(!reject) { "fixture rejected write" }
                return repository.recordTransaction(type, amountMinor, primaryCategoryId,
                    subCategoryId, note, occurredAtEpochMs, source)
            }
        }
        val vm = createViewModel(SavedStateHandle(), storage)
        val receipts = mutableListOf<Boolean>()
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        backgroundScope.launch(testDispatcher) { vm.entrySaved.collect { receipts += it } }
        vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }
        vm.openNewEntry()
        vm.updateDraft(vm.uiState.first { it.isEntryActive }.draft.copy(amountDisplay = "12.30"))
        vm.confirmEntry()
        vm.uiState.first { !it.isSaving && it.errorMessage?.contains("fixture rejected write") == true }
        assertTrue(receipts.isEmpty())
        storage.reject = false
        vm.confirmEntry()
        val saved = vm.uiState.first { !it.isSaving && it.monthlyExpenseMinor == 1_230L }
        assertFalse(saved.isEntryActive)
        assertNull(saved.errorMessage)
        assertEquals(listOf(false), receipts)
    }

    @Test
    fun monthPicker_waitsForMatchingBillsBeforeReplacingMonthAndTotals() = runTest {
        val requested = YearMonth.of(2024, 8)
        val queryStarted = MutableStateFlow(false)
        val queryMayReturn = MutableStateFlow(false)
        val gatedRepository = object : LedgerRepository by repository {
            override fun observeLedgerMonth(boundariesEpochMs: List<Long>, previousStart: Long, previousEnd: Long) = flow {
                if (boundariesEpochMs.first() == requested.atDay(1).atStartOfDay(utcZone).toInstant().toEpochMilli()) {
                    queryStarted.value = true
                    queryMayReturn.first { it }
                }
                emitAll(repository.observeLedgerMonth(boundariesEpochMs, previousStart, previousEnd))
            }
        }
        val vm = createViewModel(SavedStateHandle(), gatedRepository)
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }
        vm.openNewEntry()
        vm.updateDraft(vm.uiState.value.draft.copy(amountDisplay = "25"))
        vm.confirmEntry()
        val before = vm.uiState.first { it.monthlyExpenseMinor == 2500L }

        vm.selectMonth(YearMonthKey.from(requested))
        queryStarted.first { it }
        assertEquals(before.selectedMonth, vm.uiState.value.selectedMonth)
        assertEquals(2500L, vm.uiState.value.monthlyExpenseMinor)

        queryMayReturn.value = true
        val after = vm.uiState.first { it.selectedMonth == YearMonthKey.from(requested) }
        assertEquals(0L, after.monthlyExpenseMinor)
        assertTrue(after.dayGroups.isEmpty())
        assertEquals(after.selectedMonth, after.stats.monthlyStats.yearMonth)
        assertEquals(after.selectedMonth, after.calendarSnapshot?.yearMonth)
    }

    @Test
    fun yearlyOverviewDoesNotReadRawYearOrDetailsAndPagesExplicitRequest() = runTest {
        val detailCalls = AtomicInteger()
        val rawYearCalls = AtomicInteger()
        val tracked = object : LedgerRepository by repository {
            override fun observeYearTransactions(year: Int): Flow<List<TransactionEntity>> {
                rawYearCalls.incrementAndGet()
                return repository.observeYearTransactions(year)
            }
            override fun observeStatsDetails(
                start: Long, end: Long, type: TransactionType?, primaryId: Long?, subId: Long?,
                limit: Int, cursor: com.foldledger.app.core.model.StatsDetailCursor?, directOnly: Boolean
            ): Flow<List<TransactionEntity>> {
                detailCalls.incrementAndGet()
                return repository.observeStatsDetails(start, end, type, primaryId, subId, limit, cursor, directOnly)
            }
        }
        val vm = createViewModel(SavedStateHandle(), tracked)
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        backgroundScope.launch(testDispatcher) { vm.statsDetail.collect {} }
        val category = vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }.expenseCategories.first()
        val whenMs = Instant.parse("2026-11-03T10:00:00Z").toEpochMilli()
        database.transactionDao().insertAll((1..91).map { index ->
            TransactionEntity(type = TransactionType.EXPENSE, amountMinor = index.toLong(),
                occurredAtEpochMs = whenMs, primaryCategoryId = category.id,
                note = "fixture-$index", createdAtEpochMs = whenMs, updatedAtEpochMs = whenMs)
        })
        vm.setStatsPeriodMode(StatsPeriodMode.YEARLY)
        val overview = vm.uiState.first { it.stats.periodMode == StatsPeriodMode.YEARLY && it.stats.yearlyStats.txCount == 91 }
        assertNull(overview.stats.selectedPrimaryCategoryId)
        assertEquals(0, rawYearCalls.get())
        vm.selectStatsDrillPrimary(category.id)
        vm.uiState.first { it.stats.selectedPrimaryCategoryId == category.id }
        assertEquals(0, detailCalls.get())

        val month = LocalDate.of(2026, 11, 1)
        val scope = StatsDetailScope("fixture", month, month.plusMonths(1), TransactionType.EXPENSE, category.id)
        vm.openStatsDetails(scope)
        val first = requireNotNull(vm.statsDetail.first { it != null && !it.loading && it.page == 0 })
        assertTrue(first.hasNext)
        assertEquals(40, first.groups.sumOf { it.items.size })
        assertEquals("fixture-91", first.groups.first().items.first().note)
        vm.changeStatsDetailPage(1)
        val second = requireNotNull(vm.statsDetail.first { it != null && !it.loading && it.page == 1 })
        assertEquals("fixture-51", second.groups.first().items.first().note)
        vm.changeStatsDetailPage(1)
        val third = requireNotNull(vm.statsDetail.first { it != null && !it.loading && it.page == 2 })
        assertFalse(third.hasNext)
        assertEquals(11, third.groups.sumOf { it.items.size })
        vm.setStatsPeriodMode(StatsPeriodMode.MONTHLY)
        vm.statsDetail.first { it == null }
        assertEquals(0, rawYearCalls.get())
    }

    @Test
    fun rapidYearChangesPublishOnlyCurrentYearAndMode() = runTest {
        val gatedYear = 2025
        val pending = MutableStateFlow(false)
        val started = MutableStateFlow(false)
        val tracked = object : LedgerRepository by repository {
            override fun observeStatsBuckets(boundariesEpochMs: List<Long>) = flow {
                val year = Instant.ofEpochMilli(boundariesEpochMs.first()).atZone(utcZone).year
                if (year == gatedYear) {
                    started.value = true
                    pending.first { it }
                }
                emitAll(repository.observeStatsBuckets(boundariesEpochMs))
            }
        }
        val vm = createViewModel(SavedStateHandle(), tracked)
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        vm.uiState.first { it.isSeeded && !it.stats.yearPending }
        vm.setStatsPeriodMode(StatsPeriodMode.YEARLY)
        vm.selectStatsYear(gatedYear)
        started.first { it }
        val waiting = vm.uiState.first { it.stats.selectedYear == gatedYear }
        assertTrue(waiting.stats.yearPending)
        assertEquals(gatedYear, waiting.stats.yearlyStats.year)
        vm.selectStatsYear(2024)
        vm.setStatsPeriodMode(StatsPeriodMode.TREND)
        vm.setTrendGranularity(TrendGranularity.MONTHLY)
        pending.value = true
        val settled = vm.uiState.first {
            it.stats.selectedYear == 2024 && !it.stats.yearPending &&
                it.stats.periodMode == StatsPeriodMode.TREND && it.stats.trendGranularity == TrendGranularity.MONTHLY
        }
        assertEquals(List(12) { 2024 }, settled.stats.yearlyStats.monthlyPoints.map { it.yearMonth.year })
    }

    @Test
    fun editingHiddenPrimaryAndSubPreservesTheirIdsButNewEntriesCannotUseThem() = runTest {
        val vm = createViewModel()
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        val seeded = vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }
        val category = seeded.expenseCategories.first { it.name == "交通" }
        val subId = category.subCategoryIds.getValue("打车")
        val id = repository.recordTransaction(TransactionType.EXPENSE, 999L, category.id, subId, "车站", fixedClock.millis())
        repository.setCategoryArchived(subId, true)
        repository.setCategoryArchived(category.id, true)
        val hidden = vm.uiState.first { state ->
            state.expenseCategories.none { it.id == category.id } && state.dayGroups.isNotEmpty()
        }
        vm.openEditEntry(hidden.dayGroups.single().items.single())
        val draft = vm.uiState.first { it.isEntryActive && it.draft.editingTransactionId == id }.draft
        assertEquals(category.id, draft.selectedPrimaryId)
        assertEquals(subId, draft.selectedSubCategoryId)
        vm.confirmEntry(draft.copy(noteText = "车站往返"))
        val after = vm.uiState.first { !it.isEntryActive && !it.isSaving &&
            it.dayGroups.firstOrNull()?.items?.firstOrNull()?.note == "车站往返" }
        val saved = after.dayGroups.single().items.single()
        assertEquals(category.id, saved.primaryCategoryId)
        assertEquals(subId, saved.subCategoryId)
        assertTrue(after.expenseCategories.none { it.id == category.id })
        assertTrue(runCatching {
            repository.recordTransaction(TransactionType.EXPENSE, 333, category.id, subId, "", fixedClock.millis())
        }.isFailure)
    }

    @Test
    fun refundLabelDoesNotEraseSubcategoryOnSearchOrMonthlyEdit() = runTest {
        val vm = createViewModel()
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        val seeded = vm.uiState.first { it.isSeeded && it.incomeCategories.isNotEmpty() }
        val primary = seeded.incomeCategories.first { it.subCategoryIds.isNotEmpty() }
        val (label, subId) = primary.subCategoryIds.entries.first()
        val original = repository.recordTransaction(TransactionType.EXPENSE, 2000L, seeded.expenseCategories.first().id,
            null, "合成消费", fixedClock.millis() - 120_000)
        val credit = repository.recordTransaction(TransactionType.INCOME, 500L, primary.id, subId, "到账", fixedClock.millis())
        val refunds = com.foldledger.app.core.data.RefundRepository(database, fixedClock::millis) { utcZone }
        refunds.bind(original, credit)
        vm.openSearch()
        val mergedSearch = vm.uiState.first { it.searchResults.singleOrNull()?.dayRefundMinor == 500L }
            .searchResults.single()
        // V56：已关联原账单的退款并入原账单展示（同时承载原支出与退款收入），不再单独成行
        assertTrue(mergedSearch.items.none { it.id == credit })
        val mergedOriginal = mergedSearch.items.single { it.id == original }
        assertEquals(2000L, mergedOriginal.amountMinor)
        assertEquals(1500L, mergedOriginal.netMinor)

        // 直接按 ID 编辑该笔退款记录时仍完整保留原有二级分类
        vm.openEditEntryById(credit)
        val draft = vm.uiState.first { it.isEntryActive && it.draft.editingTransactionId == credit }.draft
        assertEquals(label, draft.selectedSubCategory)
        assertEquals(subId, draft.selectedSubCategoryId)
        vm.updateDraftNote("退货到账")
        vm.confirmEntry()
        vm.uiState.first { !it.isEntryActive && it.monthlyNetExpense == 1500L }
        assertEquals(subId, database.transactionDao().getById(credit)?.subCategoryId)

        repository.setCategoryArchived(subId, true)
        vm.uiState.first { state -> state.incomeCategories.none { subId in it.subCategoryIds.values } }
        vm.openEditEntryById(credit)
        val archivedDraft = vm.uiState.first { it.isEntryActive && it.draft.editingTransactionId == credit }.draft
        assertEquals(label + "（已隐藏）", archivedDraft.selectedSubCategory)
        assertEquals(subId, archivedDraft.selectedSubCategoryId)
        vm.confirmEntry(archivedDraft.copy(amountDisplay = "6.00"))
        vm.uiState.first { !it.isEntryActive && it.monthlyRefundMinor == 600L }
        assertEquals(subId, database.transactionDao().getById(credit)?.subCategoryId)
        assertTrue(refunds.hasActiveRefunds(original))

        vm.openEditEntryById(credit)
        val reopened = vm.uiState.first { it.isEntryActive && it.draft.editingTransactionId == credit }.draft
        val other = seeded.incomeCategories.first { it.id != primary.id }
        vm.updateDraft(reopened.copy(selectedPrimaryId = other.id))
        val changed = vm.uiState.first { it.draft.selectedPrimaryId == other.id }.draft
        assertNull(changed.selectedSubCategoryId)
        assertNull(changed.selectedSubCategory)
        vm.confirmEntry()
        vm.uiState.first { !it.isEntryActive }
        val saved = requireNotNull(database.transactionDao().getById(credit))
        assertEquals(other.id, saved.primaryCategoryId)
        assertNull(saved.subCategoryId)
    }

    @Test
    fun historyReportsRefundSeparatelyFromIncomeAndMatchesNetExpense() = runTest {
        val vm = createViewModel()
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        val seeded = vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }
        val id = repository.recordTransaction(TransactionType.EXPENSE, 2000L, seeded.expenseCategories.first().id,
            null, "合成消费", fixedClock.millis() - 120_000)
        val refunds = com.foldledger.app.core.data.RefundRepository(database, fixedClock::millis) { utcZone }
        refunds.record(id, 500L, LocalDate.now(fixedClock), "部分退款", "sample")
        vm.openSearch()
        val result = vm.uiState.first { it.searchResults.singleOrNull()?.dayRefundMinor == 500L &&
            it.monthlyNetExpense == 1500L }
        assertEquals(0L, result.searchResults.single().dayIncomeMinor)
        assertEquals(1500L, result.searchResults.single().dayNetExpense)
        // V56：关联退款并入原账单，原账单保留支出 2000 分、净额 1500 分（对应退款收入 500 分），不另起独立退款行
        val originalItem = result.searchResults.single().items.single()
        assertEquals(id, originalItem.id)
        assertEquals(2000L, originalItem.amountMinor)
        assertEquals(1500L, originalItem.netMinor)
        assertTrue(result.searchResults.single().items.none { it.isRefundCredit })
    }

    @Test
    fun confirmEntry_withExpression_persistsUpdatesTotalsBreakdownAndNoteStats() = runTest {
        val vm = createViewModel()
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        val seeded = vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }

        val dining = seeded.expenseCategories.first { it.name == "餐饮" }
        val takeoutId = dining.subCategoryIds.getValue("外卖")
        vm.openNewEntry()
        vm.updateDraft(
            vm.uiState.value.draft.copy(
                type = TransactionType.EXPENSE,
                selectedPrimaryId = dining.id,
                selectedSubCategory = "外卖",
                selectedSubCategoryId = takeoutId,
                amountDisplay = "12.5",
                expressionHint = "18 +",
                noteText = "加班轻食外卖"
            )
        )
        vm.confirmEntry()

        val afterExpense = vm.uiState.first { it.monthlyExpenseMinor == 3050L }
        assertEquals(1, afterExpense.dayGroups.size)
        val recordedTx = afterExpense.dayGroups.first().items.single()
        assertEquals(3050L, recordedTx.amountMinor)
        assertEquals("餐饮", recordedTx.primaryCategory)
        assertEquals("外卖", recordedTx.subCategory)
        assertEquals("加班轻食外卖", recordedTx.note)
        assertEquals(1, afterExpense.breakdownEntries.size)
        assertEquals("餐饮", afterExpense.breakdownEntries.first().name)
        assertEquals(1.0f, afterExpense.breakdownEntries.first().ratio, 0.001f)

        // 记录一笔收入验证收入汇总与结余计算逻辑
        val salary = afterExpense.incomeCategories.first { it.name == "工资" }
        vm.openNewEntry()
        vm.updateDraft(
            vm.uiState.value.draft.copy(
                type = TransactionType.INCOME,
                selectedPrimaryId = salary.id,
                amountDisplay = "1000.00",
                noteText = "奖金发放"
            )
        )
        vm.confirmEntry()

        val afterIncome = vm.uiState.first { it.monthlyIncomeMinor == 100000L }
        assertEquals(3050L, afterIncome.monthlyExpenseMinor)

        // 再打开外卖记账，验证 note_usage_stats 高频备注自动提示
        vm.openNewEntry()
        vm.updateDraft(
            vm.uiState.value.draft.copy(
                type = TransactionType.EXPENSE,
                selectedPrimaryId = dining.id,
                selectedSubCategory = "外卖",
                selectedSubCategoryId = takeoutId
            )
        )
        val withSuggestions = vm.uiState.first { it.noteSuggestions.contains("加班轻食外卖") }
        assertEquals("加班轻食外卖", withSuggestions.noteSuggestions.first())
    }

    @Test
    fun editAndSoftDeleteWithUndo_updatesAndRestoresTransaction() = runTest {
        val vm = createViewModel()
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        val seeded = vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }

        val transport = seeded.expenseCategories.first { it.name == "交通" }
        vm.openNewEntry()
        vm.updateDraft(
            vm.uiState.value.draft.copy(
                selectedPrimaryId = transport.id,
                selectedSubCategory = "打车",
                selectedSubCategoryId = transport.subCategoryIds["打车"],
                amountDisplay = "35.00",
                noteText = "机场快车"
            )
        )
        vm.confirmEntry()
        val saved = vm.uiState.first { it.dayGroups.isNotEmpty() && !it.isEntryActive && !it.isSaving }
        val created = saved.dayGroups.first().items.single()

        // 编辑修改金额与备注
        vm.openEditEntry(created)
        val editing = vm.uiState.first { it.isEntryActive && it.draft.editingTransactionId == created.id }
        vm.updateDraft(
            editing.draft.copy(
                amountDisplay = "42.50",
                noteText = "机场专车"
            )
        )
        vm.confirmEntry()
        val updatedState = vm.uiState.first { it.monthlyExpenseMinor == 4250L && !it.isEntryActive }
        val updatedTx = updatedState.dayGroups.first().items.single()
        assertEquals("机场专车", updatedTx.note)

        // 软删除后展示撤销条
        vm.softDeleteTransaction(updatedTx)
        val afterDelete = vm.uiState.first { it.dayGroups.isEmpty() && it.undoBanner != null }
        assertEquals(0L, afterDelete.monthlyExpenseMinor)
        assertNotNull(afterDelete.undoBanner)

        // 点击撤销恢复原账单
        vm.undoLastDelete()
        val afterUndo = vm.uiState.first { it.dayGroups.isNotEmpty() && it.undoBanner == null }
        assertEquals(4250L, afterUndo.monthlyExpenseMinor)
        assertNull(afterUndo.undoBanner)
        assertEquals("机场专车", afterUndo.dayGroups.first().items.single().note)
    }

    @Test
    fun monthSwitchAndOfflineSearch_filtersTransactionsAccurately() = runTest {
        val vm = createViewModel()
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        val seeded = vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }
        val coffee = seeded.expenseCategories.first { it.name == "饮品" }

        val novTs = Instant.parse("2026-11-18T08:00:00Z").toEpochMilli()
        val decTs = Instant.parse("2026-12-03T09:00:00Z").toEpochMilli()
        repository.recordTransaction(TransactionType.EXPENSE, 2200L, coffee.id, coffee.subCategoryIds["拿铁"], "燕麦拿铁", novTs)
        repository.recordTransaction(TransactionType.EXPENSE, 3800L, coffee.id, coffee.subCategoryIds["手冲"], "埃塞手冲", decTs)

        val decState = vm.uiState.first { it.monthlyExpenseMinor == 3800L }
        assertEquals(YearMonthKey(2026, 12), decState.selectedMonth)
        assertEquals("埃塞手冲", decState.dayGroups.first().items.single().note)

        // 切换至 11 月
        vm.selectMonth(YearMonthKey(2026, 11))
        val novState = vm.uiState.first { it.selectedMonth == YearMonthKey(2026, 11) && it.monthlyExpenseMinor == 2200L }
        assertEquals("燕麦拿铁", novState.dayGroups.first().items.single().note)

        // 离线搜索跨月命中
        vm.openSearch()
        vm.updateSearchQuery("拿铁")
        val searchState = vm.uiState.first { state ->
            state.searchQuery == "拿铁" &&
                state.searchResults.flatMap { g -> g.items }.let { items ->
                    items.size == 1 && items.single().note == "燕麦拿铁"
                }
        }
        assertEquals(1, searchState.searchResults.first().items.size)
        assertEquals("燕麦拿铁", searchState.searchResults.first().items.single().note)

        // 跨年同月日分组应具有唯一 dateKey 并标注年份，避免 LazyColumn key 冲突
        val prevYearTs = Instant.parse("2025-12-03T09:00:00Z").toEpochMilli()
        repository.recordTransaction(TransactionType.EXPENSE, 1500L, coffee.id, coffee.subCategoryIds["手冲"], "去年同日手冲", prevYearTs)
        vm.updateSearchQuery("手冲")
        val crossYearState = vm.uiState.first { it.searchResults.size == 2 }
        val keys = crossYearState.searchResults.map { it.dateKey }
        assertEquals(listOf("2026-12-03", "2025-12-03"), keys)
        assertTrue(crossYearState.searchResults.all { it.dateLabel.contains("年") })
    }

    @Test
    fun confirmEntry_withPendingOperandReset_doesNotDoubleAmountAndUpdatesNoteAtomically() = runTest {
        val vm = createViewModel()
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        val seeded = vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }
        val dining = seeded.expenseCategories.first { it.name == "餐饮" }

        vm.openNewEntry()
        vm.updateDraft(
            vm.uiState.value.draft.copy(
                selectedPrimaryId = dining.id,
                amountDisplay = "18",
                expressionHint = "18 +",
                pendingOperandReset = true
            )
        )
        vm.updateDraftNote("原子备注")
        vm.confirmEntry()

        val saved = vm.uiState.first { it.monthlyExpenseMinor > 0L }
        assertEquals(1800L, saved.monthlyExpenseMinor)
        assertEquals("原子备注", saved.dayGroups.first().items.single().note)
    }

    @Test
    fun savedStateHandle_restoresDraftTabAndMonthAcrossViewModelRecreation() = runTest {
        val sharedHandle = SavedStateHandle()
        val vm1 = createViewModel(sharedHandle)
        backgroundScope.launch(testDispatcher) { vm1.uiState.collect {} }
        val seeded = vm1.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }
        val shopping = seeded.expenseCategories.first { it.name == "购物" }

        vm1.selectMonth(YearMonthKey(2026, 11))
        vm1.selectTab(1)
        vm1.openNewEntry()
        vm1.updateDraft(
            vm1.uiState.value.draft.copy(
                selectedPrimaryId = shopping.id,
                amountDisplay = "199.00",
                noteText = "键盘键帽"
            )
        )

        // 使用同一 SavedStateHandle 重建 ViewModel（模拟折叠展开或配置变更）
        val vm2 = createViewModel(sharedHandle)
        backgroundScope.launch(testDispatcher) { vm2.uiState.collect {} }
        val restored = vm2.uiState.first { it.expenseCategories.isNotEmpty() }

        assertEquals(YearMonthKey(2026, 11), restored.selectedMonth)
        assertTrue(restored.isEntryActive)
        assertEquals(shopping.id, restored.draft.selectedPrimaryId)
        assertEquals("199.00", restored.draft.amountDisplay)
        assertEquals("键盘键帽", restored.draft.noteText)

        vm2.setNavRailSide(NavRailSide.LEFT)
        val railUpdated = vm2.uiState.first { it.navRailSide == NavRailSide.LEFT }
        assertEquals(NavRailSide.LEFT, railUpdated.navRailSide)
    }

    @Test
    fun categoryManagement_createRenameAndSafeDeleteMigratesTransactions() = runTest {
        val vm = createViewModel()
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        val seeded = vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }

        vm.createCategory(TransactionType.EXPENSE, null, "宠物", "pet")
        val withCustom = vm.uiState.first { state -> state.expenseCategories.any { it.name == "宠物" } }
        val petCat = withCustom.expenseCategories.first { it.name == "宠物" }
        val otherCat = withCustom.expenseCategories.first { it.name == "其他" }

        // 记一笔自定义分类账单
        vm.openNewEntry()
        vm.updateDraft(
            vm.uiState.value.draft.copy(
                selectedPrimaryId = petCat.id,
                amountDisplay = "68.00",
                noteText = "猫粮"
            )
        )
        vm.confirmEntry()
        vm.uiState.first { it.monthlyExpenseMinor == 6800L }

        // 重命名与安全删除迁移
        vm.renameCategory(petCat.id, "毛孩子")
        vm.uiState.first { state -> state.expenseCategories.any { it.name == "毛孩子" } }

        vm.deleteCategorySafely(petCat.id, otherCat.id)
        val afterDelete = vm.uiState.first { state ->
            state.expenseCategories.none { it.id == petCat.id } &&
                state.dayGroups.firstOrNull()?.items?.singleOrNull()?.primaryCategory == "其他"
        }
        val migratedTx = afterDelete.dayGroups.first().items.single()
        assertEquals("其他", migratedTx.primaryCategory)
        assertEquals(6800L, migratedTx.amountMinor)
        assertFalse(afterDelete.dayGroups.isEmpty())
    }

    @Test
    fun categoryUpdateIconReorderAndSubIconPropagation_updatesUiStateInRealTime() = runTest {
        val vm = createViewModel()
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        val seeded = vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }

        val dining = seeded.expenseCategories.first { it.name == "餐饮" }
        vm.createCategory(TransactionType.EXPENSE, dining.id, "创意日料", "sushi")
        val withSub = vm.uiState.first { state ->
            state.expenseCategories.first { it.id == dining.id }.subCategories.contains("创意日料")
        }
        val subId = withSub.expenseCategories.first { it.id == dining.id }.subCategoryIds.getValue("创意日料")

        // 记一笔归属于该二级分类的账单
        vm.openNewEntry()
        vm.updateDraft(
            vm.uiState.value.draft.copy(
                selectedPrimaryId = dining.id,
                selectedSubCategory = "创意日料",
                selectedSubCategoryId = subId,
                amountDisplay = "128.00",
                noteText = "寿司拼盘"
            )
        )
        vm.confirmEntry()
        val saved = vm.uiState.first { it.monthlyExpenseMinor == 12800L }
        assertEquals("sushi", saved.dayGroups.first().items.single().subCategoryIconKey)

        // 修改二级分类名称与扩展图标，历史账单与分类树实时更新
        vm.updateCategory(subId, "寿司料理", "ramen")
        val renamedState = vm.uiState.first { state ->
            state.dayGroups.firstOrNull()?.items?.singleOrNull()?.subCategory == "寿司料理"
        }
        assertEquals("ramen", renamedState.dayGroups.first().items.single().subCategoryIconKey)

        // 一级分类排序更新
        val currentIds = renamedState.expenseCategories.map { it.id }
        val swapped = listOf(currentIds[1], currentIds[0]) + currentIds.drop(2)
        vm.reorderCategories(swapped)
        val reordered = vm.uiState.first { it.expenseCategories.map { c -> c.id } == swapped }
        assertEquals(swapped, reordered.expenseCategories.map { it.id })
    }

    @Test
    fun statisticsDrillDownYearSwitchUndoAndSavedStateRestoration_staysConsistent() = runTest {
        val sharedHandle = SavedStateHandle()
        val vm = createViewModel(sharedHandle)
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        val seeded = vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }

        val dining = seeded.expenseCategories.first { it.name == "餐饮" }
        val takeoutSubId = dining.subCategoryIds.getValue("外卖")
        val transport = seeded.expenseCategories.first { it.name == "交通" }
        val salary = seeded.incomeCategories.first { it.name == "工资" }

        val novTs = Instant.parse("2026-11-02T10:00:00Z").toEpochMilli()
        val decTs1 = Instant.parse("2026-12-01T10:00:00Z").toEpochMilli()
        val decTs2 = Instant.parse("2026-12-03T12:00:00Z").toEpochMilli()
        repository.recordTransaction(TransactionType.EXPENSE, 4000L, dining.id, takeoutSubId, "11月外卖", novTs)
        val txDecDining = repository.recordTransaction(TransactionType.EXPENSE, 6000L, dining.id, takeoutSubId, "12月外卖", decTs1)
        repository.recordTransaction(TransactionType.EXPENSE, 2000L, transport.id, null, "12月打车", decTs2)
        repository.recordTransaction(TransactionType.INCOME, 100000L, salary.id, null, "12月工资", decTs2)

        val statsReady = vm.uiState.first {
            it.stats.monthlyStats.totalExpenseMinor == 8000L &&
                it.stats.monthlyStats.totalIncomeMinor == 100000L &&
                it.stats.yearlyStats.totalExpenseMinor == 12000L
        }
        assertEquals(100000L, statsReady.stats.monthlyStats.totalIncomeMinor)
        assertEquals(92000L, statsReady.stats.monthlyStats.netBalanceMinor)
        assertEquals(4000L, statsReady.stats.monthlyStats.comparison?.expenseDeltaMinor)
        assertEquals("12月1日-12月3日", statsReady.stats.monthlyStats.comparison?.currentRangeLabel)
        assertEquals("11月1日-11月3日", statsReady.stats.monthlyStats.comparison?.previousRangeLabel)
        assertEquals(6000L, statsReady.stats.monthlyStats.categoryRankings.first().amountMinor)

        // 点击餐饮下钻二级“外卖”及切换至趋势/年度，并从年度 11 月下钻
        vm.selectStatsDrillPrimary(dining.id)
        vm.selectStatsDrillSub(takeoutSubId)
        val drilled = vm.uiState.first {
            it.stats.selectedPrimaryCategoryId == dining.id && it.stats.selectedSubCategoryId == takeoutSubId
        }
        assertTrue(drilled.stats.drillDownTransactions.isEmpty())
        backgroundScope.launch(testDispatcher) { vm.statsDetail.collect {} }
        vm.openStatsDetails(StatsDetailScope(
            "12月外卖", LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1),
            TransactionType.EXPENSE, dining.id, takeoutSubId
        ))
        val detail = requireNotNull(vm.statsDetail.first { it != null && !it.loading })
        assertEquals("12月外卖", detail.groups.first().items.single().note)
        vm.closeStatsDetails()

        // 软删除 txDecDining 后统计实时扣减，撤销后实时恢复
        val targetPreviewTx = drilled.dayGroups.flatMap { it.items }.first { it.id == txDecDining }
        vm.softDeleteTransaction(targetPreviewTx)
        val afterSoftDelete = vm.uiState.first {
            it.stats.monthlyStats.totalExpenseMinor == 2000L &&
                it.stats.yearlyStats.totalExpenseMinor == 6000L
        }
        assertEquals(6000L, afterSoftDelete.stats.yearlyStats.totalExpenseMinor)

        vm.undoLastDelete()
        vm.uiState.first {
            it.stats.monthlyStats.totalExpenseMinor == 8000L &&
                it.stats.yearlyStats.totalExpenseMinor == 12000L
        }

        // 年度下钻月份 & SavedStateHandle 状态恢复
        vm.setStatsPeriodMode(StatsPeriodMode.YEARLY)
        vm.drillIntoMonthFromYear(2026, 11)
        val novDrilled = vm.uiState.first {
            it.selectedMonth == YearMonthKey(2026, 11) &&
                it.stats.periodMode == StatsPeriodMode.MONTHLY &&
                it.stats.monthlyStats.totalExpenseMinor == 4000L
        }
        assertEquals(4000L, novDrilled.stats.monthlyStats.totalExpenseMinor)

        vm.setStatsPeriodMode(StatsPeriodMode.TREND)
        vm.setTrendGranularity(TrendGranularity.MONTHLY)
        vm.uiState.first {
            it.stats.periodMode == StatsPeriodMode.TREND &&
                it.stats.trendGranularity == TrendGranularity.MONTHLY
        }
        val recreated = createViewModel(sharedHandle)
        backgroundScope.launch(testDispatcher) { recreated.uiState.collect {} }
        val restored = recreated.uiState.first { it.expenseCategories.isNotEmpty() }
        assertEquals(StatsPeriodMode.TREND, restored.stats.periodMode)
        assertEquals(TrendGranularity.MONTHLY, restored.stats.trendGranularity)
        assertEquals(YearMonthKey(2026, 11), restored.selectedMonth)
    }

    @Test
    fun calendarPrimaryEventAndMultiFilterBatchOperations_staySynchronizedOnEditDeleteUndoMigrate() = runTest {
        val vm = createViewModel()
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        val seeded = vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }

        val dining = seeded.expenseCategories.first { it.name == "餐饮" }
        val takeoutSubId = dining.subCategoryIds.getValue("外卖")
        val transport = seeded.expenseCategories.first { it.name == "交通" }
        val taxiSubId = transport.subCategoryIds.getValue("打车")

        val day3Ts = Instant.parse("2026-12-03T10:00:00Z").toEpochMilli()
        val txSmall = repository.recordTransaction(TransactionType.EXPENSE, 2500L, dining.id, takeoutSubId, "午饭外卖", day3Ts)
        val txLarge = repository.recordTransaction(TransactionType.EXPENSE, 9000L, transport.id, taxiSubId, "机场打车", day3Ts + 1000)

        // 日历视图：12月3日主消费事件应取单笔最大的「打车」图标（90元），总支出 115 元
        vm.openCalendar()
        vm.selectCalendarDate(LocalDate.of(2026, 12, 3))
        val calInitial = vm.uiState.first { state ->
            val cell = state.calendarSnapshot?.cells?.firstOrNull { it.inCurrentMonth && it.date == LocalDate.of(2026, 12, 3) }
            cell?.totalExpenseMinor == 11500L
        }
        val day3Cell = calInitial.calendarSnapshot!!.cells.first { it.inCurrentMonth && it.date == LocalDate.of(2026, 12, 3) }
        assertEquals("taxi", day3Cell.primaryExpenseEvent?.iconKey)
        assertEquals(2, calInitial.calendarSnapshot!!.selectedDayGroups.first().items.size)

        // 软删除最大单笔 txLarge 后，日历主消费事件实时切换为「外卖」，撤销后恢复「打车」
        val largePreview = calInitial.dayGroups.flatMap { it.items }.first { it.id == txLarge }
        vm.softDeleteTransaction(largePreview)
        val calAfterDelete = vm.uiState.first { state ->
            val cell = state.calendarSnapshot?.cells?.firstOrNull { it.inCurrentMonth && it.date == LocalDate.of(2026, 12, 3) }
            cell?.totalExpenseMinor == 2500L && cell.primaryExpenseEvent?.iconKey == "takeout"
        }
        assertEquals(txSmall, calAfterDelete.calendarSnapshot!!.cells.first { it.date == LocalDate.of(2026, 12, 3) }.primaryExpenseEvent?.transactionId)

        vm.undoLastDelete()
        vm.uiState.first { state ->
            val cell = state.calendarSnapshot?.cells?.firstOrNull { it.inCurrentMonth && it.date == LocalDate.of(2026, 12, 3) }
            cell?.totalExpenseMinor == 11500L && cell.primaryExpenseEvent?.iconKey == "taxi"
        }

        // 组合筛选 + 多选批量修改分类 + 批量软删与撤销
        vm.closeCalendar()
        vm.openSearch()
        vm.updateHistoryFilter {
            it.copy(
                datePreset = DateRangePreset.CURRENT_MONTH,
                type = TransactionType.EXPENSE,
                minAmountMinor = 2000L
            )
        }
        val filteredState = vm.uiState.first { it.searchResults.flatMap { g -> g.items }.size == 2 }
        val allIds = filteredState.searchResults.flatMap { g -> g.items }.map { it.id }

        vm.enterBatchSelection()
        vm.selectAllBatchTx(allIds)
        vm.batchUpdateCategoryForSelected(dining.id, takeoutSubId)
        val afterBatchCategory = vm.uiState.first { state ->
            !state.isBatchSelectionMode &&
                state.dayGroups.flatMap { g -> g.items }.all { it.primaryCategoryId == dining.id && it.subCategoryId == takeoutSubId }
        }
        assertEquals("takeout", afterBatchCategory.calendarSnapshot!!.cells.first { it.date == LocalDate.of(2026, 12, 3) }.primaryExpenseEvent?.iconKey)

        // 批量软删除并一键撤销恢复
        vm.enterBatchSelection()
        vm.selectAllBatchTx(allIds)
        vm.batchSoftDeleteSelected()
        val afterBatchDel = vm.uiState.first { it.monthlyExpenseMinor == 0L && it.undoBanner != null }
        assertEquals(2, afterBatchDel.undoBanner?.transactionIds?.size)

        vm.undoLastDelete()
        vm.uiState.first { it.monthlyExpenseMinor == 11500L && it.undoBanner == null }

        vm.resetHistoryFilter()
        val afterReset = vm.uiState.first { !it.historyFilter.isActive }
        assertEquals(DateRangePreset.ALL, afterReset.historyFilter.datePreset)
    }

    @Test
    fun reviewRegressions_editFromCalendarClosesCalendar_filterChangeClearsBatch_andMonthSwitchClearsSubDrill() = runTest {
        val sharedHandle = SavedStateHandle()
        val vm = createViewModel(sharedHandle)
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        val seeded = vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }

        val dining = seeded.expenseCategories.first { it.name == "餐饮" }
        val takeoutSubId = dining.subCategoryIds.getValue("外卖")
        val decTs = Instant.parse("2026-12-03T10:00:00Z").toEpochMilli()
        repository.recordTransaction(TransactionType.EXPENSE, 3200L, dining.id, takeoutSubId, "午饭", decTs)

        vm.openCalendar()
        val calState = vm.uiState.first { it.isCalendarOpen && it.dayGroups.isNotEmpty() }
        val tx = calState.dayGroups.first().items.single()

        // 缺陷 #1 回归：日历点编辑后必须关闭 isCalendarOpen 才能显出编辑器
        vm.openEditEntry(tx)
        val editState = vm.uiState.first { it.isEntryActive }
        assertFalse(editState.isCalendarOpen)
        assertFalse(editState.isSearchOpen)
        vm.closeEntry()

        // 缺陷 #5 回归：批量选中后变更筛选条件必须清空已选 ID，防误删不可见账单
        vm.openSearch()
        vm.enterBatchSelection(tx.id)
        assertTrue(vm.uiState.first { it.selectedBatchTxIds.contains(tx.id) }.isBatchSelectionMode)
        vm.updateHistoryFilter { it.copy(keyword = "其他关键字") }
        val afterFilterChange = vm.uiState.first { it.historyFilter.keyword == "其他关键字" }
        assertTrue(afterFilterChange.selectedBatchTxIds.isEmpty())

        // 缺陷 #6 回归：切换月份时清空残留的二级下钻选中态
        vm.closeSearch()
        vm.selectStatsDrillPrimary(dining.id)
        vm.selectStatsDrillSub(takeoutSubId)
        vm.uiState.first { it.stats.selectedSubCategoryId == takeoutSubId }
        vm.selectMonth(YearMonthKey(2026, 11))
        val afterMonthSwitch = vm.uiState.first { it.selectedMonth == YearMonthKey(2026, 11) }
        assertNull(afterMonthSwitch.stats.selectedSubCategoryId)
    }

    @Test
    fun m35CrossViewConsistency_homeStatsAndCalendarMatchExactSameMonthTotals() = runTest {
        val vm = createViewModel()
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        val seeded = vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }

        val dining = seeded.expenseCategories.first { it.name == "餐饮" }
        val takeoutId = dining.subCategoryIds.getValue("外卖")
        val salary = seeded.incomeCategories.first { it.name == "工资" }

        repository.recordTransaction(TransactionType.EXPENSE, 3800L, dining.id, takeoutId, "早午饭", Instant.parse("2026-12-01T08:00:00Z").toEpochMilli())
        repository.recordTransaction(TransactionType.EXPENSE, 145000L, dining.id, null, "聚餐", Instant.parse("2026-12-02T12:00:00Z").toEpochMilli())
        val deletedId = repository.recordTransaction(TransactionType.EXPENSE, 99000L, dining.id, null, "待删除", Instant.parse("2026-12-02T18:00:00Z").toEpochMilli())
        repository.softDeleteTransaction(deletedId)
        repository.recordTransaction(TransactionType.INCOME, 1850000L, salary.id, null, "月薪", Instant.parse("2026-12-10T09:00:00Z").toEpochMilli())

        val state = vm.uiState.first { it.monthlyExpenseMinor == 148800L && it.monthlyIncomeMinor == 1850000L }
        val calendar = requireNotNull(state.calendarSnapshot)
        assertEquals(state.monthlyExpenseMinor, state.stats.monthlyStats.totalExpenseMinor)
        assertEquals(state.monthlyIncomeMinor, state.stats.monthlyStats.totalIncomeMinor)
        assertEquals(state.monthlyExpenseMinor, calendar.monthExpenseMinor)
        assertEquals(state.monthlyIncomeMinor, calendar.monthIncomeMinor)
        assertEquals(state.monthlyExpenseMinor, calendar.cells.filter { it.inCurrentMonth }.sumOf { it.totalExpenseMinor })
        assertEquals(state.monthlyIncomeMinor, calendar.cells.filter { it.inCurrentMonth }.sumOf { it.totalIncomeMinor })

        // 多选一致性：传入不可见 ID 时，uiState 自动裁剪且取消选择可清空
        vm.openSearch()
        val searchReady = vm.uiState.first { it.searchResults.flatMap { g -> g.items }.size == 3 }
        val visibleIds = searchReady.searchResults.flatMap { it.items }.map { it.id }
        vm.enterBatchSelection()
        vm.selectAllBatchTx(visibleIds + listOf(999999L))
        val selectedState = vm.uiState.first { it.selectedBatchTxIds.size == 3 }
        assertEquals(visibleIds.toSet(), selectedState.selectedBatchTxIds)
        vm.selectAllBatchTx(emptyList())
        val cleared = vm.uiState.first { it.selectedBatchTxIds.isEmpty() }
        assertTrue(cleared.isBatchSelectionMode)
        assertTrue(cleared.selectedBatchTxIds.isEmpty())
    }

    @Test
    fun editImportedZeroAmountTransaction_savesNoteAndCategoryWithoutZeroRejection() = runTest {
        val importRepo = com.foldledger.app.core.data.importer.ImportExecutionRepository(database)
        val vm = createViewModel()
        backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        val seeded = vm.uiState.first { it.isSeeded && it.expenseCategories.isNotEmpty() }

        // 1. 导入一笔 0.00 元历史账单
        val csv = """
            日期,类型,金额,分类,备注
            2026-12-02 10:00:00,支出,0.00,餐饮,免单券零元记录
        """.trimIndent().toByteArray(java.nio.charset.StandardCharsets.UTF_8)
        val analysis = importRepo.analyzeBytes(csv, "zero.csv", zoneId = fixedClock.zone)
        importRepo.commitImport(
            com.foldledger.app.core.data.importer.ImportExecutionPlan(
                analysis = analysis,
                mappingDecisions = analysis.categoryMappings.associate { it.key to it.recommendedDecision },
                duplicateActions = emptyMap()
            )
        )
        val loadedState = vm.uiState.first { it.dayGroups.flatMap { g -> g.items }.any { tx -> tx.note == "免单券零元记录" } }
        val zeroTx = loadedState.dayGroups.flatMap { it.items }.first { it.note == "免单券零元记录" }
        assertEquals(0L, zeroTx.amountMinor)

        // 2. 通过记账编辑模式修改零元账单备注应保存成功
        val transport = seeded.expenseCategories.first { it.name == "交通" }
        vm.openEditEntry(zeroTx)
        vm.updateDraft(
            vm.uiState.value.draft.copy(
                selectedPrimaryId = transport.id,
                selectedSubCategory = null,
                selectedSubCategoryId = null,
                noteText = "免单券已核对"
            )
        )
        vm.confirmEntry()
        val updatedState = vm.uiState.first { state ->
            state.dayGroups.flatMap { it.items }.any { it.id == zeroTx.id && it.note == "免单券已核对" }
        }
        val editedTx = updatedState.dayGroups.flatMap { it.items }.first { it.id == zeroTx.id }
        assertEquals(0L, editedTx.amountMinor)
        assertEquals("交通", editedTx.primaryCategory)

        // 3. 新建常规手工账单仍禁止 0 元
        vm.openNewEntry()
        vm.confirmEntry(vm.uiState.value.draft.copy(amountDisplay = "0"))
        val errState = vm.uiState.first { it.errorMessage != null }
        assertTrue(errState.errorMessage!!.contains("大于 0"))
    }

    private fun createViewModel(handle: SavedStateHandle = SavedStateHandle(), storage: LedgerRepository = repository): LedgerViewModel =
        LedgerViewModel(
            ledgerRepository = storage,
            preferencesStore = fakePreferences,
            savedStateHandle = handle,
            clock = fixedClock
        ).also(models::add)

    private class FakeUserPreferencesStore : UserPreferencesStore {
        private val auto = MutableStateFlow(false)
        private val side = MutableStateFlow(NavRailSide.RIGHT)
        override val isAutoAccountingEnabled: Flow<Boolean> = auto
        override val navRailSide: Flow<NavRailSide> = side
        override suspend fun setAutoAccountingEnabled(enabled: Boolean) {
            auto.value = enabled
        }
        override suspend fun setNavRailSide(side: NavRailSide) {
            this.side.value = side
        }
    }
}
