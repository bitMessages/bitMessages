package com.yet1other.bit.mesh

import com.yet1other.bit.mesh.BroadcastSendTest.Companion.NOW
import com.yet1other.bit.mesh.BroadcastSendTest.Companion.counting
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.LiveMessage
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.mesh.wire.Tlv
import com.yet1other.bit.transport.LinkId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

/** The avatar of an announce at the receiver (ADR-055 §4): under the signature, and the last announce counts. */
@OptIn(ExperimentalCoroutinesApi::class)
class AnnounceAvatarReceiveTest {
    private val alex = FakeIdentity(1)
    private val me = FakeIdentity(2)

    private class Receiver(
        val router: DefaultMeshRouter,
        val links: FakeLinks,
        val link: LinkId,
        val got: List<ReceivedBroadcast>,
    ) {
        val announces
            get() = got.filterIsInstance<ReceivedBroadcast.AnnounceReceived>().map { it.announce }
    }

    private fun TestScope.receiver(): Receiver {
        val links = FakeLinks(me.self)
        val link = links.ready(1, alex.self)
        val router =
            DefaultMeshRouter(me.self, links, backgroundScope, { 0L }, { NOW }, counting(), me, FakeCrypto, FakeGate())
        val got = mutableListOf<ReceivedBroadcast>()
        backgroundScope.launch { router.broadcasts.collect { got += it } }
        return Receiver(router, links, link, got)
    }

    private fun announce(seq: Long, seed: Int?) =
        Announce("Alex", alex.noiseStaticKey, alex.signingKey, seq, seed).encode()

    private fun packet(id: Long, payload: ByteArray, type: PacketType = PacketType.Announce) =
        MeshPacket(
            type,
            MeshPacket.MAX_TTL,
            hops = 0,
            padded = false,
            fragmentOfSigned = false,
            timestampMs = NOW,
            packetId = PacketId(id),
            sender = alex.self,
            recipient = null,
            payload = payload,
            signature = null,
        )

    private fun signature(packet: MeshPacket) = alex.sign(PacketCodec.signedBytes(packet))

    private fun signed(packet: MeshPacket) = PacketCodec.encode(packet.withSignature(signature(packet)))

    @Test
    fun theAvatarComesWithTheAnnounceAndWithEveryMessageOfItsSender() =
        runTest(UnconfinedTestDispatcher()) {
            val r = receiver()
            val hello = LiveMessage(ByteArray(16) { 1 }, "hello", null)

            r.links.deliver(r.link, signed(packet(1, announce(1, 0x100501))))
            r.links.deliver(r.link, signed(packet(2, hello.encode(), PacketType.LiveMessage)))

            assertEquals(0x100501, r.announces.single().avatarSeed)
            assertEquals(0x100501, assertIs<ReceivedBroadcast.LiveReceived>(r.got.last()).author.avatarSeed)
        }

    @Test
    fun anotherAvatarUnderAnOldSignatureIsRejected() =
        runTest(UnconfinedTestDispatcher()) {
            val r = receiver()
            val real = packet(1, announce(1, 0x100501))
            val forged = packet(1, announce(1, 0x100502)).withSignature(signature(real))
            val stripped = packet(1, announce(1, null)).withSignature(signature(real))
            val added = packet(2, announce(2, 0x100501)).withSignature(signature(packet(2, announce(2, null))))

            for (packet in listOf(forged, stripped, added)) r.links.deliver(r.link, PacketCodec.encode(packet))

            assertEquals(3, r.router.counters.value.badSignatureDrops)
            assertTrue(r.got.isEmpty())
        }

    @Test
    fun aNewerAnnounceWithoutAnAvatarReplacesTheOneWithIt() =
        runTest(UnconfinedTestDispatcher()) {
            val r = receiver()

            r.links.deliver(r.link, signed(packet(1, announce(1, 0x100501))))
            r.links.deliver(r.link, signed(packet(2, announce(2, null)))) // an older build
            r.links.deliver(r.link, signed(packet(3, announce(1, 0x100501)))) // stale

            assertEquals(listOf(0x100501, null), r.announces.map { it.avatarSeed })
        }

    /** The signature is checked over the bytes that came, not over what this build understood of them. */
    @Test
    fun aTlvThisBuildDoesNotKnowIsUnderTheSignatureToo() =
        runTest(UnconfinedTestDispatcher()) {
            val r = receiver()
            fun later(seq: Long, value: Byte) =
                packet(seq, announce(seq, 0x100501) + Tlv.Writer().put(0x06, byteArrayOf(value)).toByteArray())

            r.links.deliver(r.link, signed(later(1, 1)))
            r.links.deliver(r.link, PacketCodec.encode(later(2, 2).withSignature(signature(later(2, 1)))))

            assertEquals(listOf(1L), r.announces.map { it.announceSeq })
            assertEquals(1, r.router.counters.value.badSignatureDrops)
        }
}
