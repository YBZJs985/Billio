package com.foldledger.app.core.data.annual

import com.foldledger.app.core.data.subscriptions.RadarPayment
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.SubscriptionIconSource
import com.foldledger.app.core.database.entity.TransactionEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

internal data class CleanedExpenseRow(
    val id: Long,
    val netMinor: Long,
    val occurredAtEpochMs: Long,
    val date: LocalDate,
    val hour: Int,
    val minute: Int,
    val second: Int,
    val primaryCategory: CategoryEntity?,
    val subCategory: CategoryEntity?,
    val note: String,
    val merchant: String?
)

internal object AnnualSemanticAnalyzer {

    fun analyze(
        year: Int,
        startDate: LocalDate,
        throughDate: LocalDate,
        zone: ZoneId,
        netExpenseTransactions: List<TransactionEntity>,
        totalIncomeMinor: Long,
        totalRefundMinor: Long,
        refundTxCount: Int,
        categoriesById: Map<Long, CategoryEntity>,
        paidSubscriptions: List<RadarPayment>,
        subscriptionsById: Map<Long, SubscriptionEntity>,
        trackedLifecycleItems: Int,
        previousYearNetExpenses: List<TransactionEntity>? = null
    ): AnnualSemanticProfile {
        val elapsedDays = (throughDate.toEpochDay() - startDate.toEpochDay() + 1L).toInt().coerceAtLeast(1)
        val rows = netExpenseTransactions
            .filter { it.includeInTotals && !it.isDeleted && it.amountMinor > 0L }
            .map { tx ->
                val zdt = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zone)
                CleanedExpenseRow(
                    id = tx.id,
                    netMinor = tx.amountMinor,
                    occurredAtEpochMs = tx.occurredAtEpochMs,
                    date = zdt.toLocalDate(),
                    hour = zdt.hour,
                    minute = zdt.minute,
                    second = zdt.second,
                    primaryCategory = categoriesById[tx.primaryCategoryId],
                    subCategory = tx.subCategoryId?.let(categoriesById::get),
                    note = tx.note.trim(),
                    merchant = tx.merchant?.trim()
                )
            }
            .filter { it.date in startDate..throughDate }

        val txCount = rows.size
        val totalNet = rows.fold(0L) { acc, r -> acc + r.netMinor }
        val activeDates = rows.map { it.date }.toSortedSet()
        val activeDays = activeDates.size
        val quietDays = (elapsedDays - activeDays).coerceAtLeast(0)

        val tier = when {
            txCount == 0 && paidSubscriptions.isEmpty() -> AnnualSampleTier.EMPTY
            txCount < 12 || activeDays < 5 -> AnnualSampleTier.SPARSE
            else -> AnnualSampleTier.SUFFICIENT
        }

        val longestStreak = computeLongestStreak(activeDates)
        val dailyAvg = if (totalNet > 0L) totalNet / elapsedDays else 0L

        val sortedMinors = rows.map { it.netMinor }.sorted()
        val medianMinor = if (sortedMinors.isEmpty()) 0L else sortedMinors[sortedMinors.size / 2]
        val maxRow = rows.maxByOrNull { it.netMinor }
        val maxLabel = maxRow?.let { r ->
            r.note.takeIf { it.isNotBlank() }
                ?: r.merchant?.takeIf { it.isNotBlank() }
                ?: r.subCategory?.name
                ?: r.primaryCategory?.name
        }

        val byMonth = rows.groupBy { it.date.monthValue }
            .mapValues { (_, list) -> list.fold(0L) { acc, r -> acc + r.netMinor } }
        val peakMonthEntry = byMonth.maxByOrNull { it.value }

        val catSlices = rows.groupBy { it.primaryCategory?.id ?: -1L }.map { (catId, list) ->
            val cat = categoriesById[catId]
            val sum = list.fold(0L) { acc, r -> acc + r.netMinor }
            AnnualCategorySlice(
                categoryId = catId,
                name = cat?.name ?: "其他",
                iconKey = cat?.iconKey ?: "shopping",
                netMinor = sum,
                txCount = list.size,
                amountShare = if (totalNet > 0L) (sum.toDouble() / totalNet).toFloat() else 0f,
                countShare = if (txCount > 0) list.size.toFloat() / txCount else 0f
            )
        }.sortedByDescending { it.netMinor }

