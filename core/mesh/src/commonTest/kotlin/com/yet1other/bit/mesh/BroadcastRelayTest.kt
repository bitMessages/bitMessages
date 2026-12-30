package com.yet1other.bit.mesh

import com.yet1other.bit.common.bytes.Decoded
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
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.TrafficClass
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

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

    private fun TestScope.router(limits: RelayLimits = RelayLimits(), gate: FakeGate = FakeGate()) =
        DefaultMeshRouter(
            me.self,
            links,
            backgroundScope,
            { currentTime },
            { NOW + currentTime },
            RandomBytes { ByteArray(it) { 100 } },
            me,
            FakeCrypto,
            gate,
            relayLimits = limits,
        )

    private fun packet(
        from: FakeIdentity,
        payload: SignedBroadcast,
        hops: Int,
        ttl: Int,
        type: PacketType = payload.type,
        sentAt: Long = NOW,
    ): MeshPacket {
        val unsigned =
            MeshPacket(type, ttl, hops, false, false, sentAt, PacketId(++ids), from.self, null, payload.encode(), null)
        return unsigned.withSignature(from.sign(PacketCodec.signedBytes(unsigned)))
    }

    private fun announce(from: FakeIdentity, seq: Long = 1, hops: Int = 0, ttl: Int = 7, sentAt: Long = NOW) =
        PacketCodec.encode(
            packet(from, Announce("n", from.noiseStaticKey, from.signingKey, seq), hops, ttl, sentAt = sentAt),
        )

    private fun live(from: FakeIdentity, hops: Int = 0, ttl: Int = 7) =
        PacketCodec.encode(packet(from, LiveMessage(ByteArray(16) { 3 }, "hi", null), hops, ttl))

    private fun ttl(frame: ByteArray, initial: Int, hops: Int) =
        frame.copyOf().also { it[PacketCodec.TTL_OFFSET] = (initial * 16 + hops).toByte() }

    private fun altered(frame: ByteArray, at: Int) = frame.copyOf().also { it[at] = (it[at] + 1).toByte() }

    private fun sentOn() = links.sent.map { it.link }

    private fun test(body: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) { body() }

    /** Links of [a] and [b] with each other, shown by announces of [a] that [b] got from it. */
    private suspend fun TestScope.linked(a: FakeIdentity, b: FakeIdentity, via: LinkId) {
        links.deliver(via, announce(a, seq = 1_000 + ids, hops = 1))
        advanceTimeBy(WAITED)
        links.sent.clear()
    }

    @Test
    fun aVerifiedBroadcastGoesToTheOthersAfterTheJitterWithOnlyTheTtlByteChanged() = test {
        val router = router()
        val frame = announce(far, hops = 2)
        links.deliver(toAlice, frame)
        advanceTimeBy(BroadcastRelay.WAIT_MIN_MS - 1)
        assertEquals(emptyList(), sentOn())
        advanceTimeBy(BroadcastRelay.WAIT_MAX_MS - BroadcastRelay.WAIT_MIN_MS + 2)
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
        advanceTimeBy(WAITED)
        assertEquals(listOf(toCarol), sentOn())
    }

    @Test
    fun forgedAlteredAndReplayedPacketsAreNotRelayed() = test {
        val router = router()
        val good = announce(far)
        links.deliver(toAlice, altered(good, 33)) // the nickname
        links.deliver(toAlice, altered(good, good.size - 1)) // the signature
        links.deliver(toAlice, altered(good, 5)) // the timestamp
        val unsigned =
            MeshPacket(
                PacketType.Announce,
                7,
                0,
                false,
                false,
                NOW,
                PacketId(77),
                far.self,
                null,
                Announce("n", far.noiseStaticKey, far.signingKey, 5).encode(),
                null,
            )
        links.deliver(toAlice, PacketCodec.encode(unsigned))
        // Bob's keys under Far's name.
        val stolen =
            MeshPacket(
                PacketType.Announce,
                7,
                0,
                false,
                false,
                NOW,
                PacketId(78),
                far.self,
                null,
                Announce("n", bob.noiseStaticKey, bob.signingKey, 5).encode(),
                null,
            )
        links.deliver(toAlice, PacketCodec.encode(stolen.withSignature(bob.sign(PacketCodec.signedBytes(stolen)))))
        advanceTimeBy(WAITED)
        assertEquals(emptyList(), sentOn())
        assertEquals(0, router.counters.value.relayedBroadcasts)

        links.deliver(toAlice, good)
        advanceTimeBy(WAITED)
        assertEquals(2, links.sent.size, "the altered copies did not make it a duplicate")
        links.deliver(toBob, good)
        links.deliver(toCarol, ttl(good, 7, 0))
        links.deliver(toAlice, announce(far, seq = 1)) // the same sequence in another packet
        links.deliver(toAlice, announce(far, seq = 0))
        advanceTimeBy(WAITED)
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
        advanceTimeBy(WAITED)
        assertEquals(
            setOf(toBob, toCarol),
            links.sent.filter { it.bytes.contentEquals(ttl(text, 7, 2)) }.map { it.link }.toSet(),
        )
    }

    // --- suppression ---------------------------------------------------------------------------------------

    @Test
    fun aNeighborThatSentItMeanwhileDoesNotGetIt() = test {
        router()
        val frame = announce(far, hops = 1)
        links.deliver(toAlice, frame)
        links.deliver(toBob, ttl(frame, 7, 2))
        advanceTimeBy(WAITED)
        assertEquals(listOf(toCarol), sentOn(), "Carol may have nobody but us")
    }

    @Test
    fun aNeighborLinkedToTheSenderDoesNotGetItAndTheLinkIsForgotten() = test {
        val router = router()
        linked(far, carol, via = toCarol) // Carol got it from Far itself
        links.deliver(toAlice, announce(far, seq = 5_000, hops = 1))
        advanceTimeBy(WAITED)
        assertEquals(listOf(toBob), sentOn())
        assertEquals(1, router.counters.value.broadcastSuppressedFrames)
        links.sent.clear()
        advanceTimeBy(BroadcastRelay.LINK_KNOWN_MS) // they may have parted
        links.deliver(toAlice, announce(far, seq = 5_001, hops = 1))
        advanceTimeBy(WAITED)
        assertEquals(listOf(toBob, toCarol), sentOn())
    }

    @Test
    fun itTakesTwoNeighborsThatHadItAndAreLinkedToTheTarget() = test {
        router()
        linked(carol, alice, via = toAlice)
        val first = announce(far, hops = 2)
        links.deliver(toAlice, first)
        links.deliver(toBob, first)
        advanceTimeBy(WAITED)
        assertEquals(listOf(toCarol), sentOn(), "only Alice is linked to Carol: she may lie or hold it back")
        links.sent.clear()

        linked(bob, carol, via = toCarol) // the other side shows it as well
        val second = announce(far, seq = 2, hops = 2)
        links.deliver(toAlice, second)
        advanceTimeBy(WAITED)
        assertEquals(listOf(toBob, toCarol), sentOn(), "Bob did not have it")
        links.sent.clear()
        val third = announce(far, seq = 3, hops = 2)
        links.deliver(toAlice, third)
        links.deliver(toBob, third)
        advanceTimeBy(WAITED)
        assertEquals(emptyList(), sentOn())
    }

    @Test
    fun anAlteredCopyDoesNotCountAsHeard() = test {
        router()
        val frame = announce(far, hops = 1)
        links.deliver(toAlice, frame)
        links.deliver(toBob, altered(frame, frame.size - 1))
        advanceTimeBy(WAITED)
        assertEquals(listOf(toBob, toCarol), sentOn())
    }

    // --- TTL -----------------------------------------------------------------------------------------------

    @Test
    fun theHopLimitEndsItAndACopyOnAShorterPathCarriesItFurther() = test {
        val router = router()
        links.deliver(toAlice, announce(far, hops = 7))
        links.deliver(toAlice, announce(far, seq = 2, hops = 3, ttl = 3))
        advanceTimeBy(WAITED)
        assertEquals(emptyList(), sentOn())
        assertEquals(2, router.counters.value.broadcastTtlDrops)

        val frame = announce(far, seq = 3, hops = 5)
        links.deliver(toAlice, frame)
        links.deliver(toBob, ttl(frame, 7, 2))
        advanceTimeBy(WAITED)
        assertContentEquals(ttl(frame, 7, 3), links.sent.single().bytes)
    }

    /** Six neighbors cut it to 5 until 2026-12-29: what lay beyond never got it. */
    @Test
    fun manyNeighborsDoNotShortenTheWay() = test {
        val router = router()
        for (n in 4L..7L) links.ready(n, FakeIdentity(n.toInt() * 10).self)
        links.deliver(toAlice, announce(far, hops = 1))
        links.deliver(toAlice, announce(far, seq = 2, hops = 6))
        links.deliver(toAlice, announce(far, seq = 3, hops = 7))
        links.deliver(toAlice, announce(bob, seq = 1, hops = 1, ttl = 3))
        advanceTimeBy(WAITED)
        assertEquals(
            setOf(0x72, 0x77, 0x32),
            links.sent.map { it.bytes[PacketCodec.TTL_OFFSET].toInt() }.toSet(),
            "never raised",
        )
        assertEquals(1, router.counters.value.broadcastTtlDrops)
    }

    @Test
    fun aFirstCopyWithItsHopsUsedUpDoesNotStopTheHonestOne() = test {
        router()
        val frame = announce(far, hops = 2)
        links.deliver(toBob, ttl(frame, 7, 7))
        advanceTimeBy(2_000)
        assertEquals(emptyList(), sentOn())
        links.deliver(toAlice, frame)
        advanceTimeBy(WAITED)
        assertEquals(listOf(toCarol), sentOn())
        assertContentEquals(ttl(frame, 7, 3), links.sent.single().bytes)
        links.deliver(toAlice, frame)
        advanceTimeBy(WAITED)
        assertEquals(1, links.sent.size, "once")
    }

    @Test
    fun aCopyWithALowTtlDuringTheWaitDoesNotShortenTheWay() = test {
        router()
        for ((seq, low) in listOf(1 to 1, 1 to 0, 3 to 1, 7 to 6).withIndex()) {
            for (liarFirst in listOf(false, true)) {
                val frame = announce(far, seq = seq * 2L + if (liarFirst) 1 else 0, hops = 2)
                val lie = ttl(frame, low.first, low.second)
                if (liarFirst) links.deliver(toBob, lie)
                links.deliver(toAlice, frame)
                if (!liarFirst) links.deliver(toBob, lie)
                advanceTimeBy(WAITED)
                assertEquals(listOf(toCarol), sentOn())
                assertContentEquals(ttl(frame, 7, 3), links.sent.single().bytes, "$low, liar first: $liarFirst")
                links.sent.clear()
            }
        }
    }

    @Test
    fun aNeighborOverItsShareThatIsFirstDoesNotStopTheOthersCopy() = test {
        router()
        repeat(70) { links.deliver(toBob, announce(FakeIdentity(1_000 + it))) }
        advanceTimeBy(WAITED)
        links.sent.clear()
        repeat(10) { links.deliver(toBob, announce(FakeIdentity(2_000 + it))) } // what came back meanwhile
        val frame = announce(far, hops = 2)
        links.deliver(toBob, frame)
        links.deliver(toAlice, frame)
        advanceTimeBy(WAITED)
        assertEquals(listOf(toCarol), links.sent.filter { it.bytes.contentEquals(ttl(frame, 7, 3)) }.map { it.link })
    }

    @Test
    fun aSenderOverItsShareDoesNotUseUpItsNeighbors() = test {
        val router = router()
        repeat(16 + 60) { links.deliver(toAlice, announce(far, seq = it + 1L)) }
        links.deliver(toAlice, announce(FakeIdentity(98)))
        advanceTimeBy(WAITED)
        assertEquals(0, router.counters.value.broadcastNeighborLimitDrops)
        assertEquals(17, router.counters.value.relayedBroadcasts)
    }

    @Test
    fun aCallerThatHandsOverAnothersPacketWithNoHopsTeachesNoLink() = test {
        // Bob, not Alice's neighbor here but ours, gives us Carol's announce as if he were Carol. What we pass on must
        // not say "I have a link to Carol" to the next phone.
        router()
        val stolen = announce(carol, hops = 0)
        links.deliver(toBob, stolen)
        advanceTimeBy(WAITED)
        assertEquals(listOf(toAlice), sentOn())
        assertContentEquals(ttl(stolen, 7, 2), links.sent.single().bytes)
        // From Carol herself it is true.
        links.sent.clear()
        val own = announce(carol, seq = 2, hops = 0)
        links.deliver(toCarol, own)
        advanceTimeBy(WAITED)
        assertEquals(
            listOf(toAlice),
            sentOn(),
            "Bob said he has a link to Carol: that keeps her packets from him alone",
        )
        assertContentEquals(ttl(own, 7, 1), links.sent.single().bytes)
    }

    @Test
    fun aClaimedLinkOfOneNeighborKeepsNothingFromAnother() = test {
        router()
        linked(carol, bob, via = toBob) // a lie
        val text = announce(far, hops = 1)
        links.deliver(toBob, text)
        links.deliver(toAlice, text)
        advanceTimeBy(WAITED)
        assertEquals(listOf(toCarol), sentOn())
    }

    @Test
    fun aCopyWithABrokenSignatureTeachesNoLink() = test {
        router()
        val frame = announce(far, hops = 3)
        links.deliver(toAlice, frame)
        advanceTimeBy(WAITED)
        links.sent.clear()
        links.deliver(toCarol, ttl(altered(frame, frame.size - 1), 7, 1)) // "Carol is linked to Far"
        val next = announce(far, seq = 2, hops = 3)
        links.deliver(toAlice, next)
        links.deliver(toBob, next)
        advanceTimeBy(WAITED)
        assertEquals(listOf(toCarol), sentOn())
    }

    // --- bounds ---------------------------------------------------------------------------------------------

    @Test
    fun whatIsKeptIsBounded() = test {
        val limits = RelayLimits(broadcastsPerNeighbor = RelayLimits.Rate(10_000, 10_000), maxSenders = 100)
        var counters = MeshCounters()
        val relay =
            BroadcastRelay(me.self, links, backgroundScope, { currentTime }, RandomBytes { ByteArray(it) }, limits) {
                counters = counters.it()
            }
        repeat(300) {
            val frame = announce(FakeIdentity(1_000 + it), hops = 1)
            relay.onNew((PacketCodec.decode(frame) as Decoded.Ok).value, frame, toAlice)
        }
        assertEquals(BroadcastRelay.MAX_LINKS_PER_NEIGHBOR, relay.sizes.knownLinks)
        assertEquals(100, relay.sizes.senderShares)
        assertEquals(BroadcastRelay.MAX_KEPT_PER_NEIGHBOR, relay.sizes.recent)
        for (n in 0L until 20L) {
            val link = links.ready(100 + n, PeerId(5_000 + n))
            repeat(40) {
                val frame = announce(FakeIdentity(10_000 + it), hops = 1)
                relay.onNew((PacketCodec.decode(frame) as Decoded.Ok).value, frame, link)
            }
        }
        assertEquals(BroadcastRelay.MAX_KEPT, relay.sizes.recent)
        links.gone(toAlice)
        relay.onLinks(links.links.value.values)
        assertEquals(20 * 40, relay.sizes.knownLinks, "a gone neighbor's links go")
    }

    @Test
    fun broadcastsTakeHalfOfALinksRelayQueueAtMost() = test {
        val router = router()
        links.stuck = setOf(toBob)
        repeat(40) { links.deliver(toAlice, announce(FakeIdentity(1_000 + it))) }
        advanceTimeBy(WAITED)
        assertEquals(32, links.sent.count { it.link == toBob })
        assertEquals(40, links.sent.count { it.link == toCarol })
        assertEquals(8, router.counters.value.broadcastQueueDrops)
        links.write()
        links.deliver(toAlice, announce(far))
        advanceTimeBy(WAITED)
        assertEquals(33, links.sent.count { it.link == toBob }, "room again")
    }

    // --- limits --------------------------------------------------------------------------------------------

    @Test
    fun oneSenderHasItsShareAndOthersKeepTheirs() = test {
        val router = router()
        repeat(30) { links.deliver(toAlice, announce(far, seq = it + 1L)) }
        links.deliver(toBob, announce(far, seq = 100)) // its share is one for all neighbors: the sender is proven
        links.deliver(toAlice, announce(FakeIdentity(98)))
        advanceTimeBy(WAITED)
        assertEquals(16 + 1, router.counters.value.relayedBroadcasts)
        assertEquals(15, router.counters.value.broadcastSenderLimitDrops)
        assertEquals(32, router.counters.value.packetsIn, "we still take them ourselves")
        advanceTimeBy(1_000)
        links.deliver(toAlice, announce(far, seq = 200))
        advanceTimeBy(WAITED)
        assertEquals(18, router.counters.value.relayedBroadcasts, "2 a second again")
    }

    @Test
    fun oneNeighborWithManyNamesHasItsShareAndOthersKeepTheirs() = test {
        val router = router()
        repeat(100) { links.deliver(toAlice, announce(FakeIdentity(1_000 + it))) }
        links.deliver(toBob, announce(far))
        advanceTimeBy(WAITED)
        assertEquals(60 + 1, router.counters.value.relayedBroadcasts)
        assertEquals(40, router.counters.value.broadcastNeighborLimitDrops)
        links.gone(toAlice)
        val again = links.ready(9, alice.self)
        repeat(8) { links.deliver(again, announce(FakeIdentity(2_000 + it))) }
        assertEquals(
            42,
            router.counters.value.broadcastNeighborLimitDrops,
            "a reconnect does not fill the share (6 came back)",
        )
    }

    @Test
    fun aFullQueueOfOneLinkDoesNotHoldTheOthers() = test {
        val router = router()
        links.full = setOf(toBob)
        links.deliver(toAlice, announce(far))
        advanceTimeBy(WAITED)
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
        advanceTimeBy(WAITED)
        links.sent.clear()
        links.requestAnnounce(toCarol, FakeIdentity(55).self) // unknown: no answer, and no 2 s wait
        links.requestAnnounce(toCarol, far.self)
        links.requestAnnounce(toCarol, far.self)
        assertContentEquals(ttl(latest, 7, 2), links.sent.single().bytes)
        assertEquals(toCarol, links.sent.single().link)
        assertEquals(1, router.counters.value.announceRequestsAnswered)
        advanceTimeBy(MeshPeerDirectory.SILENT_MS)
        links.requestAnnounce(toCarol, far.self)
        assertEquals(
            1,
            links.sent.size,
            "not heard for as long as the directory shows it: we do not tell that it was here",
        )
    }

    @Test
    fun theKeptAnnounceOfANeighborThatLeftDoesNotSayThatWeHaveALink() = test {
        router()
        val frame = announce(alice, hops = 0)
        links.deliver(toAlice, frame)
        advanceTimeBy(WAITED)
        links.sent.clear()
        links.requestAnnounce(toCarol, alice.self)
        assertContentEquals(ttl(frame, 7, 1), links.sent.single().bytes)
        links.gone(toAlice)
        links.sent.clear()
        advanceTimeBy(3_000)
        links.requestAnnounce(toCarol, alice.self)
        assertContentEquals(ttl(frame, 7, 2), links.sent.single().bytes)
    }

    private companion object {
        const val WAITED = BroadcastRelay.WAIT_MAX_MS + 20
    }
}
