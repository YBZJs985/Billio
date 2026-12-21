package com.foldledger.app.core.ai

import java.time.DateTimeException
import java.time.LocalDate

/** Half-open local calendar ranges. Never reuse query dates to backdate a write. */
internal data class QueryWindow(val label: String, val start: LocalDate, val end: LocalDate)

internal object QueryDates {
    private const val n = "[0-9一二两三四五六七八九十]{1,3}"
    private const val year = "(?:19|20)[0-9]{2}年|今年|去年|前年"
    private const val date = "(?:(?:$year))?${n}月(?:$n[日号])?"
    private val range = Regex("(?:从)?($date)(?:至|到|~|～)($date|$n[日号])")
    private val rolling = Regex("(?:最近|近|过去|这)($n)个?(天|日|周|礼拜|星期|月|年)")
    internal val numericDay = Regex("""(?<![\d./¥￥-])(\d{1,2})[./-](\d{1,2})(?![\d./元块角毛分钱-])[日号]?""")
    private val broad = Regex("这个月|这月|本月|今年|本年|这年")
    internal val token = Regex(
        "${range.pattern}|${rolling.pattern}|$date|(?:$year)?第?[一二三四1-4]季度|(?:$year)?[上下]半年|"+
            "$year|今天|今日|今儿|刚刚|刚才|刚|昨天|昨日|昨儿|昨晚|前天|前日|大前天|明天|后天|"+
            "(?:这个|上个|下个|这|本|上|下)(?:星期|礼拜|周|月|季度)|本年|这年|"+
            "这两天|这几天|最近(?!一次|一笔)|近期|前阵子|前一阵子|全部记录|有史以来|到目前为止|至今"
    )
    private fun number(s: String): Int {
        s.toIntOrNull()?.let { return it }
        val digits = "零一二三四五六七八九"
        fun digit(v: String) = digits.indexOf(v.replace('两','二').singleOrNull() ?: '?')
        if ('十' !in s) return digit(s)
        val a = s.substringBefore('十')
        val b = s.substringAfter('十')
        return (if (a.isEmpty()) 1 else digit(a)) * 10 + (if (b.isEmpty()) 0 else digit(b))
    }

