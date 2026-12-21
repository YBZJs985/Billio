package com.foldledger.app.ui.runway

import com.foldledger.app.core.data.InsightOverviewRepository
import kotlinx.coroutines.flow.map
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.foldledger.app.core.data.cost.FeatureCard
import com.foldledger.app.core.data.cost.RunwayRepository
import com.foldledger.app.core.data.cost.RunwaySettings
import com.foldledger.app.core.data.cost.RunwaySnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
internal class RunwayViewModel(
    private val repository: RunwayRepository,
    overviewRepository: InsightOverviewRepository,
    moneyFlow: com.foldledger.app.core.data.moneyflow.MoneyFlowRepository
) : ViewModel() {
    private val date = MutableStateFlow(clock())
    val calendar = date.asStateFlow()
    // A tab switch or a brief carousel drag shares the same observation. Outside those
    // consumers do not recompute a year's buckets on every transaction invalidation.
    val overview = date.flatMapLatest { key ->
        overviewRepository.observe(key.first, key.second).map { key to it }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val state = date.flatMapLatest { (day, zone) -> repository.observe(day, zone) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null as RunwaySnapshot?)
    // Keep the same snapshots during navigation instead of rendering an empty card first.
    val balanceOverview = date.flatMapLatest { key -> moneyFlow.observeOverview { key.first } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val feature = repository.feature.stateIn(viewModelScope, SharingStarted.Eagerly, FeatureCard.RUNWAY)
    val writeError = MutableStateFlow(false)

    fun refreshDay() { date.value = clock() }

    fun select(card: FeatureCard) = write { repository.select(card) }

    fun update(change: (RunwaySettings) -> RunwaySettings) = write { repository.update(change) }

    fun dismissError() { writeError.value = false }

    private fun write(action: suspend () -> Unit) {
        viewModelScope.launch {
            try { action() }
            catch (_: IOException) { writeError.value = true }
        }
    }

    private fun clock(): Pair<LocalDate, ZoneId> {
        val zone = ZoneId.systemDefault()
        return LocalDate.now(zone) to zone
    }
}
