package com.foldledger.app.core.ai

import androidx.room.InvalidationTracker
import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class Slot { NOISE, TIME_COARSE, TIME_FINE, ACTION, AMOUNT, QUERY_STAT, MERCHANT, CATEGORY,
    COUNTERPARTY, ITEM, SUBSCRIPTION, CHITCHAT }

data class WordRevision(val id:Long, val updated:Long, val created:Long)
data class BillWords(val id:Long, val merchant:String?, val note:String)

internal class Lexicon(private val words: Map<String,Slot>) {
    companion object { val empty = Lexicon(emptyMap()) }
    private val longest = words.keys.maxOfOrNull { it.length } ?: 0
    operator fun get(word:String) = words[word.lowercase()]
    fun longestAt(text:String, pos:Int): Pair<String,Slot>? {
        for (end in minOf(pos+longest,text.length) downTo pos+1) {
            val token = text.substring(pos,end)
            val type = get(token) ?: continue
            return token to type
        }
        return null
    }
}

/** One lazy cache per BillioAi. Invalidation only flags changed sources; no permanent polling job. */
internal class LedgerDictionary(private val db: FoldLedgerDatabase) {
    private val tables = arrayOf("transactions","categories","money_flow_contacts","subscriptions")
    private val dirty = tables.toMutableSet()
    private val lock = Mutex()
    private val observer = object: InvalidationTracker.Observer(tables) {
        override fun onInvalidated(tables: Set<String>) { synchronized(dirty) { dirty.addAll(tables) } }
    }
    private var current: Lexicon? = null
    private var revisions = emptyMap<Long,WordRevision>()
    private val bills = mutableMapOf<Long,BillWords>()
    private var categories = emptyList<String>()
    private var contacts = emptyList<String>()
    private var subscriptions = emptyList<String>()
    private val word = Regex("""[\p{IsHan}a-zA-Z0-9·+ &.\-]{2,40}""")
    private val parts = Regex("""[\s，,、:：/·()（）-]+""")

    suspend fun snapshot(): Lexicon = lock.withLock {
        if (current == null) db.invalidationTracker.addObserver(observer)
        val changed = synchronized(dirty) { dirty.toSet().also { dirty.clear() } }
        if (changed.isEmpty()) return@withLock requireNotNull(current)
        val store = db.chatStore()
        try {
            db.withTransaction {
                if ("categories" in changed) categories = store.categoryWords()
                if ("money_flow_contacts" in changed) contacts = store.contactWords()
                if ("subscriptions" in changed) subscriptions = store.subscriptionWords()
                if ("transactions" in changed) {
                    // An ID/revision projection also detects deletions and backdated imports.
                    val next = store.wordRevisions().associateBy { it.id }
                    val delta = next.filter { (id,rev) -> revisions[id]!=rev }.keys
                    bills.keys.retainAll(next.keys)
                    // Replacements may preserve all timestamps; refresh that ambiguous case.
                    val ids = if (next==revisions) next.keys else delta
                    for (batch in ids.chunked(500)) store.billWords(batch).associateByTo(bills) { it.id }
                    revisions = next
                }
            }
            val words = mutableMapOf<String,Slot>()
            fun put(text:String?, type:Slot) {
                val key = text?.trim()?.lowercase() ?: return
                if (word.matches(key) && key.any(Char::isLetter)) words[key]=type
            }
            val counts = mutableMapOf<String,Int>()
            for (bill in bills.values) {
                put(bill.note,Slot.ITEM)
                for (term in bill.note.split(parts).distinct()) if (word.matches(term))
                    counts[term]=(counts[term] ?: 0)+1
            }
            counts.filterValues { it>=2 }.keys.forEach { put(it,Slot.ITEM) }
            bills.values.forEach { put(it.merchant,Slot.MERCHANT) }
            categories.forEach { put(it,Slot.CATEGORY) }
            subscriptions.forEach { put(it,Slot.SUBSCRIPTION) }
            contacts.forEach { put(it,Slot.COUNTERPARTY) }
            Lexicon(words).also { current = it }
        } catch (e: Exception) {
            synchronized(dirty) { dirty.addAll(changed) }
            throw e
        }
    }
}
