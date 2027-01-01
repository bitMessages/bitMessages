package com.yet1other.bit.messaging.sim

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.domain.call.live.LiveCallEnd
import com.yet1other.bit.domain.call.live.LiveCallSound
import com.yet1other.bit.messaging.call.model.LiveCallNow.Voice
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** The Live call (ADR-065 §4) over the real stack on the simulated air. */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveCallSimTest {
    private class Phone(val node: SimNode, val audio: FakeCallAudio) {
        val calls
            get() = node.runtime.liveCalls

        val voice
            get() = calls.call.value?.voice

        fun hears(other: Phone) = audio.played.lastOrNull() == other.audio.voice

        fun isToldOf(other: Phone) = (voice as? Voice.Theirs)?.peer == other.node.self
    }

    /** In a row: each has a link to the one before and the one after only. */
    private suspend fun TestScope.row(seed: Long, count: Int): List<Phone> {
        val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
        val phones =
            List(count) { n ->
                val audio = FakeCallAudio(voice = ((n + 1) * 1_000).toShort())
                Phone(SimNode("P$n", air, this, seed * 31 + n, callAudio = audio), audio)
            }
        for (a in 0 until count) for (b in a + 2 until count) air.setInRange("P$a", "P$b", false)
        phones.forEach { it.node.start() }
        awaitUntil("everybody has their links", maxMs = 2 * 60_000) {
            phones.zipWithNext().all { (one, next) ->
                next.node.self in one.node.runtime.nearby.value && one.node.self in next.node.runtime.nearby.value
            }
        }
        // The announces of the others come over the phones between.
        advanceTimeBy(60_000)
        return phones
    }

    private suspend fun TestScope.speak(phone: Phone, listeners: List<Phone>) {
        phone.calls.talk()
        awaitUntil("${phone.node.name} speaks", maxMs = 2_000) { phone.voice is Voice.Mine }
        awaitUntil("the others hear it", maxMs = 3_000) { listeners.all { it.isToldOf(phone) && it.hears(phone) } }
    }

    private fun TestScope.assertSilent(phones: List<Phone>) {
        runCurrent()
        for (phone in phones) assertEquals(0, phone.audio.open, "${phone.node.name} let go of its sound")
    }

    @Test
    fun whoListensHearsTheSpeakerOverAnotherPhoneThatDoesNot() =
        runTest(timeout = 10.minutes) {
            val (a, b, c) = row(3_101, 3)
            assertTrue(a.calls.open())
            assertTrue(c.calls.open())
            speak(a, listOf(c))
            assertEquals(a.node.self, b.calls.whoSpeaks.first(), "known to everybody")
            assertEquals(0, b.audio.lines, "but not heard by who does not listen")
            assertEquals(LiveCallSound.Good, assertIs<Voice.Theirs>(c.voice).sound)
            assertTrue(c.audio.onSpeaker, "loud at first")
            c.calls.speaker(false)
            runCurrent()
            assertFalse(c.audio.onSpeaker)
            assertEquals(false, c.calls.call.value?.speaker)
            a.calls.stop()
            awaitUntil("the floor is free", maxMs = 2_000) { c.voice is Voice.Nobody }
            advanceTimeBy(1_000)
            assertSilent(listOf(a, b, c))
            assertEquals(listOf(a.node.self), c.calls.call.value?.spokeBefore)
            speak(c, listOf(a))
            listOf(a, c).forEach { it.calls.leave() }
            runCurrent()
            assertSilent(listOf(a, b, c))
            assertNull(a.calls.call.value)
        }

    @Test
    fun ofTwoWhoBeginTogetherOneIsHeardByAll() =
        runTest(timeout = 10.minutes) {
            val phones = row(3_102, 3)
            val (a, b, c) = phones
            phones.forEach { assertTrue(it.calls.open()) }
            a.calls.talk()
            c.calls.talk()
            advanceTimeBy(3_000)
            runCurrent()
            val speaker = phones.single { it.voice is Voice.Mine }
            for (phone in phones - speaker) {
                assertTrue(phone.isToldOf(speaker) && phone.hears(speaker), "${phone.node.name} hears the one")
            }
            val other = if (speaker === a) c else a
            assertTrue(assertIs<Voice.Theirs>(other.voice).wasFirst)
            assertFalse(assertIs<Voice.Theirs>(b.voice).wasFirst)
        }

    @Test
    fun aTurnEndsByItselfAndOthersGoFirstAfterIt() =
        runTest(timeout = 10.minutes) {
            val (a, b) = row(3_103, 2)
            listOf(a, b).forEach { assertTrue(it.calls.open()) }
            speak(a, listOf(b))
            advanceTimeBy(CallLimits.LIVE_TURN_MS)
            runCurrent()
            assertIs<Voice.Nobody>(a.voice)
            a.calls.talk()
            runCurrent()
            assertIs<Voice.Nobody>(a.voice)
            speak(b, listOf(a))
        }

    @Test
    fun itPausesInTheBackgroundAndGoesOnAfterwards() =
        runTest(timeout = 10.minutes) {
            val (a, b) = row(3_104, 2)
            listOf(a, b).forEach { assertTrue(it.calls.open()) }
            speak(a, listOf(b))
            b.node.onScreen.value = false
            runCurrent()
            assertEquals(0, b.audio.open)
            b.node.onScreen.value = true
            b.audio.played.clear()
            awaitUntil("it is heard again", maxMs = 3_000) { b.hears(a) }
            a.node.onScreen.value = false
            awaitUntil("the turn is over", maxMs = 2_000) { b.voice is Voice.Nobody }
            runCurrent()
            assertEquals(0, a.audio.open)
        }

    @Test
    fun itIsSilentWhileThePhoneRingsAndEndsWithTheAnswer() =
        runTest(timeout = 10.minutes) {
            val (a, b) = row(3_105, 2)
            a.node.send(a.node.chatWith(b.node), "hello")
            awaitUntil("they can call") { a.node.runtime.calls.near.value[b.node.self] == true }
            assertTrue(b.calls.open())
            assertTrue(a.node.runtime.calls.call(b.node.self))
            awaitUntil("it rings") { b.node.runtime.calls.call.value?.stage == CallStage.Incoming }
            assertFalse(a.calls.open(), "one call at a time")
            b.node.runtime.calls.accept()
            awaitUntil("they talk") { b.node.runtime.calls.call.value?.stage is CallStage.Talking }
            assertNull(b.calls.call.value)
        }

    @Test
    fun aMutedOrBlockedPersonIsNotHeard() =
        runTest(timeout = 10.minutes) {
            val (a, b) = row(3_106, 2)
            listOf(a, b).forEach { assertTrue(it.calls.open()) }
            speak(a, listOf(b))
            b.calls.mute(a.node.self, on = true)
            awaitUntil("nothing is open", maxMs = 1_000) { b.audio.open == 0 }
            assertEquals(LiveCallSound.Muted, assertIs<Voice.Theirs>(b.voice).sound)
            b.calls.mute(a.node.self, on = false)
            awaitUntil("it is heard again", maxMs = 3_000) { b.hears(a) && b.audio.open > 0 }
            b.node.runtime.block(a.node.self)
            awaitUntil("nobody seems to speak", maxMs = 2_000) { b.voice is Voice.Nobody }
            assertNull(b.calls.whoSpeaks.first())
            runCurrent()
            assertEquals(0, b.audio.open)
        }

    @Test
    fun theEndOfTheMeshEndsItAndTheSpeakerSaysSo() =
        runTest(timeout = 10.minutes) {
            val (a, b) = row(3_107, 2)
            listOf(a, b).forEach { assertTrue(it.calls.open()) }
            speak(a, listOf(b))
            a.node.runtime.stop()
            assertEquals(LiveCallEnd.MeshOff, a.calls.call.value?.end)
            assertFalse(a.calls.open())
            awaitUntil("the other hears of it", maxMs = 1_000) { b.voice is Voice.Nobody }
            advanceTimeBy(1_000)
            assertSilent(listOf(a, b))
        }

    @Test
    fun aPhoneWithoutTheCodecOnlyListens() =
        runTest(timeout = 10.minutes) {
            val (a, b) = row(3_108, 2)
            b.audio.hasEncoder = false
            listOf(a, b).forEach { assertTrue(it.calls.open()) }
            b.calls.talk()
            awaitUntil("they are told", maxMs = 1_000) { (b.voice as? Voice.Nobody)?.noMicrophone == true }
            speak(a, listOf(b))
        }
}
