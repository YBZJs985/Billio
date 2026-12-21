package com.foldledger.app.ui.designpreview.redesign

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.foldledger.app.core.ai.*
import com.foldledger.app.core.di.AppContainer
import com.foldledger.app.core.model.LedgerDataMapper
import com.foldledger.app.ui.designpreview.PreviewDayGroup
import kotlinx.coroutines.*

internal suspend fun AppContainer.cardRows(ids: List<Long>) = withContext(Dispatchers.IO) {
    if (ids.isEmpty()) return@withContext emptyList()
    database.withTransaction {
        val rows = ids.chunked(500).flatMap { database.transactionDao().getByIds(it) }.filterNot { it.isDeleted }
        val categories = database.categoryDao().getAllOnce().associateBy { it.id }
        val projection = refunds.read()
        val net = rows.filter { projection.creditsFor(it.id).isNotEmpty() }.associate { it.id to projection.netFor(it) }
        LedgerDataMapper.mapTransactionsToDayGroups(rows, categories,
            refundIds = projection.markedIncome.mapTo(hashSetOf()) { it.id }, netByBill = net,
            linkedRefundIds = projection.refunds.mapTo(hashSetOf()) { it.credit.id })
    }
}

internal class ChatSession : ViewModel() {
    var open by mutableStateOf(false)
    var setup by mutableStateOf(false)
    var draft by mutableStateOf("")
    var busy by mutableStateOf(false)
    var error by mutableStateOf("")
    var pending by mutableStateOf<Proposal?>(null)
    var iconRevision by mutableStateOf(0L)
    var filter by mutableStateOf<List<PreviewDayGroup>?>(null)
    var flash by mutableStateOf<Pair<Long,Long>?>(null)
    var viewingPast by mutableStateOf(false)
    var historyLimit by mutableIntStateOf(100)
    var day by mutableStateOf("")
    var welcome by mutableStateOf<Welcome?>(null)
    var sendingId by mutableStateOf<String?>(null)
    var sending by mutableStateOf("")
    var proposalText by mutableStateOf("")

    fun run(container: AppContainer, text: String, request:String?=null, action: suspend BillioAi.() -> Turn) {
        if (busy) return
        busy = true
        error = ""
        sendingId = request
        filter = null
        flash = null
        sending = text
        pending = null
        viewModelScope.launch {
            var shown:Long?=null
            suspend fun show(reply:Highlight) {
                if (!open) return
                if (reply.event.isNotEmpty()) {
                    filter = null
                    flash = null
                    val ids = reply.transactionIds
                    if (reply.event == "query" && ids.isNotEmpty()) {
                        val result = container.cardRows(ids)
                        if (open && result.isNotEmpty()) filter = result
                    } else if (ids.isNotEmpty() && reply.event != "undo") {
                        flash = (if(reply.event=="linked") ids.first() else ids.last()) to reply.replyId
                        val marker = flash
                        viewModelScope.launch {
                            delay(1500)
                            if (flash == marker) flash = null
                        }
                    }
                }
                shown=reply.replyId
            }
            // Apply committed IDs immediately, even when generating the bubble takes seconds.
            val listener=launch(start=CoroutineStart.UNDISPATCHED) {
                container.billioAi.highlights.collect {
                    try { show(it) }
                    catch(e:CancellationException) { throw e }
                    catch(_:Exception) { /* Retry once from the committed reply below. */ }
                }
            }
            try {
                val turn = container.billioAi.action()
                listener.cancelAndJoin()
                pending = turn.proposal
                proposalText = if (pending != null) text else ""
                val reply = turn.reply ?: return@launch
                if (!open) return@launch
                if (shown!=reply.id) show(Highlight(reply.id,reply.event,reply.transactionIds))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Clarify) {
                error = e.reason
            } catch (_: Exception) {
                error = "操作未完成，请先核对账单。"
            } finally {
                listener.cancel()
                busy = false
                sending = ""
                sendingId = null
            }
        }
    }
}
