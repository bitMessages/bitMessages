package com.yet1other.bit.mesh

import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.mesh.BroadcastSendTest.Companion.NOW
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.LiveMessage
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.mesh.wire.SignedBroadcast
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.TrafficClass
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** One phone between others: which broadcasts go on, where, when, and the limits (ADR-020 B, ADR-011). */
@OptIn(ExperimentalCoroutinesApi::class)
class BroadcastRelayTest {

    private val me = FakeIdentity(1)
    private val alice = FakeIdentity(10)
    private val bob = FakeIdentity(20)
    private val carol = FakeIdentity(30)
    private val far = FakeIdentity(99) // nobody's neighbor here

    private val links = FakeLinks(me.self)
    private val toAlice = links.ready(1, alice.self)
    private val toBob = links.ready(2, bob.self)
    private val toCarol = links.ready(3, carol.self)
    private var ids = 0L

    private fun TestScope.router(limits: RelayLimits = RelayLimits(), gate: FakeGate = FakeGate()) = DefaultMeshRouter(
        me.self, links, backgroundScope, { currentTime }, { NOW + currentTime }, RandomBytes { ByteArray(it) { 100 } },
        me, FakeCrypto, gate, relayLimits = limits,
    )

    private fun packet(from: FakeIdentity, payload: SignedBroadcast, hops: Int, ttl: Int, type: PacketType = payload.type, sentAt: Long = NOW): MeshPacket {
        val unsigned = MeshPacket(type, ttl, hops, false, false, sentAt, PacketId(++ids), from.self, null, payload.encode(), null)
        return unsigned.withSignature(from.sign(PacketCodec.signedBytes(unsigned)))
    }

    private fun announce(from: FakeIdentity, seq: Long = 1, hops: Int = 0, ttl: Int = 7, sentAt: Long = NOW) =
        PacketCodec.encode(packet(from, Announce("n", from.noiseStaticKey, from.signingKey, seq), hops, ttl, sentAt = sentAt))

    private fun live(from: FakeIdentity, hops: Int = 0, ttl: Int = 7) =
        PacketCodec.encode(packet(from, LiveMessage(ByteArray(16) { 3 }, "hi", null), hops, ttl))

    private fun ttl(frame: ByteArray, initial: Int, hops: Int) = frame.copyOf().also { it[PacketCodec.TTL_OFFSET] = (initial * 16 + hops).toByte() }
    private fun altered(frame: ByteArray, at: Int) = frame.copyOf().also { it[at] = (it[at] + 1).toByte() }
    private fun sentOn() = links.sent.map { it.link }
    private fun test(body: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) { body() }

    /** Links of [a] and [b] with each other, shown by announces of [a] that [b] got from it. */
    private suspend fun TestScope.linked(a: FakeIdentity, b: FakeIdentity, via: LinkId) {
        links.deliver(via, announce(a, seq = 1_000 + ids, hops = 1))
        advanceTimeBy(100)
        links.sent.clear()
    }

    @Test
    fun aVerifiedBroadcastGoesToTheOthersAfterTheJitterWithOnlyTheTtlByteChanged() = test {
        val router = router()
        val frame = announce(far, hops = 2)
        links.deliver(toAlice, frame)
        advanceTimeBy(19)
        assertEquals(emptyList(), sentOn())
        advanceTimeBy(62)
        assertEquals(listOf(toBob, toCarol), sentOn(), "never back to Alice")
        links.sent.forEach {
            assertContentEquals(ttl(frame, 7, 3), it.bytes)
            assertEquals(TrafficClass.Relay, it.cls, "behind our own traffic")
        }
        assertEquals(1, router.counters.value.relayedBroadcasts)
        assertEquals(2, router.counters.value.relayedBroadcastFrames)
        advanceTimeBy(60_000)
        assertEquals(2, links.sent.size, "once")
        assertEquals(emptyList(), links.hopAcksSent)
    }

    @Test
    fun neverBackToANeighborThatHadItOnAnotherLinkEitherNorToItsSender() = test {
        router()
        links.ready(4, alice.self)
        links.deliver(toAlice, announce(bob, hops = 1))
        advanceTimeBy(100)
        assertEquals(listOf(toCarol), sentOn())
    }

