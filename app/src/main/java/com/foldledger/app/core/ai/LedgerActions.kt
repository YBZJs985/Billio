package com.foldledger.app.core.ai

import com.foldledger.app.core.data.*
import com.foldledger.app.core.data.assets.resolvePaymentAccount
import com.foldledger.app.core.data.lifecycle.*
import com.foldledger.app.core.data.autoaccounting.PaymentCategoryClassifier
import com.foldledger.app.core.data.autoaccounting.PaymentKind
import com.foldledger.app.core.data.moneyflow.*
import com.foldledger.app.core.data.subscriptions.*
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.*
import com.foldledger.app.core.database.entity.MoneyFlowItemKind.*
import com.foldledger.app.core.model.*
import java.time.*
import java.util.UUID

/** Called only inside the same Room transaction as the chat turn. */
internal class LedgerActions(private val db: FoldLedgerDatabase, private val now: Long, private val zone: ZoneId) {
    private val today=Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    private val ledger=LocalLedgerRepository(db,{now},{zone})
    private val refunds=RefundRepository(db,{now},{zone})
    private val flows=MoneyFlowRepository(db,{now},{zone})
    private val subscriptions=SubscriptionRepository(db,ledger)
    private val lifecycle=LifecycleRepository(db)
    private val queries=LedgerQueries(db,today,zone,now)

    suspend fun run(intent: Intent, key: String): ResultCard = when(intent) {
        is AssetTool -> error("Asset tools require the original request")
        is ChitChat -> ResultCard(intent.answer,"")
        is Lookup -> queries.answer(intent)
        is Record -> record(intent,key)
        is Debt -> debt(intent,key)
        is Edit -> edit(intent)
        is UnrecognizedResult -> throw Clarify(intent.unclearReason)
    }

    // Only cloud-confirmed writes need an outgoing projection, from the committed row values.
    suspend fun withWriteDetails(card: ResultCard): ResultCard {
        if (card.event !in setOf("create","update","undo") || card.ids.isEmpty()) return card
        val names = db.categoryDao().getAllOnce().associate { it.id to it.name }
        val rows = db.transactionDao().getByIds(card.ids.take(3))
        return card.copy(samples=rows.map { queries.sample(it,it.amountMinor,names) })
    }

    private fun timestamp(day: LocalDate,hour: Int?=null): Long {
        ensure(day<=today && day.year>=1900,"请确认实际发生日期。")
        return if (day==today && hour==null) now else minOf(now,day.atTime(hour ?: 12,0).atZone(zone).toInstant().toEpochMilli())
    }

    private suspend fun checkDuplicate(type: TransactionType,cents: Long,day: LocalDate,note: String) {
        val start=queries.midnight(day)
        val end=queries.midnight(day.plusDays(1))
        val store=db.chatStore()
        val scheduled=db.scheduledTransactionDao().getAllRulesOnce().any {
            it.isEnabled && it.type==type && it.amountMinor==cents &&
                (it.nextRunDay==day.toEpochDay() || it.lastRunDay==day.toEpochDay())
        }
        val awaiting=db.chatStore().scheduledPending(day.toEpochDay(),type.name,cents)
        ensure(!scheduled && !awaiting && !store.pending(cents,start,end) && !store.duplicate(type.name,cents,start,end,note),
            "当天已有同额账单、待确认支付或定时安排。先核对一下，这次没重复记。")
    }

    private fun matchCategory(all: List<CategoryEntity>, path: String): Pair<Long, Long?>? {
        val cleaned = path.trim()
        if (cleaned.isEmpty()) return null
        val primaries = all.filter { it.parentId == null }
        fun lookup(candidate: String): Pair<Long, Long?>? {
            val hasSlash = '/' in candidate
            val primary = primaries.singleOrNull { it.name == candidate.substringBefore('/').trim() }
            val leafName = candidate.substringAfter('/', "").trim().ifEmpty { candidate }
            val leaf = all.singleOrNull {
                it.name == leafName && it.parentId != null &&
                    (primary == null || primary.id == it.parentId) && primaries.any { p -> p.id == it.parentId }
            }
            if (hasSlash) {
                return if (primary != null && leaf != null) primary.id to leaf.id else null
            }
            if (primary != null) return primary.id to leaf?.id
            if (leaf != null) return requireNotNull(leaf.parentId) to leaf.id
            return null
        }
        return lookup(cleaned)
            ?: cleaned.replace(Regex("""\s*[>\-·]\s*"""), "/").takeIf { it != cleaned }?.let(::lookup)
    }

