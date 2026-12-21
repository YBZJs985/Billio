package com.foldledger.app.core.ai

import androidx.room.*
import com.foldledger.app.core.database.entity.TransactionEntity
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "ai_messages", indices = [Index("day"), Index(value = ["requestId", "role"], unique = true)])
data class ChatMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val requestId: String, val role: String, val text: String, val day: String,
    val timestamp: Long, val source: String, val unrecognized: Boolean = false,
    val ids: String = "", val event: String = "", val snapshots: String = "",
    val subscriptionId: Long? = null
) {
    val transactionIds: List<Long> get() = ids.split(',').mapNotNull(String::toLongOrNull)
}

// Room 17 stores edit stamps on the first line. Old rows have no local card suffix.
// Only the device writes this snapshot. finish() can change the bubble, never the card.
internal val ChatMessage.editStamps get() = snapshots.substringBefore('\n').split(',')
internal val ChatMessage.cardSummary get() = snapshots.substringAfter('\n', "")

@Dao
interface ChatStore {
    @Insert suspend fun append(message: ChatMessage): Long
    @Query("SELECT * FROM ai_messages ORDER BY id DESC LIMIT :limit OFFSET :offset")
    fun history(limit: Int, offset: Int): Flow<List<ChatMessage>>
    @Query("SELECT * FROM ai_messages WHERE day=:date ORDER BY id")
    fun day(date: String): Flow<List<ChatMessage>>
    @Query("SELECT day FROM ai_messages ORDER BY id DESC LIMIT 1")
    fun lastDate(): Flow<String?>
    @Query("SELECT EXISTS(SELECT 1 FROM ai_messages WHERE day=:date)")
    fun hasDay(date: String): Flow<Boolean>
    @Query("SELECT * FROM ai_messages WHERE requestId=:request AND role='assistant'")
    suspend fun reply(request: String): ChatMessage?
    @Query("SELECT * FROM ai_messages WHERE event IN ('create','update','undo','linked','debt','transfer') ORDER BY id DESC LIMIT 1")
    suspend fun lastChange(): ChatMessage?
    @Query("UPDATE ai_messages SET text=:text WHERE id=:id AND requestId=:request")
    suspend fun finish(id: Long,request: String,text: String)
    @Query("UPDATE ai_messages SET ids='', snapshots='', subscriptionId=NULL, event='detached' WHERE role='assistant'")
    suspend fun detachAfterReplacement()
    @Query("DELETE FROM ai_messages") suspend fun clear()

    @Query("""SELECT * FROM transactions WHERE is_deleted=0 AND type=:type AND currency_code='CNY'
        AND include_in_totals=1 AND occurred_at_epoch_ms>=:start AND occurred_at_epoch_ms<:end
        AND (:term='' OR instr(lower(note),lower(:term))>0 OR instr(lower(merchant),lower(:term))>0
          OR primary_category_id IN (SELECT id FROM categories WHERE name=:term)
          OR sub_category_id IN (SELECT id FROM categories WHERE name=:term))
        ORDER BY occurred_at_epoch_ms DESC,id DESC LIMIT 350 OFFSET :offset""")
    suspend fun page(type: String, start: Long, end: Long, term: String, offset: Int): List<TransactionEntity>

    @Query("SELECT name FROM categories WHERE is_archived=0")
    suspend fun categoryWords(): List<String>
    @Query("SELECT name FROM subscriptions")
    suspend fun subscriptionWords(): List<String>
    @Query("SELECT name FROM money_flow_contacts WHERE is_archived=0 UNION SELECT nickname FROM money_flow_contacts WHERE is_archived=0")
    suspend fun contactWords(): List<String>
    @Query("SELECT id,updated_at_epoch_ms AS updated,created_at_epoch_ms AS created FROM transactions WHERE is_deleted=0")
    suspend fun wordRevisions(): List<WordRevision>
    @Query("SELECT id, merchant, substr(note,1,128) AS note FROM transactions WHERE id IN (:ids) AND is_deleted=0")
    suspend fun billWords(ids: List<Long>): List<BillWords>

    @Query("""SELECT t.* FROM lifecycle_items i JOIN lifecycle_links l ON i.id=l.item_id
        JOIN transactions t ON l.bill_id=t.id AND l.bill_created_at=t.created_at_epoch_ms
        WHERE instr(lower(i.name),lower(:term))>0 AND l.kind='purchase' AND t.type='EXPENSE'
        AND t.currency_code='CNY' AND t.is_deleted=0 AND t.include_in_totals=1
        AND t.occurred_at_epoch_ms>=:start AND t.occurred_at_epoch_ms<:end
        ORDER BY t.occurred_at_epoch_ms DESC, t.id DESC LIMIT 2""")
    suspend fun purchases(term:String,start:Long,end:Long):List<TransactionEntity>

    @Query("""SELECT EXISTS(SELECT 1 FROM transactions WHERE is_deleted=0 AND type=:type AND amount_minor=:amount
        AND occurred_at_epoch_ms>=:start AND occurred_at_epoch_ms<:end
        AND (source!='MANUAL' OR note=:note OR merchant=:note OR id IN
            (SELECT transaction_id FROM subscription_renewals) OR id IN (SELECT transaction_id FROM scheduled_runs)))""")
    suspend fun duplicate(type: String, amount: Long, start: Long, end: Long, note: String): Boolean
    @Query("""SELECT EXISTS(SELECT 1 FROM scheduled_runs r JOIN scheduled_transactions s ON r.rule_id=s.id
        WHERE r.status='PENDING_CONFIRM' AND r.scheduled_day=:day AND s.type=:type AND s.amount_minor=:amount)""")
    suspend fun scheduledPending(day:Long,type:String,amount:Long):Boolean

    @Query("""SELECT EXISTS(SELECT 1 FROM pending_auto_records WHERE status='PENDING' AND amount_minor=:amount
        AND detected_at_epoch_ms>=:start AND detected_at_epoch_ms<:end)""")
    suspend fun pending(amount: Long, start: Long, end: Long): Boolean
}
