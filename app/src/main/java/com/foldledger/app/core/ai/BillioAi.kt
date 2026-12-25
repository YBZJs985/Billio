package com.foldledger.app.core.ai

import androidx.room.withTransaction
import com.foldledger.app.core.data.subscriptions.*
import com.foldledger.app.core.database.FoldLedgerDatabase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.*
import java.util.UUID

internal data class Proposal(val id: String,val text: String)
internal data class Turn(val reply: ChatMessage?=null,val unclear: UnrecognizedResult?=null,val proposal: Proposal?=null)

internal class RequestTrace {
    var source="local"
    var deviceId:String?=null
    var posts=0
    var tool=""
    var parameters=""
    var failure=""
    private val start=System.nanoTime()
    fun summary()=listOf(source,((System.nanoTime()-start)/1_000_000).toString()+" ms",
        "HTTP 尝试 $posts 次",tool,parameters,failure).filter(String::isNotEmpty).joinToString(" · ")
}

internal class BillioAi(private val db: FoldLedgerDatabase, private val settings: () -> AiConfig = { AiConfig() },
    private val gateway: ToolGateway=ToolGateway(),private val clock: () -> Long=System::currentTimeMillis,
    private val zone: () -> ZoneId=ZoneId::systemDefault,private val reschedule: () -> Unit={},
    private val model: () -> TinyIntentClassifier? = { null },
    private val samples:DistillationQueue? = null,
    private val device:DeviceInference?=null) {
    private val offline=device?.let { DeviceGateway(it,gateway) }
    private val dictionary=LedgerDictionary(db)
    private val store=db.chatStore()
    private val mutex=Mutex()
    private val diagnostic=MutableStateFlow("")
    val lastRequest=diagnostic.asStateFlow()
    private data class QueryContext(val request:String,val date:LocalDate,val query:Lookup,val config:AiConfig?,val modelId:String?)
    private var lastQueryContext:QueryContext?=null
    private val deck=WelcomeDeck()
    private val tools=BillioAiToolExecutor(db,clock,zone,reschedule)
    val highlights=tools.highlights
    val lastActiveChatDate=store.lastDate().distinctUntilChanged()
    fun date()=Instant.ofEpochMilli(clock()).atZone(zone()).toLocalDate()
    val days=flow {
        while (currentCoroutineContext().isActive) { emit(date()); delay(1000) }
    }.distinctUntilChanged()
    @OptIn(ExperimentalCoroutinesApi::class)
    val hasChatToday=days.flatMapLatest { store.hasDay(it.toString()) }.distinctUntilChanged()
    fun messages(day:LocalDate)=store.day(day.toString())
    internal fun timeline(limit: Int) = store.history(limit,0).map { it.groupBy(ChatMessage::day) }
    fun history(limit:Int=100,offset:Int=0)=store.history(limit.coerceIn(1,500),offset.coerceAtLeast(0)).map { it.groupBy(ChatMessage::day) }
    suspend fun welcome()=withContext(Dispatchers.IO) {
        db.withTransaction {
            val now=clock()
            val time=Instant.ofEpochMilli(now).atZone(zone())
            deck.draw(time.hour,LedgerQueries(db,time.toLocalDate(),time.zone,now).signals())
        }
    }
    suspend fun reminder(id:Long,enabled:Boolean) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val row=requireNotNull(db.subscriptionDao().get(id))
            val original=parseReminderDays(row.reminderDays).orEmpty()
            val days=if(enabled) (original+1).distinct() else original.filterNot { it==1 }
            SubscriptionRepository(db,com.foldledger.app.core.data.LocalLedgerRepository(db))
                .save(row.copy(reminderDays=days.joinToString(",")),previousDueDay=row.nextDueDay)
        }
        reschedule()
    }
    fun reminders()=db.subscriptionDao().observeSubscriptions().map { rows ->
        rows.associate { it.id to (1 in parseReminderDays(it.reminderDays).orEmpty()) }
    }
    private data class Pending(val translation:Translation,val request:String,val day:LocalDate,val at:Long,val prior:Long?,val config:AiConfig,val trace:RequestTrace)
    private var pending:Pending?=null
    private suspend fun activeCategoryPaths(): List<String> {
        val all = db.categoryDao().getAllActiveOnce()
        fun pathsFor(type: com.foldledger.app.core.model.TransactionType, limit: Int): List<String> {
            val typed = all.filter { it.type == type }
            val primaries = typed.filter { it.parentId == null }.sortedBy { it.sortOrder }
            val childrenByParent = typed.filter { it.parentId != null }.groupBy { it.parentId }
            val list = mutableListOf<String>()
            for (primary in primaries) {
                val children = childrenByParent[primary.id].orEmpty().sortedBy { it.sortOrder }
                if (children.isEmpty()) list += primary.name
                else children.forEach { child -> list += "${primary.name}/${child.name}" }
            }
            return list.distinct().take(limit)
        }
        val sections = mutableListOf<String>()
        pathsFor(com.foldledger.app.core.model.TransactionType.EXPENSE, 65)
            .takeIf { it.isNotEmpty() }?.let { sections += "支出：" + it.joinToString("、") }
        pathsFor(com.foldledger.app.core.model.TransactionType.INCOME, 15)
            .takeIf { it.isNotEmpty() }?.let { sections += "收入：" + it.joinToString("、") }
        return sections
    }

    private suspend fun previewText(i: Intent): String {
        if (i !is Record) return preview(i)
        val actions = LedgerActions(db, clock(), zone())
        val activeAccounts = if (i.entries.any { !it.account.isNullOrBlank() }) {
            db.assetAccountDao().getAllAccountsOnce().filterNot { it.isArchived }
        } else emptyList()
        return i.entries.map { entry ->
            val (catLabel, accountLabel) = actions.previewEntryLabels(entry, activeAccounts)
            entry.day.toString()+(if(entry.type.name=="INCOME") " 收入 " else " 支出 ")+entry.note+" "+money(entry.cents)+" · "+catLabel+
                (accountLabel?.let { " · "+it } ?: "")+
                (if(entry.offset>0) (if(entry.aa) " AA 返款 " else " 退款 ")+money(entry.offset) else "")+
                (entry.cycle?.let { cycle -> " · "+cycle.label+(if(entry.remind) " · 提前一天提醒" else "") } ?: "")
        }.joinToString()
    }

    private fun preview(i:Intent)=when(i) {
        is Record -> i.entries.joinToString { it.day.toString()+(if(it.type.name=="INCOME") " 收入 " else " 支出 ")+it.note+" "+money(it.cents)+" · "+it.category+
            (if(it.offset>0) (if(it.aa) " AA 返款 " else " 退款 ")+money(it.offset) else "")+
            (it.cycle?.let { cycle -> " · "+cycle.label+(if(it.remind) " · 提前一天提醒" else "") } ?: "") }
        is Debt -> i.day.toString()+" "+i.name+" "+(if(i.settle) i.kind.settlementActionLabel else i.kind.creationActionLabel)+" "+money(i.cents)+
            (if(i.settle) "（先核销最早的未结款）" else "")
        is AssetTool -> i.plan?.label ?: if (i.tool == CLAIM_MARK) i.raw + " · 记为待报销"
            else i.raw + if (i.tool == POCKET_PAY) " · 扣减荷包并记支出" else " · 内部转账，不计入支出"
        is Edit -> if (i.undo) "撤销上一笔普通账单" else "上一笔改为 "+(i.day?.toString() ?: i.category ?: money(requireNotNull(i.cents)))
        else -> error("No write")
    }
    suspend fun confirm(id:String): Turn=withContext(Dispatchers.IO) {
        mutex.withLock {
            val p=pending?.takeIf { it.request==id && it.day==date() && clock()-it.at in 0..120000 }
                ?: throw Clarify("确认已过期，请重新发送。")
            pending=null
            val config=settings()
            ensure(config==p.config && (if(p.trace.source=="local") device?.current()==null else if(p.trace.source=="device") device?.current()==p.trace.deviceId else config.key.isNotBlank() && device?.current()==null),"模型配置已更改，请重新发送。")
            ensure(store.lastChange()?.id==p.prior,"账单已变化，请重新发送。")
            execute(p.translation.raw,p.translation.intent,id,p.trace,p.translation,config).also { diagnostic.value=p.trace.summary() }
        }
    }
    suspend fun send(raw:String,manualCloud:Boolean=false,request:String=UUID.randomUUID().toString()):Turn=withContext(Dispatchers.IO) {
        mutex.withLock {
            store.reply(request)?.let { return@withLock Turn(it,if(it.unrecognized) UnrecognizedResult(raw,it.text) else null) }
            pending=null
            val trace=RequestTrace()
            try {
                val config=try { settings() } catch (e:Clarify) {
                    trace.failure=e.reason
                    // Do not persist unvalidated input when the configured key cannot be read.
                    throw e
                }
                ensure(!Dsml.contains(raw),"请直接描述要查的账单，不需要粘贴工具指令。")
                ensure(raw.length<=1000,"请缩短内容后再试。")
                ensure(!Regex("sk-[a-zA-Z0-9_-]{8,}|API\\s*Key|Bearer\\s",RegexOption.IGNORE_CASE).containsMatchIn(raw) &&
                    (config.key.isEmpty() || !raw.contains(config.key)),"请勿在对话中输入密钥。")
                val today=date()
                val input=NaturalText(raw)
                val localModel=device?.current()
                trace.deviceId=localModel
                val cloud = localModel==null && config.key.isNotBlank() && (manualCloud || config.auto)
                val asset = tools.assetRequest(raw)
                suspend fun proposeClaim(t: Translation): Turn {
                    val intent = t.intent as AssetTool
                    val validated = if (intent.tool == CLAIM_SETTLE) {
                        val plan = try { tools.claimPlan(raw) } catch (e: Clarify) {
                            return saveMiss(raw,e.reason,request,trace.source)
                        }
                        intent.copy(plan = plan)
                    } else intent
                    pending=Pending(t.copy(intent = validated),request,today,clock(),store.lastChange()?.id,config,trace)
                    return Turn(proposal=Proposal(request,preview(validated)))
                }
                if (asset != null && !cloud && localModel == null) {
                    trace.tool = (asset as? AssetTool)?.tool.orEmpty()
                    if (asset is AssetTool && asset.tool in setOf(CLAIM_SETTLE, CLAIM_MARK))
                        return@withLock proposeClaim(Translation(asset,org.json.JSONObject(),raw))
                    return@withLock execute(raw, asset, request, trace)
                }
                if (asset == null && cloud && !manualCloud) {
                    LocalRules.quickAction(input, today)?.let { return@withLock execute(raw,it,request,trace) }
                }
                val previous = lastQueryContext?.takeIf { it.date == today && store.reply(it.request)?.event == "query" }
                if (!cloud && localModel==null) {
                    val local = LocalRules.parse(raw, today, previous?.query,dictionary.snapshot(),model)
                    val turn=execute(raw,local,request,trace)
                    if (local is UnrecognizedResult) collectSample(raw,local,previous?.query)
                    return@withLock turn
                }
                trace.source=if(localModel==null) "cloud" else "device"
                val context = previous?.takeIf { it.config == config && it.modelId==localModel }?.query
                val categoryPaths = if (localModel == null) activeCategoryPaths() else emptyList()
                val t=try {
                    if(localModel==null) gateway.tracked(trace).translate(config,raw,today,context,trace,categoryPaths)
                    else requireNotNull(offline).translate(localModel,raw,today,context,trace)
                }
                catch(e:Clarify) {
                    trace.failure=e.reason
                    return@withLock saveMiss(raw,e.reason,request,trace.source)
                }
                currentCoroutineContext().ensureActive()
                ensure(device?.current()==localModel,"推理来源已更改，请重新发送。")
                if (asset != null || t.intent is AssetTool) {
                    if (asset !is AssetTool || t.intent !is AssetTool || t.intent.tool != asset.tool || t.intent.cents != asset.cents)
                        return@withLock saveMiss(raw,"请核对账户和金额，未执行账务操作。",request,trace.source)
                    if (asset.tool in setOf(CLAIM_SETTLE, CLAIM_MARK)) return@withLock proposeClaim(t)
                    if (asset.tool != INTERNAL && asset.tool != POCKET_PAY) return@withLock execute(raw, asset, request, trace)
                }
                if(localModel==null && t.intent is Lookup)
                    return@withLock cloudQuery(config,t,today,context,request,trace,categoryPaths)
                if (t.intent is ChitChat || t.intent is Lookup)
                    return@withLock execute(raw,t.intent,request,trace,t,config,categoryPaths)
                pending=Pending(t,request,today,clock(),store.lastChange()?.id,config,trace)
                Turn(proposal=Proposal(request,previewText(t.intent)))
            } catch (e:Clarify) {
                trace.failure=e.reason
                throw e
            } finally { diagnostic.value=trace.summary() }
        }
    }

    private suspend fun cloudQuery(config:AiConfig,first:Translation,today:LocalDate,context:Lookup?,
                                   key:String,trace:RequestTrace,categories: List<String> = emptyList()):Turn {
        val client=gateway.tracked(trace)
        val history=client.messages(first.raw,today,context,categories)
        var step=first
        for(round in 1..3) {
            val query=step.intent as Lookup
            val card=try { tools.preview(query) }
            catch(e:Clarify) { trace.failure=e.reason; return saveMiss(first.raw,e.reason,key,"cloud") }
            catch(_:ArithmeticException) { return saveMiss(first.raw,"金额超出可计算范围，请缩小查询区间。",key,"cloud") }
            val next=try {
                currentCoroutineContext().ensureActive()
                ensure(settings()==config && device?.current()==null,"推理配置已更改，已停止发送查询结果。")
                client.follow(config,step,card,today,history,if(round<3) trace else null)
            } catch(e:Clarify) {
                trace.failure=e.reason
                null
            }
            if(next?.intent is Lookup && round<3) {
                step=next
                continue
            }
            // A follow-up cannot turn a read into a write or cause a fourth tool execution.
            val answer=(next?.intent as? ChitChat)?.answer ?: trace.failure.takeIf { it.isNotBlank() } ?: card.text
            val msg=tools.commitQuery(first.raw,key,card,answer)
            lastQueryContext=QueryContext(key,today,query,config,null)
            collectSample(first.raw,query,context)
            return Turn(msg)
        }
        error("unreachable")
    }

    // Bind buttons to the original assistant message, never to a newer “last” bill.
    suspend fun changeCard(request: String, id: Long, cents: Long?): Turn = withContext(Dispatchers.IO) {
        mutex.withLock {
            pending = null
            val msg=tools.editCard(request,id,cents)
            lastQueryContext=null
            Turn(msg)
        }
    }

    private suspend fun execute(raw:String,intent:Intent,key:String,trace:RequestTrace,t:Translation?=null,config:AiConfig?=null,categories: List<String> = emptyList()):Turn {
        val source=trace.source
        val result=try {
            tools.execute(raw,intent,key,source)
        } catch(e:Clarify) {
            if(t!=null) trace.failure="工具执行条件不符"
            return saveMiss(raw,e.reason,key,source)
        } catch (_:IllegalArgumentException) { return saveMiss(raw,"金额、日期或关联条件不匹配，这次没有入账。",key,source) }
        catch (_:ArithmeticException) { return saveMiss(raw,"金额超出可计算范围，请缩小查询区间。",key,source) }
        val (card,msg)=result
        val priorQuery=lastQueryContext?.takeIf { it.date==date() }?.query
        lastQueryContext=if(intent is Lookup) QueryContext(key,LocalDate.parse(msg.day),intent,config,trace.deviceId) else null
        if (t==null || config==null || intent is ChitChat || intent is AssetTool) return Turn(msg)
        // A network failure after commit must never cause a second posting.
        currentCoroutineContext().ensureActive()
        val rendered=try {
            ensure(settings()==config,"配置已更改，已停止发送查询结果。")
            ensure(trace.deviceId==device?.current(),"推理来源已更改。")
            if(source=="device") requireNotNull(offline).phrase(requireNotNull(trace.deviceId),t,card,date())
            else gateway.tracked(trace).phrase(config,t,card,date(),categories)
        } catch (e:Clarify) {
            trace.failure=e.reason
            (if(intent is Lookup) "" else "已处理，请勿重复提交。")+e.reason
        }
        val clean=Dsml.clean(rendered)
        if (clean!=msg.text) store.finish(msg.id,key,clean)
        if(source=="cloud") collectSample(raw,intent,priorQuery)
        return Turn(msg.copy(text=clean))
    }
    // A cloud tool must already have succeeded. This diagnostic can never gate routing or replay a write.
    private suspend fun collectSample(raw:String,intent:Intent,previous:Lookup?) {
        val queue=samples ?: return
        try {
            if (raw.length !in 1..280 || !queue.read().enabled) return
            val lexicon=dictionary.snapshot()
            val tag=OrthogonalTagger.tag(NaturalText(raw),lexicon)
            if (intent !is UnrecognizedResult && DecisionTable.resolve(tag,date(),previous,lexicon,model) !is UnrecognizedResult) return
            val label=when (intent) {
                is AssetTool -> return
                is Lookup -> if (intent.mode==StatMode.COUNTERPARTY_OR_SUB) IntentClass.DEBT_OR_SUB else IntentClass.QUERY
                is Record, is Edit -> IntentClass.BOOKKEEP
                is Debt -> IntentClass.DEBT_OR_SUB
                is UnrecognizedResult -> IntentClass.UNKNOWN
                is ChitChat -> return // A direct cloud answer may also be a clarification.
            }
            queue.add(tag,label,clock())
        } catch(e:CancellationException) { throw e }
        catch(_:Exception) { /* Private diagnostics are best effort. Never log the input. */ }
    }

    private suspend fun saveMiss(raw:String,reason:String,key:String,source:String) =
        Turn(tools.miss(raw,reason,key,source),UnrecognizedResult(raw,reason))
}
