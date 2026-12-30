package com.yet1other.bit.mesh

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.mesh.BroadcastSendTest.Companion.NOW
import com.yet1other.bit.mesh.BroadcastSendTest.Companion.counting
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.LiveMessage
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.mesh.wire.SignedBroadcast
import com.yet1other.bit.transport.LinkId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

/** ADR-033 §5-7: held live messages, ANNOUNCE_REQUEST, our answer, and what messaging calls. */
class UnknownSignerTest {

    private val alex = FakeIdentity(1)
    private val me = FakeIdentity(2)
    private val ids = counting()
    private var mono = 0L

    private fun framesOf(id: FakeIdentity, vararg payloads: SignedBroadcast): List<ByteArray> {
        val links = FakeLinks(id.self)
        links.ready(1, me.self)
        val router =
            DefaultMeshRouter(
                id.self,
                links,
                CoroutineScope(Dispatchers.Unconfined),
                { 0L },
                { NOW },
                ids,
                id,
                FakeCrypto,
                FakeGate(),
            )
        return payloads.map {
            assertIs<BroadcastResult.Sent>(router.broadcast(it))
            links.sent.last().bytes
        }
    }

    private class Phone(
        val router: DefaultMeshRouter,
        val links: FakeLinks,
        val link: LinkId,
        val got: List<ReceivedBroadcast>,
    )

    private fun TestScope.phone(): Phone {
        val links = FakeLinks(me.self)
        val link = links.ready(1, alex.self)
        val router =
            DefaultMeshRouter(
                me.self,
                links,
                backgroundScope,
                { mono },
                { NOW },
                counting(),
                me,
                FakeCrypto,
                FakeGate(),
            )
        val got = mutableListOf<ReceivedBroadcast>()
        backgroundScope.launch { router.broadcasts.collect { got += it } }
        return Phone(router, links, link, got)
    }

    private fun decode(bytes: ByteArray) = (PacketCodec.decode(bytes) as Decoded.Ok).value

    private fun announce(id: FakeIdentity, seq: Long = 1) =
        Announce("n${id.self.value and 0xFF}", id.noiseStaticKey, id.signingKey, seq)

    private fun live(n: Int) = LiveMessage(ByteArray(16) { n.toByte() }, "m$n", null)

    @Test
    fun aLiveMessageBeforeTheAnnounceIsHeldRequestedAndDeliveredOnceTheAnnounceIsAccepted() =
        runTest(UnconfinedTestDispatcher()) {
            val p = phone()
            val (announce, m1, m2) = framesOf(alex, announce(alex), live(1), live(2))

            p.links.deliver(p.link, m1)
            p.links.deliver(p.link, m2)
            p.links.deliver(p.link, m1) // the same packet again while held
            assertEquals(listOf(p.link to alex.self), p.links.announceRequestsSent, "one request per sender")
            assertTrue(p.got.isEmpty())

            advanceTimeBy(4_000)
            p.links.deliver(p.link, announce)

            assertIs<ReceivedBroadcast.AnnounceReceived>(p.got[0])
            assertEquals(listOf(live(1), live(2)), p.got.drop(1).map { (it as ReceivedBroadcast.LiveReceived).message })
            advanceTimeBy(5_000)
            val counters = p.router.counters.value
            assertEquals(0, counters.unknownSignerDrops, "nothing left to time out")
            assertEquals(1, counters.broadcastDedupDrops)
            assertEquals(1, counters.announceRequestsSent)
        }

    @Test
    fun aHeldMessageWithABadSignatureIsDroppedWhenTheAnnounceArrives() =
        runTest(UnconfinedTestDispatcher()) {
            val p = phone()
            val (announce, m1) = framesOf(alex, announce(alex), live(1))
            val tampered = m1.copyOf().also { it[m1.size - 70] = (it[m1.size - 70] + 1).toByte() } // a payload byte

            p.links.deliver(p.link, tampered)
            p.links.deliver(p.link, announce)

            assertEquals(1, p.router.counters.value.badSignatureDrops)
            assertEquals(1, p.got.size)
        }

