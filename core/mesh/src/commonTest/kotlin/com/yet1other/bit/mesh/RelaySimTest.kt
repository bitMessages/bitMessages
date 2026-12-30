package com.yet1other.bit.mesh

import com.yet1other.bit.common.bytes.readLongAt
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.testing.Impairment
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.TrafficClass
import com.yet1other.bit.transport.link.DefaultLinkManager
import com.yet1other.bit.transport.link.LinkBudget
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/** Directed packets over several phones: real routers and link managers on the simulated air (no session layer). */
@OptIn(ExperimentalCoroutinesApi::class)
class RelaySimTest {

    /** Phones 0 until [size]; only the pairs of [near] are in range. */
    private class Sim(private val test: TestScope, size: Int, near: Set<Pair<Int, Int>>, seed: Long = 1) {
        val air = SimAir(test.backgroundScope, seed) { test.currentTime }
        private val random = Random(seed)
        private val near = near.map { setOf(it.first, it.second) }.toSet()
        val phones: List<Phone>

        init {
            air.impairment = Impairment(maxSegment = 2_048) // one write is one frame
            for (a in 0 until size) for (b in 0 until a) air.setInRange("$a", "$b", setOf(a, b) in this.near)
            phones = List(size) { Phone(it) }
        }

        inner class Phone(val index: Int) {
            val id = PeerId(index + 1L)
            private val bytes = RandomBytes { random.nextBytes(it) }
            val links =
                DefaultLinkManager(
                    id,
                    air.radio("$index"),
                    test.backgroundScope,
                    { test.currentTime },
                    bytes,
                    budget = LinkBudget(central = 8),
                )
            val router =
                DefaultMeshRouter(
                    id,
                    links,
                    test.backgroundScope,
                    { test.currentTime },
                    { NOW + test.currentTime },
                    bytes,
                )

            /** Number, hops and arrival time of every packet the router handed up. */
            val got = mutableListOf<Triple<Long, Int, Long>>()
            val acked = HashSet<Long>()

            init {
                test.backgroundScope.launch {
                    router.received.collect {
                        got += Triple(it.payload.readLongAt(0), it.hops, test.currentTime)
                        router.ackOpened(it, EPOCH)
                    }
                }
                test.backgroundScope.launch { router.hopAcks.collect { acked += it.packetIds } }
                // In place of the session layer: every link is bound as soon as it is Ready.
                test.backgroundScope.launch { router.neighborLinks.collect(router::setBound) }
                links.start()
            }

            val counters
                get() = router.counters.value

            fun send(to: Phone, number: Long, size: Int = 200): MeshSendResult =
                router.sendDirected(to.id, PacketType.NoiseTransport, payload(number, size))

            /** Sends until a neighbor hop-acks it, as the Outbox does after its 5 s timeout (ADR-028). */
            fun sendUntilAcked(to: Phone, number: Long) =
                test.backgroundScope.launch {
                    repeat(10) {
                        val sent = send(to, number)
                        delay(5_000)
                        if (sent is MeshSendResult.Sent && sent.packetIds.all { it.value in acked }) return@launch
                    }
                }
        }

        operator fun get(i: Int) = phones[i]

        fun run(ms: Long) = test.advanceTimeBy(ms)

        /**
         * Waits until every phone has one link to each phone in range, for 10 s: both open one at the same time, and
         * closing the duplicate can take the good one along for a moment (m3-phase3-plan, decision 2).
         */
        fun linked(): Sim {
            var steady = 0
            repeat(300) {
                steady =
                    if (
                        phones.all { p ->
                            val want = near.filter { p.index in it }.map { phones[(it - p.index).single()].id }.toSet()
                            p.router.neighbors.value == want && p.links.state.value.links.size == want.size
                        }
                    )
                        steady + 1
                    else 0
                if (steady == 10) return this
                run(1_000)
            }
            throw AssertionError("links not up: ${phones.map { it.router.neighbors.value.size }}")
        }

