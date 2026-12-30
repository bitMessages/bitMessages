package com.yet1other.bit.mesh

import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.LiveMessage
import com.yet1other.bit.testing.Impairment
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.link.DefaultLinkManager
import com.yet1other.bit.transport.link.LinkBudget
import kotlin.random.Random
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime

/**
 * Phones with signing routers and real link managers on the simulated air, one write per frame; only the pairs of
 * [near] are in range. A phone that starts announces at once on each new link and every 15 s, as messaging does
 * (ADR-033 §5).
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class BroadcastSim(private val test: TestScope, size: Int, near: Set<Pair<Int, Int>>, seed: Long = 1) {
    val air = SimAir(test.backgroundScope, seed) { test.currentTime }
    private val random = Random(seed)
    val near = near.map { setOf(it.first, it.second) }.toMutableSet()
    val phones: List<Phone>

    init {
        air.impairment = Impairment(maxSegment = 2_048)
        for (a in 0 until size) for (b in 0 until a) air.setInRange("$a", "$b", setOf(a, b) in this.near)
        phones = List(size) { Phone(it) }
    }

    inner class Phone(val index: Int) {
        val identity = FakeIdentity(100 + index)
        val id = identity.self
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
                identity,
                FakeCrypto,
                FakeGate(),
            )
        val directory =
            MeshPeerDirectory(router, test.backgroundScope, { test.currentTime }, { NOW + test.currentTime })

        fun sees(other: Phone): Reachability? = directory.reachability.value[other.id]

        val got = mutableListOf<ReceivedBroadcast>()
        private var seq = 0L

        init {
            test.backgroundScope.launch { router.broadcasts.collect { got += it } }
            links.start()
        }

        val counters
            get() = router.counters.value

        fun texts() = got.filterIsInstance<ReceivedBroadcast.LiveReceived>().map { it.message.text }

        fun announce() = router.broadcast(Announce("p$index", identity.noiseStaticKey, identity.signingKey, ++seq))

        fun say(text: String) = router.broadcast(LiveMessage(bytes.next(16), text, null))
    }

    operator fun get(i: Int) = phones[i]

    fun run(ms: Long) = test.advanceTimeBy(ms)

    fun setInRange(a: Int, b: Int, inRange: Boolean) {
        if (inRange) near += setOf(a, b) else near -= setOf(a, b)
        air.setInRange("$a", "$b", inRange)
    }

    /** Waits until every phone has one link to each phone in range for 10 s (see [RelaySimTest]). */
    fun linked(): BroadcastSim {
        var steady = 0
        repeat(600) {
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

    /** Each phone announces every 15 s, at its own phase. */
    fun announcing(): BroadcastSim {
        for (p in phones) test.backgroundScope.launch {
            kotlinx.coroutines.delay(random.nextLong(AnnounceTiming.ANNOUNCE_INTERVAL_MS))
            while (true) {
                p.announce()
                kotlinx.coroutines.delay(AnnounceTiming.ANNOUNCE_INTERVAL_MS)
            }
        }
        return this
    }

    fun total(of: MeshCounters.() -> Long): Long = phones.sumOf { it.counters.of() }

    /** Broadcast frames written: the senders' own and the relayed ones (there is no directed traffic here). */
    fun frames(): Long = total { packetsOut + relayedBroadcastFrames }

    companion object {
        const val NOW = 1_800_000_000_000L

        fun chain(size: Int) = (1 until size).map { it - 1 to it }.toSet()
    }
}
