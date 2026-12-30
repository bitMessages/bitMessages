package com.yet1other.bit.mesh

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.mesh.BroadcastSendTest.Companion.NOW
import com.yet1other.bit.mesh.BroadcastSendTest.Companion.counting
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.LiveMessage
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

/**
 * Two phones over direct links: Alex broadcasts, we receive. Alex's frames are taken from Alex's fake links and handed
 * to ours, so a test can deliver one twice, alter it, or forge one.
 */
class BroadcastReceiveTest {

    private val alex = FakeIdentity(1)
    private val me = FakeIdentity(2)
    private val alexLinks = FakeLinks(alex.self)
    private val myLinks = FakeLinks(me.self)
    private val alexAnnounce = Announce("Alex", alex.noiseStaticKey, alex.signingKey, 1)
    private val hello = LiveMessage(ByteArray(16) { 7 }, "hi all", replyTo = null)

    private class Phone(val router: DefaultMeshRouter, val got: List<ReceivedBroadcast>)

    private fun CoroutineScope.phone(id: FakeIdentity, links: FakeLinks): Phone {
        val router = DefaultMeshRouter(id.self, links, this, { 0L }, { NOW }, counting(), id, FakeCrypto, FakeGate())
        val got = mutableListOf<ReceivedBroadcast>()
        launch { router.broadcasts.collect { got += it } }
        return Phone(router, got)
    }

    /** Alex's router with one link to us; returns the frame of each broadcast. */
    private fun TestScope.alexSends(vararg payloads: com.yet1other.bit.mesh.wire.SignedBroadcast): List<ByteArray> {
        alexLinks.ready(1, me.self)
        val router = backgroundScope.phone(alex, alexLinks).router
        return payloads.map { payload ->
            assertIs<BroadcastResult.Sent>(router.broadcast(payload))
            alexLinks.sent.last().bytes
        }
    }

    private fun decode(bytes: ByteArray) = (PacketCodec.decode(bytes) as Decoded.Ok).value

    @Test
    fun anAnnounceThenALiveMessageArriveAsTypedValues() =
        runTest(UnconfinedTestDispatcher()) {
            val (announce, live) = alexSends(alexAnnounce, hello)
            val link = myLinks.ready(1, alex.self)
            val mine = backgroundScope.phone(me, myLinks)

            myLinks.deliver(link, announce)
            myLinks.deliver(link, live)

            val first = assertIs<ReceivedBroadcast.AnnounceReceived>(mine.got[0])
            assertEquals(alexAnnounce, first.announce)
            assertEquals(alex.self, first.sender)
            assertEquals(0, first.hops)
            assertEquals(link, first.ingress)
            assertEquals(NOW, first.sentAtEpochMs)
            val second = assertIs<ReceivedBroadcast.LiveReceived>(mine.got[1])
            assertEquals(hello, second.message)
            assertEquals(alexAnnounce, second.author)
            assertEquals(2, mine.got.size)
            assertEquals(2, mine.router.counters.value.packetsIn)
        }

    @Test
    fun theSameBroadcastOnTwoLinksIsDeliveredOnceAndCountedAsADuplicate() =
        runTest(UnconfinedTestDispatcher()) {
            val (announce, live) = alexSends(alexAnnounce, hello)
            val l1 = myLinks.ready(1, alex.self)
            val l2 = myLinks.ready(2, alex.self)
            val mine = backgroundScope.phone(me, myLinks)

            myLinks.deliver(l1, announce)
            myLinks.deliver(l1, live)
            myLinks.deliver(l2, live)
            myLinks.deliver(l2, announce)

            assertEquals(2, mine.got.size)
            val counters = mine.router.counters.value
            assertEquals(2, counters.broadcastDedupDrops)
            assertEquals(0, counters.dedupDrops, "directed duplicates are counted apart")
            assertEquals(0, counters.badSignatureDrops)
        }

