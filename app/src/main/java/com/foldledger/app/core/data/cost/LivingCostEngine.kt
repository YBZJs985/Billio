package com.foldledger.app.core.data.cost

import com.foldledger.app.core.data.subscriptions.SubscriptionCycle
import com.foldledger.app.core.data.subscriptions.cycleType
import com.foldledger.app.core.data.subscriptions.statusType
import com.foldledger.app.core.database.entity.CategoryCostProfileEntity
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.CostNecessity
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.TransactionCostTagEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionType
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

/**
 * M6.1 生活成本透视确定性整数分计算引擎（全 Long 分 + BigDecimal 四舍五入，纯本地离线）。
 */
object LivingCostEngine {

    private const val TREND_BUCKET_COUNT = 6

    internal fun divRoundHalfUp(num: Long, den: Long): Long = scaleAmount(num, 1L, den)

    private fun scaleAmount(num: Long, multiplier: Long, den: Long): Long =
        divideAmount(num.exact() * multiplier.exact(), den)

    private fun divideAmount(num: BigInteger, den: Long): Long {
        if (den <= 0L) return 0L
        val result = num.toBigDecimal().divide(BigDecimal.valueOf(den), 0, RoundingMode.HALF_UP).toBigIntegerExact()
        return result.max(Long.MIN_VALUE.exact()).asMinor()
    }

    private fun Long.plusCost(amount: Long): Long =
        if (this < 0L || amount < 0L) (exact() + amount.exact()).max(Long.MIN_VALUE.exact()).asMinor()
        else if (Long.MAX_VALUE - this < amount) Long.MAX_VALUE else this + amount

    internal fun percentTenths(part: Long, total: Long): Int {
        if (total <= 0L || part <= 0L) return 0
        return BigDecimal.valueOf(part)
            .multiply(BigDecimal.valueOf(1000L))
            .divide(BigDecimal.valueOf(total), 0, RoundingMode.HALF_UP)
            .toInt()
    }

    internal fun daysBetweenInclusive(start: LocalDate, end: LocalDate): Int {
        val diff = ChronoUnit.DAYS.between(start, end) + 1L
        return diff.coerceAtLeast(1L).toInt()
    }

