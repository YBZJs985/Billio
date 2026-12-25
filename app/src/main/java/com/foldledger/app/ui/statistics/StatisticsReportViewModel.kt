package com.foldledger.app.ui.statistics

import android.util.LruCache
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.foldledger.app.core.data.SpendingHabits
import com.foldledger.app.core.data.StatisticsReportSource
import com.foldledger.app.core.model.BillingMonthCycle
import com.foldledger.app.core.model.ReportPeriod
import com.foldledger.app.core.model.ReportRange
import com.foldledger.app.core.model.StatisticsReport
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
internal class StatisticsReportViewModel(
    private val repository: StatisticsReportSource,
    private val saved: SavedStateHandle,
    private val clock: Clock = Clock.systemUTC(),
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    monthStartDayFlow: Flow<Int> = flowOf(1)
) : ViewModel() {
    private data class CalendarDay(val date: LocalDate, val zone: ZoneId)
    private fun calendarDay(): CalendarDay {
        val currentZone = zone()
        return CalendarDay(LocalDate.now(clock.withZone(currentZone)), currentZone)
    }
    private val day = MutableStateFlow(calendarDay())
    private val hadSavedMonth = saved.get<String>("report_month") != null
    private var month = saved.get<String>("report_month")?.let(YearMonth::parse) ?: YearMonth.from(day.value.date)
    private var year = saved.get<Int>("report_year") ?: day.value.date.year
    private var custom = saved.get<String>("report_custom")?.split('/')?.let { (start, end) ->
        ReportRange(ReportPeriod.CUSTOM, LocalDate.parse(start), LocalDate.parse(end))
    }
    private val monthStartDayState = MutableStateFlow(1)
    val monthStartDay = monthStartDayState.asStateFlow()
    private val selected = MutableStateFlow(when (saved.get<String>("report_mode")) {
        ReportPeriod.YEAR.name -> ReportRange.year(year)
        ReportPeriod.CUSTOM.name -> custom ?: ReportRange.month(month, monthStartDayState.value)
        else -> ReportRange.month(month, monthStartDayState.value)
    })
    val range = selected.asStateFlow()

    init {
        viewModelScope.launch {
            var initialized = false
            monthStartDayFlow.map(BillingMonthCycle::clampFirstDay).distinctUntilChanged().collect { firstDay ->
                val changed = monthStartDayState.value != firstDay
                monthStartDayState.value = firstDay
                if (!initialized && !hadSavedMonth) {
                    month = BillingMonthCycle.monthOf(day.value.date, firstDay)
                } else if (initialized && changed) {
                    month = BillingMonthCycle.monthOf(day.value.date, firstDay)
                    saved["report_month"] = month.toString()
                }
                initialized = true
                if (selected.value.mode == ReportPeriod.MONTH) {
                    val next = ReportRange.month(month, firstDay)
                    if (selected.value != next) selected.value = next
                }
            }
        }
    }

    private data class Request(val range: ReportRange, val day: CalendarDay)
    private val cache = LruCache<Request, StatisticsReport>(6)
    val report = combine(selected, day, ::Request).flatMapLatest { request ->
        repository.observe(request.range, request.day.date, request.day.zone)
            .onEach { cache.put(request, it) }
            .map<StatisticsReport, StatisticsReport?> { it }
            .onStart { emit(cache.get(request)) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), null)

    private val habitScope = MutableStateFlow<ReportRange?>(null)
    val habits = combine(selected, habitScope, day) { range, opened, current -> range.takeIf { it == opened } to current.zone }
        .flatMapLatest { (range, zone) ->
            if (range == null) flowOf(null)
            else repository.habits(range, zone).map<SpendingHabits, Pair<ReportRange, SpendingHabits>?> { range to it }
                .onStart { emit(null) }
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), null)

    fun refreshDay() {
        day.value = calendarDay()
    }

    fun showHabits(range: ReportRange?) {
        habitScope.value = range
    }

    fun selectMode(mode: ReportPeriod) = when (mode) {
        ReportPeriod.MONTH -> select(ReportRange.month(month, monthStartDayState.value))
        ReportPeriod.YEAR -> select(ReportRange.year(year))
        ReportPeriod.CUSTOM -> select(custom ?: ReportRange.month(month, monthStartDayState.value).copy(mode = ReportPeriod.CUSTOM))
    }

    fun select(range: ReportRange) {
        when (range.mode) {
            ReportPeriod.MONTH -> {
                month = range.billingMonth
                saved["report_month"] = month.toString()
            }
            ReportPeriod.YEAR -> {
                year = range.start.year
                saved["report_year"] = year
            }
            ReportPeriod.CUSTOM -> {
                custom = range
                saved["report_custom"] = "${range.start}/${range.end}"
            }
        }
        saved["report_mode"] = range.mode.name
        selected.value = range
    }
}
