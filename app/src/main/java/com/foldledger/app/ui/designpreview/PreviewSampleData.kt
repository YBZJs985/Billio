package com.foldledger.app.ui.designpreview

import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.NoteSuggestionItem
import com.foldledger.app.core.model.NoteSuggestionResolver
import com.foldledger.app.core.model.TransactionType
import kotlinx.serialization.Serializable

/**
 * M1.1 设计探索阶段统一图标标识。
 */
enum class PreviewIconKey {
    SOUND, APPEARANCE, DATA, BELL, SHIELD, INFO, GRID,
    DINING,
    COFFEE,
    TRANSPORT,
    SHOPPING,
    DAILY,
    ENTERTAINMENT,
    HOME,
    MEDICAL,
    STUDY,
    OTHER,
    SALARY,
    FINANCE,
    LEDGER,
    STATS,
    SUBSCRIPTIONS,
    SETTINGS,
    ADD,
    CALENDAR,
    NOTE,
    SEARCH,
    BACKSPACE,
    CHECK,
    CHEVRON_LEFT,
    CHEVRON_RIGHT,
    CHEVRON_DOWN,
    CLOSE,
    KEYBOARD_HIDE,
    INSIGHTS,
    BOOK,
    WALLET,
    BANK_CARD,
    CLOCK,
    REPEAT_CLOCK,
    REFUND,
    PRICE_TAG,
    CUBE,
    TRANSFER,
    EYE_OFF,
    LOCK,
    TRASH,
    EDIT,
    PIN,
    FILTER,
    SPARKLE,
    CHECK_CIRCLE,
    ALERT,
    ARROW_UP,
    ARROW_DOWN,
    WECHAT,
    ALIPAY
}

data class PreviewCategory(
    val id: Long,
    val name: String,
    val icon: PreviewIconKey,
    val subCategories: List<String> = emptyList(),
    val frequentNotes: List<String> = emptyList(),
    val iconKeyOverride: String? = null,
    val subCategoryIds: Map<String, Long> = emptyMap(),
    val subCategoryIconKeys: Map<String, String> = emptyMap()
)

@Serializable
data class PreviewTransaction(
    val id: Long,
    val type: TransactionType,
    val primaryCategory: String,
    val subCategory: String?,
    val icon: PreviewIconKey,
    val note: String,
    val timeText: String,
    val amountMinor: Long,
    val iconKeyOverride: String? = null,
    val primaryCategoryId: Long? = null,
    val subCategoryId: Long? = null,
    val occurredAtEpochMs: Long? = null,
    val subCategoryIconKey: String? = null,
    val isRefundCredit: Boolean = false,
    val includeInTotals: Boolean = true,
    val ledgerId: Long? = null,
    val ledgerName: String? = null,
    val assetId: Long? = null,
    val assetName: String? = null,
    val netMinor: Long? = null,
    val merchant: String? = null,
    val displayIcon: com.foldledger.app.core.data.DisplayIcon? = null,
    val iconLocked: Boolean = false
)

@Serializable
data class PreviewDayGroup(
    val dateLabel: String,
    val weekdayLabel: String,
    val dayExpenseMinor: Long,
    val dayIncomeMinor: Long,
    val items: List<PreviewTransaction>,
    val dateKey: String = "",
    val dayRefundMinor: Long = 0L,
    val dayNetExpense: Long? = null
)

@Serializable
data class PreviewEntryDraft(
    val type: TransactionType,
    val amountDisplay: String,
    val expressionHint: String?,
    val dateLabel: String,
    val selectedPrimaryId: Long,
    val selectedSubCategory: String?,
    val noteText: String,
    val selectedSubCategoryId: Long? = null,
    val occurredAtEpochMs: Long? = null,
    val editingTransactionId: Long? = null,
    val pendingOperandReset: Boolean = false,
    val ledgerId: Long? = null,
    val assetId: Long? = null,
    val merchant: String? = null,
    val originalNote: String? = null,
    val originalIcon: com.foldledger.app.core.data.DisplayIcon? = null,
    val originalLocked: Boolean = false,
    val iconChoice: com.foldledger.app.core.data.IconChoice? = null,
    val transfer: Boolean = false,
    val transferFrom: Long? = null,
    val transferTo: Long? = null,
    val transferFee: String = "",
    val claim: Boolean = false,
    val claimProject: Long? = null,
    val claimCategory: Long? = null,
    val claimReceipt: String = "NONE",
    val claimNote: String = ""
)

