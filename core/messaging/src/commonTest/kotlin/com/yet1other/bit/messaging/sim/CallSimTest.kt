package com.yet1other.bit.messaging.sim

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.domain.call.CallSupport
import com.yet1other.bit.messaging.call.sound.FakeCallAudio
import com.yet1other.bit.testing.SimAir
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** Private calls (ADR-065 §1) over the real stack on the simulated air. */
@OptIn(ExperimentalCoroutinesApi::class)
class CallSimTest {
    private class Phone(val node: SimNode, val audio: FakeCallAudio) {
        val calls
            get() = node.runtime.calls

        val stage
            get() = calls.call.value?.stage

        suspend fun lines() = node.callLines()
    }

    private class Two(val air: SimAir, val a: Phone, val b: Phone) {
        fun inReach(on: Boolean) = air.setInRange(a.node.name, b.node.name, on)
    }

    private fun TestScope.phone(name: String, air: SimAir, seed: Long, voice: Short): Phone {
        val audio = FakeCallAudio(voice)
        return Phone(SimNode(name, air, this, seed, callAudio = audio), audio)
    }

    private suspend fun TestScope.near(a: Phone, b: Phone) =
        awaitUntil("both can call", maxMs = 120_000) {
            a.calls.near.value[b.node.self] == true && b.calls.near.value[a.node.self] == true
        }

    private suspend fun TestScope.two(seed: Long): Two {
        val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
        val a = phone("A", air, seed * 31 + 1, VOICE_A).also { it.node.start() }
        val b = phone("B", air, seed * 31 + 2, VOICE_B).also { it.node.start() }
        near(a, b)
        return Two(air, a, b)
    }

    private suspend fun TestScope.rings(phone: Phone) =
        awaitUntil("it rings at ${phone.node.name}", maxMs = 5_000) { phone.stage == CallStage.Incoming }

    private suspend fun TestScope.talk(p: Two) {
        assertTrue(p.a.calls.call(p.b.node.self))
        rings(p.b)
        p.b.calls.accept()
        talking(p)
    }

    private suspend fun TestScope.talking(p: Two) =
        awaitUntil("both are in the call", maxMs = 5_000) {
            p.a.stage is CallStage.Talking && p.b.stage is CallStage.Talking
        }

    private suspend fun TestScope.over(phone: Phone, outcome: CallOutcome, maxMs: Long = 5_000) =
        awaitUntil("${phone.node.name} ends with $outcome", maxMs) {
            (phone.stage as? CallStage.Over)?.outcome == outcome
        }

    /** Nothing of a call is left: no microphone, no codec. */
    private fun TestScope.assertSilent(vararg phones: Phone) {
        runCurrent()
        for (phone in phones) assertEquals(0, phone.audio.open, "${phone.node.name} let go of its sound")
    }

    @Test
    fun twoPeopleTalkAndHangUp() =
        runTest(timeout = 10.minutes) {
            val p = two(1_101)
            assertEquals(CallSupport.Yes, p.a.calls.support.value)
            assertTrue(p.a.calls.call(p.b.node.self))
            rings(p.b)
            assertEquals(0, p.a.audio.lines + p.b.audio.lines, "no microphone before the answer")
            p.b.calls.accept()
            talking(p)
            advanceTimeBy(20_000)
            assertEquals(VOICE_B, p.a.audio.played.last())
            assertEquals(VOICE_A, p.b.audio.played.last())
            assertFalse(assertIs<CallStage.Talking>(p.a.stage).weak)

            p.a.calls.hangUp()
            over(p.b, CallOutcome.Ended)
            assertSilent(p.a, p.b)
            assertEquals(listOf("CALL_OUT ENDED 20"), p.a.lines())
            assertEquals(listOf("CALL_IN ENDED 20"), p.b.lines())
            advanceTimeBy(CallLimits.ENDED_MS + 100)
            assertNull(p.a.stage)
            assertNull(p.b.stage)
        }

    @Test
    fun aTextGoesThroughDuringACall() =
        runTest(timeout = 10.minutes) {
            val p = two(1_102)
            val chat = p.a.node.chatWith(p.b.node)
            talk(p)
            val id = p.a.node.send(chat, "here")
            awaitUntil("the text is there", maxMs = 10_000) { p.a.node.status(id) == "DELIVERED" }
            assertIs<CallStage.Talking>(p.a.stage)
            advanceTimeBy(2_000)
            assertEquals(VOICE_A, p.b.audio.played.last())
        }