        val hhi = catSlices.fold(0f) { acc, s -> acc + s.amountShare * s.amountShare }
        val top1Share = catSlices.firstOrNull()?.amountShare ?: 0f
        val top3Share = catSlices.take(3).fold(0f) { acc, s -> acc + s.amountShare }
        val concentrationKind = when {
            top1Share >= 0.48f || hhi >= 0.34f -> AnnualConcentrationKind.FOCUSED
            top3Share <= 0.58f && catSlices.size >= 6 -> AnnualConcentrationKind.EXPLORATORY
            else -> AnnualConcentrationKind.BALANCED
        }

        val topByFreq = catSlices.maxWithOrNull(compareBy<AnnualCategorySlice> { it.txCount }.thenBy { it.netMinor })
        val diverged = catSlices.size >= 2 && topByFreq != null &&
            catSlices.first().categoryId != topByFreq.categoryId &&
            topByFreq.txCount >= (catSlices.first().txCount + 2)

        val frequentItems = buildFrequentItems(rows)

        val top3TxSum = sortedMinors.takeLast(3).fold(0L) { acc, v -> acc + v }
        val top3TxShare = if (totalNet > 0L) (top3TxSum.toDouble() / totalNet).toFloat() else 0f
        val microCount = rows.count { it.netMinor <= 3_500L }
        val microRatio = if (txCount > 0) microCount.toFloat() / txCount else 0f

        // 时间分布：排除精确为 00:00:00 的无时分导入/仅日期记录，防止污染 24 小时分布
        val timedRows = rows.filter { !(it.hour == 0 && it.minute == 0 && it.second == 0) }
        val slotCounts = AnnualTimeSlot.entries.associateWith { slot ->
            timedRows.count { slotOf(it.hour, it.minute) == slot }
        }
        val slotShares = if (timedRows.isEmpty()) {
            AnnualTimeSlot.entries.associateWith { 0f }
        } else {
            slotCounts.mapValues { (_, c) -> c.toFloat() / timedRows.size }
        }
        val dominantSlot = if (timedRows.size >= 6) {
            slotShares.maxByOrNull { it.value }?.takeIf { it.value >= 0.30f }?.key
        } else null

        val weekendSum = rows.filter { it.date.dayOfWeek == DayOfWeek.SATURDAY || it.date.dayOfWeek == DayOfWeek.SUNDAY }
            .fold(0L) { acc, r -> acc + r.netMinor }
        val weekendShare = if (totalNet > 0L) (weekendSum.toDouble() / totalNet).toFloat() else 0f

        var coffeeCount = 0
        var groceryCount = 0
        var diningCount = 0
        var lateDiningCount = 0
        var travelCount = 0
        var travelMinor = 0L
        var commuteCount = 0
        val techRows = mutableListOf<CleanedExpenseRow>()
        val aiRows = mutableListOf<CleanedExpenseRow>()
        val petRows = mutableListOf<CleanedExpenseRow>()
        val hobbyRows = mutableListOf<CleanedExpenseRow>()

        for (r in rows) {
            val icon = r.subCategory?.iconKey ?: r.primaryCategory?.iconKey ?: "shopping"
            val pName = r.primaryCategory?.name ?: ""
            val sName = r.subCategory?.name
            if (AnnualDomainRules.isCoffeeTea(icon, pName, sName, r.note, r.merchant)) coffeeCount++
            if (AnnualDomainRules.isHomeGrocery(icon, pName, sName, r.note, r.merchant)) groceryCount++
            if (AnnualDomainRules.isDining(icon, pName, sName, r.note, r.merchant)) {
                diningCount++
                val isTimed = !(r.hour == 0 && r.minute == 0 && r.second == 0)
                if (isTimed && (r.hour >= 22 || r.hour < 4)) lateDiningCount++
            }
            if (AnnualDomainRules.isAiRelated(icon, pName, sName, r.note, r.merchant)) aiRows += r
            if (AnnualDomainRules.isTechRelated(icon, pName, sName, r.note, r.merchant)) techRows += r
            if (AnnualDomainRules.isPetRelated(icon, pName, sName, r.note, r.merchant)) petRows += r
            if (AnnualDomainRules.isTravel(icon, pName, sName, r.note, r.merchant)) {
                travelCount++
                travelMinor += r.netMinor
            } else if (AnnualDomainRules.isCommute(icon, pName, sName, r.note, r.merchant)) {
                commuteCount++
            }
            if (AnnualDomainRules.isHobby(icon, pName, sName, r.note, r.merchant)) hobbyRows += r
        }

