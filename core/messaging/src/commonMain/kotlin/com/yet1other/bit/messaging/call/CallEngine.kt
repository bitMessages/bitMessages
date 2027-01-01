package com.yet1other.bit.messaging.call

import com.yet1other.bit.common.bytes.readLongAt
import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.common.state.ActorStateOwner
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.Timers
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.domain.audio.call.CallAudio
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.domain.call.CallSupport
import com.yet1other.bit.mesh.SpeechPackets
import com.yet1other.bit.messaging.Calls
import com.yet1other.bit.messaging.call.model.CallNow
import com.yet1other.bit.messaging.call.model.CallRecord
import com.yet1other.bit.messaging.call.sound.CallSound
import com.yet1other.bit.messaging.call.sound.SoundReport
import com.yet1other.bit.messaging.call.sound.TalkCipher
import com.yet1other.bit.messaging.inner.CallAnswer
import com.yet1other.bit.messaging.inner.CallPayload
import com.yet1other.bit.messaging.inner.InnerPayload
import com.yet1other.bit.messaging.inner.KeyInPayload
import com.yet1other.bit.protocol.PeerCapabilities
import com.yet1other.bit.protocol.SessionLayer
import com.yet1other.bit.protocol.SessionSendResult
import com.yet1other.bit.transport.PeerId
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [Calls] over the runs of the mesh ([attach] to [detach]); the rules are in [CallReducer], the sound in [CallSound].
 * [audio] null: calls are switched off, and nothing here does anything. Keys are only here and in the sound, and zeroed
 * at the end of their leg. [scope] and [soundScope] run one coroutine at a time.
 */
