package com.foldledger.app.core.ai

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

class AiRulesTest {
    private val day=LocalDate.of(2026,12,17)
    private fun parse(s:String)=LocalRules.parse(s,day)
    @Test fun threeBillsAndChineseAmounts() {
        listOf(" ","，",";","\n","").forEach { sep ->
            val entries=(parse(listOf("早上包子3块","中午麦当劳28","晚饭袁记云饺20").joinToString(sep)) as Record).entries
            assertEquals(listOf(300L,2800L,2000L),entries.map { it.cents })
            assertEquals(listOf(8,12,19),entries.map { it.hour })
            assertTrue(entries.all { it.category.startsWith("餐饮") })
        }
        mapOf("三块五" to 350L,"八毛" to 80L,"9角" to 90L,"十二元三角五分" to 1235L,
            "3.05元" to 305L,"两百零三块" to 20300L,"一千五百" to 150000L,"5块6毛" to 560L).forEach { (s,n) ->
            assertEquals(s,n,Amounts.parse(s))
        }
        assertEquals(day.minusDays(2),(parse("前天夜宵烧烤88") as Record).entries.single().day)
    }
    @Test fun unknownIsStructuredAndNoPartialWrites() {
        listOf("","嗯嗯","转了小王100","3块","今天花了","帮我搞一下","还了500","我借小黄300","AA转了我30",
            "明天打车20","如果早餐20就记账","买衣服399退了400","咖啡0","咖啡-12","咖啡12.345","咖啡 10 20","没喝咖啡10","昨天没还小黄50","我没借给小黄50","早餐帮朋友支付20","明早包子3","麦当劳28 快递",
            "可能吃了午饭33","忘了是借的还是还的300","昨天和今天除了咖啡一共花了多少","如果昨天打车少花10今天能省多少",
            "续费了Spotify年卡","退了100","余额200","给老王转账500","小黄收到500","买衣服399退了多少").forEach {
            val result=parse(it)
            assertTrue(it+" -> "+result,result is UnrecognizedResult && result.rawText==it && result.unclearReason.isNotBlank())
        }
        assertTrue((parse("续费了Spotify年卡") as UnrecognizedResult).unclearReason.contains("Spotify"))
    }
    @Test fun incomeAndUnitSafety() {
        listOf("工资到账5000","收到奖金200","收入稿费300").forEach { text ->
            assertEquals(com.foldledger.app.core.model.TransactionType.INCOME,(parse(text) as Record).entries.single().type)
        }
        listOf("买基金300","咖啡买一送一30","买电脑1万5","早上转款300","买股票100","工资到账1万5").forEach {
            assertTrue(it,parse(it) is UnrecognizedResult)
        }
    }
    @Test fun takeoutIsNotASale() {
        for ((line,price) in listOf("今天点外卖38" to 3800L,"便利店16.6元" to 1660L,"充话费100" to 10000L,"今天理发50" to 5000L)) {
            val bill=(parse(line) as Record).entries.single()
            assertEquals(price,bill.cents)
            assertEquals(com.foldledger.app.core.model.TransactionType.EXPENSE,bill.type)
        }
        assertTrue(parse("别人卖了100") is UnrecognizedResult)
        assertTrue(parse("朋友卖了耳机450") is UnrecognizedResult)
        assertTrue(parse("咸鱼把旧耳机出掉了450") is Record)
    }
    @Test fun highFrequencyQueries() {
        listOf("耳机什么时候买的","显卡买了多少钱","上次保养车是什么时候","今年吃了多少次麦当劳，一共花了多少",
            "车子一共花了多少钱","这个月喝了几杯咖啡","现在还有谁欠我钱","甲方还有多少未结款","下周有哪些订阅要扣费",
            "上个月单笔花得最多的是啥","前阵子两三百的充电宝哪天买的","今天花了多少","本周花了多少","本月花了多少").forEach {
            assertTrue(it,parse(it) is Lookup)
        }
    }
    @Test fun greetingsAndSmallTalk() {
        val deck=WelcomeDeck(Random(123))
        val all=mutableSetOf<String>()
        var prior=""
        repeat(400) {
            val w=deck.draw(it%24,Signals(true,"麦当劳" to 3,"小黄" to 30000,true,2,150000))
            assertNotEquals(prior,w.greeting)
            prior=w.greeting
            all+=prior
            assertEquals(2,w.prompts.distinct().size)
            w.prompts.forEach { prompt -> assertTrue(prompt,parse(prompt) is Lookup) }
        }
        assertTrue(all.size>=35)
        listOf("哈喽","你好","在吗","谢谢","真棒","好穷","吃土了","花太多了","你是谁","早安","晚安","今天吃什么").forEach {
            assertTrue(it,parse(it) is ChitChat)
        }
    }
}
