package com.yet1other.bit.mesh

import com.yet1other.bit.mesh.BroadcastSendTest.Companion.NOW
import com.yet1other.bit.mesh.BroadcastSendTest.Companion.counting
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.BroadcastSeenSet
import com.yet1other.bit.mesh.wire.LiveMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

/**
 * Review 1.2, finding 1: a broadcast has no Noise replay window behind it, so the seen-set alone must refuse a replay
 * for as long as the packet's timestamp is inside the ±15 min clock window, whatever else is received.
 */
class BroadcastReplayTest {

    private val alex = FakeIdentity(1)
    private val me = FakeIdentity(2)
    private val mallory = FakeIdentity(3)

    /** Both clocks of the receiver, moved together by the test. */
    private var mono = 0L
    private var wall = NOW

    private fun frames(
        id: FakeIdentity,
        sentAt: Long,
        vararg payloads: com.yet1other.bit.mesh.wire.SignedBroadcast,
    ): List<ByteArray> {
        val links = FakeLinks(id.self)
        links.ready(1, me.self)
        val router =
            DefaultMeshRouter(
                id.self,
                links,
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
                { 0L },
                { sentAt },
                counting(),
                id,
                FakeCrypto,
                FakeGate(),
            )
        return payloads.map {
            assertIs<BroadcastResult.Sent>(router.broadcast(it))
            links.sent.last().bytes
        }
    }

    private fun announce(id: FakeIdentity) = Announce("x", id.noiseStaticKey, id.signingKey, 1)

    private fun live(n: Int) =
        LiveMessage(ByteArray(16) { i -> if (i < 4) (n ushr (24 - 8 * i)).toByte() else 0 }, "m$n", null)

    @Test
    fun aBroadcastStampedAheadOfUsIsStillADuplicateAfter15MinutesOfMonotonicTime() =
        runTest(UnconfinedTestDispatcher()) {
            val ahead = NOW + 14 * 60_000L // the sender's clock is 14 min fast: inside the window
            val (announce, message) = frames(alex, ahead, announce(alex), live(1))
            val links = FakeLinks(me.self)
            val link = links.ready(1, alex.self)
            val router =
                DefaultMeshRouter(
                    me.self,
                    links,
                    backgroundScope,
                    { mono },
                    { wall },
                    counting(),
                    me,
                    FakeCrypto,
                    FakeGate(),
                )
            val got = mutableListOf<ReceivedBroadcast>()
            backgroundScope.launch { router.broadcasts.collect { got += it } }

            links.deliver(link, announce)
            links.deliver(link, message)
            mono += 15 * 60_000L
            wall += 15 * 60_000L
            links.deliver(link, message) // replayed: its timestamp is 1 min old, still inside the window

            assertEquals(1, got.count { it is ReceivedBroadcast.LiveReceived })
            assertEquals(1, router.counters.value.broadcastDedupDrops)
        }

    @Test
    fun aBroadcastJustOutsideTheWindowIsAClockSkewDrop() =
        runTest(UnconfinedTestDispatcher()) {
            val window = 15 * 60_000L
            val (late) = frames(alex, NOW - window - 1, announce(alex))
            val (early) = frames(alex, NOW + window + 1, announce(alex))
            val (edge) = frames(alex, NOW + window, announce(alex))
            val links = FakeLinks(me.self)
            val link = links.ready(1, alex.self)
            val router =
                DefaultMeshRouter(
                    me.self,
                    links,
                    backgroundScope,
                    { mono },
                    { wall },
                    counting(),
                    me,
                    FakeCrypto,
                    FakeGate(),
                )

            links.deliver(link, late)
            links.deliver(link, early)
            links.deliver(link, edge)

            assertEquals(2, router.counters.value.clockSkewDrops)
            assertEquals(1, router.counters.value.packetsIn, "exactly 15 min is inside")
        }

