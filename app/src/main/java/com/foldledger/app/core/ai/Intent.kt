package com.foldledger.app.core.ai

import com.foldledger.app.core.data.subscriptions.SubscriptionCycle
import com.foldledger.app.core.database.entity.MoneyFlowItemKind
import com.foldledger.app.core.model.TransactionType
import java.time.LocalDate

internal sealed interface Intent
internal data class UnrecognizedResult(val rawText: String, val unclearReason: String) : Intent
internal data class ChitChat(val answer: String) : Intent
internal data class Record(val entries: List<Entry>) : Intent
internal data class Entry(
    val note: String, val cents: Long, val category: String, val day: LocalDate, val hour: Int? = null,
    val type: TransactionType = TransactionType.EXPENSE, val offset: Long = 0, val aa: Boolean = false,
    val cycle: SubscriptionCycle? = null, val sale: String? = null, val car: Boolean = false, val remind:Boolean=false,
    val account: String? = null
)
internal data class Debt(val name: String, val cents: Long, val kind: MoneyFlowItemKind,
    val day: LocalDate, val settle: Boolean, val advance: Boolean = false) : Intent
internal data class Edit(val undo: Boolean = false, val cents: Long? = null, val category: String? = null,
    val match: String = "", val previous: Long? = null, val day: LocalDate? = null) : Intent
internal enum class QueryKind { SPEND, INCOME, MAX, FIND, LENT, BORROWED, CLIENTS, SUBS }
internal enum class StatMode { LIST, COUNT_AND_SUM, SUM, AVG, FIRST, LAST, MAX, MIN, MAX_DAY, DAILY, COUNTERPARTY_OR_SUB }
internal data class Lookup(val kind: QueryKind, val start: LocalDate, val end: LocalDate,
    val term: String = "", val minimum: Long = 0, val maximum: Long = Long.MAX_VALUE,
    val scope: String = "", val mode: StatMode = when(kind) {
        QueryKind.MAX -> StatMode.MAX
        QueryKind.FIND -> StatMode.LAST
        QueryKind.SPEND, QueryKind.INCOME -> StatMode.SUM
        else -> StatMode.COUNTERPARTY_OR_SUB
    }, val terms: List<String> = emptyList(), val excludeKeywords: List<String> = emptyList(),
    val sortBy: String = "date_desc") : Intent

internal val carWords = Regex("雨刮|保养车|车.*保养|汽车|加油|洗车|停车|车险|过路费|车维修|换轮胎")
internal val categories = listOf(
    "咖啡|拿铁|美式|瑞幸|星巴克|库迪|卡布奇诺|手冲|(?i:luckin|starbucks)" to "饮品/咖啡", "奶茶|茶饮|喜茶|蜜雪|霸王茶姬|古茗|奈雪|茶百道|沪上阿姨" to "饮品/茶饮",
    "饮料|可乐|矿泉水|果汁|饮品" to "饮品", "外卖" to "餐饮/外卖", "买菜|蔬菜|水果" to "餐饮/买菜",
    "零食|饼干|蛋糕" to "餐饮/零食",
    "餐饮|堂食|食堂|饭店|小炒|炒饭|盖饭|盒饭|米粉|豌杂面|小面|面馆|麻辣香锅|炸鸡|小笼包|馄饨|海底捞|金拱门|麦记|麦麦|麦当捞|(?i:kfc|m记)|早餐|早饭|午饭|午餐|晚饭|晚餐|夜宵|下午茶|包子|油条|豆浆|麦当劳|汉堡|肯德基|云饺|饺子|火锅|米饭|烧烤|面条|拉面|牛肉面|吃饭|麻辣烫|便利蜂|沙县|寿司|披萨|早茶" to "餐饮/正餐",
    "地铁|轻轨" to "交通/地铁", "打车|滴滴|出租车|网约车|打的|顺风车" to "交通/打车", "加油" to "交通/加油",
    "停车" to "交通/停车", "高铁" to "交通/高铁", "公交|骑车|单车|车票|机票|交通|车费|"+carWords.pattern to "交通",
    "衣服|服装|衬衫|羽绒服|衣裤|外套|鞋|裤子|裙子" to "购物/服饰", "鼠标垫|耳机|显卡|手机|平板|鼠标|显示器|电脑|充电宝|充电器|数据线|键盘|相机|数码" to "购物/数码",
    "便利店|超市" to "日用/超市", "牙刷|牙膏|电动牙刷|刷头|洗面奶|沐浴露|洗发水|护发素|洗护|漱口水|洗手液|香皂|剃须刀|牙线" to "日用/洗护",
    "抽纸|纸巾|卫生纸|卷纸|湿巾|洗衣液|洗衣凝珠|洗洁精|垃圾袋|清洁|抹布" to "日用/清洁",
    "理发|剪发|剪头发|话费|流量费" to "日用", "快递" to "日用/快递", "日用" to "日用", "购物" to "购物",
    "房租" to "居住/房租", "水费|电费|水电|燃气" to "居住/水电", "宽带" to "居住/宽带",
    "电影" to "娱乐/电影", "游戏|手游" to "娱乐/游戏", "娱乐" to "娱乐", "药店|药房|买药" to "医疗/买药",
    "医疗|看病|医院|挂号|门诊|体检|牙科|诊所" to "医疗", "书籍|买书|学习|课程" to "学习"
).map { Regex(it.first) to it.second }

