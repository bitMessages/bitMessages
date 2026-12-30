package com.yet1other.bit.mesh

import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.mesh.wire.LiveMessage
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

/** Which packets make a link wait for a hop ack (§8.1): only those the neighbor acks when all is well. */
@OptIn(ExperimentalCoroutinesApi::class)
class AwaitedHopAckTest {

    private val me = FakeIdentity(1)
    private val neighbor = PeerId(10)
    private val links = FakeLinks(me.self).apply { ready(1, neighbor) }

    private fun CoroutineScope.router(): MeshRouter {
        var n = 0
        return DefaultMeshRouter(
            me.self,
            links,
            this,
            { 0L },
            { 1_800_000_000_000L },
            RandomBytes { size -> ByteArray(size).also { it[size - 1] = (++n).toByte() } },
            me,
            FakeCrypto,
            FakeGate(),
        )
    }

    @Test
    fun aTransportPacketIsAwaited() =
        runTest(UnconfinedTestDispatcher()) {
            val sent =
                assertIs<MeshSendResult.Sent>(
                    backgroundScope.router().sendDirected(neighbor, PacketType.NoiseTransport, ByteArray(100)),
                )
            assertEquals(sent.packetIds.map { it.value }, links.awaitedAcks)
        }

    @Test
    fun aFragmentedPacketIsAwaitedFromItsLastFragment() =
        runTest(UnconfinedTestDispatcher()) {
            val sent =
                assertIs<MeshSendResult.Sent>(
                    backgroundScope.router().sendDirected(neighbor, PacketType.NoiseTransport, ByteArray(4_096)),
                )
            assertTrue(sent.packetIds.size > 1)
            assertEquals(listOf(sent.packetIds.last().value), links.awaitedAcks)
        }

    @Test
    fun handshakesAndBroadcastsAreNot() =
        runTest(UnconfinedTestDispatcher()) {
            val router = backgroundScope.router()
            router.sendDirected(neighbor, PacketType.NoiseHandshake, ByteArray(100))
            router.broadcast(LiveMessage(ByteArray(16) { 1 }, "hello area", replyTo = null))
            assertEquals(2, links.sent.size)
            assertEquals(emptyList(), links.awaitedAcks)
        }
}
