package com.yet1other.bit.messaging.call

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.common.state.Next
import com.yet1other.bit.common.state.Reducer
import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.messaging.inner.CallAnswer
import com.yet1other.bit.messaging.inner.CallEnd
import com.yet1other.bit.transport.PeerId

/** [startedMs]: when it began to ring, on the monotonic clock. */
internal data class OneCall(
    val id: Long,
    val leg: TalkLeg,
    val outgoing: Boolean,
    val stage: CallStage,
    val startedMs: Long,
    val speaker: Boolean,
    val muted: Boolean = false,
)

internal data class CallsState(
    val call: OneCall? = null,
    val lastId: Long = 0,
    /** Peers at the other end of their proven link. */
    val near: Set<PeerId> = emptySet(),
    /** When each peer called in the last [CallReducer.SHARE_MS]. */
    val offers: Map<PeerId, List<Long>> = emptyMap(),
    /** Offers over a neighbor's share: nobody was asked and nothing was answered. */
    val limited: Long = 0,
)

internal sealed interface CallEvent {
    sealed interface ByUser : CallEvent

    sealed interface ByPeer : CallEvent

    sealed interface BySound : CallEvent

    /** The user calls; [speaker]: where the sound begins. */
    data class Call(val leg: TalkLeg, val speaker: Boolean, val now: Long) : ByUser

    data class Accept(val now: Long) : ByUser

    /** Declines, gives up or ends, whatever there is. */
    data class HangUp(val now: Long) : ByUser

    data class GoOn(val now: Long) : ByUser

    /** The user closed what stays on the screen after the call [id]. */
    data class Dismiss(val id: Long) : ByUser

    data class Mute(val on: Boolean) : ByUser

    data class Speaker(val on: Boolean) : ByUser

    class Offered(val leg: TalkLeg, val key: TalkKey, val speaker: Boolean, val now: Long) : ByPeer

    /** [key] only with [CallAnswer.Accepted]. */
    class Answered(val leg: TalkLeg, val answer: CallAnswer, val key: TalkKey?, val now: Long) : ByPeer

    data class Ended(val leg: TalkLeg, val reason: CallEnd, val now: Long) : ByPeer

    data class Heard(val leg: TalkLeg, val now: Long) : BySound

    data class Weak(val leg: TalkLeg, val on: Boolean) : BySound

    data class Lost(val leg: TalkLeg, val now: Long) : BySound

    /** The phone gave no microphone or speaker. */
    data class NoSound(val now: Long) : BySound

    /** The phone took them away, as for a phone call. */
    data class SoundTaken(val now: Long) : BySound

    /** The offer did not go: the session or the link went at that moment. */
    data class NotOffered(val leg: TalkLeg) : CallEvent

    data class Near(val peers: Set<PeerId>, val now: Long) : CallEvent

    data class Blocked(val peer: PeerId, val now: Long) : CallEvent

    /** The mesh stops: the last thing the other phone hears is the end of the call. */
    data class MeshOff(val now: Long) : CallEvent

    data class Fired(val timer: CallTimer, val now: Long) : CallEvent
}

internal enum class CallTimer {
    /** Nobody answered. */
    Ring,

    /** Answered, and nothing heard. */
    Connect,

    /** The peer is not near any more while it rings. */
    LinkGone,
    StillTalking,

    /** Nobody said that they are still talking. */
    NoReply,

    /** "Call ended" goes from the screen. */
    Close,
}

internal sealed interface CallEffect {
    sealed interface ToPeer : CallEffect

    sealed interface ToKeys : CallEffect

    sealed interface ToSound : CallEffect

    /** Draws this phone's key of the leg, and keeps it for [Open]. */
    data class Offer(val leg: TalkLeg) : ToPeer

    /** With a key as in [Offer] when it is accepted. */
    data class Answer(val leg: TalkLeg, val answer: CallAnswer) : ToPeer

    data class End(val leg: TalkLeg, val reason: CallEnd) : ToPeer

    /** The key of the other phone belongs to the call. */
    class Keep(val leg: TalkLeg, val key: TalkKey) : ToKeys

