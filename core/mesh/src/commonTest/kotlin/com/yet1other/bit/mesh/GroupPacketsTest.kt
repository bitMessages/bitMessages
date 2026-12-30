package com.yet1other.bit.mesh

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.mesh.BroadcastSendTest.Companion.NOW
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.GroupMessage
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/**
 * GROUP_MESSAGE at the router: what is taken, relayed and refused (docs/architecture/05-group-packets.md §1 and §8).
 */
class GroupPacketsTest {

    private val me = FakeIdentity(1)
    private val alice = FakeIdentity(10)
    private val bob = FakeIdentity(20)
    private val far = FakeIdentity(99)
    private val links = FakeLinks(me.self)
    private val toAlice = links.ready(1, alice.self)
    private val toBob = links.ready(2, bob.self)
    private var ids = 0L
    private val got = mutableListOf<ReceivedGroupPacket>()

    private fun TestScope.router(limits: RelayLimits = RelayLimits(), collect: Boolean = true): DefaultMeshRouter {
        val router =
            DefaultMeshRouter(
                me.self,
                links,
                backgroundScope,
                { currentTime },
                { NOW + currentTime },
                RandomBytes { size -> ByteArray(size) { 100 } },
                me,
                FakeCrypto,
                FakeGate(),
                relayLimits = limits,
            )
        if (collect) backgroundScope.launch { router.groupPackets.collect { got += it } }
        return router
    }

    private fun message(size: Int = 0) =
        GroupMessage(ByteArray(8) { 1 }, ByteArray(12) { 2 }, ByteArray(GroupMessage.CIPHERTEXTS[size]) { 3 })

    private fun packet(
        from: FakeIdentity = far,
        payload: ByteArray = message().encode(),
        padded: Boolean = true,
        fragment: Boolean = false,
        recipient: PeerId? = null,
        sentAt: Long = NOW,
        signer: FakeIdentity = from,
    ): MeshPacket {
        val unsigned =
            MeshPacket(
                PacketType.GroupMessage,
                7,
                1,
                padded,
                fragment,
                sentAt,
                PacketId(++ids),
                from.self,
                recipient,
                payload,
                null,
            )
        return unsigned.withSignature(signer.sign(PacketCodec.signedBytes(unsigned)))
    }

    private suspend fun announce(from: FakeIdentity) {
        val unsigned =
            MeshPacket(
                PacketType.Announce,
                7,
                1,
                false,
                false,
                NOW,
                PacketId(++ids),
                from.self,
                null,
                Announce("n", from.noiseStaticKey, from.signingKey, 1).encode(),
                null,
            )
        links.deliver(toAlice, PacketCodec.encode(unsigned.withSignature(from.sign(PacketCodec.signedBytes(unsigned)))))
    }

    /** What went on to Bob since the last look. */
    private fun TestScope.relayed(): List<ByteArray> {
        advanceTimeBy(BroadcastRelay.WAIT_MAX_MS + 1)
        return links.sent.filter { it.link == toBob }.map { it.bytes }.also { links.sent.clear() }
    }

    private fun test(body: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) { body() }

    @Test
    fun aGroupMessageOfEachSizeIsHandedOverAndRelayed() = test {
        router()
        announce(far)
        relayed()
        for (size in 0..2) {
            val frame = PacketCodec.encode(packet(payload = message(size).encode()))
            assertEquals(GroupMessage.SIZES[size], frame.size)
            links.deliver(toAlice, frame)
            assertContentEquals(frame, got.last().frame)
            assertEquals(toAlice, got.last().ingress)
            assertContentEquals(message(size).ciphertext, GroupMessage.of(got.last().packet).ciphertext)
            assertContentEquals(PacketCodec.relayed(frame, 7, 1), relayed().single())
        }
    }

    /** Nobody collects: this phone is in no group. */
    @Test
    fun aPhoneInNoGroupRelaysAllTheSame() = test {
        val router = router(collect = false)
        announce(far)
        relayed()
        repeat(GroupPackets.WAITING + 10) { links.deliver(toAlice, PacketCodec.encode(packet())) }
        assertTrue(relayed().isNotEmpty())
        assertEquals(0, router.counters.value.groupPacketsDropped)
    }

