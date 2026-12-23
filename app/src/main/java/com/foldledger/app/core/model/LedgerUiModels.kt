package com.foldledger.app.core.model

import androidx.compose.ui.graphics.Color
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.data.assets.AssetPortfolioSnapshot
import com.foldledger.app.core.data.ledgerbook.LedgerBookOverview
import com.foldledger.app.core.data.sumMinorOf
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.ui.components.VisibleCategories
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewDayGroup
import com.foldledger.app.ui.designpreview.PreviewEntryDraft
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.PreviewSampleData
import com.foldledger.app.ui.designpreview.PreviewTransaction
import com.foldledger.app.ui.designpreview.redesign.RedesignCategoryBreakdown
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class YearMonthKey(
    val year: Int,
    val month: Int
) {
    fun toJavaYearMonth(): YearMonth = YearMonth.of(year, month)

    fun shift(deltaMonths: Long): YearMonthKey {
        val next = toJavaYearMonth().plusMonths(deltaMonths)
        return YearMonthKey(next.year, next.monthValue)
    }

    val yearText: String get() = year.toString()
    val monthText: String get() = "${month}月"
    val displayCn: String get() = "${year}年${month}月"

    companion object {
        fun from(yearMonth: YearMonth): YearMonthKey = YearMonthKey(yearMonth.year, yearMonth.monthValue)
    }
}

data class DeletedTransactionUndo(
    val transactionIds: List<Long>,
    val summaryLabel: String,
    val operation: Long = 0
) {
    constructor(transactionId: Long, summaryLabel: String) : this(listOf(transactionId), summaryLabel)
    val transactionId: Long get() = transactionIds.firstOrNull() ?: -1L
}

data class LedgerUiState(
    val isSeeded: Boolean = false,
    val selectedMonth: YearMonthKey = YearMonthKey.from(YearMonth.now()),
    val selectedTabIndex: Int = 0,
    val isEntryActive: Boolean = false,
    val isImeNoteOpen: Boolean = false,
    val isSearchOpen: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<PreviewDayGroup> = emptyList(),
    val dayGroups: List<PreviewDayGroup> = emptyList(),
    val monthlyExpenseMinor: Long = 0L,
    val monthlyIncomeMinor: Long = 0L,
    val monthlyRefundMinor: Long = 0L,
    val monthlyNetExpense: Long? = null,
    val breakdownEntries: List<RedesignCategoryBreakdown> = emptyList(),
    val expenseCategories: List<PreviewCategory> = emptyList(),
    val incomeCategories: List<PreviewCategory> = emptyList(),
    val allActiveCategories: List<CategoryEntity> = emptyList(),
    val allCategories: List<CategoryEntity> = emptyList(),
    val archivedCategoryCount: Int = 0,
    val draft: PreviewEntryDraft = LedgerDataMapper.createEmptyDraft(nowEpochMs = System.currentTimeMillis()),
    val noteSuggestions: List<String> = emptyList(),
    val navRailSide: NavRailSide = NavRailSide.RIGHT,
    val undoBanner: DeletedTransactionUndo? = null,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val stats: StatsUiState = StatsUiState(),
    val isCalendarOpen: Boolean = false,
    val calendarSnapshot: MonthCalendarSnapshot? = null,
    val historyFilter: TransactionFilter = TransactionFilter(),
    val isBatchSelectionMode: Boolean = false,
    val selectedBatchTxIds: Set<Long> = emptySet(),
    val activeLedgerId: Long = 0L,
    val books: List<LedgerBookOverview> = emptyList(),
    val assetPortfolio: AssetPortfolioSnapshot = AssetPortfolioSnapshot(emptyList(), 0L, 0L, 0L, emptyList())
)

object LedgerDataMapper {

    private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
    private val shortDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MM/dd", Locale.CHINA)

    fun createEmptyDraft(
        type: TransactionType = TransactionType.EXPENSE,
        primaryCategoryId: Long = 1L,
        nowEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): PreviewEntryDraft = PreviewEntryDraft(
        type = type,
        amountDisplay = "0",
        expressionHint = null,
        dateLabel = formatEntryDateLabel(nowEpochMs, nowEpochMs, zoneId),
        selectedPrimaryId = primaryCategoryId,
        selectedSubCategory = null,
        noteText = "",
        selectedSubCategoryId = null,
        occurredAtEpochMs = nowEpochMs,
        editingTransactionId = null
    )

