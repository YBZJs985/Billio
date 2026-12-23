package com.foldledger.app.core.ai

import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import kotlinx.coroutines.flow.*
import java.time.*
import java.util.UUID

internal data class Highlight(val replyId: Long,val event: String,val transactionIds: List<Long>)

/** The only entry to Room for ledger tools. Commit the answer and mutations together,
 * then publish the exact same IDs to the P1 pane for every inference source. */
internal class BillioAiToolExecutor(
    private val db: FoldLedgerDatabase,
    private val clock: () -> Long,
    private val zone: () -> ZoneId,
    private val reschedule: () -> Unit
) {
    private val store=db.chatStore()
    private val changes=MutableSharedFlow<Highlight>(extraBufferCapacity=32)
    val highlights=changes.asSharedFlow()
    private fun date()=Instant.ofEpochMilli(clock()).atZone(zone()).toLocalDate()

    private suspend fun publish(msg:ChatMessage) {
        if (msg.event.isNotBlank()) changes.emit(Highlight(msg.id,msg.event,msg.transactionIds))
        if (msg.subscriptionId!=null) reschedule()
    }

    // Exploratory reads must not append chat rows, mutate the ledger or publish highlights.
    suspend fun preview(query:Lookup):ResultCard = db.withTransaction {
        LedgerQueries(db,date(),zone(),clock()).answer(query)
    }

    suspend fun commitQuery(raw:String,key:String,card:ResultCard,text:String):ChatMessage =
        db.withTransaction {
            val saved=save(raw,key,"cloud",card,false)
            val clean=Dsml.clean(text)
            store.finish(saved.id,key,clean)
            saved.copy(text=clean)
        }.also { publish(it) }

    private val accounts = com.foldledger.app.core.data.assets.AssetAccountRepository(db, clock)

    suspend fun assetRequest(raw: String): Intent? =
        claimIntent(raw) ?: assetIntent(raw, db.assetAccountDao().getAllAccountsOnce().filterNot { it.isArchived })

    private val claims = com.foldledger.app.core.reimbursement.ClaimRepository(db, clock)
    suspend fun claimPlan(raw: String) = claims.plan(raw)

    suspend fun execute(raw:String, intent:Intent, key:String, source:String):Pair<ResultCard,ChatMessage> =
            db.withTransaction {
                ensure(claimIntent(raw) == null || intent is AssetTool && intent.tool in claimTools, "报销请求与工具不符。")
                val actions = LedgerActions(db,clock(),zone())
                val result = if (intent is AssetTool) {
                    ensure(assetRequest(raw) == intent.copy(plan = null), "账户指令与原话不符，请重新核对。")
                    if (intent.tool in claimTools) claims.claimResult(intent, date(), clock()) else accounts.assetResult(intent, date(), "ai:$key")
                } else actions.run(intent,"turn-"+key)
                val card = if (source == "local") result else actions.withWriteDetails(result)
                val empty=source=="local" && intent is Lookup && card.count==0
                card to save(raw,key,source,card,empty)
            }.also { publish(it.second) }

    suspend fun editCard(request:String,id:Long,cents:Long?):ChatMessage =
            db.withTransaction {
                val original = store.reply(request) ?: throw Clarify("这条记录已失效。")
                ensure(cents == null || cents in 1..99999999999L, "请核对金额。")
                val card = LedgerActions(db,clock(),zone()).editCard(original, Edit(undo = cents == null, cents = cents), id)
                save(if (cents == null) "撤销这笔" else "金额改成 " + money(cents), UUID.randomUUID().toString(), "local", card, false)
            }.also { publish(it) }

    suspend fun miss(raw:String,reason:String,key:String,source:String)=
        db.withTransaction { save(raw,key,source,ResultCard(reason,""),true) }

    private suspend fun save(raw:String,key:String,source:String,card:ResultCard,miss:Boolean):ChatMessage {
        val user=ChatMessage(requestId=key,role="user",text=raw,day=date().toString(),timestamp=clock(),source=source)
        store.append(user)
        val snapshots=if(card.event=="create" || card.event=="update")
            db.transactionDao().getByIds(card.ids).joinToString(",") { stamp(it) } else ""
        val snapshot = when {
            source!="local" && card.event.isNotBlank() -> {
                val total=if(card.event in setOf("create","linked") && card.count>1 && card.amount!=null)
                    "已记录 "+card.count+" 笔，合计 "+money(card.amount)+"\n" else ""
                snapshots+"\n"+total+card.text
            }
            card.event=="create" && card.count>1 && card.amount!=null ->
                snapshots+"\n已记录 "+card.count+" 笔，合计 "+money(card.amount)
            else -> snapshots
        }
        val reply=user.copy(role="assistant",text=Dsml.clean(card.text),ids=card.ids.joinToString(","),snapshots=snapshot,
            unrecognized=miss,event=card.event,subscriptionId=card.subscriptionId)
        return reply.copy(id=store.append(reply))
    }
}