    @Test
    fun oneSenderFloodingSignedBroadcastsCannotFlushAnotherSendersEntry() =
        runTest(UnconfinedTestDispatcher()) {
            val (alexAnnounce, alexLive) = frames(alex, NOW, announce(alex), live(1))
            val flood = frames(mallory, NOW, announce(mallory), *Array(16_384) { live(it + 2) })
            val links = FakeLinks(me.self)
            val link = links.ready(1, alex.self)
            val router =
                DefaultMeshRouter(
                    me.self,
                    links,
                    backgroundScope,
                    { mono },
                    { wall },
                    counting(),
                    me,
                    FakeCrypto,
                    FakeGate(),
                )
            val got = mutableListOf<ReceivedBroadcast>()
            backgroundScope.launch { router.broadcasts.collect { if (it.sender == alex.self) got += it } }

            links.deliver(link, alexAnnounce)
            links.deliver(link, alexLive)
            for (frame in flood) links.deliver(link, frame)
            links.deliver(link, alexLive) // replayed after the flood

            assertEquals(1, got.count { it is ReceivedBroadcast.LiveReceived })
            assertEquals(16_384 + 1 - 1_024, router.counters.value.broadcastBudgetDrops, "Mallory past her budget")
        }

    @Test
    fun throwawayIdentitiesFillingTheSharedPoolDoNotShutOutANeighbourInRange() =
        runTest(UnconfinedTestDispatcher()) {
            val (alexAnnounce, alexLive) = frames(alex, NOW, announce(alex), live(1))
            val links = FakeLinks(me.self)
            val link = links.ready(1, alex.self) // Alex is in range: a Ready link names him
            val router =
                DefaultMeshRouter(
                    me.self,
                    links,
                    backgroundScope,
                    { mono },
                    { wall },
                    counting(),
                    me,
                    FakeCrypto,
                    FakeGate(),
                )
            val got = mutableListOf<ReceivedBroadcast>()
            backgroundScope.launch { router.broadcasts.collect { if (it.sender == alex.self) got += it } }
            links.deliver(link, alexAnnounce)

            // 16 throwaway identities x 1 024 broadcasts each (an announce, then live messages) over the same link.
            for (t in 0 until 16) {
                val throwaway = FakeIdentity(500 + t)
                for (frame in
                    frames(throwaway, NOW, announce(throwaway), *Array(1_023) { live(100_000 * (t + 1) + it) })) {
                    links.deliver(link, frame)
                }
            }
            val oneMore = FakeIdentity(600)
            links.deliver(link, frames(oneMore, NOW, announce(oneMore)).single()) // the shared pool is full now
            links.deliver(link, alexLive)

            assertEquals(1, got.count { it is ReceivedBroadcast.LiveReceived }, "Alex's text after the flood")
            // The 17th throwaway identity found the shared pool full and evicted the newest one before it, not Alex.
            assertEquals(1, router.counters.value.broadcastSendersEvicted)
            assertEquals(0, router.counters.value.broadcastBudgetDrops)
        }

    @Test
    fun shortLinksWithThrowawayHintsCannotFillTheInRangePool() =
        runTest(UnconfinedTestDispatcher()) {
            // Review 1.2, S2: one link at a time, each named for a throwaway identity, then closed.
            val (alexAnnounce, alexLive) = frames(alex, NOW, announce(alex), live(1))
            val links = FakeLinks(me.self)
            val link = links.ready(1, alex.self)
            val router =
                DefaultMeshRouter(
                    me.self,
                    links,
                    backgroundScope,
                    { mono },
                    { wall },
                    counting(),
                    me,
                    FakeCrypto,
                    FakeGate(),
                )
            val got = mutableListOf<ReceivedBroadcast>()
            backgroundScope.launch { router.broadcasts.collect { if (it.sender == alex.self) got += it } }
            links.deliver(link, alexAnnounce)

            var firstThrowawayLive: ByteArray? = null
            for (t in 0 until 16) {
                val throwaway = FakeIdentity(500 + t)
                val short = links.ready(10L + t, throwaway.self) // in range while this link is Ready
                val sent = frames(throwaway, NOW, announce(throwaway), *Array(1_023) { live(100_000 * (t + 1) + it) })
                for (frame in sent) links.deliver(short, frame)
                if (t == 0) firstThrowawayLive = sent[1]
                links.gone(short)
            }
            links.deliver(link, alexLive)

            assertEquals(1, got.count { it is ReceivedBroadcast.LiveReceived }, "Alex's text after 16 short links")
            assertEquals(0, router.counters.value.broadcastBudgetDropsInRange)

            // The moved entries are still kept: a replay is a duplicate, and the shared pool is full.
            links.deliver(link, firstThrowawayLive!!)
            assertEquals(1, router.counters.value.broadcastDedupDrops)
            val oneMore = FakeIdentity(600)
            links.deliver(link, frames(oneMore, NOW, announce(oneMore)).single())
            assertEquals(
                1,
                router.counters.value.broadcastSendersEvicted,
                "the shared pool was full: the newest stranger went",
            )
            assertEquals(0, router.counters.value.broadcastBudgetDropsInRange)
        }

