package com.foldledger.app.core.ai

import com.foldledger.app.core.data.RefundRepository
import com.foldledger.app.core.data.lifecycle.ItemCost
import com.foldledger.app.core.data.moneyflow.MoneyFlowRepository
import com.foldledger.app.core.data.subscriptions.*
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.*
import com.foldledger.app.core.model.*
import java.time.*

internal fun money(n: Long) = MoneyFormatter.formatDisplay(n)
internal class Clarify(val reason: String) : RuntimeException()
internal fun ensure(ok: Boolean, why: String) { if (!ok) throw Clarify(why) }
internal data class QuerySample(val date: LocalDate, val merchant: String, val category: String,
    val amountMinor: Long, val netMinor: Long, val title:String="")

// Only project a product identifier from a free-form note, never the rest of the note.
private val phoneModel=Regex(
    """(?i)(?:iPhone|Pixel|小米|红米|华为|vivo|OPPO|三星|一加|荣耀|Redmi|Xiaomi|Samsung|Huawei|苹果)\s*(?:(?:Galaxy|Mate|Pura|Note|Find|Magic|Mix|Fold|Flip|Nova|Pro|Max|Ultra|Plus|Mini|[A-Z]{1,2})\s*){0,3}\d{1,4}(?!\d)(?:\s*(?:Pro|Max|Ultra|Plus|Mini|Fold|Flip|青春版|至尊版|[a-z]\b)){0,3}"""
)
internal data class ResultCard(val text: String, val event: String, val ids: List<Long> = emptyList(),
    val amount: Long? = null, val count: Int = ids.size, val subscriptionId: Long? = null, val samples: List<QuerySample> = emptyList(),
    val balance:Long?=null, val daily:Map<LocalDate,Long> = emptyMap())

