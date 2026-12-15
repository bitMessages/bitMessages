package com.yet1other.bit.protocol

import com.yet1other.bit.mesh.Reachability
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Sessions with peers that have no link of their own (ADR-030 amendment 2). */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionOverHopsTest {

    private val gone = Reachability.OutOfRange(lastSeenMs = 0)

    private fun SessionPair.started() = a.counters.value.handshakesStarted + b.counters.value.handshakesStarted

    private fun SessionPair.report(how: Reachability) {
        ma.heardOf(mb.self, how)
        mb.heardOf(ma.self, how)
    }

    private fun SessionPair.unlink() = listOf(ma, mb).forEach { it.links.value = emptyMap() }

    private fun SessionPair.link(id: Long) = listOf(ma, mb).forEach { it.links.value = mapOf(it.other.self to LinkId(id)) }

    @Test
    fun aPeerThatMovesAwayAndBackKeepsItsSession() = runTest {
        val p = sessionPair()
        p.report(Reachability.Nearby)
        runCurrent()
        assertWorks(p, "nearby")
        repeat(3) { round ->
            p.unlink() // the directory says it some time later
            runCurrent()
            assertWorks(p, "no link $round")
            p.report(Reachability.ViaHops(3))
            advanceTimeBy(60_000)
            runCurrent()
            assertWorks(p, "over hops $round")
            p.link(10L + round)
            p.report(Reachability.Nearby)
            advanceTimeBy(60_000)
            runCurrent()
            assertWorks(p, "nearby again $round")
        }
        assertEquals(1, p.started())
    }

    @Test
    fun outOfRangeEndsTheSessionAndTheWayBackMakesANewOne() = runTest {
        for (linked in listOf(true, false)) {
            val p = sessionPair()
            p.report(Reachability.Nearby)
            runCurrent()
            p.unlink()
            p.report(gone)
            runCurrent()
            assertEquals(emptySet(), p.a.established.value + p.b.established.value)
            assertEquals(SessionSendResult.NoSession, p.a.send(p.mb.self, byteArrayOf(1)))
            assertEquals(1, p.started(), "nothing goes to a peer out of range")

            if (linked) p.link(2) else p.report(Reachability.ViaHops(1))
            runCurrent()
            if (!linked) p.a.send(p.mb.self, byteArrayOf(1))
            runCurrent()
            assertWorks(p, "back, linked $linked")
        }
    }

    @Test
    fun overHopsAHandshakeStartsOnlyWithSomethingToSendFromEitherSide() = runTest {
        for (first in listOf(true, false)) {
            val p = sessionPair(linked = false)
            advanceTimeBy(60_000)
            runCurrent()
            assertEquals(0, p.started())
            val from = if (first) p.initiator else p.responder
            val to = if (first) p.responderMesh else p.initiatorMesh
            assertEquals(SessionSendResult.NoSession, from.send(to.self, byteArrayOf(1)))
            runCurrent()
            assertWorks(p, "after")
            assertEquals(1, p.started())
        }
    }

    @Test
    fun bothSidesSendingAtOnceEndOnOneSession() = runTest {
        for (ms in listOf(0L to 0L, 50L to 900L, 900L to 50L)) {
            val p = sessionPair(linked = false)
            p.ma.delayMs = { ms.first }
            p.mb.delayMs = { ms.second }
            p.a.send(p.mb.self, byteArrayOf(1))
            p.b.send(p.ma.self, byteArrayOf(1))
            advanceTimeBy(60_000)
            p.ma.delayMs = { 0 }
            p.mb.delayMs = { 0 }
            assertWorks(p, "$ms")
            assertEquals(2, p.started())
        }
    }

    @Test
    fun aHandshakeOverALossyAndReorderingPathCompletesByItself() = runTest {
        var attempts = 0L
        repeat(40) { seed ->
            val random = Random(seed)
            val p = sessionPair(linked = false)
            for (mesh in listOf(p.ma, p.mb)) {
                mesh.drop = { _, _ -> random.nextInt(100) < 30 }
                mesh.delayMs = { random.nextLong(100, 3_500) }
            }
            p.a.send(p.mb.self, byteArrayOf(1))
            if (random.nextBoolean()) p.b.send(p.ma.self, byteArrayOf(1))
            var waited = 0
            while (p.a.established.value.isEmpty() || p.b.established.value.isEmpty()) {
                assertTrue(waited++ < 180, "seed $seed")
                advanceTimeBy(1_000)
            }
            listOf(p.ma, p.mb).forEach { it.drop = { _, _ -> false }; it.delayMs = { 0 } }
            advanceTimeBy(120_000)
            assertWorks(p, "seed $seed")
            attempts += p.started()
        }
        assertTrue(attempts < 80, "most need one attempt: $attempts for 40")
    }

    @Test
    fun aFailedHandshakeOverHopsWaits5And15And60Seconds() = runTest {
        val p = sessionPair(linked = false) { ma, mb -> listOf(ma, mb).forEach { it.drop = { _, _ -> true } } }
        val startedAt = mutableListOf<Long>()
        while (testScheduler.currentTime < 180_000) {
            p.a.send(p.mb.self, byteArrayOf(1)) // sending more does not make it faster
            runCurrent()
            repeat((p.a.counters.value.handshakesStarted - startedAt.size).toInt()) { startedAt += testScheduler.currentTime }
            advanceTimeBy(500)
        }
        assertEquals(listOf(0L, 25_000L, 60_000L, 140_000L), startedAt)
    }

    @Test
    fun aPeerThatRestartedBehindRelaysGetsANewSessionAfterADoubt() = runTest {
        val p = sessionPair(linked = false)
        p.a.send(p.mb.self, byteArrayOf(1))
        runCurrent()
        assertWorks(p, "before")
        p.a.doubt(p.mb.self)
        runCurrent()
        assertEquals(1, p.started(), "B was heard just now")

        p.restartB()
        runCurrent()
        assertIs<SessionSendResult.Sent>(p.a.send(p.mb.self, byteArrayOf(1)))
        advanceTimeBy(30_000)
        assertEquals(1, p.a.counters.value.handshakesStarted, "an unread message alone starts nothing")
        assertEquals(setOf(p.mb.self), p.a.established.value)
        p.a.doubt(p.mb.self)
        runCurrent()
        assertWorks(p, "after")
    }

    @Test
    fun anyOrderOfEventsEndsOnOneSession() = runTest {
        // Loss, reorder, replays, restarts, links and paths that come and go differently on each side. Then a quiet
        // path over hops and an app that doubts a session which does not answer.
        repeat(ROUNDS) { seed ->
            val random = Random(seed)
            val p = sessionPair(linked = random.nextBoolean())
            val meshes = listOf(p.ma, p.mb)
            for (mesh in meshes) {
                mesh.drop = { _, _ -> random.nextInt(100) < 40 }
                mesh.delayMs = { if (random.nextBoolean()) 0 else random.nextLong(1, 3_000) }
            }
            repeat(40) {
                val mesh = meshes.random(random)
                val session = if (mesh === p.ma) p.a else p.b
                when (random.nextInt(12)) {
                    0 -> mesh.links.value = emptyMap()
                    1 -> mesh.links.value = mapOf(mesh.other.self to LinkId(random.nextLong(1, 9)))
                    2 -> mesh.heardOf(mesh.other.self, gone)
                    3, 4 -> mesh.heardOf(mesh.other.self, Reachability.ViaHops(random.nextInt(1, 7)))
                    5 -> mesh.other.sent.randomOrNull(random)?.let(mesh::inject)
                    6 -> mesh.injectFromOther(PacketType.NoiseHandshake, madeUpMessage1(), hops = 2)
                    7 -> p.restartB()
                    8 -> session.doubt(mesh.other.self)
                    else -> session.send(mesh.other.self, byteArrayOf(1))
                }
                advanceTimeBy(random.nextLong(0, 8_000))
            }
            for (mesh in meshes) {
                mesh.drop = { _, _ -> false }
                mesh.delayMs = { 0 }
                mesh.links.value = emptyMap()
            }
            p.report(Reachability.ViaHops(2))
            repeat(6) {
                advanceTimeBy(31_000)
                p.a.send(p.mb.self, byteArrayOf(1))
                p.b.send(p.ma.self, byteArrayOf(1))
                p.a.doubt(p.mb.self)
                p.b.doubt(p.ma.self)
            }
            runCurrent()
            assertWorks(p, "seed $seed")
        }
    }

    @Test
    fun aDoubtNeverEndsTheSessionAndIsLimited() = runTest {
        val p = sessionPair(linked = false)
        p.a.send(p.mb.self, byteArrayOf(1))
        runCurrent()
        p.ma.drop = { type, _ -> type == PacketType.NoiseHandshake }
        advanceTimeBy(30_000)
        val before = p.a.counters.value.handshakesStarted
        repeat(120) {
            p.a.doubt(p.mb.self)
            advanceTimeBy(1_000)
            assertEquals(setOf(p.mb.self), p.a.established.value)
        }
        assertEquals(before + 2, p.a.counters.value.handshakesStarted)
        assertWorks(p, "the old session")
    }

    @Test
    fun aPeerWithALinkIsNotDoubted() = runTest {
        val p = sessionPair()
        advanceTimeBy(60_000)
        p.a.doubt(p.mb.self)
        p.a.doubt(PeerId(5)) // no session
        runCurrent()
        assertEquals(1, p.started())
    }

    @Test
    fun aSessionWithAPeerTheDirectoryDoesNotShowEndsAfter3MinutesAlsoWithTraffic() = runTest {
        for (said in listOf(null, gone)) { // never heard of, or heard once and gone
            val p = sessionPair(linked = false)
            p.mb.reachability.value = if (said == null) emptyMap() else mapOf(p.ma.self to said)
            runCurrent()
            p.a.send(p.mb.self, byteArrayOf(1))
            runCurrent()
            assertEquals(setOf(p.ma.self), p.b.established.value)
            repeat(17) {
                advanceTimeBy(10_000)
                assertWorks(p, "traffic")
            }
            advanceTimeBy(10_001)
            assertEquals(emptySet(), p.b.established.value)
        }
    }

    @Test
    fun aPeerThatLeavesRightAfterItsFirstPacketLosesItsSessionAtOnce() = runTest {
        val p = sessionPair(linked = false)
        p.a.send(p.mb.self, byteArrayOf(1)) // both made their entry after the last report of the directory
        runCurrent()
        assertEquals(1, p.b.established.value.size)
        p.report(gone)
        runCurrent()
        assertEquals(emptySet(), p.a.established.value + p.b.established.value)
    }

    @Test
    fun theLinkDirectoryHasNearbyForALinkAndOutOfRangeAfterIt() = runTest {
        val links = MutableStateFlow(mapOf(PeerId(1) to LinkId(1)))
        val directory = LinkPeerDirectory(links, backgroundScope) { 1_000 + testScheduler.currentTime }
        runCurrent()
        assertEquals(mapOf<PeerId, Reachability>(PeerId(1) to Reachability.Nearby), directory.reachability.value)
        advanceTimeBy(500)
        links.value = mapOf(PeerId(2) to LinkId(2))
        runCurrent()
        advanceTimeBy(500)
        links.value = mapOf(PeerId(2) to LinkId(3))
        runCurrent()
        assertEquals(mapOf(PeerId(1) to Reachability.OutOfRange(1_500), PeerId(2) to Reachability.Nearby), directory.reachability.value)

        for (n in 3L..600L) {
            links.value = mapOf(PeerId(n) to LinkId(n))
            runCurrent()
        }
        assertEquals(LinkPeerDirectory.MAX_GONE + 1, directory.reachability.value.size)
        assertEquals(Reachability.Nearby, directory.reachability.value[PeerId(600)])
    }

    private companion object {
        const val ROUNDS = 40
    }
}
