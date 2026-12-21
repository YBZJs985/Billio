package com.foldledger.app.core.data.cost

import java.math.BigInteger
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

internal data class ForecastCategory(val primary: Long?, val secondary: Long? = null)

internal enum class ForecastKind(val label: String) {
    DAILY("日常消费"), FIXED("固定支出"), SUBSCRIPTION("订阅续费"), ONE_OFF("已知一次性支出")
}

internal data class ForecastExpense(
    val id: String,
    val day: LocalDate,
    val amount: Long,
    val category: ForecastCategory,
    val kind: ForecastKind = ForecastKind.DAILY,
    val explicitRegular: Boolean = false,
    val refundOf: String? = null,
    val knownOn: LocalDate = day,
    val occurrence: Pair<String, LocalDate>? = null
)

internal data class ForecastPayment(
    val source: String,
    val original: LocalDate,
    val day: LocalDate,
    val title: String,
    val amount: Long,
    val kind: ForecastKind,
    val category: ForecastCategory,
    val knownOn: LocalDate? = null
)

internal enum class ForecastStatus { READY, EARLY, SPARSE, UNKNOWN, GAP, CLOSED }

internal data class ForecastPoint(
    val day: LocalDate,
    val value: BigInteger,
    val low: BigInteger = value,
    val high: BigInteger = value,
    val payment: BigInteger = BigInteger.ZERO
)

internal data class ForecastComparison(
    val net: BigInteger,
    val baseline: BigInteger,
    val delta: BigInteger?,
    val frequency: BigInteger?,
    val ticket: BigInteger?,
    val monthly: BigInteger?
)

internal data class ForecastCategoryTotal(
    val category: ForecastCategory,
    val spent: BigInteger,
    val remaining: BigInteger?,
    val comparison: ForecastComparison,
    val children: List<ForecastCategoryTotal> = emptyList()
) {
    val total get() = remaining?.plus(spent)
}

internal data class ForecastResult(
    val month: YearMonth,
    val asOf: LocalDate,
    val completeThrough: LocalDate,
    val status: ForecastStatus,
    val actual: List<ForecastPoint>,
    val future: List<ForecastPoint>,
    val current: BigInteger,
    val remaining: BigInteger?,
    val composition: Map<ForecastKind, BigInteger?>,
    val payments: List<ForecastPayment>,
    val categories: List<ForecastCategoryTotal>,
    val pace: ForecastComparison,
    val monthlyDelta: BigInteger?,
    val unknownPlans: List<String>,
    val sampleDays: Int,
    val sampleCount: Int
) {
    val total get() = remaining?.plus(current)
    val range get() = future.lastOrNull()?.let { it.low to it.high }
    val knownRemaining get() = payments.sumMinor { it.amount.exact() }
}

internal data class ForecastInput(
    val asOf: LocalDate,
    val coveredFrom: LocalDate?,
    val rows: List<ForecastExpense>,
    val payments: List<ForecastPayment>,
    val completeThrough: LocalDate = asOf,
    val closed: Boolean = completeThrough == YearMonth.from(asOf).atEndOfMonth(),
    val unknownPlans: List<String> = emptyList(),
    val gap: Boolean = false
)

internal inline fun <T> Iterable<T>.sumMinor(value: (T) -> BigInteger): BigInteger =
    fold(BigInteger.ZERO) { sum, item -> sum + value(item) }

internal fun forecastRound(value: BigInteger, divisor: Long): BigInteger {
    val den = divisor.exact()
    val magnitude = (value.abs() + den / 2L.exact()) / den
    return if (value.signum() < 0) -magnitude else magnitude
}

internal fun forecastPercent(value: BigInteger, baseline: BigInteger): BigInteger? =
    baseline.takeIf { it.signum() > 0 }?.let {
        val delta = (value - it) * 100L.exact()
        val magnitude = (delta.abs() + it / 2L.exact()) / it
        if (delta.signum() < 0) -magnitude else magnitude
    }

