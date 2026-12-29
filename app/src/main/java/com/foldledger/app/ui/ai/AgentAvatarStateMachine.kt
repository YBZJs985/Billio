package com.foldledger.app.ui.ai

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Bloub 3.0 continuous states permitted in Billio text bookkeeping.
 * Intentionally excludes `listen` and any audio/voice concept.
 */
enum class AgentAvatarState(val wireName: String) {
    IDLE("idle"),
    THINK("think"),
    SPEAK("speak"),
    WORK("work"),
    SLEEP("sleep"),
}

/**
 * One-shot Bloub 3.0 gestures permitted in Billio.
 */
enum class AgentAvatarGesture(val wireName: String) {
    WINK("wink"),
}

sealed interface AgentAvatarEvent {
    data object UserInteract : AgentAvatarEvent
    data object SendMessage : AgentAvatarEvent
    data object ConfirmProposal : AgentAvatarEvent
    data object CancelProposal : AgentAvatarEvent
    data class ReplyReceived(val bookkeepingSucceeded: Boolean) : AgentAvatarEvent
    data object ReplyFinished : AgentAvatarEvent
    data object RequestFailed : AgentAvatarEvent
    data object BackgroundWorkStarted : AgentAvatarEvent
    data object BackgroundWorkFinished : AgentAvatarEvent
    data object InactivityTimeout : AgentAvatarEvent
}

@Immutable
data class AgentAvatarSnapshot(
    val state: AgentAvatarState = AgentAvatarState.IDLE,
    val gesture: AgentAvatarGesture? = null,
    val gestureSeq: Long = 0L,
    val pendingWink: Boolean = false,
    val workActive: Boolean = false,
) {
    val follow: Boolean
        get() = state == AgentAvatarState.IDLE
}

/**
 * Pure deterministic reducer mapping chat bookkeeping lifecycle events to Bloub 3.0 states.
 */
fun reduceAgentAvatar(
    current: AgentAvatarSnapshot,
    event: AgentAvatarEvent,
): AgentAvatarSnapshot = when (event) {
    AgentAvatarEvent.UserInteract -> {
        if (current.state == AgentAvatarState.SLEEP) {
            current.copy(state = if (current.workActive) AgentAvatarState.WORK else AgentAvatarState.IDLE)
        } else {
            current
        }
    }

    AgentAvatarEvent.SendMessage,
    AgentAvatarEvent.ConfirmProposal -> {
        current.copy(
            state = AgentAvatarState.THINK,
            pendingWink = false,
        )
    }

    AgentAvatarEvent.CancelProposal,
    AgentAvatarEvent.RequestFailed -> {
        current.copy(
            state = if (current.workActive) AgentAvatarState.WORK else AgentAvatarState.IDLE,
            pendingWink = false,
        )
    }

    is AgentAvatarEvent.ReplyReceived -> {
        current.copy(
            state = AgentAvatarState.SPEAK,
            pendingWink = event.bookkeepingSucceeded,
            workActive = false,
        )
    }

    AgentAvatarEvent.ReplyFinished -> {
        if (current.state != AgentAvatarState.SPEAK) {
            current
        } else {
            val restingState = if (current.workActive) AgentAvatarState.WORK else AgentAvatarState.IDLE
            if (current.pendingWink) {
                current.copy(
                    state = restingState,
                    gesture = AgentAvatarGesture.WINK,
                    gestureSeq = current.gestureSeq + 1L,
                    pendingWink = false,
                )
            } else {
                current.copy(
                    state = restingState,
                    pendingWink = false,
                )
            }
        }
    }

    AgentAvatarEvent.BackgroundWorkStarted -> {
        val nextState = if (current.state == AgentAvatarState.THINK || current.state == AgentAvatarState.SPEAK) {
            current.state
        } else {
            AgentAvatarState.WORK
        }
        current.copy(
            state = nextState,
            workActive = true,
            pendingWink = if (nextState == AgentAvatarState.SPEAK) current.pendingWink else false,
        )
    }

    AgentAvatarEvent.BackgroundWorkFinished -> {
        if (current.state == AgentAvatarState.WORK) {
            current.copy(state = AgentAvatarState.IDLE, workActive = false)
        } else {
            current.copy(workActive = false)
        }
    }

    AgentAvatarEvent.InactivityTimeout -> {
        if (current.state == AgentAvatarState.IDLE && !current.workActive) {
            current.copy(state = AgentAvatarState.SLEEP)
        } else {
            current
        }
    }
}