    @Test
    fun theOtherPhoneDeclinesOrDoesNotAnswer() =
        runTest(timeout = 10.minutes) {
            val p = two(1_103)
            p.a.calls.call(p.b.node.self)
            rings(p.b)
            p.b.calls.hangUp()
            over(p.a, CallOutcome.Declined)
            p.a.calls.dismiss(p.a.calls.call.value!!.id)
            awaitUntil("nothing is on the screen", maxMs = 1_000) { p.a.stage == null }

            p.a.calls.call(p.b.node.self)
            rings(p.b)
            over(p.a, CallOutcome.NoAnswer, maxMs = CallLimits.RING_MS + 1_000)
            awaitUntil("it rings no more", maxMs = 2_000) { p.b.stage == null }
            assertEquals(listOf("CALL_OUT DECLINED 0", "CALL_OUT NO_ANSWER 0"), p.a.lines())
            assertEquals(listOf("CALL_IN DECLINED 0", "CALL_IN NO_ANSWER 0"), p.b.lines())
            assertEquals(0, p.a.audio.lines + p.b.audio.lines)
        }

    @Test
    fun theyCallEachOtherAtTheSameMoment() =
        runTest(timeout = 10.minutes) {
            val p = two(1_104)
            assertTrue(p.a.calls.call(p.b.node.self))
            assertTrue(p.b.calls.call(p.a.node.self))
            talking(p)
            advanceTimeBy(3_000)
            assertEquals(VOICE_B, p.a.audio.played.last())
            assertEquals(VOICE_A, p.b.audio.played.last())
            p.b.calls.hangUp()
            over(p.a, CallOutcome.Ended)
            assertEquals(1, p.a.lines().size)
            assertEquals(1, p.b.lines().size)
            assertSilent(p.a, p.b)
        }

    @Test
    fun aThirdPersonHearsBusy() =
        runTest(timeout = 10.minutes) {
            val p = two(1_105)
            val c = phone("C", p.air, 77, voice = 9_000).also { it.node.start() }
            near(c, p.b)
            talk(p)
            assertTrue(c.calls.call(p.b.node.self))
            over(c, CallOutcome.Busy)
            assertIs<CallStage.Talking>(p.b.stage)
            assertEquals(listOf("CALL_IN NO_ANSWER 0"), p.b.lines(), "the call that goes on has no line yet")
            assertEquals(0, c.audio.lines)
        }

    @Test
    fun outOfReachItIsWeakAndThenEnds() =
        runTest(timeout = 10.minutes) {
            val p = two(1_106)
            talk(p)
            advanceTimeBy(5_000)
            p.inReach(false)
            awaitUntil("it is weak", maxMs = CallLimits.WEAK_MS + 1_000) {
                (p.a.stage as? CallStage.Talking)?.weak == true
            }
            over(p.a, CallOutcome.Lost, maxMs = CallLimits.LOST_MS + 1_000)
            over(p.b, CallOutcome.Lost, maxMs = CallLimits.LOST_MS + 1_000)
            assertSilent(p.a, p.b)
        }

    @Test
    fun theStopOfTheMeshEndsTheCallFirst() =
        runTest(timeout = 10.minutes) {
            val p = two(1_107)
            talk(p)
            p.a.node.runtime.stop()
            assertNull(p.a.stage)
            assertSilent(p.a)
            over(p.b, CallOutcome.Ended, maxMs = 1_000)
        }

    @Test
    fun aBlockedPersonDoesNotRing() =
        runTest(timeout = 10.minutes) {
            val p = two(1_108)
            assertTrue(p.b.node.runtime.block(p.a.node.self))
            runCurrent()
            assertFalse(p.b.calls.call(p.a.node.self))
            p.a.calls.call(p.b.node.self)
            advanceTimeBy(10_000)
            assertNull(p.b.stage)
            assertEquals(emptyList(), p.b.lines())
        }

    @Test
    fun aPhoneWithoutCallsIsSeenAndNotCalled() =
        runTest(timeout = 10.minutes) {
            val air = SimAir(backgroundScope, 1_109) { testScheduler.currentTime }
            val a = phone("A", air, 1, VOICE_A).also { it.node.start() }
            val off = SimNode("B", air, this, 2).also { it.start() }
            val noCodec = phone("C", air, 3, VOICE_B)
            noCodec.audio.hasEncoder = false
            noCodec.node.start()
            awaitUntil("A sees both", maxMs = 120_000) { a.calls.near.value.size == 2 }
            assertEquals(mapOf(off.self to false, noCodec.node.self to false), a.calls.near.value)
            assertFalse(a.calls.call(off.self))
            assertEquals(CallSupport.Off, off.runtime.calls.support.value)
            assertEquals(CallSupport.No, noCodec.calls.support.value)
        }

    private companion object {
        const val VOICE_A: Short = 3_000
        const val VOICE_B: Short = 5_000
    }
}
