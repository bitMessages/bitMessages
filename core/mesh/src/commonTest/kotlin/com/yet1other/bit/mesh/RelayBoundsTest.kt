package com.yet1other.bit.mesh

import com.yet1other.bit.mesh.wire.FragmentPayload
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/** What a relay remembers about strangers is bounded and goes away (review 3.2, finding 6). */
@OptIn(ExperimentalCoroutinesApi::class)
class RelayBoundsTest {

    private val links = FakeLinks(PeerId(1))
    private val bob = PeerId(20)
    private val toBob = links.ready(2, bob)
    private var counters = MeshCounters()
    private var nextId = 0L

    private fun TestScope.relay(limits: RelayLimits) =
        Relay(
            PeerId(1),
            links,
            backgroundScope,
            { currentTime },
            limits,
            { emptyMap() },
            { counters = counters.it() },
            { _, _ -> },
        )

    private fun Relay.take(from: LinkId, sender: Long) {
        val packet =
            MeshPacket(
                PacketType.NoiseTransport,
                7,
                0,
                true,
                false,
                0,
                PacketId(++nextId),
                PeerId(sender),
                bob,
                ByteArray(50),
                null,
            )
        onPacket(packet, PacketCodec.encode(packet), from)
    }

    @Test
    fun allNeighborsTogetherHaveAtMostMaxPendingForwards() = runTest {
        val relay = relay(RelayLimits(maxPending = 10, maxPendingPerNeighbor = 4))
        for (n in 1L..5L) {
            val link = links.ready(100 + n, PeerId(100 + n))
            repeat(6) { relay.take(link, 1_000 + n) }
        }
        assertEquals(10, relay.sizes.third)
        assertEquals(30, counters.relayedPackets, "the others go out once, without a resend")
        advanceTimeBy(60_000)
        assertEquals(0, relay.sizes.third)
        assertEquals(20, counters.relayResends)
    }

    @Test
    fun senderSharesAreBoundedAndTheLeastRecentlyUsedGoes() = runTest {
        val relay = relay(RelayLimits(perSender = RelayLimits.Rate(1, 1), maxSenders = 3))
        val link = links.ready(1, PeerId(10))
        for (sender in 101L..103L) relay.take(link, sender)
        relay.take(link, 101) // refused, but used now
        assertEquals(1, counters.relaySenderLimitDrops)
        relay.take(link, 104) // 102 goes
        assertEquals(3, relay.sizes.second)
        relay.take(link, 101)
        assertEquals(2, counters.relaySenderLimitDrops, "101 was kept")
        relay.take(link, 102)
        assertEquals(2, counters.relaySenderLimitDrops, "102 starts again")
    }

    @Test
    fun sharesOfAGoneNeighborAreKeptUntilTheyAreFullAgain() = runTest {
        val relay = relay(RelayLimits())
        val link = links.ready(1, PeerId(10))
        relay.onLinks(links.links.value.values)
        relay.take(link, 10)
        links.gone(link)
        relay.onLinks(links.links.value.values)
        assertEquals(1 to 1, relay.sizes.let { it.first to it.second }, "a reconnect now gets no new burst")
        advanceTimeBy(1_000)
        relay.onLinks(links.links.value.values)
        assertEquals(0 to 0, relay.sizes.let { it.first to it.second })
    }

    @Test
    fun sharesOfANeighborThatIsHereStay() = runTest {
        val relay = relay(RelayLimits())
        relay.take(links.ready(1, PeerId(10)), 10)
        advanceTimeBy(60_000)
        relay.onLinks(links.links.value.values)
        assertEquals(1 to 1, relay.sizes.let { it.first to it.second })
    }

    private fun Relay.part(from: LinkId, id: Long, whole: Long, index: Int, count: Int = 9) {
        val payload = FragmentPayload(whole, index, count, PacketType.NoiseTransport, ByteArray(50)).encode()
        val packet =
            MeshPacket(PacketType.Fragment, 7, 0, false, false, 0, PacketId(id), PeerId(10), bob, payload, null)
        onPacket(packet, PacketCodec.encode(packet), from)
    }

    @Test
    fun refusedIdsOfOneLargePacketAreBoundedAndAResendIsStillDecidedAnew() = runTest {
        val relay = relay(RelayLimits(partsQueue = 20))
        val link = links.ready(1, PeerId(10))
        fun note(whole: Long) = (0 until 9).forEach { relay.part(link, whole * 100 + it, whole, it) }
        fun TestScope.manyIds(whole: Long, count: Int) =
            repeat(1_000) {
                advanceTimeBy(200)
                relay.part(link, 10_000 * whole + it, whole, it % count, count)
                assertTrue(relay.refusedKept <= count, "${relay.refusedKept} after $it")
            }
        links.stuck = setOf(toBob)
        note(1)
        note(2)
        manyIds(whole = 77, count = 70)
        note(3)
        assertEquals(18, counters.relayedPackets, "no room for the third")
        links.write()
        note(3)
        assertEquals(27, counters.relayedPackets, "the resend is decided anew")

        // Someone sends ever new ids under the very fragment id of a refused packet: it is whole one resend later.
        advanceTimeBy(60_000)
        links.stuck = setOf(toBob)
        note(4)
        note(5)
        note(6)
        assertEquals(45, counters.relayedPackets)
        manyIds(whole = 6, count = 9)
        links.write()
        note(6)
        note(6)
        assertEquals(54, counters.relayedPackets)
    }
}
