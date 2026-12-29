package com.foldledger.app.ui.designpreview.redesign

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.foldledger.app.core.ai.*
import com.foldledger.app.core.di.AppContainer
import com.foldledger.app.core.model.LedgerDataMapper
import com.foldledger.app.ui.ai.AgentAvatarEvent
import com.foldledger.app.ui.ai.AgentAvatarStateMachine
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
    val avatar = AgentAvatarStateMachine(viewModelScope)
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

    fun onUserInteract() {
        avatar.dispatch(AgentAvatarEvent.UserInteract)
    }

    fun cancelPendingProposal() {
        pending = null
        proposalText = ""
        avatar.dispatch(AgentAvatarEvent.CancelProposal)
    }

    fun onBackgroundWorkChanged(running: Boolean) {
        avatar.dispatch(
            if (running) AgentAvatarEvent.BackgroundWorkStarted
            else AgentAvatarEvent.BackgroundWorkFinished
        )
    }

    private fun isHeavyWorkRequest(text: String): Boolean =
        text.contains("月报") || text.contains("年报") || text.contains("整理账单") || text.contains("批量整理")

    fun run(
        container: AppContainer,
        text: String,
        request: String? = null,
        isConfirmation: Boolean = false,
        action: suspend BillioAi.() -> Turn,
    ) {
        if (busy) return
        busy = true
        error = ""
        sendingId = request
        filter = null
        flash = null
        sending = text
        pending = null
        avatar.dispatch(
            when {
                isConfirmation -> AgentAvatarEvent.ConfirmProposal
                isHeavyWorkRequest(text) -> AgentAvatarEvent.BackgroundWorkStarted
                else -> AgentAvatarEvent.SendMessage
            }
        )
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
                val reply = turn.reply
                if (turn.proposal != null) {
                    avatar.dispatch(AgentAvatarEvent.ReplyReceived(bookkeepingSucceeded = false))
                } else if (reply != null) {
                    val succeeded = reply.event in setOf("create", "update", "linked") && !reply.unrecognized
                    avatar.dispatch(AgentAvatarEvent.ReplyReceived(bookkeepingSucceeded = succeeded))
                } else {
                    avatar.dispatch(AgentAvatarEvent.RequestFailed)
                }
                if (reply == null || !open) return@launch
                if (shown!=reply.id) show(Highlight(reply.id,reply.event,reply.transactionIds))
            } catch (e: CancellationException) {
                avatar.dispatch(AgentAvatarEvent.RequestFailed)
                throw e
            } catch (e: Clarify) {
                error = e.reason
                avatar.dispatch(AgentAvatarEvent.RequestFailed)
            } catch (_: Exception) {
                error = "操作未完成，请先核对账单。"
                avatar.dispatch(AgentAvatarEvent.RequestFailed)
            } finally {
                listener.cancel()
                busy = false
                sending = ""
                sendingId = null
            }
        }
    }
}