/**
 * Stateful controller wrapping [reduceAgentAvatar] with timed SPEAK -> IDLE and IDLE -> SLEEP transitions.
 */
class AgentAvatarStateMachine(
    private val scope: CoroutineScope,
    private val speakDurationMs: Long = DEFAULT_SPEAK_DURATION_MS,
    private val sleepTimeoutMs: Long = DEFAULT_SLEEP_TIMEOUT_MS,
) {
    private val _snapshot = MutableStateFlow(AgentAvatarSnapshot())
    val snapshot: StateFlow<AgentAvatarSnapshot> = _snapshot.asStateFlow()

    private var speakJob: Job? = null
    private var sleepJob: Job? = null
    private var timersSuspended: Boolean = false

    fun dispatch(event: AgentAvatarEvent) {
        val next = reduceAgentAvatar(_snapshot.value, event)
        _snapshot.value = next

        if (next.state != AgentAvatarState.SPEAK) {
            speakJob?.cancel()
        }

        when (event) {
            is AgentAvatarEvent.ReplyReceived -> {
                sleepJob?.cancel()
                scheduleSpeakFinish()
            }

            AgentAvatarEvent.SendMessage,
            AgentAvatarEvent.ConfirmProposal,
            AgentAvatarEvent.BackgroundWorkStarted -> {
                if (next.state != AgentAvatarState.IDLE) {
                    sleepJob?.cancel()
                }
            }

            AgentAvatarEvent.CancelProposal,
            AgentAvatarEvent.RequestFailed,
            AgentAvatarEvent.BackgroundWorkFinished,
            AgentAvatarEvent.ReplyFinished,
            AgentAvatarEvent.UserInteract -> {
                if (next.state == AgentAvatarState.IDLE) {
                    scheduleSleep()
                } else {
                    sleepJob?.cancel()
                }
            }

            AgentAvatarEvent.InactivityTimeout -> {
                sleepJob?.cancel()
            }
        }
    }

    fun resetToIdle() {
        speakJob?.cancel()
        sleepJob?.cancel()
        _snapshot.value = AgentAvatarSnapshot(
            state = AgentAvatarState.IDLE,
            gesture = _snapshot.value.gesture,
            gestureSeq = _snapshot.value.gestureSeq,
            pendingWink = false,
            workActive = false,
        )
        scheduleSleep()
    }

    fun suspendTimers() {
        timersSuspended = true
        sleepJob?.cancel()
    }

    fun resumeTimers() {
        timersSuspended = false
        if (_snapshot.value.state == AgentAvatarState.IDLE) {
            scheduleSleep()
        }
    }

    private fun scheduleSpeakFinish() {
        speakJob?.cancel()
        speakJob = scope.launch {
            delay(speakDurationMs)
            dispatch(AgentAvatarEvent.ReplyFinished)
        }
    }

    private fun scheduleSleep() {
        sleepJob?.cancel()
        if (timersSuspended || sleepTimeoutMs <= 0L) return
        sleepJob = scope.launch {
            delay(sleepTimeoutMs)
            dispatch(AgentAvatarEvent.InactivityTimeout)
        }
    }

    companion object {
        const val DEFAULT_SPEAK_DURATION_MS = 1_500L
        const val DEFAULT_SLEEP_TIMEOUT_MS = 60_000L
    }
}
