package com.yet1other.bit.messaging.call.live

import com.yet1other.bit.common.bytes.readLongAt
import com.yet1other.bit.common.state.ActorStateOwner
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.domain.audio.call.CallAudio
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.domain.call.group.GroupCallStage
import com.yet1other.bit.domain.call.live.LiveCallSound
import com.yet1other.bit.mesh.live.LivePackets
import com.yet1other.bit.messaging.Calls
import com.yet1other.bit.messaging.GroupCalls
import com.yet1other.bit.messaging.LiveCalls
import com.yet1other.bit.messaging.call.model.LiveCallNow
import com.yet1other.bit.messaging.call.model.LiveCallNow.Voice
import com.yet1other.bit.transport.PeerId
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * [LiveCalls] over the runs of the mesh ([attach] to [detach]); the rules are in [LiveCallReducer], the sound in
 * [LiveCallAudio]. The Live call gives way to the other kinds: it is silent while one rings, and ends when the user is
 * in one. [onScreen]: is the app in front. [audio] null: calls are switched off.
 */
internal class LiveCallEngine(
    private val scope: CoroutineScope,
    soundScope: CoroutineScope,
    audio: CallAudio?,
    private val calls: Calls,
    private val groupCalls: GroupCalls,
    onScreen: Flow<Boolean>,
    private val clock: MonotonicClock,
    private val random: RandomBytes,
) : LiveCalls {
    @Volatile private var packets: LivePackets? = null

    private val owner = ActorStateOwner(scope, LiveCallState(), LiveCallReducer(), interpret = ::interpret)
    private val sound = audio?.let {
        LiveCallAudio(soundScope, it, clock, ::say) { report -> surely(LiveCallEvent.Sound(report)) }
    }

    /** Nobody hears an echo in Live, so it always begins on the loudspeaker. */
    private val onSpeaker = MutableStateFlow(true)

    override val call: StateFlow<LiveCallNow?> =
        combine(owner.state, onSpeaker) { state, speaker -> state.shown(speaker) }
            .stateIn(scope, SharingStarted.Eagerly, null)

    override val whoSpeaks: Flow<PeerId?> =
        owner.state
            .map { state -> state.floor.talk?.takeIf { !it.isMine && it.speaker !in state.blocked }?.speaker }
            .distinctUntilChanged()

    override val loudness: StateFlow<Float> = sound?.loudness ?: MutableStateFlow(0f)

    init {
        if (sound != null) {
            scope.launch {
                combine(onScreen, other()) { isInFront, other -> !isInFront || other == Other.Rings }
                    .distinctUntilChanged()
                    .collect { take(LiveCallEvent.Paused(it)) }
            }
            scope.launch { other().collect { if (it == Other.GoesOn) take(LiveCallEvent.Leave) } }
        }
    }

    /** A call of another kind. */
    private enum class Other {
        None,
        Rings,
        GoesOn,
    }

    private fun other(): Flow<Other> =
        combine(calls.call, groupCalls.call) { call, group ->
                when {
                    group != null && group.stage !is GroupCallStage.Over -> Other.GoesOn
                    call == null || call.stage is CallStage.Over -> Other.None
                    call.stage == CallStage.Incoming -> Other.Rings
                    else -> Other.GoesOn
                }
            }
            .distinctUntilChanged()

    private val isElsewhere: Boolean
        get() =
            calls.call.value?.let { it.stage !is CallStage.Over } == true ||
                groupCalls.call.value?.let { it.stage !is GroupCallStage.Over } == true

    fun attach(packets: LivePackets, blocked: Flow<Set<PeerId>>, run: CoroutineScope) {
        val sound = sound ?: return
        this.packets = packets
        run.launch { blocked.collect { take(LiveCallEvent.Blocked(it)) } }
        run.launch { packets.floor.collect { take(LiveCallEvent.Floor(it)) } }
        run.launch { packets.sounds.collect(sound::received) }
    }

    /** Ends the turn of the user while there are links, and gives the end a moment to go out. */
    suspend fun end() {
        val isSpeaking = owner.state.value.floor.talk?.isMine == true
        if (sound == null || packets == null) return
        take(LiveCallEvent.MeshOff)
        if (isSpeaking) delay(END_MS)
    }

    suspend fun detach() {
        if (sound == null) return
        packets = null
        // The floor of the run that ended could have come after the end.
        take(LiveCallEvent.MeshOff)
    }

    // --- the user ----------------------------------------------------------------------------------------

    override fun open(): Boolean {
        if (sound == null || packets == null || isElsewhere) return false
        speaker(true)
        surely(LiveCallEvent.Open(random.next(Long.SIZE_BYTES).readLongAt(0), clock.nowMs()))
        return true
    }

    override fun leave() = surely(LiveCallEvent.Leave)

    override fun talk() = surely(LiveCallEvent.Talk(clock.nowMs()))

    override fun stop() = surely(LiveCallEvent.Stop)

    override fun mute(peer: PeerId, on: Boolean) = surely(LiveCallEvent.Mute(peer, on))

    override fun speaker(on: Boolean) {
        onSpeaker.value = on
        sound?.speaker(on)
    }

    override fun dismiss(id: Long) = surely(LiveCallEvent.Dismiss(id))

    // --- events and effects ------------------------------------------------------------------------------

    private suspend fun take(event: LiveCallEvent) {
        while (!owner.offer(event)) delay(FULL_PAUSE_MS)
    }

    private fun surely(event: LiveCallEvent) {
        if (!owner.offer(event)) scope.launch { take(event) }
    }

    private fun say(packet: ByteArray) {
        val turn = owner.state.value.call?.turn as? LiveTurn.Speaking ?: return
        packets?.say(turn.id, packet)
    }

    private fun interpret(effect: LiveCallEffect) {
        when (effect) {
            is LiveCallEffect.Listen -> packets?.listen(effect.on)
            LiveCallEffect.Start -> packets?.start()
            is LiveCallEffect.End -> packets?.end(effect.id)
            is LiveCallEffect.Line -> sound?.change(effect.line)
        }
    }

    private fun LiveCallState.shown(speaker: Boolean): LiveCallNow? {
        val call = call ?: return null
        val before = spoke - setOfNotNull(floor.talk?.speaker)
        return LiveCallNow(
            call.id,
            call.sinceMs,
            voice(call),
            before.take(LiveCallReducer.SPOKE - 1),
            muted,
            speaker,
            call.end,
        )
    }

    private fun LiveCallState.voice(call: OpenLiveCall): Voice {
        val talk = floor.talk
        return when {
            call.turn is LiveTurn.Speaking && talk?.isMine == true -> Voice.Mine(talk.untilMs)
            call.turn != LiveTurn.None -> Voice.Starting
            talk == null || talk.isMine || talk.speaker in blocked -> Voice.Nobody(floor.freeAtMs, call.noMicrophone)
            else -> {
                val sound =
                    when {
                        talk.speaker in muted -> LiveCallSound.Muted
                        !talk.inReach -> LiveCallSound.OutOfReach
                        else ->
                            when (LiveCallReducer.quality(call, talk.id)) {
                                LiveSoundReport.Quality.Good -> LiveCallSound.Good
                                LiveSoundReport.Quality.Weak -> LiveCallSound.Weak
                                LiveSoundReport.Quality.Lost -> LiveCallSound.Lost
                            }
                    }
                Voice.Theirs(talk.speaker, sound, wasFirst = call.firstId == talk.id)
            }
        }
    }

    private companion object {
        const val FULL_PAUSE_MS = 50L

        /** Through the queue of the link, into the air. */
        const val END_MS = 300L
    }
}
