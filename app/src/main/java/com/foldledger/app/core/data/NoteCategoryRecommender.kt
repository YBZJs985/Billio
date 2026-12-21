package com.foldledger.app.core.data

import android.content.Context
import androidx.compose.runtime.Immutable
import com.foldledger.app.core.database.entity.NoteUsageStatEntity
import com.foldledger.app.core.designsystem.CategoryIconCatalog
import com.foldledger.app.core.model.NoteSuggestionResolver
import com.foldledger.app.ui.designpreview.PreviewCategory
import java.util.Locale

@Immutable
data class NoteCategoryRecommendation(
    val primaryId: Long,
    val primaryName: String,
    val subCategoryName: String?,
    val subCategoryId: Long?,
    val iconKey: String,
    val confidence: Int
) {
    val displayLabel: String
        get() = if (!subCategoryName.isNullOrBlank()) "$primaryName · $subCategoryName" else primaryName
}

/**
 * 记账先写备注 -> 实时推荐最匹配的一级与二级分类。
 * 优先级：1. 用户历史备注频次记忆 (note_usage_stats) -> 2. 当前账本分类名直接/包含命中 -> 3. 本地高频消费词典与 595 图标库关键词语义桥接。
 */
object NoteCategoryRecommender {

    private val semanticTermHints: List<Pair<List<String>, List<String>>> = listOf(
        listOf("瑞幸", "星巴克", "manner", "库迪", "美式", "拿铁", "手冲", "澳白", "咖啡") to listOf("咖啡", "拿铁", "手冲", "饮品", "餐饮"),
        listOf("喜茶", "奈雪", "霸王茶姬", "茶颜", "一点点", "古茗", "蜜雪", "奶茶", "果茶", "柠檬茶") to listOf("奶茶", "茶饮", "饮品", "餐饮"),
        listOf("美团", "饿了么", "外卖", "盒饭", "快餐", "麦当劳", "肯德基", "汉堡", "披萨") to listOf("外卖", "正餐", "餐饮"),
        listOf("早餐", "包子", "豆浆", "油条", "煎饼", "三明治") to listOf("早餐", "正餐", "餐饮"),
        listOf("午餐", "午饭", "晚餐", "晚饭", "火锅", "烧烤", "烤肉", "拉面", "米粉", "聚餐") to listOf("正餐", "聚餐", "餐饮"),
        listOf("夜宵", "宵夜", "串串") to listOf("夜宵", "烧烤", "餐饮"),
        listOf("盒马", "山姆", "叮咚", "朴朴", "菜市场", "买菜", "生鲜", "蔬菜", "猪肉", "牛肉", "鸡蛋") to listOf("买菜", "蔬菜", "超市", "餐饮", "购物"),
        listOf("苹果", "草莓", "榴莲", "蓝莓", "西瓜", "水果", "果切") to listOf("水果", "零食", "买菜", "餐饮"),
        listOf("蛋糕", "面包", "烘焙", "甜品", "冰淇淋", "零食", "薯片", "坚果") to listOf("零食", "糕点", "饮品", "餐饮"),
        listOf("地铁", "公交", "交通卡", "乘车码") to listOf("地铁", "公交", "交通"),
        listOf("滴滴", "高德打车", "打车", "出租车", "网约车", "顺风车") to listOf("打车", "交通"),
        listOf("高铁", "火车票", "12306", "动车") to listOf("高铁", "旅行", "交通"),
        listOf("机票", "航班", "航空", "酒店", "民宿", "门票", "景区", "签证") to listOf("旅行", "酒店", "机票", "交通", "娱乐"),
        listOf("加油", "中石化", "中石油", "充电", "特来电", "星星充电", "停车", "洗车", "保养", "高速", "过路费") to listOf("加油", "充电", "停车", "洗车", "汽车", "交通"),
        listOf("chatgpt", "openai", "claude", "cursor", "deepseek", "kimi", "midjourney", "豆包", "即梦", "token", "api", "算力", "会员", "订阅", "icloud", "会员续费") to listOf("会员", "软件", "AI", "数码", "学习", "娱乐"),
        listOf("手机", "电脑", "耳机", "键盘", "鼠标", "充电器", "数据线", "显示器", "相机", "镜头", "显卡", "硬盘") to listOf("数码", "购物"),
        listOf("猫粮", "狗粮", "猫砂", "罐头", "猫条", "冻干", "驱虫", "宠物", "布偶", "橘猫", "柯基", "柴犬", "猫", "狗") to listOf("宠物", "猫", "狗", "日用", "购物"),
        listOf("房租", "水费", "电费", "燃气", "物业", "宽带", "话费", "流量") to listOf("房租", "水电", "物业", "宽带", "通讯", "居住"),
        listOf("纸巾", "洗衣液", "洗发水", "牙膏", "清洁", "超市", "快递", "顺丰") to listOf("日用", "洗护", "清洁", "超市", "快递", "购物"),
        listOf("电影", "演出", "演唱会", "展览", "steam", "游戏", "switch", "ps5") to listOf("电影", "演出", "游戏", "娱乐"),
        listOf("买书", "图书", "课程", "网课", "考试", "文具", "打印") to listOf("书籍", "课程", "学习"),
        listOf("健身", "游泳", "羽毛球", "网球", "篮球", "跑步", "瑜伽", "露营") to listOf("运动", "健身", "娱乐"),
        listOf("买药", "药店", "感冒", "医院", "挂号", "门诊", "体检", "牙科") to listOf("买药", "门诊", "体检", "医疗"),
        listOf("衣服", "裤子", "鞋子", "外套", "T恤", "优衣库", "护肤", "面膜", "口红", "理发") to listOf("服饰", "美容", "购物"),
        listOf("工资", "薪资", "底薪", "发薪") to listOf("工资"),
        listOf("奖金", "年终奖", "绩效", "兼职", "补贴", "报销") to listOf("奖金", "补贴", "报销", "工资"),
        listOf("理财", "利息", "分红", "基金", "收益") to listOf("理财", "利息", "分红"),
        listOf("退款", "退货", "闲鱼", "二手") to listOf("退款", "二手", "其他")
    )