internal class LedgerQueries(private val db: FoldLedgerDatabase, val today: LocalDate, private val zone: ZoneId,
    private val now: Long) {
    private val flow = MoneyFlowRepository(db,{now},{zone})
    private val refunds = RefundRepository(db,{now},{zone})
    fun midnight(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()
    fun day(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    private suspend fun subs(q: Lookup) = db.subscriptionDao().subscriptions().filter {
        it.statusType.scheduled && (q.term != "扣费" || it.autoRenew) &&
            (q.term in listOf("","扣费","订阅","到期") || it.name.contains(q.term,true)) && it.dueDate >= q.start && it.dueDate < q.end
    }.sortedBy { it.nextDueDay }

    private suspend fun scan(q: Lookup, visit: (TransactionEntity, Long) -> Unit) {
        val type = if (q.kind==QueryKind.INCOME) TransactionType.INCOME else TransactionType.EXPENSE
        val projection = refunds.read()
        val credits = projection.markedIncome.mapTo(hashSetOf()) { it.id }
        val group = if (LedgerVocabulary.grouped(q)) {
            LedgerVocabulary.matcher(q,db.categoryDao().getAllOnce().associate { it.id to it.name })
        } else null
        val names=if(q.terms.isEmpty() && q.excludeKeywords.isEmpty()) emptyMap()
            else db.categoryDao().getAllOnce().associate { it.id to it.name }
        val alternatives=q.terms.map { word ->
            val single=q.copy(term=LedgerVocabulary.canonical(word))
            if(LedgerVocabulary.grouped(single)) LedgerVocabulary.matcher(single,names)
            else { row:TransactionEntity -> row.note.contains(word,true) || row.merchant.orEmpty().contains(word,true) ||
                names[row.primaryCategoryId].orEmpty().contains(word,true) || names[row.subCategoryId].orEmpty().contains(word,true) }
        }
        val vehicle = q.term=="车辆" || q.term=="保养"
        val linked = if (vehicle) {
            val cars = db.lifecycleDao().items().filter { it.category=="car" }.map { it.id }.toSet()
            db.lifecycleDao().links().filter { it.itemId in cars && (q.term=="车辆" || it.kind==ItemCost.CARE.key) }.map { it.billId }.toSet()
        } else emptySet()
        var offset = 0
        do {
            val page = db.chatStore().page(type.name,midnight(q.start),minOf(midnight(q.end),now+1),
                if (vehicle || group!=null) "" else q.term,offset)
            for (row in page) {
                if (row.id in credits || (row.id !in linked && group?.invoke(row)==false)) continue
                if(alternatives.isNotEmpty() && alternatives.none { it(row) }) continue
                if(q.excludeKeywords.any { word -> row.note.contains(word,true) || row.merchant.orEmpty().contains(word,true) ||
                    names[row.primaryCategoryId].orEmpty().contains(word,true) || names[row.subCategoryId].orEmpty().contains(word,true) }) continue
                val net = projection.netFor(row)
                if (net > 0 && net in q.minimum..q.maximum) visit(row,net)
            }
            offset += page.size
        } while (page.size==350)
    }

    suspend fun answer(q: Lookup): ResultCard {
        if (q.kind==QueryKind.SUBS) {
            val rows = subs(q)
            val sum = rows.fold(0L) { n,s -> Math.addExact(n,s.expectedMinor) }
            return ResultCard(if (rows.isEmpty()) "这段时间没有符合条件的订阅。" else
                rows.joinToString("、",limit=10) { it.name+" "+it.dueDate+" "+money(it.expectedMinor) }+"，预计共 "+money(sum),
                "query",amount=sum,count=rows.size)
        }
        if (q.kind in setOf(QueryKind.LENT,QueryKind.BORROWED,QueryKind.CLIENTS)) {
            val contacts = flow.getSnapshotOnce(today).contacts.filter {
                q.term.isBlank() || it.contact.name==q.term || it.contact.nickname==q.term
            }.mapNotNull { c ->
                val n = when (q.kind) {
                    QueryKind.LENT -> c.lentOutRemainingMinor
                    QueryKind.BORROWED -> c.borrowedInRemainingMinor
                    else -> c.receivableRemainingMinor
                }
                if (n>0) c.contact.name to n else null
            }
            val title = when(q.kind) { QueryKind.LENT -> "别人欠你"; QueryKind.BORROWED -> "你欠别人"; else -> "甲方待收" }
            val sum = contacts.fold(0L) { total,p -> Math.addExact(total,p.second) }
            return ResultCard(title+"共 "+money(sum)+contacts.joinToString("",limit=12) { " · "+it.first+" "+money(it.second) },
                "query",amount=sum,count=contacts.size)
        }
        if (q.terms.isEmpty() && q.excludeKeywords.isEmpty() && q.mode==StatMode.LAST && q.kind!=QueryKind.INCOME && q.term.isNotBlank() && !LedgerVocabulary.grouped(q) && q.minimum==0L && q.maximum==Long.MAX_VALUE) {
            val purchases=db.chatStore().purchases(q.term,midnight(q.start),minOf(now+1,midnight(q.end)))
            purchases.firstOrNull()?.let { row ->
                val net=refunds.read().netFor(row)
                return ResultCard((if(purchases.size>1) "最近一次 " else "")+dateLabel(day(row.occurredAtEpochMs),day(row.occurredAtEpochMs).plusDays(1),today)+"（距今 "+daysAgo(row)+" 天） · "+q.term+
                    " 购入 "+money(row.amountMinor)+(if(net!=row.amountMinor) "，净支出 "+money(net) else ""),
                    "query",listOf(row.id),net,1,samples=listOf(sample(row,net,db.categoryDao().getAllOnce().associate { it.id to it.name })))
            }
        }
        val names=db.categoryDao().getAllOnce().associate { it.id to it.name }
        val scope=dateLabel(q.start,q.end,today,q.scope)
        val label=listOf(scope,q.term).filter(String::isNotEmpty).joinToString(" · ")
        val what=if (q.kind==QueryKind.INCOME) "收入" else "净支出"
        var count=0
        var sum=0L
        val ids=mutableListOf<Long>()
        val samples=mutableListOf<QuerySample>()
        // Bound the working set even for all-time queries. Ties keep scan order (newest first).
        val ranked=if(q.sortBy=="amount_desc") java.util.PriorityQueue<Pair<Long,TransactionEntity>>(
            compareBy<Pair<Long,TransactionEntity>> { it.first }.thenBy { it.second.occurredAtEpochMs }.thenBy { it.second.id }
        ) else null
        var match: TransactionEntity?=null
        var value=0L
        val totals=linkedMapOf<LocalDate,Long>()
        fun collect(row:TransactionEntity,net:Long) {
            count++
            sum=Math.addExact(sum,net)
            if(ranked!=null) {
                ranked.add(net to row)
                if(ranked.size>10000) ranked.poll()
            } else {
                if (ids.size<10000) ids+=row.id
                if (samples.size<30) samples+=sample(row,net,names)
            }
        }
        scan(q) { row,net ->
            when(q.mode) {
                StatMode.FIRST, StatMode.LAST, StatMode.MIN, StatMode.MAX -> {
                    if (match==null || q.mode==StatMode.FIRST || q.mode==StatMode.MIN && net<value ||
                        q.mode==StatMode.MAX && net>value) { match=row; value=net }
                }
                StatMode.DAILY, StatMode.MAX_DAY -> {
                    if(q.mode==StatMode.DAILY) collect(row,net)
                    val day=day(row.occurredAtEpochMs)
                    totals[day]=Math.addExact(totals[day] ?: 0L,net)
                }
                else -> collect(row,net)
            }
        }
        match?.let { row ->
            val title=row.merchant?.takeIf(String::isNotBlank) ?: row.note.ifBlank { "支出" }
            val at=day(row.occurredAtEpochMs)
            return ResultCard(dateLabel(at,at.plusDays(1),today)+"（距今 "+daysAgo(row)+" 天） · "+title+
                " "+money(value)+(if (value!=row.amountMinor) "（原价 "+money(row.amountMinor)+"）" else ""),
                "query",listOf(row.id),value,1,samples=listOf(sample(row,value,names)))
        }
        val peak=if(q.mode==StatMode.MAX_DAY) totals.maxByOrNull { it.value }?.key else null
        if (peak!=null) scan(q.copy(start=peak,end=peak.plusDays(1)),::collect)
        if (count==0) return ResultCard(label+" 暂时没查到相关账单。","query",amount=0)
        if(ranked!=null) {
            val ordered=generateSequence { ranked.poll() }.toList().asReversed()
            ids+=ordered.map { it.second.id }
            samples+=ordered.take(30).map { sample(it.second,it.first,names) }
        }
        val limitNote = if (ids.size<count) "，明细显示前 "+ids.size+" 笔" else ""
        val avg = if (q.mode==StatMode.AVG) "，平均每笔 "+money((sum/count) + if ((sum%count)*2 >= count) 1 else 0) else ""
        val peakLabel=if (peak==null) "" else "花得最多的是"+dateLabel(peak,peak.plusDays(1),today)+"，"
        val daily=if(q.mode==StatMode.DAILY) totals.toSortedMap() else emptyMap()
        val trend=daily.entries.joinToString("") { "\n"+it.key+"  "+money(it.value) }
        return ResultCard(label+peakLabel+"共 "+count+" 笔，"+what+" "+money(sum)+avg+limitNote+trend,"query",ids,sum,count,samples=samples,daily=daily)
    }

    private fun daysAgo(row:TransactionEntity) = today.toEpochDay()-day(row.occurredAtEpochMs).toEpochDay()
    fun sample(row: TransactionEntity, net:Long, names:Map<Long,String>) =
        QuerySample(day(row.occurredAtEpochMs),row.merchant.orEmpty(),names[row.primaryCategoryId].orEmpty(),row.amountMinor,net,
            phoneModel.find(row.note.take(160))?.value?.replace(Regex("\\s+")," ")?.take(48).orEmpty())

    suspend fun signals(): Signals {
        val shops = mutableMapOf<String,Int>()
        val frequent=Regex("麦当劳|肯德基|瑞幸|星巴克|袁记云饺|喜茶|霸王茶姬|蜜雪冰城|汉堡王")
        val safeShop=Regex("[a-zA-Z一-龥]{2,12}")
        var max=0L
        var zero=true
        scan(Lookup(QueryKind.SPEND,today.minusDays(29),today.plusDays(1))) { row,net ->
            if (day(row.occurredAtEpochMs)==today) zero=false
            max=maxOf(max,net)
            val shop = row.merchant?.takeIf { it.isNotBlank() } ?: frequent.find(row.note)?.value
            if (shop!=null && safeShop.matches(shop)) shops[shop]=(shops[shop] ?: 0)+1
        }
        val snap=flow.getSnapshotOnce(today)
        val owe=snap.contacts.maxByOrNull { it.lentOutRemainingMinor }?.takeIf { it.lentOutRemainingMinor>0 }
        val monday=today.plusDays(8L-today.dayOfWeek.value)
        return Signals(zero,shops.entries.sortedByDescending { it.value }.firstOrNull { it.value>=3 && LocalRules.parse("今年"+it.key+"统计",today) is Lookup }?.toPair(),
            owe?.let { it.contact.name to it.lentOutRemainingMinor },snap.totalReceivableRemainingMinor>0,
            subs(Lookup(QueryKind.SUBS,monday,monday.plusWeeks(1),"扣费")).size,max.takeIf { it>=100000 })
    }
}