/**
 * 三套视觉方案 100% 共享的模拟数据，确保横向对比客观一致。
 * 所有金额以 Long 最小货币单位（分）存储，展示层通过 MoneyFormatter 格式化。
 */
object PreviewSampleData {
    const val YEAR = 2026
    const val MONTH = 12
    const val MONTH_LABEL_CN = "2026年12月"
    const val MONTH_LABEL_NUMERIC = "2026.12"

    const val MONTHLY_EXPENSE_MINOR = 428650L
    const val MONTHLY_INCOME_MINOR = 1860000L
    const val MONTHLY_BALANCE_MINOR = MONTHLY_INCOME_MINOR - MONTHLY_EXPENSE_MINOR

    fun formatAmount(amountMinor: Long, includeSymbol: Boolean = false): String {
        return MoneyFormatter.formatDisplay(amountMinor, includeSymbol)
    }

    val expenseCategories: List<PreviewCategory> = listOf(
        PreviewCategory(
            id = 1L,
            name = "餐饮",
            icon = PreviewIconKey.DINING,
            subCategories = listOf("咖啡", "外卖", "正餐", "饮品", "零食", "买菜"),
            frequentNotes = listOf("手冲咖啡", "冰美式", "工作午餐", "便利店", "轻食外卖", "晚餐聚餐")
        ),
        PreviewCategory(
            id = 2L,
            name = "交通",
            icon = PreviewIconKey.TRANSPORT,
            subCategories = listOf("地铁", "打车", "停车", "加油", "高铁"),
            frequentNotes = listOf("通勤地铁", "滴滴打车", "地下车库")
        ),
        PreviewCategory(
            id = 3L,
            name = "购物",
            icon = PreviewIconKey.SHOPPING,
            subCategories = listOf("服饰", "数码", "家居", "护肤"),
            frequentNotes = listOf("日用补货", "数码配件")
        ),
        PreviewCategory(
            id = 4L,
            name = "日用",
            icon = PreviewIconKey.DAILY,
            subCategories = listOf("超市", "洗护", "清洁", "快递"),
            frequentNotes = listOf("盒马采购", "山姆补货")
        ),
        PreviewCategory(
            id = 5L,
            name = "居住",
            icon = PreviewIconKey.HOME,
            subCategories = listOf("房租", "水电", "物业", "宽带"),
            frequentNotes = listOf("12月电费", "物业费")
        ),
        PreviewCategory(
            id = 6L,
            name = "娱乐",
            icon = PreviewIconKey.ENTERTAINMENT,
            subCategories = listOf("电影", "演出", "会员", "游戏"),
            frequentNotes = listOf("周末观影", "音乐会员")
        ),
        PreviewCategory(
            id = 7L,
            name = "医疗",
            icon = PreviewIconKey.MEDICAL,
            subCategories = listOf("买药", "门诊", "体检"),
            frequentNotes = listOf("药店购药")
        ),
        PreviewCategory(
            id = 8L,
            name = "学习",
            icon = PreviewIconKey.STUDY,
            subCategories = listOf("书籍", "课程", "软件"),
            frequentNotes = listOf("专业书籍", "云同步订阅")
        ),
        PreviewCategory(
            id = 9L,
            name = "饮品",
            icon = PreviewIconKey.COFFEE,
            subCategories = listOf("手冲", "拿铁", "茶饮", "气泡水"),
            frequentNotes = listOf("热美式", "乌龙鲜奶茶")
        ),
        PreviewCategory(
            id = 10L,
            name = "其他",
            icon = PreviewIconKey.OTHER,
            subCategories = listOf("人情", "维修", "临时"),
            frequentNotes = listOf("备用零花")
        )
    )

