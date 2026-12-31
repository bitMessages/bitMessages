package com.yet1other.bit.mesh

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.mesh.wire.FragmentPayload
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.TrafficClass
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/** One relay and its links: what goes where, what is acked, and the limits (§5.7, ADR-020 B, ADR-028). */
@OptIn(ExperimentalCoroutinesApi::class)
class RelayTest {

    private val me = PeerId(1)
    private val alice = PeerId(10) // the neighbor packets come from
    private val bob = PeerId(20)
    private val carol = PeerId(30)
    private val far = PeerId(99) // nobody's neighbor here

    private val links = FakeLinks(me)
    private val fromAlice = links.ready(1, alice)
    private val toBob = links.ready(2, bob)
    private val toCarol = links.ready(3, carol)

    /** Every link is bound, as after LINK_BIND, unless a test gives other [bound] links. */
    private fun TestScope.router(
        limits: RelayLimits = RelayLimits(),
        bound: Map<PeerId, LinkId>? = null,
    ): DefaultMeshRouter {
        var n = 0
        val ids = RandomBytes { size -> ByteArray(size).also { it[size - 1] = (++n).toByte() } }
        val router = DefaultMeshRouter(me, links, backgroundScope, { currentTime }, { NOW }, ids, relayLimits = limits)
        if (bound != null) router.setBound(bound)
        else backgroundScope.launch { router.neighborLinks.collect(router::setBound) }
        return router
    }

    private fun packet(
        id: Long,
        to: PeerId = far,
        from: PeerId = alice,
        type: PacketType = PacketType.NoiseTransport,
        hops: Int = 0,
        ttl: Int = 7,
        sentAt: Long = NOW,
    ) =
        PacketCodec.encode(
            MeshPacket(
                type,
                ttl,
                hops,
                true,
                false,
                sentAt,
                PacketId(id),
                from,
                to,
                ByteArray(200) { it.toByte() },
                null,
            ),
        )

    private fun sentOn() = links.sent.map { it.link }

    private fun test(body: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) { body() }

    // --- where it goes -------------------------------------------------------------------------------------

    @Test
    fun aPacketForAFarPeerGoesToEveryOtherLinkWithOnlyTheTtlByteChanged() = test {
        val router = router()
        val bytes = packet(1, hops = 2)
        links.deliver(fromAlice, bytes)

        assertEquals(listOf(toBob, toCarol), sentOn(), "never back to alice")
        val expected = bytes.copyOf().also { it[2] = 0x73 }
        links.sent.forEach {
            assertContentEquals(expected, it.bytes)
            assertEquals(TrafficClass.Relay, it.cls)
        }
        assertEquals(emptyList(), links.awaitedAcks, "a missing relay ack never ends a link")
        advanceTimeBy(60)
        assertEquals(listOf(Triple(fromAlice, 1L, 0)), links.hopAcksSent, "custody")
        assertEquals(1, router.counters.value.relayedPackets)
        assertEquals(2, router.counters.value.relayedFrames)
        assertEquals(0, router.counters.value.packetsIn)
    }

    @Test
    fun aPacketForANeighborGoesOnlyToIt() = test {
        router()
        links.deliver(fromAlice, packet(1, to = carol))
        assertEquals(listOf(toCarol), sentOn())
    }

    @Test
    fun untilTheLinkIsBoundAPacketForANeighborTakesTheOtherLinksToo() = test {
        val router = router(bound = emptyMap())
        links.deliver(fromAlice, packet(1, to = carol))
        assertEquals(listOf(toCarol, toBob), sentOn(), "its own link first")

        router.setBound(mapOf(carol to toCarol))
        links.deliver(fromAlice, packet(2, to = carol))
        assertEquals(listOf(toCarol), sentOn().drop(2), "bound: alone")

        links.gone(toCarol)
        val again = links.ready(4, carol)
        links.deliver(fromAlice, packet(3, to = carol))
        assertEquals(listOf(again, toBob), sentOn().drop(3), "a new link is not bound yet")
    }

