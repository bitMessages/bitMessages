package com.yet1other.bit.mesh

import com.yet1other.bit.mesh.BroadcastSendTest.Companion.NOW
import com.yet1other.bit.mesh.BroadcastSendTest.Companion.counting
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.LiveMessage
import com.yet1other.bit.mesh.wire.SignedBroadcast
import com.yet1other.bit.transport.LinkId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

/** ADR-033: the announce sequence, pinned keys, the two caches, unknown signers. */
class AnnounceRulesTest {

    private val alex = FakeIdentity(1)
    private val me = FakeIdentity(2)

    /** One packet id source for every sender router of a test, so packet ids never repeat. */
    private val ids = counting()

    /** Frames [id] would send, one per payload (a fresh sender router: a restarted app). */
    private fun framesOf(id: FakeIdentity, vararg payloads: SignedBroadcast): List<ByteArray> {
        val links = FakeLinks(id.self)
        links.ready(1, me.self)
        val router =
            DefaultMeshRouter(
                id.self,
                links,
                CoroutineScope(Dispatchers.Unconfined),
                { 0L },
                { NOW },
                ids,
                id,
                FakeCrypto,
                FakeGate(),
            )
        return payloads.map {
            assertIs<BroadcastResult.Sent>(router.broadcast(it))
            links.sent.last().bytes
        }
    }

    private class Receiver(
        val router: DefaultMeshRouter,
        val links: FakeLinks,
        val link: LinkId,
        val got: List<ReceivedBroadcast>,
    )

    private fun TestScope.receiver(gate: FakeGate = FakeGate()): Receiver {
        val links = FakeLinks(me.self)
        val link = links.ready(1, alex.self)
        val router =
            DefaultMeshRouter(me.self, links, backgroundScope, { 0L }, { NOW }, counting(), me, FakeCrypto, gate)
        val got = mutableListOf<ReceivedBroadcast>()
        backgroundScope.launch { router.broadcasts.collect { got += it } }
        return Receiver(router, links, link, got)
    }

    private fun announce(id: FakeIdentity, nickname: String, seq: Long) =
        Announce(nickname, id.noiseStaticKey, id.signingKey, seq)

    private fun live(n: Int) = LiveMessage(ByteArray(16) { n.toByte() }, "m$n", null)

    @Test
    fun aHigherSequenceIsTakenEqualIsADuplicateAndLowerIsStale() =
        runTest(UnconfinedTestDispatcher()) {
            val r = receiver()
            val (seq5) = framesOf(alex, announce(alex, "Alex", 5))
            val (seq5again) = framesOf(alex, announce(alex, "Alex", 5)) // another packet id, same sequence
            val (seq4) = framesOf(alex, announce(alex, "Old name", 4))
            val (seq9, message) = framesOf(alex, announce(alex, "Alexandra", 9), live(1)) // after a restart

            r.links.deliver(r.link, seq5)
            r.links.deliver(r.link, seq5again)
            r.links.deliver(r.link, seq4)
            r.links.deliver(r.link, seq9)
            r.links.deliver(r.link, message)

            val counters = r.router.counters.value
            assertEquals(1, counters.broadcastDedupDrops)
            assertEquals(1, counters.staleAnnounceDrops)
            assertEquals(
                listOf(5L, 9L),
                r.got.filterIsInstance<ReceivedBroadcast.AnnounceReceived>().map { it.announce.announceSeq },
            )
            assertEquals("Alexandra", assertIs<ReceivedBroadcast.LiveReceived>(r.got.last()).author.nickname)
        }

    @Test
    fun aReplayedOlderAnnounceDoesNotRollTheNicknameBack() =
        runTest(UnconfinedTestDispatcher()) {
            val r = receiver()
            val (old) = framesOf(alex, announce(alex, "Old name", 1))
            val (current, message) = framesOf(alex, announce(alex, "Alex", 2), live(1))

            r.links.deliver(r.link, current)
            r.links.deliver(r.link, old)
            r.links.deliver(r.link, message)

            assertEquals("Alex", assertIs<ReceivedBroadcast.LiveReceived>(r.got.last()).author.nickname)
            assertEquals(1, r.router.counters.value.staleAnnounceDrops)
        }

    // --- ADR-033 §3: pinned keys, the protocol side decides ------------------------------------------------------

    @Test
    fun aKnownPeerIdNeverTakesOtherKeys() =
        runTest(UnconfinedTestDispatcher()) {
            val r = receiver()
            val mallory = FakeIdentity.collidingWith(alex, seed = 9)
            assertEquals(alex.self, mallory.self, "the fixture: Mallory's keys name Alex's PeerId")
            val (alexAnnounce) = framesOf(alex, announce(alex, "Alex", 1))
            val (rekey, forged) =
                framesOf(mallory, Announce("Alex", mallory.noiseStaticKey, mallory.signingKey, 99), live(6))

            r.links.deliver(r.link, alexAnnounce)
            r.links.deliver(r.link, rekey)
            r.links.deliver(r.link, forged)

            assertEquals(2, r.router.counters.value.badSignatureDrops, "the re-key and the live message signed with it")
            assertEquals(1, r.got.size, "only Alex's own announce")
        }

