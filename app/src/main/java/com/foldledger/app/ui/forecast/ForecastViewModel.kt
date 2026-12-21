package com.foldledger.app.ui.forecast

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.foldledger.app.core.data.cost.ForecastRepository
import com.foldledger.app.core.data.cost.ForecastSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
internal class ForecastViewModel(repository: ForecastRepository) : ViewModel() {
    private val clock = MutableStateFlow(currentDay())
    val state = clock.flatMapLatest { (day, zone) -> repository.observe(day, zone) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null as ForecastSnapshot?)

    fun refreshDay() { clock.value = currentDay() }

    private fun currentDay(): Pair<LocalDate, ZoneId> {
        val zone = ZoneId.systemDefault()
        return LocalDate.now(zone) to zone
    }
}