    @Test
    fun forgedAlteredAndReplayedPacketsAreNotRelayed() = test {
        val router = router()
        val good = announce(far)
        links.deliver(toAlice, altered(good, 33)) // the nickname
        links.deliver(toAlice, altered(good, good.size - 1)) // the signature
        links.deliver(toAlice, altered(good, 5)) // the timestamp
        val unsigned = MeshPacket(PacketType.Announce, 7, 0, false, false, NOW, PacketId(77), far.self, null, Announce("n", far.noiseStaticKey, far.signingKey, 5).encode(), null)
        links.deliver(toAlice, PacketCodec.encode(unsigned))
        // Bob's keys under Far's name.
        val stolen = MeshPacket(PacketType.Announce, 7, 0, false, false, NOW, PacketId(78), far.self, null, Announce("n", bob.noiseStaticKey, bob.signingKey, 5).encode(), null)
        links.deliver(toAlice, PacketCodec.encode(stolen.withSignature(bob.sign(PacketCodec.signedBytes(stolen)))))
        advanceTimeBy(100)
        assertEquals(emptyList(), sentOn())
        assertEquals(0, router.counters.value.relayedBroadcasts)

        links.deliver(toAlice, good)
        advanceTimeBy(100)
        assertEquals(2, links.sent.size, "the altered copies did not make it a duplicate")
        links.deliver(toBob, good)
        links.deliver(toCarol, ttl(good, 7, 0))
        links.deliver(toAlice, announce(far, seq = 1)) // the same sequence in another packet
        links.deliver(toAlice, announce(far, seq = 0))
        advanceTimeBy(100)
        assertEquals(2, links.sent.size, "a replay goes nowhere")
    }

    @Test
    fun whatTheGateRefusesAndWhatWeCannotCheckIsNotRelayed() = test {
        router(gate = FakeGate { false })
        links.deliver(toAlice, announce(far))
        links.deliver(toAlice, live(far))
        val leave = packet(far, LiveMessage(ByteArray(16), "x", null), 0, 7, type = PacketType(0x02))
        links.deliver(toAlice, PacketCodec.encode(leave))
        advanceTimeBy(10_000)
        assertEquals(emptyList(), sentOn())
    }

    @Test
    fun aLiveTextIsRelayedOnceItsSignatureCouldBeChecked() = test {
        router()
        val text = live(far, hops = 1)
        links.deliver(toAlice, text)
        advanceTimeBy(1_000)
        assertEquals(emptyList(), sentOn(), "held: no announce of its sender yet")
        links.deliver(toAlice, announce(far, hops = 1))
        advanceTimeBy(100)
        assertEquals(setOf(toBob, toCarol), links.sent.filter { it.bytes.contentEquals(ttl(text, 7, 2)) }.map { it.link }.toSet())
    }

    // --- suppression ---------------------------------------------------------------------------------------

    @Test
    fun aNeighborThatSentItMeanwhileDoesNotGetIt() = test {
        router()
        val frame = announce(far, hops = 1)
        links.deliver(toAlice, frame)
        links.deliver(toBob, ttl(frame, 7, 2))
        advanceTimeBy(100)
        assertEquals(listOf(toCarol), sentOn(), "Carol may have nobody but us")
    }

    @Test
    fun heardTwiceItDoesNotGoToANeighborThatIsLinkedToOneOfTheTwo() = test {
        val router = router()
        linked(carol, alice, via = toAlice)
        val frame = announce(far, hops = 1)
        links.deliver(toAlice, frame)
        links.deliver(toBob, ttl(frame, 7, 2))
        advanceTimeBy(100)
        assertEquals(emptyList(), sentOn())
        assertEquals(1, router.counters.value.broadcastSuppressedFrames)

        // Heard once: the link alone does not suppress (ADR-020 B).
        links.deliver(toAlice, announce(far, seq = 2, hops = 1))
        advanceTimeBy(100)
        assertEquals(listOf(toBob, toCarol), sentOn())
        links.sent.clear()

        // Carol may have left Alice: what we saw of their link is too old.
        advanceTimeBy(BroadcastRelay.LINK_KNOWN_MS)
        val late = announce(far, seq = 3, hops = 1)
        links.deliver(toAlice, late)
        links.deliver(toBob, late)
        advanceTimeBy(100)
        assertEquals(listOf(toCarol), sentOn())
    }

    @Test
    fun anAlteredCopyDoesNotCountAsHeard() = test {
        router()
        val frame = announce(far, hops = 1)
        links.deliver(toAlice, frame)
        links.deliver(toBob, altered(frame, frame.size - 1))
        advanceTimeBy(100)
        assertEquals(listOf(toBob, toCarol), sentOn())
    }

    // --- TTL -----------------------------------------------------------------------------------------------

    @Test
    fun theHopLimitEndsItAndACopyOnAShorterPathCarriesItFurther() = test {
        val router = router()
        links.deliver(toAlice, announce(far, hops = 7))
        links.deliver(toAlice, announce(far, seq = 2, hops = 3, ttl = 3))
        advanceTimeBy(100)
        assertEquals(emptyList(), sentOn())
        assertEquals(2, router.counters.value.broadcastTtlDrops)

        val frame = announce(far, seq = 3, hops = 5)
        links.deliver(toAlice, frame)
        links.deliver(toBob, ttl(frame, 7, 2))
        advanceTimeBy(100)
        assertContentEquals(ttl(frame, 7, 3), links.sent.single().bytes)
    }