internal object ForecastEngine {
    private val zero = BigInteger.ZERO

    private data class Entry(val source: ForecastExpense, val amount: BigInteger, val origin: ForecastExpense = source) {
        val day get() = source.day
        val category get() = origin.category
        val isRefund get() = source.refundOf != null
    }

    fun calculate(input: ForecastInput): ForecastResult {
        val asOf = input.asOf
        val month = YearMonth.from(asOf)
        val start = month.atDay(1)
        val end = month.atEndOfMonth()
        val complete = minOf(input.completeThrough, asOf)
        val covered = input.coveredFrom ?: asOf.plusDays(1)
        val actual = actualRows(input.rows, asOf)
        val variable = actual.filter { it.origin.kind == ForecastKind.DAILY }
        val threshold = median(variable.filter {
            !it.isRefund && it.day in complete.minusDays(55)..complete
        }.map(Entry::amount)) * 6L.exact()
        val cutoff = maxOf(50_000L.exact(), threshold)
        val daily = variable.filter { it.origin.explicitRegular || it.origin.amount.exact() < cutoff }
        val training = daily.filter { it.day in maxOf(covered, complete.minusDays(55))..complete }
        val purchases = training.filterNot(Entry::isRefund)
        val sampleDays = purchases.map(Entry::day).distinct().size
        val span = ChronoUnit.DAYS.between(covered, complete) + 1
        val status = when {
            input.gap -> ForecastStatus.GAP
            input.closed && covered <= start -> ForecastStatus.CLOSED
            span < 28 || sampleDays < 12 || purchases.size < 20 || covered > start -> ForecastStatus.SPARSE
            input.unknownPlans.isNotEmpty() -> ForecastStatus.UNKNOWN
            ChronoUnit.DAYS.between(start, complete) < 6 || span < 56 -> ForecastStatus.EARLY
            else -> ForecastStatus.READY
        }
        val projected = status in setOf(ForecastStatus.READY, ForecastStatus.EARLY)
        val quantified = projected || status == ForecastStatus.CLOSED
        val paid = actual.mapNotNull { it.source.occurrence }.toSet()
        val payments = if (status == ForecastStatus.CLOSED) emptyList() else input.payments.asSequence()
            .filter { it.amount > 0 && it.kind != ForecastKind.DAILY && it.day in asOf..end &&
                (it.knownOn == null || it.knownOn <= asOf) && (it.source to it.original) !in paid }
            .sortedWith(compareBy<ForecastPayment> { it.kind != ForecastKind.SUBSCRIPTION }.thenBy { it.day })
            .distinctBy { it.source to it.original }
            .sortedBy { it.day }.toList()
        val current = actual.filter { it.day >= start }
        val rates = if (projected) training.groupBy(Entry::category).mapValues { (_, history) ->
            val workday = rate(history, complete, covered, false)
            val weekend = rate(history, complete, covered, true)
            workday to weekend
        } else emptyMap()
        val partialDaily = if (complete < asOf) daily.filter { it.day == asOf }.groupBy(Entry::category)
            .mapValues { (_, entries) -> entries.sumMinor(Entry::amount).max(zero) } else emptyMap()
        val forecastStart = if (complete < asOf) asOf else asOf.plusDays(1)
        val forecast = if (projected) days(forecastStart, end).flatMap { day ->
            rates.mapNotNull { (category, rate) ->
                val mean = if (weekend(day)) rate.second else rate.first
                val value = if (day == asOf) (mean - partialDaily.getOrDefault(category, zero)).max(zero) else mean
                if (value.signum() == 0) null else Projected(day, category, ForecastKind.DAILY, value)
            }
        } + payments.map { Projected(it.day, it.category, it.kind, it.amount.exact()) } else emptyList()
        val byActualDay = current.groupBy(Entry::day)
        val byFutureDay = forecast.groupBy(Projected::day)
        var cumulative = zero
        val actualPoints = days(start, asOf).map { day ->
            cumulative += byActualDay[day].orEmpty().sumMinor(Entry::amount)
            ForecastPoint(day, cumulative)
        }
        val currentValue = cumulative
        var variableFuture = zero
        val variability = if (status == ForecastStatus.EARLY) 35L else 20L
        val futurePoints = if (projected) days(asOf, end).map { day ->
            val additions = byFutureDay[day].orEmpty()
            val dailyAmount = additions.filter { it.kind == ForecastKind.DAILY }.sumMinor(Projected::amount)
            val payment = additions.sumMinor(Projected::amount) - dailyAmount
            cumulative += dailyAmount + payment
            variableFuture += dailyAmount
            val spread = forecastRound(variableFuture * variability.exact(), 100)
            ForecastPoint(day, cumulative, cumulative - spread, cumulative + spread, payment)
        } else emptyList()
        val composition = ForecastKind.entries.associateWith { kind ->
            if (kind == ForecastKind.DAILY && !quantified) null
            else if (!quantified) payments.filter { it.kind == kind }.sumMinor { it.amount.exact() }
            else forecast.filter { it.kind == kind }.sumMinor(Projected::amount)
        }
        fun comparison(match: (ForecastCategory) -> Boolean = { true }, sub: Boolean = false): ForecastComparison =
            compare(month, complete, covered, actual.filter { match(it.category) }, daily.filter { match(it.category) }, input.gap, sub)
        fun byCategory(category: ForecastCategory, children: List<ForecastCategoryTotal> = emptyList(), leaf: Boolean): ForecastCategoryTotal {
            val match: (ForecastCategory) -> Boolean = if (leaf) ({ it == category }) else ({ it.primary == category.primary })
            return ForecastCategoryTotal(category, current.filter { match(it.category) }.sumMinor(Entry::amount),
                if (quantified) forecast.filter { match(it.category) }.sumMinor(Projected::amount) else null,
                comparison(match, sub = leaf), children)
        }
        val keys = (current.map(Entry::category) + forecast.map(Projected::category)).distinct()
        val categories = keys.groupBy(ForecastCategory::primary).map { (primary, leaves) ->
            val children = leaves.map { byCategory(it, leaf = true) }.sortedByDescending { it.total ?: it.spent }
            byCategory(ForecastCategory(primary), children, leaf = false)
        }.sortedByDescending { it.total ?: it.spent }
        val pace = comparison()
        val remaining = if (quantified) cumulative - currentValue else null
        val monthlyDelta = if (projected) pace.monthly?.takeIf { it >= 10_000L.exact() }
            ?.let { forecastPercent(cumulative, it) } else null
        return ForecastResult(month, asOf, complete, status, actualPoints, futurePoints, currentValue, remaining,
            composition, payments, categories, pace, monthlyDelta, input.unknownPlans, sampleDays, purchases.size)
    }

