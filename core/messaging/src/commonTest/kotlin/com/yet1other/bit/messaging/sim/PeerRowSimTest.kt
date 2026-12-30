package com.yet1other.bit.messaging.sim

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.messaging.peer.WatchedPeers
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.InboundFrame
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** What phones on the simulated air store of each other's announces (ADR-055 §7). */
@OptIn(ExperimentalCoroutinesApi::class)
class PeerRowSimTest {
    private lateinit var writes: WatchedPeers

    /** The ANNOUNCE frames that reached B, and a way to send B more frames. */
    private val announces = mutableListOf<Pair<Announce, ByteArray>>()
    private val injected = MutableSharedFlow<InboundFrame>()

    private fun tap(real: LinkManager): LinkManager =
        object : LinkManager by real {
            override val inbound: Flow<InboundFrame> =
                merge(
                    real.inbound.onEach { frame ->
                        val packet =
                            if (frame.channel == Channel.Mesh) (PacketCodec.decode(frame.bytes) as? Decoded.Ok)?.value
                            else null
                        if (packet?.type == PacketType.Announce)
                            announces += (Announce.decode(packet.payload) as Decoded.Ok).value to frame.bytes
                    },
                    injected,
                )
        }

    private fun TestScope.phones(vararg names: String): List<SimNode> {
        val air = SimAir(backgroundScope, seed = 3) { testScheduler.currentTime }.also { this@PeerRowSimTest.air = it }
        return names.mapIndexed { n, name ->
            val b = name == "B"
            SimNode(
                    name,
                    air,
                    this,
                    seed = 50L + n,
                    wrapLinks = { if (b) tap(it) else it },
                    wrapPeers = { if (b) WatchedPeers(it).also { w -> writes = w } else it },
                )
                .also { it.start() }
        }
    }

    private lateinit var air: SimAir

    private suspend fun SimNode.name(of: PeerId) = row(of)?.nickname

    @Test
    fun threePhonesKnowEachOthersCurrentNamesAndAvatars() = runTest {
        val (a, b, c) = phones("A", "B", "C")
        val all = listOf(a, b, c)
        awaitUntil("all names") { all.all { x -> all.all { y -> x === y || x.name(y.self) == y.name } } }
        assertTrue(b.row(a.self)!!.avatar_seed != null, "the default is announced too")

        a.rename("Alex")
        a.chooseAvatar(0x100501)
        awaitUntil("the change", maxMs = 5_000) {
            listOf(b, c).all { it.row(a.self)?.let { r -> r.nickname to r.avatar_seed } == ("Alex" to 0x100501L) }
        }
        assertEquals("C", b.name(c.self))
        assertEquals(listOf(2, 2, 2), all.map { it.rowCount() }, "no row of its own")
        assertEquals(setOf(b.self, c.self), a.runtime.connected, "whom the sweep of old strangers leaves alone")
        assertEquals(0, b.runtime.diagnostics().let { it.peerAnnouncesDropped + it.peerWritesFailed })
    }

    @Test
    fun anHourSideBySideWritesOnlyLastSeen() = runTest {
        val (a, b) = phones("A", "B")
        awaitUntil("the name") { b.name(a.self) == "A" }
        val before = writes.writes.size
        val heard = announces.size
        repeat(60) { advanceTimeBy(60_000) }
        runCurrent()
        assertTrue(announces.size - heard >= 200, "announces came: ${announces.size - heard}")
        assertTrue(writes.writes.size - before in 11..13, "writes: ${writes.writes.size - before}")
    }

    @Test
    fun aRecordedAnnounceAfterARestartChangesNothing() = runTest {
        val (a, b, c) = phones("A", "B", "C")
        val id = a.self
        awaitUntil("the name") { b.name(id) == "A" }
        val recorded = announces.last { it.first.nickname == "A" }.second
        a.rename("Alex")
        awaitUntil("the new name") { b.name(id) == "Alex" }
        a.kill()
        b.kill()
        advanceTimeBy(30_000)
        b.start()
        awaitUntil("C is back") { b.links.links.value.isNotEmpty() }
        val row = b.row(id)!!
        val tried = writes.writes.size

        injected.emit(InboundFrame(b.links.links.value.keys.first(), Channel.Mesh, recorded))
        runCurrent()

        assertTrue("A seen" in writes.writes.drop(tried), "the mesh took it: only the row refuses")
        assertEquals("Alex" to row.last_seen, b.row(id)!!.let { it.nickname to it.last_seen })
        assertEquals("C", b.name(c.self))
    }

    @Test
    fun afterAWipeTheRowsStayAsTheyWere() = runTest {
        val (a, b) = phones("A", "B")
        awaitUntil("the name") { b.name(a.self) == "A" }
        b.wipeGate.seal()
        val last = b.row(a.self)!!.last_seen
        a.rename("Alex")
        advanceTimeBy(20 * 60_000)
        runCurrent()
        assertEquals("A" to last, b.row(a.self)!!.let { it.nickname to it.last_seen })
    }
}