    @Test
    fun onItsLastHopAPacketGoesOnlyToTheRecipientBoundOrNot() = test {
        router(bound = emptyMap())
        links.deliver(fromAlice, packet(1, hops = 6, to = carol))
        assertEquals(listOf(toCarol), sentOn())
    }

    @Test
    fun neverBackToTheNeighborItCameFromOnAnotherLinkEither() = test {
        val router = router()
        links.gone(toBob)
        links.gone(toCarol)
        links.ready(4, alice)
        links.deliver(fromAlice, packet(1))
        advanceTimeBy(60)
        assertEquals(emptyList(), sentOn())
        assertEquals(emptyList(), links.hopAcksSent, "nowhere to send it, so no custody")
        assertEquals(1, router.counters.value.relayNoRouteDrops)
    }

    @Test
    fun theHopLimitEndsIt() = test {
        val router = router()
        links.deliver(fromAlice, packet(1, hops = 7))
        links.deliver(fromAlice, packet(2, hops = 2, ttl = 2, to = carol))
        links.deliver(fromAlice, packet(3, hops = 6)) // every neighbor would drop it
        assertEquals(emptyList(), sentOn())
        assertEquals(3, router.counters.value.relayTtlDrops)
        links.deliver(fromAlice, packet(4, hops = 6, to = carol))
        assertEquals(listOf(toCarol), sentOn(), "the last hop, to the recipient itself")
        assertEquals(0x77, links.sent.single().bytes[2].toInt())
    }

    @Test
    fun aCopyIsDroppedAndAcked() = test {
        val router = router()
        links.deliver(fromAlice, packet(1))
        links.deliver(toBob, packet(1, hops = 1))
        advanceTimeBy(60)
        assertEquals(2, links.sent.size)
        assertEquals(setOf(Triple(fromAlice, 1L, 0), Triple(toBob, 1L, 0)), links.hopAcksSent.toSet())
        assertEquals(1, router.counters.value.relayDuplicateDrops)
        assertEquals(0, router.counters.value.dedupDrops)
    }

    @Test
    fun ourOwnPacketComingBackIsNotRelayed() = test {
        val router = router()
        links.deliver(fromAlice, packet(1, from = me, hops = 1))
        assertEquals(emptyList(), sentOn())
        assertEquals(1, router.counters.value.relayDuplicateDrops)
    }

    @Test
    fun unknownDirectedTypesAreRelayedFileDataAndBadPacketsAreNot() = test {
        val router = router()
        links.deliver(fromAlice, packet(1, type = PacketType.FileChunk))
        links.deliver(fromAlice, packet(2, type = PacketType.LiveMessage))
        links.deliver(fromAlice, packet(3, sentAt = NOW - 16 * 60_000))
        links.deliver(fromAlice, packet(4).also { it[0] = 2 })
        assertEquals(emptyList(), sentOn())
        assertEquals(1, router.counters.value.relayFileDrops)
        links.deliver(fromAlice, packet(5, type = PacketType(0x7E)))
        assertEquals(2, links.sent.size, "§5.9: an unknown type is relayed per its flags")
    }

    @Test
    fun aFragmentIsRelayedAtOnce() = test {
        router()
        links.deliver(fromAlice, packet(1, type = PacketType.Fragment, to = carol))
        assertEquals(listOf(toCarol), sentOn())
    }

    // --- custody ------------------------------------------------------------------------------------------

    @Test
    fun withoutAHopAckAForwardGoesOutTwiceMoreAndThenNoMore() = test {
        val router = router()
        links.deliver(fromAlice, packet(1, to = carol))
        advanceTimeBy(4_999)
        assertEquals(1, links.sent.size)
        advanceTimeBy(2)
        assertEquals(2, links.sent.size)
        advanceTimeBy(60_000)
        assertEquals(3, links.sent.size)
        assertEquals(2, router.counters.value.relayResends)
        assertEquals(1, router.counters.value.relayUnacked)
    }

