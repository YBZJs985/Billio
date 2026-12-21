package com.foldledger.app.core.ai

import com.foldledger.app.core.database.entity.TransactionEntity

/** Phrases used for asking and aliases present in historic notes are deliberately separate. */
internal object LedgerVocabulary {
    private val meals = setOf("饭","用餐","吃饭","吃的","吃饭钱","饭钱","饭费","吃饭费用","餐费","一日三餐","伙食","伙食费","餐","顿饭","下馆子")
    private val spoken = mapOf(
        "餐饮费" to "餐饮", "餐饮类" to "餐饮", "外卖钱" to "外卖",
        "车" to "车辆","车子" to "车辆","车上" to "车辆","汽车" to "车辆","养车" to "车辆","用车" to "车辆",
        "交通费" to "交通","出行" to "交通","通勤费" to "交通","交通出行" to "交通",
        "车保养" to "保养","保养车" to "保养","汽车保养" to "保养","车子保养" to "保养",
        "打车费" to "打车","停车费" to "停车","油钱" to "加油","油费" to "加油",
        "衣服" to "服饰","衣物" to "服饰","衣着" to "服饰","日用品" to "日用",
        "看病" to "医疗","医药费" to "医疗","住房" to "居住","租房" to "房租",
        "教育" to "学习","工资收入" to "工资","薪水" to "工资","薪资" to "工资"
    )
    private val brands = mapOf(
        "麦当劳" to listOf("麦当劳","麦当勞","麦当捞","麦当佬","麦记","M记","金拱门","mcdonald","麦麦"),
        "肯德基" to listOf("肯德基","肯德鸡","KFC","肯记","开封菜"),
        "瑞幸" to listOf("瑞幸","瑞幸咖啡","luckin","小蓝杯"),
        "星巴克" to listOf("星巴克","星爸爸","starbucks","sbux"),
        "拼多多" to listOf("拼多多","pdd"), "淘宝" to listOf("淘宝","tb"), "京东" to listOf("京东","jd"),
        "蜜雪冰城" to listOf("蜜雪冰城","蜜雪"),
        "袁记云饺" to listOf("袁记云饺","袁记","袁记饺子"),
        "海底捞" to listOf("海底捞","海底撈"),"便利蜂" to listOf("便利蜂","便利锋")
    )
    private val equivalents = mapOf(
        "咖啡" to listOf("咖啡","拿铁","卡布奇诺","美式咖啡","冰美式","热美式","瑞幸","星巴克","库迪","luckin","starbucks","coffee","手冲"),
        "奶茶" to listOf("奶茶","茶饮","喜茶","霸王茶姬","蜜雪","茶百道","古茗","奈雪","沪上阿姨"),
        "外卖" to listOf("外卖","饿了么","美团","京东外卖"),
        "交通" to listOf("交通","出行","通勤","打车","出租车","地铁","公交","车辆","停车","加油","滴滴","网约车","高铁"),
        "车辆" to listOf("车辆","汽车","停车","加油","保养","过路费","高速","洗车","修车","车险","油费","车位费","雨刮"),
        "保养" to listOf("车保养","保养车","汽车保养","车辆保养","保养"),
        "居家" to listOf("居家","居住","水电煤","固定支出","水费","电费","燃气","房租","宽带","话费","物业"),
        "水电" to listOf("水电","水费","电费"),"水电煤" to listOf("水电","水费","电费","燃气","煤气"),
        "电费" to listOf("电费","电力","电网"),"水费" to listOf("水费","自来水"),
        "燃气" to listOf("燃气","煤气"),"话费" to listOf("话费","通讯费","手机费"),
        "宽带" to listOf("宽带","网费"),"房租" to listOf("房租","租房","租金"),
        "物业" to listOf("物业"),"修车" to listOf("修车","汽修","汽车维修"),
        "过路费" to listOf("过路费","通行费","高速","ETC"),
        "高速" to listOf("高速","过路费","通行费","ETC"),
        "打车" to listOf("打车","滴滴","网约车","出租车","打的","叫车","快车","顺风车"),
        "地铁" to listOf("地铁","轨道交通","轻轨"),
        "公交" to listOf("公交","巴士","公共汽车"),"单车" to listOf("单车","共享自行车","骑行"),
        "加油" to listOf("加油","油费","中石油","中石化","中国石油","中国石化"),
        "停车" to listOf("停车","泊车","车位费"),
        "早餐" to listOf("早餐","早饭","早点"),"午餐" to listOf("午餐","午饭","中饭"),
        "晚餐" to listOf("晚饭","晚餐"),"夜宵" to listOf("夜宵","宵夜"),
        "电影" to listOf("电影","影城","影院","猫眼电影"),"理发" to listOf("理发","剪发","剪头发","美发"),
        "工资" to listOf("工资","薪水","薪资","月薪","发薪")
    )
    private val aliases = buildMap {
        for ((name,words) in brands) for (word in words) put(word.lowercase(),name)
        for ((name,words) in equivalents) if (name in setOf("地铁","公交","单车","停车","早餐","午餐","晚餐","夜宵","理发","工资")) {
            for (word in words) put(word,name)
        }
        putAll(spoken)
    }
    private val actions = mapOf(
        "吃" to "餐饮","吃了" to "餐饮","吃过" to "餐饮","干饭" to "餐饮","请客吃" to "餐饮","一顿饭" to "餐饮",
        "喝" to "饮品","喝的" to "饮品","喝了" to "饮品","喝过" to "饮品","饮料" to "饮品",
        "水" to "饮用水","酒" to "酒水","坐车" to "交通","通勤" to "交通","开车" to "车辆",
        "花" to "","花了" to "","买" to "","买过" to "","买了" to "","消费" to "","干嘛了" to "","干啥了" to "",
        "支出" to "","开销" to "","账单" to ""
    )
    val terms: Map<String,Slot> by lazy {
        buildMap {
            (aliases.keys + meals + equivalents.keys + special).forEach { put(it, Slot.CATEGORY) }
            brands.values.flatten().forEach { put(it.lowercase(), Slot.MERCHANT) }
            actions.keys.forEach { put(it, Slot.ACTION) }
        }
    }
    fun canonical(word: String): String = if (word in meals) "餐饮"
        else actions[word] ?: aliases[word.lowercase()] ?: word
    fun known(word: String) = word.lowercase() in aliases || word in equivalents ||
        word in setOf("耳机","手机","面包","包子","水果","地铁","午饭","晚饭","早餐","火锅","奶茶","咖啡","房租","话费","水费","电费","电影票","充电宝","豌杂面","零食","饮料","油条","饺子","牛肉面")