    private suspend fun categories(type: TransactionType,path: String,exact: Boolean=false,note:String=""): Pair<Long,Long?> {
        val all=db.categoryDao().getAllActiveOnce().filter { it.type==type }
        val primaries=all.filter { it.parentId==null }
        val fallbackNames=setOf("其他","其它","其他支出","其他收入")
        val trimmed=path.trim()
        if (exact || trimmed !in fallbackNames) {
            matchCategory(all,trimmed)?.let { return it }
        }
        if (!exact && type==TransactionType.EXPENSE && note.isNotBlank()) {
            inferExpense(note)?.let { inferred ->
                matchCategory(all,inferred)?.let { return it }
            }
            val suggestion=PaymentCategoryClassifier.suggest(all,note,PaymentKind.MERCHANT)
            suggestion.primaryId?.let { return it to suggestion.childId }
        }
        if (!exact) {
            matchCategory(all,trimmed)?.let { return it }
            primaries.firstOrNull { it.name in fallbackNames }?.let { return it.id to null }
        }
        throw Clarify("当前分类里找不到「"+path+"」，要放在哪一类？")
    }

    internal suspend fun previewEntryLabels(e: Entry, activeAccounts: List<AssetAccountEntity>): Pair<String, String?> {
        val catLabel = runCatching {
            val (pId, sId) = categories(e.type, e.category, note = e.note)
            val all = db.categoryDao().getAllActiveOnce()
            val pName = all.firstOrNull { it.id == pId }?.name
            val sName = sId?.let { id -> all.firstOrNull { it.id == id }?.name }
            listOfNotNull(pName, sName).joinToString("/").ifBlank { e.category }
        }.getOrDefault(e.category)
        val accountLabel = e.account?.let { resolvePaymentAccount(activeAccounts, it)?.name }
        return catLabel to accountLabel
    }

    private suspend fun record(r: Record,key: String): ResultCard {
        val ids=mutableListOf<Long>()
        val lines=mutableListOf<String>()
        var subId: Long?=null
        var total=0L
        var linked=false
        val activeAccounts = if (r.entries.any { !it.account.isNullOrBlank() }) {
            db.assetAccountDao().getAllAccountsOnce().filterNot { it.isArchived }
        } else emptyList()
        for ((index,e) in r.entries.withIndex()) {
            checkDuplicate(e.type,e.cents,e.day,e.note)
            val (p,s)=categories(e.type,e.category,note=e.note)
            val id=ledger.recordTransaction(e.type,e.cents,p,s,e.note,timestamp(e.day,e.hour),TransactionSource.MANUAL)
            val matchedAccount = e.account?.let { resolvePaymentAccount(activeAccounts, it) }
            if (matchedAccount != null) {
                db.assetAccountDao().bindTransactionAsset(TransactionAssetEntity(id, matchedAccount.id))
            }
            ids+=id
            total=Math.addExact(total,e.cents-e.offset)
            var line=(if(e.type==TransactionType.INCOME) "收入 " else "支出 ")+e.note+" "+money(e.cents)+
                (matchedAccount?.let { " · "+it.name } ?: "")
            if (e.offset>0) {
                val tag=if(e.aa) "AA 返款" else "退款"
                ids+=refunds.record(id,e.offset,e.day,tag,"ai-"+key+"-"+index)
                line+="，"+tag+" "+money(e.offset)+"，净支出 "+money(e.cents-e.offset)
                linked=true
            }
            if (e.cycle!=null) {
                subId=subscribe(e,id,p,s)
                line+=" · "+e.cycle.label+"，下次到期 "+db.subscriptionDao().get(subId)?.dueDate
                linked=true
            }
            if (e.car || e.sale!=null) {
                val detail=linkItem(e,id)
                if (detail!=null) { line+=detail; linked=true }
                else if (e.car) line+=" · 车辆"
            }
            lines+=line
        }
        return ResultCard(lines.joinToString("\n"),if(linked) "linked" else "create",ids,
            total.takeIf { r.entries.map { it.type }.distinct().size==1 },lines.size,subId)
    }

    private suspend fun subscribe(e: Entry,id: Long,p: Long,s: Long?): Long {
        val cycle=requireNotNull(e.cycle)
        val same=db.subscriptionDao().subscriptions().filter { it.name.replace(" ","").equals(e.note.replace(" ",""),true) }
        ensure(same.size<=1,"有多个同名订阅，请在订阅页选择。")
        val old=same.firstOrNull()
        if (old!=null) {
            ensure(old.cycleType==cycle && old.statusType.scheduled && old.dueDate<=e.day.plusDays(7) &&
                db.subscriptionDao().renewals().none { it.subscriptionId==old.id && it.paidDay==e.day.toEpochDay() },
                "已有同名订阅，请核对续费周期和本期付款。")
            subscriptions.renew(RenewalRequest(old.id,old.dueDate,e.cents,e.day,null,p,s,e.note,linkTransactionId=id),zone)
            if(e.remind) {
                val updated=requireNotNull(db.subscriptionDao().get(old.id))
                val days=(parseReminderDays(updated.reminderDays).orEmpty()+1).distinct()
                subscriptions.save(updated.copy(reminderDays=days.joinToString(",")),previousDueDay=updated.nextDueDay)
            }
            return old.id
        }
        val next=cycle.advance(e.day,e.day.dayOfMonth,null)
        val sub=SubscriptionEntity(name=e.note,iconKey="membership",themeKey="gold",expectedMinor=e.cents,
            primaryCategoryId=p,subCategoryId=s,startDay=e.day.toEpochDay(),nextDueDay=next.toEpochDay(),
            anchorDay=e.day.dayOfMonth,cycle=cycle.name,customDays=null,autoRenew=false,reminderDays=if(e.remind) "1" else "",
            reminderMinute=540,note="",status=SubscriptionStatus.ACTIVE.name)
        return subscriptions.save(sub,firstPaymentId=id,zone=zone,nowEpochMs=now)
    }