    @Test
    fun aFrameStillInTheLinkQueueIsNotQueuedAgain() = test {
        router()
        links.stuck = setOf(toCarol)
        links.deliver(fromAlice, packet(1, to = carol))
        advanceTimeBy(60_000)
        assertEquals(1, links.sent.size, "nothing was written yet")
        links.write()
        advanceTimeBy(4_999)
        assertEquals(1, links.sent.size, "the count starts at the end of the write")
        advanceTimeBy(2)
        assertEquals(2, links.sent.size)
    }

    @Test
    fun onlyTheLinkThatWroteItsCopyGetsAnother() = test {
        router()
        links.stuck = setOf(toCarol)
        links.deliver(fromAlice, packet(1))
        advanceTimeBy(60_000)
        assertEquals(listOf(toBob, toCarol, toBob, toBob), sentOn())
    }

    @Test
    fun aCopyLostInTheQueueOfAGoneLinkIsSentOnTheNextRoute() = test {
        router()
        links.gone(toBob)
        links.stuck = setOf(toCarol)
        links.deliver(fromAlice, packet(1))
        advanceTimeBy(20_000)
        links.gone(toCarol)
        val toDave = links.ready(4, PeerId(40))
        advanceTimeBy(5_001)
        assertEquals(listOf(toCarol, toDave), sentOn())
    }

    @Test
    fun theFirstAckFromANeighborItWentToEndsIt() = test {
        val router = router()
        links.deliver(fromAlice, packet(1))
        links.hopAck(fromAlice, 1L) // it never went there
        advanceTimeBy(5_001)
        assertEquals(4, links.sent.size, "that ack did not count")
        links.hopAck(toBob, 1L)
        advanceTimeBy(60_000)
        assertEquals(4, links.sent.size)
        assertEquals(0, router.counters.value.relayUnacked)
    }

    @Test
    fun aResendTakesTheRouteOfThatMoment() = test {
        router()
        links.gone(toBob)
        links.deliver(fromAlice, packet(1))
        links.gone(toCarol)
        val toDave = links.ready(4, PeerId(40))
        links.ready(5, alice) // the neighbor it came from, on a new link
        advanceTimeBy(5_001)
        assertEquals(listOf(toCarol, toDave), sentOn())
    }

    @Test
    fun aHandshakeToItsRecipientIsNotSentAgain() = test {
        router()
        links.deliver(fromAlice, packet(1, to = carol, type = PacketType.NoiseHandshake))
        advanceTimeBy(60_000)
        assertEquals(1, links.sent.size, "a recipient never acks a handshake")
    }

    @Test
    fun aPacketRefusedForAFullQueueMayComeAgain() = test {
        val router = router()
        links.full = setOf(toBob, toCarol)
        links.deliver(fromAlice, packet(1))
        advanceTimeBy(60)
        assertEquals(emptyList(), links.hopAcksSent)
        assertEquals(1, router.counters.value.relayQueueDrops)
        links.full = emptySet()
        links.deliver(fromAlice, packet(1))
        assertEquals(2, links.sent.size)
    }

    // --- limits -------------------------------------------------------------------------------------------

    @Test
    fun aSenderOverItsShareIsRefusedAndNobodyElse() = test {
        val router = router()
        repeat(100) { links.deliver(fromAlice, packet(it + 1L, to = carol)) }
        assertEquals(64, links.sent.size)
        assertEquals(36, router.counters.value.relaySenderLimitDrops)
        links.deliver(fromAlice, packet(1_000, to = carol, from = PeerId(77)))
        links.deliver(toBob, packet(1_001, to = carol)) // the same sender name on another link
        assertEquals(66, links.sent.size)
        advanceTimeBy(1_000)
        repeat(100) { links.deliver(fromAlice, packet(it + 2_000L, to = carol)) }
        assertEquals(
            8,
            links.sent.count { it.idIn(2_000L until 2_100L) && it.cls == TrafficClass.Relay },
            "8 more after a second",
        )
    }

    @Test
    fun aNeighborWithManySenderNamesIsRefusedTooAndOthersAreNot() = test {
        val router = router()
        repeat(500) { links.deliver(fromAlice, packet(it + 1L, to = carol, from = PeerId(1_000L + it))) }
        assertEquals(120, links.sent.size)
        assertEquals(380, router.counters.value.relayNeighborLimitDrops)
        links.deliver(toBob, packet(9_999, to = carol, from = bob))
        assertEquals(121, links.sent.size)
    }