    @Test
    fun aBadSignatureIsDroppedAndCountedAndDoesNotBlockTheGenuinePacket() =
        runTest(UnconfinedTestDispatcher()) {
            val (announce, live) = alexSends(alexAnnounce, hello)
            val link = myLinks.ready(1, alex.self)
            val mine = backgroundScope.phone(me, myLinks)
            myLinks.deliver(link, announce)

            // The same packet id with the text changed, Alex's signature kept (a tampered copy).
            val genuine = decode(live)
            val altered = LiveMessage(hello.messageId, "send me money", null).encode()
            val tampered =
                MeshPacket(
                    genuine.type,
                    genuine.initialTtl,
                    genuine.hops,
                    genuine.padded,
                    genuine.fragmentOfSigned,
                    genuine.timestampMs,
                    genuine.packetId,
                    genuine.sender,
                    null,
                    altered,
                    genuine.signature,
                )
            myLinks.deliver(link, PacketCodec.encode(tampered))

            assertEquals(1, mine.router.counters.value.badSignatureDrops)
            assertEquals(1, mine.got.size, "only the announce")

            myLinks.deliver(link, live)
            assertEquals(hello, assertIs<ReceivedBroadcast.LiveReceived>(mine.got.last()).message)
            assertEquals(0, mine.router.counters.value.broadcastDedupDrops)
        }

    @Test
    fun aChangedHeaderFieldBreaksTheSignatureButAChangedHopCountDoesNot() =
        runTest(UnconfinedTestDispatcher()) {
            val (announce) = alexSends(alexAnnounce)
            val link = myLinks.ready(1, alex.self)
            val mine = backgroundScope.phone(me, myLinks)

            val timestampChanged = announce.copyOf().also { it[11] = (it[11] + 1).toByte() }
            myLinks.deliver(link, timestampChanged)
            assertEquals(1, mine.router.counters.value.badSignatureDrops)

            val hopsChanged = announce.copyOf().also { it[2] = 0x71 } // initial TTL 7, hops 1: a relay's copy
            myLinks.deliver(link, hopsChanged)
            assertEquals(1, assertIs<ReceivedBroadcast.AnnounceReceived>(mine.got.single()).hops)
        }

    @Test
    fun anUnsignedBroadcastIsABadSignature() =
        runTest(UnconfinedTestDispatcher()) {
            val link = myLinks.ready(1, alex.self)
            val mine = backgroundScope.phone(me, myLinks)

            myLinks.deliver(
                link,
                PacketCodec.encode(broadcast(PacketType.Announce, alex.self, alexAnnounce.encode(), signature = null)),
            )

            assertEquals(1, mine.router.counters.value.badSignatureDrops)
            assertTrue(mine.got.isEmpty())
        }

    @Test
    fun anAnnounceOfKeysThatDoNotNameItsSenderIsABadSignature() =
        runTest(UnconfinedTestDispatcher()) {
            val link = myLinks.ready(1, alex.self)
            val mine = backgroundScope.phone(me, myLinks)

            // Mallory signs an announce of her own keys correctly but puts Alex's PeerId in the header.
            val mallory = FakeIdentity(3)
            val unsigned =
                broadcast(
                    PacketType.Announce,
                    alex.self,
                    Announce("Alex", mallory.noiseStaticKey, mallory.signingKey, 9).encode(),
                    null,
                )
            val forged = unsigned.withSignature(mallory.sign(PacketCodec.signedBytes(unsigned)))
            myLinks.deliver(link, PacketCodec.encode(forged))

            assertEquals(1, mine.router.counters.value.badSignatureDrops)
            assertTrue(mine.got.isEmpty())
        }

    @Test
    fun aLiveMessageFromASenderWithoutAnAnnounceIsDroppedAsUnknownSignerAfterTheHold() =
        runTest(UnconfinedTestDispatcher()) {
            val (_, live) = alexSends(alexAnnounce, hello)
            val link = myLinks.ready(1, alex.self)
            val mine = backgroundScope.phone(me, myLinks)

            myLinks.deliver(link, live)
            assertEquals(0, mine.router.counters.value.unknownSignerDrops, "held, not dropped yet")
            advanceTimeBy(AnnounceTiming.UNKNOWN_SIGNER_HOLD_MS + 1)

            assertEquals(1, mine.router.counters.value.unknownSignerDrops)
            assertTrue(mine.got.isEmpty())
        }

    @Test
    fun ourOwnBroadcastComingBackIsADuplicate() =
        runTest(UnconfinedTestDispatcher()) {
            val link = myLinks.ready(1, alex.self)
            val mine = backgroundScope.phone(me, myLinks)
            mine.router.broadcast(Announce("Me", me.noiseStaticKey, me.signingKey, 1))

            myLinks.deliver(link, myLinks.sent.single().bytes)

            assertEquals(1, mine.router.counters.value.broadcastDedupDrops)
            assertTrue(mine.got.isEmpty())
        }

