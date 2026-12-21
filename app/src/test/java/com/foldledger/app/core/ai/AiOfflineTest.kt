package com.foldledger.app.core.ai

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionType
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk=[35])
class AiOfflineTest {
    private val today=LocalDate.of(2026,12,17)
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private val model by lazy {
        val bytes=context.assets.open("ai/intent_weights.json").use { it.readBytes() }
        assertTrue(bytes.size<500000)
        TinyIntentClassifier(bytes.decodeToString())
    }
    private fun tags(s:String,lex:Lexicon=Lexicon.empty)=OrthogonalTagger.tag(NaturalText(s),lex)
    private fun parse(s:String)=LocalRules.parse(s,today,model={ model })

    @Test fun spansCoverageAndRoutes() {
        val text="我这个月12.3号消费了啥"
        val result=tags(text)
        assertEquals(0,result.uncovered)
        assertEquals("12.3号",result.effectiveTime?.text)
        assertEquals(listOf(Slot.NOISE,Slot.TIME_COARSE,Slot.TIME_FINE,Slot.ACTION,Slot.QUERY_STAT),result.tags.map { it.slot })
        for (tag in result.tags) assertEquals(tag.text,text.substring(tag.start,tag.end))
        assertTrue(result.tags.zipWithNext().all { (a,b) -> a.end<=b.start })
        val q=parse(text) as Lookup
        assertEquals(today.withDayOfMonth(3),q.start)
        assertEquals(q.start.plusDays(1),q.end)
        assertEquals("餐饮",(parse("昨天吃了啥呀") as Lookup).term)
        assertEquals("麦当劳",(parse("吃了几次麦当劳") as Lookup).term)
        assertEquals(1900,(parse("吃了几次麦当劳") as Lookup).start.year)
        assertEquals(today.minusDays(1),(LocalRules.parse("那昨天呢",today,q) as Lookup).start)
        assertEquals(today.minusDays(2),(parse("这个月前天吃了啥") as Lookup).start)
        assertEquals(today.minusDays(6),(parse("今年最近7天吃了啥") as Lookup).start)
        assertTrue(tags("午饭十二元三角五分").has(Slot.AMOUNT))
        assertEquals(Route.IOU, DecisionTable.decide(tags("我借给小张500"),null){null})
        assertEquals(Route.RECEIVABLE, DecisionTable.decide(tags("甲方星河300未结款"),null){null})
        assertEquals(Route.EDIT_OR_UNDO_LAST,DecisionTable.decide(tags("撤销上一笔"),null){null})
        for (s in listOf("麦当劳","这周","餐饮")) assertTrue((parse(s) as UnrecognizedResult).unclearReason.contains("想查"))
    }

    @Test fun conflictsAndLongModifiersAreNotGuessed() {
        for (s in listOf("我这个月12.3号跟老王拼单那笔退了没","我昨天在遥远陌生的小巷最里面拐角处吃了啥",
            "昨天前天吃了啥","今年和去年都买了啥","查一下咖啡25","麦当劳和肯德基吃了几次")) {
            val r=parse(s)
            assertTrue("$s => $r",r is UnrecognizedResult && !r.unclearReason.contains("多少钱"))
        }
        val long=tags("我这个月12.3号跟老王拼单那笔退了没")
        assertTrue(long.residual.isNotEmpty() && long.uncovered>4)
    }

    @Test fun kotlinSoftmaxAndClassifierArbitration() {
        for (s in listOf("喂","oi","花超了","花太多了","钱包瘪了")) {
            val p=model.predict(s)
            assertEquals(s,IntentClass.CHITCHAT,p.label)
            assertTrue(p.confidence>0.8)
            assertEquals(1.0,p.probabilities.sum(),1e-9)
            assertTrue(s,parse(s) is ChitChat)
        }
        assertTrue(LocalRules.parse("钱包瘪了",today) is UnrecognizedResult)
        assertTrue(parse("帮我搞一下") is UnrecognizedResult)
        assertTrue(parse("那个") is UnrecognizedResult)
        for (s in listOf("喵哒","abcd","随便")) assertTrue(s,parse(s) is UnrecognizedResult)
        assertTrue(LocalRules.parse("上周花在交通上的钱",today) is UnrecognizedResult)
        assertEquals("交通",(parse("上周花在交通上的钱") as Lookup).term)
        assertTrue(LocalRules.parse("午饭25",today,model={ error("strong rule must skip prediction") }) is Record)
        assertTrue(LocalRules.parse("我前天吃了啥",today,model={ error("strong rule must skip prediction") }) is Lookup)
    }