    @Test
    fun aReconnectGivesNoNewBurst() = test {
        val router = router()
        var link = fromAlice
        var n = 0L
        repeat(5) { round ->
            repeat(200) { links.deliver(link, packet(++n, to = carol, from = PeerId(1_000 + n))) }
            links.gone(link)
            link = links.ready(10L + round, alice)
        }
        assertEquals(120, router.counters.value.relayedPackets)
        repeat(200) { links.deliver(link, packet(++n, to = carol)) } // one sender: its share holds over links too
        advanceTimeBy(10_000)
        assertEquals(120, router.counters.value.relayedPackets)
        links.gone(link)
        links.deliver(links.ready(99, alice), packet(++n, to = carol))
        assertEquals(121, router.counters.value.relayedPackets)
    }

    @Test
    fun oneNeighborCannotTakeEveryResendPlace() = test {
        val router = router()
        repeat(100) { links.deliver(fromAlice, packet(it + 1L, to = carol, from = PeerId(1_000L + it))) }
        links.deliver(toBob, packet(500, to = carol, from = bob))
        links.sent.clear()
        advanceTimeBy(5_001)
        assertEquals(1, links.sent.count { it.idIn(500L..500L) }, "bob's packet is sent again")
        assertEquals(33, links.sent.size, "and 32 of alice's")
        advanceTimeBy(60_000)
        assertEquals(33, router.counters.value.relayUnacked)
    }

    @Test
    fun aForgedPacketWithTheSameIdDoesNotTakeTheResendOfTheRealOne() = test {
        router()
        links.deliver(toBob, packet(1, to = carol, from = PeerId(666)))
        links.deliver(fromAlice, packet(1, to = carol))
        links.hopAck(toCarol, 1L)
        links.sent.clear()
        advanceTimeBy(5_001)
        val again = assertIs<Decoded.Ok<MeshPacket>>(PacketCodec.decode(links.sent.single().bytes)).value
        assertEquals(alice, again.sender)
        links.hopAck(toCarol, 1L)
        advanceTimeBy(60_000)
        assertEquals(1, links.sent.size)
    }

    private fun FakeLinks.Sent.idIn(ids: LongRange): Boolean =
        assertIs<Decoded.Ok<MeshPacket>>(PacketCodec.decode(bytes)).value.packetId.value in ids

    // --- large packets --------------------------------------------------------------------------------------

    /** Fragment [index] of nine of the large packet [whole]. */
    private fun part(whole: Long, index: Int, to: PeerId = carol, from: PeerId = alice, count: Int = 9) =
        PacketCodec.encode(
            MeshPacket(
                PacketType.Fragment,
                7,
                0,
                false,
                false,
                NOW,
                PacketId(whole * 100 + index),
                from,
                to,
                FragmentPayload(whole, index, count, PacketType.NoiseTransport, ByteArray(200)).encode(),
                null,
            ),
        )

    /** The whole large packet, or the rest of it; how many of its fragments we took. */
    private suspend fun DefaultMeshRouter.give(
        whole: Long,
        over: LinkId = fromAlice,
        to: PeerId = carol,
        from: PeerId = alice,
        indexes: IntRange = 0..8,
    ): Int {
        val before = counters.value.relayedPackets
        for (index in indexes) links.deliver(over, part(whole, index, to, from))
        return (counters.value.relayedPackets - before).toInt()
    }

    @Test
    fun aLargePacketIsTakenWithRoomForAllOfItOrNotAtAllAndAResendIsDecidedAnew() = test {
        val router = router(RelayLimits(partsQueue = 40)) // 20 for each of alice and bob
        links.stuck = setOf(toCarol)
        assertEquals(listOf(9, 9, 0), (1L..3L).map { router.give(it) })
        assertTrue(links.sent.all { it.cls == TrafficClass.RelayedParts })
        assertEquals(9, router.counters.value.relayQueueDrops)
        assertTrue(links.hopAcksSent.none { it.second in 300L until 309L }, "the refused one is not acked")
        advanceTimeBy(4_000)
        links.write()
        advanceTimeBy(1_000)
        assertEquals(9, router.give(3), "the resend, now with room")
    }

