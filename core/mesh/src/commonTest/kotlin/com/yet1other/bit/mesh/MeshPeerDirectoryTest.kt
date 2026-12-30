package com.yet1other.bit.mesh

import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.mesh.wire.SignedBroadcast
import com.yet1other.bit.transport.HopAck
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** Who is shown, how far, and when it changes (architecture §4.1, the 10 s rule). */
@OptIn(ExperimentalCoroutinesApi::class)
class MeshPeerDirectoryTest {

    private class FakeMesh : MeshRouter {
        override val broadcasts = MutableSharedFlow<ReceivedBroadcast>()
        override val neighborLinks = MutableStateFlow<Map<PeerId, LinkId>>(emptyMap())
        override val neighbors = MutableStateFlow<Set<PeerId>>(emptySet())
        override val received = emptyFlow<ReceivedPacket>()
        override val counters = MutableStateFlow(MeshCounters())
        override val hopAcks = emptyFlow<HopAck>()
        override val written = emptyFlow<Long>()

        override fun ackOpened(packet: ReceivedPacket, epoch: Int) = Unit

        override fun sendDirected(to: PeerId, type: PacketType, payload: ByteArray, padded: Boolean) =
            MeshSendResult.NoRoute

        override fun broadcast(payload: SignedBroadcast) = BroadcastResult.NoNeighbors

        override fun setAnnounce(announce: Announce) = Unit

        override fun announceOn(link: LinkId) = BroadcastResult.NoNeighbors
    }

    private val mesh = FakeMesh()
    private val sam = PeerId(10)
    private val relay = PeerId(20)

    private fun TestScope.directory(capacity: Int = 1_024, known: Set<PeerId> = emptySet()) =
        MeshPeerDirectory(mesh, backgroundScope, { currentTime }, { WALL + currentTime }, capacity) { it in known }
            .also { runCurrent() }

    private fun TestScope.links(peers: Set<PeerId>) {
        mesh.neighborLinks.value = peers.associateWith { LinkId(it.value) }
        runCurrent()
    }

    private suspend fun TestScope.hear(peer: PeerId, hops: Int) {
        val announce = Announce("n", ByteArray(32), ByteArray(32), 1)
        mesh.broadcasts.emit(
            ReceivedBroadcast.AnnounceReceived(peer, PacketId(0), hops, LinkId(20), WALL + currentTime, announce),
        )
        runCurrent()
    }

