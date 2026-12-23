package com.foldledger.app.core.data

import androidx.room.RoomRawQuery
import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.dao.HabitGroup
import com.foldledger.app.core.database.dao.StatsBucketTotal
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.ReportComparison
import com.foldledger.app.core.model.ReportPeriod
import com.foldledger.app.core.model.ReportPoint
import com.foldledger.app.core.model.ReportRange
import com.foldledger.app.core.model.ReportTotals
import com.foldledger.app.core.model.StatisticsReport
import com.foldledger.app.core.model.TransactionType
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOf

internal data class SpendingHabits(
    val amounts: List<HabitGroup>,
    val hours: List<HabitGroup>,
    val weekdays: List<HabitGroup>,
    val largest: List<TransactionEntity>
) {
    val count get() = amounts.sumOf { it.entries }
    val average get() = StatisticsAggregator.average(amounts.sumMinorOf { it.amount }, count)
}

internal interface StatisticsReportSource {
    fun observe(range: ReportRange, today: LocalDate, zone: ZoneId): Flow<StatisticsReport>
    fun habits(range: ReportRange, zone: ZoneId): Flow<SpendingHabits>
}

internal class StatisticsReportRepository(private val db: FoldLedgerDatabase) : StatisticsReportSource {
    private val refunds = RefundRepository(db)

    override fun observe(range: ReportRange, today: LocalDate, zone: ZoneId): Flow<StatisticsReport> {
        val (current, previous) = range.comparison(today)
        val bins = range.bins()
        val ranges = (bins + listOf(current.start to current.end, previous.start to previous.end))
            .map { (start, end) -> epoch(start, zone) to epoch(end, zone) }
        return db.invalidationTracker.createFlow("transactions", "categories", "refund_links", "claims", "claim_prefs").map {
            val (rows, categories) = db.withTransaction {
                val overrides = refunds.read().overrides(ranges.minOf { it.first }, ranges.maxOf { it.second })
                val query = statsBucketQuery(ranges, countedOnly = true, refundOverrides = overrides)
                db.transactionDao().readStatsBuckets(query).map { it.toTotal() } to db.categoryDao().getAllOnce()
            }
            val byBin = rows.groupBy { it.bucket }
            val periodRows = rows.filter { it.bucket <= bins.size }
            val currentRows = byBin[bins.size + 1].orEmpty()
            val previousRows = byBin[bins.size + 2].orEmpty()
            val totals = periodRows.totals()
            val elapsedEnd = minOf(today.plusDays(1), range.end)
            val divisor = when {
                elapsedEnd <= range.start -> 0
                range.mode == ReportPeriod.YEAR -> ChronoUnit.MONTHS.between(
                    range.start, elapsedEnd.minusDays(1).withDayOfMonth(1)).toInt() + 1
                else -> ChronoUnit.DAYS.between(range.start, elapsedEnd).toInt()
            }
            val categoryIndex = categories.associateBy { it.id }
            StatisticsReport(
                range, totals, StatisticsAggregator.average(currentRows.totals().expense, divisor),
                TransactionType.entries.associateWith { StatisticsAggregator.rankingsFromTotals(periodRows, it, categoryIndex) },
                bins.mapIndexed { index, (start, end) ->
                    val group = byBin[index + 1].orEmpty()
                    val sums = group.totals()
                    ReportPoint(start, end, sums.expense, sums.income,
                        group.sumOf { if (it.type == TransactionType.EXPENSE) it.txCount else 0 },
                        group.sumOf { if (it.type == TransactionType.INCOME) it.txCount else 0 })
                },
                ReportComparison(current, previous, currentRows.totals(), previousRows.totals(),
                    currentRows.categoryTotals(), previousRows.categoryTotals(),
                    currentRows.sampleCounts(), previousRows.sampleCounts())
            )
        }.distinctUntilChanged()
    }

