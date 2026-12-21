package com.foldledger.app.core.data

import com.foldledger.app.core.model.TransactionType

/**
 * 个人分类迁移模板中的二级分类定义。
 */
data class PersonalSubTemplate(
    val name: String,
    val iconKey: String,
    val sortOrder: Int,
    val needsNameVerification: Boolean = false
)

/**
 * 个人分类迁移模板中的一级分类定义。
 */
data class PersonalPrimaryTemplate(
    val type: TransactionType,
    val name: String,
    val iconKey: String,
    val sortOrder: Int,
    val subCategories: List<PersonalSubTemplate> = emptyList()
)

/**
 * 待补充专属 3D 图标声明（当前使用 316 现有图库最贴近语义图标占位）。
 */
data class PendingCustomIconWish(
    val categoryName: String,
    val placeholderIconKey: String,
    val note: String
)

/**
 * 应用个人分类模板后的幂等导入汇总结果。
 */
data class PersonalTemplateImportResult(
    val createdPrimaries: Int,
    val reusedPrimaries: Int,
    val createdSubs: Int,
    val reusedSubs: Int,
    val totalTemplatePrimaries: Int,
    val totalTemplateSubs: Int
)

/**
 * 基于用户真实「小黑记账」分类体系梳理的可选个人迁移模板：
 * - 支出：14 个一级分类、71 个二级分类
 * - 收入：10 个一级分类、4 个二级分类
 * - 严格保留原始名称、父子归属、收支类型及排列顺序
 * - 作为用户可选模板，不覆盖 FoldLedger 默认首次启动通用分类
 */
object PersonalCategoryTemplateCatalog {

