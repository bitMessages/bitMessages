package com.yet1other.bit.messaging.call

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.messaging.inner.CallAnswer
import com.yet1other.bit.messaging.inner.CallEnd
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CallReducerTest {
    private val me = PeerId(5)
    private val low = PeerId(3)
    private val high = PeerId(7)

    /** One phone: its state, what it did since the last [done], and the clock. */
    private inner class Phone {
        var isElsewhere = false
        private val reducer = CallReducer({ me }, elsewhere = { isElsewhere })
        var state = CallsState(near = setOf(low, high))
        private val effects = mutableListOf<CallEffect>()
        var now = 1_000L

        val stage
            get() = state.call?.stage

        fun on(event: CallEvent) {
            val next = reducer.reduce(state, event)
            state = next.state
            effects += next.effects
        }

        fun done(): List<CallEffect> = effects.toList().also { effects.clear() }

        fun call(peer: PeerId, id: Long = 1) = TalkLeg(peer, id).also { on(CallEvent.Call(it, speaker = true, now)) }

        fun offered(peer: PeerId, id: Long = 2, key: TalkKey = key()) =
            TalkLeg(peer, id).also { on(CallEvent.Offered(it, key, speaker = true, now)) }

        fun talking(peer: PeerId = high): TalkLeg {
            val leg = offered(peer)
            on(CallEvent.Accept(now))
            on(CallEvent.Heard(leg, now))
            done()
            return leg
        }

        fun fired(timer: CallTimer) = on(CallEvent.Fired(timer, now))
    }

    private fun key() = TalkKey(ByteArray(32) { 1 })

    private inline fun <reified T : CallEffect> List<CallEffect>.only(): T = filterIsInstance<T>().single()

    private inline fun <reified T : CallEffect> List<CallEffect>.none() = filterIsInstance<T>().isEmpty()

    @Test
    fun theMicrophoneIsNotTouchedBeforeTheAnswer() {
        val p = Phone()
        val leg = p.call(high)
        assertEquals(CallStage.Calling, p.stage)
        assertTrue(p.done().none<CallEffect.Open>())

        p.on(CallEvent.Answered(leg, CallAnswer.Accepted, key(), p.now))

        assertEquals(CallStage.Connecting, p.stage)
        assertEquals(CallEffect.Open(leg, speaker = true, muted = false), p.done().only())
        p.on(CallEvent.Heard(leg, now = 2_000))
        assertEquals(CallStage.Talking(sinceMs = 2_000), p.stage)
    }

    @Test
    fun anIncomingCallOpensTheMicrophoneOnlyWhenItIsAccepted() {
        val p = Phone()
        val leg = p.offered(high)
        assertEquals(CallStage.Incoming, p.stage)
        assertTrue(p.done().none<CallEffect.Open>())

        p.on(CallEvent.Accept(p.now))

        val effects = p.done()
        assertEquals(CallEffect.Answer(leg, CallAnswer.Accepted), effects.only())
        assertEquals(leg, effects.only<CallEffect.Open>().leg)
    }

    @Test
    fun ofTwoOffersThatCrossTheOneFromTheLowerPeerCounts() {
        val lower = Phone()
        val mine = lower.call(high, id = 1)
        lower.done()
        val late = key()
        lower.offered(high, id = 2, late)
        assertEquals(mine, lower.state.call?.leg, "the other phone accepts mine")
        assertEquals(CallStage.Calling, lower.stage)
        assertEquals(late, lower.done().only<CallEffect.Forget>().key)

        val higher = Phone()
        val dropped = higher.call(low, id = 1)
        higher.done()
        val theirs = higher.offered(low, id = 2)
        assertEquals(theirs, higher.state.call?.leg)
        assertEquals(CallStage.Connecting, higher.stage)
        val effects = higher.done()
        assertEquals(CallEffect.Drop(dropped), effects.only())
        assertEquals(CallEffect.Answer(theirs, CallAnswer.Accepted), effects.only())
        assertTrue(effects.none<CallEffect.Write>(), "it is one call")
    }

    @Test
    fun whoeverCallsDuringACallHearsBusyAndLeavesALine() {
        val p = Phone()
        val leg = p.talking(high)
        val other = p.offered(low, id = 9)

        val effects = p.done()
        assertEquals(CallEffect.Answer(other, CallAnswer.Busy), effects.only())
        assertEquals(CallOutcome.NoAnswer, effects.only<CallEffect.Write>().outcome)
        assertEquals(low, effects.only<CallEffect.Write>().peer)
        assertEquals(leg, p.state.call?.leg, "the call goes on")
        assertIs<CallStage.Talking>(p.stage)
    }

    @Test
    fun theUserCannotCallDuringACall() {
        val p = Phone()
        val leg = p.talking(high)
        p.call(low)
        assertEquals(leg, p.state.call?.leg)
        assertTrue(p.done().isEmpty())
    }

    @Test
    fun anAnswerThatSaysNoShowsWhy() {
        val reasons =
            mapOf(
                CallAnswer.Declined to CallOutcome.Declined,
                CallAnswer.Busy to CallOutcome.Busy,
                CallAnswer.Cannot to CallOutcome.Cannot,
            )
        for ((answer, outcome) in reasons) {
            val p = Phone()
            val leg = p.call(high)
            p.on(CallEvent.Answered(leg, answer, key = null, p.now))
            assertEquals(CallStage.Over(outcome, seconds = 0), p.stage)
            val effects = p.done()
            assertEquals(outcome, effects.only<CallEffect.Write>().outcome)
            assertTrue(
                effects.filterIsInstance<CallEffect.Start>().none { it.timer == CallTimer.Close },
                "the user closes it",
            )
        }
    }

    @Test
    fun nobodyAnswersInThirtySeconds() {
        val p = Phone()
        val leg = p.call(high)
        assertEquals(CallEffect.Start(CallTimer.Ring, p.now + CallLimits.RING_MS), p.done().only())
        p.now += CallLimits.RING_MS
        p.fired(CallTimer.Ring)
        assertEquals(CallStage.Over(CallOutcome.NoAnswer, 0), p.stage)
        val effects = p.done()
        assertEquals(CallEffect.End(leg, CallEnd.Ended), effects.only())
        assertEquals(CallLimits.RING_MS, effects.only<CallEffect.Write>().agoMs)
    }

    @Test
    fun aCallThatRangHereForNothingLeavesOnlyALine() {
        val timeout =
            Phone().apply {
                offered(high)
                done()
                fired(CallTimer.Ring)
            }
        val gaveUp =
            Phone().apply {
                val leg = offered(high)
                done()
                on(CallEvent.Ended(leg, CallEnd.Ended, now))
            }
        for (p in listOf(timeout, gaveUp)) {
            assertNull(p.state.call)
            val line = p.done().only<CallEffect.Write>()
            assertEquals(CallOutcome.NoAnswer, line.outcome)
            assertFalse(line.outgoing)
        }
    }

    @Test
    fun decliningTellsTheOtherPhone() {
        val p = Phone()
        val leg = p.offered(high)
        p.done()
        p.on(CallEvent.HangUp(p.now))
        assertNull(p.state.call)
        val effects = p.done()
        assertEquals(CallEffect.Answer(leg, CallAnswer.Declined), effects.only())
        assertEquals(CallOutcome.Declined, effects.only<CallEffect.Write>().outcome)
    }

    @Test
    fun hangingUpZeroesTheKeysAndGivesTheMicrophoneBack() {
        val p = Phone()
        val leg = p.talking()
        p.now += 134_000
        p.on(CallEvent.HangUp(p.now))
        val effects = p.done()
        assertEquals(CallEffect.End(leg, CallEnd.Ended), effects.only())
        assertEquals(CallEffect.Drop(leg), effects.only())
        assertTrue(CallEffect.Close in effects)
        assertEquals(134, effects.only<CallEffect.Write>().seconds)
        assertEquals(CallStage.Over(CallOutcome.Ended, 134), p.stage)
        assertEquals(CallEffect.Start(CallTimer.Close, p.now + CallLimits.ENDED_MS), effects.only())
        p.fired(CallTimer.Close)
        assertNull(p.state.call)
    }

    @Test
    fun anAnswerToACallThatWasGivenUpOpensNothing() {
        val p = Phone()
        val leg = p.call(high)
        p.on(CallEvent.HangUp(p.now))
        assertNull(p.state.call)
        p.done()
        val late = key()
        p.on(CallEvent.Answered(leg, CallAnswer.Accepted, late, p.now))
        assertEquals(late, p.done().only<CallEffect.Forget>().key)
        assertNull(p.state.call)
    }

    @Test
    fun withoutSoundItIsWeakAndThenLost() {
        val p = Phone()
        val leg = p.talking()
        p.on(CallEvent.Weak(leg, on = true))
        assertTrue(assertIs<CallStage.Talking>(p.stage).weak)
        p.on(CallEvent.Weak(leg, on = false))
        assertFalse(assertIs<CallStage.Talking>(p.stage).weak)
        p.now += 20_000
        p.on(CallEvent.Lost(leg, p.now))
        assertEquals(CallStage.Over(CallOutcome.Lost, 20), p.stage)
        assertEquals(CallEffect.End(leg, CallEnd.Lost), p.done().only())
    }

    @Test
    fun aLinkThatIsReplacedEndsNothing() {
        val p = Phone()
        p.call(high)
        p.done()
        p.on(CallEvent.Near(setOf(low), p.now))
        assertEquals(CallEffect.Start(CallTimer.LinkGone, p.now + CallLimits.LOST_MS), p.done().single())
        p.on(CallEvent.Near(setOf(low, high), p.now))
        assertEquals(CallEffect.Cancel(CallTimer.LinkGone), p.done().single())
        assertEquals(CallStage.Calling, p.stage)
    }

    @Test
    fun afterAnHourTheAppAsksAndEndsTheCallWithoutAnAnswer() {
        val p = Phone()
        val leg = p.talking()
        p.now += CallLimits.STILL_TALKING_MS
        p.fired(CallTimer.StillTalking)
        assertTrue(assertIs<CallStage.Talking>(p.stage).asksToGoOn)
        assertEquals(CallEffect.Start(CallTimer.NoReply, p.now + CallLimits.STILL_TALKING_ANSWER_MS), p.done().only())

        p.on(CallEvent.GoOn(p.now))
        assertFalse(assertIs<CallStage.Talking>(p.stage).asksToGoOn)
        assertEquals(CallEffect.Start(CallTimer.StillTalking, p.now + CallLimits.STILL_TALKING_MS), p.done().only())

        p.fired(CallTimer.StillTalking)
        p.done()
        p.fired(CallTimer.NoReply)
        assertIs<CallStage.Over>(p.stage)
        assertEquals(CallEffect.End(leg, CallEnd.Ended), p.done().only())
    }

    @Test
    fun inACallOfAGroupItIsBusy() {
        val p = Phone()
        p.isElsewhere = true
        p.call(high)
        assertNull(p.state.call)
        val leg = p.offered(high)
        assertNull(p.state.call)
        val done = p.done()
        assertEquals(CallEffect.Answer(leg, CallAnswer.Busy), done.only())
        assertEquals(CallOutcome.NoAnswer, done.only<CallEffect.Write>().outcome)
    }

    @Test
    fun aNeighborRingsOnlySoOften() {
        val p = Phone()
        repeat(OfferShares.MAX_OFFERS) {
            p.offered(high, id = 10L + it)
            p.on(CallEvent.HangUp(p.now))
        }
        p.done()
        val flood = key()
        p.offered(high, id = 99, flood)
        assertNull(p.state.call)
        assertEquals(1, p.state.offers.limited)
        assertEquals(flood, p.done().only<CallEffect.Forget>().key)
        p.offered(low, id = 100)
        assertEquals(low, p.state.call?.leg?.peer, "only their own share is used up")
        p.on(CallEvent.HangUp(p.now))
        p.now += OfferShares.SHARE_MS
        p.offered(high, id = 101)
        assertEquals(CallStage.Incoming, p.stage)
    }

    @Test
    fun aNewOfferOfTheSamePeerEndsTheOldCall() {
        val p = Phone()
        val old = p.talking(high)
        val new = p.offered(high, id = 50)
        val effects = p.done()
        assertEquals(CallEffect.Drop(old), effects.only())
        assertEquals(CallOutcome.Lost, effects.only<CallEffect.Write>().outcome)
        assertEquals(new, p.state.call?.leg)
        assertEquals(CallStage.Incoming, p.stage)
        val start = effects.indexOfLast { it is CallEffect.Start && it.timer == CallTimer.Ring }
        assertTrue(start > effects.indexOfLast { it == CallEffect.Cancel(CallTimer.Ring) }, "the new one rings")
    }

    @Test
    fun blockingOrStoppingTheMeshEndsTheCallAtOnce() {
        for (event in listOf(CallEvent.Blocked(high, 1_000), CallEvent.MeshOff(1_000))) {
            val p = Phone()
            val leg = p.talking(high)
            p.on(event)
            assertNull(p.state.call)
            val effects = p.done()
            assertEquals(CallEffect.Drop(leg), effects.only())
            assertTrue(CallEffect.Close in effects)
        }
        val p = Phone()
        p.talking(high)
        p.on(CallEvent.Blocked(low, 1_000))
        assertIs<CallStage.Talking>(p.stage)
    }

    @Test
    fun whatBelongsToAnotherCallChangesNothing() {
        val p = Phone()
        p.talking(high)
        val before = p.state
        val stranger = TalkLeg(low, 2)
        val older = TalkLeg(high, 77)
        for (leg in listOf(stranger, older)) {
            p.on(CallEvent.Ended(leg, CallEnd.Ended, p.now))
            p.on(CallEvent.Lost(leg, p.now))
            p.on(CallEvent.Weak(leg, on = true))
            p.on(CallEvent.Answered(leg, CallAnswer.Declined, key = null, p.now))
        }
        p.on(CallEvent.Dismiss(before.call!!.id))
        assertEquals(before, p.state)
        assertTrue(p.done().isEmpty())
    }
}