        fun total(of: MeshCounters.() -> Long): Long = phones.sumOf { it.counters.of() }
    }

    private fun chain(size: Int) = (1 until size).map { it - 1 to it }.toSet()

    private fun TestScope.chainDelivers(relays: Int, hops: Int = relays) {
        val sim = Sim(this, relays + 2, chain(relays + 2)).linked()
        val last = sim.phones.last()
        repeat(20) {
            sim[0].send(last, it.toLong())
            last.send(sim[0], it.toLong())
            sim.run(300)
        }
        sim[0].send(last, 100, size = 4_000)
        sim.run(5_000)
        val want = (0L until 20) + 100L
        assertEquals(want, last.got.map { it.first })
        assertEquals(want - 100L, sim[0].got.map { it.first })
        assertEquals(setOf(hops), last.got.map { it.second }.toSet())
        assertEquals(0, sim.total { relayResends + relayUnacked + relayDuplicateDrops })
        // 45 packets, the long one in 5 fragments, once per relay and no write more.
        assertEquals(45L * relays, sim.total { relayedPackets })
        assertEquals(45L * relays, sim.total { relayedFrames })
    }

    @Test fun aChainOfThreeRelaysDeliversBothWays() = runTest { chainDelivers(3) }

    @Test fun aChainOfSevenRelaysIsTheLimit() = runTest { chainDelivers(7) }

    @Test
    fun onePhoneBeyondTheLimitGetsNothing() = runTest {
        val sim = Sim(this, 10, chain(10)).linked()
        sim[0].send(sim[9], 1)
        sim[1].send(sim[9], 2)
        sim.run(60_000)
        assertEquals(listOf(2L), sim[9].got.map { it.first })
        assertTrue(sim.total { relayTtlDrops } >= 1)
    }

    @Test
    fun inARingEachPhoneForwardsAPacketOnce() = runTest {
        val ring = (0 until 8).map { it to (it + 1) % 8 }.toSet()
        val sim = Sim(this, 8, ring).linked()
        repeat(10) {
            sim[0].send(sim[4], it.toLong())
            sim.run(500)
        }
        sim.run(60_000)
        assertEquals((0L until 10).toList(), sim[4].got.map { it.first }, "once each")
        sim.phones.forEach {
            assertTrue(it.counters.relayedPackets <= 10, "phone ${it.index}: ${it.counters.relayedPackets}")
        }
        assertEquals(0, sim.total { relayResends })
        val frames = sim.total { relayedFrames }
        sim.run(120_000)
        assertEquals(frames, sim.total { relayedFrames }, "the traffic ended")
    }

    @Test
    fun inAFullMeshWithANobodyAsRecipientEachPhoneForwardsOnce() = runTest {
        val full = (0 until 6).flatMap { a -> (0 until a).map { it to a } }.toSet()
        val sim = Sim(this, 6, full).linked()
        repeat(10) {
            sim[0].router.sendDirected(PeerId(999), PacketType.NoiseTransport, payload(it.toLong(), 200))
            sim.run(500)
        }
        sim.run(60_000)
        sim.phones.drop(1).forEach { assertEquals(10, it.counters.relayedPackets) }
        assertEquals(0, sim[0].counters.relayedPackets)
        assertEquals(5L * 4 * 10, sim.total { relayedFrames }, "5 relays, each to all but the link it came from")
        // A neighbor is reached on its link only.
        sim[1].send(sim[2], 1)
        sim.run(5_000)
        assertEquals(200, sim.total { relayedFrames })
        assertEquals(1, sim[2].got.size)
    }

    @Test
    fun aChainWithLossDuplicatesAndReorderDeliversEverything() = runTest {
        val sim = Sim(this, 5, chain(5), seed = 7).linked()
        sim.air.impairment = Impairment(loss = 0.1, duplicate = 0.1, reorder = 0.2, maxSegment = 2_048)
        repeat(60) {
            sim[0].sendUntilAcked(sim[4], it.toLong())
            sim.run(400)
        }
        sim.run(90_000)
        assertEquals((0L until 60).toSet(), sim[4].got.map { it.first }.toSet())
        assertTrue(sim.air.lostWrites > 0 && sim.air.duplicatedWrites > 0)
        assertTrue(sim.total { relayResends } > 0, "the relays made up for the loss")
    }