    private fun TestScope.pass(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test
    fun aPeerGoesFromNearToFarAndAway() = runTest {
        val directory = directory()
        assertNull(directory.reachability.value[sam], "never heard of")
        links(setOf(relay, sam))
        assertEquals(Reachability.Nearby, directory.reachability.value[sam], "a link shows at once")
        pass(5_000)
        links(setOf(relay))
        hear(sam, hops = 2)
        pass(9_999)
        assertEquals(Reachability.Nearby, directory.reachability.value[sam], "not yet")
        pass(1)
        assertEquals(Reachability.ViaHops(2), directory.reachability.value[sam])
        pass(MeshPeerDirectory.SILENT_MS - 10_001)
        assertEquals(Reachability.ViaHops(2), directory.reachability.value[sam], "a slow battery profile is not gone")
        pass(1)
        assertEquals(Reachability.OutOfRange(WALL + 5_000), directory.reachability.value[sam])
        hear(sam, hops = 1)
        assertEquals(Reachability.ViaHops(1), directory.reachability.value[sam], "back at once")
        links(setOf(relay, sam))
        assertEquals(Reachability.Nearby, directory.reachability.value[sam])
    }

    @Test
    fun aLinkThatComesBackWithin10SecondsChangesNothing() = runTest {
        val directory = directory()
        links(setOf(relay, sam))
        val shown = mutableListOf<Reachability?>()
        backgroundScope.launch { directory.reachability.collect { shown += it[sam] } }
        repeat(5) {
            links(setOf(relay))
            pass(9_000)
            links(setOf(relay, sam))
            pass(9_000)
        }
        assertEquals(listOf<Reachability?>(Reachability.Nearby), shown)
    }

    @Test
    fun onePacketOverALongerPathChangesNothingAndALastingDetourDoes() = runTest {
        val directory = directory()
        links(setOf(relay))
        hear(sam, hops = 2)
        repeat(4) { // a longer path comes first now and then
            pass(15_000)
            hear(sam, hops = if (it % 2 == 0) 4 else 2)
        }
        assertEquals(Reachability.ViaHops(2), directory.reachability.value[sam])
        repeat(5) {
            pass(15_000)
            hear(sam, hops = 4)
        }
        assertEquals(Reachability.ViaHops(4), directory.reachability.value[sam])
        hear(sam, hops = 1)
        pass(9_999)
        assertEquals(Reachability.ViaHops(4), directory.reachability.value[sam])
        pass(1)
        assertEquals(Reachability.ViaHops(1), directory.reachability.value[sam], "a shorter one after 10 s")
    }

    @Test
    fun aLostNeighborCountsAsOneRelayAwayUntilARelayedAnnounceTellsMore() = runTest {
        val directory = directory()
        links(setOf(relay, sam))
        hear(sam, hops = 0)
        links(setOf(relay))
        pass(10_000)
        assertEquals(Reachability.ViaHops(1), directory.reachability.value[sam])
        hear(sam, hops = 3)
        pass(10_000)
        assertEquals(
            Reachability.ViaHops(3),
            directory.reachability.value[sam],
            "its own announce over the old link does not count",
        )
    }

    @Test
    fun withNoLinkAtAllNobodyIsReachableAndAllComeBackWithTheNextLink() = runTest {
        val directory = directory()
        links(setOf(relay))
        hear(sam, hops = 2)
        pass(1_000)
        links(emptySet())
        pass(9_999)
        assertEquals(2, directory.reachability.value.values.count { it.isReachable })
        pass(1)
        assertEquals(0, directory.reachability.value.values.count { it.isReachable })
        pass(30_000)
        links(setOf(relay))
        assertEquals(
            Reachability.ViaHops(2),
            directory.reachability.value[sam],
            "heard 41 s ago: no need to wait for its next announce",
        )
    }

    @Test
    fun aFloodOfNamesPushesOutNobodyWhoIsHere() = runTest {
        val friend = PeerId(77)
        val late = PeerId(78)
        val directory = directory(capacity = 8, known = setOf(friend, late))
        links(setOf(relay))
        hear(friend, hops = 1)
        pass(MeshPeerDirectory.SILENT_MS) // out of range now
        hear(sam, hops = 2)
        repeat(50) { hear(PeerId(1_000L + it), hops = 1) }
        assertEquals(8, directory.reachability.value.size)
        assertEquals(setOf(relay, friend, sam), directory.reachability.value.keys.filter { it.value < 1_000 }.toSet())
        hear(late, hops = 3)
        assertEquals(Reachability.ViaHops(3), directory.reachability.value[late], "a peer the user knows finds a place")
        links(setOf(relay, PeerId(79)))
        assertEquals(Reachability.Nearby, directory.reachability.value[PeerId(79)], "a neighbor too")
        assertTrue(sam in directory.reachability.value && directory.reachability.value.size == 8)
        pass(MeshPeerDirectory.SILENT_MS)
        hear(PeerId(5_000), hops = 1)
        assertTrue(PeerId(5_000) in directory.reachability.value, "those who are gone make room")
        assertEquals(8, directory.reachability.value.size)
    }

    @Test
    fun twoNewNeighborsAtOnceBothFindAPlaceInAFullDirectory() = runTest {
        val directory = directory(capacity = 8)
        links(setOf(relay))
        repeat(50) { hear(PeerId(1_000L + it), hops = 1) }
        links(setOf(relay, PeerId(78), PeerId(79)))
        assertEquals(
            setOf(relay, PeerId(78), PeerId(79)),
            directory.reachability.value.filterValues { it is Reachability.Nearby }.keys,
        )
        assertEquals(8, directory.reachability.value.size)
    }

    @Test
    fun theTenSecondsStartAgainWhenTheNewDistanceChangesItself() = runTest {
        val directory = directory()
        links(setOf(relay))
        hear(sam, hops = 5)
        pass(1_000)
        hear(sam, hops = 3)
        pass(8_000)
        hear(sam, hops = 2)
        pass(9_999)
        assertEquals(Reachability.ViaHops(5), directory.reachability.value[sam], "2 has not held yet")
        pass(1)
        assertEquals(Reachability.ViaHops(2), directory.reachability.value[sam])
    }

    private companion object {
        const val WALL = 1_800_000_000_000L
    }
}
