package com.yet1other.bit.messaging.call.group

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.common.state.Next
import com.yet1other.bit.common.state.Reducer
import com.yet1other.bit.domain.call.group.GroupCallOutcome
import com.yet1other.bit.domain.call.group.GroupCallStage
import com.yet1other.bit.messaging.call.OfferShares
import com.yet1other.bit.messaging.call.TalkKey
import com.yet1other.bit.messaging.call.TalkLeg
import com.yet1other.bit.messaging.call.sound.CallSound
import com.yet1other.bit.messaging.group.model.GroupCallWord
import com.yet1other.bit.messaging.inner.CallAnswer
import com.yet1other.bit.messaging.inner.CallEnd
import com.yet1other.bit.transport.PeerId

/**
 * The call of a group this phone is in. [host] null: this phone. [people]: the others and this phone by their places;
 * in a call of somebody else as the host says. [legs]: on the phone that hosts, the sound with each place. [leg]: in a
 * call of somebody else, the sound with the host, or the offer it did not answer yet.
 */
internal data class OneGroupCall(
    val id: Long,
    val chatId: Long,
    val callId: Long,
    val host: PeerId?,
    val stage: GroupCallStage,
    val startedMs: Long,
    val speaker: Boolean,
    val muted: Boolean = false,
    val people: Map<Int, PeerId> = emptyMap(),
    val legs: Map<Int, TalkLeg> = emptyMap(),
    val leg: TalkLeg? = null,
    /** On the phone that hosts: its links take no more sound. */
    val crowded: Boolean = false,
)

/** A call that goes on in a group, as its host said last. */
internal data class CallAround(
    val callId: Long,
    val host: PeerId,
    val people: List<PeerId>,
    val startedMs: Long,
    val heardMs: Long,
)

internal data class GroupCallState(
    val call: OneGroupCall? = null,
    val lastId: Long = 0,
    /** Peers at the other end of their proven link, whose app can take a call. */
    val near: Set<PeerId> = emptySet(),
    /** The others in the chat of [call]. */
    val members: Set<PeerId> = emptySet(),
    /** By the chat and the host. */
    val around: Map<Long, Map<PeerId, CallAround>> = emptyMap(),
    val offers: OfferShares = OfferShares(),
)

internal sealed interface GroupCallEvent {
    sealed interface ByUser : GroupCallEvent

    sealed interface ByPeer : GroupCallEvent

    sealed interface BySound : GroupCallEvent

    /** This phone hosts a call for [members]. */
    data class Start(
        val chatId: Long,
        val callId: Long,
        val members: Set<PeerId>,
        val speaker: Boolean,
        val now: Long,
    ) : ByUser

    /** Joins the call that goes on in the chat. */
    data class Join(val chatId: Long, val members: Set<PeerId>, val speaker: Boolean, val now: Long) : ByUser

    /** Ends the call for everyone on the phone that hosts it. */
    data class Leave(val now: Long) : ByUser

    data class GoOn(val now: Long) : ByUser

    data class Dismiss(val id: Long) : ByUser

    data class Mute(val on: Boolean) : ByUser

    data class Speaker(val on: Boolean) : ByUser

    /** Somebody wants to join the call [callId] that this phone hosts. */
    class Offered(val leg: TalkLeg, val callId: Long, val key: TalkKey, val now: Long) : ByPeer

    /** [key] only with [CallAnswer.Accepted]. */
    class Answered(val leg: TalkLeg, val answer: CallAnswer, val key: TalkKey?, val now: Long) : ByPeer

    data class Ended(val leg: TalkLeg, val reason: CallEnd, val now: Long) : ByPeer

    data class Placed(val leg: TalkLeg, val people: Map<Int, PeerId>) : ByPeer

    /** The host of a call says to the group how it goes. */
    data class Word(val chatId: Long, val word: GroupCallWord, val now: Long) : ByPeer

    data class Heard(val leg: TalkLeg, val now: Long) : BySound

    data class Weak(val leg: TalkLeg, val on: Boolean) : BySound

    data class Lost(val leg: TalkLeg, val now: Long) : BySound

