package com.foldledger.app.core.ai

import com.foldledger.app.core.ai.Slot.*
import java.time.LocalDate

internal enum class Route { EDIT_OR_UNDO_LAST, BOOKKEEP, IOU, RECEIVABLE, QUERY, CHOICE, CHITCHAT, UNRECOGNIZED }

internal object DecisionTable {
    private val corrections = setOf("撤销","删除","删掉","改成","改为","改到","其实是")
    private val iou = setOf("借","借给","借了","还给","还了","还了我","还我","垫","垫付")
    private val client = setOf("结了","结款","未结","未结款","应收")
    private val incomplete = setOf("买了","花了","付了","吃了","喝了","记一笔","记账")
    private val unsafeClause = Regex("拼单|分摊|不确定|如果|假如|可能|对比|相比|分别|除了|还是|跟.+一起|退了没|是否退|报销")
    private val subscriptions = setOf("订阅","续费","会员","月卡","年卡","到期")
    private class Signals(val tagged:Tagged, val previous:Lookup?) {
        val words=tagged.tags.map { it.text }.toSet()
        val actions=tagged.tags.filter { it.slot==ACTION }.map { it.text }.toSet()
        val input=tagged.input
        val amount=tagged.has(AMOUNT)
        val edit=actions.any { it in corrections }
        val follow=previous!=null && (input.followUp || tagged.has(QUERY_STAT) || tagged.times.isNotEmpty())
        val sub=words.any { it in subscriptions }
        val question=tagged.has(QUERY_STAT) || input.isQuestion || input.requested || input.followUp ||
            SpokenQueries.looksLikeQuery(input.text)
        val read=question || follow && !amount && actions.isEmpty() ||
            !amount && (words.any { it in client || it=="甲方" } ||
                sub && !tagged.has(SUBSCRIPTION) ||
                tagged.times.isNotEmpty() && words.any { it in setOf("消费","支出","收入","开支","开销") })
        val choice=tagged.uncovered==0 && actions.isEmpty() && (tagged.times.isNotEmpty() || tagged.entities.isNotEmpty())
        val conflict=unsafeClause.containsMatchIn(input.text) ||
            (question && (edit || amount && !input.text.contains("两三百的"))) ||
            (read && !amount && (tagged.times.count { it.slot==TIME_FINE }>1 ||
                tagged.times.size>1 && !tagged.has(TIME_FINE))) ||
            (read && tagged.tags.filter { it.slot==MERCHANT }.map { LedgerVocabulary.canonical(it.text) }.distinct().size>1)
        // Unknown modifiers may not be silently discarded. A new short name can occupy a noun slot.
        val lowCoverage=tagged.uncovered>4 || tagged.residual.any { it.text.length>4 }
    }

    private val rules:List<Pair<Route,(Signals)->Boolean>> = listOf(
        Route.CHITCHAT to { it.tagged.chat!=null },
        Route.UNRECOGNIZED to { it.conflict || it.lowCoverage },
        Route.EDIT_OR_UNDO_LAST to { it.edit && !it.question },
        Route.RECEIVABLE to { it.amount && !it.question && it.words.any(client::contains) },
        Route.IOU to { it.amount && !it.question && it.words.any(iou::contains) },
        Route.BOOKKEEP to { !it.question && (it.amount || it.sub && it.tagged.has(SUBSCRIPTION) ||
            it.actions.any(incomplete::contains) && it.tagged.entities.isNotEmpty() && it.tagged.uncovered==0) },
        Route.QUERY to { it.read },
        Route.CHOICE to { it.choice },
        Route.CHITCHAT to { it.tagged.uncovered==0 && it.tagged.tags.isNotEmpty() && it.tagged.tags.all { t -> t.slot==NOISE } }
    )

