package com.foldledger.app.ui.statistics

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.foldledger.app.core.data.cost.LivingCostPeriod
import com.foldledger.app.core.data.cost.LivingCostReport
import com.foldledger.app.core.data.cost.LivingCostSource
import com.foldledger.app.core.database.entity.CostNecessity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
internal class LivingCostViewModel(
    private val source: LivingCostSource,
    private val saved: SavedStateHandle,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val zone: () -> ZoneId = ZoneId::systemDefault
) : ViewModel() {

    private data class CalendarDay(val date: LocalDate, val zone: ZoneId)

    data class PeriodSelection(
        val period: LivingCostPeriod,
        val customStart: LocalDate,
        val customEnd: LocalDate
    )

    private fun currentDay(): CalendarDay {
        val z = zone()
        return CalendarDay(LocalDate.now(clock.withZone(z)), z)
    }

    private val day = MutableStateFlow(currentDay())

    private val initialPeriod = saved.get<String>(KEY_PERIOD)
        ?.let { runCatching { LivingCostPeriod.valueOf(it) }.getOrNull() }
        ?: LivingCostPeriod.LAST_90_DAYS
    private val initialStart = saved.get<String>(KEY_CUSTOM_START)
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        ?: day.value.date.minusDays(29L)
    private val initialEnd = saved.get<String>(KEY_CUSTOM_END)
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        ?: day.value.date

    private val _selection = MutableStateFlow(
        PeriodSelection(
            period = initialPeriod,
            customStart = if (initialStart.isAfter(initialEnd)) initialEnd else initialStart,
            customEnd = initialEnd
        )
    )
    val selection: StateFlow<PeriodSelection> = _selection.asStateFlow()

    val report: StateFlow<LivingCostReport?> = combine(_selection, day) { sel, d ->
        sel to d
    }.flatMapLatest { (sel, d) ->
        source.observeReport(
            period = sel.period,
            customStart = sel.customStart,
            customEnd = sel.customEnd,
            anchorToday = d.date,
            zoneId = d.zone
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun refreshDay() {
        day.value = currentDay()
    }

    fun selectPeriod(period: LivingCostPeriod) {
        saved[KEY_PERIOD] = period.name
        _selection.value = _selection.value.copy(period = period)
    }

    fun selectCustomRange(start: LocalDate, end: LocalDate) {
        val orderedStart = if (start.isAfter(end)) end else start
        val orderedEnd = if (start.isAfter(end)) start else end
        saved[KEY_PERIOD] = LivingCostPeriod.CUSTOM.name
        saved[KEY_CUSTOM_START] = orderedStart.toString()
        saved[KEY_CUSTOM_END] = orderedEnd.toString()
        _selection.value = PeriodSelection(LivingCostPeriod.CUSTOM, orderedStart, orderedEnd)
    }

    fun toggleAllOneOff(currentReport: LivingCostReport?) {
        val allIncluded = currentReport != null &&
            currentReport.oneOffItems.isNotEmpty() &&
            currentReport.oneOffItems.all { it.included }
        viewModelScope.launch {
            source.setIncludeAllOneOff(!allIncluded)
        }
    }

    fun toggleSingleOneOff(transactionId: Long, currentlyIncluded: Boolean) {
        viewModelScope.launch {
            source.setTransactionIncludeInLivingCost(transactionId, !currentlyIncluded)
        }
    }

    fun cycleCategoryNecessity(categoryId: Long, @Suppress("UNUSED_PARAMETER") current: CostNecessity) {
        viewModelScope.launch {
            source.cycleCategoryNecessity(categoryId)
        }
    }

    fun toggleCategoryRecurring(categoryId: Long, currentlyRecurring: Boolean) {
        viewModelScope.launch {
            source.setCategoryRecurring(categoryId, !currentlyRecurring)
        }
    }

    fun cycleTransactionNecessity(transactionId: Long, current: CostNecessity) {
        viewModelScope.launch {
            source.cycleTransactionNecessity(transactionId, current)
        }
    }

    companion object {
        private const val KEY_PERIOD = "living_cost_period"
        private const val KEY_CUSTOM_START = "living_cost_custom_start"
        private const val KEY_CUSTOM_END = "living_cost_custom_end"
    }
}
