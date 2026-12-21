package com.foldledger.app.uilab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.data.StatisticsAggregator
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.*
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.statistics.CategoryRanking
import com.foldledger.app.ui.statistics.ReportTrend
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

@Composable
internal fun LabComposition(
    spec: AdaptiveLayoutSpec, foldStart: Dp?, foldEnd: Dp?, store: LabDecisions, evidence: String
) {
    var candidate by rememberSaveable(spec.widthTier) { mutableIntStateOf(if (spec.windowWidthDp >= 600 || spec.isDualPane) 2 else 1) }
    var fixture by rememberSaveable { mutableStateOf(CompositionFixture.LONG_TAIL) }
    var year by rememberSaveable { mutableStateOf(false) }
    var type by rememberSaveable { mutableStateOf(TransactionType.EXPENSE) }
    var shift by rememberSaveable { mutableIntStateOf(0) }
    var menu by rememberSaveable { mutableStateOf(false) }
    var filters by rememberSaveable { mutableStateOf(false) }
    var current by rememberSaveable { mutableStateOf<Long?>(null) }
    var child by rememberSaveable { mutableStateOf<Long?>(null) }
    var childActive by rememberSaveable { mutableStateOf(false) }
    var tail by rememberSaveable { mutableStateOf(false) }
    var saved by rememberSaveable { mutableStateOf(false) }
    var trendPoint by rememberSaveable { mutableStateOf<Int?>(null) }
    var detail by remember { mutableStateOf<StatsDetailScope?>(null) }
    val range = remember(year, shift) {
        if (year) ReportRange.year(SampleMonth.year + shift) else ReportRange.month(SampleMonth.plusMonths(shift.toLong()))
    }
    val report = remember(fixture, range) { fixtureReport(range, billsFor(fixture)) }
    val rankings = report.rankings[type].orEmpty()
    val total = report.totals.amount(type)
    val selected = rankings.firstOrNull { it.primaryCategoryId == current }
    val childRow = if (childActive) selected?.subItems?.firstOrNull { it.subCategoryId == child } else null
    val title = if (type == TransactionType.EXPENSE) "支出合计" else "收入合计"
    val choose: (Long?) -> Unit = { id ->
        childActive = false
        if (id == null) {
            tail = !tail
            current = null
        } else current = if (current == id) null else id
    }
    fun clear() {
        current = null
        childActive = false
        tail = false
        detail = null
        trendPoint = null
    }
    BackHandler(enabled = current != null || tail || detail != null) {
        when {
            detail != null -> detail = null
            childActive -> childActive = false
            else -> clear()
        }
    }
    val layout = if (candidate == 2) CompositionLayout.Complementary else CompositionLayout.InSequence
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FoldLedgerCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldLedgerHeading(if (type == TransactionType.EXPENSE) "消费构成" else "收入构成", Modifier.weight(1f))
                FoldLedgerTextAction(if (filters) "收起筛选" else "筛选", { filters = !filters })
            }
            if (filters) {
                AnchoredChoice(fixture.label, menu, { menu = it }, CompositionFixture.entries.map { it.label }) { label ->
                    fixture = CompositionFixture.entries.first { it.label == label }
                    clear()
                    saved = false
                }
                FlowActions(buildList {
                    add((if (year) "年度" else "月度") to { year = !year; shift = 0; clear() })
                    add((if (type == TransactionType.EXPENSE) "支出" else "收入") to {
                        type = if (type == TransactionType.EXPENSE) TransactionType.INCOME else TransactionType.EXPENSE
                        clear()
                    })
                    add("上期" to { shift--; clear() })
                    if (shift != 0) add("当前期" to { shift = 0; clear() })
                })
            }
            FoldLedgerSegmentedPill(listOf("M5.1", "A 同区", "B 分析"), candidate, { candidate = it; saved = false })
        }
        val canSplit = spec.isDualPane || spec.windowWidthDp >= 600
        val split = canSplit && layout == CompositionLayout.Complementary
        val overview: @Composable () -> Unit = {
            FoldLedgerCard {
                FoldLedgerBody(if (year) "${range.start.year} 年" else "${range.start.year} 年 ${range.start.monthValue} 月", secondary = true)
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    FoldLedgerCompositionRing(total, rankings, current, tail, choose, totalLabel = title,
                        maxRingSize = if (spec.isShortHeight && !spec.isDualPane) 180.dp else 226.dp)
                }
            }
        }
        val analysis: @Composable () -> Unit = {
            FoldLedgerCard {
                FoldLedgerHeading(if (selected == null) "分类明细" else selected.name)
                if (selected == null) {
                    FoldLedgerCompositionLegend(total, rankings, current, tail, choose)
                } else {
                    FoldLedgerAmount(selected.amountMinor, display = true)
                    FoldLedgerBody("占本期 ${displayedShare(selected.amountMinor, total)}", secondary = true)
                    FoldLedgerTextAction("返回全部分类", { current = null; childActive = false })
                    selected.subItems.forEach { row ->
                        FoldLedgerCompositionRow(row.name, row.iconKey, row.amountMinor, selected.amountMinor,
                            childActive && child == row.subCategoryId) {
                            childActive = !childActive || child != row.subCategoryId
                            child = row.subCategoryId
                        }
                    }
                    FoldLedgerPrimaryButton(if (childRow == null) "查看分类账单" else "查看「${childRow.name}」账单", {
                        detail = StatsDetailScope(childRow?.name ?: selected.name, range.start, range.end,
                            type, selected.primaryCategoryId, childRow?.subCategoryId,
                            directOnly = childRow != null && childRow.subCategoryId == null)
                    }, modifier = Modifier.fillMaxWidth(), height = 48.dp)
                }
            }
        }
        val save: @Composable () -> Unit = {
            FoldLedgerTextAction(if (saved) "候选已保存" else "保存当前布局", {
                store.save("COMPOSITION:$candidate", decisionRecord(if (candidate == 1) "A" else "B",
                    "统计环图", JSONObject().put("layout", layout.name).put("topCategories", 5)
                        .put("detailPageSize", 40), evidence, fixture.label))
                saved = true
            })
        }
        val trend: @Composable () -> Unit = {
            ReportTrend(report, type, trendPoint, { trendPoint = it }, { detail = it }, {
                year = it.mode == ReportPeriod.YEAR
                shift = if (year) it.start.year - SampleMonth.year else
                    ChronoUnit.MONTHS.between(SampleMonth, YearMonth.from(it.start)).toInt()
                clear()
            })
        }
        if (candidate == 0) {
            LabScrollColumn {
                FoldLedgerCard { FoldLedgerBody(title); FoldLedgerAmount(total, display = true) }
                CategoryRanking(report, rankings, selected, type, { current = it }, { detail = it })
                trend()
            }
        } else {
            FoldLedgerWorkArea(split, Modifier.weight(1f).fillMaxWidth(), split = .46f,
                foldStart = foldStart, foldEnd = foldEnd,
                leading = { LabScrollColumn { overview(); save(); trend() } },
                trailing = { LabScrollColumn {
                    if (!split) overview()
                    analysis()
                    if (!split) { save(); trend() }
                } })
        }
    }
    detail?.let { scope ->
        LabDetail(scope, billsFor(fixture), { detail = null })
    }
}