    fun decide(tagged:Tagged, previous:Lookup?, model:()->TinyIntentClassifier?):Route {
        val s=Signals(tagged,previous)
        rules.firstOrNull { it.second(s) }?.let { return it.first }
        // Statistical hints can authorize a greeting or a read, never a transaction.
        val classifier=model() ?: return Route.UNRECOGNIZED
        val p=classifier.predict(tagged.input.text)
        if (p.confidence<0.80 || p.label==IntentClass.UNKNOWN) return Route.UNRECOGNIZED
        return when {
            p.label==IntentClass.CHITCHAT && classifier.hasLexicalEvidence(s.input.text) && !s.amount && tagged.entities.isEmpty() &&
                tagged.times.isEmpty() && s.actions.none { it in iou || it in client || it in incomplete } -> Route.CHITCHAT
            p.label==IntentClass.QUERY && !s.amount && tagged.uncovered==0 && tagged.entities.isNotEmpty() -> Route.QUERY
            else -> Route.UNRECOGNIZED
        }
    }

    fun resolve(tagged:Tagged, today:LocalDate, previous:Lookup?, lexicon:Lexicon,
                model:()->TinyIntentClassifier?):Intent {
        val input=tagged.input
        fun unknown():UnrecognizedResult {
            val gap=tagged.residual.maxByOrNull { it.text.length }?.text ?: input.text
            return UnrecognizedResult(input.rawText,"没理解「"+gap.take(18)+"」这部分，能换个说法吗？")
        }
        return when(decide(tagged,previous,model)) {
            Route.CHITCHAT -> ChitChat(tagged.chat ?: "嗯，我在听。")
            Route.EDIT_OR_UNDO_LAST -> LocalRules.correction(input.core,today) ?: unknown()
            Route.BOOKKEEP, Route.IOU, Route.RECEIVABLE -> LocalRules.posting(input,today)
            Route.QUERY -> followUp(input,today,previous) ?: lookup(tagged,today,lexicon) ?: unknown()
            Route.CHOICE -> UnrecognizedResult(input.rawText,"想查「"+input.subject.take(24)+"」的记录，还是刚记了一笔？")
            Route.UNRECOGNIZED -> unknown()
        }
    }

    private fun lookup(t:Tagged,today:LocalDate,lexicon:Lexicon):Lookup? {
        val text=t.queryText()
        val entity=t.entities.singleOrNull()
        if (entity?.slot==SUBSCRIPTION && lexicon[entity.text]==SUBSCRIPTION) {
            val range=QueryDates.extract(text.replace(entity.text,""),today)?.second ?: return null
            return if (range.label.isEmpty()) Lookup(QueryKind.SUBS,today,today.plusDays(30),entity.text)
                else Lookup(QueryKind.SUBS,range.start,range.end,entity.text)
        }
        // Protect names like 7号铺 and A&B from being split into dates, amounts or grammar.
        if (entity!=null && lexicon[entity.text]!=null && entity.slot in setOf(MERCHANT,ITEM,CATEGORY) &&
            entity.text.any { it.isDigit() || !it.isLetter() }) {
            val q=SpokenQueries.parse(text.replace(entity.text,"词项"),today) ?: return null
            return if(q.term=="词项") q.copy(term=entity.text) else null
        }
        val q=SpokenQueries.parse(text,today)
        if (q!=null) {
            val word=entity?.text ?: return q
            if (lexicon[word]!=null && q.term.removePrefix(word) in setOf("店","家","那家店","门店","那边","家的"))
                return q.copy(term=LedgerVocabulary.canonical(word))
            return q
        }
        if (t.uncovered!=0 || entity==null || t.has(AMOUNT) || t.has(QUERY_STAT) || t.input.isQuestion) return null
        val period=QueryDates.extract(text,today)?.second ?: return null
        if (period.start>today || entity.slot==COUNTERPARTY) return null
        val income=t.tags.any { it.text=="收入" || it.text=="工资" }
        return Lookup(if (income) QueryKind.INCOME else QueryKind.SPEND, period.start,
            minOf(today.plusDays(1),period.end),LedgerVocabulary.canonical(entity.text),scope=period.label)
    }
}
