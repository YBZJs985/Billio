package com.foldledger.app.core.data.annual

import com.foldledger.app.core.model.MoneyFormatter
import java.util.Locale

internal object AnnualDomainRules {

    private val aiKeywords = setOf(
        "chatgpt", "openai", "claude", "anthropic", "cursor", "copilot", "windsurf", "deepseek",
        "midjourney", "suno", "runway", "perplexity", "grok", "kimi", "豆包", "即梦", "通义", "千问",
        "智谱", "可灵", "海螺", "星火", "元宝", "openrouter", "silicon", "硅基", "ollama", "trae",
        "v0", "lovable", "replit", "antigravity", "flux", "comfyui", "算力", "token", "大模型"
    )

    private val techIcons = setOf(
        "digital", "phone", "smartphone", "laptop", "computer", "tablet", "camera", "headphone",
        "earbuds", "keyboard", "mouse", "monitor", "watch", "smartwatch", "console", "router",
        "drone", "charger", "hard_drive", "gpu", "chip", "electronics"
    )
    private val techKeywords = setOf(
        "数码", "电子", "电脑", "手机", "平板", "相机", "镜头", "耳机", "键盘", "鼠标", "显示器",
        "显卡", "内存", "硬盘", "充电", "数据线", "路由器", "主机", "apple", "macbook", "iphone",
        "ipad", "airpods", "sony", "小米", "华为", "大疆", "switch", "ps5", "steamdeck"
    )

    private val petIcons = setOf(
        "pet", "cat", "dog", "orange_tabby", "ragdoll", "british_shorthair", "american_shorthair",
        "siamese", "maine_coon", "mackerel_tabby", "calico", "cow_cat", "sphynx", "corgi",
        "golden_retriever", "shiba_inu", "samoyed", "husky", "border_collie", "toy_poodle",
        "bichon_frise", "labrador", "pomeranian", "rabbit", "hamster", "chinchilla", "guinea_pig",
        "parrot", "turtle", "goldfish", "hedgehog", "gecko", "pet_food", "cat_food", "dog_food"
    )
    private val petKeywords = setOf(
        "宠物", "猫", "狗", "犬", "布偶", "英短", "美短", "橘猫", "暹罗", "缅因", "狸花", "三花",
        "柯基", "柴犬", "金毛", "萨摩", "边牧", "泰迪", "比熊", "猫粮", "狗粮", "猫砂", "冻干",
        "罐头", "猫条", "驱虫", "绝育", "疫苗", "宠物医院", "洗护", "兔", "仓鼠", "龙猫", "鹦鹉"
    )

    private val coffeeTeaIcons = setOf("coffee", "milk_tea", "tea", "bubble_tea", "latte", "drink", "beverage")
    private val coffeeTeaKeywords = setOf(
        "咖啡", "拿铁", "美式", "手冲", "浓缩", "澳白", "星巴克", "瑞幸", "manner", "m stand",
        "库迪", "幸运咖", "peets", "arabica", "奶茶", "果茶", "喜茶", "奈雪", "霸王茶姬",
        "茶颜", "一点点", "古茗", "蜜雪", "茶百道", "柠檬茶"
    )

    private val groceryIcons = setOf(
        "vegetable", "vegetables", "fruit", "grocery", "supermarket", "meat", "seafood", "egg", "bread",
        "cooking", "kitchen", "ingredients", "fresh"
    )
    private val groceryKeywords = setOf(
        "买菜", "生鲜", "菜市场", "超市", "盒马", "山姆", "叮咚", "朴朴", "小象超市", "水果",
        "蔬菜", "猪肉", "牛肉", "鸡胸", "鸡蛋", "牛奶", "食材", "调料", "做饭", "下厨"
    )

    private val diningIcons = setOf(
        "food", "dining", "meal", "takeout", "restaurant", "breakfast", "lunch_box", "late_night", "snack",
        "noodles", "ramen", "hot_pot", "grilled_skewer", "pizza", "burger", "sushi", "pastry", "cake", "ice_cream"
    ) + coffeeTeaIcons + groceryIcons
    private val diningKeywords = setOf(
        "餐饮", "吃饭", "早餐", "午餐", "晚餐", "外卖", "美团", "饿了么", "火锅", "烧烤", "烤肉",
        "拉面", "米粉", "快餐", "麦当劳", "肯德基", "聚餐", "夜宵", "宵夜", "甜品", "蛋糕", "烘焙"
    ) + coffeeTeaKeywords + groceryKeywords

