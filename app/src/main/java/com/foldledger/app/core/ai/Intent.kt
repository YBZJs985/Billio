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
    val cycle: SubscriptionCycle? = null, val sale: String? = null, val car: Boolean = false, val remind:Boolean=false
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
    "衣服|服装|衬衫|羽绒服|衣裤|外套|鞋|裤子|裙子" to "购物/服饰", "耳机|显卡|手机|平板|鼠标|显示器|电脑|充电宝|键盘|相机|数码" to "购物/数码",
    "便利店|超市" to "日用/超市", "理发|剪发|剪头发|话费|流量费" to "日用", "快递" to "日用/快递", "日用|纸巾|洗发水" to "日用", "购物" to "购物",
    "房租" to "居住/房租", "水费|电费|水电|燃气" to "居住/水电", "宽带" to "居住/宽带",
    "电影" to "娱乐/电影", "游戏|手游" to "娱乐/游戏", "娱乐" to "娱乐", "药店|药房|买药" to "医疗/买药",
    "医疗|看病|医院|挂号|门诊|体检|牙科|诊所" to "医疗", "书籍|买书|学习|课程" to "学习"
).map { Regex(it.first) to it.second }

internal fun inferExpense(text: String) = categories.firstOrNull { it.first.containsMatchIn(text) }?.second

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
