package com.foldledger.app.ui.ai

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AgentAvatarStateMachineTest {

    @Test
    fun permittedStatesExcludeListenAndAudioConcepts() {
        val wireNames = AgentAvatarState.entries.map { it.wireName }
        assertEquals(listOf("idle", "think", "speak", "work", "sleep"), wireNames)
        assertFalse(wireNames.contains("listen"))
        assertEquals(listOf("wink"), AgentAvatarGesture.entries.map { it.wireName })
    }

    @Test
    fun bookkeepingSuccessFollowsIdleThinkSpeakIdleWinkFlow() = runTest {
        val machine = AgentAvatarStateMachine(
            scope = backgroundScope,
            speakDurationMs = 1_500L,
            sleepTimeoutMs = 60_000L,
        )
        assertEquals(AgentAvatarState.IDLE, machine.snapshot.value.state)
        assertTrue(machine.snapshot.value.follow)
        assertEquals(0L, machine.snapshot.value.gestureSeq)

        machine.dispatch(AgentAvatarEvent.SendMessage)
        assertEquals(AgentAvatarState.THINK, machine.snapshot.value.state)
        assertFalse(machine.snapshot.value.follow)

        machine.dispatch(AgentAvatarEvent.ReplyReceived(bookkeepingSucceeded = true))
        assertEquals(AgentAvatarState.SPEAK, machine.snapshot.value.state)
        assertEquals(0L, machine.snapshot.value.gestureSeq)

        advanceTimeBy(1_500L)
        runCurrent()
        val afterSpeak = machine.snapshot.value
        assertEquals(AgentAvatarState.IDLE, afterSpeak.state)
        assertTrue(afterSpeak.follow)
        assertEquals(AgentAvatarGesture.WINK, afterSpeak.gesture)
        assertEquals(1L, afterSpeak.gestureSeq)
    }

    @Test
    fun cancelAndFailureReturnToIdleWithoutWink() = runTest {
        val machine = AgentAvatarStateMachine(
            scope = backgroundScope,
            speakDurationMs = 1_000L,
            sleepTimeoutMs = 60_000L,
        )

        machine.dispatch(AgentAvatarEvent.SendMessage)
        assertEquals(AgentAvatarState.THINK, machine.snapshot.value.state)

        machine.dispatch(AgentAvatarEvent.RequestFailed)
        assertEquals(AgentAvatarState.IDLE, machine.snapshot.value.state)
        assertNull(machine.snapshot.value.gesture)
        assertEquals(0L, machine.snapshot.value.gestureSeq)

        machine.dispatch(AgentAvatarEvent.SendMessage)
        machine.dispatch(AgentAvatarEvent.ReplyReceived(bookkeepingSucceeded = false))
        assertEquals(AgentAvatarState.SPEAK, machine.snapshot.value.state)
        machine.dispatch(AgentAvatarEvent.CancelProposal)
        assertEquals(AgentAvatarState.IDLE, machine.snapshot.value.state)
        assertEquals(0L, machine.snapshot.value.gestureSeq)
    }

    @Test
    fun backgroundWorkAndInactivitySleepTransitionsWork() = runTest {
        val machine = AgentAvatarStateMachine(
            scope = backgroundScope,
            speakDurationMs = 1_000L,
            sleepTimeoutMs = 5_000L,
        )

        machine.dispatch(AgentAvatarEvent.BackgroundWorkStarted)
        assertEquals(AgentAvatarState.WORK, machine.snapshot.value.state)

        // Sleep timer must not override active background work
        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(AgentAvatarState.WORK, machine.snapshot.value.state)

        machine.dispatch(AgentAvatarEvent.BackgroundWorkFinished)
        assertEquals(AgentAvatarState.IDLE, machine.snapshot.value.state)

        // After inactivity timeout in idle, enters sleep
        advanceTimeBy(5_000L)
        runCurrent()
        assertEquals(AgentAvatarState.SLEEP, machine.snapshot.value.state)
        assertFalse(machine.snapshot.value.follow)

        // Any interaction wakes back to idle
        machine.dispatch(AgentAvatarEvent.UserInteract)
        assertEquals(AgentAvatarState.IDLE, machine.snapshot.value.state)
        assertTrue(machine.snapshot.value.follow)
    }

    @Test
    fun backgroundWorkFinishedDuringSpeakDoesNotCancelSpeakTimer() = runTest {
        val machine = AgentAvatarStateMachine(
            scope = backgroundScope,
            speakDurationMs = 1_500L,
            sleepTimeoutMs = 60_000L,
        )
        machine.dispatch(AgentAvatarEvent.SendMessage)
        machine.dispatch(AgentAvatarEvent.ReplyReceived(bookkeepingSucceeded = true))
        assertEquals(AgentAvatarState.SPEAK, machine.snapshot.value.state)

        // Unrelated background work finish during SPEAK must not leave avatar stuck in SPEAK
        machine.dispatch(AgentAvatarEvent.BackgroundWorkFinished)
        assertEquals(AgentAvatarState.SPEAK, machine.snapshot.value.state)

        advanceTimeBy(1_500L)
        runCurrent()
        assertEquals(AgentAvatarState.IDLE, machine.snapshot.value.state)
        assertEquals(1L, machine.snapshot.value.gestureSeq)
    }

    @Test
    fun suspendedTimersPreventBackgroundSleepScheduling() = runTest {
        val machine = AgentAvatarStateMachine(
            scope = backgroundScope,
            speakDurationMs = 500L,
            sleepTimeoutMs = 2_000L,
        )
        machine.suspendTimers()
        machine.dispatch(AgentAvatarEvent.SendMessage)
        machine.dispatch(AgentAvatarEvent.ReplyReceived(bookkeepingSucceeded = false))
        advanceTimeBy(500L)
        runCurrent()
        assertEquals(AgentAvatarState.IDLE, machine.snapshot.value.state)

        // Suspended timers must not transition to SLEEP while chat panel is closed
        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(AgentAvatarState.IDLE, machine.snapshot.value.state)

        // Resuming timers re-enables inactivity sleep
        machine.resumeTimers()
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(AgentAvatarState.SLEEP, machine.snapshot.value.state)
    }
}
