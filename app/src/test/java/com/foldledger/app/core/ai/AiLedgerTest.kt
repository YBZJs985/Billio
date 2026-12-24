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
}