    @Test
    fun aSenderTheUserKnowsOrWithAnotherLinkKeepsItsInRangeEntries() =
        runTest(UnconfinedTestDispatcher()) {
            // Review 1.2, T2 (mutant S2c): only senders with no Ready link that the user does not know leave range.
            val links = FakeLinks(me.self)
            val link = links.ready(1, alex.self)
            val second = links.ready(2, alex.self) // the same neighbour on a second link
            val gate = FakeGate().apply { known = setOf(alex.self) }
            val router =
                DefaultMeshRouter(me.self, links, backgroundScope, { mono }, { wall }, counting(), me, FakeCrypto, gate)
            // The in-range pool full: Alex and 15 throwaway identities on links of their own, all Ready at once.
            for (frame in frames(alex, NOW, announce(alex), *Array(1_023) { live(it) })) links.deliver(link, frame)
            for (t in 0 until 15) {
                val throwaway = FakeIdentity(500 + t)
                val own = links.ready(10L + t, throwaway.self)
                for (frame in
                    frames(throwaway, NOW, announce(throwaway), *Array(1_023) { live(100_000 * (t + 1) + it) })) {
                    links.deliver(own, frame)
                }
            }
            links.gone(second) // still in range on the first link
            links.gone(link) // no link left, but the user knows Alex

            val late = FakeIdentity(600)
            val lateLink = links.ready(30, late.self)
            links.deliver(lateLink, frames(late, NOW, announce(late)).single())

            // Alex's entries still fill the in-range pool, so the late neighbour needs an eviction there.
            assertEquals(
                1,
                router.counters.value.broadcastSendersEvicted,
                "Alex's entries still fill the in-range pool",
            )
        }

    @Test
    fun aSessionAloneDoesNotKeepTheInRangePool() =
        runTest(UnconfinedTestDispatcher()) {
            // Over relays, one handshake gives a throwaway identity a session.
            val links = FakeLinks(me.self)
            val link = links.ready(1, alex.self)
            val strangers = List(3) { FakeIdentity(500 + it) }
            val gate = FakeGate().apply { sessions = strangers.map { it.self }.toSet() }
            val seen = BroadcastSeenSet(capacity = 4, perSender = 4)
            val router =
                DefaultMeshRouter(
                    me.self,
                    links,
                    backgroundScope,
                    { mono },
                    { wall },
                    counting(),
                    me,
                    FakeCrypto,
                    gate,
                    seen,
                )
            strangers.forEach { s -> frames(s, NOW, announce(s), live(1), live(2)).forEach { links.deliver(link, it) } }
            assertEquals(2, router.counters.value.broadcastSendersEvicted, "they share one pool of 4")
            links.deliver(link, frames(alex, NOW, announce(alex)).single())
            assertEquals(2, router.counters.value.broadcastSendersEvicted, "the pool of neighbours is empty")
        }

    @Test
    fun aReplayIsRefusedAtTheExactEdgeOfTheWindow() =
        runTest(UnconfinedTestDispatcher()) {
            // R5 (a): stamped exactly 15 min ahead, replayed exactly 30 min after receipt.
            val (announce) = frames(alex, NOW + 15 * 60_000L, announce(alex))
            val links = FakeLinks(me.self)
            val link = links.ready(1, alex.self)
            val router =
                DefaultMeshRouter(
                    me.self,
                    links,
                    backgroundScope,
                    { mono },
                    { wall },
                    counting(),
                    me,
                    FakeCrypto,
                    FakeGate(),
                )
            links.deliver(link, announce)
            mono += 30 * 60_000L
            wall += 30 * 60_000L
            links.deliver(link, announce)
            assertEquals(1, router.counters.value.packetsIn)
            assertEquals(1, router.counters.value.broadcastDedupDrops)
        }