    @Test fun shortInputInferenceBudget() {
        val texts=listOf("喂","oi","花太多了","昨天吃了啥呀","我这个月12.3号消费了啥","帮我看看昨天那笔是不是退款了")
        repeat(300) { model.predict(texts[it%texts.size]) }
        val ns=LongArray(1800) { i ->
            val start=System.nanoTime()
            model.predict(texts[i%texts.size])
            System.nanoTime()-start
        }.sorted()
        println("KOTLIN_INFERENCE n="+ns.size+" p50_us="+ns[900]/1000+" p95_us="+ns[1710]/1000+" mean_us="+ns.average()/1000)
        assertTrue(ns[1710]<5_000_000 && ns.average()<5_000_000)
    }

    private fun database()=Room.inMemoryDatabaseBuilder(context,FoldLedgerDatabase::class.java)
        .allowMainThreadQueries().build()

    private suspend fun inMemory(test:suspend (FoldLedgerDatabase)->Unit) {
        val db=database()
        try { test(db) } finally { db.close() }
    }

    @Test fun categoriesContactsAndSubscriptionsAreSeparate()=runBlocking {
        inMemory { db ->
            LocalLedgerRepository(db).ensureDefaultCategoriesSeeded()
            val ai=BillioAi(db)
            assertEquals("debt",ai.send("我借给小周80").reply?.event)
            assertEquals("debt",ai.send("你好星河300元未结款").reply?.event)
            assertNotNull(ai.send("买了一个月ChatGPT Plus会员110块").reply?.subscriptionId)
            val words=LedgerDictionary(db).snapshot()
            assertEquals(Slot.CATEGORY,words["正餐"])
            assertEquals(Slot.COUNTERPARTY,words["小周"])
            assertEquals(Slot.COUNTERPARTY,words["星河"])
            assertEquals(Slot.SUBSCRIPTION,words["ChatGPT Plus"])
            val query=LocalRules.parse("查一下ChatGPT Plus的订阅",today,lexicon=words) as Lookup
            assertEquals(QueryKind.SUBS,query.kind)
            assertEquals("ChatGPT Plus",query.term)
        }
    }

    @Test fun insertedRenamedAndDeletedMerchantsRefreshDictionary()=runBlocking {
        inMemory { db ->
            LocalLedgerRepository(db).ensureDefaultCategoriesSeeded()
            val category=db.categoryDao().getAllActiveOnce().first { it.name=="餐饮" }
            val dictionary=LedgerDictionary(db)
            val before=dictionary.snapshot()
            assertEquals(Slot.CATEGORY,before["餐饮"])
            assertSame(before,dictionary.snapshot())
            val now=System.currentTimeMillis()-10000
            val row=TransactionEntity(type=TransactionType.EXPENSE,amountMinor=940,primaryCategoryId=category.id,
                note="晨间小笼包",merchant="月影7号铺",occurredAtEpochMs=now,createdAtEpochMs=now,updatedAtEpochMs=now)
            val id=db.transactionDao().insert(row)
            suspend fun awaitWord(text:String,type:Slot?)=withTimeout(5000) {
                while (dictionary.snapshot()[text]!=type) delay(10)
                dictionary.snapshot()
            }
            val latest=awaitWord("月影7号铺",Slot.MERCHANT)
            assertEquals(Slot.ITEM,latest["晨间小笼包"])
            val ai=BillioAi(db)
            assertTrue(ai.send("月影7号铺").unclear!!.unclearReason.contains("想查"))
            assertEquals(listOf(id),ai.send("查一下月影7号铺").reply!!.transactionIds)
            db.transactionDao().update(row.copy(id=id,merchant="临江早餐铺",updatedAtEpochMs=now+1))
            val renamed=awaitWord("临江早餐铺",Slot.MERCHANT)
            assertNull(renamed["月影7号铺"])
            db.transactionDao().softDelete(id,now+2)
            assertNull(awaitWord("临江早餐铺",null)["晨间小笼包"])
        }
    }

