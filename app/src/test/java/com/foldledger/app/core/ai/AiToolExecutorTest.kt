package com.foldledger.app.core.ai

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.*

@RunWith(AndroidJUnit4::class)
@Config(sdk=[35])
class AiToolExecutorTest {
    private lateinit var db:FoldLedgerDatabase
    private val today=LocalDate.of(2026,12,17)
    private val now=today.atTime(23,30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val never=ToolGateway(Transport { _,_ -> error("unexpected network") })
    private var answer=""
    private val device=object:DeviceInference {
        override fun current()="q06"
        override suspend fun respond(id:String,system:String,prompt:String):String {
            assertTrue(system.contains("2026年12月17日 星期四"))
            return if(prompt.startsWith("问题：")) "给你整理好了。" else answer
        }
    }
    private fun ai(d:DeviceInference=device)=BillioAi(db,{AiConfig(key="private-key",auto=true)},never,{now},device=d)
    @Before fun start() {
        db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),FoldLedgerDatabase::class.java)
            .allowMainThreadQueries().build()
        runBlocking { LocalLedgerRepository(db).ensureDefaultCategoriesSeeded() }
    }
    @After fun close()=db.close()

    @Test fun deviceBatchRefundAndDailyTrendUseSameEventsAndCard()=runBlocking {
        val bot=ai()
        answer="""{"name":"create_transactions","arguments":{"entries":[
          {"note":"午饭","amount":"80","direction":"EXPENSE","offset":"30","aa":true,"date":"2026-12-16","hour":12},
          {"note":"打车","amount":"40","direction":"EXPENSE","offset":"10","date":"2026-12-17"}]}}"""
        val proposal=requireNotNull(bot.send("昨天午饭80 AA收回30 今天打车40退款10").proposal)
        assertTrue(db.transactionDao().getAllIncludingDeleted().isEmpty())
        val event=async(start=CoroutineStart.UNDISPATCHED) { bot.highlights.first() }
        val write=requireNotNull(bot.confirm(proposal.id).reply)
        assertEquals("device",write.source)
        assertEquals("给你整理好了。",write.text)
        assertEquals(4,write.transactionIds.size)
        assertEquals(write.transactionIds,withTimeout(3000){ event.await() }.transactionIds)
        assertTrue(write.cardSummary.contains("50.00"))
        assertTrue(write.cardSummary.contains("30.00"))
        assertTrue(runCatching { bot.confirm(proposal.id) }.isFailure)
        answer="""{"name":"query_summary_stats","arguments":{"kind":"DAILY","startDate":"2026-12-16","endDate":"2026-12-17"}}"""
        val query=requireNotNull(bot.send("这两天支出趋势").reply)
        assertEquals(2,query.transactionIds.size)
        for (s in listOf("80.00","2026-12-16","50.00","2026-12-17","30.00")) assertTrue(query.cardSummary,query.cardSummary.contains(s))
        assertTrue(bot.lastRequest.value.contains("device"))
        assertTrue(bot.lastRequest.value.contains("HTTP 尝试 0 次"))
        val local=BillioAi(db,clock={now})
        assertEquals(query.transactionIds,local.send("这个月花了多少").reply!!.transactionIds)
    }

    @Test fun deviceQueriesAndEditsAndSubscription()=runBlocking {
        val bot=ai()
        suspend fun write(text:String,name:String,args:String):ChatMessage {
            answer="""{"name":"$name","arguments":$args}"""
            val turn=bot.send(text)
            assertNotNull(turn.toString(),turn.proposal)
            return requireNotNull(bot.confirm(turn.proposal!!.id).reply)
        }
        val first=write("午饭25","create_transactions","""{"entries":[{"note":"午饭","direction":"EXPENSE","amount":"25"}]}""")
        val edit="update_or_undo_last_transaction"
        val moved=write("上一笔改到12月3日",edit,"""{"undo":false,"date":"2026-12-03"}""")
        assertEquals(first.transactionIds,moved.transactionIds)
        answer="""{"name":"query_transactions","arguments":{"term":"吃","startDate":"2026-12-03","endDate":"2026-12-03"}}"""
        val q=bot.send("我这个月12.3号吃了啥").reply!!
        assertEquals(first.transactionIds,q.transactionIds)
        assertTrue(q.cardSummary.contains("12月3日"))
        assertEquals("update",write("上一笔改成交通",edit,"""{"undo":false,"category":"交通"}""").event)
        assertEquals("update",write("上一笔改成38",edit,"""{"undo":false,"amount":"38"}""").event)
        assertEquals("undo",write("撤销上一笔",edit,"""{"undo":true}""").event)
        val sub=write("订阅月卡星河会员30提前提醒","record_subscription",
            """{"name":"星河","amount":"30","date":"2026-12-17","cycle":"MONTH","remind":true}""")
        val row=db.subscriptionDao().get(sub.subscriptionId!!)!!
        assertEquals("1",row.reminderDays)
        assertEquals(today.plusMonths(1),LocalDate.ofEpochDay(row.nextDueDay))
        answer="""{"name":"query_pending_debts_and_subs","arguments":{"kind":"SUBS","startDate":"2027-01-01","endDate":"2027-01-31"}}"""
        assertTrue(bot.send("下月订阅").reply!!.cardSummary.contains("星河"))
    }

    @Test fun deviceInvalidToolNeverPostsOrLeaks()=runBlocking {
        val bot=ai()
        for(bad in listOf("{broken","[]","""{"name":"create_transactions","arguments":{"note":"午饭","direction":"EXPENSE","amount":"50"}}""")) {
            answer=bad
            assertNotNull(bot.send("午饭25").unclear)
        }
        for(raw in listOf("小陈还了我50","甲方小陈结了50","我转给小陈50","我借给小陈50")) {
            answer="""{"name":"create_transactions","arguments":{"note":"小陈","direction":"EXPENSE","amount":"50"}}"""
            assertNotNull(raw,bot.send(raw).unclear)
        }
        answer="我在呢。"
        assertEquals(answer,bot.send("喂").reply!!.text)
        assertTrue(db.transactionDao().getAllIncludingDeleted().isEmpty())
    }

    @Test fun balanceIsSeparateFromSettlementAndSpending()=runBlocking {
        val exec=BillioAiToolExecutor(db,{now},ZoneId::systemDefault,{})
        val kind=com.foldledger.app.core.database.entity.MoneyFlowItemKind.LENT_OUT
        for((i,n) in listOf(10000L,3000L,1000L).withIndex()) {
            val card=exec.execute("合成借还",Debt("小陈",n,kind,today,i>0),"debt$i","device").first
            assertEquals(listOf(10000L,7000L,6000L)[i],card.balance)
        }
        val spend=exec.execute("统计",Lookup(QueryKind.SPEND,today,today.plusDays(1)),"spend","local")
        assertEquals(0,spend.first.count)
    }
}