    internal fun medianInteger(values: List<Long>): Long {
        if (values.isEmpty()) return 0L
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            ((sorted[mid - 1].exact() + sorted[mid].exact() + 1L.exact()) / 2L.exact()).asMinor()
        }
    }

    internal fun splitYuan(minor: Long): SplitAmountParts {
        val formatted = MoneyFormatter.formatDisplay(minor, includeSymbol = false)
        val sign = if (minor < 0L) "-" else ""
        val unsigned = formatted.removePrefix("-")
        val dot = unsigned.indexOf('.')
        val intPart = if (dot >= 0) unsigned.substring(0, dot) else unsigned
        val decPart = if (dot >= 0) unsigned.substring(dot) else ".00"
        return SplitAmountParts(sign = sign, symbol = "¥", intPart = intPart, decPart = decPart)
    }

    internal fun resolveRange(
        period: LivingCostPeriod,
        customStart: LocalDate?,
        customEnd: LocalDate?,
        anchorToday: LocalDate
    ): Pair<LocalDate, LocalDate> {
        if (period == LivingCostPeriod.CUSTOM && customStart != null && customEnd != null && !customStart.isAfter(customEnd)) {
            return customStart to customEnd
        }
        val days = when (period) {
            LivingCostPeriod.LAST_30_DAYS -> 30L
            LivingCostPeriod.LAST_180_DAYS -> 180L
            else -> 90L
        }
        return anchorToday.minusDays(days - 1L) to anchorToday
    }

    internal fun subDailyMinor(sub: SubscriptionEntity, anchorToday: LocalDate): Long {
        if (!sub.statusType.scheduled || sub.startDay > anchorToday.toEpochDay()) return 0L
        val m = sub.expectedMinor
        return when (sub.cycleType) {
            SubscriptionCycle.WEEK -> divRoundHalfUp(m, 7L)
            SubscriptionCycle.MONTH -> scaleAmount(m, 12L, 365L)
            SubscriptionCycle.QUARTER -> scaleAmount(m, 4L, 365L)
            SubscriptionCycle.HALF_YEAR -> scaleAmount(m, 2L, 365L)
            SubscriptionCycle.YEAR -> divRoundHalfUp(m, 365L)
            SubscriptionCycle.CUSTOM -> divRoundHalfUp(m, (sub.customDays ?: 30).coerceAtLeast(1).toLong())
        }
    }

    private fun subWindowPeriodMinor(
        sub: SubscriptionEntity,
        windowStart: LocalDate,
        windowEnd: LocalDate,
        yearlyMinor: Long
    ): Long {
        val winStartDay = windowStart.toEpochDay()
        val winEndDay = windowEnd.toEpochDay()
        if (!sub.statusType.scheduled || sub.startDay > winEndDay) return 0L
        val activeStart = maxOf(winStartDay, sub.startDay)
        val activeDays = (winEndDay - activeStart + 1L).coerceAtLeast(0L)
        if (activeDays <= 0L) return 0L
        return scaleAmount(yearlyMinor, activeDays, 365L)
    }

    internal fun subMonthlyMinor(sub: SubscriptionEntity, anchorToday: LocalDate): Long {
        if (!sub.statusType.scheduled || sub.startDay > anchorToday.toEpochDay()) return 0L
        val m = sub.expectedMinor
        return when (sub.cycleType) {
            SubscriptionCycle.WEEK -> scaleAmount(m, 365L, 84L)
            SubscriptionCycle.MONTH -> m
            SubscriptionCycle.QUARTER -> divRoundHalfUp(m, 3L)
            SubscriptionCycle.HALF_YEAR -> divRoundHalfUp(m, 6L)
            SubscriptionCycle.YEAR -> divRoundHalfUp(m, 12L)
            SubscriptionCycle.CUSTOM -> scaleAmount(m, 30L, (sub.customDays ?: 30).coerceAtLeast(1).toLong())
        }
    }

    internal fun subYearlyMinor(sub: SubscriptionEntity, anchorToday: LocalDate): Long {
        if (!sub.statusType.scheduled || sub.startDay > anchorToday.toEpochDay()) return 0L
        val m = sub.expectedMinor
        return when (sub.cycleType) {
            SubscriptionCycle.WEEK -> scaleAmount(m, 365L, 7L)
            SubscriptionCycle.MONTH -> scaleAmount(m, 12L, 1L)
            SubscriptionCycle.QUARTER -> scaleAmount(m, 4L, 1L)
            SubscriptionCycle.HALF_YEAR -> scaleAmount(m, 2L, 1L)
            SubscriptionCycle.YEAR -> m
            SubscriptionCycle.CUSTOM -> scaleAmount(m, 365L, (sub.customDays ?: 30).coerceAtLeast(1).toLong())
        }
    }

    private data class WindowResult(
        val startDate: LocalDate,
        val endDate: LocalDate,
        val periodDays: Int,
        val spanDays: Int,
        val txCount: Int,
        val reliability: CostReliability,
        val actualTotalMinor: Long,
        val actualDailyMinor: Long,
        val totalDailyMinor: Long,
        val totalMonthlyMinor: Long,
        val fixedDailyMinor: Long,
        val fixedMonthlyMinor: Long,
        val fixedYearlyMinor: Long,
        val subDailyTotal: Long,
        val subMonthlyTotal: Long,
        val subYearlyTotal: Long,
        val recurringTxDailyMinor: Long,
        val variableDailyMinor: Long,
        val essentialVarDaily: Long,
        val discretionaryVarDaily: Long,
        val unclassifiedVarDaily: Long,
        val deduplicatedSubCount: Int,
        val deduplicatedSubMinor: Long,
        val oneOffThresholdMinor: Long,
        val oneOffItems: List<LivingCostOneOffItem>,
        val isolatedOneOffSumMinor: Long,
        val includedOneOffSumMinor: Long,
        val includedOneOffDailyMinor: Long,
        val categories: List<LivingCostCategorySummary>,
        val subRows: List<LivingCostSubscriptionRow>,
        val recurringTransactions: List<Pair<String, LivingCostTxItem>>
    )

    private class MutableCategoryAcc(
        val categoryId: Long,
        val name: String,
        val iconKey: String,
        val necessity: CostNecessity,
        val isDefaultRecurring: Boolean
    ) {
        var periodTotalMinor: Long = 0L
        var essentialMinor: Long = 0L
        var discretionaryMinor: Long = 0L
        var unclassifiedMinor: Long = 0L
        var varEssentialMinor: Long = 0L
        var varDiscretionaryMinor: Long = 0L
        var varUnclassifiedMinor: Long = 0L
        val transactions = mutableListOf<LivingCostTxItem>()
        val subscriptions = mutableListOf<LivingCostSubscriptionRow>()
    }

    private fun computeWindow(
        input: LivingCostInput,
        startDate: LocalDate,
        endDate: LocalDate,
        datedExpenses: List<Pair<TransactionEntity, LocalDate>>,
        fixedOneOffThresholdMinor: Long? = null
    ): WindowResult {
        val catMap = input.categories.associateBy { it.id }
        val periodDays = daysBetweenInclusive(startDate, endDate)

        val classification = CostClassification(input.categoryProfiles, input.txTags)

        val validExpenses = datedExpenses.filter { (tx, d) ->
            tx.type == TransactionType.EXPENSE &&
                !tx.isDeleted &&
                tx.includeInTotals &&
                tx.currencyCode == "CNY" &&
                !d.isBefore(startDate) &&
                !d.isAfter(endDate)
        }

        var actualTotal = BigInteger.ZERO
        var deduplicatedSubMinor = 0L
        var deduplicatedSubCount = 0
        val variablePool = mutableListOf<Pair<TransactionEntity, LocalDate>>()
        val recurringPool = mutableListOf<Pair<TransactionEntity, LocalDate>>()

        for (pair in validExpenses) {
            val (tx, _) = pair
            actualTotal += tx.amountMinor.exact()
            if (tx.id in input.linkedSubscriptionTxIds) {
                deduplicatedSubCount++
                deduplicatedSubMinor = deduplicatedSubMinor.plusCost(tx.amountMinor)
                continue
            }
            if (classification.recurring(tx)) {
                recurringPool.add(pair)
            } else {
                variablePool.add(pair)
            }
        }

        val oneOffThresholdMinor = fixedOneOffThresholdMinor
            ?: classification.oneOffThreshold(variablePool.map { it.first.amountMinor })

        val oneOffItems = mutableListOf<LivingCostOneOffItem>()
        val regularPool = mutableListOf<Pair<TransactionEntity, LocalDate>>()
        for (pair in variablePool) {
            val (tx, d) = pair
            val tag = input.txTags[tx.id]
            val isAutoOneOff = tx.amountMinor >= oneOffThresholdMinor
            if (classification.oneOff(tx, oneOffThresholdMinor)) {
                val included = tag?.includeInLivingCost ?: input.includeAllOneOff
                oneOffItems.add(
                    LivingCostOneOffItem(
                        transaction = tx,
                        localDate = d,
                        included = included,
                        isAutoOneOff = isAutoOneOff,
                        dailyImpactMinor = divRoundHalfUp(tx.amountMinor, periodDays.toLong())
                    )
                )
            } else {
                regularPool.add(pair)
            }
        }

        var subPeriodTotal = 0L
        var subMonthlyTotal = 0L
        var subYearlyTotal = 0L
        val windowStartDay = startDate.toEpochDay()
        val windowEndDay = endDate.toEpochDay()
        val subRows = input.subscriptions
            .filter { it.statusType.scheduled && it.startDay <= windowEndDay }
            .map { s ->
                val y = subYearlyMinor(s, endDate)
                val m = subMonthlyMinor(s, endDate)
                val currentDaily = subDailyMinor(s, endDate)
                val periodEq = subWindowPeriodMinor(s, startDate, endDate, y)
                val d = divRoundHalfUp(periodEq, periodDays.toLong())
                val activeStart = maxOf(windowStartDay, s.startDay)
                val activeDays = (windowEndDay - activeStart + 1L).coerceIn(0L, periodDays.toLong()).toInt()
                subPeriodTotal = subPeriodTotal.plusCost(periodEq)
                subMonthlyTotal = subMonthlyTotal.plusCost(m)
                subYearlyTotal = subYearlyTotal.plusCost(y)
                LivingCostSubscriptionRow(
                    subscription = s,
                    name = s.name,
                    cycleLabel = s.cycleType.label,
                    expectedMinor = s.expectedMinor,
                    dailyMinor = d,
                    monthlyMinor = m,
                    yearlyMinor = y,
                    activeDays = activeDays,
                    currentDailyMinor = currentDaily
                )
            }
        val subDailyTotal = divRoundHalfUp(subPeriodTotal, periodDays.toLong())

        val recurringTxTotalMinor = recurringPool.fold(0L) { total, entry -> total.plusCost(entry.first.amountMinor) }
        val recurringTxDailyMinor = divRoundHalfUp(recurringTxTotalMinor, periodDays.toLong())
        val fixedDailyMinor = subDailyTotal.plusCost(recurringTxDailyMinor)

        var essentialDailyPoolMinor = 0L
        var discretionaryDailyPoolMinor = 0L
        var unclassifiedDailyPoolMinor = 0L
        var regularSumMinor = 0L
        var includedOneOffSumMinor = 0L
        var isolatedOneOffSumMinor = 0L

        val breakdownMap = linkedMapOf<Long, MutableCategoryAcc>()
        fun addCategoryEntry(
            primaryCatId: Long,
            amountPeriodMinor: Long,
            bucket: TxCostBucket?,
            necessity: CostNecessity,
            txPair: Pair<TransactionEntity, LocalDate>? = null
        ): MutableCategoryAcc {
            val acc = breakdownMap.getOrPut(primaryCatId) {
                val meta = catMap[primaryCatId]
                val catNec = input.categoryProfiles[primaryCatId]?.necessity?.let(CostNecessity::fromWire)
                    ?: CostNecessity.UNCLASSIFIED
                val catRec = input.categoryProfiles[primaryCatId]?.defaultRecurring ?: false
                val displayName = if (primaryCatId < 0L) "未分类订阅" else (meta?.name ?: "其他")
                MutableCategoryAcc(
                    categoryId = primaryCatId,
                    name = displayName,
                    iconKey = meta?.iconKey ?: "other",
                    necessity = catNec,
                    isDefaultRecurring = catRec
                )
            }
            acc.periodTotalMinor = acc.periodTotalMinor.plusCost(amountPeriodMinor)
            when (necessity) {
                CostNecessity.ESSENTIAL -> acc.essentialMinor = acc.essentialMinor.plusCost(amountPeriodMinor)
                CostNecessity.DISCRETIONARY -> acc.discretionaryMinor = acc.discretionaryMinor.plusCost(amountPeriodMinor)
                CostNecessity.UNCLASSIFIED -> acc.unclassifiedMinor = acc.unclassifiedMinor.plusCost(amountPeriodMinor)
            }
            if (bucket == TxCostBucket.REGULAR || bucket == TxCostBucket.ONE_OFF_INCLUDED) {
                when (necessity) {
                    CostNecessity.ESSENTIAL -> acc.varEssentialMinor = acc.varEssentialMinor.plusCost(amountPeriodMinor)
                    CostNecessity.DISCRETIONARY -> acc.varDiscretionaryMinor = acc.varDiscretionaryMinor.plusCost(amountPeriodMinor)
                    CostNecessity.UNCLASSIFIED -> acc.varUnclassifiedMinor = acc.varUnclassifiedMinor.plusCost(amountPeriodMinor)
                }
            }
            if (txPair != null && bucket != null) {
                val subName = txPair.first.subCategoryId?.let { catMap[it]?.name }
                acc.transactions.add(
                    LivingCostTxItem(
                        transaction = txPair.first,
                        localDate = txPair.second,
                        subCategoryName = subName,
                        resolvedNecessity = necessity,
                        natureBucket = bucket
                    )
                )
            }
            return acc
        }

        for (pair in regularPool) {
            val (tx, _) = pair
            regularSumMinor = regularSumMinor.plusCost(tx.amountMinor)
            val nec = classification.necessity(tx)
            when (nec) {
                CostNecessity.ESSENTIAL -> essentialDailyPoolMinor = essentialDailyPoolMinor.plusCost(tx.amountMinor)
                CostNecessity.DISCRETIONARY -> discretionaryDailyPoolMinor = discretionaryDailyPoolMinor.plusCost(tx.amountMinor)
                CostNecessity.UNCLASSIFIED -> unclassifiedDailyPoolMinor = unclassifiedDailyPoolMinor.plusCost(tx.amountMinor)
            }
            addCategoryEntry(tx.primaryCategoryId, tx.amountMinor, TxCostBucket.REGULAR, nec, pair)
        }

        for (item in oneOffItems) {
            val tx = item.transaction
            if (item.included) {
                includedOneOffSumMinor = includedOneOffSumMinor.plusCost(tx.amountMinor)
                val nec = classification.necessity(tx)
                when (nec) {
                    CostNecessity.ESSENTIAL -> essentialDailyPoolMinor = essentialDailyPoolMinor.plusCost(tx.amountMinor)
                    CostNecessity.DISCRETIONARY -> discretionaryDailyPoolMinor = discretionaryDailyPoolMinor.plusCost(tx.amountMinor)
                    CostNecessity.UNCLASSIFIED -> unclassifiedDailyPoolMinor = unclassifiedDailyPoolMinor.plusCost(tx.amountMinor)
                }
                addCategoryEntry(tx.primaryCategoryId, tx.amountMinor, TxCostBucket.ONE_OFF_INCLUDED, nec, tx to item.localDate)
            } else {
                isolatedOneOffSumMinor = isolatedOneOffSumMinor.plusCost(tx.amountMinor)
            }
        }

        val recurringTxDetails = mutableListOf<Pair<String, LivingCostTxItem>>()
        for (pair in recurringPool) {
            val (tx, d) = pair
            val nec = classification.necessity(tx)
            val acc = addCategoryEntry(tx.primaryCategoryId, tx.amountMinor, TxCostBucket.RECURRING_TX, nec, pair)
            val subName = tx.subCategoryId?.let { catMap[it]?.name }
            recurringTxDetails.add(
                acc.name to LivingCostTxItem(tx, d, subName, nec, TxCostBucket.RECURRING_TX)
            )
        }

        for (s in subRows) {
            val catId = s.subscription.primaryCategoryId ?: -1L
            val periodEq = subWindowPeriodMinor(s.subscription, startDate, endDate, s.yearlyMinor)
            val nec = classification.categoryNecessity(catId, s.subscription.subCategoryId)
            val acc = addCategoryEntry(catId, periodEq, null, nec, null)
            acc.subscriptions.add(s)
        }

        val variableDailyMinor = divRoundHalfUp(regularSumMinor.plusCost(includedOneOffSumMinor), periodDays.toLong())
        val totalDailyMinor = fixedDailyMinor.plusCost(variableDailyMinor)
        val totalMonthlyMinor = scaleAmount(totalDailyMinor, 365L, 12L)

        val essentialVarDaily = divRoundHalfUp(essentialDailyPoolMinor, periodDays.toLong())
        val discretionaryVarDaily = divRoundHalfUp(discretionaryDailyPoolMinor, periodDays.toLong())
        val unclassifiedVarDaily = divRoundHalfUp(unclassifiedDailyPoolMinor, periodDays.toLong())

        val categories = breakdownMap.values.map { acc ->
            val dailyMinor = divRoundHalfUp(acc.periodTotalMinor, periodDays.toLong())
            val monthlyMinor = scaleAmount(dailyMinor, 365L, 12L)
            val share = if (totalDailyMinor > 0L) dailyMinor.toDouble() / totalDailyMinor.toDouble() else 0.0
            val isPureFixed = acc.varEssentialMinor == 0L && acc.varDiscretionaryMinor == 0L && acc.varUnclassifiedMinor == 0L
            LivingCostCategorySummary(
                categoryId = acc.categoryId,
                name = acc.name,
                iconKey = acc.iconKey,
                necessity = acc.necessity,
                isDefaultRecurring = acc.isDefaultRecurring,
                isPureFixed = isPureFixed,
                periodTotalMinor = acc.periodTotalMinor,
                dailyMinor = dailyMinor,
                monthlyMinor = monthlyMinor,
                share = share,
                essentialMinor = acc.essentialMinor,
                discretionaryMinor = acc.discretionaryMinor,
                unclassifiedMinor = acc.unclassifiedMinor,
                varEssentialMinor = acc.varEssentialMinor,
                varDiscretionaryMinor = acc.varDiscretionaryMinor,
                varUnclassifiedMinor = acc.varUnclassifiedMinor,
                transactions = acc.transactions.sortedWith(
                    compareByDescending<LivingCostTxItem> { it.localDate }
                        .thenByDescending { it.transaction.amountMinor }
                ),
                subscriptions = acc.subscriptions
            )
        }.sortedByDescending { it.dailyMinor }

        val minDate = validExpenses.minOfOrNull { it.second }
        val spanDays = if (minDate != null) daysBetweenInclusive(minDate, endDate) else 0
        val txCount = validExpenses.size
        val reliability = when {
            spanDays < 14 || txCount < 10 -> CostReliability.INSUFFICIENT
            spanDays < 45 -> CostReliability.PRELIMINARY
            else -> CostReliability.RELIABLE
        }

        return WindowResult(
            startDate = startDate,
            endDate = endDate,
            periodDays = periodDays,
            spanDays = spanDays,
            txCount = txCount,
            reliability = reliability,
            actualTotalMinor = actualTotal.asMinor(),
            actualDailyMinor = divideAmount(actualTotal, periodDays.toLong()),
            totalDailyMinor = totalDailyMinor,
            totalMonthlyMinor = totalMonthlyMinor,
            fixedDailyMinor = fixedDailyMinor,
            fixedMonthlyMinor = subMonthlyTotal.plusCost(scaleAmount(recurringTxTotalMinor, 365L, periodDays.toLong() * 12L)),
            fixedYearlyMinor = subYearlyTotal.plusCost(scaleAmount(recurringTxTotalMinor, 365L, periodDays.toLong())),
            subDailyTotal = subDailyTotal,
            subMonthlyTotal = subMonthlyTotal,
            subYearlyTotal = subYearlyTotal,
            recurringTxDailyMinor = recurringTxDailyMinor,
            variableDailyMinor = variableDailyMinor,
            essentialVarDaily = essentialVarDaily,
            discretionaryVarDaily = discretionaryVarDaily,
            unclassifiedVarDaily = unclassifiedVarDaily,
            deduplicatedSubCount = deduplicatedSubCount,
            deduplicatedSubMinor = deduplicatedSubMinor,
            oneOffThresholdMinor = oneOffThresholdMinor,
            oneOffItems = oneOffItems.sortedByDescending { it.transaction.amountMinor },
            isolatedOneOffSumMinor = isolatedOneOffSumMinor,
            includedOneOffSumMinor = includedOneOffSumMinor,
            includedOneOffDailyMinor = divRoundHalfUp(includedOneOffSumMinor, periodDays.toLong()),
            categories = categories,
            subRows = subRows,
            recurringTransactions = recurringTxDetails.sortedByDescending { it.second.localDate }
        )
    }

    private fun buildTrendPoints(
        input: LivingCostInput,
        startDate: LocalDate,
        endDate: LocalDate,
        mainWindow: WindowResult,
        datedExpenses: List<Pair<TransactionEntity, LocalDate>>
    ): List<LivingCostTrendPoint> {
        val periodDays = daysBetweenInclusive(startDate, endDate)
        val stepDays = maxOf(1, ceil(periodDays.toDouble() / TREND_BUCKET_COUNT.toDouble()).toInt())
        val points = mutableListOf<LivingCostTrendPoint>()
        for (i in 0 until TREND_BUCKET_COUNT) {
            val bStart = startDate.plusDays((i * stepDays).toLong())
            if (bStart.isAfter(endDate)) break
            val rawEnd = bStart.plusDays((stepDays - 1).toLong())
            val bEnd = if (rawEnd.isAfter(endDate)) endDate else rawEnd
            val bDays = daysBetweenInclusive(bStart, bEnd)
            val win = computeWindow(
                input = input,
                startDate = bStart,
                endDate = bEnd,
                datedExpenses = datedExpenses,
                fixedOneOffThresholdMinor = mainWindow.oneOffThresholdMinor
            )
            val label = String.format(
                Locale.ROOT,
                "%02d-%02d~%02d-%02d",
                bStart.monthValue,
                bStart.dayOfMonth,
                bEnd.monthValue,
                bEnd.dayOfMonth
            )
            val shortLabel = "${bStart.monthValue}/${bStart.dayOfMonth}"
            points.add(
                LivingCostTrendPoint(
                    label = label,
                    shortLabel = shortLabel,
                    startDate = bStart,
                    endDate = bEnd,
                    days = bDays,
                    dailyCostMinor = win.totalDailyMinor,
                    actualDailyMinor = win.actualDailyMinor,
                    hasShock = win.isolatedOneOffSumMinor > 0L || win.includedOneOffSumMinor > 0L,
                    shockMinor = win.isolatedOneOffSumMinor.plusCost(win.includedOneOffSumMinor)
                )
            )
        }
        return points
    }

    internal fun buildInsights(
        reliability: CostReliability,
        hasPrevComparison: Boolean,
        deltaDailyMinor: Long?,
        deltaPctTenths: Int?,
        totalDailyMinor: Long,
        fixedDailyMinor: Long,
        unclassifiedVarDaily: Long,
        oneOffItems: List<LivingCostOneOffItem>,
        includedOneOffDailyMinor: Long,
        categories: List<LivingCostCategorySummary>,
        prevCategories: List<LivingCostCategorySummary> = emptyList()
    ): List<CostInsightItem> {
        if (reliability == CostReliability.INSUFFICIENT) return emptyList()
        val insights = mutableListOf<CostInsightItem>()

        // 1. 若已将大额计入估算，高优先级给出归因与日均增量
        val excludedCount = oneOffItems.count { !it.included }
        val includedCount = oneOffItems.size - excludedCount
        if (includedCount > 0) {
            insights.add(
                CostInsightItem(
                    "oneoff",
                    "已计入 $includedCount 笔大额消费，每日增加 ${MoneyFormatter.formatDisplay(includedOneOffDailyMinor)}。",
                    CostInsightTone.WARN
                )
            )
        }

        // 2. 有效环比归因（不复述右上角涨幅百分比，重点解释主要驱动分类）
        if (hasPrevComparison && deltaDailyMinor != null && deltaPctTenths != null && abs(deltaPctTenths) >= 20) {
            val prevDailyMap = prevCategories.associate { it.categoryId to it.dailyMinor }
            val currDailyMap = categories.associate { it.categoryId to it.dailyMinor }
            val allCatIds = (currDailyMap.keys + prevDailyMap.keys).distinct()
            val catNameMap = (categories + prevCategories).associate { it.categoryId to it.name }
            val diffs = allCatIds.map { id ->
                val diff = (currDailyMap[id] ?: 0L) - (prevDailyMap[id] ?: 0L)
                Triple(id, catNameMap[id] ?: "其他", diff)
            }
            if (deltaDailyMinor > 0L) {
                val drivers = diffs.filter { it.third > 0L }.sortedByDescending { it.third }.take(2)
                if (drivers.isNotEmpty()) {
                    val primary = drivers.first()
                    val text = if (drivers.size >= 2 && drivers[1].third.exact() * 3L.exact() >= primary.third.exact()) {
                        "开销上升主要由「${primary.second}」（日均 +${MoneyFormatter.formatDisplay(primary.third)}）与「${drivers[1].second}」带动。"
                    } else {
                        "开销上升主要由「${primary.second}」带动，日均增加 ${MoneyFormatter.formatDisplay(primary.third)}。"
                    }
                    insights.add(CostInsightItem("delta", text, CostInsightTone.UP))
                }
            } else {
                val savers = diffs.filter { it.third < 0L }.sortedBy { it.third }.take(2)
                if (savers.isNotEmpty()) {
                    val primary = savers.first()
                    val savedAbs = abs(primary.third)
                    val text = if (savers.size >= 2 && abs(savers[1].third).exact() * 3L.exact() >= savedAbs.exact()) {
                        "「${primary.second}」（日均 -${MoneyFormatter.formatDisplay(savedAbs)}）与「${savers[1].second}」支出减少，带动成本回落。"
                    } else {
                        "「${primary.second}」日均减少 ${MoneyFormatter.formatDisplay(savedAbs)}，带动本期成本回落。"
                    }
                    insights.add(CostInsightItem("delta", text, CostInsightTone.DOWN))
                }
            }
        }

        // 3. 主要开销来源归因（未触发或不足 2 条时）
        if (insights.size < 2 && categories.isNotEmpty()) {
            val top = categories.first()
            if (top.share >= 0.15) {
                val pct = Math.round(top.share * 100.0)
                insights.add(
                    CostInsightItem(
                        "top_cat",
                        "「${top.name}」是当前最大日常开销，占比 $pct%（${MoneyFormatter.formatDisplay(top.dailyMinor)}/天）。",
                        CostInsightTone.NEUTRAL
                    )
                )
            }
        }

        // 4. 固定支出占比（若尚未塞满 2 条）
        if (insights.size < 2 && totalDailyMinor > 0L && fixedDailyMinor > 0L) {
            val fixedPct = scaleAmount(fixedDailyMinor, 100L, totalDailyMinor)
            if (fixedPct >= 10L) {
                insights.add(CostInsightItem("fixed", "固定订阅与周期支出占日常成本的 $fixedPct%。", CostInsightTone.NEUTRAL))
            }
        }

        // 5. 存在未计入大额消费
        if (insights.size < 2 && includedCount == 0 && excludedCount > 0) {
            insights.add(CostInsightItem("oneoff", "已自动排除 $excludedCount 笔一次性大额支出，避免拉高日常均值。", CostInsightTone.NEUTRAL))
        }

        // 6. 未归类提醒（仅当无其他更高价值归因时）
        if (insights.size < 2 && unclassifiedVarDaily > 0L && totalDailyMinor > 0L) {
            val uncPct = scaleAmount(unclassifiedVarDaily, 100L, totalDailyMinor).coerceAtLeast(1L)
            insights.add(CostInsightItem("unclassified", "尚有 $uncPct% 的消费未标记必要/弹性属性，点开分类即可设置。", CostInsightTone.NEUTRAL))
        }

        return insights.take(2)
    }

    fun analyze(input: LivingCostInput): LivingCostReport {
        val (startDate, endDate) = resolveRange(input.period, input.customStart, input.customEnd, input.anchorToday)
        val datedExpenses = input.transactions.map { tx ->
            val localDate = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(input.zoneId).toLocalDate()
            tx to localDate
        }
        val main = computeWindow(input, startDate, endDate, datedExpenses)

        val prevEnd = startDate.minusDays(1L)
        val prevStart = prevEnd.minusDays((main.periodDays - 1).toLong())
        val prev = computeWindow(input, prevStart, prevEnd, datedExpenses)
        // 上期至少覆盖窗口 50% 天数（且不少于 14 天与 10 笔），防止稀疏旧数据被整窗口均值稀释产生失真涨幅
        val minPrevCoverageDays = maxOf(14, (prev.periodDays + 1) / 2)
        val hasPrevComparison = prev.txCount >= 10 && prev.spanDays >= minPrevCoverageDays
        val deltaDailyMinor = if (hasPrevComparison) (main.totalDailyMinor - prev.totalDailyMinor) else null
        val deltaPctTenths = if (hasPrevComparison && prev.totalDailyMinor > 0L) {
            scaleAmount(main.totalDailyMinor - prev.totalDailyMinor, 1000L, prev.totalDailyMinor)
                .coerceIn(-Int.MAX_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
        } else {
            null
        }

        val trendPoints = buildTrendPoints(input, startDate, endDate, main, datedExpenses)
        val insights = buildInsights(
            reliability = main.reliability,
            hasPrevComparison = hasPrevComparison,
            deltaDailyMinor = deltaDailyMinor,
            deltaPctTenths = deltaPctTenths,
            totalDailyMinor = main.totalDailyMinor,
            fixedDailyMinor = main.fixedDailyMinor,
            unclassifiedVarDaily = main.unclassifiedVarDaily,
            oneOffItems = main.oneOffItems,
            includedOneOffDailyMinor = main.includedOneOffDailyMinor,
            categories = main.categories,
            prevCategories = if (hasPrevComparison) prev.categories else emptyList()
        )

        return LivingCostReport(
            period = input.period,
            anchorToday = input.anchorToday,
            startDate = main.startDate,
            endDate = main.endDate,
            periodDays = main.periodDays,
            spanDays = main.spanDays,
            txCount = main.txCount,
            reliability = main.reliability,
            actualTotalMinor = main.actualTotalMinor,
            actualDailyMinor = main.actualDailyMinor,
            totalDailyMinor = main.totalDailyMinor,
            totalMonthlyMinor = main.totalMonthlyMinor,
            fixedDailyMinor = main.fixedDailyMinor,
            fixedMonthlyMinor = main.fixedMonthlyMinor,
            fixedYearlyMinor = main.fixedYearlyMinor,
            subDailyTotal = main.subDailyTotal,
            subMonthlyTotal = main.subMonthlyTotal,
            subYearlyTotal = main.subYearlyTotal,
            recurringTxDailyMinor = main.recurringTxDailyMinor,
            variableDailyMinor = main.variableDailyMinor,
            essentialVarDaily = main.essentialVarDaily,
            discretionaryVarDaily = main.discretionaryVarDaily,
            unclassifiedVarDaily = main.unclassifiedVarDaily,
            deduplicatedSubCount = main.deduplicatedSubCount,
            deduplicatedSubMinor = main.deduplicatedSubMinor,
            oneOffThresholdMinor = main.oneOffThresholdMinor,
            oneOffItems = main.oneOffItems,
            isolatedOneOffSumMinor = main.isolatedOneOffSumMinor,
            includedOneOffSumMinor = main.includedOneOffSumMinor,
            includedOneOffDailyMinor = main.includedOneOffDailyMinor,
            categories = main.categories,
            subRows = main.subRows,
            recurringTransactions = main.recurringTransactions,
            prevStartDate = prevStart,
            prevEndDate = prevEnd,
            hasPrevComparison = hasPrevComparison,
            prevDailyMinor = prev.totalDailyMinor,
            deltaDailyMinor = deltaDailyMinor,
            deltaPctTenths = deltaPctTenths,
            trendPoints = trendPoints,
            trendBaselineDailyMinor = main.totalDailyMinor,
            insights = insights
        )
    }
}