    private val travelIcons = setOf("airplane", "flight", "hotel", "luggage", "train", "high_speed_rail", "travel", "beach", "mountain")
    private val travelKeywords = setOf(
        "机票", "航班", "航空", "高铁", "火车票", "12306", "酒店", "民宿", "客栈", "度假",
        "旅行", "旅游", "门票", "景区", "签证", "租车", "携程", "飞猪", "去哪儿", "airbnb"
    )

    private val commuteIcons = setOf("transport", "subway", "bus", "taxi", "car", "fuel", "gas", "parking", "ev_charge", "bicycle")
    private val commuteKeywords = setOf(
        "地铁", "公交", "打车", "滴滴", "高德打车", "出租车", "单车", "哈啰", "加油", "充电",
        "停车", "过路费", "etc", "通勤", "车费"
    )

    private val hobbyIcons = setOf(
        "book", "movie", "game", "music", "fitness", "gym", "sport", "art", "palette",
        "camping", "concert", "ticket", "toy", "vinyl", "photography"
    )
    private val hobbyKeywords = setOf(
        "图书", "买书", "阅读", "电影", "演出", "话剧", "演唱会", "音乐节", "展览", "博物馆",
        "游戏", "steam", "任天堂", "索尼", "健身", "游泳", "羽毛球", "网球", "瑜伽", "露营",
        "徒步", "手作", "胶片", "盲盒", "手办", "黑胶", "乐器"
    )

    private fun textBlob(primaryName: String, subName: String?, note: String, merchant: String?): String =
        buildString {
            append(primaryName.lowercase(Locale.ROOT)).append(' ')
            if (!subName.isNullOrBlank()) append(subName.lowercase(Locale.ROOT)).append(' ')
            if (note.isNotBlank()) append(note.lowercase(Locale.ROOT)).append(' ')
            if (!merchant.isNullOrBlank()) append(merchant.lowercase(Locale.ROOT))
        }

    fun isAiRelated(iconKey: String, primaryName: String, subName: String?, note: String, merchant: String?): Boolean {
        val icon = iconKey.lowercase(Locale.ROOT)
        if (icon.startsWith("ai_")) return true
        val blob = textBlob(primaryName, subName, note, merchant)
        return aiKeywords.any { blob.contains(it) }
    }

    fun isTechRelated(iconKey: String, primaryName: String, subName: String?, note: String, merchant: String?): Boolean {
        val icon = iconKey.lowercase(Locale.ROOT)
        if (icon in techIcons || icon.startsWith("ai_") || icon.startsWith("device_")) return true
        val blob = textBlob(primaryName, subName, note, merchant)
        return techKeywords.any { blob.contains(it) } || aiKeywords.any { blob.contains(it) }
    }

    fun isPetRelated(iconKey: String, primaryName: String, subName: String?, note: String, merchant: String?): Boolean {
        val icon = iconKey.lowercase(Locale.ROOT)
        if (icon in petIcons) return true
        val blob = textBlob(primaryName, subName, note, merchant)
        return petKeywords.any { blob.contains(it) }
    }

    fun isCoffeeTea(iconKey: String, primaryName: String, subName: String?, note: String, merchant: String?): Boolean {
        val icon = iconKey.lowercase(Locale.ROOT)
        if (icon in coffeeTeaIcons) return true
        val blob = textBlob(primaryName, subName, note, merchant)
        return coffeeTeaKeywords.any { blob.contains(it) }
    }

    fun isHomeGrocery(iconKey: String, primaryName: String, subName: String?, note: String, merchant: String?): Boolean {
        val icon = iconKey.lowercase(Locale.ROOT)
        if (icon in groceryIcons) return true
        val blob = textBlob(primaryName, subName, note, merchant)
        return groceryKeywords.any { blob.contains(it) }
    }

    fun isDining(iconKey: String, primaryName: String, subName: String?, note: String, merchant: String?): Boolean {
        val icon = iconKey.lowercase(Locale.ROOT)
        if (icon in diningIcons) return true
        val blob = textBlob(primaryName, subName, note, merchant)
        return diningKeywords.any { blob.contains(it) }
    }