private fun fixtureReport(range: ReportRange, bills: List<TransactionEntity>): StatisticsReport {
    val current = bills.filter { it.includeInTotals && billDate(it) in range.start..<range.end }
    val previousRange = range.shift(-1)
    val previous = bills.filter { it.includeInTotals && billDate(it) in previousRange.start..<previousRange.end }
    fun totals(rows: List<TransactionEntity>) = ReportTotals(
        rows.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amountMinor },
        rows.filter { it.type == TransactionType.INCOME }.sumOf { it.amountMinor }
    )
    fun categoryTotals(rows: List<TransactionEntity>) = rows.groupBy { it.type to it.primaryCategoryId }
        .mapValues { (_, items) -> items.sumOf { it.amountMinor } }
    val points = range.bins().map { (start, end) ->
        val rows = current.filter { billDate(it) in start..<end }
        val amounts = totals(rows)
        val expenses = rows.count { it.type == TransactionType.EXPENSE }
        ReportPoint(start, end, amounts.expense, amounts.income, expenses, rows.size - expenses)
    }
    return StatisticsReport(range, totals(current), 0,
        TransactionType.entries.associateWith { StatisticsAggregator.buildCategoryRankings(current, it, SampleCategories) },
        points, ReportComparison(range, previousRange, totals(current), totals(previous),
            categoryTotals(current), categoryTotals(previous)))
}

internal fun billDate(bill: TransactionEntity): LocalDate =
    Instant.ofEpochMilli(bill.occurredAtEpochMs).atZone(SampleZone).toLocalDate()

@Composable
private fun LabDetail(scope: StatsDetailScope, bills: List<TransactionEntity>, dismiss: () -> Unit) {
    var pageCount by rememberSaveable(scope.title, scope.primaryId ?: -1L, scope.subId ?: -1L) {
        mutableIntStateOf(1)
    }
    val matching = remember(bills, scope) {
        bills.filter {
            it.includeInTotals && !it.isDeleted && billDate(it) in scope.startDate..<scope.endDateExclusive &&
                (scope.type == null || it.type == scope.type) &&
                (scope.primaryId == null || it.primaryCategoryId == scope.primaryId) &&
                (scope.subId == null || it.subCategoryId == scope.subId) &&
                (!scope.directOnly || it.subCategoryId == null)
        }.sortedWith(compareByDescending<TransactionEntity> { it.occurredAtEpochMs }.thenByDescending { it.id })
    }
    val displayed = remember(matching, pageCount) {
        buildList {
            var cursor: StatsDetailCursor? = null
            repeat(pageCount) {
                val after = cursor
                val page = matching.asSequence().filter { row ->
                    after == null || row.occurredAtEpochMs < after.occurredAtEpochMs ||
                        row.occurredAtEpochMs == after.occurredAtEpochMs && row.id < after.id
                }.take(40).toList()
                addAll(page)
                cursor = page.lastOrNull()?.let { StatsDetailCursor(it.occurredAtEpochMs, it.id) } ?: cursor
            }
        }
    }
    FoldLedgerModalContainer(dismiss, size = OverlaySize.WORKSPACE) {
        FoldLedgerHeading(scope.title)
        FoldLedgerBody("已展示 ${displayed.size} / ${matching.size} 笔 · 合成账单", secondary = true)
        if (displayed.isEmpty()) FoldLedgerStatus("该范围暂无账单") else {
            EdgeAwareLazyListCard(rememberLazyListState(), Modifier.heightIn(max = 238.dp), bottomOuterMargin = 0.dp) {
                items(displayed, key = { it.id }) { bill ->
                    val category = SampleCategories.getValue(bill.subCategoryId ?: bill.primaryCategoryId)
                    LabBillRow("${bill.note} · ${category.name}", category.iconKey, bill.amountMinor)
                }
            }
        }
        FlowActions(buildList {
            if (matching.size > displayed.size) add("再加载 40 笔" to { pageCount++ })
            add("关闭" to dismiss)
        })
    }
}