internal fun inferExpense(text: String) = categories.firstOrNull { it.first.containsMatchIn(text) }?.second

// Strictly bank-only abbreviations that never collide with ordinary shops or place names.
internal val bankShortTokens = listOf(
    "农商行", "农信社", "工行", "农行", "中行", "建行", "交行", "招行", "邮储",
    "浦发", "京行", "苏行", "农信", "网商", "微众"
)

// Prefixes that require 银行/卡/借记卡/储蓄卡/信用卡 suffix (or 尾号) to avoid matching shops/cities.
internal val bankCardOnlyPrefixes = listOf(
    "工商", "农业", "建设", "交通", "招商", "邮政", "中信", "光大", "华夏", "民生",
    "广发", "兴业", "平安", "浙商", "恒丰", "渤海", "北京", "上海", "江苏", "宁波",
    "南京", "杭州", "徽商", "成都", "重庆", "长沙", "农商", "百信", "汇丰", "渣打", "花旗"
)

internal val bankShortPattern = bankShortTokens.joinToString("|")
private val bankCardOnlyPattern = bankCardOnlyPrefixes.joinToString("|")

internal val bankTailPrefixPattern =
    "(?:银行|借记卡|储蓄卡|信用卡|银行卡|(?:$bankShortPattern)(?:借记卡|储蓄卡|信用卡|卡)?|(?:$bankCardOnlyPattern)(?:银行)?(?:借记卡|储蓄卡|信用卡|卡)?)"

internal val paymentAccountBody =
    "支付宝花呗|支付宝余额|支付宝钱包|微信分付|微信零钱|微信钱包|微信余额|微信支付|京东白条|抖音月付|美团月付|" +
    "(?:尾号|尾数)\\d{4}(?:的?(?:[\\p{IsHan}]{2,6}银行(?:借记卡|储蓄卡|信用卡|卡)?|(?:$bankShortPattern)(?:借记卡|储蓄卡|信用卡|卡)?|(?:$bankCardOnlyPattern)(?:借记卡|储蓄卡|信用卡|卡)|银行卡|借记卡|储蓄卡|信用卡))?|" +
    "(?:银行卡|借记卡|储蓄卡|信用卡)(?:(?:尾号|尾数)?\\d{4}(?!\\d|[元块角毛分钱])|[（(]\\d{4}[）)])?|" +
    "[\\p{IsHan}]{2,6}银行(?:借记卡|储蓄卡|信用卡|卡)?(?:(?:尾号|尾数)?\\d{4}(?!\\d|[元块角毛分钱])|[（(]\\d{4}[）)])?|" +
    "(?:$bankCardOnlyPattern)(?:借记卡|储蓄卡|信用卡|卡)(?:(?:尾号|尾数)?\\d{4}(?!\\d|[元块角毛分钱])|[（(]\\d{4}[）)])?|" +
    "(?:$bankShortPattern)(?:借记卡|储蓄卡|信用卡|卡)?(?:(?:尾号|尾数)?\\d{4}(?!\\d|[元块角毛分钱])|[（(]\\d{4}[）)])?|" +
    "(?:$bankCardOnlyPattern)(?:(?:尾号|尾数)?\\d{4}(?!\\d|[元块角毛分钱])|[（(]\\d{4}[）)])|" +
    "[\\p{IsHan}]{2,4}(?:(?:尾号|尾数)\\d{4}|[（(]\\d{4}[）)])|" +
    "支付宝|微信|花呗|白条|分付|云闪付|现金"