    class Forget(val key: TalkKey) : ToKeys

    /** Zeroes what is kept of the leg, and ends its sound. */
    data class Drop(val leg: TalkLeg) : ToKeys

    /** Takes the microphone and the speaker, and begins the sound of the leg with both keys. */
    data class Open(val leg: TalkLeg, val speaker: Boolean, val muted: Boolean) : ToSound

    /** Gives the microphone and the speaker back. */
    data object Close : ToSound

    data class Mute(val on: Boolean) : ToSound

    data class Speaker(val on: Boolean) : ToSound

    /** One line in the chat with the peer; the call began [agoMs] ago. */
    data class Write(
        val peer: PeerId,
        val outgoing: Boolean,
        val agoMs: Long,
        val outcome: CallOutcome,
        val seconds: Int,
    ) : CallEffect

    data class Start(val timer: CallTimer, val atMs: Long) : CallEffect

    data class Cancel(val timer: CallTimer) : CallEffect
}

private typealias Step = Next<CallsState, CallEffect>

/**
 * One call at a time (ADR-047 §3). An offer rings for [CallLimits.RING_MS]; when two people call each other at the same
 * moment, the offer of the lower [PeerId] counts and the other phone accepts it at once. The call is there with the
 * first sound, is weak without one for [CallLimits.WEAK_MS], and lost after [CallLimits.LOST_MS]. [self] is this phone.
 */
internal class CallReducer(private val self: () -> PeerId?) : Reducer<CallsState, CallEvent, CallEffect> {

    override fun reduce(state: CallsState, event: CallEvent): Step =
        when (event) {
            is CallEvent.ByUser -> byUser(state, event)
            is CallEvent.ByPeer ->
                when (event) {
                    is CallEvent.Offered -> offered(state, event)
                    is CallEvent.Answered -> answered(state, event)
                    is CallEvent.Ended -> ended(state, event)
                }
            is CallEvent.BySound -> bySound(state, event)
            is CallEvent.NotOffered -> state.on(event.leg) { over(state, it, CallOutcome.Lost, it.startedMs) }
            is CallEvent.Near -> near(state, event)
            is CallEvent.Blocked ->
                if (state.call?.leg?.peer == event.peer) gone(hangUp(state, CallEnd.Ended, event.now)) else Step(state)
            is CallEvent.MeshOff -> gone(hangUp(state, CallEnd.AppLeft, event.now))
            is CallEvent.Fired -> fired(state, event)
        }

    private fun byUser(state: CallsState, event: CallEvent.ByUser): Step =
        when (event) {
            is CallEvent.Call -> call(state, event)
            is CallEvent.Accept -> accept(state, event.now)
            is CallEvent.HangUp -> hangUp(state, CallEnd.Ended, event.now)
            is CallEvent.GoOn -> goOn(state, event.now)
            is CallEvent.Dismiss ->
                if (state.call?.id == event.id && state.call.stage is CallStage.Over) {
                    Step(state.copy(call = null), listOf(CallEffect.Cancel(CallTimer.Close)))
                } else {
                    Step(state)
                }
            is CallEvent.Mute ->
                state.live { Step(state.with(it.copy(muted = event.on)), listOf(CallEffect.Mute(event.on))) }
            is CallEvent.Speaker ->
                state.live { Step(state.with(it.copy(speaker = event.on)), listOf(CallEffect.Speaker(event.on))) }
        }

    private fun bySound(state: CallsState, event: CallEvent.BySound): Step =
        when (event) {
            is CallEvent.Heard -> heard(state, event)
            is CallEvent.Weak ->
                state.talking(event.leg) { call, stage ->
                    Step(state.with(call.copy(stage = stage.copy(weak = event.on))))
                }
            is CallEvent.Lost -> state.on(event.leg) { lost(state, it, event.now) }
            is CallEvent.NoSound ->
                state.live {
                    over(state, it, CallOutcome.Cannot, event.now, CallEffect.End(it.leg, CallEnd.AppLeft))
                }
            is CallEvent.SoundTaken -> hangUp(state, CallEnd.AppLeft, event.now)
        }