    private val food = Regex("餐饮|正餐|美食|餐费|用餐|早餐|午餐|晚餐|早饭|午饭|晚饭|夜宵|宵夜|快餐|外卖|聚餐|伙食|零食|吃饭|小吃|食堂")
    private val drink = Regex("饮品|饮料|咖啡|奶茶|酒水|茶饮|果汁|豆浆|可乐|矿泉水|纯净水|啤酒|拿铁|美式|瑞幸|星巴克|喜茶|蜜雪|库迪")
    private val nonMeals = Regex("买菜|水果|生鲜|烟酒")
    private val water = Regex("饮用水|矿泉水|纯净水|瓶装水|桶装水")
    private val liquor = Regex("酒水|啤酒|白酒|红酒|鸡尾酒|葡萄酒")
    private val special = setOf("餐饮","饮品","饮用水","酒水")
    fun grouped(q: Lookup) = q.term in special || q.term in brands || q.term in equivalents
    fun matcher(q: Lookup, names: Map<Long,String>): (TransactionEntity) -> Boolean {
        val terms = brands[q.term] ?: equivalents[q.term].orEmpty()
        return { row ->
            val main = names[row.primaryCategoryId].orEmpty()
            val sub = names[row.subCategoryId].orEmpty()
            val labels = "$main/$sub"
            val text = row.note+" "+row.merchant.orEmpty()
            when(q.term) {
                "餐饮" -> food.containsMatchIn(labels) && !nonMeals.containsMatchIn(sub) && !drink.containsMatchIn(sub)
                "饮品" -> drink.containsMatchIn(labels) || food.containsMatchIn(labels) && drink.containsMatchIn(text)
                "饮用水" -> water.containsMatchIn(labels+text)
                "酒水" -> liquor.containsMatchIn(labels+text)
                else -> terms.any { labels.contains(it,true) || text.contains(it,true) }
            }
        }
    }
}
