package com.yet1other.bit.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** Two session managers over an in-memory one-hop mesh (no radio), on virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionRaceTest {

    private fun TestScope.pair(fallbackMs: Long): Pair<SessionManager, SessionManager> =
        sessionPair(fallbackMs).let { it.a to it.b }

    /** Both messages 1 are on the air before either arrives: a real crossing. */
    private fun TestScope.crossingPair(): Pair<SessionManager, SessionManager> {
        val p =
            sessionPair(fallbackMs = 0) { ma, mb ->
                ma.hold = true
                mb.hold = true
            }
        runCurrent()
        p.ma.release()
        p.mb.release()
        return p.a to p.b
    }

    private suspend fun TestScope.assertOneWorkingSession(a: SessionManager, b: SessionManager) {
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(1, a.established.value.size, "A has a session")
        assertEquals(1, b.established.value.size, "B has a session")
        // Each side's last session is the same one: messages open both ways.
        val receivedByB = backgroundScope.async0 { b.received.first() }
        val receivedByA = backgroundScope.async0 { a.received.first() }
        runCurrent()
        assertEquals(
            SessionSendResult.Sent::class,
            a.send(a.established.value.single(), "hi".encodeToByteArray())::class,
        )
        assertEquals(
            SessionSendResult.Sent::class,
            b.send(b.established.value.single(), "ho".encodeToByteArray())::class,
        )
        runCurrent()
        assertEquals("hi", receivedByB.await().inner.decodeToString())
        assertEquals("ho", receivedByA.await().inner.decodeToString())
        assertEquals(
            0,
            a.counters.value.openFailures + b.counters.value.openFailures,
            "no message under a dead session",
        )
    }

    @Test
    fun theLowerPeerIdInitiatesAndOneSessionForms() = runTest {
        val (a, b) = pair(fallbackMs = 5_000)
        assertOneWorkingSession(a, b)
        assertEquals(
            1,
            a.counters.value.handshakesStarted + b.counters.value.handshakesStarted,
            "only the lower initiated",
        )
        assertEquals(
            2,
            a.counters.value.handshakesCompleted + b.counters.value.handshakesCompleted,
            "one handshake, seen by both",
        )
    }

    @Test
    fun bothInitiatingAtOnceEndsWithOneSessionTheLowerPeerIdsHandshake() = runTest {
        // fallback 0: the higher PeerId initiates at once too, so both messages 1 cross (§4.2 tie-break).
        val (a, b) = crossingPair()
        assertOneWorkingSession(a, b)
        assertEquals(2, a.counters.value.handshakesStarted + b.counters.value.handshakesStarted, "both initiated")
        assertEquals(
            2,
            a.counters.value.handshakesCompleted + b.counters.value.handshakesCompleted,
            "the higher one yielded",
        )
        assertEquals(0, a.counters.value.handshakeFailures + b.counters.value.handshakeFailures)
    }
}

private fun <T> CoroutineScope.async0(block: suspend () -> T) = async(start = CoroutineStart.UNDISPATCHED) { block() }