    @Test
    fun aReplayIsRefusedAfterOurWallClockWasSetBack() =
        runTest(UnconfinedTestDispatcher()) {
            // R5 (b): 31 min by the monotonic clock, but the packet is only 5 min old by the wall clock.
            val (announce, message) = frames(alex, NOW + 14 * 60_000L, announce(alex), live(1))
            val links = FakeLinks(me.self)
            val link = links.ready(1, alex.self)
            val router =
                DefaultMeshRouter(
                    me.self,
                    links,
                    backgroundScope,
                    { mono },
                    { wall },
                    counting(),
                    me,
                    FakeCrypto,
                    FakeGate(),
                )
            links.deliver(link, announce)
            links.deliver(link, message)
            mono += 31 * 60_000L
            wall += 21 * 60_000L // set back by 10 min meanwhile
            links.deliver(link, message)
            assertEquals(2, router.counters.value.packetsIn)
            assertEquals(1, router.counters.value.broadcastDedupDrops)
        }

    @Test
    fun heldMessagesOfANeighbourAreReleasedIntoTheInRangePoolWhileTheSharedOneIsFull() =
        runTest(UnconfinedTestDispatcher()) {
            // Review 1.2, T2 (mutant S2d).
            val (alexAnnounce, alexLive) = frames(alex, NOW, announce(alex), live(1))
            val links = FakeLinks(me.self)
            val link = links.ready(1, alex.self)
            val router =
                DefaultMeshRouter(
                    me.self,
                    links,
                    backgroundScope,
                    { mono },
                    { wall },
                    counting(),
                    me,
                    FakeCrypto,
                    FakeGate(),
                )
            val got = mutableListOf<ReceivedBroadcast>()
            backgroundScope.launch { router.broadcasts.collect { if (it.sender == alex.self) got += it } }
            for (t in 0 until 16) { // strangers with no link fill the shared pool
                val throwaway = FakeIdentity(500 + t)
                for (frame in
                    frames(throwaway, NOW, announce(throwaway), *Array(1_023) { live(100_000 * (t + 1) + it) })) {
                    links.deliver(link, frame)
                }
            }

            links.deliver(link, alexLive) // held: no announce from Alex yet
            links.deliver(link, alexAnnounce)

            assertEquals(1, got.count { it is ReceivedBroadcast.LiveReceived }, "released into the in-range pool")
            assertEquals(0, router.counters.value.broadcastBudgetDrops)
        }

    @Test
    fun heldMessagesUseTheRangeAfterTheAnnounceWasDelivered() =
        runTest(UnconfinedTestDispatcher()) {
            // Review 1.2, T3: Alex's last link goes while the emit of his announce is suspended (a slow collector, the
            // buffer of 64 full). His held messages, released after it, go to the shared pool: the range from before
            // the
            // emit is stale.
            val alexFrames = frames(alex, NOW, announce(alex), *Array(8) { live(it) })
            val stranger = FakeIdentity(700)
            val strangerFrames = frames(stranger, NOW, announce(stranger), *Array(64) { live(900_000 + it) })
            val links = FakeLinks(me.self)
            val link = links.ready(1, alex.self)
            val router =
                DefaultMeshRouter(
                    me.self,
                    links,
                    backgroundScope,
                    { mono },
                    { wall },
                    counting(),
                    me,
                    FakeCrypto,
                    FakeGate(),
                )
            // The in-range pool 8 short of full: 15 x 1 024 + 1 016 on links Ready at once.
            for (t in 0 until 16) {
                val throwaway = FakeIdentity(500 + t)
                val own = links.ready(10L + t, throwaway.self)
                val count = if (t < 15) 1_023 else 1_015
                for (frame in
                    frames(throwaway, NOW, announce(throwaway), *Array(count) { live(100_000 * (t + 1) + it) })) {
                    links.deliver(own, frame)
                }
            }
            val slow = CompletableDeferred<Unit>()
            backgroundScope.launch { router.broadcasts.collect { slow.await() } }
            for (frame in alexFrames.drop(1)) links.deliver(link, frame) // 8 held
            for (frame in strangerFrames) links.deliver(link, frame) // 1 taken by the slow collector, 64 buffered
            backgroundScope.launch { links.deliver(link, alexFrames[0]) } // its emit suspends: the buffer is full
            links.gone(link) // Alex leaves range now
            slow.complete(Unit) // the emit resumes, then the held messages are released

            val late = FakeIdentity(600)
            links.deliver(links.ready(30, late.self), frames(late, NOW, announce(late)).single())

            assertEquals(
                0,
                router.counters.value.broadcastSendersEvicted,
                "Alex's 8 held messages are not in the in-range pool",
            )
            assertEquals(16_376 + 1 + 8 + 65 + 1, router.counters.value.packetsIn, "everything delivered")
        }