    @Test
    fun whenARelayDisappearsTrafficGoesOnThroughTheOther() = runTest {
        // 0 - 1 - {2, 3} - 4
        val sim = Sim(this, 5, setOf(0 to 1, 1 to 2, 1 to 3, 2 to 4, 3 to 4)).linked()
        repeat(40) {
            if (it == 15) sim.air.crash("2")
            sim[0].send(sim[4], it.toLong())
            sim.run(250)
        }
        sim.run(30_000)
        assertEquals((0L until 40).toList(), sim[4].got.map { it.first })
    }

    @Test
    fun aRelayThatLostItsNextPhoneSendsAgainThroughANewOne() = runTest {
        // 0 - 1 - 2 - 4 first; 3 can replace 2 but comes into range of 1 only after 2 died with the packet.
        val sim = Sim(this, 5, setOf(0 to 1, 1 to 2, 2 to 4, 1 to 3, 3 to 4)).linked()
        sim.air.setInRange("1", "3", false)
        sim.run(100)
        sim[0].send(sim[4], 1)
        repeat(200) { if (sim[1].counters.relayedPackets == 0L) sim.run(1) }
        sim.air.crash("2")
        sim.air.setInRange("1", "3", true)
        sim.run(30_000)
        assertEquals(listOf(1L), sim[4].got.map { it.first })
        assertTrue(sim[1].counters.relayResends >= 1)
    }

    @Test
    fun aFloodingNeighborDoesNotStarveOurTraffic() = runTest {
        // 0 floods through 1 to 2 under a new name each time; 1 writes to 2 itself.
        val sim = Sim(this, 3, chain(3)).linked()
        sim.air.impairment = Impairment(maxSegment = 2_048, writeDelayMs = 30) // a slow link
        val start = currentTime
        backgroundScope.launch {
            var n = 0L
            while (true) {
                repeat(20) {
                    val forged =
                        MeshPacket(
                            PacketType.NoiseTransport,
                            7,
                            0,
                            false,
                            false,
                            NOW + currentTime,
                            PacketId(++n),
                            PeerId(10_000 + n),
                            sim[2].id,
                            payload(-n, 200),
                            null,
                        )
                    sim[0]
                        .links
                        .send(
                            sim[0].router.neighborLinks.value.getValue(sim[1].id),
                            Channel.Mesh,
                            PacketCodec.encode(forged),
                            TrafficClass.Directed,
                        )
                }
                delay(100)
            }
        }
        val sentAt = HashMap<Long, Long>()
        repeat(60) {
            sentAt[it.toLong()] = currentTime
            assertIs<MeshSendResult.Sent>(sim[1].send(sim[2], it.toLong()))
            sim.run(500)
        }
        sim.run(2_000)
        val own = sim[2].got.filter { it.first >= 0 }
        assertEquals((0L until 60).toList(), own.map { it.first })
        val slowest = own.maxOf { it.third - sentAt.getValue(it.first) }
        assertTrue(slowest <= 150, "ours wait for one relayed frame at most: $slowest ms")
        val limit = 120 + 20 * (currentTime - start) / 1_000 + 1
        assertTrue(
            sim[1].counters.relayedPackets in 1..limit,
            "${sim[1].counters.relayedPackets} relayed, limit $limit",
        )
        assertTrue(sim[1].counters.relayNeighborLimitDrops > 0, "${sim[1].counters}")
    }

    private companion object {
        const val NOW = 1_800_000_000_000L
        const val EPOCH = 7

        fun payload(number: Long, size: Int) =
            ByteArray(size).also { b ->
                for (i in 0 until 8) b[i] = (number shr (56 - 8 * i)).toByte()
            }
    }
}