        // 统计订阅中的 AI 工具服务
        val subEntities = paidSubscriptions.mapNotNull { subscriptionsById[it.renewal.subscriptionId] }
        val aiSubCount = subEntities.count { sub ->
            AnnualDomainRules.isAiRelated(sub.iconKey, sub.name, sub.brandId, sub.note, null)
        }
        val totalAiCount = aiRows.size + aiSubCount
        val aiRepIcon = aiRows.groupingBy { it.subCategory?.iconKey ?: it.primaryCategory?.iconKey ?: "ai_chatgpt" }
            .eachCount().maxByOrNull { it.value }?.key
            ?.takeIf { it.startsWith("ai_") }
            ?: subEntities.firstOrNull { it.iconKey.startsWith("ai_") }?.iconKey
            ?: "ai_chatgpt"

        val subPaidMinor = paidSubscriptions.fold(0L) { acc, p -> acc + p.paid }
        val distinctSubs = paidSubscriptions.map { it.renewal.subscriptionId }.distinct().size
        val topPaidSub = paidSubscriptions.groupBy { it.renewal.subscriptionId }
            .maxByOrNull { (_, list) -> list.fold(0L) { a, b -> a + b.paid } }
            ?.key?.let(subscriptionsById::get)
        val subRepIcon = when {
            topPaidSub == null -> "membership"
            SubscriptionIconSource.fromWire(topPaidSub.iconSourceType) == SubscriptionIconSource.BRAND && topPaidSub.brandId.isNotBlank() ->
                "brand:${topPaidSub.brandId}"
            topPaidSub.iconKey.isNotBlank() -> topPaidSub.iconKey
            else -> "membership"
        }

        val techAffinity = buildAffinity(techRows, totalNet, "digital")
        val petAffinity = buildAffinity(petRows, totalNet, "orange_tabby")
        val hobbyAffinity = buildAffinity(hobbyRows, totalNet, "book")
        val yoy = computeYoY(year, rows, totalNet, previousYearNetExpenses, categoriesById)

        val (headline, quote, rhythmBase) = AnnualDomainRules.buildNarrative(
            year = year,
            tier = tier,
            txCount = txCount,
            activeDays = activeDays,
            quietDays = quietDays,
            topAmountCat = catSlices.firstOrNull(),
            topFreqCat = topByFreq,
            diverged = diverged,
            petCount = petRows.size,
            aiCount = totalAiCount,
            coffeeCount = coffeeCount,
            microRatio = microRatio,
            top3TxShare = top3TxShare,
            dailyMinor = dailyAvg
        )
        val rhythmSummary = if (tier == AnnualSampleTier.EMPTY) rhythmBase
        else "$rhythmBase $longestStreak 天".takeIf { tier == AnnualSampleTier.SUFFICIENT } ?: rhythmBase