    private fun call(state: CallsState, event: CallEvent.Call): Step {
        if (state.call != null && state.call.stage !is CallStage.Over) return Step(state)
        val id = state.lastId + 1
        val call = OneCall(id, event.leg, outgoing = true, CallStage.Calling, event.now, event.speaker)
        return Step(
            state.copy(call = call, lastId = id),
            listOf(
                CallEffect.Cancel(CallTimer.Close),
                CallEffect.Offer(event.leg),
                CallEffect.Start(CallTimer.Ring, event.now + CallLimits.RING_MS),
            ),
        )
    }

    private fun offered(all: CallsState, event: CallEvent.Offered): Step {
        val (from) = event.leg
        val mine = all.call
        // The same one twice: a session sends nothing twice, but a peer can.
        if (mine?.leg == event.leg) return Step(all, listOf(CallEffect.Forget(event.key)))
        val times = all.offers[from].orEmpty().filter { event.now - it < SHARE_MS }
        if (times.size >= MAX_OFFERS) {
            return Step(all.copy(limited = all.limited + 1), listOf(CallEffect.Forget(event.key)))
        }
        val offers = all.offers.filterValues { it.last() > event.now - SHARE_MS } + (from to times + event.now)
        val state = all.copy(offers = offers)
        return when {
            mine == null || mine.stage is CallStage.Over -> ring(state, event)
            mine.leg.peer != from ->
                Step(
                    state,
                    listOf(
                        CallEffect.Forget(event.key),
                        CallEffect.Answer(event.leg, CallAnswer.Busy),
                        CallEffect.Write(from, outgoing = false, agoMs = 0, CallOutcome.NoAnswer, seconds = 0),
                    ),
                )
            mine.stage == CallStage.Calling -> crossed(state, mine, event)
            // They called, gave up and call again; the end of the first was lost.
            mine.stage == CallStage.Incoming ->
                Step(
                    state.with(mine.copy(leg = event.leg)),
                    listOf(
                        CallEffect.Drop(mine.leg),
                        CallEffect.Keep(event.leg, event.key),
                        CallEffect.Start(CallTimer.Ring, event.now + CallLimits.RING_MS),
                    ),
                )
            // Their app knows nothing of this call any more.
            else -> lost(state, mine, event.now).then { ring(it, event) }
        }
    }

    private fun ring(state: CallsState, event: CallEvent.Offered): Step {
        val id = state.lastId + 1
        val call = OneCall(id, event.leg, outgoing = false, CallStage.Incoming, event.now, event.speaker)
        return Step(
            state.copy(call = call, lastId = id),
            listOf(
                CallEffect.Cancel(CallTimer.Close),
                CallEffect.Keep(event.leg, event.key),
                CallEffect.Start(CallTimer.Ring, event.now + CallLimits.RING_MS),
            ),
        )
    }

    /** Both called each other. */
    private fun crossed(state: CallsState, mine: OneCall, event: CallEvent.Offered): Step {
        val self = self()
        if (self == null || self < event.leg.peer) return Step(state, listOf(CallEffect.Forget(event.key)))
        return connect(
            state,
            mine.copy(leg = event.leg),
            event.now,
            CallEffect.Drop(mine.leg),
            CallEffect.Keep(event.leg, event.key),
            CallEffect.Answer(event.leg, CallAnswer.Accepted),
        )
    }

    private fun accept(state: CallsState, now: Long): Step {
        val call = state.call?.takeIf { it.stage == CallStage.Incoming } ?: return Step(state)
        return connect(state, call, now, CallEffect.Answer(call.leg, CallAnswer.Accepted))
    }

    private fun connect(state: CallsState, call: OneCall, now: Long, vararg before: CallEffect): Step =
        Step(
            state.with(call.copy(stage = CallStage.Connecting)),
            before.toList() +
                listOf(
                    CallEffect.Cancel(CallTimer.Ring),
                    CallEffect.Cancel(CallTimer.LinkGone),
                    CallEffect.Open(call.leg, call.speaker, call.muted),
                    CallEffect.Start(CallTimer.Connect, now + CallLimits.CONNECT_MS),
                ),
        )

