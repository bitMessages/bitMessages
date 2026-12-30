package com.yet1other.bit.mesh

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.LiveMessage
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.TrafficClass
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

class BroadcastSendTest {

    private val me = FakeIdentity(1)
    private val links = FakeLinks(me.self)
    private val live = LiveMessage(ByteArray(16) { 1 }, "hello area", replyTo = null)

    private fun CoroutineScope.router(signer: PacketSigner? = me) =
        DefaultMeshRouter(me.self, links, this, { 0L }, { NOW }, counting(), signer, FakeCrypto, FakeGate())

    @Test
    fun aBroadcastGoesOutOnceOnEveryReadyLinkSignedWithTtl7() =
        runTest(UnconfinedTestDispatcher()) {
            val a = links.ready(1, PeerId(10))
            val b = links.ready(2, PeerId(20))
            val router = backgroundScope.router()

            val result = assertIs<BroadcastResult.Sent>(router.broadcast(live))

            assertEquals(listOf(a, b), result.links)
            assertEquals(listOf(a, b), links.sent.map { it.link })
            assertTrue(links.sent.all { it.channel == Channel.Mesh && it.cls == TrafficClass.Broadcast })
            assertContentEquals(links.sent[0].bytes, links.sent[1].bytes, "one packet, one packet id, on both links")
            val packet = (PacketCodec.decode(links.sent[0].bytes) as Decoded.Ok).value
            assertEquals(result.packetId, packet.packetId)
            assertEquals(PacketType.LiveMessage, packet.type)
            assertNull(packet.recipient)
            assertEquals(me.self, packet.sender)
            assertEquals(MeshPacket.MAX_TTL, packet.initialTtl)
            assertEquals(0, packet.hops)
            assertEquals(NOW, packet.timestampMs)
            assertEquals(live, (LiveMessage.decode(packet.payload) as Decoded.Ok).value)
            assertTrue(FakeCrypto.verify(me.signingKey, PacketCodec.signedBytes(packet), packet.signature!!))
            assertEquals(2, router.counters.value.packetsOut)
        }

    @Test
    fun anAnnounceIsSignedTheSameWay() =
        runTest(UnconfinedTestDispatcher()) {
            links.ready(1, PeerId(10))
            val announce = Announce("Me", me.noiseStaticKey, me.signingKey, 1)

            assertIs<BroadcastResult.Sent>(backgroundScope.router().broadcast(announce))

            val packet = (PacketCodec.decode(links.sent.single().bytes) as Decoded.Ok).value
            assertEquals(PacketType.Announce, packet.type)
            assertTrue(FakeCrypto.verify(me.signingKey, PacketCodec.signedBytes(packet), packet.signature!!))
        }

    @Test
    fun noReadyLinkMeansNoNeighbors() =
        runTest(UnconfinedTestDispatcher()) {
            assertEquals(BroadcastResult.NoNeighbors, backgroundScope.router().broadcast(live))
            assertTrue(links.sent.isEmpty())
        }

    @Test
    fun aFullLinkIsSkippedAndAllFullIsBackpressure() =
        runTest(UnconfinedTestDispatcher()) {
            val a = links.ready(1, PeerId(10))
            val b = links.ready(2, PeerId(20))
            val router = backgroundScope.router()

            links.full = setOf(a)
            assertEquals(listOf(b), assertIs<BroadcastResult.Sent>(router.broadcast(live)).links)

            links.full = setOf(a, b)
            assertEquals(BroadcastResult.Backpressure, router.broadcast(live))
        }

    @Test
    fun aRouterWithoutSignerRefusesToBroadcast() =
        runTest(UnconfinedTestDispatcher()) {
            links.ready(1, PeerId(10))

            assertFailsWith<IllegalStateException> { backgroundScope.router(signer = null).broadcast(live) }
        }

    @Test
    fun aSignerForAnotherPeerIsRefused() =
        runTest(UnconfinedTestDispatcher()) {
            assertFailsWith<IllegalArgumentException> { backgroundScope.router(signer = FakeIdentity(2)) }
        }

    companion object {
        const val NOW = 1_800_000_000_000L

        /** Distinct packet ids: 8 bytes of a counter. */
        fun counting(): RandomBytes {
            var n = 0
            return RandomBytes { size ->
                val v = ++n
                ByteArray(size) { i -> if (i >= size - 4) (v ushr (8 * (size - 1 - i))).toByte() else 0 }
            }
        }
    }
}
