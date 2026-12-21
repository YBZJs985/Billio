package com.foldledger.app.core.ai

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class AiSlotTest {
    private val day=LocalDate.of(2026,12,17)
    private fun query(s:String): Lookup {
        val intent=LocalRules.parse(s,day)
        assertTrue("$s -> $intent",intent is Lookup)
        return intent as Lookup
    }

    @Test fun politePrefixesPunctuationAndAliases() {
        for (prefix in "我 咱 咱们 帮我 给我 替我 麻烦 查一下 查下 查查 找一下 找下 找找 看下 看看 问一下 问下 算一下 统计一下 告诉我 想知道".split(" ")) {
            val q=query("$prefix  昨天 吃了啥啊喂？！")
            assertEquals("餐饮",q.term)
            assertEquals(day.minusDays(1),q.start)
            assertEquals(StatMode.LIST,q.mode)
        }
        for ((expected,aliases) in mapOf("麦当劳" to "麦麦 m记 金拱门 麦记","肯德基" to "kfc 开封菜",
            "瑞幸" to "luckin 小蓝杯","星巴克" to "星爸爸 sbux","拼多多" to "pdd","淘宝" to "tb","京东" to "jd")) {
            for (alias in aliases.split(" ")) assertEquals(alias,expected,query("查一下$alias").term)
        }
    }

    @Test fun relativeAndAbsoluteDateWindows() {
        for ((words,n) in mapOf("今天 今日 刚 刚刚" to 0L,"昨天 昨晚 昨儿 12月16日 12月16号" to 1L,"前天" to 2L,"大前天" to 3L)) {
            for (word in words.split(" ")) {
                val q=query(word+"花了多少")
                assertEquals(word,day.minusDays(n),q.start)
                assertEquals(word,q.start.plusDays(1),q.end)
            }
        }
        for (w in listOf("近期","最近","这30天","近30天","最近30天")) assertEquals(day.minusDays(29),query(w+"花了多少").start)
        assertEquals(day.withDayOfYear(1),query("2026年花了多少").start)
        assertEquals(day.withMonth(9).withDayOfMonth(1),query("9月花了多少").start)
        assertNull(QueryDates.extract("2月31日花了多少",day))
    }

    @Test fun flashOnlyAcceptsUnambiguousCommands() {
        fun route(s: String) = LocalRules.quickAction(NaturalText(s),day)
        assertEquals(listOf(300L,2800L),(route("包子3 麦当劳28") as Record).entries.map { it.cents })
        assertEquals(2500L,(route("午饭25") as Record).entries.single().cents)
        assertEquals(1230L,(route("午饭12.3") as Record).entries.single().cents)
        assertTrue((route("撤销上一笔") as Edit).undo)
        for (s in listOf("喂","oi","前天呢","我这个月12.3号消费了啥","我这个月12.3",
            "刚才那笔改成25","查一下午饭25","我借给小黄1500","午饭二十五","午饭2 5","午饭25吗","删除上一笔？"))
            assertNull(s,route(s))
    }

    @Test fun queryModesStaySeparate() {
        assertEquals(StatMode.COUNT_AND_SUM,query("上周喝了几杯咖啡").mode)
        assertEquals(StatMode.SUM,query("上个月花了几多").mode)
        assertEquals(StatMode.MAX_DAY,query("这周哪天花得最多").mode)
        assertEquals(StatMode.AVG,query("这个月吃饭平均一顿多少").mode)
        assertEquals(StatMode.FIRST,query("第一次麦麦是哪天").mode)
        assertEquals(StatMode.LAST,query("我上次去麦当劳是什么时候").mode)
        assertEquals(StatMode.MIN,query("麦当劳最便宜的是哪笔").mode)
        assertEquals(QueryKind.LENT,query("谁欠我钱").kind)
        assertEquals(QueryKind.BORROWED,query("我欠谁").kind)
        assertEquals(QueryKind.CLIENTS,query("未结").kind)
        assertEquals(QueryKind.SUBS,query("续费").kind)
    }
}