    @Test
    fun withSixNeighborsTheTtlIsAtMostFive() = test {
        val router = router()
        links.ready(4, FakeIdentity(40).self)
        links.ready(5, FakeIdentity(50).self)
        links.ready(6, FakeIdentity(50).self) // the fifth neighbor twice
        val five = announce(far, hops = 1)
        links.deliver(toAlice, five)
        advanceTimeBy(100)
        assertTrue(links.sent.all { it.bytes[PacketCodec.TTL_OFFSET].toInt() == 0x72 })
        links.sent.clear()
        links.ready(7, FakeIdentity(60).self)
        links.deliver(toAlice, announce(far, seq = 2, hops = 4))
        links.deliver(toAlice, announce(far, seq = 3, hops = 5))
        links.deliver(toAlice, announce(bob, seq = 1, hops = 1, ttl = 3))
        advanceTimeBy(100)
        assertEquals(setOf(0x55, 0x32), links.sent.map { it.bytes[PacketCodec.TTL_OFFSET].toInt() }.toSet(), "never raised")
        assertEquals(1, router.counters.value.broadcastTtlDrops)
    }

    // --- limits --------------------------------------------------------------------------------------------

    @Test
    fun oneSenderHasItsShareAndOthersKeepTheirs() = test {
        val router = router()
        repeat(30) { links.deliver(toAlice, announce(far, seq = it + 1L)) }
        links.deliver(toBob, announce(far, seq = 100)) // its share is one for all neighbors: the sender is proven
        links.deliver(toAlice, announce(FakeIdentity(98)))
        advanceTimeBy(100)
        assertEquals(16 + 1, router.counters.value.relayedBroadcasts)
        assertEquals(15, router.counters.value.broadcastSenderLimitDrops)
        assertEquals(32, router.counters.value.packetsIn, "we still take them ourselves")
        advanceTimeBy(1_000)
        links.deliver(toAlice, announce(far, seq = 200))
        advanceTimeBy(100)
        assertEquals(18, router.counters.value.relayedBroadcasts, "2 a second again")
    }

    @Test
    fun oneNeighborWithManyNamesHasItsShareAndOthersKeepTheirs() = test {
        val router = router()
        repeat(100) { links.deliver(toAlice, announce(FakeIdentity(1_000 + it))) }
        links.deliver(toBob, announce(far))
        advanceTimeBy(100)
        assertEquals(60 + 1, router.counters.value.relayedBroadcasts)
        assertEquals(40, router.counters.value.broadcastNeighborLimitDrops)
        links.gone(toAlice)
        val again = links.ready(9, alice.self)
        links.deliver(again, announce(FakeIdentity(2_000)))
        links.deliver(again, announce(FakeIdentity(2_001)))
        links.deliver(again, announce(FakeIdentity(2_002)))
        assertEquals(42, router.counters.value.broadcastNeighborLimitDrops, "a reconnect does not fill the share (1 came back)")
    }

    @Test
    fun aFullQueueOfOneLinkDoesNotHoldTheOthers() = test {
        val router = router()
        links.full = setOf(toBob)
        links.deliver(toAlice, announce(far))
        advanceTimeBy(100)
        assertEquals(listOf(toCarol), sentOn())
        assertEquals(1, router.counters.value.broadcastQueueDrops)
    }

    // --- the kept announce of another phone (ADR-033 §7) ---------------------------------------------------

    @Test
    fun aNeighborThatAsksForAFarPhoneGetsItsKeptAnnounce() = test {
        val router = router()
        links.deliver(toAlice, announce(far, seq = 1, hops = 1))
        val latest = announce(far, seq = 2, hops = 1)
        links.deliver(toAlice, latest)
        advanceTimeBy(100)
        links.sent.clear()
        links.requestAnnounce(toCarol, FakeIdentity(55).self) // unknown: no answer, and no 2 s wait
        links.requestAnnounce(toCarol, far.self)
        links.requestAnnounce(toCarol, far.self)
        assertContentEquals(ttl(latest, 7, 2), links.sent.single().bytes)
        assertEquals(toCarol, links.sent.single().link)
        assertEquals(1, router.counters.value.announceRequestsAnswered)
        advanceTimeBy(15 * 60_000L + 1)
        links.requestAnnounce(toCarol, far.self)
        assertEquals(1, links.sent.size, "nobody would take it any more")
    }
}