    data class Crowded(val on: Boolean) : BySound

    data class NoSound(val now: Long) : BySound

    data class SoundTaken(val now: Long) : BySound

    /** The offer did not go: the session or the link went at that moment. */
    data class NotOffered(val leg: TalkLeg, val now: Long) : GroupCallEvent

    data class Near(val peers: Set<PeerId>, val now: Long) : GroupCallEvent

    /** Who is in the group of the call now; null: this phone is not in it any more. */
    data class Members(val chatId: Long, val members: Set<PeerId>?, val now: Long) : GroupCallEvent

    data class Blocked(val peer: PeerId, val now: Long) : GroupCallEvent

    data class MeshOff(val now: Long) : GroupCallEvent

    data class Fired(val timer: GroupCallTimer, val now: Long) : GroupCallEvent
}

/** [ofCall]: ends with the call. */
internal enum class GroupCallTimer(val ofCall: Boolean = true) {
    /** The phone of the host was not found, or did not answer. */
    Find,

    /** The offer did not go: once more. */
    Ask,

    /** The host said yes, and nothing was heard. */
    Connect,

    /** The host says how the call goes. */
    Word,
    StillTalking,

    /** Nobody said that they are still talking. */
    NoReply,

    /** The call goes from the screen. */
    Close,

    /** A call that its host says nothing of is over. */
    Forget(ofCall = false),
}

internal sealed interface GroupCallEffect {
    sealed interface ToPeer : GroupCallEffect

    sealed interface ToKeys : GroupCallEffect

    sealed interface ToSound : GroupCallEffect

    /** Draws this phone's key of the leg, and keeps it for [Add]. */
    data class Offer(val leg: TalkLeg, val callId: Long) : ToPeer

    /** With a key as in [Offer] when it is accepted. */
    data class Answer(val leg: TalkLeg, val answer: CallAnswer) : ToPeer

    data class End(val leg: TalkLeg, val reason: CallEnd) : ToPeer

    data class Places(val leg: TalkLeg, val people: Map<Int, PeerId>) : ToPeer

    /** The key of the other phone belongs to the call. */
    class Keep(val leg: TalkLeg, val key: TalkKey) : ToKeys

    class Forget(val key: TalkKey) : ToKeys

    /** Zeroes what is kept of the leg, and ends its sound. */
    data class Drop(val leg: TalkLeg) : ToKeys

    /** Takes the microphone and the speaker. */
    data class Open(val speaker: Boolean, val muted: Boolean, val hosts: Boolean) : ToSound

    /** Begins the sound of the leg with both keys. [place]: of the peer, on the phone that hosts. */
    data class Add(val leg: TalkLeg, val place: Int?) : ToSound

    /** Gives the microphone and the speaker back. */
    data object Close : ToSound

    data class Mute(val on: Boolean) : ToSound

    data class Speaker(val on: Boolean) : ToSound

    /** Says to the group how the call goes. */
    data class Say(val chatId: Long, val word: GroupCallWord) : GroupCallEffect

    data class Start(val timer: GroupCallTimer, val atMs: Long) : GroupCallEffect

    data class Cancel(val timer: GroupCallTimer) : GroupCallEffect
}

private typealias Step = Next<GroupCallState, GroupCallEffect>

/**
 * The calls of groups (ADR-065 §2). One phone hosts: the others have a leg to it and to nobody else, it mixes the
 * sound, and the call ends with it. Joining takes a proven link to the host within [CallLimits.FIND_HOST_MS]; nothing
 * here opens a link. [self] is this phone, [newTalk] draws the id of a leg, [elsewhere]: this phone is in a call of
 * another kind.
 */