    val xiaoheiPersonalTemplate: List<PersonalPrimaryTemplate> = listOf(
        // ==================== 支出分类（14 个一级，71 个二级） ====================
        PersonalPrimaryTemplate(
            type = TransactionType.EXPENSE,
            name = "餐饮",
            iconKey = "dining",
            sortOrder = 1,
            subCategories = listOf(
                PersonalSubTemplate("快餐", "lunch_box", 1),
                PersonalSubTemplate("聚餐", "group_meal", 2),
                PersonalSubTemplate("水果", "fruit", 3),
                PersonalSubTemplate("买菜", "grocery", 4),
                PersonalSubTemplate("零食", "snack", 5),
                PersonalSubTemplate("饮料", "drink", 6),
                PersonalSubTemplate("咖啡", "coffee", 7),
                PersonalSubTemplate("奶茶", "milk_tea", 8),
                PersonalSubTemplate("甜点", "cake", 9)
            )
        ),
        PersonalPrimaryTemplate(
            type = TransactionType.EXPENSE,
            name = "汽车",
            iconKey = "a10",
            sortOrder = 2,
            subCategories = listOf(
                PersonalSubTemplate("车车", "a10_accessories", 1),
                PersonalSubTemplate("保费", "a10_insurance", 2),
                PersonalSubTemplate("充电", "a10_charging", 3),
                PersonalSubTemplate("保养", "a10_service", 4),
                PersonalSubTemplate("洗车", "a10_wash", 5),
                PersonalSubTemplate("车价", "a10_purchase", 6)
            )
        ),
        PersonalPrimaryTemplate(
            type = TransactionType.EXPENSE,
            name = "交通",
            iconKey = "transport",
            sortOrder = 3,
            subCategories = listOf(
                PersonalSubTemplate("公交", "bus", 1),
                PersonalSubTemplate("汽车", "coach_bus", 2),
                PersonalSubTemplate("租车打车", "taxi", 3, needsNameVerification = true),
                PersonalSubTemplate("轨道交通", "subway", 4, needsNameVerification = true)
            )
        ),
        PersonalPrimaryTemplate(
            type = TransactionType.EXPENSE,
            name = "购物",
            iconKey = "shopping",
            sortOrder = 4,
            subCategories = listOf(
                PersonalSubTemplate("日用", "daily", 1),
                PersonalSubTemplate("美妆", "beauty", 2, needsNameVerification = true),
                PersonalSubTemplate("洗护", "toiletries", 3),
                PersonalSubTemplate("服饰", "apparel", 4),
                PersonalSubTemplate("烟酒", "tobacco_alcohol", 5),
                PersonalSubTemplate("数码", "digital", 6),
                PersonalSubTemplate("快递", "parcel", 7),
                PersonalSubTemplate("理发", "haircut", 8)
            )
        ),
        PersonalPrimaryTemplate(
            type = TransactionType.EXPENSE,
            name = "娱乐",
            iconKey = "entertainment",
            sortOrder = 5,
            subCategories = listOf(
                PersonalSubTemplate("游戏", "game", 1),
                PersonalSubTemplate("电影", "movie", 2),
                PersonalSubTemplate("运动", "sports", 3),
                PersonalSubTemplate("棋牌", "board_game", 4, needsNameVerification = true),
                PersonalSubTemplate("旅行", "beach", 5)
            )
        ),
        PersonalPrimaryTemplate(
            type = TransactionType.EXPENSE,
            name = "生活缴费",
            iconKey = "home",
            sortOrder = 6,
            subCategories = listOf(
                PersonalSubTemplate("房租", "rent", 1),
                PersonalSubTemplate("话费", "communication", 2, needsNameVerification = true),
                PersonalSubTemplate("水电煤", "utilities", 3),
                PersonalSubTemplate("通讯", "messaging", 4),
                PersonalSubTemplate("物业", "property", 5, needsNameVerification = true),
                PersonalSubTemplate("家政", "housekeeping", 6, needsNameVerification = true),
                PersonalSubTemplate("维修", "home_repair", 7),
                PersonalSubTemplate("装修", "renovation", 8)
            )
        ),
        PersonalPrimaryTemplate(
            type = TransactionType.EXPENSE,
            name = "Agent",
            iconKey = "ai_agent",
            sortOrder = 7,
            subCategories = listOf(
                PersonalSubTemplate("Codex", "codex_3d", 1),
                PersonalSubTemplate("Qoder", "qoder_3d", 2),
                PersonalSubTemplate("Gemini", "gemini_3d", 3)
            )
        ),
        PersonalPrimaryTemplate(
            type = TransactionType.EXPENSE,
            name = "母婴",
            iconKey = "baby_supplies",
            sortOrder = 8,
            subCategories = listOf(
                PersonalSubTemplate("母婴食品", "baby_food", 1, needsNameVerification = true),
                PersonalSubTemplate("母婴用品", "baby_supplies", 2, needsNameVerification = true),
                PersonalSubTemplate("孕妈服务", "maternity_care", 3, needsNameVerification = true)
            )
        ),
        PersonalPrimaryTemplate(
            type = TransactionType.EXPENSE,
            name = "宠物",
            iconKey = "dog",
            sortOrder = 9,
            subCategories = listOf(
                PersonalSubTemplate("宠物食品", "pet_food", 1, needsNameVerification = true),
                PersonalSubTemplate("宠物医疗", "vet", 2, needsNameVerification = true),
                PersonalSubTemplate("宠物洗护", "pet_services", 3, needsNameVerification = true),
                PersonalSubTemplate("宠物用品", "leash", 4, needsNameVerification = true)
            )
        ),
        PersonalPrimaryTemplate(
            type = TransactionType.EXPENSE,
            name = "人情",
            iconKey = "gift",
            sortOrder = 10,
            subCategories = listOf(
                PersonalSubTemplate("生日礼物", "birthday", 1),
                PersonalSubTemplate("人情往来", "red_packet", 2, needsNameVerification = true),
                PersonalSubTemplate("孝敬", "family_support", 3, needsNameVerification = true)
            )
        ),
        PersonalPrimaryTemplate(
            type = TransactionType.EXPENSE,
            name = "学习办公",
            iconKey = "study",
            sortOrder = 11,
            subCategories = listOf(
                PersonalSubTemplate("书籍", "book", 1),
                PersonalSubTemplate("学费", "school", 2, needsNameVerification = true),
                PersonalSubTemplate("考试", "exam", 3),
                PersonalSubTemplate("培训", "course", 4, needsNameVerification = true),
                PersonalSubTemplate("办公", "printer", 5, needsNameVerification = true),
                PersonalSubTemplate("文具", "office_stationery", 6, needsNameVerification = true)
            )
        ),
        PersonalPrimaryTemplate(
            type = TransactionType.EXPENSE,
            name = "医疗",
            iconKey = "medical",
            sortOrder = 12,
            subCategories = listOf(
                PersonalSubTemplate("买药", "pharmacy", 1),
                PersonalSubTemplate("门诊", "clinic", 2),
                PersonalSubTemplate("保健", "supplements", 3, needsNameVerification = true),
                PersonalSubTemplate("住院", "surgery", 4, needsNameVerification = true)
            )
        ),
        PersonalPrimaryTemplate(
            type = TransactionType.EXPENSE,
            name = "其他支出",
            iconKey = "other",
            sortOrder = 13,
            subCategories = listOf(
                PersonalSubTemplate("投资", "fund", 1),
                PersonalSubTemplate("罚款", "tax", 2, needsNameVerification = true),
                PersonalSubTemplate("捐赠", "donation", 3, needsNameVerification = true),
                PersonalSubTemplate("报销", "reimburse", 4, needsNameVerification = true),
                PersonalSubTemplate("借出", "lend_money", 5),
                PersonalSubTemplate("手续费", "fee", 6),
                PersonalSubTemplate("保险", "insurance", 7)
            )
        ),
        PersonalPrimaryTemplate(
            type = TransactionType.EXPENSE,
            name = "家人",
            iconKey = "family",
            sortOrder = 14,
            subCategories = listOf(
                PersonalSubTemplate("家庭支出", "family", 1)
            )
        ),

        // ==================== 收入分类（10 个一级，4 个二级） ====================
        PersonalPrimaryTemplate(
            type = TransactionType.INCOME,
            name = "工资",
            iconKey = "salary",
            sortOrder = 1,
            subCategories = listOf(
                PersonalSubTemplate("关键帧", "keyframe_channel", 1)
            )
        ),
        PersonalPrimaryTemplate(
            type = TransactionType.INCOME,
            name = "顺风车",
            iconKey = "rideshare_income",
            sortOrder = 2,
            subCategories = listOf(
                PersonalSubTemplate("高德顺风车", "amap_rideshare", 1),
                PersonalSubTemplate("滴滴顺风车", "didi_rideshare", 2),
                PersonalSubTemplate("哈啰顺风", "hello_rideshare", 3)
            )
        ),
        PersonalPrimaryTemplate(TransactionType.INCOME, "兼职", "part_time", 3),
        PersonalPrimaryTemplate(TransactionType.INCOME, "二手出售", "secondhand", 4),
        PersonalPrimaryTemplate(TransactionType.INCOME, "彩票", "lottery", 5),
        PersonalPrimaryTemplate(TransactionType.INCOME, "红包", "red_packet", 6),
        PersonalPrimaryTemplate(TransactionType.INCOME, "退款", "refund", 7),
        PersonalPrimaryTemplate(TransactionType.INCOME, "理财", "finance", 8),
        PersonalPrimaryTemplate(TransactionType.INCOME, "年终奖", "bonus", 9),
        PersonalPrimaryTemplate(TransactionType.INCOME, "其他收入", "general_income", 10)
    )