        return AnnualSemanticProfile(
            year = year,
            sampleTier = tier,
            elapsedDays = elapsedDays,
            activeDays = activeDays,
            quietDays = quietDays,
            longestStreakDays = longestStreak,
            expenseTxCount = txCount,
            totalNetExpenseMinor = totalNet,
            totalIncomeMinor = totalIncomeMinor,
            totalRefundMinor = totalRefundMinor,
            refundTxCount = refundTxCount,
            dailyAverageMinor = dailyAvg,
            medianTxMinor = medianMinor,
            maxSingleTxMinor = maxRow?.netMinor ?: 0L,
            maxSingleTxLabel = maxLabel,
            maxSingleTxDate = maxRow?.date,
            peakMonth = peakMonthEntry?.key,
            peakMonthMinor = peakMonthEntry?.value ?: 0L,
            hhi = hhi,
            top1Share = top1Share,
            top3Share = top3Share,
            distinctPrimaryCategories = catSlices.size,
            concentrationKind = concentrationKind,
            topByAmount = catSlices,
            topByFrequency = topByFreq,
            amountVsFreqDiverged = diverged,
            frequentItems = frequentItems,
            top3TxShare = top3TxShare,
            microTxCountRatio = microRatio,
            timedTxCount = timedRows.size,
            dominantTimeSlot = dominantSlot,
            timeSlotShares = slotShares,
            weekendAmountShare = weekendShare,
            coffeeTeaCount = coffeeCount,
            homeGroceryCount = groceryCount,
            diningTotalCount = diningCount,
            lateNightDiningCount = lateDiningCount,
            techAffinity = techAffinity,
            aiToolCount = totalAiCount,
            aiRepresentativeIconKey = aiRepIcon,
            petAffinity = petAffinity,
            travelCount = travelCount,
            travelShare = if (totalNet > 0L) (travelMinor.toDouble() / totalNet).toFloat() else 0f,
            commuteCount = commuteCount,
            hobbyAffinity = hobbyAffinity,
            subscriptionPaidCount = paidSubscriptions.size,
            distinctSubscriptionCount = distinctSubs,
            subscriptionPaidMinor = subPaidMinor,
            subscriptionRepresentativeIcon = subRepIcon,
            trackedLifecycleItems = trackedLifecycleItems,
            yoyShift = yoy,
            personaHeadline = headline,
            editorialQuote = quote,
            rhythmSummary = rhythmSummary,
            monthlyCounts = (1..12).map { m -> rows.count { it.date.monthValue == m } },
            slotCounts = slotCounts,
            weekendCount = rows.count { it.date.dayOfWeek.value >= 6 },
            frequentBrands = rows.mapNotNull { row -> posterBrand(row.merchant, row.note) }
                .groupingBy { it }.eachCount().filterValues { it >= 2 }.toList()
                .sortedByDescending { it.second }.take(8)
        )
    }

    private fun slotOf(hour: Int, minute: Int): AnnualTimeSlot {
        val hm = hour * 60 + minute
        return when {
            hm in 300 until 600 -> AnnualTimeSlot.MORNING
            hm in 600 until 1080 -> AnnualTimeSlot.DAYTIME
            hm in 1080 until 1350 -> AnnualTimeSlot.EVENING
            else -> AnnualTimeSlot.LATE_NIGHT
        }
    }

    private fun computeLongestStreak(sortedDates: Iterable<LocalDate>): Int {
        var best = 0
        var current = 0
        var prevEpoch: Long? = null
        for (d in sortedDates) {
            val epoch = d.toEpochDay()
            current = if (prevEpoch != null && epoch == prevEpoch + 1L) current + 1 else 1
            if (current > best) best = current
            prevEpoch = epoch
        }
        return best
    }

    private fun buildFrequentItems(rows: List<CleanedExpenseRow>): List<AnnualFrequentItem> {
        return rows.groupBy { r ->
            val label = r.note.takeIf { it.isNotBlank() && it.length <= 18 }
                ?: r.merchant?.takeIf { it.isNotBlank() && it.length <= 18 }
                ?: r.subCategory?.name
                ?: r.primaryCategory?.name
                ?: "日常消费"
            label
        }.map { (title, list) ->
            val sample = list.first()
            val icon = sample.subCategory?.iconKey ?: sample.primaryCategory?.iconKey ?: "shopping"
            AnnualFrequentItem(
                title = title,
                iconKey = icon,
                count = list.size,
                totalMinor = list.fold(0L) { acc, r -> acc + r.netMinor },
                categoryName = sample.primaryCategory?.name ?: "其他"
            )
        }.filter { it.count >= 2 }
            .sortedWith(compareByDescending<AnnualFrequentItem> { it.count }.thenByDescending { it.totalMinor })
            .take(5)
    }

    private fun buildAffinity(rows: List<CleanedExpenseRow>, totalNet: Long, fallbackIcon: String): AnnualDomainAffinity {
        val sum = rows.fold(0L) { acc, r -> acc + r.netMinor }
        val repIcon = rows.groupingBy { it.subCategory?.iconKey ?: it.primaryCategory?.iconKey ?: fallbackIcon }
            .eachCount().maxByOrNull { it.value }?.key ?: fallbackIcon
        val months = rows.map { it.date.monthValue }.distinct().size
        return AnnualDomainAffinity(
            netMinor = sum,
            txCount = rows.size,
            amountShare = if (totalNet > 0L) (sum.toDouble() / totalNet).toFloat() else 0f,
            activeMonths = months,
            representativeIconKey = repIcon
        )
    }

    private fun computeYoY(
        year: Int,
        currentRows: List<CleanedExpenseRow>,
        currentTotalNet: Long,
        previousNetExpenses: List<TransactionEntity>?,
        categoriesById: Map<Long, CategoryEntity>
    ): AnnualYoYShift? {
        val prevValid = previousNetExpenses?.filter { it.includeInTotals && !it.isDeleted && it.amountMinor > 0L }.orEmpty()
        if (currentRows.size < 12 || prevValid.size < 12) return null
        val prevTotal = prevValid.fold(0L) { acc, t -> acc + t.amountMinor }
        if (prevTotal <= 0L || currentTotalNet <= 0L) return null
        val deltaPct = (((currentTotalNet - prevTotal).toDouble() / prevTotal) * 100.0).roundToInt()

        val curByCat = currentRows.groupBy { it.primaryCategory?.id ?: -1L }
            .mapValues { (_, list) -> list.fold(0L) { a, b -> a + b.netMinor }.toDouble() / currentTotalNet }
        val prevByCat = prevValid.groupBy { it.primaryCategoryId }
            .mapValues { (_, list) -> list.fold(0L) { a, b -> a + b.amountMinor }.toDouble() / prevTotal }

        val allCatIds = (curByCat.keys + prevByCat.keys).filter { it > 0L }
        var risingId: Long? = null
        var risingDelta = 0.0
        var coolingId: Long? = null
        var coolingDelta = 0.0
        for (cid in allCatIds) {
            val diff = (curByCat[cid] ?: 0.0) - (prevByCat[cid] ?: 0.0)
            if (diff > risingDelta) {
                risingDelta = diff
                risingId = cid
            }
            if (diff < coolingDelta) {
                coolingDelta = diff
                coolingId = cid
            }
        }
        return AnnualYoYShift(
            previousYear = year - 1,
            previousNetExpenseMinor = prevTotal,
            deltaPercent = deltaPct,
            risingCategoryName = risingId?.takeIf { risingDelta >= 0.04 }?.let { categoriesById[it]?.name },
            risingShareDeltaPts = (risingDelta * 100).roundToInt(),
            coolingCategoryName = coolingId?.takeIf { coolingDelta <= -0.04 }?.let { categoriesById[it]?.name },
            coolingShareDeltaPts = (coolingDelta * 100).roundToInt()
        )
    }
}

// Only emit fixed public brand labels, never arbitrary note or counterparty text.
private val posterBrands = listOf(
    "麦当劳", "肯德基", "必胜客", "汉堡王", "萨莉亚", "海底捞", "星巴克", "瑞幸", "库迪", "喜茶", "奈雪",
    "蜜雪冰城", "霸王茶姬", "茶百道", "古茗", "美团", "饿了么", "盒马", "山姆", "沃尔玛", "全家便利店",
    "罗森", "屈臣氏", "优衣库", "京东", "淘宝", "天猫", "拼多多", "朴朴", "叮咚买菜", "滴滴", "高德打车",
    "携程", "飞猪", "中国铁路", "顺丰", "哔哩哔哩", "腾讯视频", "爱奇艺", "网易云音乐", "小米商城"
)
internal fun posterBrand(merchant: String?, note: String): String? =
    posterBrands.firstOrNull { merchant?.startsWith(it) == true } ?: posterBrands.firstOrNull { note.startsWith(it) }