internal class GroupCallReducer(
    private val self: () -> PeerId?,
    private val newTalk: () -> Long,
    private val elsewhere: () -> Boolean,
) : Reducer<GroupCallState, GroupCallEvent, GroupCallEffect> {

    override fun reduce(state: GroupCallState, event: GroupCallEvent): Step =
        when (event) {
            is GroupCallEvent.ByUser -> byUser(state, event)
            is GroupCallEvent.ByPeer -> byPeer(state, event)
            is GroupCallEvent.BySound -> bySound(state, event)
            is GroupCallEvent.NotOffered ->
                state.joining { call ->
                    if (call.leg != event.leg) return@joining Step(state)
                    Step(
                        state.with(call.copy(leg = null)),
                        listOf(
                            GroupCallEffect.Drop(event.leg),
                            GroupCallEffect.Start(GroupCallTimer.Ask, event.now + CallLimits.ASK_HOST_AGAIN_MS),
                        ),
                    )
                }
            is GroupCallEvent.Near -> near(state, event)
            is GroupCallEvent.Members -> members(state, event)
            is GroupCallEvent.Blocked -> blocked(state, event)
            is GroupCallEvent.MeshOff ->
                leave(state, GroupCallOutcome.Left, event.now, CallEnd.AppLeft).let {
                    Step(
                        it.state.copy(call = null, around = emptyMap()),
                        it.effects + cancelled(GroupCallTimer.entries),
                    )
                }
            is GroupCallEvent.Fired -> fired(state, event)
        }

    private fun byUser(state: GroupCallState, event: GroupCallEvent.ByUser): Step =
        when (event) {
            is GroupCallEvent.Start -> start(state, event)
            is GroupCallEvent.Join -> join(state, event)
            is GroupCallEvent.Leave -> leave(state, GroupCallOutcome.Left, event.now)
            is GroupCallEvent.GoOn -> goOn(state, event.now)
            is GroupCallEvent.Dismiss ->
                if (state.call?.id == event.id && state.call.stage is GroupCallStage.Over) {
                    Step(state.copy(call = null), listOf(GroupCallEffect.Cancel(GroupCallTimer.Close)))
                } else {
                    Step(state)
                }
            is GroupCallEvent.Mute ->
                state.live { Step(state.with(it.copy(muted = event.on)), listOf(GroupCallEffect.Mute(event.on))) }
            is GroupCallEvent.Speaker ->
                state.live { Step(state.with(it.copy(speaker = event.on)), listOf(GroupCallEffect.Speaker(event.on))) }
        }

    private fun byPeer(state: GroupCallState, event: GroupCallEvent.ByPeer): Step =
        when (event) {
            is GroupCallEvent.Offered -> offered(state, event)
            is GroupCallEvent.Answered -> answered(state, event)
            is GroupCallEvent.Ended -> ended(state, event.leg, event.now, lost = event.reason == CallEnd.Lost)
            is GroupCallEvent.Placed ->
                state.live {
                    if (it.leg == event.leg) Step(state.with(it.copy(people = event.people))) else Step(state)
                }
            is GroupCallEvent.Word -> heardOf(state, event)
        }

    private fun bySound(state: GroupCallState, event: GroupCallEvent.BySound): Step =
        when (event) {
            is GroupCallEvent.Heard -> heard(state, event)
            is GroupCallEvent.Weak ->
                state.live { call ->
                    val stage = call.stage
                    if (call.leg != event.leg || stage !is GroupCallStage.Talking) return@live Step(state)
                    Step(state.with(call.copy(stage = stage.copy(weak = event.on))))
                }
            is GroupCallEvent.Lost -> ended(state, event.leg, event.now, lost = true, tells = true)
            is GroupCallEvent.Crowded -> state.live { Step(state.with(it.copy(crowded = event.on))) }
            is GroupCallEvent.NoSound -> leave(state, GroupCallOutcome.Cannot, event.now, CallEnd.AppLeft)
            is GroupCallEvent.SoundTaken -> leave(state, GroupCallOutcome.Taken, event.now, CallEnd.AppLeft)
        }

    // --- the user ----------------------------------------------------------------------------------------

    private fun start(state: GroupCallState, event: GroupCallEvent.Start): Step {
        val self = self()
        if (self == null || elsewhere() || state.isBusy) return Step(state)
        val call =
            OneGroupCall(
                id = state.lastId + 1,
                event.chatId,
                event.callId,
                host = null,
                GroupCallStage.Talking(event.now),
                event.now,
                event.speaker,
                people = mapOf(CallSound.HOST_PLACE to self),
            )
        return Step(
            state.copy(call = call, lastId = call.id, members = event.members),
            listOf(
                GroupCallEffect.Cancel(GroupCallTimer.Close),
                GroupCallEffect.Open(call.speaker, call.muted, hosts = true),
                GroupCallEffect.Start(GroupCallTimer.StillTalking, event.now + CallLimits.STILL_TALKING_MS),
            ) + say(call, self, event.now),
        )
    }

    private fun join(state: GroupCallState, event: GroupCallEvent.Join): Step {
        val around = state.goingOn(event.chatId)
        if (around == null || elsewhere() || state.isBusy) return Step(state)
        val call =
            OneGroupCall(
                id = state.lastId + 1,
                event.chatId,
                around.callId,
                around.host,
                GroupCallStage.Joining,
                event.now,
                event.speaker,
            )
        val next = state.copy(call = call, lastId = call.id, members = event.members)
        return Step(
                next,
                listOf(
                    GroupCallEffect.Cancel(GroupCallTimer.Close),
                    GroupCallEffect.Start(GroupCallTimer.Find, event.now + CallLimits.FIND_HOST_MS),
                ),
            )
            .then(::ask)
    }

    private fun goOn(state: GroupCallState, now: Long): Step = state.live { call ->
        val stage = call.stage as? GroupCallStage.Talking
        if (stage?.asksToGoOn != true) return@live Step(state)
        Step(
            state.with(call.copy(stage = stage.copy(asksToGoOn = false))),
            listOf(
                GroupCallEffect.Cancel(GroupCallTimer.NoReply),
                GroupCallEffect.Start(GroupCallTimer.StillTalking, now + CallLimits.STILL_TALKING_MS),
            ),
        )
    }

    // --- joining a call ----------------------------------------------------------------------------------

    /** Asks the host once it is at the other end of a link. */
    private fun ask(state: GroupCallState): Step = state.joining { call ->
        if (call.leg != null || call.host == null || call.host !in state.near) return@joining Step(state)
        val leg = TalkLeg(call.host, newTalk())
        Step(state.with(call.copy(leg = leg)), listOf(GroupCallEffect.Offer(leg, call.callId)))
    }

    private fun near(state: GroupCallState, event: GroupCallEvent.Near): Step {
        val next = state.copy(near = event.peers)
        return next
            .joining { call ->
                // The answer does not come any more: it asks again over the next link.
                if (call.leg == null || call.leg.peer in event.peers) Step(next)
                else Step(next.with(call.copy(leg = null)), listOf(GroupCallEffect.Drop(call.leg)))
            }
            .then(::ask)
    }

    private fun answered(state: GroupCallState, event: GroupCallEvent.Answered): Step {
        val call = state.call?.takeIf { it.stage == GroupCallStage.Joining && it.leg == event.leg }
        val key = event.key
        if (call == null) return Step(state, listOfNotNull(key?.let(GroupCallEffect::Forget)))
        if (event.answer != CallAnswer.Accepted || key == null)
            return over(state, call, event.answer.outcome, event.now)
        return Step(
            state.with(call.copy(stage = GroupCallStage.Connecting)),
            listOf(
                GroupCallEffect.Cancel(GroupCallTimer.Find),
                GroupCallEffect.Keep(event.leg, key),
                GroupCallEffect.Open(call.speaker, call.muted, hosts = false),
                GroupCallEffect.Add(event.leg, place = null),
                GroupCallEffect.Start(GroupCallTimer.Connect, event.now + CallLimits.CONNECT_MS),
            ),
        )
    }

    private val CallAnswer.outcome: GroupCallOutcome
        get() =
            when (this) {
                CallAnswer.Full -> GroupCallOutcome.Full
                CallAnswer.Crowded -> GroupCallOutcome.Crowded
                CallAnswer.NoCall -> GroupCallOutcome.HostLeft
                else -> GroupCallOutcome.Cannot
            }

    private fun heard(state: GroupCallState, event: GroupCallEvent.Heard): Step = state.live { call ->
        if (call.leg != event.leg || call.stage != GroupCallStage.Connecting) return@live Step(state)
        Step(
            state.with(call.copy(stage = GroupCallStage.Talking(event.now))),
            listOf(GroupCallEffect.Cancel(GroupCallTimer.Connect)),
        )
    }

    // --- hosting a call ----------------------------------------------------------------------------------

    private fun offered(all: GroupCallState, event: GroupCallEvent.Offered): Step {
        val from = event.leg.peer
        val call = all.call?.takeIf { it.host == null && it.stage is GroupCallStage.Talking }
        if (!all.offers.hasRoom(from, event.now) || call?.legs?.containsValue(event.leg) == true)
            return Step(all.copy(offers = all.offers.refused()), listOf(GroupCallEffect.Forget(event.key)))
        val state = all.copy(offers = all.offers.taken(from, event.now))
        if (call?.callId != event.callId || from !in state.members) return refused(state, event, CallAnswer.NoCall)
        val place = call.placeFor(from) ?: return refused(state, event, CallAnswer.Full)
        if (call.crowded && place !in call.legs) return refused(state, event, CallAnswer.Crowded)
        val next = call.copy(legs = call.legs + (place to event.leg), people = call.people + (place to from))
        return Step(
            state.with(next),
            listOfNotNull(
                call.legs[place]?.let(GroupCallEffect::Drop),
                GroupCallEffect.Keep(event.leg, event.key),
                GroupCallEffect.Answer(event.leg, CallAnswer.Accepted),
                GroupCallEffect.Add(event.leg, place),
            ) + changed(next, event.now),
        )
    }

    private fun refused(state: GroupCallState, event: GroupCallEvent.Offered, answer: CallAnswer): Step =
        Step(state, listOf(GroupCallEffect.Forget(event.key), GroupCallEffect.Answer(event.leg, answer)))

    /** Who asks twice lost the first leg: they keep their place. Null: all are taken. */
    private fun OneGroupCall.placeFor(peer: PeerId): Int? =
        people.entries.firstOrNull { it.value == peer }?.key
            ?: (0 until CallLimits.GROUP_PEOPLE).firstOrNull { it !in people }

    /** Everybody hears who is in the call, those outside a little later. */
    private fun changed(call: OneGroupCall, now: Long): List<GroupCallEffect> =
        call.legs.values.map { GroupCallEffect.Places(it, call.people) } +
            GroupCallEffect.Start(GroupCallTimer.Word, now + CallLimits.GROUP_WORD_SOON_MS)

    /** Of a call that this phone hosts. */
    private fun without(state: GroupCallState, gone: Set<Int>, now: Long, reason: CallEnd?): Step = state.live { call ->
        val legs = gone.mapNotNull(call.legs::get)
        if (legs.isEmpty()) return@live Step(state)
        val next = call.copy(legs = call.legs - gone, people = call.people - gone)
        Step(
            state.with(next),
            legs.flatMap { leg ->
                listOfNotNull(reason?.let { GroupCallEffect.End(leg, it) }, GroupCallEffect.Drop(leg))
            } + changed(next, now),
        )
    }

    private fun say(call: OneGroupCall, self: PeerId, now: Long): List<GroupCallEffect> {
        val seconds = (now - call.startedMs) / 1_000
        // The host is the first of them.
        val people = call.people.entries.sortedBy { it.key }.map { it.value }
        return listOf(
            GroupCallEffect.Say(call.chatId, GroupCallWord(call.callId, self, seconds, people)),
            GroupCallEffect.Start(GroupCallTimer.Word, now + CallLimits.GROUP_WORD_MS),
        )
    }

    // --- both --------------------------------------------------------------------------------------------

    /** [lost]: not on purpose. [tells]: the other phone does not know it yet. */
    private fun ended(
        state: GroupCallState,
        leg: TalkLeg,
        now: Long,
        lost: Boolean,
        tells: Boolean = false,
    ): Step = state.live { call ->
        val place = call.legs.entries.firstOrNull { it.value == leg }?.key
        when {
            place != null -> without(state, setOf(place), now, CallEnd.Lost.takeIf { tells })
            call.leg != leg -> Step(state)
            else -> {
                val outcome = if (lost) GroupCallOutcome.HostGone else GroupCallOutcome.HostLeft
                val end = if (tells) listOf(GroupCallEffect.End(leg, CallEnd.Lost)) else emptyList()
                over(state, call, outcome, now, end)
            }
        }
    }

    private fun leave(
        state: GroupCallState,
        outcome: GroupCallOutcome,
        now: Long,
        reason: CallEnd = CallEnd.Ended,
    ): Step = state.live { call ->
        val self = self()
        val word =
            if (call.host != null || self == null) null
            else {
                val seconds = (now - call.startedMs) / 1_000
                GroupCallEffect.Say(call.chatId, GroupCallWord(call.callId, self, seconds, people = emptyList()))
            }
        // Before the links close.
        val ends = (call.legs.values + listOfNotNull(call.leg)).map { GroupCallEffect.End(it, reason) }
        over(state, call, outcome, now, ends + listOfNotNull(word))
    }

    /** Only [GroupCallOutcome.Left] goes from the screen by itself: the others say why, and what can be done. */
    private fun over(
        state: GroupCallState,
        call: OneGroupCall,
        outcome: GroupCallOutcome,
        now: Long,
        first: List<GroupCallEffect> = emptyList(),
    ): Step {
        val legs = call.legs.values + listOfNotNull(call.leg)
        val close = GroupCallEffect.Start(GroupCallTimer.Close, now + CallLimits.ENDED_MS)
        // The host said it here before the group hears it.
        val isOver = outcome == GroupCallOutcome.HostLeft && call.host != null
        val around = if (isOver) state.around.without(call.chatId, call.host) else state.around
        return Step(
            state
                .with(call.copy(stage = GroupCallStage.Over(outcome), legs = emptyMap(), leg = null))
                .copy(members = emptySet(), around = around),
            first +
                cancelled(GroupCallTimer.entries.filter { it.ofCall }) +
                legs.map(GroupCallEffect::Drop) +
                GroupCallEffect.Close +
                listOfNotNull(close.takeIf { outcome == GroupCallOutcome.Left }),
        )
    }

    private fun cancelled(timers: List<GroupCallTimer>) = timers.map(GroupCallEffect::Cancel)

    private fun members(state: GroupCallState, event: GroupCallEvent.Members): Step = state.live { call ->
        when {
            call.chatId != event.chatId -> Step(state)
            event.members == null -> leave(state, GroupCallOutcome.Left, event.now)
            call.host != null ->
                if (call.host in event.members) Step(state.copy(members = event.members))
                else leave(state, GroupCallOutcome.HostLeft, event.now)
            else -> {
                val gone = call.legs.filterValues { it.peer !in event.members }.keys
                without(state.copy(members = event.members), gone, event.now, CallEnd.Ended)
            }
        }
    }

    private fun blocked(all: GroupCallState, event: GroupCallEvent.Blocked): Step {
        val state = all.copy(around = all.around.keys.fold(all.around) { left, chat -> left.without(chat, event.peer) })
        return state.live { call ->
            if (call.host == event.peer) return@live leave(state, GroupCallOutcome.Left, event.now)
            without(state, call.legs.filterValues { it.peer == event.peer }.keys, event.now, CallEnd.Ended)
        }
    }

    private fun fired(state: GroupCallState, event: GroupCallEvent.Fired): Step {
        val call = state.call
        return when (event.timer) {
            GroupCallTimer.Forget -> forget(state, event.now)
            GroupCallTimer.Find -> state.joining { leave(state, GroupCallOutcome.TooFar, event.now) }
            GroupCallTimer.Ask -> ask(state)
            GroupCallTimer.Connect ->
                state.live {
                    if (it.stage != GroupCallStage.Connecting) Step(state)
                    else leave(state, GroupCallOutcome.TooFar, event.now, CallEnd.Lost)
                }
            GroupCallTimer.Word ->
                Step(
                    state,
                    self()?.let { me -> call?.takeIf { it.host == null }?.let { say(it, me, event.now) } }.orEmpty(),
                )
            GroupCallTimer.StillTalking,
            GroupCallTimer.NoReply -> state.live { longCall(state, it, event) }
            GroupCallTimer.Close ->
                if (call?.stage == GroupCallStage.Over(GroupCallOutcome.Left)) Step(state.copy(call = null))
                else Step(state)
        }
    }

    /** Asks whether somebody still talks, and ends the call when nobody says so. */
    private fun longCall(state: GroupCallState, call: OneGroupCall, event: GroupCallEvent.Fired): Step {
        val stage = call.stage as? GroupCallStage.Talking ?: return Step(state)
        if (event.timer == GroupCallTimer.NoReply) {
            return if (stage.asksToGoOn) leave(state, GroupCallOutcome.Left, event.now) else Step(state)
        }
        val answerBy = event.now + CallLimits.STILL_TALKING_ANSWER_MS
        return Step(
            state.with(call.copy(stage = stage.copy(asksToGoOn = true))),
            listOf(GroupCallEffect.Start(GroupCallTimer.NoReply, answerBy)),
        )
    }

    // --- calls of others ---------------------------------------------------------------------------------

    private fun heardOf(all: GroupCallState, event: GroupCallEvent.Word): Step {
        val word = event.word
        val known = all.around[event.chatId]?.get(word.host)
        if (word.people.isEmpty()) {
            if (known?.callId != word.callId) return Step(all)
            val state = all.copy(around = all.around.without(event.chatId, word.host))
            // While it still looks for the host.
            return state.joining { call ->
                if (call.callId == word.callId) over(state, call, GroupCallOutcome.HostLeft, event.now) else Step(state)
            }
        }
        val started = known?.takeIf { it.callId == word.callId }?.startedMs ?: (event.now - word.seconds * 1_000)
        val around = CallAround(word.callId, word.host, word.people, started, event.now)
        return Step(
                all.copy(
                    around = all.around + (event.chatId to all.around[event.chatId].orEmpty() + (word.host to around)),
                ),
            )
            .then { forget(it, event.now) }
    }

    /** Without the calls that are silent for too long. */
    private fun forget(state: GroupCallState, now: Long): Step {
        val around =
            state.around
                .mapValues { (_, calls) ->
                    calls.filterValues { now - it.heardMs < CallLimits.GROUP_WORD_KEPT_MS }
                }
                .filterValues { it.isNotEmpty() }
        val oldest = around.values.flatMap { it.values }.minOfOrNull { it.heardMs }
        return Step(
            state.copy(around = around),
            listOfNotNull(
                oldest?.let { GroupCallEffect.Start(GroupCallTimer.Forget, it + CallLimits.GROUP_WORD_KEPT_MS) },
            ),
        )
    }

    private fun Map<Long, Map<PeerId, CallAround>>.without(chatId: Long, host: PeerId) =
        (this + (chatId to this[chatId].orEmpty() - host)).filterValues { it.isNotEmpty() }

    private fun Step.then(next: (GroupCallState) -> Step): Step =
        next(state).let { Step(it.state, effects + it.effects) }

    private fun GroupCallState.with(call: OneGroupCall) = copy(call = call)

    /** For a call that is not over. */
    private inline fun GroupCallState.live(step: (OneGroupCall) -> Step): Step =
        call?.takeIf { it.stage !is GroupCallStage.Over }?.let(step) ?: Step(this)

    private inline fun GroupCallState.joining(step: (OneGroupCall) -> Step): Step =
        call?.takeIf { it.stage == GroupCallStage.Joining }?.let(step) ?: Step(this)
}

internal val GroupCallState.isBusy: Boolean
    get() = call != null && call.stage !is GroupCallStage.Over

/** When two people started one each, the first: everybody joins the same. */
internal fun GroupCallState.goingOn(chatId: Long): CallAround? =
    around[chatId]?.values?.minWithOrNull(compareBy(CallAround::startedMs, CallAround::callId))
