package com.yet1other.bit.protocol

import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.mesh.wire.PacketType
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** Review 3.5 finding 5: phones that start together do not resend in step. */
@OptIn(ExperimentalCoroutinesApi::class)
class HandshakeJitterTest {
    /** When the initiator of a pair sent message 1 and message 3, from the start of the first attempt. */
    private class Times(val messages1: MutableList<Long> = ArrayList(), val messages3: MutableList<Long> = ArrayList())

    /** A pair whose responder never gets through ([answer] false), or whose message 3 is never confirmed. */
    private fun TestScope.pair(seed: Int, answer: Boolean): Times {
        val times = Times()
        val start = testScheduler.currentTime
        val random = Random(seed)
        sessionPair(random = { RandomBytes { random.nextBytes(it) } }) { ma, mb ->
            val first = if (ma.self < mb.self) ma else mb
            val second = if (first === ma) mb else ma
            first.drop = { type, payload ->
                if (isHandshake(1, type, payload)) times.messages1 += testScheduler.currentTime - start
                if (isHandshake(3, type, payload)) times.messages3 += testScheduler.currentTime - start
                false
            }
            // Nothing of the responder's handshake (also not its own fallback), or no confirmation of message 3.
            second.drop = { type, _ -> type == if (answer) PacketType.NoiseTransport else PacketType.NoiseHandshake }
        }
        return times
    }

    @Test
    fun twoManagersThatStartTogetherDoNotResendInStep() = runTest {
        val one = pair(seed = 1, answer = false)
        val two = pair(seed = 2, answer = false)
        val oneConfirm = pair(seed = 3, answer = true)
        val twoConfirm = pair(seed = 4, answer = true)
        runCurrent()
        advanceTimeBy(60_000)
        runCurrent()
        for (times in listOf(one, two)) {
            // The first at 0; the repeats at 3, 6 and 12 s ± 25 %; after the 20 s timeout a retry at 5 s ± 25 %.
            val m1 = times.messages1
            assertEquals(0, m1[0])
            assertTrue(m1[1] in 2_250..3_750 && m1[2] in 4_500..7_500 && m1[3] in 9_000..15_000, "$m1")
            assertTrue(m1[4] in 23_750..26_250, "the retry: $m1")
        }
        assertNotEquals(one.messages1.drop(1).take(4), two.messages1.drop(1).take(4), "not in step")
        for (times in listOf(oneConfirm, twoConfirm)) {
            // Message 3 again 1, 2, 4, 8 s ± 25 % after each other.
            val gaps = times.messages3.zipWithNext { a, b -> b - a }
            listOf(1_000L, 2_000L, 4_000L, 8_000L).forEachIndexed { i, ms ->
                assertTrue(gaps[i] in ms * 3 / 4..ms * 5 / 4, "$gaps")
            }
        }
        assertNotEquals(oneConfirm.messages3.take(5), twoConfirm.messages3.take(5), "not in step")
    }

    @Test
    fun theFallbackOfTheHigherPeerIdIsSpreadToo() = runTest {
        val waits =
            (1..2).map { seed ->
                val random = Random(seed)
                var at = -1L
                val start = testScheduler.currentTime
                sessionPair(random = { RandomBytes { random.nextBytes(it) } }) { ma, mb ->
                    val higher = if (ma.self < mb.self) mb else ma
                    val lower = if (higher === ma) mb else ma
                    lower.drop = { type, payload -> isHandshake(1, type, payload) } // the lower one's message 1 is lost
                    higher.drop = { type, payload ->
                        if (isHandshake(1, type, payload) && at < 0) at = testScheduler.currentTime - start
                        false
                    }
                }
                advanceTimeBy(10_000)
                runCurrent()
                at
            }
        waits.forEach { assertTrue(it in 3_750..6_250, "$waits") }
        assertNotEquals(waits[0], waits[1])
    }
}