    @Test
    fun shortLinksStopAtTheHardCapOfTheSeenSetAndReplaysStayRefused() =
        runTest(UnconfinedTestDispatcher()) {
            // Review 1.2, T1, the probe inverted with a small set (capacity 64, 16 per sender, cap 256): short links
            // with throwaway hints move their entries to the shared pool; at the cap the newest sender is evicted
            // whole.
            val (alexAnnounce, alexLive) = frames(alex, NOW, announce(alex), live(1))
            val links = FakeLinks(me.self)
            val link = links.ready(1, alex.self)
            val seen = BroadcastSeenSet(capacity = 64, perSender = 16)
            val router =
                DefaultMeshRouter(
                    me.self,
                    links,
                    backgroundScope,
                    { mono },
                    { wall },
                    counting(),
                    me,
                    FakeCrypto,
                    FakeGate(),
                    seen,
                )
            links.deliver(link, alexAnnounce)

            val sent =
                (0 until 20).map { t ->
                    val throwaway = FakeIdentity(500 + t)
                    val short = links.ready(10L + t, throwaway.self)
                    val frames =
                        frames(throwaway, NOW, announce(throwaway), *Array(15) { live(100_000 * (t + 1) + it) })
                    for (frame in frames) {
                        links.deliver(short, frame)
                        assertTrue(seen.size <= 256, "the set stays at or under its cap")
                    }
                    links.gone(short)
                    frames
                }

            val c = router.counters.value
            assertTrue(c.broadcastSendersEvicted > 0)
            assertEquals(0, c.broadcastSetFullDrops + c.broadcastBudgetDrops + c.broadcastBudgetDropsInRange)
            links.deliver(link, sent[0][1])
            assertEquals(
                1,
                router.counters.value.broadcastDedupDrops,
                "the first throwaway is oldest: kept, a duplicate",
            )
            links.deliver(link, sent[18][1])
            assertEquals(1, router.counters.value.evictedReplayDrops, "an evicted throwaway's replay is still refused")
            links.deliver(link, alexLive)
            assertEquals(c.packetsIn + 1, router.counters.value.packetsIn, "Alex, seen first, is never the one evicted")
        }

    @Test
    fun sixteenConcurrentThrowawayLinksCannotPushOutANeighbourSeenFirst() =
        runTest(UnconfinedTestDispatcher()) {
            // Ruslan's rule: 16 throwaway identities on links Ready at once fill the in-range pool; the newest go
            // first.
            val alexFrames = frames(alex, NOW, announce(alex), *Array(11) { live(it) })
            val links = FakeLinks(me.self)
            val link = links.ready(1, alex.self)
            val router =
                DefaultMeshRouter(
                    me.self,
                    links,
                    backgroundScope,
                    { mono },
                    { wall },
                    counting(),
                    me,
                    FakeCrypto,
                    FakeGate(),
                )
            val got = mutableListOf<ReceivedBroadcast>()
            backgroundScope.launch { router.broadcasts.collect { if (it.sender == alex.self) got += it } }
            for (frame in alexFrames.dropLast(1)) links.deliver(link, frame) // seen first: announce + 10

            val throwawayFrames =
                (0 until 16).map { t ->
                    val throwaway = FakeIdentity(500 + t)
                    val own = links.ready(10L + t, throwaway.self) // all stay Ready
                    frames(throwaway, NOW, announce(throwaway), *Array(1_023) { live(100_000 * (t + 1) + it) }).also {
                        for (frame in it) links.deliver(own, frame)
                    }
                }
            assertTrue(router.counters.value.broadcastSendersEvicted > 0, "the in-range pool overflowed")

            links.deliver(link, alexFrames.last())
            assertEquals(11, got.count { it is ReceivedBroadcast.LiveReceived }, "Alex's new text after the flood")
            links.deliver(link, alexFrames[1])
            assertEquals(
                1,
                router.counters.value.broadcastDedupDrops,
                "Alex's entries were kept: his replay is a duplicate",
            )
            // The 16th throwaway found the pool full and evicted the newest one before it (the 15th), not Alex.
            assertEquals(1, router.counters.value.broadcastSendersEvicted)
            links.deliver(link, throwawayFrames[14][1])
            assertEquals(1, router.counters.value.evictedReplayDrops, "an evicted throwaway's replay is still refused")
        }