    /**
     * 缺乏专属个人图元、仍使用 338 正式图库中通用语义图标替代的清单（第二轮已正式交付 Codex/Qoder/Gemini/关键帧/高德/滴滴/哈啰 7 枚专属图标）。
     */
    val pendingCustomIconWishList: List<PendingCustomIconWish> = listOf(
        PendingCustomIconWish("家庭支出", "family", "使用通用家人图标 `family` 占位")
    )

    val uncertainScreenshotLabelList: List<String> = xiaoheiPersonalTemplate.flatMap { primary ->
        primary.subCategories
            .filter { it.needsNameVerification }
            .map { "${primary.name} / ${it.name}" }
    }

    /**
     * 模板与历史清单/二轮资产覆盖表之间的待用户确认差异对照表（仅作透明展示，未经用户确认绝不自动改名）。
     */
    val pendingNameVerificationDiffs: List<CategoryNameVerificationItem> = listOf(
        CategoryNameVerificationItem(TransactionType.EXPENSE, "交通", "租车打车", null, "原截图模糊待确认（保持当前名称）"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "交通", "轨道交通", "长途交通", "覆盖审计建议「长途交通」（已配 `rail_ticket`）"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "购物", "美妆", null, "原截图模糊待确认"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "娱乐", "棋牌", null, "原截图模糊待确认"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "生活缴费", "话费", "房贷", "覆盖审计认为该位置实为「房贷」（已备 `mortgage` 图标），注意该组已有「通讯」"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "生活缴费", "物业", null, "原截图模糊待确认"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "生活缴费", "家政", null, "已补新图标 `housekeeping`，名称待确认"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "母婴", "母婴食品", null, "已补新图标 `baby_food`，名称待确认"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "母婴", "母婴用品", null, "原截图模糊待确认"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "母婴", "孕妈服务", "母婴服务", "覆盖审计建议「母婴服务」"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "宠物", "宠物食品", null, "原截图模糊待确认"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "宠物", "宠物医疗", null, "原截图模糊待确认"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "宠物", "宠物洗护", "宠物服务", "覆盖审计建议「宠物服务」（已补 `pet_services`）"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "宠物", "宠物用品", null, "原截图模糊待确认"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "人情", "人情往来", null, "原截图模糊待确认"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "人情", "孝敬", "赡养", "覆盖审计建议「赡养」"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "学习办公", "书籍", "图书", "覆盖审计建议「图书」"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "学习办公", "学费", "学校", "覆盖审计建议「学校」（已配 `school`）"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "学习办公", "培训", null, "原截图模糊待确认"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "学习办公", "办公", null, "原截图模糊待确认"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "学习办公", "文具", "投资", "覆盖审计建议「投资」（存在跨分类歧义，等待确认）"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "医疗", "保健", null, "原截图模糊待确认"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "医疗", "住院", "护理", "覆盖审计建议「护理」"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "其他支出", "投资", "还款", "覆盖审计第77行对应位置为「还款」"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "其他支出", "罚款", "丢失", "覆盖审计该组含「彩票」与「丢失」（已备 `loss` 图标），请用户确认"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "其他支出", "捐赠", null, "原截图模糊待确认"),
        CategoryNameVerificationItem(TransactionType.EXPENSE, "其他支出", "报销", null, "覆盖审计清单未列「报销」（同级另有「彩票」）")
    )
}