internal val paymentAccountTokenRegex = Regex("(?:(?:用|通过|刷|走|从)(?:$paymentAccountBody)(?:的)?|(?:$paymentAccountBody)(?!红包))")

private val accountActionVerbs = "支付了?|付款|付了|扣款|花了|花掉了?|消费了?|刷了|买了?|去吃了?|吃了?|喝了?|点了?|打了?|坐了?|交了?|充了?|收款|收了?|收到(?:了)?|入账|进账"

internal fun isKnownPaymentAccountToken(token: String): Boolean {
    val clean = token.trim()
    if (clean.isEmpty()) return false
    return Regex("^(?:$paymentAccountBody)$").matches(clean)
}

internal fun extractAccountHint(raw: String): String? {
    val compact = raw.filterNot(Char::isWhitespace)
    val byPrefix = Regex("(?:用|通过|刷|走|从)($paymentAccountBody)").find(compact)?.groupValues?.get(1)
    if (byPrefix != null) return byPrefix
    val byAction = Regex("($paymentAccountBody)(?=$accountActionVerbs)").find(compact)?.groupValues?.get(1)
    if (byAction != null) return byAction
    val byLeading = Regex("^(?:今天|昨天|前天|大前天)?(?:早上|上午|中午|下午|晚上)?(?:我)?($paymentAccountBody)(?!红包)(.+)").find(compact)
    if (byLeading != null) {
        val account = byLeading.groupValues[1]
        val rest = byLeading.groupValues[2]
        if (inferExpense(rest) != null || Regex("工资|奖金|补贴|利息|分红|稿费|兼职").containsMatchIn(rest)) return account
    }
    return Regex("[0-9元块角毛分钱](?:(?:用|通过|刷|走|从)?($paymentAccountBody))(?:付的?|支付|扣款)?$").find(compact)?.groupValues?.get(1)
}

internal fun extractAllAccountHints(raw: String): List<String> {
    val compact = raw.filterNot(Char::isWhitespace)
    val byPrefix = Regex("(?:用|通过|刷|走|从)($paymentAccountBody)").findAll(compact).map { it.groupValues[1] }.toList()
    val byAction = Regex("($paymentAccountBody)(?=$accountActionVerbs)").findAll(compact).map { it.groupValues[1] }.toList()
    return (byPrefix + byAction).distinct()
}

internal fun stripTrailingAccountHint(compact: String): Pair<String?, String> {
    val m = Regex("^(.+?[0-9元块角毛分钱])(?:用|通过|刷|走|从)?($paymentAccountBody)(?:付的?|支付|扣款)?$").matchEntire(compact)
        ?: return null to compact
    val body = m.groupValues[1].trim()
    val account = m.groupValues[2]
    return if (body.isNotEmpty() && Amounts.suffix.find(body) != null) account to body else null to compact
}