    @Test
    fun aForgedCopyHeldFirstDoesNotSuppressTheGenuineOne() =
        runTest(UnconfinedTestDispatcher()) {
            val p = phone()
            val (announce, m1) = framesOf(alex, announce(alex), live(1))
            val forged =
                m1.copyOf().also { it[m1.size - 70] = (it[m1.size - 70] + 1).toByte() } // same id, bad signature

            p.links.deliver(p.link, forged)
            p.links.deliver(p.link, m1)
            p.links.deliver(p.link, announce)

            assertEquals(live(1), assertIs<ReceivedBroadcast.LiveReceived>(p.got.last()).message)
            assertEquals(1, p.router.counters.value.badSignatureDrops)
            assertEquals(0, p.router.counters.value.broadcastDedupDrops)
        }

    @Test
    fun aHeldCopyThatDiffersOnlyInItsSignatureDoesNotSuppressTheGenuineOne() =
        runTest(UnconfinedTestDispatcher()) {
            // Phase 3: a forger relays the genuine packet, every signed byte kept, with another signature (review S1).
            val p = phone()
            val (announce, m1) = framesOf(alex, announce(alex), live(1))
            val forged =
                m1.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() } // the signature's last byte
            assertTrue(PacketCodec.signedBytes(decode(forged)).contentEquals(PacketCodec.signedBytes(decode(m1))))

            p.links.deliver(p.link, forged)
            p.links.deliver(p.link, m1)
            p.links.deliver(p.link, announce)

