package com.foldledger.app.core.data.autoaccounting

import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.model.TransactionType

internal data class CategoryChoice(val primaryId: Long?, val childId: Long?)

/**
 * 完全本地的规则分类建议。
 *
 * 规则只依赖当前用户库中实际存在的一二级分类，不要求用户使用默认分类体系；
 * 找不到明确分类时返回空，由确认窗让用户选择。无感模式会单独回退到「其他」。
 */
internal object PaymentCategoryClassifier {
    private data class Rule(
        val keywords: List<String>,
        val primaries: List<String>,
        val children: List<String>
    )

    private fun normalize(value: String) = value.filterNot { it.isWhitespace() }.lowercase()

    // Match explicit goods/services before interpreting the marketplace name.
    private fun service(words: String, primary: String, child: String = "") =
        Rule(words.split("|"), primary.split("|"), child.split("|").filter(String::isNotEmpty))

    private val services = listOf(
        service("云空间|云服务|云存储|云盘|icloud|appleone|googleone|云备份|云会员|云同步|三星云|小米云|华为云|oppo云|vivo云|荣耀云|魅族云", "订阅|学习|生活缴费|娱乐", "云服务|软件|通讯|会员"),
        service("宽带|光纤", "居住|生活缴费", "宽带|通讯"),
        service("话费|流量包|通信费|中国移动|中国电信|中国联通|中国广电", "生活缴费|通讯|通信|日用|其他", "话费|通讯"),
        service("顺丰|寄件|邮费|快递|快运|中通速递|菜鸟裹裹|运费", "日用|购物", "快递"),
        service("买药|药品|药房|药店|大药房|药局|药业", "医疗", "买药"),
        service("演唱会|演出|音乐节|大麦网|大麦票务|大麦app|剧院|脱口秀", "娱乐", "演出"),
        service("电影票|电影院|猫眼电影|淘票票", "娱乐", "电影"),
        service("酒店|住宿|民宿|华住|汉庭|全季|亚朵|如家|宾馆", "旅行|旅游|居住|娱乐", "住宿|酒店|旅行"),
        service("机票|航班|航空", "交通|旅行", "机票|飞机"),
        service("高铁|动车票|铁路|12306|火车票", "交通", "高铁|火车"),
        service("单车|骑行|助力车", "交通", "单车|骑行"),
        service("打车|网约车|快车|顺风车|出租车|专车", "交通", "打车|租车打车"),
        service("杭州地铁|地铁|轨道交通|地铁乘车", "交通", "地铁|轨道交通"),
        service("杭州市民卡|市民卡|杭州通|杭州公交|杭州水上巴士|公交车|公交卡|公交乘车|乘车码|刷卡乘车|刷码乘车|过闸|交通卡|公共交通", "交通", "公交"),
        service("停车费|停车场", "交通", "停车"),
        service("加油站|中石化|中石油", "交通", "加油"),
        service("山姆会员店", "日用|购物", "超市|日用"),
        service("会员|连续包月|自动续费|会员续费", "娱乐|订阅", "会员"),
        service("耳机|手机壳|笔记本电脑|平板电脑|键盘|显示器|鼠标垫|鼠标|数码|充电器|数据线|相机|iphone|显卡|智能手机|手机", "购物", "数码"),
        service("衣服|服饰|外套|衬衫|运动鞋|羽绒服|连衣裙|裤子|短袖|卫衣|t恤|鞋子", "购物", "服饰"),
        service("面霜|护肤|精华液|防晒霜|面膜", "购物", "护肤|美妆"),
        service("牙刷|牙膏|电动牙刷|刷头|洗面奶|洗发水|沐浴露|护发素|洗护|漱口水|洗手液|牙线", "日用|购物", "洗护"),
        service("抽纸|卫生纸|卷纸|湿巾|洗衣液|洗洁精|清洁|纸巾|垃圾袋", "日用|购物", "清洁|日用"),
        service("书籍|图书|出版社|教材", "学习|学习办公", "书籍"),
        service("咖啡|拿铁|瑞幸|luckin|星巴克|starbucks", "饮品|餐饮", "咖啡|饮品"),
        service("奶茶|喜茶|茶饮", "饮品|餐饮", "茶饮|饮品"),
        service("外卖|饿了么|美团餐饮", "餐饮", "外卖|快餐"),
        service("零食|饼干|巧克力", "餐饮", "零食"),
        service("买菜|蔬菜|水果|鲜肉|生鲜配送", "餐饮", "买菜"),
        service("盒马|超市|便利店|山姆会员店", "日用|购物", "超市|日用"),
        service("滴滴|哈啰|曹操出行|高德打车", "交通", "打车|租车打车"),
        service("携程|飞猪|去哪儿|同程旅行|途牛", "旅行|旅游|娱乐|交通", "旅行"),
        service("美团团购|大众点评|餐厅|餐饮|肯德基|麦当劳", "餐饮", "正餐|聚餐|快餐"),
        service("大麦", "娱乐", "演出"),
        service("淘宝|天猫|京东|拼多多|闲鱼|抖音|快手|唯品会|小红书|得物|美团闪购", "购物")
    )