    @Test fun maskedQueuePersistsRollsReviewsAndClears() {
        val file=File(context.noBackupFilesDir,"samples-test.json")
        val queue=DistillationQueue(file)
        val lex=Lexicon(mapOf("老王" to Slot.COUNTERPARTY,"月影店" to Slot.MERCHANT))
        val raw="12.3号我借给老王123.45元 在月影店 订单2026121712345678 未知人阿华 13812345678 6222000099887766"
        queue.add(tags(raw,lex),IntentClass.UNKNOWN,1700000000000)
        val state=DistillationQueue(file).read()
        val line=state.preview()
        for (token in listOf("<DATE>","<PERSON>","<NUM>","<MERCHANT>")) assertTrue(line,line.contains(token))
        for (secret in listOf("老王","月影店","阿华","123.45","12.3","13812345678","6222000099887766","2026121712345678")) {
            assertFalse(line.contains(secret))
            assertFalse(file.readText().contains(secret))
        }
        assertEquals("local_unknown",JSONObject(line).getString("source"))
        val fixed=queue.review(0,state.rows.single(),IntentClass.DEBT_OR_SUB)
        assertTrue(fixed.rows.single().reviewed)
        assertEquals("DEBT_OR_SUB",JSONObject(fixed.preview()).getString("label"))
        queue.enabled(false)
        assertFalse(DistillationQueue(file).read().enabled)
        queue.add(tags("喂"),IntentClass.CHITCHAT,2)
        assertEquals(1,queue.read().rows.size)
        queue.enabled(true)
        assertTrue(DistillationQueue(file).read().enabled)
        val tagged=tags("某人花了88")
        repeat(202) { queue.add(tagged,IntentClass.QUERY,it.toLong()) }
        val rows=queue.read()
        assertEquals(200,rows.rows.size)
        assertEquals(2L,rows.rows.first().timestamp)
        assertEquals(200,rows.preview().lines().size)
        queue.clear()
        assertTrue(queue.read().rows.isEmpty())
        assertFalse(file.readText().contains("normalizedPattern"))
    }

    @Test fun onlyFailuresAndResolvedToolsEnterSamples()=runBlocking {
        inMemory { db ->
            val queue=DistillationQueue(File(context.noBackupFilesDir,"pipeline-samples.json"))
            var config=AiConfig()
            val client=ToolGateway(Transport { _,body ->
                val msg=if (body.getJSONArray("messages").length()==2) {
                    val fn=JSONObject().put("name","query_transactions").put("arguments",
                        JSONObject().put("startDate","2026-12-03").put("endDate","2026-12-03").toString())
                    JSONObject().put("tool_calls",JSONArray().put(JSONObject().put("type","function").put("id","a").put("function",fn)))
                } else JSONObject().put("content","没找到匹配项。")
                JSONObject().put("choices",JSONArray().put(JSONObject().put("message",msg)))
            })
            val ai=BillioAi(db,{config},client,samples=queue)
            val s="我这个月12.3号跟老王拼单那笔退了没"
            assertNotNull(ai.send(s).unclear)
            ai.send("喂")
            assertEquals(1,queue.read().rows.size)
            config=AiConfig(key="fixture-secret",auto=true)
            assertEquals("cloud",ai.send(s).reply!!.source)
            ai.send("昨天吃了啥")
            val samples=queue.read()
            assertEquals(listOf("local_unknown","cloud_rescued"),samples.rows.map { it.source })
            assertEquals(IntentClass.QUERY,samples.rows.last().label)
            assertFalse(samples.preview().contains("老王"))
        }
    }
}