    fun buildCategoryTrees(
        categories: List<CategoryEntity>,
        type: TransactionType
    ): List<PreviewCategory> {
        val active = categories.filter { it.type == type && !it.isArchived }
        val primaries = active.filter { it.parentId == null }.sortedWith(
            compareBy<CategoryEntity> { it.sortOrder }.thenBy { it.id }
        )
        val subsByParent = active.filter { it.parentId != null }
            .sortedWith(compareBy<CategoryEntity> { it.sortOrder }.thenBy { it.id })
            .groupBy { it.parentId!! }
        val sampleNotesByName = (PreviewSampleData.expenseCategories + PreviewSampleData.incomeCategories)
            .associate { it.name to it.frequentNotes }

        return primaries.map { primary ->
            val subs = subsByParent[primary.id].orEmpty()
            PreviewCategory(
                id = primary.id,
                name = primary.name,
                icon = mapIconKeyToPreviewIcon(primary.iconKey),
                subCategories = subs.map { it.name },
                frequentNotes = sampleNotesByName[primary.name].orEmpty(),
                iconKeyOverride = primary.iconKey,
                subCategoryIds = subs.associate { it.name to it.id },
                subCategoryIconKeys = subs.associate { it.name to it.iconKey }
            )
        }
    }

    fun mapTransactionsToDayGroups(
        transactions: List<TransactionEntity>,
        categoryById: Map<Long, CategoryEntity>,
        zoneId: ZoneId = ZoneId.systemDefault(),
        refundIds: Set<Long> = emptySet(),
        netByBill: Map<Long, Long> = emptyMap(),
        ledgerByTx: Map<Long, Pair<Long, String>> = emptyMap(),
        assetByTx: Map<Long, Pair<Long, String>> = emptyMap(),
        linkedRefundIds: Set<Long> = emptySet(),
        personalByBill: Map<Long, Long> = emptyMap()
    ): List<PreviewDayGroup> {
        if (transactions.isEmpty()) return emptyList()

        val grouped = transactions
            .sortedWith(
                compareByDescending<TransactionEntity> { it.occurredAtEpochMs }
                    .thenByDescending { it.id }
            )
            .groupBy { tx ->
                Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zoneId).toLocalDate()
            }

        val hasMultipleYears = grouped.keys.map { it.year }.distinct().size > 1