    fun recommend(
        context: Context?,
        noteText: String,
        categories: List<PreviewCategory>,
        historicalStats: List<NoteUsageStatEntity> = emptyList(),
        limit: Int = 3
    ): List<NoteCategoryRecommendation> {
        val raw = noteText.trim()
        if (raw.isEmpty() || categories.isEmpty()) return emptyList()
        val normalized = NoteSuggestionResolver.normalize(raw)
        val lower = raw.lowercase(Locale.ROOT)

        val primaryById = categories.associateBy { it.id }
        val subIdToPair = HashMap<Long, Pair<PreviewCategory, String>>()
        for (cat in categories) {
            for ((subName, subId) in cat.subCategoryIds) {
                subIdToPair[subId] = cat to subName
            }
        }

        val candidates = LinkedHashMap<String, NoteCategoryRecommendation>()
        fun putCandidate(cat: PreviewCategory, subName: String?, confidence: Int) {
            val subId = subName?.let { cat.subCategoryIds[it] }
            val icon = (if (subName != null) cat.subCategoryIconKeys[subName] else null)
                ?: cat.iconKeyOverride
                ?: "shopping"
            val key = "${cat.id}:${subName.orEmpty()}"
            val existing = candidates[key]
            if (existing == null || confidence > existing.confidence) {
                candidates[key] = NoteCategoryRecommendation(
                    primaryId = cat.id,
                    primaryName = cat.name,
                    subCategoryName = subName,
                    subCategoryId = subId,
                    iconKey = icon,
                    confidence = confidence
                )
            }
        }

        // 1. 用户历史备注习惯记忆匹配（最高置信度 95~100）
        if (normalized.isNotEmpty() && historicalStats.isNotEmpty()) {
            for (stat in historicalStats) {
                val statNorm = stat.normalizedNote
                if (statNorm.isEmpty()) continue
                val matchScore = when {
                    statNorm == normalized -> 98 + (stat.useCount.coerceAtMost(5))
                    statNorm.length >= 2 && (normalized.contains(statNorm) || statNorm.contains(normalized)) ->
                        88 + (stat.useCount.coerceAtMost(4))
                    else -> 0
                }
                if (matchScore > 0) {
                    val subHit = subIdToPair[stat.categoryId]
                    if (subHit != null) {
                        putCandidate(subHit.first, subHit.second, matchScore)
                    } else {
                        primaryById[stat.categoryId]?.let { p -> putCandidate(p, null, matchScore - 2) }
                    }
                }
            }
        }

        // 2. 当前账本二级分类名 & 一级分类名直接命中（置信度 84~94）
        for (cat in categories) {
            for (sub in cat.subCategories) {
                val subL = sub.lowercase(Locale.ROOT)
                if (subL.isNotEmpty() && (lower == subL || lower.contains(subL) || (lower.length >= 2 && subL.contains(lower)))) {
                    putCandidate(cat, sub, if (lower == subL) 94 else 87)
                }
            }
            val catL = cat.name.lowercase(Locale.ROOT)
            if (catL.isNotEmpty() && (lower == catL || lower.contains(catL) || (lower.length >= 2 && catL.contains(lower)))) {
                putCandidate(cat, null, if (lower == catL) 89 else 82)
            }
        }

        // 3. 语义词典桥接当前账本真实分类（置信度 76~86）
        for ((triggers, targets) in semanticTermHints) {
            if (triggers.any { t -> lower.contains(t) }) {
                for ((rank, target) in targets.withIndex()) {
                    val tLower = target.lowercase(Locale.ROOT)
                    for (cat in categories) {
                        val matchedSub = cat.subCategories.firstOrNull {
                            it.lowercase(Locale.ROOT).contains(tLower) || tLower.contains(it.lowercase(Locale.ROOT))
                        }
                        if (matchedSub != null) {
                            putCandidate(cat, matchedSub, (86 - rank * 2).coerceAtLeast(72))
                        } else if (cat.name.lowercase(Locale.ROOT).contains(tLower) || tLower.contains(cat.name.lowercase(Locale.ROOT))) {
                            putCandidate(cat, null, (80 - rank * 2).coerceAtLeast(68))
                        }
                    }
                }
            }
        }

        // 4. 595 枚 3D 图标目录关键词反向桥接（如用户输入 V52 新增品牌/宠物品种 "布偶"、"Perplexity"、"零跑"）
        if (context != null && candidates.size < limit) {
            val iconHits = CategoryIconCatalog.recommendForName(context, raw, limit = 4)
            for ((idx, entry) in iconHits.withIndex()) {
                for (cat in categories) {
                    val subByIcon = cat.subCategories.firstOrNull { sub ->
                        cat.subCategoryIconKeys[sub] == entry.iconKey ||
                            sub.contains(entry.nameZh) || entry.nameZh.contains(sub)
                    }
                    if (subByIcon != null) {
                        putCandidate(cat, subByIcon, 84 - idx * 3)
                    } else if (cat.iconKeyOverride == entry.iconKey ||
                        cat.groupMatches(entry.groupNameZh)
                    ) {
                        putCandidate(cat, null, 75 - idx * 3)
                    }
                }
            }
        }

        return candidates.values
            .sortedByDescending { it.confidence }
            .take(limit)
    }

    private fun PreviewCategory.groupMatches(groupNameZh: String): Boolean {
        if (groupNameZh.isBlank()) return false
        return groupNameZh.contains(name) || name.contains(groupNameZh.take(2))
    }
}