    private fun actualRows(rows: List<ForecastExpense>, cutoff: LocalDate): List<Entry> {
        val available = rows.filter { it.day <= cutoff && it.knownOn <= cutoff && it.amount > 0 }
        val buys = available.filter { it.refundOf == null }
        val byId = buys.associateBy(ForecastExpense::id)
        val refunded = mutableMapOf<String, BigInteger>()
        val refunds = available.filter { it.refundOf != null }.sortedBy(ForecastExpense::day).mapNotNull { refund ->
            val original = byId[refund.refundOf]?.takeIf { it.day <= refund.day } ?: return@mapNotNull null
            val applied = minOf(refund.amount.exact(), original.amount.exact() - refunded.getOrDefault(original.id, zero))
            if (applied.signum() <= 0) return@mapNotNull null
            refunded[original.id] = refunded.getOrDefault(original.id, zero) + applied
            Entry(refund, -applied, original)
        }
        return buys.map { Entry(it, it.amount.exact()) } + refunds
    }

    private data class Projected(val day: LocalDate, val category: ForecastCategory, val kind: ForecastKind, val amount: BigInteger)

    private fun rate(rows: List<Entry>, complete: LocalDate, covered: LocalDate, weekend: Boolean): BigInteger {
        fun mean(window: Long): BigInteger {
            val first = maxOf(covered, complete.minusDays(window - 1))
            val length = days(first, complete).count { weekend(it) == weekend }
            if (length == 0) return zero
            val sum = rows.filter { it.day >= first && weekend(it.day) == weekend }.sumMinor(Entry::amount)
            return forecastRound(sum, length.toLong())
        }
        return forecastRound(mean(56) * 3L.exact() + mean(28) * 2L.exact(), 5).max(zero)
    }