    fun extract(text: String, today: LocalDate): Pair<String,QueryWindow>? {
        // Decimal prices in postings must stay amounts. Only strip redundant broad scopes.
        val specific = numericDay.find(text)
        if (specific != null) {
            val rest = text.removeRange(specific.range).replace(broad, "")
            if (numericDay.containsMatchIn(rest) || token.containsMatchIn(rest)) return null
            val day = try {
                LocalDate.of(today.year, specific.groupValues[1].toInt(), specific.groupValues[2].toInt())
            } catch (_: DateTimeException) { return null }
            return rest to QueryWindow(specific.value, day, day.plusDays(1))
        }
        // The same precedence applies to a fully written calendar day.
        val cleaned = if (Regex("${n}月$n[日号]").containsMatchIn(text)) text.replace(broad, "") else text
        val match = token.find(cleaned)
        if (match == null) return text to QueryWindow("",LocalDate.of(1900,1,1),today.plusDays(1))
        val key = match.value
        val rest = cleaned.removeRange(match.range)
        if (token.containsMatchIn(rest)) return null
        val monday = today.minusDays(today.dayOfWeek.value-1L)
        val month = today.withDayOfMonth(1)
        val yearStart = today.withDayOfYear(1)
        fun window(a: LocalDate,b: LocalDate=today.plusDays(1)) = QueryWindow(key,a,b)
        fun yearOf(s: String) = when {
            s.startsWith("去年") -> today.year-1
            s.startsWith("前年") -> today.year-2
            s.first().isDigit() && s.indexOf('年')==4 -> s.take(4).toInt()
            else -> today.year
        }
        fun calendar(value: String, base: LocalDate=today): QueryWindow {
            val y = if ('年' in value) yearOf(value) else base.year
            val part = value.substringAfter('年')
            val m = if ('月' in part) number(part.substringBefore('月')) else base.monthValue
            val d = part.substringAfter('月')
            val first = LocalDate.of(y,m,if (d.isEmpty()) 1 else number(d.dropLast(1)))
            return window(first,if (d.isEmpty()) first.plusMonths(1) else first.plusDays(1))
        }
        val period = try {
            val interval = range.matchEntire(key)
            val last = rolling.matchEntire(key)
            val shift = when(key.first()) { '上' -> -1L; '下' -> 1L; else -> 0L }
            when {
                interval != null -> {
                    val from = calendar(interval.groupValues[1]).start
                    window(from,calendar(interval.groupValues[2],from).end)
                }
                last != null -> {
                    val amount = number(last.groupValues[1]).toLong()
                    if (amount !in 1..366) return null
                    val end = today.plusDays(1)
                    window(when(last.groupValues[2]) {
                        "日","天" -> end.minusDays(amount)
                        "周","星期","礼拜" -> end.minusWeeks(amount)
                        "月" -> end.minusMonths(amount)
                        else -> end.minusYears(amount)
                    })
                }
                key in setOf("今天","今日","今儿","刚","刚刚","刚才") -> window(today)
                key in setOf("昨天","昨日","昨儿","昨晚") -> window(today.minusDays(1),today)
                key=="前天" || key=="前日" -> window(today.minusDays(2),today.minusDays(1))
                key=="大前天" -> window(today.minusDays(3),today.minusDays(2))
                key=="明天" -> window(today.plusDays(1),today.plusDays(2))
                key=="后天" -> window(today.plusDays(2),today.plusDays(3))
                key.endsWith("周") || key.endsWith("星期") || key.endsWith("礼拜") ->
                    window(monday.plusWeeks(shift),monday.plusWeeks(shift+1))
                key in setOf("这月","这个月","本月","上月","上个月","下月","下个月") ->
                    window(month.plusMonths(shift),month.plusMonths(shift+1))
                '月' in key -> calendar(key)
                key.endsWith("季度") -> {
                    val q = number(key.dropLast(2).takeLast(1))
                    val first = if (q>0) LocalDate.of(yearOf(key),1+(q-1)*3,1)
                        else month.minusMonths((today.monthValue-1)%3L).plusMonths(shift*3)
                    window(first,first.plusMonths(3))
                }
                key.endsWith("半年") -> LocalDate.of(yearOf(key),if (key.endsWith("上半年")) 1 else 7,1)
                    .let { window(it,it.plusMonths(6)) }
                key.endsWith("年") -> yearStart.withYear(yearOf(key)).let { window(it,it.plusYears(1)) }
                key=="这几天" -> window(today.minusDays(6)).copy(label="近7天")
                key in setOf("最近","近期") -> window(today.minusDays(29)).copy(label="近30天")
                key.startsWith("前") -> window(today.minusDays(89)).copy(label="近90天")
                else -> window(LocalDate.of(1900,1,1))
            }
        } catch (_: DateTimeException) { return null }
        if (period.start>=period.end || period.start.year<1900) return null
        return rest to period
    }
}

internal fun dateLabel(start: LocalDate, end: LocalDate, today: LocalDate, scope: String = ""): String {
    fun full(d: LocalDate) = "${d.year}年${d.monthValue}月${d.dayOfMonth}日"
    val short = "（${start.monthValue}月${start.dayOfMonth}日）"
    return when {
        start.plusDays(1)==end -> when (start) {
            today -> "今天$short"
            today.minusDays(1) -> "昨天$short"
            today.minusDays(2) -> "前天$short"
            else -> full(start)
        }
        scope.isNotBlank() -> scope
        start.year==1900 -> "全部记录"
        else -> full(start)+"至"+full(end.minusDays(1))
    }
}
