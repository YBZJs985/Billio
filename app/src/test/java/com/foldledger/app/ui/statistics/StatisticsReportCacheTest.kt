package com.foldledger.app.ui.statistics

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.foldledger.app.core.data.SpendingHabits
import com.foldledger.app.core.data.StatisticsReportSource
import com.foldledger.app.core.model.ReportComparison
import com.foldledger.app.core.model.ReportRange
import com.foldledger.app.core.model.ReportTotals
import com.foldledger.app.core.model.StatisticsReport
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StatisticsReportCacheTest {
    @Test
    fun unqueriedRangeDoesNotReuseOldDataButReturningToExactRangeRestoresCache() = runBlocking {
        val today = LocalDate.parse("2026-12-04")
        val month = ReportRange.month(YearMonth.from(today))
        val year = ReportRange.year(2025)
        val months = Channel<StatisticsReport>(Channel.UNLIMITED)
        val years = Channel<StatisticsReport>(Channel.UNLIMITED)
        val data = object : StatisticsReportSource {
            override fun observe(range: ReportRange, today: LocalDate, zone: ZoneId) =
                (if (range == month) months else years).receiveAsFlow()

            override fun habits(range: ReportRange, zone: ZoneId) = emptyFlow<SpendingHabits>()
        }
        Dispatchers.setMain(Dispatchers.Unconfined)
        val viewModel = StatisticsReportViewModel(data, SavedStateHandle(),
            Clock.fixed(Instant.parse("2026-12-04T10:00:00Z"), ZoneOffset.UTC), { ZoneOffset.UTC })
        try {
            months.send(report(month, 5000))
            assertEquals(5000L, withTimeout(5_000) { viewModel.report.first { it?.range == month } }!!.totals.expense)

            viewModel.select(year)
            withTimeout(5_000) { viewModel.report.first { it == null } }
            years.send(report(year, 41000))
            assertEquals(41000L, withTimeout(5_000) { viewModel.report.first { it?.range == year } }!!.totals.expense)

            viewModel.select(month)
            // The fake source has no second monthly result. This can complete only from the exact cached range.
            assertEquals(5000L, withTimeout(5_000) { viewModel.report.first { it?.range == month } }!!.totals.expense)
        } finally {
            viewModel.viewModelScope.cancel()
            Dispatchers.resetMain()
            months.close()
            years.close()
        }
    }

    private fun report(range: ReportRange, expense: Long): StatisticsReport {
        val totals = ReportTotals(expense, 0)
        val comparison = ReportComparison(range, range.shift(-1), totals, ReportTotals(0, 0), emptyMap(), emptyMap())
        return StatisticsReport(range, totals, 0, emptyMap(), emptyList(), comparison)
    }
}