    override fun habits(range: ReportRange, zone: ZoneId): Flow<SpendingHabits> {
        val start = range.start.atStartOfDay(zone).toInstant()
        val end = range.end.atStartOfDay(zone).toInstant()
        if (start >= end) return flowOf(SpendingHabits(emptyList(), emptyList(), emptyList(), emptyList()))
        val segments = buildList {
            var cursor = start
            while (cursor < end) {
                val boundary = zone.rules.nextTransition(cursor)?.instant?.let { minOf(it, end) } ?: end
                add(Triple(cursor.toEpochMilli(), boundary.toEpochMilli(), zone.rules.getOffset(cursor).totalSeconds * 1000L))
                cursor = boundary
            }
        }
        fun clockQuery(net: RefundSql) = RoomRawQuery(
            """
            WITH ${net.cte} offsets(start_ms, end_ms, delta) AS (VALUES ${segments.joinToString(",") { "(?, ?, ?)" }}),
            local_spending AS (
                SELECT occurred_at_epoch_ms + delta AS local_ms, source, ${net.amount} AS amount_minor
                FROM offsets CROSS JOIN transactions ${net.join}
                WHERE is_deleted = 0 AND include_in_totals = 1 AND type = 'EXPENSE'
                  AND occurred_at_epoch_ms >= start_ms AND occurred_at_epoch_ms < end_ms ${net.filter}
            ),
            dimensions AS (
                SELECT CASE WHEN amount_minor < 2000 THEN 0 WHEN amount_minor < 10000 THEN 1
                    WHEN amount_minor < 50000 THEN 2 WHEN amount_minor < 200000 THEN 3 ELSE 4 END AS band,
                    CASE WHEN source = 'IMPORT' OR local_ms % 86400000 = 0 THEN 24
                        ELSE CAST(strftime('%H', local_ms / 1000.0, 'unixepoch') AS INTEGER) END AS hour,
                    (CAST(strftime('%w', local_ms / 1000.0, 'unixepoch') AS INTEGER) + 6) % 7 AS weekday,
                    amount_minor
                FROM local_spending
            ),
            groups AS (
                SELECT band AS groupId, amount_minor FROM dimensions
                UNION ALL SELECT 10 + hour, amount_minor FROM dimensions
                UNION ALL SELECT 40 + weekday, amount_minor FROM dimensions
            )
            SELECT groupId, COUNT(*) AS entries, SUM(amount_minor / 4294967296) AS totalHigh,
                SUM(amount_minor % 4294967296) AS totalLow
            FROM groups GROUP BY groupId ORDER BY groupId
            """.trimIndent()
        ) { statement ->
            segments.forEachIndexed { index, (s, e, offset) ->
                statement.bindLong(index * 3 + 1, s)
                statement.bindLong(index * 3 + 2, e)
                statement.bindLong(index * 3 + 3, offset)
            }
        }
        return db.invalidationTracker.createFlow("transactions", "refund_links", "claims", "claim_prefs").map {
            db.withTransaction {
                val startMs = start.toEpochMilli()
                val endMs = end.toEpochMilli()
                val net = RefundSql(refunds.read().overrides(startMs, endMs))
                val groups = db.transactionDao().readHabitGroups(clockQuery(net))
                val prefix = if (net.cte.isEmpty()) "" else "WITH ${net.cte.removeSuffix(",")}"
                val largest = RoomRawQuery("""
                    $prefix SELECT transactions.* FROM transactions ${net.join}
                    WHERE is_deleted = 0 AND include_in_totals = 1 AND type = 'EXPENSE' ${net.filter}
                      AND occurred_at_epoch_ms >= ? AND occurred_at_epoch_ms < ?
                    ORDER BY ${net.amount} DESC, occurred_at_epoch_ms DESC, id DESC LIMIT 5
                """.trimIndent()) { statement ->
                    statement.bindLong(1, startMs)
                    statement.bindLong(2, endMs)
                }
                SpendingHabits(groups.filter { it.groupId < 10 }, groups.filter { it.groupId in 10..34 },
                    groups.filter { it.groupId in 40..46 },
                    db.transactionDao().readRows(largest))
            }
        }.distinctUntilChanged()
    }

    private fun epoch(date: LocalDate, zone: ZoneId) = date.atStartOfDay(zone).toInstant().toEpochMilli()

    private fun List<StatsBucketTotal>.totals() = ReportTotals(
        sumMinorOf { if (it.type == TransactionType.EXPENSE) it.totalMinor else 0L },
        sumMinorOf { if (it.type == TransactionType.INCOME) it.totalMinor else 0L }
    )

    private fun List<StatsBucketTotal>.sampleCounts() = groupBy { it.type to it.primaryCategoryId }
        .mapValues { (_, rows) -> rows.sumOf { it.sampleCount } }

    private fun List<StatsBucketTotal>.categoryTotals() = groupBy { it.type to it.primaryCategoryId }
        .mapValues { (_, rows) -> rows.sumMinorOf { it.totalMinor } }
}