        return grouped.entries
            .sortedByDescending { it.key }
            .mapNotNull { (date, items) ->
                // 已并入某笔原账单的退款到账记录不再单独成行，改为直接并入原账单同时展示支出与收入两笔数字
                val visibleItems = if (linkedRefundIds.isEmpty()) items else items.filterNot { it.id in linkedRefundIds }
                if (visibleItems.isEmpty()) return@mapNotNull null
                val mappedItems = visibleItems.map { tx ->
                    val primary = categoryById[tx.primaryCategoryId]
                    val sub = tx.subCategoryId?.let { categoryById[it] }
                    val timeText = Instant.ofEpochMilli(tx.occurredAtEpochMs)
                        .atZone(zoneId)
                        .toLocalTime()
                        .format(timeFormatter)
                    PreviewTransaction(
                        id = tx.id,
                        type = tx.type,
                        primaryCategory = if (tx.id in refundIds) "退款到账" else primary?.name ?: "未分类",
                        subCategory = sub?.name?.takeUnless { tx.id in refundIds },
                        icon = mapIconKeyToPreviewIcon(primary?.iconKey),
                        note = tx.note,
                        merchant = tx.merchant,
                        displayIcon = com.foldledger.app.core.data.DisplayIcon.from(tx.customIconType, tx.customIconValue),
                        iconLocked = tx.iconLocked,
                        timeText = timeText,
                        amountMinor = tx.amountMinor,
                        iconKeyOverride = primary?.iconKey,
                        primaryCategoryId = tx.primaryCategoryId,
                        subCategoryId = tx.subCategoryId,
                        occurredAtEpochMs = tx.occurredAtEpochMs,
                        subCategoryIconKey = sub?.iconKey,
                        isRefundCredit = tx.id in refundIds,
                        includeInTotals = tx.includeInTotals,
                        ledgerId = ledgerByTx[tx.id]?.first,
                        ledgerName = ledgerByTx[tx.id]?.second,
                        assetId = assetByTx[tx.id]?.first,
                        assetName = assetByTx[tx.id]?.second,
                        netMinor = netByBill[tx.id]
                    )
                }
                val dateLabel = if (hasMultipleYears) {
                    "${date.year}年${date.monthValue}月${date.dayOfMonth}日"
                } else {
                    "${date.monthValue}月${date.dayOfMonth}日"
                }
                PreviewDayGroup(
                    dateLabel = dateLabel,
                    weekdayLabel = formatWeekdayCn(date.dayOfWeek),
                    dayExpenseMinor = items.sumMinorOf { if (it.type == TransactionType.EXPENSE && it.includeInTotals) personalByBill[it.id] ?: it.amountMinor else 0L },
                    dayIncomeMinor = items.sumMinorOf { if (it.type == TransactionType.INCOME && it.includeInTotals && it.id !in refundIds) it.amountMinor else 0L },
                    dayRefundMinor = items.sumMinorOf { if (it.id in refundIds && it.includeInTotals) it.amountMinor else 0L },
                    dayNetExpense = items.takeIf { rows -> rows.any { it.id in netByBill } }?.sumMinorOf {
                        if (it.type == TransactionType.EXPENSE && it.includeInTotals) netByBill[it.id] ?: it.amountMinor else 0L
                    },
                    items = mappedItems,
                    dateKey = date.toString()
                )
            }
    }

    fun buildExpenseBreakdown(
        transactions: List<TransactionEntity>,
        categoryById: Map<Long, CategoryEntity>
    ): List<RedesignCategoryBreakdown> {
        val expenses = transactions.filter { it.type == TransactionType.EXPENSE && !it.isDeleted && it.includeInTotals }
        if (expenses.isEmpty()) return emptyList()
        val totalMinor = expenses.sumOf { it.amountMinor }
        if (totalMinor <= 0L) return emptyList()

        val sorted = expenses.groupBy { it.primaryCategoryId }
            .map { (primaryId, items) ->
                val primary = categoryById[primaryId]
                Triple(
                    primary?.name ?: "其他",
                    primary?.iconKey ?: "other",
                    items.sumOf { it.amountMinor }
                )
            }
            .sortedByDescending { it.third }

        val palette = RedesignTokens.BreakdownColors
        // Match the report's five visible categories and its combined tail before rounding shares.
        val topSlices = if (sorted.size <= VisibleCategories) {
            sorted
        } else {
            val head = sorted.take(VisibleCategories)
            val tail = sorted.drop(VisibleCategories)
            head + Triple("其余 ${tail.size} 类", "other", tail.sumOf { it.third })
        }

        return topSlices.mapIndexed { index, (name, iconKey, amount) ->
            RedesignCategoryBreakdown(
                name = name,
                iconKey = iconKey,
                amountMinor = amount,
                ratio = (amount.toDouble() / totalMinor.toDouble()).toFloat(),
                barColor = if (index == VisibleCategories) RedesignTokens.ChartTailMuted else palette[index % palette.size]
            )
        }
    }

    fun formatEntryDateLabel(
        epochMs: Long,
        nowEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val targetDate = Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalDate()
        val today = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()
        val md = targetDate.format(shortDateFormatter)
        return when (targetDate) {
            today -> "今天 $md"
            today.minusDays(1) -> "昨天 $md"
            today.minusDays(2) -> "前天 $md"
            else -> "${targetDate.year % 100}/$md"
        }
    }

    fun formatWeekdayCn(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.MONDAY -> "周一"
        DayOfWeek.TUESDAY -> "周二"
        DayOfWeek.WEDNESDAY -> "周三"
        DayOfWeek.THURSDAY -> "周四"
        DayOfWeek.FRIDAY -> "周五"
        DayOfWeek.SATURDAY -> "周六"
        DayOfWeek.SUNDAY -> "周日"
    }

    fun mapIconKeyToPreviewIcon(iconKey: String?): PreviewIconKey = when (iconKey?.lowercase(Locale.ROOT)) {
        "dining", "takeout", "meal", "snack", "grocery" -> PreviewIconKey.DINING
        "coffee", "latte", "pour_over", "tea", "sparkling", "drink" -> PreviewIconKey.COFFEE
        "transport", "subway", "taxi", "parking", "fuel", "train" -> PreviewIconKey.TRANSPORT
        "shopping", "apparel", "digital", "furniture", "beauty" -> PreviewIconKey.SHOPPING
        "daily", "supermarket", "toiletries", "cleaning", "parcel" -> PreviewIconKey.DAILY
        "entertainment", "movie", "concert", "membership", "game" -> PreviewIconKey.ENTERTAINMENT
        "home", "rent", "utilities", "property", "broadband" -> PreviewIconKey.HOME
        "medical", "pharmacy", "clinic", "checkup" -> PreviewIconKey.MEDICAL
        "study", "book", "course", "software" -> PreviewIconKey.STUDY
        "salary", "monthly_salary", "bonus", "allowance" -> PreviewIconKey.SALARY
        "finance", "fund", "interest", "dividend" -> PreviewIconKey.FINANCE
        else -> PreviewIconKey.OTHER
    }
}
