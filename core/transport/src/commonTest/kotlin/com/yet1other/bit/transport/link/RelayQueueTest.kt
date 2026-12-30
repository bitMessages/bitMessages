package com.yet1other.bit.transport.link

import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SendResult
import com.yet1other.bit.transport.TrafficClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/** Relayed frames have their own queue behind ours (§8.5). */
@OptIn(ExperimentalCoroutinesApi::class)
class RelayQueueTest {

    @Test
    fun aFullRelayQueueLeavesOurTrafficAloneAndOurFramesGoFirst() = runTest {
        val air = PairAir(backgroundScope) { currentTime }
        val from = air.Phone(air.central, PeerId(1))
        val to = air.Phone(air.peripheral, PeerId(2))
        while (from.ready() == null || to.ready() == null) advanceTimeBy(10)
        val link = from.ready()!!

        // More than both queues hold, with no time for the writer in between.
        val relayed = (0 until 100).map { from.links.send(link, Channel.Mesh, PairAir.frame(it), TrafficClass.Relay) }
        val own = (200 until 230).map { from.links.send(link, Channel.Mesh, PairAir.frame(it), TrafficClass.Directed) }

        assertEquals(64, relayed.count { it == SendResult.Queued })
        assertTrue(
            relayed.drop(64).all { it == SendResult.QueueFull },
            "the newest are refused, so nothing accepted is lost",
        )
        assertTrue(own.all { it == SendResult.Queued }, "our queue is untouched")

        advanceTimeBy(5_000)
        val got = to.inbound.map { (_, f) -> (f.bytes[0].toInt() and 0xFF) or ((f.bytes[1].toInt() and 0xFF) shl 8) }
        assertEquals(94, got.size, "every accepted frame arrives")
        // At most one relayed frame can be on its way already.
        assertTrue(got.indexOf(200) <= 1 && got.indexOf(229) <= 30, "ours first: $got")
    }

    @Test
    fun ourFramesForOtherPeersWaitBehindThoseForTheNeighborAndAheadOfRelayedOnes() = runTest {
        val air = PairAir(backgroundScope) { currentTime }
        val from = air.Phone(air.central, PeerId(1))
        val to = air.Phone(air.peripheral, PeerId(2))
        while (from.ready() == null || to.ready() == null) advanceTimeBy(10)
        val link = from.ready()!!
        val relayed = (0 until 10).map { from.links.send(link, Channel.Mesh, PairAir.frame(it), TrafficClass.Relay) }
        val flooded =
            (100 until 170).map { from.links.send(link, Channel.Mesh, PairAir.frame(it), TrafficClass.Flooded) }
        val own = (200 until 210).map { from.links.send(link, Channel.Mesh, PairAir.frame(it), TrafficClass.Directed) }
        assertEquals(64, flooded.count { it == SendResult.Queued }, "bounded on its own")
        assertTrue((relayed + own).all { it == SendResult.Queued })
        advanceTimeBy(10_000)
        val got = to.inbound.map { (_, f) -> (f.bytes[0].toInt() and 0xFF) or ((f.bytes[1].toInt() and 0xFF) shl 8) }
        assertTrue(got.indexOf(209) < got.indexOf(101), "to the neighbor first: $got")
        assertTrue(got.indexOf(163) < got.indexOf(1), "relayed last: $got")
    }

    private fun number(bytes: ByteArray) = (bytes[0].toInt() and 0xFF) or ((bytes[1].toInt() and 0xFF) shl 8)

    @Test
    fun aLargePacketIsQueuedWholeOrNotAndEverySmallFramePassesIt() = runTest {
        val air = PairAir(backgroundScope) { currentTime }
        val from = air.Phone(air.central, PeerId(1))
        val to = air.Phone(air.peripheral, PeerId(2))
        while (from.ready() == null || to.ready() == null) advanceTimeBy(10)
        val link = from.ready()!!
        val written = mutableListOf<Int>()
        val large =
            (0 until 7).map { n ->
                from.links.sendWhole(link, List(9) { PairAir.frame(100 * n + it) }, awaitedPacketId = null) {
                    written += 100 * n + it
                }
            }
        // The writer may have taken one already.
        val taken = large.count { it == SendResult.Queued }
        assertTrue(taken in 5..6, "$large")
        assertTrue(large.drop(taken).all { it == SendResult.QueueFull })
        for (cls in listOf(TrafficClass.Relay, TrafficClass.Flooded, TrafficClass.Directed)) {
            from.links.send(link, Channel.Mesh, PairAir.frame(1_000 + cls.ordinal), cls)
        }
        advanceTimeBy(20_000)
        val got = to.inbound.map { (_, f) -> number(f.bytes) }
        assertEquals(
            (0 until taken).flatMap { n -> List(9) { 100 * n + it } },
            got.filter { it < 1_000 },
            "in order, nothing of a refused one",
        )
        assertEquals(got.filter { it < 1_000 }, written)
        assertTrue(got.indexOfLast { it >= 1_000 } <= 4, "the small ones first: $got")
    }

    @Test
    fun relayedFragmentsAndOurLargePacketTakeTurnsAndRelayedTextsStopNeither() = runTest {
        val air = PairAir(backgroundScope) { currentTime }
        val from = air.Phone(air.central, PeerId(1))
        val to = air.Phone(air.peripheral, PeerId(2))
        while (from.ready() == null || to.ready() == null) advanceTimeBy(10)
        val link = from.ready()!!
        repeat(40) { from.links.send(link, Channel.Mesh, PairAir.frame(it), TrafficClass.Relay) }
        repeat(9) { from.links.send(link, Channel.Mesh, PairAir.frame(200 + it), TrafficClass.RelayedParts) }
        from.links.sendWhole(link, List(9) { PairAir.frame(300 + it) }, awaitedPacketId = null) {}
        advanceTimeBy(20_000)
        val got = to.inbound.map { (_, f) -> number(f.bytes) }
        assertEquals(58, got.size)
        val firstThirty = got.take(30)
        assertTrue(firstThirty.count { it in 200..208 } in 2..4 && firstThirty.count { it in 300..308 } in 2..4, "$got")
        assertTrue(firstThirty.count { it < 200 } >= 22, "texts have most of the room: $got")
    }
}