    val incomeCategories: List<PreviewCategory> = listOf(
        PreviewCategory(
            id = 101L,
            name = "工资",
            icon = PreviewIconKey.SALARY,
            subCategories = listOf("月薪", "奖金", "补贴"),
            frequentNotes = listOf("月度薪资", "季度绩效")
        ),
        PreviewCategory(
            id = 102L,
            name = "理财",
            icon = PreviewIconKey.FINANCE,
            subCategories = listOf("基金", "利息", "分红"),
            frequentNotes = listOf("货币基金收益")
        ),
        PreviewCategory(
            id = 103L,
            name = "其他",
            icon = PreviewIconKey.OTHER,
            subCategories = listOf("报销", "退款", "二手"),
            frequentNotes = listOf("差旅报销", "闲置转手")
        )
    )

    val dayGroups: List<PreviewDayGroup> = listOf(
        PreviewDayGroup(
            dateLabel = "12月3日",
            weekdayLabel = "周四",
            dayExpenseMinor = 18450L,
            dayIncomeMinor = 0L,
            items = listOf(
                PreviewTransaction(
                    id = 1L,
                    type = TransactionType.EXPENSE,
                    primaryCategory = "餐饮",
                    subCategory = "咖啡",
                    icon = PreviewIconKey.COFFEE,
                    note = "冰美式（大杯少冰）",
                    timeText = "09:18",
                    amountMinor = 3200L
                ),
                PreviewTransaction(
                    id = 2L,
                    type = TransactionType.EXPENSE,
                    primaryCategory = "交通",
                    subCategory = "地铁",
                    icon = PreviewIconKey.TRANSPORT,
                    note = "早高峰通勤",
                    timeText = "08:42",
                    amountMinor = 600L
                ),
                PreviewTransaction(
                    id = 3L,
                    type = TransactionType.EXPENSE,
                    primaryCategory = "餐饮",
                    subCategory = "正餐",
                    icon = PreviewIconKey.DINING,
                    note = "日式定食午餐",
                    timeText = "12:35",
                    amountMinor = 5850L
                ),
                PreviewTransaction(
                    id = 4L,
                    type = TransactionType.EXPENSE,
                    primaryCategory = "购物",
                    subCategory = "数码",
                    icon = PreviewIconKey.SHOPPING,
                    note = "Type-C 编织快充线",
                    timeText = "15:20",
                    amountMinor = 8800L
                )
            )
        ),
        PreviewDayGroup(
            dateLabel = "12月2日",
            weekdayLabel = "周三",
            dayExpenseMinor = 29600L,
            dayIncomeMinor = 1860000L,
            items = listOf(
                PreviewTransaction(
                    id = 5L,
                    type = TransactionType.INCOME,
                    primaryCategory = "工资",
                    subCategory = null,
                    icon = PreviewIconKey.SALARY,
                    note = "11月薪资入账",
                    timeText = "10:00",
                    amountMinor = 1860000L
                ),
                PreviewTransaction(
                    id = 6L,
                    type = TransactionType.EXPENSE,
                    primaryCategory = "日用",
                    subCategory = "超市",
                    icon = PreviewIconKey.DAILY,
                    note = "盒马生鲜补货",
                    timeText = "19:15",
                    amountMinor = 16800L
                ),
                PreviewTransaction(
                    id = 7L,
                    type = TransactionType.EXPENSE,
                    primaryCategory = "娱乐",
                    subCategory = "电影",
                    icon = PreviewIconKey.ENTERTAINMENT,
                    note = "IMAX 晚场双人票",
                    timeText = "20:30",
                    amountMinor = 12800L
                )
            )
        ),
        PreviewDayGroup(
            dateLabel = "12月1日",
            weekdayLabel = "周二",
            dayExpenseMinor = 24500L,
            dayIncomeMinor = 0L,
            items = listOf(
                PreviewTransaction(
                    id = 8L,
                    type = TransactionType.EXPENSE,
                    primaryCategory = "居住",
                    subCategory = "水电",
                    icon = PreviewIconKey.HOME,
                    note = "11月居民电费",
                    timeText = "11:05",
                    amountMinor = 24500L
                )
            )
        )
    )

