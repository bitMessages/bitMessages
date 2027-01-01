package com.yet1other.bit.messaging.call.group

import com.yet1other.bit.common.bytes.readLongAt
import com.yet1other.bit.common.state.ActorStateOwner
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.Timers
import com.yet1other.bit.domain.audio.call.CallAudio
import com.yet1other.bit.domain.call.CallSupport
import com.yet1other.bit.messaging.GroupCalls
import com.yet1other.bit.messaging.call.CallEngine
import com.yet1other.bit.messaging.call.CallPost
import com.yet1other.bit.messaging.call.CallRun
import com.yet1other.bit.messaging.call.LegKeys
import com.yet1other.bit.messaging.call.TalkKey
import com.yet1other.bit.messaging.call.TalkLeg
import com.yet1other.bit.messaging.call.model.GroupCallAround
import com.yet1other.bit.messaging.call.model.GroupCallNow
import com.yet1other.bit.messaging.call.sound.CallSound
import com.yet1other.bit.messaging.call.sound.SoundReport
import com.yet1other.bit.messaging.group.model.GroupCallWord
import com.yet1other.bit.messaging.inner.CallAnswer
import com.yet1other.bit.messaging.inner.CallPayload
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SpeechSendResult
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * [GroupCalls] over the runs of the mesh ([attach] to [detach]); the rules are in [GroupCallReducer], the sound in
 * [CallSound]. It shares [scope], [soundScope], who is near and what this phone can with [calls], so the two never hold
 * the microphone at once. [audio] null: calls are switched off.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class GroupCallEngine(
    private val scope: CoroutineScope,
    soundScope: CoroutineScope,
    private val audio: CallAudio?,
    private val calls: CallEngine,
    /** The others in a group; null: this phone is not in it. */
    private val members: (chatId: Long) -> Flow<Set<PeerId>?>,
    private val say: suspend (chatId: Long, GroupCallWord) -> Unit,
    private val isBlocked: (PeerId) -> Boolean,
    private val clock: MonotonicClock,
    private val random: RandomBytes,
) : GroupCalls {
    @Volatile private var run: CallRun? = null
    private val post = CallPost()
    private val keys = LegKeys(random)

    private val timers = Timers<GroupCallTimer>(scope, clock) { surely(GroupCallEvent.Fired(it, clock.nowMs())) }
    private val owner =
        ActorStateOwner(
            scope,
            GroupCallState(),
            GroupCallReducer({ run?.self }, ::newId, calls::busy),
            onDrop = ::dropped,
            interpret = ::interpret,
        )
    private val sound = audio?.let {
        CallSound(
            soundScope,
            it,
            clock,
            { to, frame -> run?.speech?.sendTalkFrame(to, frame) ?: SpeechSendResult.LinkGone },
            ::heard,
        )
    }

    override val call: StateFlow<GroupCallNow?> =
        owner.state
            .map { state ->
                state.call?.let { GroupCallNow(it.id, it.chatId, it.host, it.stage, it.people, it.muted, it.speaker) }
            }
            .stateIn(scope, SharingStarted.Eagerly, null)

    override val speaking: StateFlow<Int> = sound?.speaking ?: MutableStateFlow(0)

    override val around: Flow<Map<Long, GroupCallAround>> =
        owner.state
            .map { state ->
                state.around.keys.mapNotNull { chat -> state.goingOn(chat)?.let { chat to it.shown() } }.toMap()
            }
            .distinctUntilChanged()

    val busy: Boolean
        get() = owner.state.value.isBusy

    /** Offers over a neighbor's share, for the counters. */
    val limited: Long
        get() = owner.state.value.offers.limited

    init {
        if (sound != null) {
            scope.launch {
                calls.near.collect { near -> take(GroupCallEvent.Near(near.filterValues { it }.keys, clock.nowMs())) }
            }
            scope.launch {
                owner.state
                    .map { state -> state.call?.chatId?.takeIf { state.isBusy } }
                    .distinctUntilChanged()
                    .flatMapLatest { chat ->
                        if (chat == null) emptyFlow() else members(chat).map { GroupCallEvent.Members(chat, it, now()) }
                    }
                    .collect(::take)
            }
        }
    }

    private fun now() = clock.nowMs()

    private fun newId(): Long = random.next(Long.SIZE_BYTES).readLongAt(0)

    private fun CallAround.shown() = GroupCallAround(callId, host, people, startedMs)

    fun attach(run: CallRun) {
        val sound = sound ?: return
        this.run = run
        run.scope.launch { run.speech.talkFrames.collect { sound.received(it.from, it.frame) } }
    }

    /** Ends the call, and gives the end a moment to go out: after it the links close. */
    suspend fun end() {
        if (sound == null || run == null || !busy) return
        take(GroupCallEvent.MeshOff(now()))
        delay(CallEngine.END_MS)
    }

    suspend fun detach() {
        if (sound == null) return
        run = null
        take(GroupCallEvent.MeshOff(now()))
    }

    suspend fun blocked(peer: PeerId) {
        if (sound != null) take(GroupCallEvent.Blocked(peer, now()))
    }

    /** The host of a call says to the group how it goes. */
    fun heardOf(chatId: Long, word: GroupCallWord) {
        // Said again before long, so a full mailbox loses nothing.
        if (sound != null) owner.offer(GroupCallEvent.Word(chatId, word, now()))
    }

    /**
     * [payload] came over the proven link of [from]. True: it was for a call of a group, and its key belongs to this
     * object.
     */
    fun received(from: PeerId, payload: CallPayload): Boolean {
        val leg = TalkLeg(from, payload.talkId)
        return when (payload) {
            is CallPayload.Offer -> {
                val callId = payload.groupCall ?: return false
                offered(leg, payload, callId)
                true
            }
            is CallPayload.Answer -> {
                if (owner.state.value.call?.leg != leg) return false
                owner.offer(GroupCallEvent.Answered(leg, payload.answer, payload.key?.let(::TalkKey), now()))
                true
            }
            is CallPayload.Places -> {
                owner.offer(GroupCallEvent.Placed(leg, payload.people))
                true
            }
            // An end names its leg, which only one of the two knows.
            is CallPayload.End -> {
                owner.offer(GroupCallEvent.Ended(leg, payload.reason, now()))
                false
            }
        }
    }

    private fun offered(leg: TalkLeg, offer: CallPayload.Offer, callId: Long) {
        when {
            sound == null || isBlocked(leg.peer) -> offer.forgetKey()
            offer.codec == CallPayload.CODEC_OPUS && calls.support.value == CallSupport.Yes ->
                owner.offer(GroupCallEvent.Offered(leg, callId, TalkKey(offer.key), now()))
            else -> {
                offer.forgetKey()
                scope.launch { post.send(run, leg.peer, CallPayload.Answer(leg.talkId, CallAnswer.Cannot)) }
            }
        }
    }

    private fun dropped(event: GroupCallEvent) {
        when (event) {
            is GroupCallEvent.Offered -> event.key.forget()
            is GroupCallEvent.Answered -> event.key?.forget()
            else -> Unit
        }
    }

    // --- the user ----------------------------------------------------------------------------------------

    override suspend fun start(chatId: Long): Boolean =
        begin(chatId) { others ->
            GroupCallEvent.Start(chatId, newId(), others, startsOnSpeaker, now())
        }

    override suspend fun join(chatId: Long): Boolean {
        if (owner.state.value.goingOn(chatId) == null) return false
        return begin(chatId) { others -> GroupCallEvent.Join(chatId, others, startsOnSpeaker, now()) }
    }

    private suspend fun begin(chatId: Long, event: (Set<PeerId>) -> GroupCallEvent): Boolean {
        if (!canBegin) return false
        val others = members(chatId).first() ?: return false
        take(event(others))
        return true
    }

    private val canBegin: Boolean
        get() = run != null && calls.support.value == CallSupport.Yes && !busy && !calls.busy

    private val startsOnSpeaker: Boolean
        get() = audio?.startsOnSpeaker == true

    override fun leave() = surely(GroupCallEvent.Leave(now()))

    override fun mute(on: Boolean) = surely(GroupCallEvent.Mute(on))

    override fun speaker(on: Boolean) = surely(GroupCallEvent.Speaker(on))

    override fun goOn() = surely(GroupCallEvent.GoOn(now()))

    override fun dismiss(id: Long) = surely(GroupCallEvent.Dismiss(id))

    // --- events ------------------------------------------------------------------------------------------

    private fun heard(report: SoundReport) {
        surely(
            when (report) {
                is SoundReport.Heard -> GroupCallEvent.Heard(report.leg, now())
                is SoundReport.Weak -> GroupCallEvent.Weak(report.leg, report.on)
                is SoundReport.Lost -> GroupCallEvent.Lost(report.leg, now())
                is SoundReport.Crowded -> GroupCallEvent.Crowded(report.on)
                SoundReport.None -> GroupCallEvent.NoSound(now())
                SoundReport.Taken -> GroupCallEvent.SoundTaken(now())
            },
        )
    }

    /** For an event with no second chance: a full mailbox is asked again until it takes it. */
    private suspend fun take(event: GroupCallEvent) {
        while (!owner.offer(event)) delay(FULL_PAUSE_MS)
    }

    private fun surely(event: GroupCallEvent) {
        if (!owner.offer(event)) scope.launch { take(event) }
    }

    // --- effects -----------------------------------------------------------------------------------------

    private fun interpret(effect: GroupCallEffect) {
        when (effect) {
            is GroupCallEffect.ToPeer -> tell(effect)
            is GroupCallEffect.ToKeys ->
                when (effect) {
                    is GroupCallEffect.Keep -> keys.keep(effect.leg, effect.key)
                    is GroupCallEffect.Forget -> effect.key.forget()
                    is GroupCallEffect.Drop -> {
                        keys.drop(effect.leg)
                        sound?.remove(effect.leg)
                    }
                }
            is GroupCallEffect.ToSound -> sound?.change(effect)
            is GroupCallEffect.Say -> scope.launch { say(effect.chatId, effect.word) }
            is GroupCallEffect.Start -> timers.start(effect.timer, effect.atMs)
            is GroupCallEffect.Cancel -> timers.cancel(effect.timer)
        }
    }

    private fun CallSound.change(effect: GroupCallEffect.ToSound) {
        when (effect) {
            is GroupCallEffect.Open -> open(effect.speaker, effect.muted, effect.hosts)
            // The keys go with it.
            is GroupCallEffect.Add -> keys.cipher(effect.leg, run?.self)?.let { add(effect.leg, it, effect.place) }
            GroupCallEffect.Close -> close()
            is GroupCallEffect.Mute -> mute(effect.on)
            is GroupCallEffect.Speaker -> speaker(effect.on)
        }
    }

    private fun tell(effect: GroupCallEffect.ToPeer) {
        when (effect) {
            is GroupCallEffect.Offer -> {
                val key = keys.drawn(effect.leg) ?: return
                post.send(run, effect.leg.peer, CallPayload.Offer(effect.leg.talkId, key, groupCall = effect.callId)) {
                    surely(GroupCallEvent.NotOffered(effect.leg, now()))
                }
            }
            is GroupCallEffect.Answer -> {
                val key = if (effect.answer == CallAnswer.Accepted) keys.drawn(effect.leg) ?: return else null
                post.send(run, effect.leg.peer, CallPayload.Answer(effect.leg.talkId, effect.answer, key))
            }
            is GroupCallEffect.End -> post.send(run, effect.leg.peer, CallPayload.End(effect.leg.talkId, effect.reason))
            is GroupCallEffect.Places ->
                post.send(run, effect.leg.peer, CallPayload.Places(effect.leg.talkId, effect.people))
        }
    }

    private companion object {
        const val FULL_PAUSE_MS = 50L
    }
}