    @Test
    fun anAnnounceTheGateRefusesIsABadSignatureAndItsKeysCheckNothing() =
        runTest(UnconfinedTestDispatcher()) {
            val gate = FakeGate { false }
            val r = receiver(gate)
            val (announce, message) = framesOf(alex, announce(alex, "Alex", 1), live(1))

            r.links.deliver(r.link, announce)
            r.links.deliver(r.link, message)

            assertEquals(listOf(alex.self), gate.asked)
            assertEquals(1, r.router.counters.value.badSignatureDrops)
            assertTrue(r.got.isEmpty(), "no announce, and no live message verified with a refused key")
        }

    @Test
    fun theGateIsAskedOnlyAfterTheSignatureAndTheSequencePass() =
        runTest(UnconfinedTestDispatcher()) {
            val gate = FakeGate()
            val r = receiver(gate)
            val (seq2) = framesOf(alex, announce(alex, "Alex", 2))
            val (seq1) = framesOf(alex, announce(alex, "Alex", 1))
            val tampered = seq2.copyOf().also { it[11] = (it[11] + 1).toByte() }

            r.links.deliver(r.link, tampered)
            r.links.deliver(r.link, seq2)
            r.links.deliver(r.link, seq1)

            assertEquals(listOf(alex.self), gate.asked)
        }

    // --- ADR-033 §4: two caches ----------------------------------------------------------------------------------

    @Test
    fun a1024ThrowawayAnnouncesLeaveAPinnedNeighbourInPlace() =
        runTest(UnconfinedTestDispatcher()) {
            val r = receiver() // Alex has a Ready link to us: pinned
            val (alexAnnounce, alexLive) = framesOf(alex, announce(alex, "Alex", 1), live(1))
            r.links.deliver(r.link, alexAnnounce)

            for (n in 0 until 1_024) {
                val throwaway = FakeIdentity(1_000 + n)
                r.links.deliver(r.link, framesOf(throwaway, announce(throwaway, "t$n", 1)).single())
            }
            r.links.deliver(r.link, alexLive)

            assertEquals("Alex", assertIs<ReceivedBroadcast.LiveReceived>(r.got.last()).author.nickname)
            assertEquals(0, r.router.counters.value.unknownSignerDrops)
        }

    @Test
    fun aPeerWithASessionButNoLinkIsPinnedToo() =
        runTest(UnconfinedTestDispatcher()) {
            val bea = FakeIdentity(5)
            val gate = FakeGate().apply { sessions = setOf(bea.self) }
            val r = receiver(gate)
            val (beaAnnounce, beaLive) = framesOf(bea, announce(bea, "Bea", 1), live(2))
            r.links.deliver(r.link, beaAnnounce)

            for (n in 0 until 300) {
                val throwaway = FakeIdentity(2_000 + n)
                r.links.deliver(r.link, framesOf(throwaway, announce(throwaway, "t$n", 1)).single())
            }
            r.links.deliver(r.link, beaLive)

            assertEquals("Bea", assertIs<ReceivedBroadcast.LiveReceived>(r.got.last()).author.nickname)
        }

    @Test
    fun theSequenceIsKeptWhenTheKeysFellOutOfTheCache() =
        runTest(UnconfinedTestDispatcher()) {
            // Review 1.2, R4: a captured older announce must not bring the old name back.
            val bea = FakeIdentity(5) // no link to us
            val r = receiver()
            val (old) = framesOf(bea, announce(bea, "Old name", 1))
            val (current) = framesOf(bea, announce(bea, "Bea", 2))
            val (again, message) = framesOf(bea, announce(bea, "Bea", 2), live(1))
            r.links.deliver(r.link, current)
            for (n in 0 until 300) {
                val other = FakeIdentity(2_000 + n)
                r.links.deliver(r.link, framesOf(other, announce(other, "t$n", 1)).single())
            }

            r.links.deliver(r.link, old)
            assertEquals(1, r.router.counters.value.staleAnnounceDrops)
            r.links.deliver(r.link, again) // the same sequence brings the keys back
            r.links.deliver(r.link, message)
            assertEquals("Bea", assertIs<ReceivedBroadcast.LiveReceived>(r.got.last()).author.nickname)
        }

    @Test
    fun theKeptSequencesAreBoundedAndEndWithTheClockWindow() {
        val kept = AnnounceSequences(capacity = 3, lifetimeMs = 100)
        val friend = FakeIdentity(1).self
        val ids = (2..5).map { FakeIdentity(it).self }
        kept.put(friend, 9, 0) { false }
        ids.forEachIndexed { i, id -> kept.put(id, i.toLong(), 1) { it == friend } }
        assertEquals(3, kept.size)
        assertEquals(listOf(9L, null, null, 2L, 3L), (listOf(friend) + ids).map { kept.highest(it, 100) })
        assertEquals(listOf(null, 3L), listOf(kept.highest(friend, 101), kept.highest(ids[3], 101)))
        assertEquals(null, kept.highest(ids[3], 102))
    }
}