    val subCategoryFrequentNotes: Map<String, List<NoteSuggestionItem>> = mapOf(
        "咖啡" to listOf(
            NoteSuggestionItem("手冲咖啡", 18, true),
            NoteSuggestionItem("冰美式", 15, true),
            NoteSuggestionItem("燕麦拿铁", 11, true),
            NoteSuggestionItem("澳白咖啡", 7, true)
        ),
        "外卖" to listOf(
            NoteSuggestionItem("轻食外卖", 16, true),
            NoteSuggestionItem("工作午餐", 13, true),
            NoteSuggestionItem("午间快餐", 8, true)
        ),
        "正餐" to listOf(
            NoteSuggestionItem("日式定食", 14, true),
            NoteSuggestionItem("晚餐聚餐", 12, true),
            NoteSuggestionItem("牛肉面", 7, true)
        ),
        "饮品" to listOf(
            NoteSuggestionItem("乌龙鲜奶茶", 12, true),
            NoteSuggestionItem("柠檬气泡水", 9, true)
        ),
        "零食" to listOf(
            NoteSuggestionItem("便利店零食", 11, true),
            NoteSuggestionItem("坚果礼盒", 6, true)
        ),
        "买菜" to listOf(
            NoteSuggestionItem("盒马买菜", 13, true),
            NoteSuggestionItem("生鲜蔬果", 9, true)
        ),
        "地铁" to listOf(
            NoteSuggestionItem("早高峰通勤", 22, true),
            NoteSuggestionItem("晚高峰地铁", 18, true)
        ),
        "打车" to listOf(
            NoteSuggestionItem("滴滴打车", 14, true),
            NoteSuggestionItem("加班专车", 8, true)
        ),
        "数码" to listOf(
            NoteSuggestionItem("Type-C 快充线", 9, true),
            NoteSuggestionItem("数码配件", 7, true)
        ),
        "超市" to listOf(
            NoteSuggestionItem("盒马生鲜补货", 14, true),
            NoteSuggestionItem("山姆日用采购", 10, true)
        ),
        "电影" to listOf(
            NoteSuggestionItem("IMAX 晚场双人票", 8, true),
            NoteSuggestionItem("周末观影", 6, true)
        )
    )

    fun resolveFrequentNotes(
        category: PreviewCategory,
        selectedSubCategory: String?,
        limit: Int = 8
    ): List<String> {
        val subItems = selectedSubCategory?.let { subCategoryFrequentNotes[it] }.orEmpty()
        val primaryItems = category.frequentNotes.mapIndexed { index, text ->
            NoteSuggestionItem(
                text = text,
                frequency = (category.frequentNotes.size - index).coerceAtLeast(1),
                fromSubCategory = false
            )
        }
        return NoteSuggestionResolver.resolve(
            subCategorySuggestions = subItems,
            primaryCategorySuggestions = primaryItems,
            limit = limit
        ).map { it.text }
    }

    val defaultDraft = PreviewEntryDraft(
        type = TransactionType.EXPENSE,
        amountDisplay = "38.50",
        expressionHint = null,
        dateLabel = "今天 12/03",
        selectedPrimaryId = 1L,
        selectedSubCategory = "咖啡",
        noteText = "手冲咖啡"
    )

    val draftWithoutSubCategory = PreviewEntryDraft(
        type = TransactionType.EXPENSE,
        amountDisplay = "58.50",
        expressionHint = "32 + 26.5",
        dateLabel = "今天 12/03",
        selectedPrimaryId = 1L,
        selectedSubCategory = null,
        noteText = "工作午餐"
    )
}