    fun isTravel(iconKey: String, primaryName: String, subName: String?, note: String, merchant: String?): Boolean {
        val icon = iconKey.lowercase(Locale.ROOT)
        if (icon in travelIcons) return true
        val blob = textBlob(primaryName, subName, note, merchant)
        return travelKeywords.any { blob.contains(it) }
    }

    fun isCommute(iconKey: String, primaryName: String, subName: String?, note: String, merchant: String?): Boolean {
        val icon = iconKey.lowercase(Locale.ROOT)
        if (icon in commuteIcons && !isTravel(iconKey, primaryName, subName, note, merchant)) return true
        val blob = textBlob(primaryName, subName, note, merchant)
        return commuteKeywords.any { blob.contains(it) }
    }

    fun isHobby(iconKey: String, primaryName: String, subName: String?, note: String, merchant: String?): Boolean {
        val icon = iconKey.lowercase(Locale.ROOT)
        if (icon in hobbyIcons) return true
        val blob = textBlob(primaryName, subName, note, merchant)
        return hobbyKeywords.any { blob.contains(it) }
    }

    fun buildNarrative(
        year: Int,
        tier: AnnualSampleTier,
        txCount: Int,
        activeDays: Int,
        quietDays: Int,
        topAmountCat: AnnualCategorySlice?,
        topFreqCat: AnnualCategorySlice?,
        diverged: Boolean,
        petCount: Int,
        aiCount: Int,
        coffeeCount: Int,
        microRatio: Float,
        top3TxShare: Float,
        dailyMinor: Long
    ): Triple<String, String, String> {
        if (tier == AnnualSampleTier.EMPTY) {
            return Triple(
                "$year 留白之卷",
                "这一页尚未落笔，生活本身已足够丰盈。",
                "尚无计入统计的年度消费记录"
            )
        }
        if (tier == AnnualSampleTier.SPARSE) {
            val catHint = topAmountCat?.name?.let { "主要落在「$it」" } ?: "刚刚开启记录"
            return Triple(
                "轻简初章 · $txCount 笔刻度",
                "每一本值得翻阅的生活长卷，都始于最初记下的几行真实数字。",
                "全年记录 $txCount 笔账单，$catHint"
            )
        }
        val headline = when {
            petCount >= 8 -> "柔软陪伴与秩序日常"
            aiCount >= 4 -> "探索前沿的效率派玩家"
            diverged && topAmountCat != null && topFreqCat != null ->
                "重仓「${topAmountCat.name}」，日常交给「${topFreqCat.name}」"
            top3TxShare >= 0.46f -> "平日克制、关键处果断出手"
            microRatio >= 0.70f -> "在细碎日常里收集具体快乐"
            quietDays > activeDays -> "松弛留白、有节制的生活节奏"
            else -> "稳健运转的 $year 生活年鉴"
        }
        val quote = when {
            diverged && topAmountCat != null && topFreqCat != null ->
                "账单藏着诚实的反差：决定预算去向的是「${topAmountCat.name}」，但填满 $activeDays 个寻常日子的，是一次次「${topFreqCat.name}」。"
            petCount >= 6 ->
                "这一年的账本里，有 $petCount 次温柔的支出与毛孩子有关；被认真照料的生活，总有回响。"
            aiCount >= 3 ->
                "你在这一年为数字工具与 AI 买单 $aiCount 次，好奇心是比账面数字更珍贵的长期资产。"
            coffeeCount >= 24 ->
                "$coffeeCount 杯风味饮品串联起这一年的晴雨，好状态往往藏在这些微小的日常仪式里。"
            quietDays >= 160 ->
                "全年有 $quietDays 天未产生一笔花销；懂得给物欲留白的人，更清楚什么真正重要。"
            top3TxShare >= 0.45f ->
                "最核心的 3 笔决定承载了全年 ${(top3TxShare * 100).toInt()}% 的支出，把预算花在刀刃上是一种清醒。"
            dailyMinor in 1L..4500L ->
                "全年日均净支出 ${MoneyFormatter.formatDisplay(dailyMinor)}，轻装简行，也能把日子过得清亮。"
            else ->
                "穿过 $activeDays 个有迹可循的日子，$txCount 笔账单拼出了你独一无二的 $year 生活切片。"
        }
        val rhythm = "活跃 $activeDays 天 · 留白 $quietDays 天 · 最长连续消费"
        return Triple(headline, quote, rhythm)
    }
}
