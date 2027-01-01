package com.yet1other.bit.messaging.call.group

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.domain.call.group.GroupCallOutcome
import com.yet1other.bit.domain.call.group.GroupCallStage
import com.yet1other.bit.messaging.call.OfferShares
import com.yet1other.bit.messaging.call.TalkKey
import com.yet1other.bit.messaging.call.TalkLeg
import com.yet1other.bit.messaging.group.model.GroupCallWord
import com.yet1other.bit.messaging.inner.CallAnswer
import com.yet1other.bit.messaging.inner.CallEnd
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GroupCallReducerTest {
    private val me = PeerId(100)
    private val anna = PeerId(1)
    private val sam = PeerId(2)
    private val everybody = (1L..8L).map(::PeerId)

    private inner class Phone(near: Set<PeerId> = setOf(anna, sam)) {
        var isElsewhere = false
        private var talks = 1_000L
        private val reducer = GroupCallReducer({ me }, newTalk = { ++talks }, elsewhere = { isElsewhere })
        var state = GroupCallState(near = near)
        private val effects = mutableListOf<GroupCallEffect>()
        var now = 10_000L

        val call
            get() = state.call

        val stage
            get() = call?.stage

        val outcome
            get() = (stage as? GroupCallStage.Over)?.outcome

        fun on(event: GroupCallEvent) {
            val next = reducer.reduce(state, event)
            state = next.state
            effects += next.effects
        }

        fun done(): List<GroupCallEffect> = effects.toList().also { effects.clear() }

        fun fired(timer: GroupCallTimer) = on(GroupCallEvent.Fired(timer, now))

        fun start() {
            on(GroupCallEvent.Start(CHAT, CALL, everybody.toSet(), speaker = true, now))
        }

        fun offered(peer: PeerId, talk: Long = 50 + peer.value, call: Long = CALL, key: TalkKey = key()) =
            TalkLeg(peer, talk).also { on(GroupCallEvent.Offered(it, call, key, now)) }

        fun word(host: PeerId, other: PeerId? = null, call: Long = CALL, seconds: Long = 0) =
            on(GroupCallEvent.Word(CHAT, GroupCallWord(call, host, seconds, listOfNotNull(host, other)), now))

        fun wordOfTheEnd(host: PeerId) =
            on(GroupCallEvent.Word(CHAT, GroupCallWord(CALL, host, seconds = 5, people = emptyList()), now))

        fun join() = on(GroupCallEvent.Join(CHAT, everybody.toSet(), speaker = true, now))

        fun answered(answer: CallAnswer, leg: TalkLeg = call!!.leg!!) {
            val key = key().takeIf { answer == CallAnswer.Accepted }
            on(GroupCallEvent.Answered(leg, answer, key, now))
        }

        /** In the call of [host]. */
        fun talking(host: PeerId = anna): TalkLeg {
            word(host)
            join()
            val leg = call!!.leg!!
            answered(CallAnswer.Accepted)
            on(GroupCallEvent.Heard(leg, now))
            done()
            return leg
        }
    }

    private fun key() = TalkKey(ByteArray(32) { 1 })

    private inline fun <reified T : GroupCallEffect> List<GroupCallEffect>.only(): T = filterIsInstance<T>().single()

    private inline fun <reified T : GroupCallEffect> List<GroupCallEffect>.none() = filterIsInstance<T>().isEmpty()

    // --- hosting -----------------------------------------------------------------------------------------

    @Test
    fun whoStartsACallHostsItAndTellsTheGroup() {
        val p = Phone()
        p.start()
        assertEquals(GroupCallStage.Talking(p.now), p.stage)
        assertNull(p.call?.host)
        assertEquals(mapOf(0 to me), p.call?.people)
        val effects = p.done()
        assertTrue(effects.only<GroupCallEffect.Open>().hosts)
        assertEquals(GroupCallEffect.Say(CHAT, GroupCallWord(CALL, me, 0, listOf(me))), effects.only())
    }

    @Test
    fun whoeverAsksGetsAPlaceAndEverybodyHearsOfIt() {
        val p = Phone()
        p.start()
        val first = p.offered(anna)
        p.done()
        val second = p.offered(sam)
        val effects = p.done()
        assertEquals(mapOf(0 to me, 1 to anna, 2 to sam), p.call?.people)
        assertEquals(GroupCallEffect.Answer(second, CallAnswer.Accepted), effects.only())
        assertEquals(GroupCallEffect.Add(second, place = 2), effects.only())
        assertEquals(listOf(first, second), effects.filterIsInstance<GroupCallEffect.Places>().map { it.leg })

        p.now += 5_000
        p.fired(GroupCallTimer.Word)
        val said = p.done().only<GroupCallEffect.Say>().word
        assertEquals(GroupCallWord(CALL, me, seconds = 5, listOf(me, anna, sam)), said)
    }

    @Test
    fun theSeventhPersonIsTold() {
        val p = Phone()
        p.start()
        everybody.take(5).forEach { p.offered(it) }
        assertEquals(CallLimits.GROUP_PEOPLE, p.call?.people?.size)
        p.done()
        val key = key()
        val seventh = p.offered(everybody[5], key = key)
        val effects = p.done()
        assertEquals(GroupCallEffect.Answer(seventh, CallAnswer.Full), effects.only())
        assertEquals(key, effects.only<GroupCallEffect.Forget>().key)

        // A place gets free.
        p.on(GroupCallEvent.Ended(TalkLeg(sam, 52), CallEnd.Ended, p.now))
        p.done()
        p.offered(everybody[6])
        assertEquals(everybody[6], p.call?.people?.get(2))
    }

    @Test
    fun onlyMembersOfTheGroupJoinAndOnlyThisCall() {
        val p = Phone()
        p.start()
        p.done()
        val stranger = p.offered(PeerId(77))
        assertEquals(GroupCallEffect.Answer(stranger, CallAnswer.NoCall), p.done().only())
        val late = p.offered(anna, call = 9)
        assertEquals(GroupCallEffect.Answer(late, CallAnswer.NoCall), p.done().only())
        assertEquals(1, p.call?.people?.size)
    }

    @Test
    fun withNoRoomInTheLinksNobodyElseComesIn() {
        val p = Phone()
        p.start()
        p.offered(anna)
        p.on(GroupCallEvent.Crowded(true))
        p.done()
        val leg = p.offered(sam)
        assertEquals(GroupCallEffect.Answer(leg, CallAnswer.Crowded), p.done().only())
        // Who lost the sound comes back.
        val again = p.offered(anna, talk = 99)
        assertEquals(GroupCallEffect.Answer(again, CallAnswer.Accepted), p.done().only())
        p.on(GroupCallEvent.Crowded(false))
        p.offered(sam, talk = 98)
        assertEquals(3, p.call?.people?.size)
    }

    @Test
    fun whoAsksAgainKeepsTheirPlaceWithANewLeg() {
        val p = Phone()
        p.start()
        val first = p.offered(anna)
        p.done()
        val second = p.offered(anna, talk = 99)
        val effects = p.done()
        assertEquals(mapOf(1 to second), p.call?.legs)
        assertEquals(GroupCallEffect.Drop(first), effects.only())
        // What is still said of the first one changes nothing.
        p.on(GroupCallEvent.Ended(first, CallEnd.Ended, p.now))
        assertEquals(2, p.call?.people?.size)
    }

    @Test
    fun offersOverTheShareOfANeighborGetNoAnswer() {
        val p = Phone()
        p.start()
        repeat(OfferShares.MAX_OFFERS) { p.offered(anna, talk = 200L + it) }
        p.done()
        p.offered(anna, talk = 300)
        assertTrue(p.done().none<GroupCallEffect.Answer>())
        assertEquals(1, p.state.offers.limited)
        p.offered(sam)
        assertEquals(CallAnswer.Accepted, p.done().only<GroupCallEffect.Answer>().answer)
    }

    @Test
    fun somebodyWhoseSoundIsGoneLeavesTheCallForTheOthers() {
        val p = Phone()
        p.start()
        val gone = p.offered(anna)
        val stays = p.offered(sam)
        p.done()
        p.on(GroupCallEvent.Lost(gone, p.now))
        val effects = p.done()
        assertEquals(mapOf(0 to me, 2 to sam), p.call?.people)
        assertEquals(GroupCallEffect.End(gone, CallEnd.Lost), effects.only())
        assertEquals(GroupCallEffect.Places(stays, mapOf(0 to me, 2 to sam)), effects.only())
        assertIs<GroupCallStage.Talking>(p.stage)
    }

    @Test
    fun whenTheHostLeavesItEndsForEverybody() {
        val p = Phone()
        p.start()
        val legs = listOf(p.offered(anna), p.offered(sam))
        p.done()
        p.now += 61_000
        p.on(GroupCallEvent.Leave(p.now))
        val effects = p.done()
        assertEquals(GroupCallOutcome.Left, p.outcome)
        assertEquals(
            legs.map { GroupCallEffect.End(it, CallEnd.Ended) },
            effects.filterIsInstance<GroupCallEffect.End>(),
        )
        assertEquals(legs, effects.filterIsInstance<GroupCallEffect.Drop>().map { it.leg })
        assertEquals(
            GroupCallWord(CALL, me, seconds = 61, people = emptyList()),
            effects.only<GroupCallEffect.Say>().word,
        )
        assertEquals(GroupCallEffect.Close, effects.only())
        // Nothing is said of it later.
        assertTrue(GroupCallEffect.Cancel(GroupCallTimer.Word) in effects)
        p.fired(GroupCallTimer.Close)
        assertNull(p.call)
    }

    @Test
    fun whoIsRemovedOrBlockedLosesTheLeg() {
        val p = Phone()
        p.start()
        val first = p.offered(anna)
        val second = p.offered(sam)
        p.done()
        p.on(GroupCallEvent.Members(CHAT, everybody.toSet() - anna, p.now))
        assertEquals(GroupCallEffect.End(first, CallEnd.Ended), p.done().only())
        p.on(GroupCallEvent.Blocked(sam, p.now))
        assertEquals(GroupCallEffect.End(second, CallEnd.Ended), p.done().only())
        assertEquals(mapOf(0 to me), p.call?.people)
        val again = p.offered(anna, talk = 99)
        assertEquals(GroupCallEffect.Answer(again, CallAnswer.NoCall), p.done().only())
    }

    @Test
    fun afterAnHourOnlyTheHostIsAsked() {
        val p = Phone()
        p.start()
        assertEquals(
            p.now + CallLimits.STILL_TALKING_MS,
            p.done().filterIsInstance<GroupCallEffect.Start>().single { it.timer == GroupCallTimer.StillTalking }.atMs,
        )
        p.fired(GroupCallTimer.StillTalking)
        assertTrue(assertIs<GroupCallStage.Talking>(p.stage).asksToGoOn)
        p.on(GroupCallEvent.GoOn(p.now))
        assertFalse(assertIs<GroupCallStage.Talking>(p.stage).asksToGoOn)
        p.fired(GroupCallTimer.NoReply)
        assertIs<GroupCallStage.Talking>(p.stage, "a late timer changes nothing")
        p.fired(GroupCallTimer.StillTalking)
        p.fired(GroupCallTimer.NoReply)
        assertEquals(GroupCallOutcome.Left, p.outcome)

        val guest = Phone()
        guest.word(anna)
        guest.join()
        assertTrue(
            guest.done().filterIsInstance<GroupCallEffect.Start>().none { it.timer == GroupCallTimer.StillTalking },
        )
    }

    @Test
    fun withNoMicrophoneTheCallDoesNotGoOn() {
        val p = Phone()
        p.start()
        p.on(GroupCallEvent.NoSound(p.now))
        assertEquals(GroupCallOutcome.Cannot, p.outcome)
        p.on(GroupCallEvent.Dismiss(p.call!!.id))
        assertNull(p.call)
        p.start()
        p.on(GroupCallEvent.SoundTaken(p.now))
        assertEquals(GroupCallOutcome.Taken, p.outcome)
    }

    // --- joining -----------------------------------------------------------------------------------------

    @Test
    fun joiningAsksTheHostAndOpensTheMicrophoneAfterTheAnswer() {
        val p = Phone()
        p.word(anna, sam, seconds = 30)
        p.join()
        assertEquals(GroupCallStage.Joining, p.stage)
        val effects = p.done()
        val leg = effects.only<GroupCallEffect.Offer>().leg
        assertEquals(anna, leg.peer)
        assertTrue(effects.none<GroupCallEffect.Open>())

        p.answered(CallAnswer.Accepted)
        assertEquals(GroupCallStage.Connecting, p.stage)
        p.done().let {
            assertFalse(it.only<GroupCallEffect.Open>().hosts)
            assertEquals(GroupCallEffect.Add(leg, place = null), it.only())
        }
        p.on(GroupCallEvent.Placed(leg, mapOf(0 to anna, 1 to sam, 2 to me)))
        p.on(GroupCallEvent.Heard(leg, p.now))
        assertIs<GroupCallStage.Talking>(p.stage)
        assertEquals(setOf(0, 1, 2), p.call?.people?.keys)
    }

    @Test
    fun itLooksForTheHostForAWhile() {
        val p = Phone(near = emptySet())
        p.word(anna)
        p.join()
        assertTrue(p.done().none<GroupCallEffect.Offer>())
        p.on(GroupCallEvent.Near(setOf(sam), p.now))
        assertTrue(p.done().none<GroupCallEffect.Offer>())
        p.on(GroupCallEvent.Near(setOf(sam, anna), p.now))
        val first = p.done().only<GroupCallEffect.Offer>().leg

        // The link breaks before the answer: it asks again over the next one.
        p.on(GroupCallEvent.Near(setOf(sam), p.now))
        assertEquals(GroupCallEffect.Drop(first), p.done().only())
        p.on(GroupCallEvent.Near(setOf(anna), p.now))
        val second = p.done().only<GroupCallEffect.Offer>().leg
        assertFalse(first == second, "each offer has its own id")

        // The offer does not go.
        p.on(GroupCallEvent.NotOffered(second, p.now))
        assertTrue(p.done().none<GroupCallEffect.Offer>())
        p.fired(GroupCallTimer.Ask)
        assertNotNull(p.done().only<GroupCallEffect.Offer>())

        p.fired(GroupCallTimer.Find)
        assertEquals(GroupCallOutcome.TooFar, p.outcome)
        assertTrue(p.done().none<GroupCallEffect.Say>(), "only the host speaks of the call")
        p.join()
        assertEquals(GroupCallStage.Joining, p.stage, "try again")
    }

    @Test
    fun theHostSaysNo() {
        for ((answer, outcome) in
            listOf(
                CallAnswer.Full to GroupCallOutcome.Full,
                CallAnswer.Crowded to GroupCallOutcome.Crowded,
                CallAnswer.NoCall to GroupCallOutcome.HostLeft,
                CallAnswer.Cannot to GroupCallOutcome.Cannot,
            )) {
            val p = Phone()
            p.word(anna)
            p.join()
            p.answered(answer)
            assertEquals(outcome, p.outcome)
            assertTrue(p.done().none<GroupCallEffect.Open>())
            assertEquals(answer == CallAnswer.NoCall, p.state.goingOn(CHAT) == null)
        }
    }

    @Test
    fun anAnswerNobodyWaitsForLeavesNoKey() {
        val p = Phone()
        p.on(GroupCallEvent.Answered(TalkLeg(anna, 5), CallAnswer.Accepted, key(), p.now))
        assertNotNull(p.done().only<GroupCallEffect.Forget>())
    }

    @Test
    fun theCallEndsWithItsHost() {
        val left = Phone()
        val leg = left.talking()
        left.on(GroupCallEvent.Ended(leg, CallEnd.Ended, left.now))
        assertEquals(GroupCallOutcome.HostLeft, left.outcome)
        assertNull(left.state.goingOn(CHAT))
        assertTrue(left.done().none<GroupCallEffect.End>())

        val gone = Phone()
        val lost = gone.talking()
        gone.on(GroupCallEvent.Weak(lost, on = true))
        assertTrue(assertIs<GroupCallStage.Talking>(gone.stage).weak)
        gone.on(GroupCallEvent.Lost(lost, gone.now))
        assertEquals(GroupCallOutcome.HostGone, gone.outcome)
        gone.fired(GroupCallTimer.Close)
        assertNotNull(gone.call, "it says why until it is closed")
    }

    @Test
    fun aGuestLeavesAlone() {
        val p = Phone()
        val leg = p.talking()
        p.on(GroupCallEvent.Leave(p.now))
        val effects = p.done()
        assertEquals(GroupCallEffect.End(leg, CallEnd.Ended), effects.only())
        assertTrue(effects.none<GroupCallEffect.Say>())
        assertNotNull(p.state.goingOn(CHAT), "it goes on for the others")
    }

    @Test
    fun outOfTheGroupIsOutOfTheCall() {
        val p = Phone()
        p.talking()
        p.on(GroupCallEvent.Members(CHAT + 1, null, p.now))
        assertIs<GroupCallStage.Talking>(p.stage)
        p.on(GroupCallEvent.Members(CHAT, null, p.now))
        assertEquals(GroupCallOutcome.Left, p.outcome)
    }

    @Test
    fun oneCallAtATime() {
        val p = Phone()
        p.isElsewhere = true
        p.start()
        assertNull(p.call)
        p.word(anna)
        p.join()
        assertNull(p.call)
        p.isElsewhere = false
        p.join()
        val call = p.call
        p.start()
        assertEquals(call, p.call)
    }

    @Test
    fun theEndOfTheMeshEndsTheCallAndLeavesNothing() {
        val p = Phone()
        p.start()
        val leg = p.offered(anna)
        p.word(sam, call = 9)
        p.done()
        p.on(GroupCallEvent.MeshOff(p.now))
        val effects = p.done()
        assertNull(p.call)
        assertNull(p.state.goingOn(CHAT))
        assertEquals(GroupCallEffect.End(leg, CallEnd.AppLeft), effects.only())
        assertEquals(GroupCallEffect.Close, effects.only())
    }

    // --- the calls of others -----------------------------------------------------------------------------

    @Test
    fun aCallIsThereUntilItsHostSaysItIsOverOrNothing() {
        val p = Phone()
        p.word(anna, sam, seconds = 10)
        assertEquals(p.now - 10_000, p.state.goingOn(CHAT)?.startedMs)
        assertEquals(listOf(anna, sam), p.state.goingOn(CHAT)?.people)
        p.now += CallLimits.GROUP_WORD_MS
        p.word(anna, seconds = 31)
        assertEquals(0, p.state.goingOn(CHAT)?.startedMs, "its clock does not jump")
        p.wordOfTheEnd(sam)
        assertNotNull(p.state.goingOn(CHAT), "only its host ends it")
        p.wordOfTheEnd(anna)
        assertNull(p.state.goingOn(CHAT))

        p.word(anna)
        assertEquals(
            p.now + CallLimits.GROUP_WORD_KEPT_MS,
            p.done().last { it is GroupCallEffect.Start }.let { it as GroupCallEffect.Start }.atMs,
        )
        p.now += CallLimits.GROUP_WORD_KEPT_MS
        p.fired(GroupCallTimer.Forget)
        assertNull(p.state.goingOn(CHAT))
    }

    @Test
    fun ofTwoCallsInAGroupTheFirstIsTheOneToJoin() {
        val p = Phone()
        p.word(anna, call = 20, seconds = 3)
        p.word(sam, call = 10, seconds = 8)
        assertEquals(sam, p.state.goingOn(CHAT)?.host)
        p.on(GroupCallEvent.Blocked(sam, p.now))
        assertEquals(anna, p.state.goingOn(CHAT)?.host)
    }

    @Test
    fun aCallThatIsOverWhileThisPhoneLooksForItsHost() {
        val p = Phone(near = emptySet())
        p.word(anna)
        p.join()
        p.wordOfTheEnd(anna)
        assertEquals(GroupCallOutcome.HostLeft, p.outcome)
    }

    private companion object {
        const val CHAT = 4L
        const val CALL = 40L
    }
}
