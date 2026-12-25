package com.foldledger.app.core.ai

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.data.RefundRepository
import com.foldledger.app.core.data.moneyflow.MoneyFlowRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.*
import com.foldledger.app.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.*

@RunWith(AndroidJUnit4::class)
@Config(sdk=[35])
class AiLedgerTest {
    private lateinit var db: FoldLedgerDatabase
    private lateinit var ai: BillioAi
    private val day=LocalDate.now().minusDays(1)
    private var now=day.atTime(23,30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun offline()=BillioAi(db,gateway=ToolGateway(Transport { _,_ -> error("offline") }),clock={now})
    @Before fun start() {
        db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),FoldLedgerDatabase::class.java).allowMainThreadQueries().build()
        runBlocking { LocalLedgerRepository(db).ensureDefaultCategoriesSeeded() }
        ai=offline()
    }
    @After fun close()=db.close()
    private suspend fun ok(text:String):ChatMessage {
        val r=ai.send(text)
        assertNull(text+" -> "+r.unclear,r.unclear)
        return requireNotNull(r.reply)
    }
    private suspend fun active()=db.transactionDao().getAllIncludingDeleted().filterNot { it.isDeleted }
    @Test fun explicitlyRepeatedRelativeDatesAreNotCumulative()=runBlocking {
        val posted=ok("昨天豌杂面21.78 昨天午饭永利来23.90")
        val rows=active()
        assertEquals(2,rows.size)
        assertTrue(rows.all { Instant.ofEpochMilli(it.occurredAtEpochMs).atZone(ZoneId.systemDefault()).toLocalDate()==day.minusDays(1) })
        repeat(2) {
            val query=ok("我昨天吃了啥呀")
            assertEquals(posted.transactionIds.toSet(),query.transactionIds.toSet())
            assertTrue(query.text,query.text.contains("45.68"))
        }
        val mixed=LocalRules.parse("昨天包子3 午饭麦当劳28 前天打车10 昨天停车8 今天咖啡9",day) as Record
        assertEquals(listOf(1L,1L,2L,1L,0L).map(day::minusDays),mixed.entries.map { it.day })
    }

    @Test fun spokenMealCountAndMerchantQueriesAreOfflineAndReadOnly()=runBlocking {
        ok("中午麦当劳28 晚饭袁记云饺20")
        ok("咖啡12")
        val meals=ok("我今年吃了多少次饭")
        assertEquals(2,meals.transactionIds.size)
        assertTrue(meals.text,meals.text.contains("48.00"))
        assertEquals(1,ok("吃了几次麦当劳").transactionIds.size)
        assertNotNull(ai.send("帮我看看麦当劳28").unclear)
        assertEquals(3,active().size)
    }

    @Test fun replyActionsAreBoundToExactVersionAndNeverFallBackToLast()=runBlocking {
        val batch=ok("早上包子3块 中午麦当劳28 晚饭袁记云饺20")
        val newer=ok("打车19")
        val target=batch.transactionIds[1]
        val changed=ai.changeCard(batch.requestId,target,3800).reply!!
        assertEquals(3800L,active().single { it.id==target }.amountMinor)
        assertTrue(runCatching { ai.changeCard(batch.requestId,target,null) }.exceptionOrNull() is Clarify)
        assertTrue(runCatching { ai.changeCard(changed.requestId,newer.transactionIds.single(),null) }.exceptionOrNull() is Clarify)
        assertEquals("undo",ai.changeCard(changed.requestId,target,null).reply!!.event)
        assertTrue(runCatching { ai.changeCard(changed.requestId,target,null) }.exceptionOrNull() is Clarify)
        assertEquals(3,active().size)
        assertEquals(1900L,active().single { it.id==newer.transactionIds.single() }.amountMinor)
        val aa=ok("买衣服399退了100")
        assertTrue(runCatching { ai.changeCard(aa.requestId,aa.transactionIds.first(),null) }.exceptionOrNull() is Clarify)
    }

    @Test fun batchEditUndoAndIdempotency()=runBlocking {
        val event=async(start=CoroutineStart.UNDISPATCHED) { ai.highlights.first() }
        val three=ok("早上包子3块 中午麦当劳28 晚饭袁记云饺20")
        assertEquals(three.transactionIds,event.await().transactionIds)
        assertEquals(3,active().size)
        assertEquals(3,ai.send("早上包子3块 中午麦当劳28 晚饭袁记云饺20",request=three.requestId).reply!!.transactionIds.size)
        ai=offline()
        ok("麦当劳其实是38不是28")
        assertEquals(3800L,active().single { it.note=="麦当劳" }.amountMinor)
        ok("刚才那笔改成交通")
        val row=active().single { it.note=="麦当劳" }
        assertEquals("交通",db.categoryDao().getById(row.primaryCategoryId)?.name)
        ok("刚才那笔删掉")
        assertEquals(2,active().size)
        assertNotNull(ai.send("撤销").unclear)
        assertNotNull(ai.send("打车19 早餐2 随便100").unclear)
        assertEquals(2,active().size)
    }
    @Test fun threeDirectionsAndPartialSettlements()=runBlocking {
        ok("我借给小黄1500块")
        ok("帮小黄垫付200")
        ok("向老王借了500")
        ok("向小黄借了600")
        assertTrue(ok("小黄还了700块").text.contains("1,000.00"))
        assertTrue(ok("小黄还了500").text.contains("500.00"))
        assertTrue(ok("我还了老王300").text.contains("200.00"))
        assertTrue(ok("现在还有谁欠我钱").text.contains("500.00"))
        assertTrue(ok("我欠谁钱").text.contains("800.00"))
        assertNotNull(ai.send("小黄还了600").unclear)
        assertEquals(0,active().size)
        ok("你好关键帧3000元未结款")
        assertEquals(0,active().size)
        assertTrue(ok("关键帧结了2000").text.contains("1,000.00"))
        assertTrue(ok("甲方还有多少未结款").text.contains("1,000.00"))
        assertEquals(200000L,active().single().amountMinor)
        assertNotNull(ai.send("关键帧还了100").unclear)
        assertNotNull(ai.send("小黄结了300").unclear)
        assertEquals(1,active().size)
    }
    @Test fun sameNamesCannotBeGuessed()=runBlocking {
        val repo=MoneyFlowRepository(db)
        repeat(2) { repo.createContact("小黄") }
        assertNotNull(ai.send("我借给小黄30").unclear)
        assertEquals(0,repo.getSnapshotOnce().allItems.size)
    }
    @Test fun refundAndAaReduceNetNotIncome()=runBlocking {
        ok("晚上请客吃火锅268，朋友AA转了我134")
        ok("买衣服399退了100")
        val projection=RefundRepository(db).read()
        assertEquals(2,projection.refunds.size)
        assertEquals(43300L,active().filter { it.type==TransactionType.EXPENSE }.sumOf { projection.netFor(it) })
        assertTrue(ok("今天花了多少").text.contains("433.00"))
        assertEquals(0,ok("今天收入多少").transactionIds.size)
        assertNotNull(ai.send("撤销").unclear)
    }
    @Test fun subscriptionLinkedOnceAndReminderOptIn()=runBlocking {
        val id=requireNotNull(ok("买了一个月ChatGPT Plus会员110块").subscriptionId)
        val dao=db.subscriptionDao()
        assertEquals("ChatGPT Plus",dao.get(id)?.name)
        assertEquals(day.plusMonths(1).toEpochDay(),dao.get(id)?.nextDueDay)
        assertFalse(ai.reminders().first().getValue(id))
        ai.reminder(id,true)
        assertTrue(ai.reminders().first().getValue(id))
        assertNotNull(ai.send("买了一个月ChatGPT Plus会员110块").unclear)
        assertNotNull(ai.send("续费了Spotify年卡").unclear)
        assertEquals(1,dao.renewals().size)
        assertEquals(active().single().id,dao.renewals().single().transactionId)
        ok("续费了Spotify年卡200")
        assertEquals("YEAR",dao.subscriptions().single { it.name=="Spotify" }.cycle)
    }
    @Test fun merchantItemsAndAmbiguousInputs()=runBlocking {
        ok("麦当劳18 麦当劳29 麦当劳20")
        val result=ok("今年吃了多少次麦当劳，一共花了多少")
        assertTrue(result.text,result.text.contains("3 笔") && result.text.contains("67.00"))
        assertEquals(2,ai.welcome().prompts.size)
        ok("昨天买耳机900")
        val whenBought=ok("耳机什么时候买的").text
        assertTrue(whenBought,whenBought.contains(dateLabel(day.minusDays(1),day,day)) && whenBought.contains("距今 1 天"))
        val sale=ok("咸鱼把旧耳机出掉了450")
        assertTrue(sale.text,sale.text.contains("2 天") && sale.text.contains("净成本 ¥450.00"))
        assertEquals(2,db.lifecycleDao().links().size)
        assertTrue(ok("耳机什么时候买的").text.contains("购入 ¥900.00"))
        ok("给车换雨刮80")
        assertTrue(ok("车子一共花了多少钱").text.contains("80.00"))
        ok("前天买充电宝269")
        assertTrue(ok("前阵子两三百的充电宝哪天买的").text.contains("269.00"))
    }
    @Test fun newDayHistoryAndNoRequests()=runBlocking {
        assertFalse(ai.hasChatToday.first())
        ok("你好")
        assertTrue(ai.hasChatToday.first())
        assertEquals(day.toString(),ai.lastActiveChatDate.first())
        now+=3600000
        assertFalse(ai.hasChatToday.first())
        assertNotNull(ai.send("帮我看看",manualCloud=true).unclear)
        assertEquals(2,ai.history().first().size)
        assertEquals(2,ai.messages(day).first().size)
    }
    @Test fun collisionsAndRollback()=runBlocking {
        val row=ok("麦当劳28")
        assertNotNull(ai.send("包子3 麦当劳28").unclear)
        assertEquals(row.transactionIds,active().map { it.id })
        val old=active().single()
        LocalLedgerRepository(db).updateTransaction(old.id,old.type,3600,old.primaryCategoryId,old.subCategoryId,old.note,old.occurredAtEpochMs)
        assertNotNull(ai.send("撤销").unclear)
        assertEquals(3600L,active().single().amountMinor)
    }

    @Test fun scheduledAndPaymentQueueStayUntouched()=runBlocking {
        val category=db.categoryDao().getAllActiveOnce().first { it.name=="餐饮" && it.parentId==null }
        val rule=ScheduledTransactionEntity(title="早餐",amountMinor=1000,primaryCategoryId=category.id,nextRunDay=day.toEpochDay())
        val scheduled=db.scheduledTransactionDao()
        val rid=scheduled.insertRule(rule)
        val pending=PendingAutoRecordEntity(sourcePackage="synthetic",ruleId="fixture",detectedType=TransactionType.EXPENSE,
            amountMinor=1900,dedupKey="fixture",detectedAtEpochMs=now,updatedAtEpochMs=now)
        val pid=db.pendingAutoRecordDao().insert(pending)
        assertNotNull(ai.send("包子10").unclear)
        assertNotNull(ai.send("咖啡19").unclear)
        assertTrue(active().isEmpty())
        assertEquals(rule.copy(id=rid),scheduled.getRuleById(rid))
        assertEquals(pending.copy(id=pid),db.pendingAutoRecordDao().getById(pid))
    }
    @Test fun conversationDetachesAfterLedgerReplacementAndCanBeClearedSeparately()=runBlocking {
        ok("包子3")
        db.chatStore().detachAfterReplacement()
        assertEquals(2,ai.messages(day).first().size)
        assertTrue(ai.messages(day).first().last().transactionIds.isEmpty())
        assertNotNull(ai.send("刚才那笔删掉").unclear)
        com.foldledger.app.ui.data.clearSelected(db,setOf(com.foldledger.app.ui.data.ClearPart.AI))
        assertFalse(ai.hasChatToday.first())
        assertEquals(1,active().size)
    }
    @Test fun pendingSubscriptionOnlyCountsAutomaticDebits()=runBlocking {
        val id=requireNotNull(ok("买了一个月ChatGPT Plus会员110块").subscriptionId)
        val dao=db.subscriptionDao()
        val monday=day.plusDays(8L-day.dayOfWeek.value)
        val value=dao.get(id)!!.copy(nextDueDay=monday.toEpochDay())
        dao.update(value)
        assertTrue(ok("下周有哪些订阅要扣费").text.contains("没有"))
        dao.update(value.copy(autoRenew=true))
        assertTrue(ok("下周有哪些订阅要扣费").text.contains("110.00"))
        assertEquals(1,dao.renewals().size)
    }
    @Test fun repaymentRespectsDisabledIncomeAndBounds()=runBlocking {
        val flow=MoneyFlowRepository(db)
        val id=flow.createContact("小白",kind=MoneyFlowContactKind.CLIENT)
        flow.createItem(id,MoneyFlowItemKind.RECEIVABLE,MoneyFlowSubType.COMMERCIAL,9000,now-1,autoRecordIncome=false)
        ok("小白结了30")
        assertEquals(6000L,flow.getSnapshotOnce().totalReceivableRemainingMinor)
        assertTrue(active().isEmpty())
        assertNotNull(ai.send("小白结了61").unclear)
    }
    private fun response(message:JSONObject)=JSONObject().put("choices",JSONArray().put(JSONObject().put("message",message)))
    private fun tool(name:String,args:JSONObject)=response(JSONObject().put("tool_calls",JSONArray().put(
        JSONObject().put("id","c1").put("type","function").put("function",JSONObject().put("name",name).put("arguments",args.toString())))))
    private fun queryArgs(date:LocalDate)=JSONObject().put("kind","SPEND").put("term","").put("start",date.toString()).put("end",date.toString()).put("min","").put("max","")
    @Test fun manualRetryOfSameQuestionUsesOnlyLocalAmounts()=runBlocking {
        ok("麦当劳28")
        var config=AiConfig()
        var calls=0
        ai=BillioAi(db,{config},ToolGateway(Transport { _,body ->
            calls++
            if(body.getJSONArray("messages").length()==2) tool("query_summary_stats",queryArgs(day))
            else response(JSONObject().put("content","查好了。"))
        }),{now})
        val question="算算我今天的小金库支出"
        assertNotNull(ai.send(question).unclear)
        assertEquals(0,calls)
        config=AiConfig(key="fixture")
        val retried=ai.send(question,manualCloud=true).reply!!
        assertEquals(2,calls)
        assertEquals("cloud",retried.source)
        assertTrue(retried.cardSummary.contains("28.00"))
        assertEquals(1,retried.transactionIds.size)
        assertEquals(1,active().size)
    }

    @Test fun cloudOnlyReceivesPromptAndSummaryAndNeverControlsAmounts()=runBlocking {
        ok("麦当劳28")
        val config=AiConfig(key="fake-testing",auto=true)
        var calls=0
        val client=ToolGateway(Transport { _,payload ->
            calls++
            assertFalse(payload.toString().contains("麦当劳"))
            assertFalse(payload.toString().contains(config.key))
            if(payload.getJSONArray("messages").length()==2) {
                val toolNames=payload.getJSONArray("tools").let { tools ->
                    (0 until tools.length()).map { tools.getJSONObject(it).getJSONObject("function").getString("name") }
                }
                assertEquals(15,toolNames.distinct().size)
                assertTrue(toolNames.containsAll(listOf(NET_WORTH,INTEREST,INTERNAL,POCKET_PAY,CLAIM_QUERY,CLAIM_MARK,CLAIM_SETTLE)))
                tool("query_summary_stats",queryArgs(day))
            } else {
                assertTrue(payload.toString().contains("2800"))
                response(JSONObject().put("content","你花了99999元"))
            }
        })
        ai=BillioAi(db,{config},client,{now})
        assertEquals(0,calls)
        val reply=ok("算算我今天的小金库支出")
        assertEquals("你花了99999元",reply.text)
        assertTrue(reply.cardSummary.contains("28.00"))
        assertFalse(reply.cardSummary.contains("99999"))
        assertEquals(2,calls)
        assertEquals("cloud",reply.source)
    }
    @Test fun toolReportsOriginalAndRefundAdjustedAmountsSeparately()=runBlocking {
        ok("买衣服399退了100")
        val config=AiConfig(key="fixture",auto=true)
        val client=ToolGateway(Transport { _,body ->
            if(body.getJSONArray("messages").length()==2) tool("query_transactions",queryArgs(day).put("kind","LIST")) else {
                val data=JSONObject(body.getJSONArray("messages").getJSONObject(3).getString("content"))
                val row=data.getJSONArray("rows").getJSONObject(0)
                assertEquals(1,data.getInt("count"))
                assertEquals(29900,data.getInt("amountMinor"))
                assertEquals(39900,row.getInt("amountMinor"))
                assertEquals(29900,row.getInt("netMinor"))
                response(JSONObject().put("content","退完款还花了不到三百。"))
            }
        })
        ai=BillioAi(db,{config},client,{now})
        val reply=ok("今天消费了啥")
        assertTrue(reply.cardSummary.contains("299.00"))
        assertEquals("退完款还花了不到三百。",reply.text)
    }

    @Test fun confirmedWritesKeepEditStampsSeparateFromProse()=runBlocking {
        val config=AiConfig(key="fixture",auto=true)
        val args=JSONObject().put("direction","EXPENSE").put("note","修伞").put("amount","25").put("date",day.toString())
        val client=ToolGateway(Transport { _,body ->
            if(body.getJSONArray("messages").length()==2) tool("create_transactions",args) else {
                val data=JSONObject(body.getJSONArray("messages").getJSONObject(3).getString("content"))
                val row=data.getJSONArray("rows").getJSONObject(0)
                assertEquals(2500,row.getInt("netMinor"))
                assertEquals(day.toString(),row.getString("date"))
                assertTrue(row.getString("category").isNotEmpty())
                response(JSONObject().put("content","好，修伞的钱记上了。"))
            }
        })
        ai=BillioAi(db,{config},client,{now})
        val p=requireNotNull(ai.send("修伞25").proposal)
        assertTrue(active().isEmpty())
        val reply=requireNotNull(ai.confirm(p.id).reply)
        assertEquals("好，修伞的钱记上了。",reply.text)
        assertTrue(reply.cardSummary.contains("25.00"))
        assertEquals(stamp(active().single()),reply.editStamps.single())
        val update=ai.changeCard(reply.requestId,reply.transactionIds.single(),2600L)
        assertEquals("update",update.reply?.event)
        assertEquals(2600L,active().single().amountMinor)
    }
    @Test fun cloudWriteNeedsOneConfirmationAndFailureAfterCommitIsSafe()=runBlocking {
        val config=AiConfig(key="test",auto=false)
        val args=JSONObject().put("direction","EXPENSE").put("note","修伞").put("amount","25").put("date",day.toString())
        val client=ToolGateway(Transport { _,body ->
            if(body.getJSONArray("messages").length()==2) tool("create_transactions",args) else throw java.net.SocketTimeoutException()
        })
        ai=BillioAi(db,{config},client,{now})
        val raw="修伞25"
        assertNotNull(ai.send(raw).unclear)
        val p=requireNotNull(ai.send(raw,true).proposal)
        assertTrue(active().isEmpty())
        ai.confirm(p.id)
        assertEquals(2500L,active().single().amountMinor)
        assertTrue(runCatching { ai.confirm(p.id) }.isFailure)
        assertNotNull(ai.send("修伞26",true).unclear)
        assertNotNull(ai.send("退款25修伞",true).unclear)
        assertEquals(1,active().size)
    }
    @Test fun assetToolCallsStayLocalAfterTranslationAndRequireConfirmedWrites() = runBlocking {
        val assets=com.foldledger.app.core.data.assets.AssetAccountRepository(db) { now }
        val bank=assets.createAccount("建设银行",com.foldledger.app.core.database.entity.AssetAccountKind.BANK_CARD,100000)
        assets.createAccount("花呗",com.foldledger.app.core.database.entity.AssetAccountKind.CREDIT_CARD,-50000,100000,5,25)
        val config=AiConfig(key="fixture",auto=true)
        var calls=0
        val remote=BillioAi(db,{config},ToolGateway(Transport { _,body ->
            assertFalse(body.toString().contains("建设银行"))
            when (++calls) {
                1 -> tool(NET_WORTH,JSONObject())
                2 -> tool(INTEREST,JSONObject().put("term","花呗"))
                3 -> tool(INTERNAL,JSONObject().put("amount","500"))
                else -> error("unexpected financial data transmission")
            }
        }),{now})
        assertTrue(remote.send("我现在净资产还有多少").reply!!.text.contains("¥500.00"))
        assertTrue(remote.send("花呗今天免息几天").reply!!.text.contains("花呗"))
        val proposal=remote.send("用建行还了500块花呗").proposal!!
        assertTrue(assets.snapshot().recentTransfers.isEmpty())
        assertTrue(remote.confirm(proposal.id).reply!!.text.contains("内部还款"))
        assertEquals(bank,assets.snapshot().recentTransfers.single().fromAssetId)
        assertEquals(3,calls)
        assertTrue(active().isEmpty())
    }

    @Test fun validatesRemainingToolSchemasAndRejectsOutOfScopeCalls() {
        val config=AiConfig(key="fake-test")
        fun read(name:String,args:JSONObject,text:String): Intent =
            ToolGateway(Transport { _,_ -> tool(name,args) }).translate(config,text,day).intent
        val debt=JSONObject().put("name","老陈").put("amount","350").put("date",day.toString())
            .put("settle",false).put("direction","BORROWED_IN")
        assertEquals(MoneyFlowItemKind.BORROWED_IN,(read("record_iou_or_repayment",debt,"从老陈那里借来350") as Debt).kind)
        debt.remove("direction")
        debt.put("settle",true)
        val receipt=read("record_receivable",debt,"甲方老陈尾款已收350") as Debt
        assertTrue(receipt.settle && receipt.kind==MoneyFlowItemKind.RECEIVABLE)
        val undo=JSONObject().put("undo",true).put("amount","")
        assertTrue((read("update_or_undo_last_transaction",undo,"帮我撤销刚才那笔") as Edit).undo)
        val q=queryArgs(day).put("kind","MAX").put("min","230")
        assertEquals(23000L,(read("query_transactions",q,"今天超过230的最大一笔") as Lookup).minimum)
        q.remove("min")
        q.remove("max")
        q.put("kind","SUBS")
        assertEquals(QueryKind.SUBS,(read("query_pending_debts_and_subs",q,"今天的订阅") as Lookup).kind)
        assertTrue(runCatching { read("query_summary_stats",q,"今天的订阅") }.isFailure)
        assertTrue(runCatching { read("unlisted",q,"今天的订阅") }.isFailure)
        assertTrue(runCatching { read("query_pending_debts_and_subs",q.put("sql","ignored"),"今天的订阅") }.isFailure)
        assertTrue(runCatching { read("record_receivable",debt,"甲方老陈尾款已收39") }.isFailure)
    }
    @Test fun genuineToolProbeContractAndErrors() {
        val config=AiConfig(key="test")
        assertTrue(ToolGateway(Transport { _,_ -> tool("query_summary_stats",queryArgs(LocalDate.now())) }).test(config)>=0)
        assertTrue(runCatching { config.copy(base="http://example.com").validate() }.isFailure)
        assertTrue(runCatching { config.copy(base="https://me@example.com").validate() }.isFailure)
        assertTrue(runCatching { AiConfig().validate() }.isFailure)
        assertTrue(errorText(401).contains("Key"))
        assertTrue(errorText(402).contains("余额"))
        assertTrue(errorText(429).contains("额度"))
        assertTrue(runCatching { ToolGateway(Transport { _,_ -> throw java.io.IOException("test") }).test(config) }.exceptionOrNull() is Clarify)
    }

    @Test fun cloudCreateTransactionsAllowsGroundedSummaryAndSpacedAmountsAndHidesCloudPromptOnCloudMiss()=runBlocking {
        val config=AiConfig(key="fixture",auto=true)
        var capturedPayload: JSONObject?=null
        fun cloudCreate(raw:String, note:String, amount:String): Turn = runBlocking {
            val args=JSONObject().put("entries", JSONArray().put(
                JSONObject().put("direction","EXPENSE").put("note",note).put("amount",amount).put("date",day.toString())
            ))
            val client=ToolGateway(Transport { _,body ->
                capturedPayload=body
                if(body.getJSONArray("messages").length()==2) tool("create_transactions",args)
                else response(JSONObject().put("content","记好了。"))
            })
            ai=BillioAi(db,{config},client,{now})
            ai.send(raw)
        }

        // 1. 自然概括 note="买牙刷" from "买了一个牙刷，花了 72.9"
        val turn1=cloudCreate("买了一个牙刷，花了 72.9", "买牙刷", "72.9")
        assertNotNull("应允许基于原话的简短概括 note", turn1.proposal)
        val systemText=capturedPayload!!.getJSONArray("messages").getJSONObject(0).getString("content")
        assertTrue(systemText.contains("note"))
        val confirmed=requireNotNull(ai.confirm(turn1.proposal!!.id).reply)
        assertEquals(7290L, active().single { it.id==confirmed.transactionIds.single() }.amountMinor)

        // 2. 带空格金额 "买了一个牙刷，花了 72 块 9" 和 "买牙刷 72 块 9 毛"
        val turn2=cloudCreate("买了一个牙刷，花了 72 块 9", "买牙刷", "72.9")
        assertNotNull("应兼容数字与块/元之间的空格", turn2.proposal)
        val turn3=cloudCreate("买牙刷 72 块 9 毛", "牙刷", "72.9")
        assertNotNull("应兼容 72 块 9 毛 空格写法", turn3.proposal)

        // 3. 多笔带空格金额不误合并（"早餐 3 块 午饭 28 块" -> 300 与 2800，而非把 28 的 2 吞成 3 块 2）
        val multiArgs=JSONObject().put("entries", JSONArray()
            .put(JSONObject().put("direction","EXPENSE").put("note","早餐").put("amount","3").put("date",day.toString()))
            .put(JSONObject().put("direction","EXPENSE").put("note","午饭").put("amount","28").put("date",day.toString()))
        )
        val multiIntent=ToolGateway(Transport { _,_ -> tool("create_transactions",multiArgs) })
            .translate(config,"早餐 3 块 午饭 28 块",day).intent as Record
        assertEquals(listOf(300L,2800L), multiIntent.entries.map { it.cents })

        val adjacentSingleDigit=JSONObject().put("entries", JSONArray()
            .put(JSONObject().put("direction","EXPENSE").put("note","早餐").put("amount","3").put("date",day.toString()))
            .put(JSONObject().put("direction","EXPENSE").put("note","买水").put("amount","2").put("date",day.toString()))
        )
        val adjacentIntent=ToolGateway(Transport { _,_ -> tool("create_transactions",adjacentSingleDigit) })
            .translate(config,"早餐 3 块 2 块买水",day).intent as Record
        assertEquals(listOf(300L,200L), adjacentIntent.entries.map { it.cents })

        // 4. 防幻觉：完全编造的 note 或零散拼凑字仍必须拦截，且云端拦截后的回复不再显示「切换到云端模型回复」
        val hallucinated=cloudCreate("买了一个牙刷，花了 72.9", "星巴克", "72.9")
        assertNull(hallucinated.proposal)
        assertNotNull(hallucinated.unclear)
        val cloudMissReply=requireNotNull(hallucinated.reply)
        assertEquals("cloud", cloudMissReply.source)
        assertTrue(cloudMissReply.unrecognized)
        assertFalse(com.foldledger.app.ui.designpreview.redesign.shouldShowCloudPrompt(null, true, cloudMissReply, "买了一个牙刷，花了 72.9"))

        val cherryPicked=cloudCreate("买了一个牙刷，花了 72.9", "买花", "72.9")
        assertNull(cherryPicked.proposal)
        assertNotNull(cherryPicked.unclear)

        val localMiss=cloudMissReply.copy(source="local")
        assertTrue(com.foldledger.app.ui.designpreview.redesign.shouldShowCloudPrompt(null, true, localMiss, "买了一个牙刷，花了 72.9"))
        assertFalse(com.foldledger.app.ui.designpreview.redesign.shouldShowCloudPrompt("gemma", true, localMiss, "买了一个牙刷，花了 72.9"))
    }

    @Test fun cloudGuardAllowsNormalCardAndItemPhrasesWhileBlockingNonOrdinaryWrites() {
        val config = AiConfig(key = "fixture", auto = true)
        fun translate(raw: String, note: String, amount: String, category: String = "", account: String = ""): Result<Translation> =
            runCatching {
                val entry = JSONObject().put("direction", "EXPENSE").put("note", note).put("amount", amount)
                    .put("date", day.toString())
                if (category.isNotEmpty()) entry.put("category", category)
                if (account.isNotEmpty()) entry.put("account", account)
                val args = JSONObject().put("entries", JSONArray().put(entry))
                ToolGateway(Transport { _, _ -> tool("create_transactions", args) }).translate(config, raw, day)
            }

        val allowed = listOf(
            Triple("用银行卡买手机花了 3999", "买手机", "3999"),
            Triple("用借记卡买咖啡 20", "买咖啡", "20"),
            Triple("用储蓄卡买水果 35", "买水果", "35"),
            Triple("刷信用卡买衣服 299", "买衣服", "299"),
            Triple("买了个鼠标垫 29", "鼠标垫", "29"),
            Triple("买了张显卡 3000", "显卡", "3000"),
            Triple("喝了杯卡布奇诺 28", "卡布奇诺", "28"),
            Triple("在专卖店买鞋 399", "买鞋", "399"),
            Triple("还买了瓶水 3 块", "买了瓶水", "3"),
            Triple("用尾号6688的农行卡买手机花了 3999", "买手机", "3999"),
            Triple("用农行卡6688买手机花了 3999", "买手机", "3999"),
            Triple("用银行卡尾号6688买咖啡 20", "买咖啡", "20"),
            Triple("用支付宝花呗买咖啡 20", "买咖啡", "20"),
            Triple("用建行买耳机 200", "买耳机", "200"),
            Triple("建行卡买了耳机 200", "耳机", "200"),
            Triple("招行卡买咖啡 28", "买咖啡", "28"),
            Triple("用工行卡买衣服 399", "买衣服", "399"),
            Triple("中行卡吃午饭 35", "午饭", "35"),
            Triple("交行卡加油 300", "加油", "300"),
            Triple("邮储卡买菜 50", "买菜", "50"),
            Triple("浦发 1234 买耳机 200", "买耳机", "200"),
            Triple("用中信卡买书 88", "买书", "88"),
            Triple("广发卡点外卖 42", "外卖", "42"),
            Triple("光大卡买水果 35", "水果", "35"),
            Triple("兴业卡买鞋 399", "买鞋", "399"),
            Triple("民生卡理发 60", "理发", "60"),
            Triple("华夏卡买药 45", "买药", "45"),
            Triple("平安卡买手机 1800", "买手机", "1800"),
            Triple("农商行卡买菜 30", "买菜", "30"),
            Triple("支付宝买了耳机200块", "耳机", "200"),
            Triple("微信买了手机1800元", "手机", "1800"),
            Triple("支付宝余额买了耳机200", "耳机", "200"),
            Triple("微信零钱买奶茶18", "奶茶", "18")
        )
        for ((raw, note, amount) in allowed) {
            val res = translate(raw, note, amount)
            assertTrue("应放行正常消费：$raw -> ${res.exceptionOrNull()}", res.isSuccess)
            assertTrue(res.getOrThrow().intent is Record)
        }
        // 带空格与小写的 AA 返款同样应放行
        for (aaRaw in listOf("吃火锅 268，朋友 AA 转了我 134", "吃火锅268，朋友aa转了我134")) {
            val aaArgs = JSONObject().put("entries", JSONArray().put(
                JSONObject().put("direction", "EXPENSE").put("note", "吃火锅").put("amount", "268")
                    .put("offset", "134").put("aa", true).put("date", day.toString())
            ))
            val res = runCatching {
                ToolGateway(Transport { _, _ -> tool("create_transactions", aaArgs) }).translate(config, aaRaw, day)
            }
            assertTrue("应放行 AA 返款：$aaRaw -> ${res.exceptionOrNull()}", res.isSuccess)
        }

        val blocked = listOf(
            Triple("我借给小黄 1500", "小黄", "1500"),
            Triple("向老王借了 500", "老王", "500"),
            Triple("借小黄 500", "小黄", "500"),
            Triple("我还老王 300", "老王", "300"),
            Triple("信用卡还款 500", "信用卡", "500"),
            Triple("帮小黄垫付 200", "小黄", "200"),
            Triple("办了张健身年卡 1000", "健身年卡", "1000"),
            Triple("爱奇艺包月 15", "爱奇艺", "15"),
            Triple("理发店充卡 500", "理发店", "500"),
            Triple("饭卡充了 100", "饭卡", "100"),
            Triple("手机分期 500", "手机", "500"),
            Triple("微信转到银行卡 500", "银行卡", "500"),
            Triple("把旧耳机卖了 450", "耳机", "450"),
            Triple("报销打车 50", "打车", "50")
        )
        for ((raw, note, amount) in blocked) {
            val res = translate(raw, note, amount)
            assertTrue("应继续拦截非普通收支：$raw", res.isFailure)
        }
    }

    @Test fun cloudCategoriesAndPaymentAccountBindingWorkSafely() = runBlocking {
        val assets = com.foldledger.app.core.data.assets.AssetAccountRepository(db) { now }
        val alipayId = assets.createAccount("支付宝", AssetAccountKind.ALIPAY, 100000)
        val abcId = assets.createAccount("农业银行", AssetAccountKind.BANK_CARD, 500000)
        val cmbId = assets.createAccount("招商银行", AssetAccountKind.BANK_CARD, 200000, lastFour = "6688")

        // 添加一个自定义二级分类验证云端可感知用户真实账本分类
        val shopping = db.categoryDao().getAllActiveOnce().first { it.name == "购物" && it.parentId == null }
        val customCatId = db.categoryDao().insert(
            CategoryEntity(
                name = "数码周边",
                type = TransactionType.EXPENSE,
                parentId = shopping.id,
                iconKey = "digital",
                colorToken = "blue",
                sortOrder = 99,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
        )

        val config = AiConfig(key = "fixture", auto = true)
        var lastSystemPrompt = ""
        fun makeAi(entryJson: JSONObject): BillioAi {
            val args = JSONObject().put("entries", JSONArray().put(entryJson))
            return BillioAi(db, { config }, ToolGateway(Transport { _, body ->
                if (body.getJSONArray("messages").length() == 2) {
                    lastSystemPrompt = body.getJSONArray("messages").getJSONObject(0).getString("content")
                    tool("create_transactions", args)
                } else {
                    response(JSONObject().put("content", "记好啦。"))
                }
            }), { now })
        }

        // 1. 云端使用真实账本分类 + 识别支付宝账户
        ai = makeAi(JSONObject().put("direction", "EXPENSE").put("note", "买牙刷").put("amount", "72.9")
            .put("date", day.toString()).put("category", "日用/洗护").put("account", "支付宝"))
        val p1 = requireNotNull(ai.send("用支付宝买了一个牙刷，花了 72.9").proposal)
        assertTrue(lastSystemPrompt, lastSystemPrompt.contains("日用/洗护") && lastSystemPrompt.contains("购物/数码周边"))
        assertFalse("不得向云端泄露私人银行卡账户名", lastSystemPrompt.contains("农业银行") || lastSystemPrompt.contains("6688"))
        assertTrue(p1.text, p1.text.contains("日用/洗护") && p1.text.contains("支付宝"))
        val r1 = requireNotNull(ai.confirm(p1.id).reply)
        val tx1 = active().single { it.id == r1.transactionIds.single() }
        val washCat = db.categoryDao().getAllActiveOnce().first { it.name == "洗护" && it.parentId != null }
        assertEquals(washCat.parentId, tx1.primaryCategoryId)
        assertEquals(washCat.id, tx1.subCategoryId)
        assertEquals(alipayId, assets.getAssetIdForTransaction(tx1.id))

        // 2. 云端识别农行卡（别名映射到农业银行）+ 自定义分类
        ai = makeAi(JSONObject().put("direction", "EXPENSE").put("note", "鼠标垫").put("amount", "29")
            .put("date", day.toString()).put("category", "购物/数码周边").put("account", "农行卡"))
        val p2 = requireNotNull(ai.send("用农行卡买了个鼠标垫 29").proposal)
        assertTrue(p2.text, p2.text.contains("购物/数码周边") && p2.text.contains("农业银行"))
        val r2 = requireNotNull(ai.confirm(p2.id).reply)
        val tx2 = active().single { it.id == r2.transactionIds.single() }
        assertEquals(shopping.id, tx2.primaryCategoryId)
        assertEquals(customCatId, tx2.subCategoryId)
        assertEquals(abcId, assets.getAssetIdForTransaction(tx2.id))

        // 3. 尾号匹配招商银行，且模型漏填 account 时本地自动从原话兜底提取
        ai = makeAi(JSONObject().put("direction", "EXPENSE").put("note", "买咖啡").put("amount", "20")
            .put("date", day.toString()))
        val p3 = requireNotNull(ai.send("用招行尾号6688买咖啡 20").proposal)
        assertTrue(p3.text, p3.text.contains("招商银行"))
        val r3 = requireNotNull(ai.confirm(p3.id).reply)
        assertEquals(cmbId, assets.getAssetIdForTransaction(r3.transactionIds.single()))

        // 4. 多张银行卡存在时，说泛指「银行卡」不盲猜绑定，但正常入账
        ai = makeAi(JSONObject().put("direction", "EXPENSE").put("note", "买手机").put("amount", "3999")
            .put("date", day.toString()).put("category", "购物/数码").put("account", "银行卡"))
        val p4 = requireNotNull(ai.send("用银行卡买手机花了 3999").proposal)
        val r4 = requireNotNull(ai.confirm(p4.id).reply)
        assertNull(assets.getAssetIdForTransaction(r4.transactionIds.single()))

        // 5. 防幻觉：原话未提账户，即使模型返回 account="支付宝" 也不乱绑；模型返回不存在分类则安全回退本地规则
        ai = makeAi(JSONObject().put("direction", "EXPENSE").put("note", "牙膏").put("amount", "15")
            .put("date", day.toString()).put("category", "不存在的分类").put("account", "支付宝"))
        val p5 = requireNotNull(ai.send("买了一支牙膏，花了 15").proposal)
        assertFalse(p5.text.contains("支付宝"))
        val r5 = requireNotNull(ai.confirm(p5.id).reply)
        val tx5 = active().single { it.id == r5.transactionIds.single() }
        assertEquals(washCat.id, tx5.subCategoryId)
        assertNull(assets.getAssetIdForTransaction(tx5.id))

        // 6. 归档一张银行卡后，仅剩一张银行卡时，「借记卡」可唯一自动绑定；但提到另一家银行或错误尾号绝不错绑
        db.assetAccountDao().setArchived(cmbId, true, now)
        ai = makeAi(JSONObject().put("direction", "EXPENSE").put("note", "拿铁").put("amount", "28")
            .put("date", day.toString()).put("category", "餐饮/咖啡").put("account", "招商银行借记卡"))
        val p6 = requireNotNull(ai.send("用招商银行借记卡买了一杯拿铁，花了 28").proposal)
        val r6 = requireNotNull(ai.confirm(p6.id).reply)
        val tx6 = active().single { it.id == r6.transactionIds.single() }
        // 跨父级幻觉分类「餐饮/咖啡」应安全回退到本地「饮品/咖啡」，且不把招商银行错绑到农业银行
        val coffeeCat = db.categoryDao().getAllActiveOnce().first { it.name == "咖啡" && it.parentId != null }
        assertEquals(coffeeCat.parentId, tx6.primaryCategoryId)
        assertEquals(coffeeCat.id, tx6.subCategoryId)
        assertNull(assets.getAssetIdForTransaction(tx6.id))

        ai = offline()
        val offline1 = ok("用借记卡买显卡 3000")
        assertEquals(abcId, assets.getAssetIdForTransaction(offline1.transactionIds.single()))
        val offline2 = ok("用支付宝买了个鼠标垫 39")
        assertEquals(alipayId, assets.getAssetIdForTransaction(offline2.transactionIds.single()))
        assertEquals("支付宝花呗", extractAccountHint("用支付宝花呗买咖啡 20"))
        assertEquals("银行卡尾号6688", extractAccountHint("用银行卡尾号6688买手机花了 3999"))
    }

    @Test fun bankAbbreviationsAndDirectPaymentAccountsBindAndDeductBalance() = runBlocking {
        val assets = com.foldledger.app.core.data.assets.AssetAccountRepository(db) { now }
        val alipayId = assets.createAccount("支付宝", AssetAccountKind.ALIPAY, 100_000)
        val wechatId = assets.createAccount("微信", AssetAccountKind.WECHAT, 500_000)
        val ccbId = assets.createAccount("建设银行", AssetAccountKind.BANK_CARD, 300_000)
        val cmbDebitId = assets.createAccount("招商银行", AssetAccountKind.BANK_CARD, 200_000, lastFour = "6688")
        val cmbCreditId = assets.createAccount("招商银行信用卡", AssetAccountKind.CREDIT_CARD, 0)
        val pinganId = assets.createAccount("平安银行", AssetAccountKind.BANK_CARD, 150_000)
        val bocomId = assets.createAccount("交通银行", AssetAccountKind.BANK_CARD, 100_000)

        suspend fun balanceOf(id: Long) = assets.snapshot().accounts.single { it.account.id == id }.currentBalanceMinor

        // 1. 离线直述句式：支付宝/微信/建行/建行卡/平安卡/长银行名均应放行并扣减对应资金账户余额
        ai = offline()
        val mAlipay = ok("支付宝买了耳机200块")
        assertEquals(alipayId, assets.getAssetIdForTransaction(mAlipay.transactionIds.single()))
        assertEquals(80_000L, balanceOf(alipayId))

        val mWechat = ok("微信买了手机1800元")
        assertEquals(wechatId, assets.getAssetIdForTransaction(mWechat.transactionIds.single()))
        assertEquals(320_000L, balanceOf(wechatId))

        val mCcb1 = ok("建行买了键盘299")
        assertEquals(ccbId, assets.getAssetIdForTransaction(mCcb1.transactionIds.single()))
        assertEquals(270_100L, balanceOf(ccbId))

        val mCcb2 = ok("建行卡买了咖啡28")
        assertEquals(ccbId, assets.getAssetIdForTransaction(mCcb2.transactionIds.single()))
        assertEquals(267_300L, balanceOf(ccbId))

        val mCcbLong = ok("用中国建设银行储蓄卡买书88元")
        assertEquals(ccbId, assets.getAssetIdForTransaction(mCcbLong.transactionIds.single()))
        assertEquals(258_500L, balanceOf(ccbId))

        val mPingan = ok("平安卡买了鼠标垫29")
        assertEquals(pinganId, assets.getAssetIdForTransaction(mPingan.transactionIds.single()))
        assertEquals(147_100L, balanceOf(pinganId))

        val mLeadingAmount = ok("支付宝花了120买书")
        assertEquals(alipayId, assets.getAssetIdForTransaction(mLeadingAmount.transactionIds.single()))
        assertEquals(68_000L, balanceOf(alipayId))

        // 2. 同银行储蓄卡与信用卡：明确卡型精准消歧扣款，泛称「招行卡」不盲猜
        val mCmbCredit = ok("招行信用卡买了鞋399")
        assertEquals(cmbCreditId, assets.getAssetIdForTransaction(mCmbCredit.transactionIds.single()))
        assertEquals(-39_900L, balanceOf(cmbCreditId))

        val mCmbDebit = ok("招行储蓄卡买了水果35")
        assertEquals(cmbDebitId, assets.getAssetIdForTransaction(mCmbDebit.transactionIds.single()))
        assertEquals(196_500L, balanceOf(cmbDebitId))

        val mCmbAmbiguous = ok("招行卡吃了午饭32")
        assertNull(assets.getAssetIdForTransaction(mCmbAmbiguous.transactionIds.single()))

        // 3. 普通名词/地名/商号防误匹配：交通费/光大超市不应误绑银行卡
        val cebId = assets.createAccount("光大银行", AssetAccountKind.BANK_CARD, 100_000)
        val mTraffic = ok("交通费30")
        assertNull(assets.getAssetIdForTransaction(mTraffic.transactionIds.single()))
        assertEquals(100_000L, balanceOf(bocomId))

        val mShop = ok("光大超市买菜50")
        assertNull(assets.getAssetIdForTransaction(mShop.transactionIds.single()))
        assertEquals(100_000L, balanceOf(cebId))

        // 3b. 「支付宝余额」消费端到端放行并扣款（不被 AssetTools 截胡为查余额）；句尾与句中账户离线绑定
        val mWalletSpend = ok("支付宝余额买了蓝牙耳机210")
        assertEquals(alipayId, assets.getAssetIdForTransaction(mWalletSpend.transactionIds.single()))
        assertEquals(47_000L, balanceOf(alipayId))

        val mTrailing = ok("买充电器65支付宝")
        assertEquals(alipayId, assets.getAssetIdForTransaction(mTrailing.transactionIds.single()))
        assertEquals(40_500L, balanceOf(alipayId))

        val mEmbedded = ok("在星巴克用建行卡买咖啡28")
        assertEquals(ccbId, assets.getAssetIdForTransaction(mEmbedded.transactionIds.single()))
        assertEquals(255_700L, balanceOf(ccbId))

        // 3c. 单张储蓄卡存在时，明确说「建行信用卡」绝不错扣储蓄卡；显式卡型银行卡（如「光大卡」）正常扣款
        val mWrongCardKind = ok("建行信用卡买外套419")
        assertNull(assets.getAssetIdForTransaction(mWrongCardKind.transactionIds.single()))
        assertEquals(255_700L, balanceOf(ccbId))

        val mCebCard = ok("光大卡买水果36")
        assertEquals(cebId, assets.getAssetIdForTransaction(mCebCard.transactionIds.single()))
        assertEquals(96_400L, balanceOf(cebId))

        // 4. 云端路径：简称原话「建行」接受模型返回「建行卡」；4位金额不被误当尾号；支付宝余额端到端放行；多笔共享单一账户自动补绑扣款
        val config = AiConfig(key = "fixture", auto = true)
        fun makeCloudAi(entries: JSONArray): BillioAi {
            val args = JSONObject().put("entries", entries)
            return BillioAi(db, { config }, ToolGateway(Transport { _, body ->
                if (body.getJSONArray("messages").length() == 2) tool("create_transactions", args)
                else response(JSONObject().put("content", "已入账。"))
            }), { now })
        }
        ai = makeCloudAi(JSONArray().put(
            JSONObject().put("direction", "EXPENSE").put("note", "耳机").put("amount", "150")
                .put("date", day.toString()).put("category", "购物/数码").put("account", "建行卡")
        ))
        val pCcb = requireNotNull(ai.send("建行买了耳机150块").proposal)
        assertTrue(pCcb.text, pCcb.text.contains("建设银行"))
        val rCcb = requireNotNull(ai.confirm(pCcb.id).reply)
        assertEquals(ccbId, assets.getAssetIdForTransaction(rCcb.transactionIds.single()))
        assertEquals(240_700L, balanceOf(ccbId))

        // 4 位消费金额紧跟卡名后不被误删为尾号
        ai = makeCloudAi(JSONArray().put(
            JSONObject().put("direction", "EXPENSE").put("note", "买耳机").put("amount", "1500")
                .put("date", day.toString()).put("category", "购物/数码").put("account", "建行卡")
        ))
        val pFourDigit = requireNotNull(ai.send("用建行卡 1500 元买耳机").proposal)
        val rFourDigit = requireNotNull(ai.confirm(pFourDigit.id).reply)
        assertEquals(ccbId, assets.getAssetIdForTransaction(rFourDigit.transactionIds.single()))
        assertEquals(90_700L, balanceOf(ccbId))

        // 云端路径「支付宝余额」消费不被 AssetTools 拦截
        ai = makeCloudAi(JSONArray().put(
            JSONObject().put("direction", "EXPENSE").put("note", "耳机").put("amount", "80")
                .put("date", day.toString()).put("category", "购物/数码").put("account", "支付宝")
        ))
        val pWalletCloud = requireNotNull(ai.send("支付宝余额买了耳机80").proposal)
        val rWalletCloud = requireNotNull(ai.confirm(pWalletCloud.id).reply)
        assertEquals(alipayId, assets.getAssetIdForTransaction(rWalletCloud.transactionIds.single()))
        assertEquals(32_500L, balanceOf(alipayId))

        // 尾号防幻觉：原话说农行尾号6688，模型幻觉返回招商银行6688时绝不错绑到招商银行
        ai = makeCloudAi(JSONArray().put(
            JSONObject().put("direction", "EXPENSE").put("note", "咖啡").put("amount", "20")
                .put("date", day.toString()).put("category", "饮品/咖啡").put("account", "招商银行6688")
        ))
        val pHallucinatedBank = requireNotNull(ai.send("用农行尾号6688买咖啡20").proposal)
        val rHallucinatedBank = requireNotNull(ai.confirm(pHallucinatedBank.id).reply)
        assertNull(assets.getAssetIdForTransaction(rHallucinatedBank.transactionIds.single()))

        ai = makeCloudAi(JSONArray()
            .put(JSONObject().put("direction", "EXPENSE").put("note", "耳机").put("amount", "100").put("date", day.toString()))
            .put(JSONObject().put("direction", "EXPENSE").put("note", "数据线").put("amount", "30").put("date", day.toString()))
        )
        val pMulti = requireNotNull(ai.send("用支付宝买了耳机100，又买了数据线30").proposal)
        val rMulti = requireNotNull(ai.confirm(pMulti.id).reply)
        assertEquals(listOf(alipayId, alipayId), rMulti.transactionIds.map { assets.getAssetIdForTransaction(it) })
        assertEquals(19_500L, balanceOf(alipayId))
    }
}