    private val rules = listOf(
        Rule(listOf("转账", "微信转账", "支付宝转账"), listOf("转账", "人情", "人情往来", "其他"), listOf("转账", "人情往来")),
        Rule(listOf("红包", "微信红包", "支付宝红包"), listOf("人情", "其他"), listOf("人情往来", "红包", "礼物")),
        Rule(listOf("打车", "滴滴", "高德打车", "曹操出行", "t3出行", "出租车", "网约车", "租车", "共享单车",
            "哈啰", "青桔", "地铁", "公交", "轨道交通", "杭州市民卡", "市民卡", "杭州通", "杭州地铁", "杭州公交",
            "杭州水上巴士", "乘车码", "交通卡", "铁路", "12306", "火车", "高铁", "机票", "飞机",
            "加油", "中石化", "中石油", "停车", "高速", "etc", "充电"), listOf("交通", "汽车"),
            listOf("打车", "租车打车", "轨道交通", "地铁", "公交", "加油", "停车", "高铁", "火车")),
        Rule(listOf("咖啡", "星巴克", "starbucks", "瑞幸", "luckin", "luckincoffee", "库迪", "manner", "m stand", "奶茶", "蜜雪冰城", "茶百道", "喜茶",
            "奈雪", "古茗", "霸王茶姬", "一点点", "饮品", "饮料", "果汁"), listOf("饮品", "餐饮"),
            listOf("咖啡", "拿铁", "手冲", "茶饮", "奶茶", "饮料", "饮品")),
        Rule(listOf("便利店", "超市", "生鲜", "盒马", "永辉", "沃尔玛", "大润发", "华润万家", "罗森", "全家",
            "7-11", "711", "美宜佳", "便利蜂", "物美", "菜市场", "买菜", "水果店", "生鲜超市"), listOf("日用", "购物", "餐饮"),
            listOf("超市", "日用", "买菜", "水果")),
        Rule(listOf("食堂", "餐厅", "饭店", "餐饮", "外卖", "美团", "饿了么", "肯德基", "kfc", "麦当劳", "汉堡",
            "必胜客", "火锅", "烧烤", "烤肉", "米线", "拉面", "面馆", "快餐", "早餐", "午餐", "晚餐", "夜宵",
            "小吃", "饺子", "包子", "主食",
            // 外卖/到店小吃店名常用词（如“袁记云饺”不含“饺子”二字，需要按“云饺”命中）
            "云饺", "馄饨", "抄手", "水饺", "蒸饺", "煎饺", "烧麦", "小笼包", "汤包", "生煎", "煎包", "凉皮",
            "肠粉", "煲仔", "麻辣烫", "冒菜", "串串", "米粉", "螺蛳粉", "黄焖鸡", "肉夹馍", "煎饼", "烧腊",
            "卤味", "熟食", "便当", "盖浇", "寿司", "披萨", "炸鸡", "轻食", "沙拉", "茶餐厅", "大排档",
            "粥", "烤鱼", "小龙虾", "砂锅", "酸菜鱼", "烤鸭", "麻辣香锅", "米线馆"), listOf("餐饮", "饮食", "美食"),
            listOf("正餐", "快餐", "外卖", "聚餐", "食堂", "午餐", "晚餐")),
        // 小程序名称经常只写生活缴费入口名，不带“水电费”。包租婆管家是用户常用的
        // 水电充值入口，单独列出，避免被银行通知的历史分类或宽泛关键字带偏。
        Rule(listOf("包租婆", "包租婆管家", "房租", "租金", "物业", "物业费", "水费", "电费", "水电",
            "水电费", "燃气", "燃气费", "宽带", "生活缴费", "中国移动", "中国联通", "中国电信",
            "国家电网"), listOf("居住"), listOf("水电", "房租", "物业", "宽带")),
        Rule(listOf("医院", "药店", "药房", "诊所", "医疗", "体检", "挂号"), listOf("医疗"),
            listOf("买药", "门诊", "体检")),
        Rule(listOf("书店", "图书", "课程", "学费", "培训", "考试", "网课", "软件", "订阅"), listOf("学习"),
            listOf("书籍", "课程", "软件")),
        Rule(listOf("电影", "影院", "演出", "演唱会", "游戏", "steam", "ktv", "视频会员", "音乐会员"),
            listOf("娱乐"), listOf("电影", "演出", "游戏", "会员")),
        Rule(listOf("淘宝", "天猫", "京东", "拼多多", "唯品会", "得物", "抖音商城", "商城", "百货", "商场",
            "服饰", "服装", "鞋", "数码", "电器", "手机", "电脑", "苹果", "小米之家", "华为", "护肤", "美妆",
            "日用", "家居", "包包", "首饰"), listOf("购物"),
            listOf("服饰", "数码", "日用", "美妆", "护肤", "家居")),
        Rule(listOf("汽车", "保养", "洗车", "车险", "保费"), listOf("汽车"), listOf("保养", "洗车", "车险", "保费"))
    )