    private fun answered(state: CallsState, event: CallEvent.Answered): Step {
        val call = state.call?.takeIf { it.leg == event.leg && it.stage == CallStage.Calling }
        val outcome =
            when (event.answer) {
                CallAnswer.Accepted -> {
                    val key = event.key ?: return Step(state)
                    if (call != null) return connect(state, call, event.now, CallEffect.Keep(event.leg, key))
                    // The user gave up just before: the other phone hears the end that is on its way.
                    return Step(state, listOf(CallEffect.Forget(key)))
                }
                CallAnswer.Declined -> CallOutcome.Declined
                CallAnswer.Busy -> CallOutcome.Busy
                CallAnswer.Cannot,
                // Nobody says these to a call between two.
                CallAnswer.Full,
                CallAnswer.Crowded,
                CallAnswer.NoCall -> CallOutcome.Cannot
            }
        return if (call != null) over(state, call, outcome, event.now) else Step(state)
    }

    private fun ended(state: CallsState, event: CallEvent.Ended): Step =
        state.on(event.leg) { call ->
            val outcome =
                when {
                    call.stage == CallStage.Calling -> CallOutcome.Cannot
                    event.reason == CallEnd.Lost -> CallOutcome.Lost
                    else -> CallOutcome.Ended
                }
            if (call.stage == CallStage.Incoming) missed(state, call, event.now)
            else over(state, call, outcome, event.now)
        }

    private fun hangUp(state: CallsState, reason: CallEnd, now: Long): Step = state.live { call ->
        when (call.stage) {
            CallStage.Calling -> gone(over(state, call, CallOutcome.NoAnswer, now, CallEffect.End(call.leg, reason)))
            CallStage.Incoming ->
                gone(
                    over(
                        state,
                        call,
                        CallOutcome.Declined,
                        now,
                        CallEffect.Answer(call.leg, CallAnswer.Declined),
                    ),
                )
            else -> over(state, call, CallOutcome.Ended, now, CallEffect.End(call.leg, reason))
        }
    }

    private fun goOn(state: CallsState, now: Long): Step {
        val call = state.call ?: return Step(state)
        return state.talking(call.leg) { _, stage ->
            if (!stage.asksToGoOn) return@talking Step(state)
            Step(
                state.with(call.copy(stage = stage.copy(asksToGoOn = false))),
                listOf(
                    CallEffect.Cancel(CallTimer.NoReply),
                    CallEffect.Start(CallTimer.StillTalking, now + CallLimits.STILL_TALKING_MS),
                ),
            )
        }
    }

    private fun heard(state: CallsState, event: CallEvent.Heard): Step =
        state.on(event.leg) { call ->
            if (call.stage != CallStage.Connecting) return@on Step(state)
            Step(
                state.with(call.copy(stage = CallStage.Talking(event.now))),
                listOf(
                    CallEffect.Cancel(CallTimer.Connect),
                    CallEffect.Start(CallTimer.StillTalking, event.now + CallLimits.STILL_TALKING_MS),
                ),
            )
        }

    private fun near(state: CallsState, event: CallEvent.Near): Step {
        val next = state.copy(near = event.peers)
        val call = state.call?.takeIf { it.stage == CallStage.Calling || it.stage == CallStage.Incoming }
        val was = call?.leg?.peer in state.near
        val now = call?.leg?.peer in event.peers
        return when {
            call == null || was == now -> Step(next)
            now -> Step(next, listOf(CallEffect.Cancel(CallTimer.LinkGone)))
            // A link that is replaced is gone for a moment only.
            else -> Step(next, listOf(CallEffect.Start(CallTimer.LinkGone, event.now + CallLimits.LOST_MS)))
        }
    }