    @Test
    fun aCollectorThatHangsHoldsUpNothingAndTheLostOnesAreCounted() = test {
        val router = router(collect = false)
        backgroundScope.launch { router.groupPackets.collect { awaitCancellation() } }
        announce(far)
        repeat(GroupPackets.WAITING + 10) { links.deliver(toAlice, PacketCodec.encode(packet())) }
        assertEquals(9, router.counters.value.groupPacketsDropped, "one is with the collector")
        assertEquals(GroupPackets.WAITING + 11L, router.counters.value.packetsIn, "the router took them all")
    }

    @Test
    fun whatIsNotSignedByItsSenderGoesNowhere() = test {
        val router = router()
        announce(far)
        relayed()
        links.deliver(toAlice, PacketCodec.encode(packet(signer = bob)))
        val good = PacketCodec.encode(packet())
        // Each part that the signature covers: time, id, tag, head, ciphertext, the signature itself. (Another sender
        // is another signer.)
        for (at in listOf(11, 19, 30, 38, 60, good.size - 1)) links.deliver(
            toAlice,
            good.copyOf().also { it[at] = (it[at] + 1).toByte() },
        )
        links.deliver(
            toAlice,
            PacketCodec.encode(
                MeshPacket(
                    PacketType.GroupMessage,
                    7,
                    1,
                    true,
                    false,
                    NOW,
                    PacketId(++ids),
                    far.self,
                    null,
                    message().encode() + ByteArray(64),
                    null,
                ),
            ),
        )
        assertEquals(8, router.counters.value.badSignatureDrops)
        assertEquals(emptyList(), got)
        assertEquals(emptyList(), relayed())

        links.deliver(toAlice, good)
        assertEquals(1, got.size, "the altered copies did not make it a duplicate")
    }

    @Test
    fun whatHasNotTheShapeGoesNowhere() = test {
        val router = router()
        announce(far)
        relayed()
        links.deliver(toAlice, PacketCodec.encode(packet(padded = false)))
        links.deliver(toAlice, PacketCodec.encode(packet(fragment = true)))
        links.deliver(toAlice, PacketCodec.encode(packet(payload = message().encode() + 0)))
        links.deliver(toAlice, PacketCodec.encode(packet(payload = message().encode().copyOf(161))))
        links.deliver(toAlice, PacketCodec.encode(packet(payload = ByteArray(0))))
        links.deliver(toAlice, PacketCodec.encode(packet(recipient = me.self)))
        links.deliver(toAlice, PacketCodec.encode(packet(recipient = bob.self)))
        val whole = PacketCodec.encode(packet(payload = message(2).encode()))
        links.deliver(toAlice, whole + 0) // 1 025 B
        links.deliver(toAlice, whole.copyOf().also { it[PacketCodec.TTL_OFFSET] = 0x80.toByte() }) // TTL 8
        links.deliver(toAlice, whole.copyOf().also { it[PacketCodec.TTL_OFFSET] = 0xF1.toByte() })
        links.deliver(toAlice, whole.copyOf().also { it[PacketCodec.TTL_OFFSET] = 0x78 }) // 8 hops of 7
        assertEquals(11, router.counters.value.malformedDrops)
        assertEquals(emptyList(), got)
        assertEquals(emptyList(), relayed())
    }

    @Test
    fun aReplayAndOneOutsideTheClockWindowAreDropped() = test {
        val router = router()
        announce(far)
        relayed()
        val frame = PacketCodec.encode(packet())
        links.deliver(toAlice, frame)
        links.deliver(toBob, frame)
        assertEquals(1, got.size)
        assertEquals(1, router.counters.value.broadcastDedupDrops)
        for (off in listOf(-15 * 60_000L - 1, 15 * 60_000L + 1)) links.deliver(
            toAlice,
            PacketCodec.encode(packet(sentAt = NOW + currentTime + off)),
        )
        assertEquals(1, got.size)
        assertEquals(2, router.counters.value.clockSkewDrops)
    }