    @Test
    fun aBroadcastIsNotForwarded() =
        runTest(UnconfinedTestDispatcher()) {
            val (announce, live) = alexSends(alexAnnounce, hello)
            val fromAlex = myLinks.ready(1, alex.self)
            myLinks.ready(2, PeerId(99)) // another neighbor that has not heard it
            val mine = backgroundScope.phone(me, myLinks)

            myLinks.deliver(fromAlex, announce)
            myLinks.deliver(fromAlex, live)

            assertEquals(2, mine.got.size)
            assertTrue(myLinks.sent.isEmpty(), "phase 1 has no relay")
            assertEquals(0, mine.router.counters.value.packetsOut)
        }

    @Test
    fun aBroadcastOfATypeWeDoNotTakeIsNotForMe() =
        runTest(UnconfinedTestDispatcher()) {
            val link = myLinks.ready(1, alex.self)
            val mine = backgroundScope.phone(me, myLinks)
            val leave = broadcast(PacketType(0x02), alex.self, ByteArray(0), null)

            myLinks.deliver(link, PacketCodec.encode(leave.withSignature(alex.sign(PacketCodec.signedBytes(leave)))))

            assertEquals(1, mine.router.counters.value.notForMeDrops)
            assertTrue(mine.got.isEmpty())
        }

    @Test
    fun aSignedButMalformedPayloadIsMalformed() =
        runTest(UnconfinedTestDispatcher()) {
            val (announce) = alexSends(alexAnnounce)
            val link = myLinks.ready(1, alex.self)
            val mine = backgroundScope.phone(me, myLinks)
            myLinks.deliver(link, announce)

            val bad =
                broadcast(PacketType.LiveMessage, alex.self, byteArrayOf(0x81.toByte(), 1, 0), null) // short message id
            myLinks.deliver(link, PacketCodec.encode(bad.withSignature(alex.sign(PacketCodec.signedBytes(bad)))))

            assertEquals(1, mine.router.counters.value.malformedDrops)
            assertEquals(1, mine.got.size)
        }

    @Test
    fun aRouterWithoutVerifierDeliversNoBroadcast() =
        runTest(UnconfinedTestDispatcher()) {
            val (announce) = alexSends(alexAnnounce)
            val link = myLinks.ready(1, alex.self)
            val unsigned = DefaultMeshRouter(me.self, myLinks, backgroundScope, { 0L }, { NOW }, counting())
            val got = mutableListOf<ReceivedBroadcast>()
            backgroundScope.launch { unsigned.broadcasts.collect { got += it } }

            myLinks.deliver(link, announce)

            assertEquals(1, unsigned.counters.value.unknownSignerDrops)
            assertTrue(got.isEmpty())
        }

    @Test
    fun aBroadcastOnlyTypeWithARecipientIsMalformedAndNeverReachesReceived() =
        runTest(UnconfinedTestDispatcher()) {
            val link = myLinks.ready(1, alex.self)
            val mine = backgroundScope.phone(me, myLinks)
            val directed = mutableListOf<ReceivedPacket>()
            backgroundScope.launch { mine.router.received.collect { directed += it } }

            for ((n, type) in listOf(0x01, 0x02, 0x03, 0x20).withIndex()) {
                val forged =
                    MeshPacket(
                        PacketType(type),
                        MeshPacket.MAX_TTL,
                        0,
                        padded = false,
                        fragmentOfSigned = false,
                        timestampMs = NOW,
                        packetId = PacketId(100L + n),
                        sender = PeerId(77),
                        recipient = me.self,
                        payload = hello.encode(),
                        signature = null,
                    )
                myLinks.deliver(link, PacketCodec.encode(forged))
            }

            assertTrue(directed.isEmpty(), "an unsigned LIVE_MESSAGE addressed to us is not a directed packet")
            assertEquals(4, mine.router.counters.value.malformedDrops)
            assertEquals(0, mine.router.counters.value.packetsIn)
        }

    private fun broadcast(type: PacketType, sender: PeerId, payload: ByteArray, signature: ByteArray?) =
        MeshPacket(
            type,
            MeshPacket.MAX_TTL,
            0,
            padded = false,
            fragmentOfSigned = false,
            timestampMs = NOW,
            packetId = PacketId(0x4242),
            sender = sender,
            recipient = null,
            payload = payload,
            signature = signature,
        )
}
