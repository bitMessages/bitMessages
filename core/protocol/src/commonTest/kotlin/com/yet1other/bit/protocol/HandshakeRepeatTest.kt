package com.yet1other.bit.protocol

import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.LinkId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** ADR-030 "Handshakes over several hops": lost, repeated and late messages 1 and 2. */
@OptIn(ExperimentalCoroutinesApi::class)
class HandshakeRepeatTest {

    private val never = 10 * 60_000L // the responder never starts a handshake of its own

    private fun SessionPair.started() = a.counters.value.handshakesStarted + b.counters.value.handshakesStarted

    private fun SessionPair.stopLoss() = listOf(ma, mb).forEach { it.drop = { _, _ -> false } }

    private fun TestScope.pairLosing(stage: Int) =
        sessionPair(fallbackMs = never) { ma, mb ->
            listOf(ma, mb).forEach { it.drop = { type, payload -> isHandshake(stage, type, payload) } }
        }

    @Test
    fun message1GoesAgainAfter3And6And12SecondsWithTheSameBytes() = runTest {
        val p = pairLosing(stage = 1)
        val sentAt = mutableListOf<Long>()
        while (testScheduler.currentTime < 20_000) {
            runCurrent()
            repeat(p.initiatorMesh.handshakes(1).size - sentAt.size) { sentAt += testScheduler.currentTime }
            advanceTimeBy(1)
        }
        assertEquals(listOf(0L, 3_000L, 6_000L, 12_000L), sentAt)
        p.initiatorMesh.handshakes(1).zipWithNext { x, y -> assertContentEquals(x.payload, y.payload) }
        runCurrent()
        assertEquals(1, p.initiator.counters.value.handshakeFailures, "the 20 s deadline")

        p.stopLoss()
        advanceTimeBy(5_000)
        runCurrent()
        assertWorks(p, "the next attempt")
        assertEquals(2, p.started())
    }

    /** Null = the mesh picks the links: all of them until the peer's own is bound. */
    private fun FakeMesh.linksOf(stage: Int) =
        sentTo.filter { (_, packet, _) -> isHandshake(stage, packet.type, packet.payload) }.map { it.third }

    @Test
    fun messages1And3GoFirstOnlyOnTheLinkOfThePeerAndARepeatTakesEveryWay() = runTest {
        val lost = pairLosing(stage = 1)
        advanceTimeBy(7_000)
        assertEquals(listOf(LinkId(1), null, null), lost.initiatorMesh.linksOf(1))

        val p = pairLosing(stage = 3)
        advanceTimeBy(2_000)
        assertEquals(listOf(LinkId(1), null), p.initiatorMesh.linksOf(3))
    }

    @Test
    fun aLostMessage1IsRepaired() = runTest {
        val p = pairLosing(stage = 1)
        runCurrent()
        p.stopLoss()
        advanceTimeBy(3_000)
        runCurrent()
        assertWorks(p, "after the repeat")
        assertEquals(1, p.started())
    }

    @Test
    fun aRepeatedMessage1GetsTheStoredMessage2() = runTest {
        val p = pairLosing(stage = 2)
        advanceTimeBy(6_000)
        p.stopLoss()
        runCurrent()
        val answers = p.responderMesh.handshakes(2)
        assertEquals(3, answers.size)
        answers.zipWithNext { x, y -> assertContentEquals(x.payload, y.payload) }
        assertWorks(p, "after")
        assertEquals(1, p.started())
        assertEquals(1, p.initiatorMesh.handshakes(3).size)
        advanceTimeBy(20_000)
        assertEquals(3, p.initiatorMesh.handshakes(1).size, "no repeat after message 2")
    }

    @Test
    fun aReplayedMessage1GetsFewAnswers() = runTest {
        val p = pairLosing(stage = 2)
        runCurrent()
        val copy = p.initiatorMesh.handshakes(1).first().payload
        p.initiatorMesh.links.value = emptyMap() // only the copies from now on
        repeat(400) {
            p.responderMesh.injectFromOther(PacketType.NoiseHandshake, copy)
            advanceTimeBy(49)
            runCurrent()
        }
        assertEquals(7, p.responderMesh.handshakes(2).size, "4 at once, then 1 per 5 s, never closer than 2 s")
        assertEquals(
            1,
            p.responderMesh.handshakes(2).map { it.payload.toHexString() }.toSet().size,
            "never a new handshake",
        )
    }

    @Test
    fun aMessage1ThatComesAfterMessage3IsIgnored() = runTest {
        val p = sessionPair(fallbackMs = never)
        runCurrent()
        val late = p.initiatorMesh.handshakes(1).single().payload
        advanceTimeBy(3_000)
        p.responderMesh.injectFromOther(PacketType.NoiseHandshake, late)
        runCurrent()
        assertEquals(1, p.responderMesh.handshakes(2).size)
        assertWorks(p, "after")
    }

    @Test
    fun aCopyOfMessage2AfterMessage3ChangesNothing() = runTest {
        // Two copies of message 1 crossed the mesh on routes of different length, so two messages 2 come back.
        val p = pairLosing(stage = 3)
        runCurrent()
        p.initiatorMesh.injectFromOther(PacketType.NoiseHandshake, p.responderMesh.handshakes(2).single().payload)
        runCurrent()
        p.stopLoss()
        advanceTimeBy(1_000)
        runCurrent()
        assertWorks(p, "after")
        assertEquals(1, p.started())
    }
}