internal fun stripLeadingAccountHint(label: String): Pair<String?, String> {
    Regex("^(?:用|通过|刷|走|从)($paymentAccountBody)(?:的)?(.+)$").matchEntire(label)?.let { m ->
        val account = m.groupValues[1]
        val rest = m.groupValues[2].trim()
        if (rest.isNotEmpty()) return account to rest
    }
    Regex("^($paymentAccountBody)((?:$accountActionVerbs).+)$").matchEntire(label)?.let { m ->
        val account = m.groupValues[1]
        val rest = m.groupValues[2].trim()
        if (rest.isNotEmpty()) return account to rest
    }
    Regex("^(.+?)(?:用|通过|刷|走|从)($paymentAccountBody)(?:的)?(.+)$").matchEntire(label)?.let { m ->
        val prefix = m.groupValues[1].trim()
        val account = m.groupValues[2]
        val suffix = m.groupValues[3].trim()
        if (prefix.isNotEmpty() && suffix.isNotEmpty()) return account to (prefix + suffix)
    }
    Regex("^($paymentAccountBody)(.+)$").matchEntire(label)?.let { m ->
        val account = m.groupValues[1]
        val rest = m.groupValues[2].trim()
        if (rest.isNotEmpty() && !rest.startsWith("红包") &&
            (inferExpense(rest) != null || Regex("^(?:工资|奖金|补贴|利息|分红|稿费|兼职)").containsMatchIn(rest))
        ) {
            return account to rest
        }
    }
    return null to label
}

internal object Amounts {
    private const val digits = "零一二三四五六七八九"
    private const val cn = "[零〇一二两三四五六七八九十百千万]"
    private const val number = "(?:[0-9]{1,12}(?:\\.[0-9]{1,2})?|$cn{1,14})"
    private const val digit = "[0-9零一二两三四五六七八九]"
    val suffix = Regex("($number(?:[块元](?:$digit[毛角]?(?:${digit}分)?)?|[毛角](?:${digit}分)?|分)?)(?:钱)?$")
    private fun whole(s: String): Long? {
        s.toLongOrNull()?.let { return it }
        var total = 0L
        var part = 0L
        var pending: Int? = null
        var last = 10000
        for (ch in s.replace('两','二').replace('〇','零')) {
            val d = digits.indexOf(ch)
            if (d >= 0) {
                if (pending != null && pending != 0) return null
                pending = d
            } else {
                val unit = when (ch) { '十' -> 10; '百' -> 100; '千' -> 1000; '万' -> 10000; else -> return null }
                if (unit == 10000) {
                    if (total > 0) return null
                    total = (part + (pending ?: 0)) * unit
                    part = 0
                    last = 10000
                } else {
                    if (unit >= last) return null
                    part += (pending ?: if (part == 0L && unit == 10) 1 else return null) * unit
                    last = unit
                }
                pending = null
            }
        }
        if ((last in 100..1000 || total>0 && last==10000) && pending != null && !s.dropLast(1).endsWith("零"))
            return total + part + pending * (last / 10)
        return total + part + (pending ?: 0)
    }
    fun parse(s: String): Long? {
        val m = Regex("($number)([元块角毛分]?)(?:($digit)([毛角分]?))?(?:($digit)分)?钱?").matchEntire(s) ?: return null
        val (num, unit, fraction, mark, pennies) = m.destructured
        val scale = when (unit) { "分" -> 0; "角","毛" -> 1; else -> 2 }
        if (num.contains('.') && (scale != 2 || fraction.isNotEmpty())) return null
        val base = if (num.contains('.')) num.toBigDecimal().movePointRight(2).longValueExact()
            else (whole(num) ?: return null) * listOf(1L,10L,100L)[scale]
        if (fraction.isNotEmpty() && (unit.isEmpty() || scale == 0 || scale == 1 && mark != "分")) return null
        if (pennies.isNotEmpty() && mark !in listOf("毛","角")) return null
        val value = base + (whole(fraction) ?: 0) * (if (scale == 1 || mark == "分") 1 else 10) + (whole(pennies) ?: 0)
        return value.takeIf { it in 1..99_999_999_999_999L }
    }
}