    private fun fired(state: CallsState, event: CallEvent.Fired): Step {
        val call = state.call ?: return Step(state)
        val stage = call.stage
        return when (event.timer) {
            CallTimer.Ring,
            CallTimer.LinkGone -> rang(state, call, event)
            CallTimer.Connect -> if (stage == CallStage.Connecting) lost(state, call, event.now) else Step(state)
            CallTimer.StillTalking ->
                state.talking(call.leg) { _, talking ->
                    Step(
                        state.with(call.copy(stage = talking.copy(asksToGoOn = true))),
                        listOf(
                            CallEffect.Start(CallTimer.NoReply, event.now + CallLimits.STILL_TALKING_ANSWER_MS),
                        ),
                    )
                }
            CallTimer.NoReply ->
                if (stage is CallStage.Talking && stage.asksToGoOn) hangUp(state, CallEnd.Ended, event.now)
                else Step(state)
            CallTimer.Close -> if (stage is CallStage.Over) Step(state.copy(call = null)) else Step(state)
        }
    }

    /** It rang for nothing, here or there. */
    private fun rang(state: CallsState, call: OneCall, event: CallEvent.Fired): Step =
        when {
            call.stage == CallStage.Incoming -> missed(state, call, event.now)
            call.stage != CallStage.Calling -> Step(state)
            event.timer == CallTimer.LinkGone -> lost(state, call, event.now)
            else -> over(state, call, CallOutcome.NoAnswer, event.now, CallEffect.End(call.leg, CallEnd.Ended))
        }

    private fun missed(state: CallsState, call: OneCall, now: Long): Step =
        gone(over(state, call, CallOutcome.NoAnswer, now))

    private fun lost(state: CallsState, call: OneCall, now: Long): Step =
        over(state, call, CallOutcome.Lost, now, CallEffect.End(call.leg, CallEnd.Lost))

    /** Only [CallOutcome.Ended] goes from the screen by itself: the others say why, and what can be done. */
    private fun over(
        state: CallsState,
        call: OneCall,
        outcome: CallOutcome,
        now: Long,
        vararg first: CallEffect,
    ): Step {
        if (call.stage is CallStage.Over) return Step(state)
        val seconds = (call.stage as? CallStage.Talking)?.let { ((now - it.sinceMs) / 1_000).toInt() } ?: 0
        return Step(
            state.with(call.copy(stage = CallStage.Over(outcome, seconds))),
            first.toList() +
                CallTimer.entries.map(CallEffect::Cancel) +
                listOf(
                    CallEffect.Drop(call.leg),
                    CallEffect.Close,
                    CallEffect.Write(call.leg.peer, call.outgoing, now - call.startedMs, outcome, seconds),
                ) +
                if (outcome == CallOutcome.Ended) listOf(CallEffect.Start(CallTimer.Close, now + CallLimits.ENDED_MS))
                else emptyList(),
        )
    }

    /** Nothing of it stays on the screen. */
    private fun gone(step: Step): Step =
        if (step.state.call?.stage is CallStage.Over) {
            Step(step.state.copy(call = null), step.effects + CallEffect.Cancel(CallTimer.Close))
        } else {
            step
        }

    private fun Step.then(next: (CallsState) -> Step): Step = next(state).let { Step(it.state, effects + it.effects) }

    private fun CallsState.with(call: OneCall) = copy(call = call)

    /** For a call that is not over. */
    private inline fun CallsState.live(step: (OneCall) -> Step): Step =
        call?.takeIf { it.stage !is CallStage.Over }?.let(step) ?: Step(this)

    private inline fun CallsState.on(leg: TalkLeg, step: (OneCall) -> Step): Step =
        if (call?.leg == leg) live(step) else Step(this)

    private inline fun CallsState.talking(leg: TalkLeg, step: (OneCall, CallStage.Talking) -> Step): Step =
        on(leg) { call -> (call.stage as? CallStage.Talking)?.let { step(call, it) } ?: Step(this) }

    companion object {
        /** How often one neighbor can ring here within [SHARE_MS]. */
        const val MAX_OFFERS = 5
        const val SHARE_MS = 60_000L
    }
}
