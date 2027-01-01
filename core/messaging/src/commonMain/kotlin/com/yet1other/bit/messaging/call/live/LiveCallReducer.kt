package com.yet1other.bit.messaging.call.live

import com.yet1other.bit.common.state.Next
import com.yet1other.bit.common.state.Reducer
import com.yet1other.bit.domain.call.live.LiveCallEnd
import com.yet1other.bit.mesh.live.LiveFloor
import com.yet1other.bit.messaging.call.live.LiveSoundReport.Quality
import com.yet1other.bit.transport.PeerId

/** [call] null: the user does not listen. */
internal data class LiveCallState(
    val floor: LiveFloor = LiveFloor(),
    val call: OpenLiveCall? = null,
    /** Who spoke, the latest first, with the one who speaks. Kept also while the user does not listen. */
    val spoke: List<PeerId> = emptyList(),
    val muted: Set<PeerId> = emptySet(),
    val blocked: Set<PeerId> = emptySet(),
    /** The app is not in front, or the phone rings. */
    val isPaused: Boolean = false,
    /** What was last asked of the mesh and of the sound. */
    val listens: Boolean = false,
    val line: LiveLine = LiveLine.Silence,
)

internal data class OpenLiveCall(
    val id: Long,
    val sinceMs: Long,
    val turn: LiveTurn = LiveTurn.None,
    /** The talk that began with ours and goes first. */
    val firstId: Long? = null,
    val noMicrophone: Boolean = false,
    /** How the talk of somebody else is heard. */
    val heard: LiveSoundReport.Heard? = null,
    val end: LiveCallEnd? = null,
)

/** The turn of the user: the microphone comes on first, then the floor is taken, and then they speak. */
internal sealed interface LiveTurn {
    data object None : LiveTurn

    data object Opening : LiveTurn

    data object Asking : LiveTurn

    data class Speaking(val id: Long) : LiveTurn
}

internal sealed interface LiveCallEvent {
    data class Open(val id: Long, val now: Long) : LiveCallEvent

    data object Leave : LiveCallEvent

    data class Talk(val now: Long) : LiveCallEvent

    data object Stop : LiveCallEvent

    data class Mute(val peer: PeerId, val on: Boolean) : LiveCallEvent

    data class Dismiss(val id: Long) : LiveCallEvent

    data class Floor(val floor: LiveFloor) : LiveCallEvent

    data class Sound(val report: LiveSoundReport) : LiveCallEvent

    data class Blocked(val peers: Set<PeerId>) : LiveCallEvent

    data class Paused(val on: Boolean) : LiveCallEvent

    data object MeshOff : LiveCallEvent
}

internal sealed interface LiveCallEffect {
    data class Listen(val on: Boolean) : LiveCallEffect

    /** Takes the floor. */
    data object Start : LiveCallEffect

    data class End(val id: Long) : LiveCallEffect

    data class Line(val line: LiveLine) : LiveCallEffect
}

/**
 * The rules of the Live call on this phone. Whose turn it is comes from the mesh ([LiveCallEvent.Floor]); what the
 * speaker and the microphone do follows from the state alone, so no event has to think of them.
 */
internal class LiveCallReducer : Reducer<LiveCallState, LiveCallEvent, LiveCallEffect> {

    override fun reduce(state: LiveCallState, event: LiveCallEvent): Next<LiveCallState, LiveCallEffect> =
        when (event) {
            is LiveCallEvent.Open -> open(state, event)
            LiveCallEvent.Leave -> state.closed(null)
            is LiveCallEvent.Talk -> talk(state, event.now)
            LiveCallEvent.Stop -> state.turnOver().settled()
            is LiveCallEvent.Mute -> state.copy(muted = state.muted.with(event.peer, event.on)).settled()
            is LiveCallEvent.Dismiss -> Next(state.copy(call = state.call?.takeIf { it.isOn || it.id != event.id }))
            is LiveCallEvent.Floor -> floor(state, event.floor)
            is LiveCallEvent.Sound -> sound(state, event.report)
            is LiveCallEvent.Blocked -> state.copy(blocked = event.peers, spoke = state.spoke - event.peers).settled()
            is LiveCallEvent.Paused -> (if (event.on) state.turnOver() else state).copy(isPaused = event.on).settled()
            LiveCallEvent.MeshOff -> meshOff(state)
        }

    private fun open(state: LiveCallState, event: LiveCallEvent.Open): Next<LiveCallState, LiveCallEffect> =
        if (state.call?.isOn == true) Next(state) else state.copy(call = OpenLiveCall(event.id, event.now)).settled()

    private fun Set<PeerId>.with(peer: PeerId, on: Boolean) = if (on) this + peer else this - peer