    private fun findPrimary(categories: List<CategoryEntity>, names: List<String>): CategoryEntity? {
        val parents = categories.filter { it.type == TransactionType.EXPENSE && it.parentId == null && !it.isArchived }
        for (name in names) {
            val wanted = normalize(name)
            parents.firstOrNull { normalize(it.name) == wanted }?.let { return it }
        }
        return null
    }

    private fun findChild(categories: List<CategoryEntity>, primaryId: Long, names: List<String>): CategoryEntity? {
        val children = categories.filter { it.type == TransactionType.EXPENSE && it.parentId == primaryId && !it.isArchived }
            .sortedBy { it.sortOrder }
        for (name in names) {
            val wanted = normalize(name)
            children.firstOrNull { normalize(it.name) == wanted }?.let { return it }
            children.firstOrNull { normalize(it.name).contains(wanted) || wanted.contains(normalize(it.name)) }?.let { return it }
        }
        return null
    }

    fun suggest(categories: List<CategoryEntity>, merchant: String?, kind: PaymentKind, note: String = ""): CategoryChoice {
        val text = when (kind) {
            PaymentKind.TRANSFER, PaymentKind.RED_PACKET -> kind.label
            PaymentKind.MERCHANT -> normalize(listOfNotNull(merchant, note.takeIf { it != merchant }).joinToString(" "))
        }
        if (text.isEmpty()) return CategoryChoice(null, null)
        if (kind == PaymentKind.MERCHANT) {
            val rule = services.firstOrNull { r -> r.keywords.any { it in text } }
            if (rule != null) {
                val primary = findPrimary(categories, rule.primaries)
                if (primary != null) return CategoryChoice(primary.id, findChild(categories, primary.id, rule.children)?.id)
            }
        }
        val best = rules.mapNotNull { rule ->
            val hit = rule.keywords.filter { it in text }.maxOfOrNull { it.length }
            if (hit == null) null else rule to hit
        }.maxByOrNull { it.second }?.first ?: return CategoryChoice(null, null)
        val primary = findPrimary(categories, best.primaries) ?: return CategoryChoice(null, null)
        val child = findChild(categories, primary.id, best.children)
        return CategoryChoice(primary.id, child?.id)
    }

    fun fallbackPrimary(categories: List<CategoryEntity>): CategoryEntity? {
        val parents = categories.filter { it.type == TransactionType.EXPENSE && it.parentId == null && !it.isArchived }
        return parents.firstOrNull { normalize(it.name) == "其他" }
            ?: parents.firstOrNull { normalize(it.name) == "其它" }
    }
}
