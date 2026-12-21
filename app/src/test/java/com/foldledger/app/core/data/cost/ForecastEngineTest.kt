package com.foldledger.app.core.data.cost

import org.junit.Assert.*
import org.junit.Test
import java.math.BigInteger
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.util.zip.GZIPInputStream

class ForecastEngineTest {
    private val start = LocalDate.parse("2026-09-01")
    private val today = LocalDate.parse("2026-12-09")
    private val food = ForecastCategory(1, 10)
    private val housing = ForecastCategory(2, 20)
    private val rows = generateSequence(start) { it.plusDays(1) }.takeWhile { it <= today }.map {
        ForecastExpense(it.toString(), it, if (it.dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)) 1500L else 1100L, food)
    }.toList()
    private val due = today.plusDays(6)
    private val rent = ForecastPayment("rent", due, due, "房租", 310_000, ForecastKind.FIXED, housing)
    private fun run(rows: List<ForecastExpense> = this.rows, payments: List<ForecastPayment> = emptyList()) =
        ForecastEngine.calculate(ForecastInput(today, start, rows, payments))

    @Test fun webParityAcross540FrozenCutoffs() {
        val resource = checkNotNull(javaClass.getResourceAsStream("/forecast-web-golden.tsv.gz"))
        val categoryKeys = linkedMapOf<String, Long>()
        fun category(primary: String, sub: String): ForecastCategory {
            val a = categoryKeys.getOrPut(primary) { categoryKeys.size + 1L }
            val b = categoryKeys.getOrPut("$primary/$sub") { categoryKeys.size + 1L }
            return ForecastCategory(a, b)
        }
        val ledger = mutableListOf<ForecastExpense>()
        var monthlyPlans = mutableListOf<ForecastPayment>()
        var covered = start
        var counter = 0
        var bias = BigInteger.ZERO
        var sumAbsolute = BigInteger.ZERO
        var hits = 0
        GZIPInputStream(resource).bufferedReader().useLines { lines ->
            lines.forEach { line ->
                val row = line.split('\t')
                when (row[0]) {
                    "DATA" -> {
                        covered = LocalDate.parse(row[3])
                        ledger.clear()
                    }
                    "ROW" -> ledger += ForecastExpense(row[1], LocalDate.parse(row[2]), row[3].toLong(), category(row[4], row[5]),
                        kind = if (row[6] == "oneoff") ForecastKind.ONE_OFF else ForecastKind.DAILY,
                        refundOf = row[7].ifEmpty { null })
                    "PLAN" -> {
                        val day = LocalDate.parse(row[2])
                        if (monthlyPlans.firstOrNull()?.day?.month != day.month) monthlyPlans = mutableListOf()
                        monthlyPlans += ForecastPayment(row[1], day, day, row[1], row[3].toLong(),
                            if (row[4] == "fixed") ForecastKind.FIXED else ForecastKind.SUBSCRIPTION, category(row[5], row[6]))
                    }
                    "CHECK" -> {
                        val asOf = LocalDate.parse(row[1])
                        val snapshot = ledger.filter { it.day <= asOf } + monthlyPlans.filter { it.day <= asOf }.map {
                            ForecastExpense("actual:" + it.source, it.day, it.amount, it.category, it.kind,
                                occurrence = it.source to it.original)
                        }
                        val result = ForecastEngine.calculate(ForecastInput(asOf, covered, snapshot, monthlyPlans))
                        fun check(expected: String, value: BigInteger?) = assertEquals("cutoff $asOf at case $counter",
                            expected.ifEmpty { null }?.toBigInteger(), value)
                        assertEquals(row[2].uppercase(java.util.Locale.ROOT), result.status.name)
                        check(row[3], result.current)
                        check(row[4], result.total)
                        check(row[5], result.range?.first)
                        check(row[6], result.range?.second)
                        check(row[7], result.pace.delta)
                        check(row[8], result.monthlyDelta)
                        val target = row[9].toBigInteger()
                        val error = requireNotNull(result.total) - target
                        bias += error
                        sumAbsolute += error.abs()
                        val range = requireNotNull(result.range)
                        if (target in range.first..range.second) hits++
                        assertEquals(result.total, result.categories.sumMinor { requireNotNull(it.total) })
                        counter++
                    }
                }
            }
        }
        assertEquals(540, counter)
        assertEquals(47_691L.exact(), forecastRound(sumAbsolute, counter.toLong()))
        assertEquals((-18_944L).exact(), forecastRound(bias, counter.toLong()))
        assertEquals(382, hits)
    }

    @Test fun paymentsJumpOnDueDateAndCanonicalOccurrenceDeduplicates() {
        val other = rent.copy(kind = ForecastKind.SUBSCRIPTION)
        val baseline = run()
        val result = run(payments = listOf(rent, other))
        assertEquals(listOf(other), result.payments)
        assertEquals(baseline.future.first { it.day == due.minusDays(1) }.value, result.future.first { it.day == due.minusDays(1) }.value)
        assertEquals(rent.amount.exact(), result.future.first { it.day == due }.payment)
        val paid = ForecastExpense("paid", today, rent.amount, housing, ForecastKind.FIXED, occurrence = rent.source to rent.original)
        val prepaid = run(rows + paid, listOf(other))
        assertTrue(prepaid.payments.isEmpty())
        assertEquals(baseline.pace.delta, prepaid.pace.delta)
        assertEquals(rent.amount.exact(), prepaid.current - baseline.current)
    }

    @Test fun linkedRefundIsCappedAndUsesOriginalCategoryAndDate() {
        val purchase = ForecastExpense("purchase", today.minusDays(1), 20_000, food)
        val refund = ForecastExpense("refund", today, 12_000, housing, refundOf = purchase.id)
        val original = run(rows + purchase)
        val corrected = run(rows + purchase + refund + refund.copy(id = "another"))
        assertEquals(20_000L.exact(), original.current - corrected.current)
        assertEquals(original.actual[7], corrected.actual[7])
        assertTrue(corrected.categories.none { it.category.primary == housing.primary })
        assertEquals(run().pace.net, corrected.pace.net)
    }

    @Test fun oneOffAndNotYetKnownDataDoNotTrainRates() {
        val baseline = run()
        val large = ForecastExpense("large", today.minusDays(1), Long.MAX_VALUE, food, ForecastKind.ONE_OFF)
        val unseen = ForecastExpense("import_later", today.minusDays(1), 999_999, food, knownOn = today.plusDays(1))
        val result = run(rows + large + large.copy(id = "other") + unseen, listOf(rent.copy(knownOn = today.plusDays(1))))
        assertEquals(Long.MAX_VALUE.exact() * 2L.exact(), result.current - baseline.current)
        assertEquals(baseline.remaining, result.remaining)
        assertEquals(baseline.pace.net, result.pace.net)
    }

    @Test fun statusesAndActualTodayAreIndependentOfTrainingDay() {
        val complete = today.minusDays(1)
        val initial = ForecastInput(today, start, rows, emptyList(), completeThrough = complete)
        val latest = ForecastEngine.calculate(initial)
        val changed = ForecastEngine.calculate(initial.copy(rows = rows + ForecastExpense("today", today, 24_000, food)))
        assertEquals(latest.pace, changed.pace)
        assertEquals(24_000L.exact(), changed.current - latest.current)
        val sparse = ForecastEngine.calculate(initial.copy(coveredFrom = today.minusDays(2)))
        val unknown = ForecastEngine.calculate(initial.copy(unknownPlans = listOf("待补房租")))
        val gap = ForecastEngine.calculate(initial.copy(gap = true))
        assertEquals(ForecastStatus.SPARSE, sparse.status)
        assertEquals(ForecastStatus.UNKNOWN, unknown.status)
        assertEquals(ForecastStatus.GAP, gap.status)
        for (result in listOf(sparse, unknown, gap)) {
            assertNull(result.total)
            assertTrue(result.future.isEmpty())
        }
        val leap = LocalDate.parse("2028-02-29")
        val closed = ForecastEngine.calculate(ForecastInput(leap, leap.minusMonths(4), emptyList(), emptyList()))
        assertEquals(29, closed.actual.size)
        assertEquals(ForecastStatus.CLOSED, closed.status)
        assertEquals(BigInteger.ZERO, closed.total)
        assertNull(closed.range)
    }

    @Test fun sameDayEstimateSubtractsRecordedDailyButDoesNotDoubleCountTodaysPlan() {
        val live = ForecastInput(today, start, rows.filter { it.day < today }, listOf(rent.copy(day = today)),
            completeThrough = today.minusDays(1))
        val before = ForecastEngine.calculate(live)
        val after = ForecastEngine.calculate(live.copy(rows = live.rows +
            ForecastExpense("observed", today, 400, food)))
        assertEquals(before.total, after.total)
        assertEquals(400L.exact(), after.current - before.current)
        assertEquals(rent.amount.exact(), after.future.first().payment)
        assertEquals(before.pace, after.pace)
    }

    @Test fun firstDayUsesPriorMonthTrainingAndOnlyMonthDaysOnAxis() {
        val first = today.withDayOfMonth(1)
        val result = ForecastEngine.calculate(ForecastInput(first, start, rows, emptyList(), first.minusDays(1)))
        assertEquals(ForecastStatus.EARLY, result.status)
        assertEquals(first, result.actual.single().day)
        assertEquals(YearMonth.from(first).atEndOfMonth(), result.future.last().day)
        assertNull(result.pace.delta)
    }
}