internal class CallEngine(
    private val scope: CoroutineScope,
    soundScope: CoroutineScope,
    private val audio: CallAudio?,
    private val isBlocked: (PeerId) -> Boolean,
    private val write: suspend (CallRecord) -> Unit,
    private val clock: MonotonicClock,
    private val wall: WallClock,
    private val random: RandomBytes,
) : Calls {
    private class Run(
        val self: PeerId,
        val session: SessionLayer,
        val speech: SpeechPackets,
        val scope: CoroutineScope,
    )

    private class Keys(var own: ByteArray? = null, var their: ByteArray? = null) {
        fun forget() {
            own?.fill(0)
            their?.fill(0)
        }
    }

    @Volatile private var run: Run? = null

    /** What goes out in the order it was decided. Used only in [scope]. */
    private var sending: Job? = null
    private val keys = HashMap<TalkLeg, Keys>()

    private val timers = Timers<CallTimer>(scope, clock) { surely(CallEvent.Fired(it, clock.nowMs())) }
    private val owner =
        ActorStateOwner(scope, CallsState(), CallReducer { run?.self }, onDrop = ::dropped, interpret = ::interpret)
    private val sound = audio?.let {
        CallSound(soundScope, it, clock, { to, frame -> run?.speech?.sendTalkFrame(to, frame) }, ::heard)
    }

    private val mutableSupport = MutableStateFlow(if (audio == null) CallSupport.Off else CallSupport.Unknown)
    override val support: StateFlow<CallSupport> = mutableSupport.asStateFlow()

    private val mutableNear = MutableStateFlow<Map<PeerId, Boolean>>(emptyMap())
    override val near: StateFlow<Map<PeerId, Boolean>> = mutableNear.asStateFlow()

    override val call: StateFlow<CallNow?> =
        owner.state
            .map { state ->
                state.call?.let { CallNow(it.id, it.leg.peer, it.outgoing, it.stage, it.muted, it.speaker) }
            }
            .stateIn(scope, SharingStarted.Eagerly, null)

    override val loudness: StateFlow<Float> = sound?.loudness ?: MutableStateFlow(0f)

    /** Offers over a neighbor's share, for the counters. */
    val limited: Long
        get() = owner.state.value.limited

    /** What this phone tells its peers that it can. Tries the encoder the first time. */
    suspend fun capabilities(): Int {
        val audio = audio ?: return 0
        if (mutableSupport.value == CallSupport.Unknown) {
            // A codec that hangs must not keep the mesh from starting; the next start tries it again.
            val works = withTimeoutOrNull(CHECK_MS) { audio.supports(CallLimits.CALL_BIT_RATE) } ?: return 0
            mutableSupport.value = if (works) CallSupport.Yes else CallSupport.No
        }
        return if (mutableSupport.value == CallSupport.Yes) PeerCapabilities.CALLS else 0
    }

    fun attach(
        self: PeerId,
        session: SessionLayer,
        speech: SpeechPackets,
        blocked: Flow<Set<PeerId>>,
        scope: CoroutineScope,
    ) {
        val sound = sound ?: return
        run = Run(self, session, speech, scope)
        scope.launch {
            combine(session.bound, session.capabilities, blocked) { bound, capabilities, blocked ->
                    (bound.keys - blocked).associateWith { capabilities[it]?.has(PeerCapabilities.CALLS) == true }
                }
                .collect {
                    mutableNear.value = it
                    take(CallEvent.Near(it.keys, clock.nowMs()))
                }
        }
        scope.launch { speech.talkFrames.collect { sound.received(it.from, it.frame) } }
    }

    /** Ends the call, and gives the end a moment to go out: after it the links close. */
    suspend fun end() {
        if (sound == null || run == null || !busy) return
        take(CallEvent.MeshOff(clock.nowMs()))
        // Through the session and the queue of the link, into the air.
        delay(END_MS)
    }

    suspend fun detach() {
        if (sound == null) return
        run = null
        mutableNear.value = emptyMap()
        take(CallEvent.Near(emptySet(), clock.nowMs()))
        take(CallEvent.MeshOff(clock.nowMs()))
    }

    suspend fun blocked(peer: PeerId) {
        if (sound != null) take(CallEvent.Blocked(peer, clock.nowMs()))
    }

    /** [payload] came over the proven link of [from]; its key belongs to this object. */
    fun received(from: PeerId, payload: CallPayload) {
        val leg = TalkLeg(from, payload.talkId)
        val now = clock.nowMs()
        when {
            sound == null || isBlocked(from) -> payload.forgetKey()
            payload is CallPayload.Offer ->
                if (payload.codec == CallPayload.CODEC_OPUS && support.value == CallSupport.Yes) {
                    owner.offer(CallEvent.Offered(leg, TalkKey(payload.key), startsOnSpeaker, now))
                } else {
                    payload.forgetKey()
                    scope.launch { send(from, CallPayload.Answer(leg.talkId, CallAnswer.Cannot)) }
                }
            payload is CallPayload.Answer ->
                owner.offer(CallEvent.Answered(leg, payload.answer, payload.key?.let(::TalkKey), now))
            payload is CallPayload.End -> owner.offer(CallEvent.Ended(leg, payload.reason, now))
        }
    }

    /** What a peer sent into a full mailbox: they ring again, or the time to answer ends the call. */
    private fun dropped(event: CallEvent) {
        when (event) {
            is CallEvent.Offered -> event.key.forget()
            is CallEvent.Answered -> event.key?.forget()
            else -> Unit
        }
    }

    private val busy: Boolean
        get() = owner.state.value.call.let { it != null && it.stage !is CallStage.Over }

    private val startsOnSpeaker: Boolean
        get() = audio?.startsOnSpeaker == true

    // --- the user ----------------------------------------------------------------------------------------

    override suspend fun call(peer: PeerId): Boolean {
        if (support.value != CallSupport.Yes || near.value[peer] != true) return false
        if (busy) return false
        val leg = TalkLeg(peer, random.next(Long.SIZE_BYTES).readLongAt(0))
        take(CallEvent.Call(leg, startsOnSpeaker, clock.nowMs()))
        return true
    }

    override fun accept() = surely(CallEvent.Accept(clock.nowMs()))

    override fun hangUp() = surely(CallEvent.HangUp(clock.nowMs()))

    override fun mute(on: Boolean) = surely(CallEvent.Mute(on))

    override fun speaker(on: Boolean) = surely(CallEvent.Speaker(on))

    override fun goOn() = surely(CallEvent.GoOn(clock.nowMs()))

    override fun dismiss(id: Long) = surely(CallEvent.Dismiss(id))

    // --- events ------------------------------------------------------------------------------------------

    private fun heard(report: SoundReport) {
        val now = clock.nowMs()
        surely(
            when (report) {
                is SoundReport.Heard -> CallEvent.Heard(report.leg, now)
                is SoundReport.Weak -> CallEvent.Weak(report.leg, report.on)
                is SoundReport.Lost -> CallEvent.Lost(report.leg, now)
                SoundReport.None -> CallEvent.NoSound(now)
                SoundReport.Taken -> CallEvent.SoundTaken(now)
            },
        )
    }

    /** For an event with no second chance: a full mailbox is asked again until it takes it. */
    private suspend fun take(event: CallEvent) {
        while (!owner.offer(event)) delay(FULL_PAUSE_MS)
    }

    private fun surely(event: CallEvent) {
        if (!owner.offer(event)) scope.launch { take(event) }
    }

    // --- effects -----------------------------------------------------------------------------------------

    private fun interpret(effect: CallEffect) {
        when (effect) {
            is CallEffect.ToPeer -> tell(effect)
            is CallEffect.ToKeys ->
                when (effect) {
                    is CallEffect.Keep -> {
                        val kept = keys.getOrPut(effect.leg, ::Keys)
                        if (kept.their == null) kept.their = effect.key.bytes else effect.key.forget()
                    }
                    is CallEffect.Forget -> effect.key.forget()
                    is CallEffect.Drop -> {
                        keys.remove(effect.leg)?.forget()
                        sound?.remove(effect.leg)
                    }
                }
            is CallEffect.ToSound -> sound?.change(effect)
            is CallEffect.Write -> {
                val at = wall.nowEpochMs() - effect.agoMs
                scope.launch { write(CallRecord(effect.peer, effect.outgoing, at, effect.outcome, effect.seconds)) }
            }
            is CallEffect.Start -> timers.start(effect.timer, effect.atMs)
            is CallEffect.Cancel -> timers.cancel(effect.timer)
        }
    }

    private fun CallSound.change(effect: CallEffect.ToSound) {
        when (effect) {
            is CallEffect.Open -> open(effect)
            CallEffect.Close -> close()
            is CallEffect.Mute -> mute(effect.on)
            is CallEffect.Speaker -> speaker(effect.on)
        }
    }

    private fun tell(effect: CallEffect.ToPeer) {
        when (effect) {
            is CallEffect.Offer -> {
                val key = drawn(effect.leg) ?: return
                send(effect.leg.peer, CallPayload.Offer(effect.leg.talkId, key)) {
                    surely(CallEvent.NotOffered(effect.leg))
                }
            }
            is CallEffect.Answer -> {
                val key = if (effect.answer == CallAnswer.Accepted) drawn(effect.leg) ?: return else null
                send(effect.leg.peer, CallPayload.Answer(effect.leg.talkId, effect.answer, key))
            }
            is CallEffect.End -> send(effect.leg.peer, CallPayload.End(effect.leg.talkId, effect.reason))
        }
    }

    /** This phone's key of a leg. Null: it has one, so the leg was taken already. */
    private fun drawn(leg: TalkLeg): ByteArray? {
        val kept = keys.getOrPut(leg, ::Keys)
        if (kept.own != null) return null
        return random.next(CallPayload.KEY_SIZE).also { kept.own = it }
    }

    private fun CallSound.open(effect: CallEffect.Open) {
        val kept = keys.remove(effect.leg)
        val own = kept?.own
        val their = kept?.their
        val self = run?.self
        if (own == null || their == null || self == null) {
            kept?.forget()
            return
        }
        // The keys go with it.
        add(effect.leg, TalkCipher(effect.leg.talkId, self, effect.leg.peer, own, their))
        open(effect.speaker, effect.muted)
    }

    /** In [scope]. [payload] is encoded at once: its key may be zeroed before it is its turn. */
    private fun send(to: PeerId, payload: CallPayload, failed: () -> Unit = {}) {
        val run = run ?: return failed()
        val bytes = InnerPayload.encode(payload)
        val before = sending
        sending =
            run.scope.launch {
                before?.join()
                try {
                    var result = run.session.sendBound(to, bytes)
                    var tries = 1
                    while (result == SessionSendResult.Backpressure && tries++ < SEND_TRIES) {
                        delay(SEND_PAUSE_MS)
                        result = run.session.sendBound(to, bytes)
                    }
                    if (result !is SessionSendResult.Sent) failed()
                } finally {
                    KeyInPayload.forget(bytes)
                }
            }
    }

    private companion object {
        const val FULL_PAUSE_MS = 50L
        const val CHECK_MS = 2_000L

        /** How long the end of a call may hold the stop of the mesh, which a wipe waits for. */
        const val END_MS = 300L
        const val SEND_TRIES = 20
        const val SEND_PAUSE_MS = 100L
    }
}
