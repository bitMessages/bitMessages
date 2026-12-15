package com.yet1other.bit.messaging.sim

import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.PeerDirectory
import com.yet1other.bit.mesh.Reachability
import com.yet1other.bit.protocol.LinkPeerDirectory
import com.yet1other.bit.testing.Impairment
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes

/** Delivery over many hops (M3 step 3.6). The directory is a fake until 3.4: the links, plus [view] for the far peers. */
class HopChainSimTest {

    private fun directory(view: StateFlow<Map<PeerId, Reachability>>, self: () -> PeerId) = { mesh: MeshRouter, owner: CoroutineScope ->
        val near = LinkPeerDirectory(mesh.neighborLinks, owner)
        object : PeerDirectory {
            override val reachability = combine(near.reachability, view) { links, far -> (far - self()) + links }
                .stateIn(owner, SharingStarted.Eagerly, emptyMap())
        }
    }

    @Test
    fun aChainOf7HopsDeliversEveryTextExactlyOnceWithLossOnTheLinks() = runTest(timeout = 10.minutes) {
        // N0 ... N7 in a line, each in range of its two neighbors only: 7 hops, 6 relays (MAX_TTL 7).
        val air = SimAir(backgroundScope, 23) { testScheduler.currentTime }
        val names = List(8) { "N$it" }
        for (i in names.indices) for (j in i + 2 until names.size) air.setInRange(names[i], names[j], false)
        val view = MutableStateFlow<Map<PeerId, Reachability>>(emptyMap())
        val nodes = ArrayList<SimNode>()
        names.forEachIndexed { i, name ->
            val ends = i == 0 || i == names.lastIndex
            nodes += SimNode(name, air, this, 23L * 31 + i, directory = if (ends) directory(view) { nodes[i].self } else null)
        }
        nodes.forEach { it.start() }
        awaitUntil("the chain is linked", maxMs = 120_000) {
            (0 until nodes.lastIndex).all { nodes[it + 1].self in nodes[it].runtime.nearby.value }
        }
        val a = nodes.first()
        val b = nodes.last()
        view.value = mapOf(a.self to Reachability.ViaHops(6), b.self to Reachability.ViaHops(6))
        air.impairment = Impairment(loss = 0.05, duplicate = 0.02, reorder = 0.02)

        val texts = List(6) { "t$it" }
        texts.forEach { a.send(a.chatWith(b), it) }
        b.send(b.chatWith(a), "back")
        awaitUntil("every text Delivered", maxMs = 15 * 60_000L, stepMs = 1_000) {
            a.sentStatus().values.all { it == "DELIVERED" } && b.sentStatus()["back"] == "DELIVERED"
        }
        assertEquals(texts, b.received().sorted(), "each once at B")
        assertEquals(listOf("back"), a.received())
        assertEquals(true, nodes[3].runtime.diagnostics().mesh.relayedPackets > 0, "through the middle of the chain")
        assertEquals(true, air.lostWrites > 0, "with loss")
    }
}