            assertEquals(live(1), assertIs<ReceivedBroadcast.LiveReceived>(p.got.last()).message)
            assertEquals(1, p.router.counters.value.badSignatureDrops)
            assertEquals(0, p.router.counters.value.broadcastDedupDrops)
        }

    @Test
    fun anAnnounceRequestGoesOutOncePerSenderAndLink() =
        runTest(UnconfinedTestDispatcher()) {
            val p = phone()
            val second = p.links.ready(2, FakeIdentity(7).self)
            val (_, m1, m2) = framesOf(alex, announce(alex), live(1), live(2))
            val forged = m1.copyOf().also { it[m1.size - 70] = (it[m1.size - 70] + 1).toByte() }

            p.links.deliver(p.link, forged) // the forger's link first
            p.links.deliver(second, m1)
            p.links.deliver(second, m2)

            assertEquals(listOf(p.link to alex.self, second to alex.self), p.links.announceRequestsSent)
        }

    @Test
    fun withTheHoldFullOfForgedCopiesTheSendersOwnLinkIsStillAskedAtOnce() =
        runTest(UnconfinedTestDispatcher()) {
            // Review 1.2, S3: the request for a new (sender, link) goes out before the hold's cap check.
            val p = phone() // p.link is the forger's link here
            val alexLink = p.links.ready(2, alex.self)
            val genuine = framesOf(alex, *Array(10) { live(it) })
            for (frame in genuine.take(8)) {
                p.links.deliver(p.link, frame.copyOf().also { it[it.size - 70] = (it[it.size - 70] + 1).toByte() })
            }
            p.links.deliver(alexLink, genuine[8])
            p.links.deliver(alexLink, genuine[9])

            assertEquals(2, p.router.counters.value.unknownSignerDrops, "over the cap: dropped, not waiting")
            assertEquals(listOf(p.link to alex.self, alexLink to alex.self), p.links.announceRequestsSent)
        }

    @Test
    fun theSameSenderAndLinkIsAskedAgainOnlyAfterTheHoldTime() =
        runTest(UnconfinedTestDispatcher()) {
            val p = phone()
            val (m1, m2, m3) = framesOf(alex, live(1), live(2), live(3))
            p.links.deliver(p.link, m1)
            mono += AnnounceTiming.UNKNOWN_SIGNER_HOLD_MS - 1
            p.links.deliver(p.link, m2)
            mono += 1
            p.links.deliver(p.link, m3)

            assertEquals(listOf(p.link to alex.self, p.link to alex.self), p.links.announceRequestsSent)
        }

    @Test
    fun atMost256AskedPairsAreRemembered() =
        runTest(UnconfinedTestDispatcher()) {
            // Review 1.2, T2 (mutant S3d): past 256 pairs within the hold time, the oldest is forgotten and asked
            // again.
            val p = phone()
            val first = FakeIdentity(1_000)
            val (a1, a2) = framesOf(first, live(1), live(2))
            p.links.deliver(p.link, a1)
            for (i in 1..256) p.links.deliver(p.link, framesOf(FakeIdentity(1_000 + i), live(1)).single())
            p.links.deliver(p.link, a2) // still within 5 s (the test clock did not move)

            assertEquals(258, p.links.announceRequestsSent.size)
            assertEquals(2, p.links.announceRequestsSent.count { it.second == first.self })
        }

    @Test
    fun theHoldIsBoundedPerSenderAndInAll() =
        runTest(UnconfinedTestDispatcher()) {
            val p = phone()
            val many = framesOf(alex, *Array(10) { live(it) })
            for (frame in many) p.links.deliver(p.link, frame)

            assertEquals(2, p.router.counters.value.unknownSignerDrops, "8 per sender")

            for (s in 0 until 8) {
                val other = FakeIdentity(100 + s)
                for (frame in framesOf(other, *Array(8) { live(it) })) p.links.deliver(p.link, frame)
            }
            // 8 + 8 x 8 = 72 offered after the per-sender cut: 64 held in all.
            assertEquals(2 + 8, p.router.counters.value.unknownSignerDrops)
            advanceTimeBy(AnnounceTiming.UNKNOWN_SIGNER_HOLD_MS + 1)
            assertEquals(2 + 8 + 64, p.router.counters.value.unknownSignerDrops, "every held one at the timeout")
        }

    @Test
    fun aRequestForOurPeerIdIsAnsweredWithOurAnnounceOnThatLinkAtMostEvery2Seconds() =
        runTest(UnconfinedTestDispatcher()) {
            val p = phone()
            val other = p.links.ready(2, FakeIdentity(7).self)
            val mine = announce(me, seq = 42)
            p.router.setAnnounce(mine)

            p.links.requestAnnounce(p.link, me.self)
            p.links.requestAnnounce(p.link, me.self) // within 2 s: ignored
            p.links.requestAnnounce(p.link, alex.self) // not ours: phase 1 answers for nobody else
            mono += 1_999
            p.links.requestAnnounce(p.link, me.self)
            p.links.requestAnnounce(other, me.self) // another link has its own spacing
            mono += 1
            p.links.requestAnnounce(p.link, me.self)

            assertEquals(listOf(p.link, other, p.link), p.links.sent.map { it.link })
            val packet = (PacketCodec.decode(p.links.sent[0].bytes) as Decoded.Ok).value
            assertEquals(PacketType.Announce, packet.type)
            assertEquals(mine, (Announce.decode(packet.payload) as Decoded.Ok).value)
            assertEquals(3, p.router.counters.value.announceRequestsAnswered)
        }

    @Test
    fun announceOnSendsTheCurrentAnnounceOnOneLinkAndBroadcastOfAnAnnounceMakesItCurrent() =
        runTest(UnconfinedTestDispatcher()) {
            val p = phone()
            val other = p.links.ready(2, FakeIdentity(7).self)
            assertFailsWith<IllegalStateException> { p.router.announceOn(other) }

            p.router.broadcast(announce(me, seq = 1))
            p.links.sent.clear()
            assertIs<BroadcastResult.Sent>(p.router.announceOn(other))

            assertEquals(listOf(other), p.links.sent.map { it.link })
            assertEquals(
                1L,
                (Announce.decode((PacketCodec.decode(p.links.sent[0].bytes) as Decoded.Ok).value.payload) as Decoded.Ok)
                    .value
                    .announceSeq,
            )
            assertEquals(BroadcastResult.NoNeighbors, p.router.announceOn(LinkId(99)))
            assertFailsWith<IllegalArgumentException> { p.router.setAnnounce(announce(alex)) }
        }

    @Test
    fun aNoLongerReadyLinkGetsNoAnswer() =
        runTest(UnconfinedTestDispatcher()) {
            val p = phone()
            p.router.setAnnounce(announce(me))
            p.links.gone(p.link)

            p.links.requestAnnounce(p.link, me.self)

            assertTrue(p.links.sent.isEmpty())
            assertEquals(0, p.router.counters.value.announceRequestsAnswered)
        }
}
