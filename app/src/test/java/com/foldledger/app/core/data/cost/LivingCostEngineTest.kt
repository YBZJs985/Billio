package com.foldledger.app.core.data.cost

import com.foldledger.app.core.data.subscriptions.SubscriptionCycle
import com.foldledger.app.core.data.subscriptions.SubscriptionStatus
import com.foldledger.app.core.database.entity.CategoryCostProfileEntity
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.CostNature
import com.foldledger.app.core.database.entity.CostNecessity
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.TransactionCostTagEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class LivingCostEngineTest {

    private val today = LocalDate.of(2026, 12, 7)
    private val zone = ZoneOffset.UTC

    @Test
    fun extremeExpenseTotalsDoNotWrapAndDailyAverageUsesWideSum() {
        val input = buildRichDataset().copy(
            transactions = listOf(tx(1, today, 2, Long.MAX_VALUE), tx(2, today.minusDays(1), 2, Long.MAX_VALUE)),
            subscriptions = emptyList(),
            linkedSubscriptionTxIds = emptySet(),
            period = LivingCostPeriod.LAST_30_DAYS
        )
        val report = LivingCostEngine.analyze(input)
        assertEquals(Long.MAX_VALUE, report.actualTotalMinor)
        val expectedDaily = Long.MAX_VALUE.toBigDecimal().multiply(2.toBigDecimal())
            .divide(30.toBigDecimal(), 0, java.math.RoundingMode.HALF_UP).longValueExact()
        assertEquals(expectedDaily, report.actualDailyMinor)
        assertTrue(report.totalMonthlyMinor >= 0L)
    }

    private fun tx(
        id: Long,
        date: LocalDate,
        catId: Long,
        amountMinor: Long,
        note: String = "消费$id",
        includeInTotals: Boolean = true,
        isDeleted: Boolean = false,
        currency: String = "CNY"
    ): TransactionEntity {
        val ms = date.atTime(12, 0).toInstant(zone).toEpochMilli()
        return TransactionEntity(
            id = id,
            type = TransactionType.EXPENSE,
            amountMinor = amountMinor,
            currencyCode = currency,
            occurredAtEpochMs = ms,
            primaryCategoryId = catId,
            subCategoryId = null,
            note = note,
            includeInTotals = includeInTotals,
            isDeleted = isDeleted,
            createdAtEpochMs = ms,
            updatedAtEpochMs = ms
        )
    }

    private fun sub(
        id: Long,
        name: String,
        catId: Long,
        cycle: SubscriptionCycle,
        expectedMinor: Long,
        customDays: Int? = null,
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
        startDate: LocalDate = today.minusDays(180)
    ): SubscriptionEntity = SubscriptionEntity(
        id = id,
        name = name,
        iconKey = "software",
        themeKey = "graphite",
        expectedMinor = expectedMinor,
        primaryCategoryId = catId,
        subCategoryId = null,
        startDay = startDate.toEpochDay(),
        nextDueDay = today.plusDays(15).toEpochDay(),
        anchorDay = 1,
        cycle = cycle.name,
        customDays = customDays,
        autoRenew = true,
        reminderDays = "3,1",
        reminderMinute = 540,
        note = "",
        status = status.name
    )

    private val categories = listOf(
        CategoryEntity(id = 1L, type = TransactionType.EXPENSE, name = "居住", iconKey = "home", colorToken = "default", sortOrder = 1, createdAtEpochMs = 1L, updatedAtEpochMs = 1L),
        CategoryEntity(id = 2L, type = TransactionType.EXPENSE, name = "餐饮", iconKey = "dining", colorToken = "default", sortOrder = 2, createdAtEpochMs = 1L, updatedAtEpochMs = 1L),
        CategoryEntity(id = 3L, type = TransactionType.EXPENSE, name = "购物", iconKey = "shopping", colorToken = "default", sortOrder = 3, createdAtEpochMs = 1L, updatedAtEpochMs = 1L),
        CategoryEntity(id = 4L, type = TransactionType.EXPENSE, name = "软件", iconKey = "software", colorToken = "default", sortOrder = 4, createdAtEpochMs = 1L, updatedAtEpochMs = 1L),
        CategoryEntity(id = 5L, type = TransactionType.EXPENSE, name = "人情礼物", iconKey = "gift", colorToken = "default", sortOrder = 5, createdAtEpochMs = 1L, updatedAtEpochMs = 1L)
    )

    private fun buildRichDataset(): LivingCostInput {
        val txs = mutableListOf<TransactionEntity>()
        var id = 1L
        for (offset in -179L..0L) {
            val d = today.plusDays(offset)
            if (d.dayOfMonth == 1) txs.add(tx(id++, d, 1L, 360_000L, "房租"))
            txs.add(tx(id++, d, 2L, 3_000L, "餐饮"))
            if (offset % 5L == 0L) txs.add(tx(id++, d, 3L, 8_000L, "购物"))
            if (offset % 25L == 0L) txs.add(tx(id++, d, 5L, 9_000L, "随礼"))
        }
        // 已关联订阅续费流水（必须去重）
        val linked1 = id++
        val linked2 = id++
        txs.add(tx(linked1, today.minusDays(2), 4L, 14_500L, "ChatGPT Plus 扣款"))
        txs.add(tx(linked2, today.minusDays(32), 4L, 14_500L, "ChatGPT Plus 上月扣款"))

        // 一次性大额消费
        txs.add(tx(id++, today.minusDays(10), 3L, 649_900L, "主力手机换新"))
        txs.add(tx(id++, today.minusDays(20), 5L, 120_000L, "婚礼份子钱"))

        // 应排除账单：不计入收支 / 已软删 / 非 CNY
        txs.add(tx(id++, today.minusDays(1), 3L, 200_000L, "信用卡还款", includeInTotals = false))
        txs.add(tx(id++, today.minusDays(1), 2L, 99_900L, "已删餐饮", isDeleted = true))
        txs.add(tx(id++, today.minusDays(1), 3L, 88_800L, "外币测试", currency = "USD"))

        val subs = listOf(
            sub(1L, "ChatGPT Plus", 4L, SubscriptionCycle.MONTH, 14_500L),
            sub(2L, "健身季卡", 3L, SubscriptionCycle.QUARTER, 54_000L),
            sub(3L, "年费云盘", 4L, SubscriptionCycle.YEAR, 36_500L),
            sub(4L, "周刊会员", 4L, SubscriptionCycle.WEEK, 700L),
            sub(5L, "半年服务", 4L, SubscriptionCycle.HALF_YEAR, 18_000L),
            sub(6L, "十天包", 4L, SubscriptionCycle.CUSTOM, 1_000L, customDays = 10),
            sub(7L, "已暂停订阅", 4L, SubscriptionCycle.MONTH, 9_900L, status = SubscriptionStatus.PAUSED),
            sub(8L, "未开始订阅", 4L, SubscriptionCycle.MONTH, 9_900L, startDate = today.plusDays(5))
        )

        val profiles = mapOf(
            1L to CategoryCostProfileEntity(1L, CostNecessity.ESSENTIAL.name, defaultRecurring = true, updatedAtEpochMs = 1L),
            2L to CategoryCostProfileEntity(2L, CostNecessity.ESSENTIAL.name, defaultRecurring = false, updatedAtEpochMs = 1L),
            3L to CategoryCostProfileEntity(3L, CostNecessity.DISCRETIONARY.name, defaultRecurring = false, updatedAtEpochMs = 1L),
            4L to CategoryCostProfileEntity(4L, CostNecessity.DISCRETIONARY.name, defaultRecurring = false, updatedAtEpochMs = 1L),
            5L to CategoryCostProfileEntity(5L, CostNecessity.UNCLASSIFIED.name, defaultRecurring = false, updatedAtEpochMs = 1L)
        )

        return LivingCostInput(
            transactions = txs,
            subscriptions = subs,
            linkedSubscriptionTxIds = setOf(linked1, linked2),
            categories = categories,
            categoryProfiles = profiles,
            txTags = emptyMap(),
            includeAllOneOff = false,
            period = LivingCostPeriod.LAST_90_DAYS,
            anchorToday = today,
            zoneId = zone
        )
    }

    @Test
    fun coreRules_dedupOneOffExclusionsUnclassifiedAndInsights_allMatchSpec() {
        val baseInput = buildRichDataset()
        val base = LivingCostEngine.analyze(baseInput)
        val withOneOff = LivingCostEngine.analyze(baseInput.copy(includeAllOneOff = true))

        // 1. 整数分与有效订阅数量（排除 PAUSED 与未开始）
        assertEquals(6, base.subRows.size)
        assertEquals(2, base.deduplicatedSubCount)
        assertEquals(29_000L, base.deduplicatedSubMinor)

        // 2. 实际总支出不受大额开关影响，且不计入收支/已删/外币严格排除
        assertEquals(base.actualTotalMinor, withOneOff.actualTotalMinor)
        val allDisplayedTxIds = base.categories.flatMap { it.transactions }.map { it.transaction.note }.toSet()
        assertFalse(allDisplayedTxIds.contains("信用卡还款"))
        assertFalse(allDisplayedTxIds.contains("已删餐饮"))
        assertFalse(allDisplayedTxIds.contains("外币测试"))

        // 3. 含大额切换与日均增量精确匹配（误差 <= 1 分整数舍入）
        val delta = withOneOff.totalDailyMinor - base.totalDailyMinor
        assertTrue(delta > 0L)
        assertTrue(kotlin.math.abs(delta - withOneOff.includedOneOffDailyMinor) <= 1L)

        // 4. 未归类支出存在、纯固定分类识别准确
        assertTrue(base.unclassifiedVarDaily > 0L)
        val homeCat = base.categories.first { it.categoryId == 1L }
        assertTrue(homeCat.isPureFixed)
        assertEquals(0L, homeCat.varEssentialMinor)

        // 5. 洞察数量 1-2 条，且开启大额计入时给出大额增加提示
        assertTrue(base.insights.size in 1..2)
        assertTrue(withOneOff.insights.any { it.id == "oneoff" && it.text.contains("每日增加") })

        // 6. 自定义 15 天周期准确
        val custom15 = LivingCostEngine.analyze(
            baseInput.copy(
                period = LivingCostPeriod.CUSTOM,
                customStart = today.minusDays(14),
                customEnd = today
            )
        )
        assertEquals(15, custom15.periodDays)

        // 7. 趋势子桶透传主阈值（不发生阈值漂移）
        assertTrue(base.trendPoints.any { it.hasShock })
    }

    @Test
    fun insufficientDataGuard_triggersBelow14DaysOr10Tx_andClearsInsights() {
        val sparseTxs = (0L..4L).map { offset ->
            tx(offset + 1L, today.minusDays(offset), 2L, 3_500L)
        }
        val report = LivingCostEngine.analyze(
            LivingCostInput(
                transactions = sparseTxs,
                subscriptions = listOf(sub(1L, "音乐", 4L, SubscriptionCycle.MONTH, 1_800L)),
                linkedSubscriptionTxIds = emptySet(),
                categories = categories,
                categoryProfiles = emptyMap(),
                txTags = emptyMap(),
                includeAllOneOff = false,
                period = LivingCostPeriod.LAST_90_DAYS,
                anchorToday = today,
                zoneId = zone
            )
        )
        assertEquals(CostReliability.INSUFFICIENT, report.reliability)
        assertTrue(report.insights.isEmpty())
        assertEquals(17_500L, report.actualTotalMinor)
        assertEquals(1_800L, report.subMonthlyTotal)
    }

    @Test
    fun txTagOverrides_canForceIncludeOneOffAndSwitchNecessityOrNature() {
        val base = buildRichDataset()
        val bigTxId = base.transactions.first { it.note == "主力手机换新" }.id
        val overridden = LivingCostEngine.analyze(
            base.copy(
                txTags = mapOf(
                    bigTxId to TransactionCostTagEntity(
                        transactionId = bigTxId,
                        necessityOverride = CostNecessity.ESSENTIAL.name,
                        natureOverride = CostNature.ONE_OFF.name,
                        includeInLivingCost = true,
                        updatedAtEpochMs = 1L
                    )
                )
            )
        )
        assertEquals(1, overridden.oneOffItems.count { it.included })
        assertEquals(1, overridden.oneOffItems.count { !it.included })
        assertTrue(overridden.includedOneOffSumMinor == 649_900L)
        assertNull(overridden.categories.firstOrNull { it.categoryId == 999L })
    }

    @Test
    fun subscriptionStartWindow_unclassifiedSubName_subCategoryLabel_andPercentTenths() {
        val subDining = CategoryEntity(
            id = 20L,
            type = TransactionType.EXPENSE,
            name = "外食简餐",
            parentId = 2L,
            iconKey = "dining",
            colorToken = "default",
            sortOrder = 1,
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L
        )
        val catsWithChild = categories + subDining
        val windowTxs = (0L..14L).map { offset ->
            val d = today.minusDays(offset)
            TransactionEntity(
                id = offset + 100L,
                type = TransactionType.EXPENSE,
                amountMinor = 3_000L,
                currencyCode = "CNY",
                occurredAtEpochMs = d.atTime(12, 0).toInstant(zone).toEpochMilli(),
                primaryCategoryId = 2L,
                subCategoryId = 20L,
                note = "午餐",
                includeInTotals = true,
                isDeleted = false,
                createdAtEpochMs = 1L,
                updatedAtEpochMs = 1L
            )
        }
        // 订阅 1：仅在 30 天窗口最后 15 天生效，且无主分类（null -> 未分类订阅）
        // 30_000 分 / 30 天 = 100 分/天 -> 15 天折合 1_500 分，按 30 天均摊 = 50 分/天
        val midWindowSub = SubscriptionEntity(
            id = 88L,
            name = "云存储",
            iconKey = "software",
            themeKey = "graphite",
            expectedMinor = 3_000L,
            primaryCategoryId = null,
            subCategoryId = null,
            startDay = today.minusDays(14).toEpochDay(),
            nextDueDay = today.plusDays(16).toEpochDay(),
            anchorDay = 1,
            cycle = SubscriptionCycle.MONTH.name,
            customDays = null,
            autoRenew = true,
            reminderDays = "3",
            reminderMinute = 540,
            note = "",
            status = SubscriptionStatus.ACTIVE.name
        )

        val report = LivingCostEngine.analyze(
            LivingCostInput(
                transactions = windowTxs,
                subscriptions = listOf(midWindowSub),
                linkedSubscriptionTxIds = emptySet(),
                categories = catsWithChild,
                categoryProfiles = emptyMap(),
                txTags = emptyMap(),
                includeAllOneOff = false,
                period = LivingCostPeriod.LAST_30_DAYS,
                anchorToday = today,
                zoneId = zone
            )
        )

        assertEquals(1, report.subRows.size)
        // 3_000 * 12 = 36_000/yr，15 天占 15/365 -> 1_479 分，按 30 天均摊 = 49 分/天；当前月度日常日均 = 3_000 * 12 / 365 = 99 分/天
        assertEquals(49L, report.subDailyTotal)
        assertEquals(15, report.subRows.first().activeDays)
        assertEquals(99L, report.subRows.first().currentDailyMinor)
        val uncatSub = report.categories.firstOrNull { it.categoryId == -1L }
        assertEquals("未分类订阅", uncatSub?.name)
        val diningCat = report.categories.first { it.categoryId == 2L }
        assertTrue(diningCat.transactions.all { it.subCategoryName == "外食简餐" })

        assertEquals(333, LivingCostEngine.percentTenths(1L, 3L))
        assertEquals(667, LivingCostEngine.percentTenths(2L, 3L))
        assertEquals(0, LivingCostEngine.percentTenths(10L, 0L))
    }

    @Test
    fun previousPeriodInsufficientCoverage_disablesComparisonAndMisleadingDeltaInsights() {
        val txs = mutableListOf<TransactionEntity>()
        var id = 1L
        // 本期 90 天全覆盖
        for (offset in -89L..0L) {
            txs.add(tx(id++, today.plusDays(offset), 2L, 4_000L, "本期餐饮"))
        }
        // 上期仅覆盖末尾 20 天（在 90 天窗口中覆盖率不足 50%），若不拦截会算出虚假大幅上涨
        for (offset in -109L..-90L) {
            txs.add(tx(id++, today.plusDays(offset), 2L, 4_000L, "上期稀疏记录"))
        }
        val report = LivingCostEngine.analyze(
            LivingCostInput(
                transactions = txs,
                subscriptions = emptyList(),
                linkedSubscriptionTxIds = emptySet(),
                categories = categories,
                categoryProfiles = emptyMap(),
                txTags = emptyMap(),
                includeAllOneOff = false,
                period = LivingCostPeriod.LAST_90_DAYS,
                anchorToday = today,
                zoneId = zone
            )
        )
        assertFalse(report.hasPrevComparison)
        assertNull(report.deltaDailyMinor)
        assertNull(report.deltaPctTenths)
        assertTrue(report.insights.none { it.id == "delta" })
    }
}
