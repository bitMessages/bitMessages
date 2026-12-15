package com.yet1other.bit.transport.link

import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SendResult
import com.yet1other.bit.transport.TrafficClass
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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
        assertTrue(relayed.drop(64).all { it == SendResult.QueueFull }, "the newest are refused, so nothing accepted is lost")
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
        val flooded = (100 until 170).map { from.links.send(link, Channel.Mesh, PairAir.frame(it), TrafficClass.Flooded) }
        val own = (200 until 210).map { from.links.send(link, Channel.Mesh, PairAir.frame(it), TrafficClass.Directed) }
        assertEquals(64, flooded.count { it == SendResult.Queued }, "bounded on its own")
        assertTrue((relayed + own).all { it == SendResult.Queued })
        advanceTimeBy(10_000)
        val got = to.inbound.map { (_, f) -> (f.bytes[0].toInt() and 0xFF) or ((f.bytes[1].toInt() and 0xFF) shl 8) }
        assertTrue(got.indexOf(209) < got.indexOf(101), "to the neighbor first: $got")
        assertTrue(got.indexOf(163) < got.indexOf(1), "relayed last: $got")
    }
}