    private suspend fun linkItem(e: Entry,id: Long): String? {
        val name=e.sale
        val candidates=db.lifecycleDao().items().filter { it.endDay==null &&
            if (name==null) it.category=="car" else it.name.contains(name,true) }
        ensure(candidates.size<=1,"有多个匹配物品，请先在物品页选定。")
        var item=candidates.singleOrNull()
        fun uid()=UUID.randomUUID().toString()
        suspend fun allocation(bill: Long,kind: ItemCost,cents: Long) =
            LifecycleAllocation(uid(),requireNotNull(lifecycle.bill(bill)),kind,cents)
        if (item==null && name!=null) {
            val originals=db.chatStore().page("EXPENSE",0,now+1,name,0)
                .filter { it.note.removePrefix("买了").removePrefix("购买")==name && it.occurredAtEpochMs<=timestamp(e.day) }
            ensure(originals.size<=1,"找到多笔同名购入记录，请先确认原物品。")
            val original=originals.singleOrNull() ?: return " · 未找到原购入账单"
            ensure(db.lifecycleDao().linksForBill(original.id).isEmpty(),"原账单已关联其他物品，请先核对。")
            val cat=ItemCategory.suggest(name,"")
            item=LifecycleItemEntity(uid(),name,cat.key,cat.icon,queries.day(original.occurredAtEpochMs).toEpochDay(),false)
            lifecycle.saveItem(item,false,allocation(original.id,ItemCost.PURCHASE,original.amountMinor),LifecyclePhotoChange.Keep)
        }
        val target=item ?: return null
        if (name==null) {
            lifecycle.link(target.id,allocation(id,ItemCost.CARE,e.cents),false)
            return " · 已关联 "+target.name
        }
        lifecycle.end(target.id,ItemEnd.SALE,e.day.toEpochDay(),false,allocation(id,ItemCost.SALE,e.cents),false)
        val stats=lifecycle.snapshot(today,zone).records.single { it.item.id==target.id }
        return if (stats.daily!=null) " · 持有 "+stats.days+" 天，净成本 "+money(stats.net.toBigDecimal().longValueExact())
            else " · 购入成本待核对"
    }