    @Test
    fun aRefusedPacketStaysRefusedWithinOneRunOfItsFragments() = test {
        val router = router(RelayLimits(partsQueue = 40))
        links.stuck = setOf(toCarol)
        router.give(1)
        router.give(2)
        assertEquals(0, router.give(3, indexes = 0..3))
        links.write()
        assertEquals(0, router.give(3, indexes = 4..8), "without its first fragments it is worth nothing")
        assertEquals(9, router.give(3))
    }

    @Test
    fun oneFragmentThatClaimsManyHoldsNoRoomOfOthers() = test {
        val router = router()
        for (k in 0..5) {
            // Made-up senders, over another link and over the same one.
            links.deliver(toBob, part(77, k, PeerId(556), PeerId(555), count = 64))
            links.deliver(fromAlice, part(78, k, PeerId(558), PeerId(557), count = 30))
            assertEquals(9, router.give(10L + k), "at once, round $k")
            advanceTimeBy(29_000)
            assertEquals(9, router.give(20L + k), "round $k")
        }
    }

    @Test
    fun unfinishedAndWaitingPacketsOfOneNeighborRefuseNoneOfAnother() = test {
        val router = router(RelayLimits(partsQueue = 64))
        links.stuck = setOf(toCarol)
        // Bob fills all he may have at carol: 32 of 64.
        for (whole in 1L..8L) router.give(whole, over = toBob, from = bob, indexes = 0..7)
        assertEquals(listOf(9, 9, 9), (11L..13L).map { router.give(it) })
        assertTrue(links.sent.count { it.link == toCarol } <= 32 + 27)
    }

    @Test
    fun anUnfinishedPacketHoldsRoomUntilItsFragmentsStopOrItsLinkGoes() = test {
        suspend fun fresh(name: Long, drop: Boolean, waitMs: Long): Int {
            val dave = PeerId(40 + name)
            val fromDave = links.ready(10 + name, dave)
            val router = this@test.router(RelayLimits(partsQueue = 45)) // 15 for each of alice, bob and dave
            router.give(name, over = fromDave, from = dave, indexes = 0..3) // written: holds 4 more
            val before =
                router.give(name + 1, over = fromDave, from = dave, indexes = 0..3) // 9 fit beside 4, holds 4 too
            assertEquals(4, before)
            assertEquals(0, router.give(name + 2, over = fromDave, from = dave), "9 do not fit beside 8")
            val over =
                if (drop) {
                    links.gone(fromDave)
                    links.ready(20 + name, dave)
                } else {
                    fromDave
                }
            advanceTimeBy(waitMs)
            return router.give(name + 2, over = over, from = dave).also { links.gone(over) }
        }
        assertEquals(0, fresh(100, drop = false, waitMs = 4_000))
        assertEquals(9, fresh(200, drop = false, waitMs = 5_000))
        assertEquals(9, fresh(300, drop = true, waitMs = 10))
    }

    @Test
    fun aLinkWithoutRoomForTheWholePacketGetsNoneOfIt() = test {
        val router = router(RelayLimits(partsQueue = 24)) // 12 of each queue for alice
        links.stuck = setOf(toCarol)
        router.give(1, to = carol)
        assertEquals(9, router.give(2, to = far))
        assertEquals(9, links.sent.count { it.link == toBob })
        assertEquals(9, links.sent.count { it.link == toCarol }, "only the first packet")
        advanceTimeBy(6_000)
        assertEquals(9, links.sent.count { it.link == toCarol }, "nor with the resends")
        assertEquals(18, links.sent.count { it.link == toBob })
    }

    @Test
    fun aFragmentGoesAgainOnlyAfterTheLastOneHadItsTimeForAnAck() = test {
        router()
        for (index in 0 until 9) {
            links.deliver(fromAlice, part(1, index))
            advanceTimeBy(1_000)
        }
        assertEquals(9, links.sent.size, "nothing twice while the rest is on the way")
        advanceTimeBy(5_000)
        assertEquals(18, links.sent.size)
    }