    @Test
    fun oneOfAnUnknownSenderWaitsForItsAnnounceAndGoesNowhereWithoutOne() = test {
        val router = router()
        links.deliver(toAlice, PacketCodec.encode(packet()))
        assertEquals(listOf(toAlice to far.self), links.announceRequestsSent)
        assertEquals(emptyList(), got)
        announce(far)
        assertEquals(1, got.size)
        relayed()

        val stranger = FakeIdentity(98)
        links.deliver(toAlice, PacketCodec.encode(packet(stranger)))
        advanceTimeBy(AnnounceTiming.UNKNOWN_SIGNER_HOLD_MS + 1)
        announce(stranger)
        assertEquals(1, got.size)
        assertEquals(1, router.counters.value.unknownSignerDrops)
    }

    @Test
    fun itCountsIntoTheShareOfItsSender() = test {
        val router = router()
        announce(far)
        relayed()
        repeat(200) { links.deliver(toAlice, PacketCodec.encode(packet())) }
        assertEquals(200, got.size, "for us it still counts")
        assertTrue(router.counters.value.broadcastSenderLimitDrops > 0)
        assertTrue(relayed().size < 200)
    }

    @Test
    fun ourOwnIsSignedOverTheStampThatItsPayloadSaw() = test {
        val router = router()
        var stamp: GroupStamp? = null
        assertIs<BroadcastResult.Sent>(
            router.broadcastGroup {
                stamp = it
                message(1)
            },
        )
        assertEquals(listOf(toAlice, toBob), links.sent.map { it.link })
        val frame = links.sent.first().bytes
        val packet = (PacketCodec.decode(frame) as Decoded.Ok).value
        assertEquals(512, frame.size)
        assertTrue(GroupMessage.isShape(packet))
        assertEquals(
            Triple(me.self, NOW, packet.packetId),
            stamp!!.let { Triple(it.sender, it.timestampMs, it.packetId) },
        )
        assertTrue(FakeCrypto.isSignedBy(me.signingKey, packet))
        links.deliver(toAlice, frame)
        assertEquals(emptyList(), got, "our own echo")
        assertFailsWith<IllegalArgumentException> { GroupMessage(ByteArray(8), ByteArray(12), ByteArray(100)) }
    }

    @Test
    fun oneThatAMemberHandedOverIsCheckedTheSameButForItsTime() {
        val keys = { packet: MeshPacket -> far.signingKey.takeIf { packet.sender == far.self } }
        val old = PacketCodec.encode(packet(sentAt = NOW - 70 * 3_600_000L))
        assertNotNull(FakeCrypto.groupPacket(old, keys))
        assertNull(FakeCrypto.groupPacket(old) { null }, "nobody we know")
        assertNull(FakeCrypto.groupPacket(old) { bob.signingKey })
        for (at in listOf(5, 30, 60, old.size - 1)) assertNull(
            FakeCrypto.groupPacket(old.copyOf().also { it[at] = (it[at] + 1).toByte() }, keys),
        )
        for (size in listOf(0, 1, 30, old.size - 1)) assertNull(FakeCrypto.groupPacket(old.copyOf(size), keys))
        assertNull(FakeCrypto.groupPacket(old + 0, keys))
        assertNull(FakeCrypto.groupPacket(PacketCodec.encode(packet(padded = false)), keys))
        assertNull(FakeCrypto.groupPacket(PacketCodec.encode(packet(recipient = me.self)), keys))
        val live =
            MeshPacket(
                PacketType.LiveMessage,
                7,
                0,
                true,
                false,
                NOW,
                PacketId(5),
                far.self,
                null,
                message().encode(),
                null,
            )
        assertNull(
            FakeCrypto.groupPacket(
                PacketCodec.encode(live.withSignature(far.sign(PacketCodec.signedBytes(live)))),
                keys,
            ),
            "another type",
        )
    }
}
