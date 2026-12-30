package com.yet1other.bit.messaging.sim

import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.PeerDirectory
import com.yet1other.bit.mesh.Reachability
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SendResult
import com.yet1other.bit.transport.TrafficClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** Three phones: A and B reach each other only through R. */
class RelaySimTest {
    @Test
    fun aPeerThatRestartedBehindARelayGetsTheNextTextAfterAMissedDeliveryAck() =
        runTest(timeout = 5.minutes) {
            // Review 3.5 finding 3: B restarts out of A's range. A keeps its session (heard within 3 min) and seals to
            // keys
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
                b.self !in a.runtime.nearby.value &&
                    r.self in a.runtime.nearby.value &&
                    r.self in b.runtime.nearby.value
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
            awaitUntil("delivered over R after the restart", maxMs = 90_000) {
                a.sentStatus()["after the restart"] == "DELIVERED"
            }
            assertEquals(
                listOf("before", "after the restart"),
                b.received().sorted().let { listOf("before") + (it - "before") },
            )
            assertEquals(
                handshakes + 1,
                a.runtime.diagnostics().sessions.handshakesStarted,
                "one handshake beside the session",
            )
        }

    @Test
    fun aPeerTheDirectoryShowsOverRelaysGetsTheTextWithNoSessionBefore() =
        runTest(timeout = 5.minutes) {
            // 3.6: delivery's "reachable" comes from the directory. A and B were never in range of each other and have
            // no
            // session; the directory (a fake here) shows each to the other over R. The transmit starts the handshake.
            val air = SimAir(backgroundScope, 19) { testScheduler.currentTime }
            air.setInRange("A", "B", false)
            val shown = MutableStateFlow<Map<PeerId, Reachability>>(emptyMap())
            val overR = { mesh: MeshRouter, owner: CoroutineScope ->
                object : PeerDirectory {
                    override val reachability =
                        combine(mesh.neighborLinks, shown) { links, far ->
                                far + links.mapValues { Reachability.Nearby }
                            }
                            .stateIn(owner, SharingStarted.Eagerly, emptyMap())
                }
            }
            val a = SimNode("A", air, this, 19L * 31 + 1, directory = overR).also { it.start() }
            val r = SimNode("R", air, this, 19L * 31 + 3).also { it.start() }
            val b = SimNode("B", air, this, 19L * 31 + 2, directory = overR).also { it.start() }
            awaitUntil("R next to both", maxMs = 60_000) {
                r.self in a.runtime.nearby.value && r.self in b.runtime.nearby.value
            }
            val chat = a.chatWith(b)
            a.send(chat, "queued")
            advanceTimeBy(10_000)
            assertEquals("QUEUED", a.sentStatus()["queued"], "the directory does not show B: no path")

            shown.value = mapOf(a.self to Reachability.ViaHops(1), b.self to Reachability.ViaHops(1))
            awaitUntil("delivered over R", maxMs = 60_000) { a.sentStatus()["queued"] == "DELIVERED" }
            assertEquals(listOf("queued"), b.received())
        }

    @Test
    fun aTextUnackedWhenTheRelaysLinkIsReplacedGoesOutOnTheNewLink() =
        runTest(timeout = 5.minutes) {
            // Review 3.6 finding 2: B is reachable over R before, during and after, so no reachability change wakes the
            // text
            // whose only link dropped. Only the runtime's RouteChanged does: without it the text waits for ever.
            val air = SimAir(backgroundScope, 31) { testScheduler.currentTime }
            air.setInRange("A", "B", false)
            val view = MutableStateFlow<Map<PeerId, Reachability>>(emptyMap())
            val overR = { mesh: MeshRouter, owner: CoroutineScope ->
                object : PeerDirectory {
                    override val reachability =
                        combine(mesh.neighborLinks, view) { links, far ->
                                far + links.mapValues { Reachability.Nearby }
                            }
                            .stateIn(owner, SharingStarted.Eagerly, emptyMap())
                }
            }
            var lose = false
            var lost = 0
            val a =
                SimNode(
                        "A",
                        air,
                        this,
                        31L * 31 + 1,
                        directory = overR,
                        wrapLinks = { real ->
                            object : LinkManager by real {
                                // Written toward a relay, then lost on the air: R never acks it.
                                override fun send(
                                    link: LinkId,
                                    channel: Channel,
                                    frame: ByteArray,
                                    cls: TrafficClass,
                                    onWritten: (() -> Unit)?,
                                ): SendResult {
                                    if (!lose || cls != TrafficClass.Flooded)
                                        return real.send(link, channel, frame, cls, onWritten)
                                    lost++
                                    onWritten?.invoke()
                                    return SendResult.Queued
                                }
                            }
                        },
                    )
                    .also { it.start() }
            val r = SimNode("R", air, this, 31L * 31 + 3).also { it.start() }
            val b = SimNode("B", air, this, 31L * 31 + 2, directory = overR).also { it.start() }
            awaitUntil("R next to both", maxMs = 60_000) {
                r.self in a.runtime.nearby.value && r.self in b.runtime.nearby.value
            }
            view.value = mapOf(a.self to Reachability.ViaHops(1), b.self to Reachability.ViaHops(1))
            val chat = a.chatWith(b)
            a.send(chat, "before")
            awaitUntil("delivered over R", maxMs = 60_000) { a.sentStatus()["before"] == "DELIVERED" }
            advanceTimeBy(5_000)

            lose = true
            val old = a.links.links.value.keys
            a.send(chat, "unacked")
            advanceTimeBy(1_000) // under the 5 s hop-ack timeout
            runCurrent()
            assertTrue(lost > 0, "it was written")
            assertEquals(0L, a.runtime.diagnostics().requeuedOnLinkDrop)
            air.dropLinks("A", "R")
            lose = false
            awaitUntil("R is back on a new link", maxMs = 10_000, stepMs = 100) {
                a.links.links.value.keys.let { it.isNotEmpty() && it.none(old::contains) }
            }
            assertEquals(1L, a.runtime.diagnostics().requeuedOnLinkDrop, "the drop took the attempt back")
            awaitUntil("delivered on the new link", maxMs = 10_000) { a.sentStatus()["unacked"] == "DELIVERED" }
            assertEquals(listOf("before", "unacked"), b.received().sorted())
        }
}
