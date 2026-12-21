package com.foldledger.app.core.data.annual

import androidx.compose.runtime.Immutable
import java.time.LocalDate

internal enum class AnnualSampleTier {
    EMPTY,
    SPARSE,
    SUFFICIENT
}

internal enum class AnnualConcentrationKind(val label: String) {
    FOCUSED("高度聚焦"),
    BALANCED("均衡舒展"),
    EXPLORATORY("广谱探索")
}

internal enum class AnnualTimeSlot(val label: String, val rangeLabel: String) {
    MORNING("晨间唤醒", "05:00–09:59"),
    DAYTIME("日间运转", "10:00–17:59"),
    EVENING("暮色生活", "18:00–22:29"),
    LATE_NIGHT("深夜微光", "22:30–04:59")
}

@Immutable
internal data class AnnualCategorySlice(
    val categoryId: Long,
    val name: String,
    val iconKey: String,
    val netMinor: Long,
    val txCount: Int,
    val amountShare: Float,
    val countShare: Float
)

@Immutable
internal data class AnnualFrequentItem(
    val title: String,
    val iconKey: String,
    val count: Int,
    val totalMinor: Long,
    val categoryName: String
)

@Immutable
internal data class AnnualDomainAffinity(
    val netMinor: Long,
    val txCount: Int,
    val amountShare: Float,
    val activeMonths: Int,
    val representativeIconKey: String,
    val highlightLabel: String? = null
)

@Immutable
internal data class AnnualYoYShift(
    val previousYear: Int,
    val previousNetExpenseMinor: Long,
    val deltaPercent: Int,
    val risingCategoryName: String?,
    val risingShareDeltaPts: Int,
    val coolingCategoryName: String?,
    val coolingShareDeltaPts: Int
)

@Immutable
internal data class AnnualSemanticProfile(
    val year: Int,
    val sampleTier: AnnualSampleTier,
    val elapsedDays: Int,
    val activeDays: Int,
    val quietDays: Int,
    val longestStreakDays: Int,
    val expenseTxCount: Int,
    val totalNetExpenseMinor: Long,
    val totalIncomeMinor: Long,
    val totalRefundMinor: Long,
    val refundTxCount: Int,
    val dailyAverageMinor: Long,
    val medianTxMinor: Long,
    val maxSingleTxMinor: Long,
    val maxSingleTxLabel: String?,
    val maxSingleTxDate: LocalDate?,
    val peakMonth: Int?,
    val peakMonthMinor: Long,
    val hhi: Float,
    val top1Share: Float,
    val top3Share: Float,
    val distinctPrimaryCategories: Int,
    val concentrationKind: AnnualConcentrationKind,
    val topByAmount: List<AnnualCategorySlice>,
    val topByFrequency: AnnualCategorySlice?,
    val amountVsFreqDiverged: Boolean,
    val frequentItems: List<AnnualFrequentItem>,
    val top3TxShare: Float,
    val microTxCountRatio: Float,
    val timedTxCount: Int,
    val dominantTimeSlot: AnnualTimeSlot?,
    val timeSlotShares: Map<AnnualTimeSlot, Float>,
    val weekendAmountShare: Float,
    val coffeeTeaCount: Int,
    val homeGroceryCount: Int,
    val diningTotalCount: Int,
    val lateNightDiningCount: Int,
    val techAffinity: AnnualDomainAffinity,
    val aiToolCount: Int,
    val aiRepresentativeIconKey: String,
    val petAffinity: AnnualDomainAffinity,
    val travelCount: Int,
    val travelShare: Float,
    val commuteCount: Int,
    val hobbyAffinity: AnnualDomainAffinity,
    val subscriptionPaidCount: Int,
    val distinctSubscriptionCount: Int,
    val subscriptionPaidMinor: Long,
    val subscriptionRepresentativeIcon: String,
    val trackedLifecycleItems: Int,
    val yoyShift: AnnualYoYShift?,
    val personaHeadline: String,
    val editorialQuote: String,
    val rhythmSummary: String,
    val monthlyCounts: List<Int> = emptyList(),
    val slotCounts: Map<AnnualTimeSlot, Int> = emptyMap(),
    val weekendCount: Int = 0,
    val frequentBrands: List<Pair<String, Int>> = emptyList()
)

internal enum class AnnualTagGroup(val displayTitle: String) {
    FLAVOR("饮食与风味"),
    DIGITAL("科技与数字"),
    PET("毛孩子陪伴"),
    MOBILITY("空间与出行"),
    TEMPORAL("时间与节律"),
    STRUCTURE("消费哲学"),
    CRAFT("兴趣与持有")
}

internal enum class AnnualStickerTone {
    GOLD,
    OBSIDIAN,
    MINT,
    SKY,
    CORAL,
    VIOLET
}

@Immutable
internal data class AnnualPersonaTag(
    val id: String,
    val title: String,
    val badgeCode: String,
    val group: AnnualTagGroup,
    val iconKey: String,
    val tone: AnnualStickerTone,
    val priority: Int,
    val confidence: Int,
    val reasonTitle: String,
    val reasonDetail: String,
    val metricBadge: String
)

@Immutable
internal data class AnnualTagEvaluation(
    val eligibleTags: List<AnnualPersonaTag>,
    val defaultSelectedIds: List<String>
) {
    companion object {
        const val MAX_SELECTED_TAGS = 5
    }
}

internal enum class AnnualPosterTemplate(val title: String, val subtitle: String) {
    EDITORIAL("年刊画报", "编辑式数字与月度节律"),
    PERSONA("消费画像", "3D 星群与四维生活光谱"),
    STICKERS("贴纸手账", "个性徽章贴纸与票根印记"),
    MINIMAL_ZEN("极简画廊", "留白排版与雕塑感主数字"),
    BENTO_GRID("便当方格", "模块化色块与高对比数据卡"),
    RECEIPT_TAPE("复古小票", "锯齿票据与逐项账单印记")
}

internal enum class AnnualPosterThemeMode(val title: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色纸感"),
    DARK("曜石深色")
}

internal enum class AnnualDecorStyle(val title: String) {
    MINIMAL("克制标尺"),
    LIVELY("灵动星芒")
}

internal enum class AnnualPosterDataBlock(val title: String) {
    MONTHLY_RHYTHM("月度消费趋势"),
    TOP_CATEGORIES("代表消费流向"),
    HIGH_FREQ_ITEMS("高频消费印记"),
    KEY_MILESTONES("年度关键里程碑"),
    EDITORIAL_QUOTE("年度个性语录")
}

@Immutable
internal data class AnnualPosterConfig(
    val template: AnnualPosterTemplate = AnnualPosterTemplate.EDITORIAL,
    val themeMode: AnnualPosterThemeMode = AnnualPosterThemeMode.SYSTEM,
    val selectedTagIds: List<String> = emptyList(),
    val enabledBlocks: Set<AnnualPosterDataBlock> = setOf(
        AnnualPosterDataBlock.MONTHLY_RHYTHM,
        AnnualPosterDataBlock.TOP_CATEGORIES,
        AnnualPosterDataBlock.KEY_MILESTONES,
        AnnualPosterDataBlock.EDITORIAL_QUOTE
    ),
    val hideSensitiveAmounts: Boolean = false,
    val decorStyle: AnnualDecorStyle = AnnualDecorStyle.LIVELY
)