    @Test
    fun ourLargePacketsLeaveRoomForTextsAndTakeNoShareWhenRefused() = test {
        val router = router()
        fun part() = router.sendDirected(far, PacketType.NoiseTransport, ByteArray(8_300))
        links.full = setOf(fromAlice, toBob, toCarol)
        repeat(20) { assertEquals(MeshSendResult.Backpressure, part()) }
        links.full = emptySet()
        repeat(4) { assertIs<MeshSendResult.Sent>(part()) }
        assertEquals(MeshSendResult.Backpressure, part())
        repeat(4) { assertIs<MeshSendResult.Sent>(router.sendDirected(far, PacketType.NoiseTransport, ByteArray(100))) }
    }

    // --- our own sends ------------------------------------------------------------------------------------

    @Test
    fun ourPacketForAFarPeerGoesToEveryLinkAndIsReportedWrittenOnce() = test {
        val router = router()
        val written = mutableListOf<Long>()
        backgroundScope.launch { router.written.collect { written += it } }
        val sent = assertIs<MeshSendResult.Sent>(router.sendDirected(far, PacketType.NoiseTransport, ByteArray(100)))
        assertEquals(listOf(fromAlice, toBob, toCarol), sent.links)
        assertEquals(sent.links.first(), sent.link)
        assertEquals(sent.links, sentOn())
        assertTrue(links.sent.all { it.cls == TrafficClass.Flooded }, "never ahead of ours for the neighbor")
        assertEquals(sent.packetIds.map { it.value }, written)
        assertEquals(emptyList(), links.awaitedAcks, "a relay with no other link does not ack, and its link is fine")
    }

    @Test
    fun ourPacketForANeighborStillGoesOnlyToIt() = test {
        val sent = assertIs<MeshSendResult.Sent>(router().sendDirected(bob, PacketType.NoiseTransport, ByteArray(100)))
        assertEquals(listOf(toBob), sent.links)
        assertEquals(1, links.awaitedAcks.size)
    }

    @Test
    fun untilTheLinkIsBoundOurPacketForANeighborTakesTheOtherLinksToo() = test {
        val sent =
            assertIs<MeshSendResult.Sent>(
                router(bound = emptyMap()).sendDirected(bob, PacketType.NoiseTransport, ByteArray(100)),
            )
        assertEquals(listOf(toBob, fromAlice, toCarol), sent.links, "its own link first")
        assertEquals(sent.links, sentOn())
        assertEquals(
            listOf(TrafficClass.Directed, TrafficClass.Flooded, TrafficClass.Flooded),
            links.sent.map { it.cls },
        )
        assertEquals(1, links.awaitedAcks.size, "only the neighbor itself has to ack it")
    }

    @Test
    fun onlyLinksThatTookEveryFragmentCountAndNoLinkIsNoRoute() = test {
        val router = router()
        links.full = setOf(toBob)
        val sent = assertIs<MeshSendResult.Sent>(router.sendDirected(far, PacketType.NoiseTransport, ByteArray(4_096)))
        assertEquals(listOf(fromAlice, toCarol), sent.links)
        links.full = setOf(fromAlice, toBob, toCarol)
        assertEquals(MeshSendResult.Backpressure, router.sendDirected(far, PacketType.NoiseTransport, ByteArray(100)))
        listOf(fromAlice, toBob, toCarol).forEach { links.gone(it) }
        assertEquals(MeshSendResult.NoRoute, router.sendDirected(far, PacketType.NoiseTransport, ByteArray(100)))
        assertFalse(links.links.value.containsKey(LinkId(1)))
    }

