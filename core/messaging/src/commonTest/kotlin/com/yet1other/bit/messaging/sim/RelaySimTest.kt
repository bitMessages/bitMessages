package com.yet1other.bit.messaging.sim

import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CoroutineScope
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.protocol.LinkPeerDirectory
import com.yet1other.bit.mesh.Reachability
import com.yet1other.bit.mesh.PeerDirectory
import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.testing.SimAir
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes

/** Three phones: A and B reach each other only through R. */
class RelaySimTest {
    @Test
    fun aPeerThatRestartedBehindARelayGetsTheNextTextAfterAMissedDeliveryAck() = runTest(timeout = 5.minutes) {
        // Review 3.5 finding 3: B restarts out of A's range. A keeps its session (heard within 3 min) and seals to keys
        // that B no longer has; B cannot say so. A's missed DELIVERY_ACK must start a handshake beside the session.
        val air = SimAir(backgroundScope, 7) { testScheduler.currentTime }
        val a = SimNode("A", air, this, 7 * 31 + 1).also { it.start() }
        val r = SimNode("R", air, this, 7 * 31 + 3).also { it.start() }
        val b = SimNode("B", air, this, 7 * 31 + 2).also { it.start() }
        awaitUntil("A and B have a session", maxMs = 60_000) {
            b.self in a.runtime.nearby.value && a.self in b.runtime.nearby.value
        }
        val chat = a.chatWith(b)
        a.send(chat, "before")
        awaitUntil("delivered directly", maxMs = 30_000) { a.sentStatus()["before"] == "DELIVERED" }

        air.setInRange("A", "B", false)
        awaitUntil("A and B only through R", maxMs = 60_000) {
            b.self !in a.runtime.nearby.value && r.self in a.runtime.nearby.value && r.self in b.runtime.nearby.value
        }
        advanceTimeBy(5_000)
        b.kill()
        advanceTimeBy(1_000)
        runCurrent()
        b.start()
        awaitUntil("B is back next to R", maxMs = 60_000) { r.self in b.runtime.nearby.value }
        advanceTimeBy(30_000) // nothing of B opened at A for more than 30 s: A may doubt the session
        runCurrent()

        val handshakes = a.runtime.diagnostics().sessions.handshakesStarted
        a.send(chat, "after the restart")
        awaitUntil("delivered over R after the restart", maxMs = 90_000) { a.sentStatus()["after the restart"] == "DELIVERED" }
        assertEquals(listOf("before", "after the restart"), b.received().sorted().let { listOf("before") + (it - "before") })
        assertEquals(handshakes + 1, a.runtime.diagnostics().sessions.handshakesStarted, "one handshake beside the session")
    }

    @Test
    fun aPeerTheDirectoryShowsOverRelaysGetsTheTextWithNoSessionBefore() = runTest(timeout = 5.minutes) {
        // 3.6: delivery's "reachable" comes from the directory. A and B were never in range of each other and have no
        // session; the directory (a fake until 3.4) shows each to the other over R. The transmit starts the handshake.
        val air = SimAir(backgroundScope, 19) { testScheduler.currentTime }
        air.setInRange("A", "B", false)
        val shown = MutableStateFlow<Map<PeerId, Reachability>>(emptyMap())
        val overR = { mesh: MeshRouter, owner: CoroutineScope ->
            val links = LinkPeerDirectory(mesh.neighborLinks, owner)
            object : PeerDirectory {
                override val reachability = combine(links.reachability, shown) { near, far -> far + near }
                    .stateIn(owner, SharingStarted.Eagerly, emptyMap())
            }
        }
        val a = SimNode("A", air, this, 19L * 31 + 1, directory = overR).also { it.start() }
        val r = SimNode("R", air, this, 19L * 31 + 3).also { it.start() }
        val b = SimNode("B", air, this, 19L * 31 + 2, directory = overR).also { it.start() }
        awaitUntil("R next to both", maxMs = 60_000) { r.self in a.runtime.nearby.value && r.self in b.runtime.nearby.value }
        val chat = a.chatWith(b)
        a.send(chat, "queued")
        advanceTimeBy(10_000)
        assertEquals("QUEUED", a.sentStatus()["queued"], "the directory does not show B: no path")

        shown.value = mapOf(a.self to Reachability.ViaHops(1), b.self to Reachability.ViaHops(1))
        awaitUntil("delivered over R", maxMs = 60_000) { a.sentStatus()["queued"] == "DELIVERED" }
        assertEquals(listOf("queued"), b.received())
    }
}