    private suspend fun debt(d: Debt,key: String): ResultCard {
        val business=d.kind==RECEIVABLE
        val type=if (business) MoneyFlowContactKind.CLIENT else MoneyFlowContactKind.PERSON
        val matches=flows.getSnapshotOnce(today).contacts.filter { c ->
            (c.contact.name==d.name || c.contact.nickname==d.name) &&
                (c.contact.kindType==type || c.items.any { it.item.kindType==d.kind })
        }
        ensure(matches.size<=1,"有多个同名往来对象，请到往来页确认。")
        val contact=matches.firstOrNull()
        ensure(contact!=null || !d.settle,"没找到"+d.name+"这个方向的未结款，先核对一下名字？")
        val cid=contact?.contact?.id ?: flows.createContact(d.name,kind=type)
        val ids=mutableListOf<Long>()
        val time=timestamp(d.day)
        if (!d.settle) {
            val sub=when { business -> MoneyFlowSubType.COMMERCIAL; d.advance -> MoneyFlowSubType.ADVANCE; else -> MoneyFlowSubType.LOAN }
            flows.createItem(cid,d.kind,sub,d.cents,time,title=if(business) "项目款" else sub.label,requestKey="ai-"+key)
        } else {
            val open=requireNotNull(contact).items.filter { it.item.kindType==d.kind && !it.status.isClosed && it.remainingMinor>0 && it.item.occurredAtEpochMs<=time }
            val balance=open.fold(0L) { n,i -> Math.addExact(n,i.remainingMinor) }
            ensure(d.cents<=balance,"这个方向可核销 "+money(balance)+"，这次的金额再确认一下？")
            val allocations=MoneyFlowEngine.computeFifoAllocations(open,d.cents)
            val touched=open.filter { row -> allocations.any { it.itemId==row.item.id } }.map { it.item }
            val rule=touched.first()
            ensure(touched.all { it.autoRecordIncome==rule.autoRecordIncome && it.incomePrimaryCategoryId==rule.incomePrimaryCategoryId &&
                it.incomeSubCategoryId==rule.incomeSubCategoryId && it.defaultAssetId==rule.defaultAssetId && it.defaultLedgerId==rule.defaultLedgerId },
                "这些往来款的入账设置不同，请分开核销。")
            val income=business && rule.autoRecordIncome
            if (income) checkDuplicate(TransactionType.INCOME,d.cents,d.day,d.name)
            val sid=flows.recordSettlement(cid,d.kind,if(business) SettlementEventType.RECEIPT else SettlementEventType.REPAYMENT,
                d.cents,time,customAllocations=allocations,recordAsIncome=income,incomePrimaryCategoryId=rule.incomePrimaryCategoryId,
                incomeSubCategoryId=rule.incomeSubCategoryId,assetId=rule.defaultAssetId,ledgerId=rule.defaultLedgerId,requestKey="ai-"+key)
            db.moneyFlowDao().getSettlementById(sid)?.linkedTransactionId?.let { ids+=it }
        }
        val c=flows.getSnapshotOnce(today).contacts.single { it.contact.id==cid }
        val message=when(d.kind) {
            LENT_OUT -> d.name+"还欠你 "+money(c.lentOutRemainingMinor)
            BORROWED_IN -> "你还欠"+d.name+" "+money(c.borrowedInRemainingMinor)
            RECEIVABLE -> d.name+"待结项目款 "+money(c.receivableRemainingMinor)
        }
        return ResultCard((if(d.settle) "已核销 " else "已登记 ")+money(d.cents)+"，"+message+
            (if(ids.isEmpty()) "" else "，已关联收入"),"debt",ids,d.cents,1,
            balance=when(d.kind) {
                LENT_OUT -> c.lentOutRemainingMinor
                BORROWED_IN -> c.borrowedInRemainingMinor
                RECEIVABLE -> c.receivableRemainingMinor
            })
    }

    private suspend fun edit(e: Edit): ResultCard {
        val last=db.chatStore().lastChange()?.takeIf { it.event in listOf("create","update") && it.day==today.toString() }
            ?: throw Clarify("没找到今天可直接修改的上一笔。关联账单请在对应详情里处理。")
        return editCard(last, e)
    }

    suspend fun editCard(last: ChatMessage, e: Edit, target: Long? = null): ResultCard {
        ensure(last.event in setOf("create","update") && last.role=="assistant","这笔需要在账单详情里处理。")
        val rows=db.transactionDao().getByIds(last.transactionIds)
        val id=target ?: if (e.match.isEmpty()) last.transactionIds.last() else rows.singleOrNull { it.note==e.match && it.amountMinor==e.previous }?.id
        val row=rows.singleOrNull { it.id==id && !it.isDeleted } ?: throw Clarify("刚才那组账单里没找到唯一匹配的一笔。")
        ensure(db.claimDao().find(row.id) == null, "报销账单请在账单详情里修改或撤销。")
        ensure(stamp(row) in last.editStamps && row.source==TransactionSource.MANUAL &&
            db.subscriptionDao().renewalForTransaction(row.id)==null && db.lifecycleDao().linksForBill(row.id).isEmpty() &&
            !refunds.hasActiveRefunds(row.id) && !refunds.isMarked(row.id),"这笔已变更或有关联，请打开账单核对。")
        if (e.undo) {
            check(ledger.softDeleteTransaction(row.id))
            return ResultCard("已撤销 "+row.note+" "+money(row.amountMinor),"undo",listOf(row.id),row.amountMinor)
        }
        val (primary,sub)=e.category?.let { categories(row.type,it,true) } ?: (row.primaryCategoryId to row.subCategoryId)
        val cost=e.cents ?: row.amountMinor
        ledger.updateTransaction(row.id,row.type,cost,primary,sub,row.note,e.day?.let { minOf(now,Instant.ofEpochMilli(row.occurredAtEpochMs).atZone(zone).with(it).toInstant().toEpochMilli()) } ?: row.occurredAtEpochMs)
        return ResultCard(row.note+" 已改为 "+(e.day?.toString() ?: e.category ?: money(cost)),"update",listOf(row.id),cost)
    }
}

internal fun stamp(row: TransactionEntity) = listOf(row.id,row.createdAtEpochMs,row.updatedAtEpochMs,row.amountMinor,
    row.primaryCategoryId,row.subCategoryId,row.note.hashCode(),row.occurredAtEpochMs,row.type).joinToString(":")
