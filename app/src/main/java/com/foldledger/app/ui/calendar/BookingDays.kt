package com.foldledger.app.ui.calendar

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.FoldLedgerApplication
import java.time.LocalDate
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers

internal data class BookingDays(val days: Set<LocalDate>, val current: Int, val longest: Int)
internal fun summarizeDays(dates: Iterable<LocalDate>, today: LocalDate): BookingDays {
    val days = dates.filter { it <= today }.toSortedSet()
    var last: LocalDate? = null
    var run = 0
    var best = 0
    for (day in days) {
        run = if (last?.plusDays(1) == day) run + 1 else 1
        best = maxOf(run, best)
        last = day
    }
    return BookingDays(days, if (last == today || last == today.minusDays(1)) run else 0, best)
}

@Composable
internal fun bookingDates(): List<LocalDate> {
    val app = LocalContext.current.applicationContext as? FoldLedgerApplication
    val flow = remember(app, java.time.ZoneId.systemDefault()) {
        app?.appContainer?.database?.transactionDao()?.observeBookingDates()?.map { rows ->
            rows.map { LocalDate.parse(it) }.sortedDescending()
        }?.flowOn(Dispatchers.Default) ?: flowOf(emptyList())
    }
    return flow.collectAsStateWithLifecycle(emptyList()).value
}
