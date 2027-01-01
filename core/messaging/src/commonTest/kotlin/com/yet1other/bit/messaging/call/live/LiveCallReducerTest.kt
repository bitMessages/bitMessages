package com.yet1other.bit.messaging.call.live

import com.yet1other.bit.domain.call.live.LiveCallEnd
import com.yet1other.bit.mesh.live.LiveFloor
import com.yet1other.bit.mesh.live.LiveTalk
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LiveCallReducerTest {
    private val reducer = LiveCallReducer()
    private var state = LiveCallState()

    private fun on(event: LiveCallEvent): List<LiveCallEffect> =
        reducer.reduce(state, event).let {
            state = it.state
            it.effects
        }

    private fun talk(id: Long, speaker: PeerId = ANNA, isMine: Boolean = false, inReach: Boolean = true) =
        LiveCallEvent.Floor(LiveFloor(LiveTalk(id, speaker, isMine, sinceMs = 0, untilMs = 60_000, inReach)))

    private fun open() = on(LiveCallEvent.Open(CALL, now = 0))

    private fun speak(id: Long) {
        on(LiveCallEvent.Talk(now = 0))
        on(LiveCallEvent.Sound(LiveSoundReport.Microphone))
        on(talk(id, ME, isMine = true))
    }

    @Test
    fun nothingIsAskedOrHeardBeforeTheUserListens() {
        assertEquals(emptyList(), on(talk(1)))
        assertEquals(listOf(ANNA), state.spoke)
        assertEquals(listOf(LiveCallEffect.Listen(true), LiveCallEffect.Line(LiveLine.Hear(1))), open())
    }

    @Test
    fun theFloorIsTakenOnlyOnceTheMicrophoneIsOn() {
        assertEquals(listOf(LiveCallEffect.Listen(true), LiveCallEffect.Line(LiveLine.Pause)), open())
        assertEquals(
            listOf(LiveCallEffect.Listen(false), LiveCallEffect.Line(LiveLine.Speak)),
            on(LiveCallEvent.Talk(now = 0)),
        )
        assertEquals(listOf(LiveCallEffect.Start), on(LiveCallEvent.Sound(LiveSoundReport.Microphone)))
        on(talk(7, ME, isMine = true))
        assertEquals(LiveTurn.Speaking(7), state.call?.turn)
        assertEquals(
            listOf(LiveCallEffect.End(7), LiveCallEffect.Listen(true), LiveCallEffect.Line(LiveLine.Pause)),
            on(LiveCallEvent.Stop),
        )
    }

    @Test
    fun nobodyTalksWhileAnotherHasTheFloorOrBeforeTheirTime() {
        open()
        on(talk(1))
        assertEquals(emptyList(), on(LiveCallEvent.Talk(now = 0)))
        on(LiveCallEvent.Floor(LiveFloor(freeAtMs = 5_000)))
        assertEquals(emptyList(), on(LiveCallEvent.Talk(now = 4_999)))
        on(LiveCallEvent.Talk(now = 5_000))
        assertEquals(LiveTurn.Opening, state.call?.turn)
    }

    @Test
    fun whoBeganFirstIsHeardInPlaceOfTheOwnTurn() {
        open()
        speak(7)
        val effects = on(talk(8))
        assertEquals(listOf(LiveCallEffect.Listen(true), LiveCallEffect.Line(LiveLine.Hear(8))), effects)
        assertEquals(8, state.call?.firstId)
        assertEquals(LiveTurn.None, state.call?.turn)
    }

    @Test
    fun stopBeforeTheFloorIsOursEndsTheTalkThatStillBegins() {
        open()
        on(LiveCallEvent.Talk(now = 0))
        on(LiveCallEvent.Sound(LiveSoundReport.Microphone))
        on(LiveCallEvent.Stop)
        assertEquals(listOf<LiveCallEffect>(LiveCallEffect.End(7)), on(talk(7, ME, isMine = true)))
    }

    @Test
    fun aTurnThatTheMeshEndsIsOver() {
        open()
        speak(7)
        on(LiveCallEvent.Floor(LiveFloor(freeAtMs = 65_000)))
        assertEquals(LiveTurn.None, state.call?.turn)
        assertEquals(LiveLine.Pause, state.line)
    }

    @Test
    fun withoutAMicrophoneTheUserGoesOnListening() {
        open()
        on(LiveCallEvent.Talk(now = 0))
        on(LiveCallEvent.Sound(LiveSoundReport.NoMicrophone))
        assertEquals(true, state.call?.noMicrophone)
        assertEquals(true, state.listens)
    }

    @Test
    fun aPauseIsSilentAndEndsTheOwnTurn() {
        open()
        speak(7)
        assertEquals(
            listOf(LiveCallEffect.End(7), LiveCallEffect.Line(LiveLine.Silence)),
            on(LiveCallEvent.Paused(true)),
        )
        on(talk(8))
        assertEquals(LiveLine.Silence, state.line)
        assertEquals(
            listOf(LiveCallEffect.Listen(true), LiveCallEffect.Line(LiveLine.Hear(8))),
            on(LiveCallEvent.Paused(false)),
        )
    }

    @Test
    fun theSoundOfAMutedOrBlockedPersonIsNotAskedFor() {
        open()
        on(talk(1))
        val silence = listOf(LiveCallEffect.Listen(false), LiveCallEffect.Line(LiveLine.Silence))
        assertEquals(silence, on(LiveCallEvent.Mute(ANNA, on = true)))
        on(LiveCallEvent.Mute(ANNA, on = false))
        assertEquals(silence, on(LiveCallEvent.Blocked(setOf(ANNA))))
        assertEquals(emptyList(), state.spoke)
        on(talk(2, MAX))
        assertEquals(LiveLine.Hear(2), state.line)
    }

    @Test
    fun aSpeakerOutOfReachOpensNoLine() {
        open()
        on(talk(1, inReach = false))
        assertEquals(LiveLine.Pause, state.line)
    }

    @Test
    fun leavingEndsTheTurnAndTheSound() {
        open()
        speak(7)
        assertEquals(listOf(LiveCallEffect.End(7), LiveCallEffect.Line(LiveLine.Silence)), on(LiveCallEvent.Leave))
        assertNull(state.call)
    }

    @Test
    fun whatEndsWithoutTheUserStaysUntilTheyCloseIt() {
        open()
        on(talk(1))
        on(LiveCallEvent.Sound(LiveSoundReport.Taken))
        assertEquals(LiveCallEnd.SoundTaken, state.call?.end)
        assertEquals(false, state.listens)
        on(LiveCallEvent.Dismiss(CALL + 1))
        assertEquals(CALL, state.call?.id)
        on(LiveCallEvent.Dismiss(CALL))
        assertNull(state.call)
    }

    @Test
    fun theEndOfTheMeshForgetsWhoSpoke() {
        open()
        on(talk(1))
        on(LiveCallEvent.MeshOff)
        assertEquals(LiveCallEnd.MeshOff, state.call?.end)
        assertNull(state.floor.talk)
        assertEquals(emptyList(), state.spoke)
        open()
        assertEquals(true, state.listens)
    }

    @Test
    fun theEndOfTheMeshEndsTheOwnTurn() {
        open()
        speak(7)
        assertEquals(LiveCallEffect.End(7), on(LiveCallEvent.MeshOff).first())
    }

    @Test
    fun theOnesWhoSpokeStandOnceTheLatestFirst() {
        on(talk(1))
        on(talk(2, MAX))
        on(talk(3))
        assertEquals(listOf(ANNA, MAX), state.spoke)
    }

    private companion object {
        const val CALL = 100L
        val ME = PeerId(1)
        val ANNA = PeerId(2)
        val MAX = PeerId(3)
    }
}
