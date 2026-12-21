package com.foldledger.app.core.ai

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class AiNaturalTest {
    private val day = LocalDate.of(2026,12,17)
    private fun parse(s: String) = LocalRules.parse(s,day)

    @Test fun mealCountWithPronoun() {
        val parsed = parse("我今年吃了多少次饭")
        assertTrue(parsed.toString(), parsed is Lookup)
        assertEquals("餐饮", (parsed as Lookup).term)
        assertEquals(day.withDayOfYear(1),parsed.start)
    }
    @Test fun merchantAfterMeasureWithoutPeriod() {
        val parsed = parse("吃了几次麦当劳")
        assertTrue(parsed.toString(), parsed is Lookup)
        assertEquals("麦当劳", (parsed as Lookup).term)
        assertEquals(1900,parsed.start.year)
    }

    @Test fun combinationsOfMerchantSubjectTimeAndAction() {
        val problems = mutableListOf<String>()
        for (intro in listOf("","我","帮我查查","请问我","能不能帮我统计一下")) {
            for (date in listOf("今年","这个月","上周","上个月","最近30天","这星期","去年","2026年12月")) {
                for (what in listOf("吃了几次麦当劳","麦当劳吃了多少次","去了几回麦记","金拱门一共花了多少钱",
                    "在麦当劳消费了几笔","麦当劳去了几趟","吃了多少次麦当劳，一共花了多少","麦当劳消费明细")) {
                    val text = intro+date+what+"呀？"
                    val result = parse(text) as? Lookup
                    if (result==null || result.term!="麦当劳" || result.kind!=QueryKind.SPEND || result.start.year<2025) problems+=text
                }
            }
        }
        assertTrue(problems.take(12).toString(),problems.isEmpty())
    }

    @Test fun naturalUnitsAndWordOrder() {
        val cases = mapOf(
            "我今年吃了多少顿饭" to "餐饮","今年我一共吃了几顿" to "餐饮","帮我算一下这个月吃饭花了多少钱" to "餐饮",
            "这周饭钱花了多少" to "餐饮","我去麦当劳吃了几次饭" to "麦当劳","请问麦当劳我今年去过几次" to "麦当劳",
            "上个月喝了几杯咖啡" to "咖啡","我昨天点了几单外卖" to "外卖","我这个月打了几次车" to "打车",
            "停车费花了多少钱" to "停车","我加了几次油" to "加油","坐过几趟地铁" to "地铁",
            "今年看了几场电影" to "电影","KFC今年去了几次" to "肯德基","最近30天奶茶花了多少" to "奶茶",
            "今年麦当劳平均每笔多少钱" to "麦当劳","我上次去麦当劳是什么时候" to "麦当劳",
            "我啥时候买的耳机" to "耳机","我上次保养车是什么时候" to "保养","上个月我赚了多少钱" to "",
            "请问我这周一共花了多少钱呀" to "","帮忙查一下本月的工资收入" to "工资",
            "我上个月花得最多的是哪一笔" to "","这个月花在交通上多少钱" to "交通",
            "去年花了几笔钱" to "","查查最近大额消费" to ""
        )
        val errors = cases.mapNotNull { (input,term) ->
            val q=parse(input)
            if (q is Lookup && q.term==term) null else input+" -> "+q
        }
        assertTrue(errors.joinToString("\n"), errors.isEmpty())
    }

    @Test fun windowsAndSafety() {
        val dateCases=mapOf("上周" to ("2026-12-07" to "2026-12-14"),"最近7天" to ("2026-12-11" to "2026-12-18"),
            "去年" to ("2025-01-01" to "2026-01-01"),"上个月" to ("2026-11-01" to "2026-12-01"),
            "今年第一季度" to ("2026-01-01" to "2026-04-01"),"12月1日到15日" to ("2026-12-01" to "2026-12-16"),
            "2024年2月" to ("2024-02-01" to "2024-03-01"))
        dateCases.forEach { (date,bounds) ->
            val query = parse("我"+date+"花了多少钱") as Lookup
            assertEquals(date,bounds,query.start.toString() to query.end.toString())
        }
        val bad = listOf("如果我今天吃麦当劳30呢","麦当劳几次28","我今年和去年花了多少","今年吃饭比上个月多多少",
            "花了多少钱记一笔麦当劳28","昨天吃了几顿饭今天打车20","我欠谁多少，给小张转200","删除所有麦当劳账单",
            "下个月花了多少","帮我搞一下","我昨天花过30吗","要不要买耳机300","2月30号我吃了几次饭","麦当劳和肯德基一共多少")
        val misses=bad.mapNotNull { val result=parse(it); if(result is UnrecognizedResult) null else it+" -> "+result }
        assertTrue(misses.toString(),misses.isEmpty())
    }

    @Test fun readRequestsCannotWriteAndLeadingAmountsKeepFractions() {
        for (s in listOf("帮我看看麦当劳28","帮我找找停车6","麻烦帮我查一下麦当劳28")) {
            assertTrue(s,parse(s) is UnrecognizedResult || parse(s) is Lookup)
        }
        assertEquals(80L,(parse("花了8毛买咖啡") as Record).entries.single().cents)
        assertEquals(2850L,(parse("花了28块五买咖啡") as Record).entries.single().cents)
        assertTrue((parse("最近一次吃麦当劳是什么时候") as Lookup).start.year < 2020)
    }

    @Test fun explicitPacketQueriesAndEntries() {
        assertEquals(QueryKind.INCOME,(parse("我这个月收了多少红包") as Lookup).kind)
        assertEquals("红包",(parse("我这个月收了多少红包") as Lookup).term)
        assertEquals(QueryKind.SPEND,(parse("今年发了几个红包") as Lookup).kind)
        assertTrue(parse("红包88") is UnrecognizedResult)
        assertEquals("INCOME",(parse("收到红包88") as Record).entries.single().type.name)
        assertEquals("EXPENSE",(parse("发了微信红包8块8") as Record).entries.single().type.name)
    }

    @Test fun expenseWording() {
        for (text in listOf("记一下麦当劳28","我花了28块吃麦当劳","帮我记一笔麦当劳28元","今天中午麦当劳花了28块",
            "我在麦当劳消费了28","今天花了28买了麦当劳")) {
            val q=parse(text)
            assertTrue(text+q,q is Record && q.entries.single().cents==2800L && q.entries.single().note=="麦当劳")
        }
    }
}