    private fun talk(state: LiveCallState, now: Long): Next<LiveCallState, LiveCallEffect> {
        val call = state.call?.takeIf { it.isOn && it.turn == LiveTurn.None } ?: return Next(state)
        if (state.isPaused || state.floor.talk != null || now < state.floor.freeAtMs) return Next(state)
        return state.copy(call = call.copy(turn = LiveTurn.Opening, noMicrophone = false)).settled()
    }

    private fun floor(before: LiveCallState, floor: LiveFloor): Next<LiveCallState, LiveCallEffect> {
        val talk = floor.talk
        val speaker = talk?.speaker?.takeIf { !talk.isMine && it !in before.blocked }
        val spoke = if (speaker == null) before.spoke else (listOf(speaker) + (before.spoke - speaker)).take(SPOKE)
        val state = before.copy(floor = floor, spoke = spoke)
        val call = state.call?.takeIf { it.isOn } ?: return state.settled()
        val turn = call.turn
        return when {
            talk == null ->
                // The floor was free before we asked for it, too.
                if (turn is LiveTurn.Speaking) state.turnOver().settled() else state.settled()
            !talk.isMine ->
                if (turn == LiveTurn.None) state.settled()
                else state.copy(call = call.copy(turn = LiveTurn.None, firstId = talk.id)).settled()
            turn == LiveTurn.Asking -> state.copy(call = call.copy(turn = LiveTurn.Speaking(talk.id))).settled()
            // Also when they tapped Stop before the floor was theirs: then it ends right away.
            else -> state.settled()
        }
    }

    private fun sound(state: LiveCallState, report: LiveSoundReport): Next<LiveCallState, LiveCallEffect> {
        val call = state.call?.takeIf { it.isOn } ?: return Next(state)
        return when (report) {
            LiveSoundReport.Microphone ->
                if (call.turn != LiveTurn.Opening) Next(state)
                else Next(state.copy(call = call.copy(turn = LiveTurn.Asking)), listOf(LiveCallEffect.Start))
            LiveSoundReport.NoMicrophone ->
                if (call.turn == LiveTurn.None) Next(state)
                else state.turnOver().let { it.copy(call = it.call?.copy(noMicrophone = true)) }.settled()
            is LiveSoundReport.Heard -> Next(state.copy(call = call.copy(heard = report)))
            LiveSoundReport.Taken -> state.closed(LiveCallEnd.SoundTaken)
        }
    }

    private fun meshOff(state: LiveCallState): Next<LiveCallState, LiveCallEffect> {
        val closed = if (state.call?.isOn == true) state.closed(LiveCallEnd.MeshOff) else state.settled()
        val floor = LiveFloor(freeAtMs = state.floor.freeAtMs)
        return closed.copy(state = closed.state.copy(floor = floor, spoke = emptyList()))
    }

    /** [end] null: the user left, and nothing stays on the screen. */
    private fun LiveCallState.closed(end: LiveCallEnd?): Next<LiveCallState, LiveCallEffect> =
        copy(call = call?.takeIf { end != null }?.copy(turn = LiveTurn.None, end = end)).settled()

    private fun LiveCallState.turnOver(): LiveCallState = copy(call = call?.copy(turn = LiveTurn.None))

    /** Tells the mesh and the sound what changed for them. An own talk without a turn ends. */
    private fun LiveCallState.settled(): Next<LiveCallState, LiveCallEffect> {
        val line = wantedLine()
        val listens = line == LiveLine.Pause || line is LiveLine.Hear
        val over = floor.talk?.takeIf { it.isMine && !isSpeaking }
        val effects = buildList {
            if (over != null) add(LiveCallEffect.End(over.id))
            if (listens != this@settled.listens) add(LiveCallEffect.Listen(listens))
            if (line != this@settled.line) add(LiveCallEffect.Line(line))
        }
        return Next(copy(listens = listens, line = line), effects)
    }

    private val LiveCallState.isSpeaking: Boolean
        get() = call != null && call.turn != LiveTurn.None

    private fun LiveCallState.wantedLine(): LiveLine {
        val talk = floor.talk
        return when {
            call?.isOn != true || isPaused -> LiveLine.Silence
            isSpeaking -> LiveLine.Speak
            talk == null || talk.isMine -> LiveLine.Pause
            talk.speaker in muted || talk.speaker in blocked -> LiveLine.Silence
            talk.inReach -> LiveLine.Hear(talk.id)
            else -> LiveLine.Pause
        }
    }

    private val OpenLiveCall.isOn: Boolean
        get() = end == null

    companion object {
        /** So many are remembered: the one who speaks and three before. */
        const val SPOKE = 4

        fun quality(call: OpenLiveCall, id: Long): Quality = call.heard?.takeIf { it.id == id }?.quality ?: Quality.Good
    }
}