    @Test
    fun ourPacketsForOtherPeersAreBoundedHandshakesApartAndNeighborsAreNot() = test {
        val router = router()
        repeat(40) { router.sendDirected(PeerId(500L + it), PacketType.NoiseHandshake, ByteArray(100)) }
        assertEquals(16 * 3, links.sent.size, "16 answers, one per link")
        assertEquals(24, router.counters.value.ownFloodLimitDrops)
        assertIs<MeshSendResult.Sent>(
            router.sendDirected(far, PacketType.NoiseTransport, ByteArray(100)),
            "texts have their own share",
        )
        repeat(100) {
            assertIs<MeshSendResult.Sent>(router.sendDirected(bob, PacketType.NoiseTransport, ByteArray(100)))
        }
        assertEquals(
            MeshSendResult.Backpressure,
            router.sendDirected(PeerId(777), PacketType.NoiseHandshake, ByteArray(100)),
        )
        advanceTimeBy(500)
        assertIs<MeshSendResult.Sent>(
            router.sendDirected(PeerId(777), PacketType.NoiseHandshake, ByteArray(100)),
            "2/s again",
        )
    }

    @Test
    fun withTheShareForRelaysUsedUpTheNeighborStillGetsItsPacket() = test {
        val router = router(bound = emptyMap())
        repeat(48) { router.sendDirected(far, PacketType.NoiseTransport, ByteArray(100)) }
        assertEquals(MeshSendResult.Backpressure, router.sendDirected(far, PacketType.NoiseTransport, ByteArray(100)))
        val sent = assertIs<MeshSendResult.Sent>(router.sendDirected(bob, PacketType.NoiseTransport, ByteArray(100)))
        assertEquals(listOf(toBob), sent.links)
    }

    @Test
    fun aFragmentedPacketForAFarPeerTakesItsShareWhole() = test {
        val router = router()
        repeat(9) {
            assertIs<MeshSendResult.Sent>(router.sendDirected(far, PacketType.NoiseTransport, ByteArray(4_096)))
        }
        assertEquals(MeshSendResult.Backpressure, router.sendDirected(far, PacketType.NoiseTransport, ByteArray(4_096)))
    }

    // --- via: the answer goes back on the link the request came in on ----------------------------------------

    @Test
    fun viaALinkGoesOnlyThereAlsoForAPeerThatIsNotItsNeighbor() = test {
        val router = router()
        val toFar =
            assertIs<MeshSendResult.Sent>(
                router.sendDirected(far, PacketType.NoiseHandshake, ByteArray(100), via = toBob),
            )
        assertEquals(listOf(toBob), toFar.links)
        assertEquals(TrafficClass.Flooded, links.sent.single().cls)
        val toCarolViaBob =
            assertIs<MeshSendResult.Sent>(
                router.sendDirected(carol, PacketType.NoiseTransport, ByteArray(100), via = toBob),
            )
        assertEquals(listOf(toBob), toCarolViaBob.links, "not on carol's own link")
        assertEquals(emptyList(), links.awaitedAcks, "a relayed route: no 10 s watch")
        router.sendDirected(bob, PacketType.NoiseTransport, ByteArray(100), via = toBob)
        assertEquals(1, links.awaitedAcks.size, "bob himself acks it")
        assertEquals(listOf(toBob, toBob, toBob), sentOn())
    }

    @Test
    fun viaAGoneLinkIsNoRouteWithNoOtherLink() = test {
        val router = router()
        links.gone(toBob)
        assertEquals(
            MeshSendResult.NoRoute,
            router.sendDirected(bob, PacketType.NoiseHandshake, ByteArray(100), via = toBob),
        )
        assertEquals(
            MeshSendResult.NoRoute,
            router.sendDirected(far, PacketType.NoiseTransport, ByteArray(4_096), via = toBob),
        )
        assertEquals(emptyList(), links.sent)
    }

    @Test
    fun viaALinkFragmentsGoThereToo() = test {
        val router = router()
        val sent =
            assertIs<MeshSendResult.Sent>(
                router.sendDirected(far, PacketType.NoiseTransport, ByteArray(4_096), via = toCarol),
            )
        assertTrue(sent.packetIds.size > 1)
        assertEquals(List(sent.packetIds.size) { toCarol }, sentOn())
    }

    private companion object {
        const val NOW = 1_800_000_000_000L
    }
}
