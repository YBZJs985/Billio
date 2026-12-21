package com.foldledger.app.core.ai

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.net.SocketTimeoutException
import java.time.*

@RunWith(AndroidJUnit4::class)
@Config(sdk=[35])
class AiPipelineTest {
    private val today=LocalDate.of(2026,12,17)
    private val zone=ZoneId.of("Asia/Shanghai")
    private fun at(days:Long,hour:Int)=today.minusDays(days).atTime(hour,0).atZone(zone).toInstant().toEpochMilli()
    private lateinit var db:FoldLedgerDatabase
    private lateinit var ai:BillioAi
    private var config=AiConfig()
    private val calls=mutableListOf<JSONObject>()
    private var responder:(JSONObject)->JSONObject={ error("unexpected network") }
    private val yesterday=mutableListOf<Long>()
    private suspend fun seed(days:Long,category:String,name:String?,n:Long,hour:Int=12,note:String="内部备注 不外发"):Long {
        val cat=db.categoryDao().getAllActiveOnce().first { it.name==category }
        return db.transactionDao().insert(TransactionEntity(type=TransactionType.EXPENSE,amountMinor=n,
            note=note, merchant=name,occurredAtEpochMs=at(days,hour),createdAtEpochMs=at(days,hour),
            updatedAtEpochMs=at(days,hour),primaryCategoryId=cat.parentId ?: cat.id,subCategoryId=cat.id.takeIf { cat.parentId!=null }))
    }
    @Before fun setup()=runBlocking {
        db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),FoldLedgerDatabase::class.java)
            .allowMainThreadQueries().build()
        LocalLedgerRepository(db).ensureDefaultCategoriesSeeded()
        ai=BillioAi(db,{config},ToolGateway(Transport { _,p -> calls+=p; responder(p) }),{at(0,23)},{zone})
        yesterday+=seed(1,"餐饮","豌杂面",2178,18)
        yesterday+=seed(1,"餐饮","永利来",2390)
        seed(0,"餐饮","麦当劳",300)
        seed(0,"交通","停车",600)
        seed(0,"饮品","瑞幸咖啡",800)
        seed(2,"餐饮","麦记",1800,19)
        seed(8,"餐饮","美团外卖",1700)
        seed(365,"餐饮","金拱门",2400)
        Unit
    }
    @After fun close()=db.close()
    private suspend fun ask(text:String,manual:Boolean=false):ChatMessage {
        val r=ai.send(text,manual)
        val msg=requireNotNull(r.reply)
        println("CASE|$text|"+msg.source+"|"+msg.text.replace('\n',' ').replace("¥","CNY ")+"|"+msg.transactionIds.size+"|"+msg.unrecognized)
        return msg
    }
    private suspend fun check(text:String,amount:String,count:Int,scope:String=""): ChatMessage {
        val reply=ask(text)
        assertEquals(text,"query",reply.event)
        assertEquals(text,count,reply.transactionIds.size)
        val summary = reply.cardSummary.ifEmpty { reply.text }
        assertTrue(text+summary,summary.contains(amount) && summary.contains(scope))
        assertFalse(reply.text.contains("至 2026-12-16"))
        return reply
    }
    @Test fun nounOrderActionsAndTime()=runBlocking {
        for (q in listOf("吃了几次麦当劳","我吃了几次麦当劳","麦当劳吃了多少回")) check(q,"45.00",3,"全部记录 · 麦当劳")
        check("今年麦当劳吃了几次","21.00",2,"今年")
        for (q in listOf("永利来吃过几次","我吃了几次永利来","查一下永利来","永利来一共花了多少钱")) check(q,"23.90",1,"全部记录 · 永利来")
        check("最近一次麦当劳什么时候吃的","3.00",1,"距今 0 天")
        check("最贵的一顿饭是什么","24.00",1)
        for (q in listOf("我今天吃了啥","今天吃了啥")) check(q,"3.00",1,"今天")
        for (q in listOf("我昨天吃了啥","昨天吃了啥","我昨天吃了啥呀","昨天吃什么了")) {
            assertEquals(yesterday,check(q,"45.68",2,"昨天（12月16日）").transactionIds)
        }
        check("前天晚上吃的啥","18.00",1,"前天")
        check("这周吃了什么","66.68",4,"这周")
        check("今天花了啥","17.00",3)
        check("昨天花了多少钱","45.68",2)
        check("上周花了多少","17.00",1,"上周")
        check("这个月喝了几杯咖啡","8.00",1)
        check("昨天打车花了多少","打车",0)
        check("今天停车多少钱","6.00",1)
        check("这个月吃饭平均一顿多少","平均每笔 ¥16.74",5)
        check("今年在车上花了多少","6.00",1)
        check("这个月吃了几次外卖","17.00",1)
        check("第一次麦麦是哪天","24.00",1)
        check("麦当劳最便宜的是哪笔","3.00",1)
        assertTrue(calls.isEmpty())
    }
    @Test fun followUpsAndHistoryAreScoped()=runBlocking {
        check("今天吃了啥","3.00",1)
        check("那昨天呢","45.68",2,"餐饮")
        check("前天呢","18.00",1,"餐饮")
        check("一共多少钱","18.00",1,"前天")
        check("吃了几次麦当劳","45.00",3)
        check("今年呢","21.00",2,"麦当劳")
        check("那永利来呢","23.90",1,"今年")
        check("咖啡呢","8.00",1,"今年")
        check("麦当劳呢","21.00",2,"今年")
        check("全部呢","45.00",3)
        check("平均多少","15.00",3)
        check("最贵的是哪笔","24.00",1)
        check("最近一次呢","3.00",1)
        check("有哪些明细","45.00",3)
        check("去年呢","24.00",1)
        db.chatStore().clear()
        assertNotEquals("query",ask("今年呢").event)
        seed(0,"餐饮","山间小铺",975)
        assertTrue(ask("山间小铺").text.contains("想查"))
        check("查一下山间","9.75",1)
        check("查一下山间小铺店","9.75",1)
        assertTrue(calls.isEmpty())
    }
    @Test fun casualOrAmbiguousCannotWrite()=runBlocking {
        for (q in "纳尼 啊？ 卧槽 好贵 吃土了 哈喽 谢谢 牛 今天吃什么 啊 啊这 啥玩意 不会吧 真的假的 离谱 我去 什么鬼 好家伙 绝了 太贵了 好穷 破产 花超了 剁手 心疼 笑死 无语 崩溃 太难了 好饿 饿了 你好 在吗 嗨 早 早安 晚安 辛苦了 好用 真棒 厉害 666 好的 好吧 行 OK ok 嗯 哦 哈哈 哈哈哈 拜拜 你是谁 你会干嘛 你能做什么 晚上吃啥 推荐个吃的".split(" ")) {
            val r=ask(q)
            assertTrue(q,r.event.isEmpty() && !r.unrecognized && r.text.isNotBlank() && !r.text.contains("多少钱"))
        }
        val vague=ask("把去年冬天在公司附近跟朋友拼的那次不太确定是不是退了一半的账看看")
        assertTrue(vague.unrecognized)
        assertTrue(ask("刚买了耳机").text.contains("多少钱"))
        for (mark in "啥 什么 哪些 哪天 什么时候 哪笔 哪家 几 多少 谁 咋 怎么 多久 有没有 是不是 吗 ？ ?".split(" ")) {
            for (q in listOf("刚买了耳机$mark","买了耳机28$mark")) {
                val result=LocalRules.parse(q,today)
                assertTrue(q,result is Lookup || result is UnrecognizedResult && !result.unclearReason.contains("多少钱"))
            }
        }
        assertEquals(8,db.transactionDao().getAllIncludingDeleted().size)
        assertTrue(calls.isEmpty())
    }
    @Test fun standardEntriesAndCorrections()=runBlocking {
        assertEquals(3,ask("早上包子3块 中午麦当劳28 晚饭袁记云饺20").transactionIds.size)
        assertEquals("update",ask("麦当劳其实是38不是28").event)
        val move=ask("改到昨天")
        assertEquals("update",move.event)
        assertEquals(at(1,12),db.transactionDao().getByIds(move.transactionIds).single().occurredAtEpochMs)
        assertEquals("update",ask("分类改成交通").event)
        assertEquals("undo",ask("刚才那笔删掉").event)
        assertEquals("debt",ask("我借给小黄1500块").event)
        assertTrue(ask("小黄还了700块").text.contains("800.00"))
        for ((word,n) in mapOf("三块五" to 350L,"十五" to 1500L,"一百二" to 12000L,"两千" to 200000L,"２８" to 2800L))
            assertEquals(n,(LocalRules.parse("咖啡$word",today) as Record).entries.single().cents)
    }
    private fun response(message:JSONObject)=JSONObject().put("choices",JSONArray().put(JSONObject().put("message",message)))
    private fun tool(kind:String,term:String,day:String="2026-12-16",name:String="query_transactions",end:String=day):JSONObject {
        val args=JSONObject().put("kind",kind).put("term",term).put("startDate",day).put("endDate",end).put("min","").put("max","")
        val fn=JSONObject().put("name",name).put("arguments",args.toString())
        return response(JSONObject().put("tool_calls",JSONArray().put(JSONObject().put("type","function").put("id","a1").put("function",fn))))
    }
    private fun dsml(bar:String,parameters:Map<String,String>):JSONObject {
        val tag=bar+"DSML"+bar
        val fields=parameters.entries.joinToString("\n") { (key,value) ->
            "<$tag"+"parameter name=\"$key\" string=\"true\">$value</$tag"+"parameter>"
        }
        return response(JSONObject().put("content","<$tag"+"calls><$tag"+"invoke name=\"query_transactions\">"+
            fields+"</$tag"+"invoke></$tag"+"calls>"))
    }

    @Test fun phoneQueryRecoversDsmlAndPublishesOnlyFinalCard()=runBlocking {
        cloud()
        val id=seed(7,"交通",null,350000,note="手机 Pixel 9 内部备注 不外发")
        listOf("支架","贴膜","充电线","磁吸","手机壳","支架").forEachIndexed { i,name ->
            seed(i.toLong(),"交通","手机$name",listOf(2000L,2000,2000,1800,1800,1781)[i])
        }
        val range=mapOf("startDate" to "2026-12-01","endDate" to "2026-12-17")
        responder={ p ->
            assertEquals("auto",p.getString("tool_choice"))
            assertEquals(calls.first().getJSONArray("tools").toString(),p.getJSONArray("tools").toString())
            val msgs=p.getJSONArray("messages")
            assertFalse(msgs.toString().contains("DSML"))
            when(msgs.length()) {
                2 -> dsml("｜",range+("term" to "手机"))
                4 -> {
                    val data=result(p)
                    assertEquals(7,data.getInt("count"))
                    assertEquals(361381,data.getInt("amountMinor"))
                    assertEquals(7,data.getJSONArray("rows").length())
                    assertEquals(350000,data.getJSONArray("rows").getJSONObject(6).getInt("amountMinor"))
                    dsml("|",range+mapOf("terms" to """["手机","pixel","华为"]""","minAmount" to "500",
                        "maxAmount" to "4000","sortBy" to "amount_desc","excludeKeywords" to """["支架","手机壳","贴膜","磁吸","充电线"]"""))
                }
                else -> {
                    assertEquals(6,msgs.length())
                    val data=JSONObject(msgs.getJSONObject(5).getString("content"))
                    assertEquals(1,data.getInt("count"))
                    assertTrue(data.toString().contains("Pixel 9"))
                    assertFalse(data.toString().contains("内部备注"))
                    response(JSONObject().put("content","买的是 Pixel 9。"))
                }
            }
        }
        val found=ask("找具体买的手机，不要配件")
        assertEquals(listOf(id),found.transactionIds)
        assertEquals("买的是 Pixel 9。",found.text)
        assertEquals(3,calls.size)
        for(content in listOf("明白啦<｜DSML｜calls><｜DSML｜inv","<|DSML|calls>","好的")) {
            responder={ response(JSONObject().put("content",content)) }
            val msg=ask("那还有吗")
            assertTrue(msg.transactionIds.isEmpty() && msg.cardSummary.isEmpty())
            assertFalse(msg.text.contains("DSML"))
        }
        val history=ai.messages(today).first()
        assertEquals(8,history.size)
        assertFalse(history.any { "DSML" in it.text || "DSML" in it.snapshots })
    }

    @Test fun threeReadLimitSortAndExclusions()=runBlocking {
        cloud()
        val big=seed(4,"交通","Pixel 8",150000)
        seed(0,"交通","Pixel 8 充电线",200000)
        seed(1,"交通","Pixel 9",120000)
        responder={ p ->
            val msgs=p.getJSONArray("messages")
            if(msgs.length()>2) {
                val rows=JSONObject(msgs.getJSONObject(msgs.length()-1).getString("content")).getJSONArray("rows")
                assertEquals(2,rows.length())
                assertEquals(150000,rows.getJSONObject(0).getInt("netMinor"))
            }
            dsml("|",mapOf("terms" to """["pixel"]""","sortBy" to "amount_desc","excludeKeywords" to """["充电线"]"""))
        }
        val reply=ask("查一下 Pixel，不要配件")
        assertEquals(4,calls.size)
        assertEquals(big,reply.transactionIds.first())
        assertEquals(2,reply.transactionIds.size)
        assertFalse(reply.text.contains("DSML"))
    }

    @Test fun mixedProtocolRunsOnceAndPartialCannotReusePriorCard()=runBlocking {
        cloud()
        responder={ p ->
            if(p.getJSONArray("messages").length()==2) {
                val answer=tool("LIST","交通","2026-12-17")
                answer.getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                    .put("content","<｜DSML｜calls><｜DSML｜invoke")
                answer
            } else response(JSONObject().put("content","停车费。<|DSML|calls>"))
        }
        val original=ask("我今天的交通费呢")
        assertEquals("停车费。",original.text)
        assertEquals(1,original.transactionIds.size)
        assertEquals(2,calls.size)
        for(args in listOf(emptyMap(),mapOf("startDate" to "2026-12-01"))) {
            responder={ dsml("｜",args) }
            val invalid=ask("重新看看")
            assertTrue(invalid.transactionIds.isEmpty() && invalid.cardSummary.isEmpty())
            assertFalse(invalid.text.contains("DSML"))
        }
        assertEquals(4,calls.size)
    }

    @Test fun largeQueryKeepsTopThirtyWithoutChangingTotals()=runBlocking {
        cloud()
        val first=seed(40,"交通","测试大件",350000)
        repeat(31) { seed(it.toLong(),"交通","测试大件",2000) }
        responder={ p ->
            if(p.getJSONArray("messages").length()==2) dsml("|",mapOf("term" to "测试大件","sortBy" to "amount_desc"))
            else {
                val out=result(p)
                assertEquals(32,out.getInt("count"))
                assertEquals(412000,out.getInt("amountMinor"))
                assertTrue(out.getBoolean("truncated"))
                assertEquals(30,out.getJSONArray("rows").length())
                assertEquals(350000,out.getJSONArray("rows").getJSONObject(0).getInt("netMinor"))
                response(JSONObject().put("content","最大的一笔是 3500 元。"))
            }
        }
        val msg=ask("找一下测试大件")
        assertEquals(32,msg.transactionIds.size)
        assertEquals(first,msg.transactionIds.first())
    }

    private fun cloud() { config=AiConfig(key="fixture-secret",auto=true) }
    private fun result(p:JSONObject)=JSONObject(p.getJSONArray("messages").getJSONObject(3).getString("content"))
    @Test fun bothRoutesRepeatAndReturnStructuredToolResult()=runBlocking {
        val input="我昨天吃了啥呀"
        ask("哈喽")
        val first=check(input,"45.68",2)
        assertEquals(first.text,ask(input).text)
        config=AiConfig(key="fixture-secret")
        assertEquals(first.text,ask(input).text)
        assertTrue(calls.isEmpty())
        cloud()
        responder={ p ->
            assertFalse(p.toString().contains("fixture-secret"))
            assertFalse(p.toString().contains("内部备注"))
            if (p.getJSONArray("messages").length()==2) tool("LIST","吃") else {
                val summary=result(p)
                assertEquals(4568L,summary.getLong("amountMinor"))
                val rows=summary.getJSONArray("rows")
                assertEquals(2,rows.length())
                val row=rows.getJSONObject(0)
                assertEquals("餐饮",row.getString("category"))
                assertEquals("2026-12-16",row.getString("date"))
                assertEquals(2178,row.getInt("netMinor"))
                assertEquals(2178,row.getInt("amountMinor"))
                assertTrue(row.has("merchant"))
                assertEquals("永利来",rows.getJSONObject(1).getString("merchant"))
                response(JSONObject().put("content","帮你看过了，两顿一共 45.68 元。"))
            }
        }
        val replies=listOf(input,input,"昨天吃了啥","昨天吃什么了").map {
            val r=check(it,"45.68",2,"昨天（12月16日）")
            assertEquals(yesterday,r.transactionIds)
            assertEquals("cloud",r.source)
            assertTrue(r.text.startsWith("帮你看过了"))
            r.text
        }
        assertEquals(1,replies.distinct().size)
        assertEquals(8,calls.size)
        val trace=ai.lastRequest.value
        assertTrue(trace,trace.contains("cloud") && trace.contains("query_transactions") && trace.contains("2 次") &&
            !trace.contains("45.68") && !trace.contains("昨天") && !trace.contains("fixture-secret"))
    }
    @Test fun routedQuestionsAndHighConfidenceLocal()=runBlocking {
        cloud()
        val posted=ask("早上包子3块 中午麦当劳28")
        assertEquals("local",posted.source)
        assertEquals("create",posted.event)
        assertEquals("已记录 2 笔，合计 ¥31.00",posted.cardSummary)
        assertEquals(listOf(300L,2800L),db.transactionDao().getByIds(posted.transactionIds).map { it.amountMinor }.sorted())
        assertTrue(ai.lastRequest.value.contains("local") && ai.lastRequest.value.contains("0 次"))
        val undo=ask("删除上一笔")
        assertEquals("local",undo.source)
        assertEquals("undo",undo.event)
        assertEquals(posted.transactionIds.last(),undo.transactionIds.single())
        assertTrue(calls.isEmpty())
        responder={ p -> if(p.getJSONArray("messages").length()==2) tool("MAX_DAY","","2026-12-14",end="2026-12-17")
            else response(JSONObject().put("content","昨天花得最多。")) }
        assertEquals("cloud",check("这周哪天花得最多","45.68",2).source)
        responder={ p -> if(p.getJSONArray("messages").length()==2) tool("SPEND","餐饮","2026-12-14","query_summary_stats","2026-12-17") else {
            assertEquals(5,result(p).getJSONArray("rows").length())
            assertFalse(result(p).getBoolean("truncated"))
            response(JSONObject().put("content","这周吃饭花了七十来块。"))
        } }
        assertEquals("cloud",check("帮我总结下这周餐饮开销","69.68",5).source)
        assertEquals(4,calls.size)
    }

    @Test fun cloudChatsNeedNeitherLocalRecognitionNorTools()=runBlocking {
        cloud()
        val inputs=listOf("喂","oi","哈喽","谢谢","晚安","纳尼","我借给小黄1500块","小黄还了700块",
            "上一笔改成50","午饭二十五","我今天真的有点疲惫呀","我这周的麦当劳28","查午饭25","午饭25？","午饭2 5")
        responder={ p ->
            assertEquals("auto",p.getString("tool_choice"))
            assertEquals(inputs[calls.lastIndex],p.getJSONArray("messages").getJSONObject(1).getString("content"))
            response(JSONObject().put("content","在呢，慢慢说。"))
        }
        for (q in inputs) {
            val r=ask(q)
            assertEquals(q,"cloud",r.source)
            assertEquals("在呢，慢慢说。",r.text)
            assertFalse(r.unrecognized)
            assertTrue(r.transactionIds.isEmpty() && r.cardSummary.isEmpty())
            assertTrue(ai.lastRequest.value.contains("cloud") && ai.lastRequest.value.contains("1 次"))
        }
        assertEquals(inputs.size,calls.size)
        assertEquals(8,db.transactionDao().getAllIncludingDeleted().size)
    }

    @Test fun decemberThirdIsOneDayInBothModesAndCardsSurviveReload()=runBlocking {
        val q="我这个月12.3号消费了啥"
        val target=seed(14,"交通","站前停车场",1234)
        // 35 December expenses totalling 3980.83, only one on the third.
        repeat(26) { seed(10,"交通","无关商户",10000) }
        val balance=398083L-260000-4568-1700-1800-1700-1234
        seed(9,"交通","无关商户",balance)
        check("我这个月消费了啥","3,980.83",35)
        for (variant in listOf(q,"今年12.3消费了啥","我12/3消费了啥","本月12-03消费了啥","12.3号消费了啥","我这个月12月3号消费了啥")) {
            val local=check(variant,"12.34",1,"12月3日")
            assertEquals("local",local.source)
            assertEquals(listOf(target),local.transactionIds)
        }
        assertTrue(calls.isEmpty())
        cloud()
        val prose="那天就一笔，停车花了十来块。"
        responder={ p ->
            val messages=p.getJSONArray("messages")
            val system=messages.getJSONObject(0).getString("content")
            assertTrue(system,system.contains("当前日期：2026年12月17日 星期四") && system.contains("餐饮"))
            assertEquals(q,messages.getJSONObject(1).getString("content"))
            assertFalse(p.toString().contains("无关商户") || p.toString().contains("内部备注"))
            if (p.getJSONArray("messages").length()==2) {
                assertEquals(2,messages.length())
                assertFalse(system.contains("上次云端查询条件"))
                val args=JSONObject().put("startDate","2026-12-03").put("endDate","2026-12-03")
                val body=tool("LIST","")
                body.getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                    .getJSONArray("tool_calls").getJSONObject(0).getJSONObject("function").put("arguments",args.toString())
                body
            } else {
                val data=result(p)
                assertEquals(1,data.getInt("count"))
                assertEquals(1234,data.getInt("amountMinor"))
                assertEquals("2026-12-03",data.getString("startDate"))
                assertEquals("2026-12-03",data.getString("endDate"))
                val row=data.getJSONArray("rows").getJSONObject(0)
                assertEquals("站前停车场",row.getString("merchant"))
                assertEquals("交通",row.getString("category"))
                assertEquals(1234,row.getInt("netMinor"))
                assertFalse(row.has("id") || row.has("note"))
                response(JSONObject().put("content",prose))
            }
        }
        val reply=check(q,"12.34",1,"12月3日")
        assertEquals("cloud",reply.source)
        assertEquals(prose,reply.text)
        assertEquals(listOf(target),reply.transactionIds)
        assertTrue(reply.cardSummary.contains("共 1 笔"))
        assertEquals(reply,db.chatStore().reply(reply.requestId))
        assertEquals(2,calls.size)
        val trace=ai.lastRequest.value
        for (field in listOf("cloud","query_transactions","startDate=2026-12-03","endDate=2026-12-03","ms"))
            assertTrue(trace,field in trace)
        assertFalse(trace.contains("停车场") || trace.contains("12.34"))
    }

    @Test fun cloudToolWinsEvenWhenLocalDatesAndFiltersDisagree()=runBlocking {
        cloud()
        responder={ p -> if(p.getJSONArray("messages").length()==2) tool("LIST","交通","2026-12-17")
            else response(JSONObject().put("content","这笔是停车费。")) }
        val r=check("我昨天吃了啥","6.00",1,"今天")
        assertEquals("停车",db.transactionDao().getByIds(r.transactionIds).single().merchant)
        responder={p -> if (p.getJSONArray("messages").length()==2) {
            val system=p.getJSONArray("messages").getJSONObject(0).getString("content")
            assertTrue(system.contains("上次云端查询条件") && system.contains("交通"))
            tool("LIST","餐饮","2026-12-16")
        } else response(JSONObject().put("content","昨天有两笔。")) }
        assertEquals(yesterday,check("那前天呢","45.68",2,"昨天").transactionIds)
    }

    @Test fun offlineCallsAndDayBeforeYesterdayRemainLocal()=runBlocking {
        seed(2,"餐饮","测试餐厅",7384)
        seed(2,"交通","出租车",2000)
        for (settings in listOf(AiConfig(auto=true),AiConfig(key="fixture-secret",auto=false))) {
            config=settings
            val meal=check("我前天吃了啥","91.84",2,"前天（12月15日）")
            assertTrue(meal.text.contains("餐饮共 2 笔"))
            for (q in listOf("喂","oi","诶","欸","嗨","在吗","在不在","OI？")) {
                val reply=ask(q)
                assertEquals("local",reply.source)
                assertTrue(reply.text.isNotBlank() && !reply.unrecognized && !reply.text.contains("记账"))
            }
        }
        assertTrue(calls.isEmpty())
    }

    @Test fun cloudDayBeforeYesterdayUsesMealCategoryAndNet()=runBlocking {
        seed(2,"餐饮","测试餐厅",7384)
        seed(2,"交通","出租车",2000)
        cloud()
        responder={ p -> if(p.getJSONArray("messages").length()==2) tool("LIST","餐饮","2026-12-15") else {
            val data=result(p)
            assertEquals(2,data.getInt("count"))
            assertEquals(9184,data.getInt("amountMinor"))
            assertFalse(data.toString().contains("出租车"))
            response(JSONObject().put("content","前天吃了两顿，花了九十多。"))
        } }
        val reply=check("我前天吃了啥","91.84",2,"前天（12月15日）")
        assertEquals("cloud",reply.source)
        assertEquals("前天吃了两顿，花了九十多。",reply.text)
        assertEquals(2,calls.size)
    }

    @Test fun invalidDatesCannotFallBackToWholeMonth()=runBlocking {
        assertNull(QueryDates.extract("今年2.30号消费了啥",today))
        assertNull(QueryDates.extract("12/3和12/4",today))
        assertEquals(1230L,(LocalRules.parse("午饭12.3",today) as Record).entries.single().cents)
        cloud()
        responder={ tool("LIST","","2026-02-30") }
        val r=ask("我这个月12.3号消费了啥")
        assertTrue(r.unrecognized && r.transactionIds.isEmpty())
        assertTrue(ai.lastRequest.value.contains("日期参数"))
        assertEquals(1,calls.size)
    }

    @Test fun toolAliasesSafetyAndManualRetry()=runBlocking {
        cloud()
        responder={ p -> if (p.getJSONArray("messages").length()==2) {
            val body=tool("LIST","吃",if (p.toString().contains("那前天呢")) "2026-12-15" else "2026-12-16")
            val fn=body.getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                .getJSONArray("tool_calls").getJSONObject(0).getJSONObject("function")
            fn.put("arguments",fn.getString("arguments").replace("term","keyword"))
            body
        } else response(JSONObject().put("content","看过啦。")) }
        check("我昨天吃了啥呀","45.68",2)
        check("那前天呢","18.00",1)
        responder={ response(JSONObject().put("content","今天来碗热汤面吧。")) }
        assertEquals("cloud",ask("今天吃什么").source)
        responder={ p -> if (p.getJSONArray("messages").length()==2) tool("LIST","喝","2026-12-17")
            else response(JSONObject().put("content","看过啦。")) }
        check("今天喝了啥","8.00",1)
        responder={ p -> if (p.getJSONArray("messages").length()==2) tool("LIST","买","2026-12-16")
            else response(JSONObject().put("content","看过啦。")) }
        check("昨天买了什么","45.68",2)
        responder={ response(JSONObject().put("tool_calls",JSONArray().put(JSONObject().put("type","function").put("id","w")
            .put("function",JSONObject().put("name","create_transactions").put("arguments",
                JSONObject().put("note","耳机").put("date","2026-12-17").put("direction","EXPENSE").put("amount","28").toString()))))) }
        assertTrue(ask("我买了耳机28吗").unrecognized)
        assertEquals(8,db.transactionDao().getAllIncludingDeleted().size)
    }
    @Test fun emptyRetryAndCloudFailuresAreExplicit()=runBlocking {
        val q="昨天打车花了多少"
        assertTrue(ask(q).unrecognized)
        config=AiConfig(key="fixture-secret")
        assertTrue(ask(q).unrecognized)
        assertTrue(calls.isEmpty())
        responder={ p -> if (p.getJSONArray("messages").length()==2) tool("SPEND","打车",name="query_summary_stats") else response(JSONObject().put("content","看过啦。")) }
        assertEquals("cloud",ask(q,true).source)
        cloud()
        assertEquals("cloud",ask(q).source)
        assertEquals(4,calls.size)
        val input="我昨天吃了啥呀"
        for ((code,reason) in mapOf(401 to "Key",402 to "余额",404 to "模型",429 to "频繁",500 to "500",0 to "超时",-1 to "格式",-2 to "指令")) {
            responder={ when(code) {
                0 -> throw SocketTimeoutException()
                -1 -> JSONObject()
                -2 -> response(JSONObject())
                else -> throw Clarify(connectionError(config,code))
            } }
            val r=ask(input)
            assertEquals("cloud",r.source)
            assertTrue(r.text,r.text.contains(reason) && !r.text.contains("多少钱"))
            assertTrue(ai.lastRequest.value.contains(reason))
        }
        responder={ p -> if(p.getJSONArray("messages").length()==2) tool("LIST","餐饮") else throw SocketTimeoutException() }
        val r=check(input,"45.68",2)
        assertTrue(r.text.contains("超时"))
        assertEquals(8,db.transactionDao().getAllIncludingDeleted().size)
    }
}