    @Test
    fun aKnownPeerIsNeverEvictedEvenWhenItIsTheNewest() =
        runTest(UnconfinedTestDispatcher()) {
            // AnnounceGate.isKnownPeer: Kim appears after the throwaways (the newest), but has chat history.
            val kim = FakeIdentity(42)
            val kimFrames = frames(kim, NOW, announce(kim), *Array(1_023) { live(it) })
            val links = FakeLinks(me.self)
            val gate = FakeGate().apply { known = setOf(kim.self) }
            val router =
                DefaultMeshRouter(me.self, links, backgroundScope, { mono }, { wall }, counting(), me, FakeCrypto, gate)
            val throwawayFrames =
                (0 until 15).map { t -> // 15 x 1 024 in range
                    val throwaway = FakeIdentity(500 + t)
                    val own = links.ready(10L + t, throwaway.self)
                    frames(throwaway, NOW, announce(throwaway), *Array(1_023) { live(100_000 * (t + 1) + it) }).also {
                        for (frame in it) links.deliver(own, frame)
                    }
                }
            val kimLink = links.ready(1, kim.self)
            for (frame in kimFrames) links.deliver(kimLink, frame) // the in-range pool is full now
            assertEquals(0, router.counters.value.broadcastSendersEvicted)

            val late = FakeIdentity(600) // newer still, on its own link: it needs room in the in-range pool
            links.deliver(links.ready(30, late.self), frames(late, NOW, announce(late)).single())

            assertEquals(1, router.counters.value.broadcastSendersEvicted)
            links.deliver(kimLink, kimFrames[1])
            assertEquals(1, router.counters.value.broadcastDedupDrops, "Kim kept: a duplicate, not an evicted replay")
            links.deliver(kimLink, throwawayFrames[14][1])
            assertEquals(1, router.counters.value.evictedReplayDrops, "the newest throwaway went instead")
        }

    @Test
    fun aStaleAnnounceIsRecordedOnlyIfThereIsRoomAndEvictsNobody() =
        runTest(UnconfinedTestDispatcher()) {
            // Re-review 5, U3: an announce that changes nothing (equal or lower sequence) is not worth an eviction.
            val (newer, older) =
                frames(alex, NOW, Announce("x", alex.noiseStaticKey, alex.signingKey, 2), announce(alex))
            val links = FakeLinks(me.self)
            val link = links.ready(1, alex.self)
            val seen = BroadcastSeenSet(capacity = 4, perSender = 4)
            val router =
                DefaultMeshRouter(
                    me.self,
                    links,
                    backgroundScope,
                    { mono },
                    { wall },
                    counting(),
                    me,
                    FakeCrypto,
                    FakeGate(),
                    seen,
                )
            links.deliver(link, newer)
            val throwaway = FakeIdentity(500)
            val own = links.ready(10, throwaway.self)
            for (frame in frames(throwaway, NOW, announce(throwaway), live(1), live(2))) links.deliver(
                own,
                frame,
            ) // pool full

            links.deliver(link, older) // a replayed older announce of a real neighbour

            assertEquals(1, router.counters.value.staleAnnounceDrops)
            assertEquals(0, router.counters.value.broadcastSendersEvicted, "nobody evicted for it")
            assertEquals(4, seen.size, "not recorded: no room")
        }
}