    private fun compare(month: YearMonth, complete: LocalDate, covered: LocalDate, actual: List<Entry>,
        daily: List<Entry>, gap: Boolean, sub: Boolean): ForecastComparison {
        val start = month.atDay(1)
        val count = (ChronoUnit.DAYS.between(start, complete) + 1).coerceAtLeast(0)
        val present = days(start, complete)
        val monthTotals = mutableListOf<BigInteger>()
        val comparable = mutableListOf<Pair<BigInteger, BigInteger>>()
        for (offset in 1L..3L) {
            val previous = month.minusMonths(offset)
            val from = previous.atDay(1)
            if (from < covered) continue
            val end = previous.atEndOfMonth()
            monthTotals += actual.filter { it.day in from..end }.sumMinor(Entry::amount)
            val endSlice = minOf(from.plusDays(count - 1), end)
            val previousDays = days(from, endSlice)
            val slice = daily.filter { it.day in from..endSlice }
            val eligible = purchases(slice)
            val weighted = listOf(false, true).mapNotNull { kind ->
                val denominator = previousDays.count { weekend(it) == kind }.toLong()
                if (denominator == 0L) return@mapNotNull null
                val multiplier = present.count { weekend(it) == kind }.toLong().exact()
                val total = slice.filter { weekend(it.day) == kind }.sumMinor(Entry::amount)
                val transactions = eligible.count { weekend(it.day) == kind }.toLong().exact()
                forecastRound(total * multiplier, denominator) to forecastRound(transactions * multiplier, denominator)
            }
            if (weighted.size == 2) comparable += weighted.sumMinor { it.first } to weighted.sumMinor { it.second }
        }
        val current = daily.filter { it.day in start..complete }
        val net = current.sumMinor(Entry::amount)
        val now = purchases(current).size.toLong()
        val baseline = median(comparable.map { it.first })
        val historicalCount = median(comparable.map { it.second })
        val enough = !gap && covered <= start && count >= 7 && comparable.size >= 2 &&
            baseline >= (if (sub) 5_000L else 10_000L).exact()
        val countEnough = enough && historicalCount >= 3L.exact()
        return ForecastComparison(net, baseline, if (enough && net.signum() >= 0) forecastPercent(net, baseline) else null,
            if (countEnough) forecastPercent(now.exact(), historicalCount) else null,
            if (countEnough && now >= 3 && net.signum() >= 0) forecastPercent(forecastRound(net, now),
                forecastRound(baseline, historicalCount.toLong())) else null,
            monthTotals.takeIf { it.size >= 2 }?.let(::median))
    }

    private fun purchases(slice: List<Entry>): List<Entry> {
        val credits = slice.filter(Entry::isRefund).groupBy { it.origin.id }
        return slice.filter { !it.isRefund && it.amount + credits[it.source.id].orEmpty().sumMinor(Entry::amount) > zero }
    }

    private fun days(first: LocalDate, last: LocalDate): List<LocalDate> =
        List((ChronoUnit.DAYS.between(first, last) + 1).coerceAtLeast(0).toInt()) { first.plusDays(it.toLong()) }

    private fun weekend(day: LocalDate): Boolean = day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY

    private fun median(values: List<BigInteger>): BigInteger {
        if (values.isEmpty()) return zero
        val sorted = values.sorted()
        return forecastRound(sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2], 2)
    }
}
