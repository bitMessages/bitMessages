package com.yet1other.bit.protocol

import com.yet1other.bit.crypto.Ed25519
import com.yet1other.bit.crypto.HandshakeStep
import com.yet1other.bit.crypto.NoiseRole
import com.yet1other.bit.crypto.NoiseXxHandshake
import com.yet1other.bit.crypto.X25519
import com.yet1other.bit.mesh.ReceivedPacket
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.vault.IdentityKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** The sender of a handshake packet is not authenticated: what made-up senders can cost (ADR-030 amendment 2). */
@OptIn(ExperimentalCoroutinesApi::class)
class HandshakeFloodTest {

    private var nextId = 1L

    private fun relayed(from: PeerId, payload: ByteArray, ingress: LinkId = LinkId(1), hops: Int = 2) =
        ReceivedPacket(PacketType.NoiseHandshake, from, PacketId(-1_000_000 - nextId++), hops, ingress, payload, 0)

    private fun FakeMesh.injectCopy(of: ReceivedPacket) = inject(relayed(of.sender, of.payload, of.ingress))

    private fun stranger(n: Int) = PeerId(0x7000_0000_0000_0000L + n)

    private fun TestScope.flood(mesh: FakeMesh, seconds: Int, perSecond: Int, from: (Int) -> PeerId) {
        repeat(seconds * perSecond) {
            mesh.inject(relayed(from(it), madeUpMessage1()))
            if (it % perSecond == perSecond - 1) advanceTimeBy(1_000)
            runCurrent()
        }
    }

    @Test
    fun madeUpSendersGetABoundedNumberOfAnswers() = runTest {
        val p = sessionPair()
        runCurrent()
        assertWorks(p, "before")
        flood(p.mb, seconds = 60, perSecond = 50, from = ::stranger)

        val answers = p.mb.answersTo { it != p.ma.self }
        assertTrue(answers in 110..124, "the share of one link: 4 at once, then 2 per second: $answers")
        assertEquals(3_000L - answers, p.b.counters.value.handshakesLimited)
        assertWorks(p, "after")
    }

    @Test
    fun repeatsOfMadeUpMessages1CountToo() = runTest {
        val p = sessionPair()
        runCurrent()
        val copies = List(20) { relayed(stranger(it), madeUpMessage1()) }
        repeat(60) {
            copies.forEach { p.mb.injectCopy(it) }
            advanceTimeBy(1_000)
        }
        val answers = p.mb.answersTo { it != p.ma.self }
        assertTrue(answers in 110..124, "$answers")
    }

    @Test
    fun manyLinksTogetherStayUnderTheCapAndADirectNeighbourStillGetsItsSession() = runTest {
        val p = sessionPair()
        runCurrent()
        val d = neighbourThatStarts(p.mb.self)
        val dId = PeerId.of(d.peerId)
        p.mb.links.value =
            (0 until 20).associate { PeerId(500L + it) to LinkId(50L + it) } +
                (p.ma.self to LinkId(1)) +
                (dId to LinkId(4))
        runCurrent()
        repeat(60) { second ->
            repeat(10) { burst ->
                repeat(20) { link ->
                    p.mb.inject(
                        relayed(stranger(10_000 * second + 100 * burst + link), madeUpMessage1(), LinkId(50L + link)),
                    )
                }
                advanceTimeBy(100)
            }
            if (second == 30)
                assertTrue(handshakeWith(p.mb, d, hops = 0, ingress = LinkId(4)), "the reserve for direct neighbours")
        }
        val answers = p.mb.answersTo { it != p.ma.self && it != dId }
        // The cap without its reserve: 16 - 8 at once, then 8 per s for 60 s, less what D and A took.
        assertTrue(answers in 468..488, "relayed requests get the cap without its reserve: $answers")
        assertTrue(dId in p.b.established.value)
        assertWorks(p, "after")
    }

    @Test
    fun aNeighbourThatSendsMessages1UnderHundredsOfNamesIsHeldToItsShare() = runTest {
        // Peer 66 floods over its own link 6; A is another neighbour with a session, D one that starts during the
        // flood.
        val p = sessionPair()
        runCurrent()
        val d = neighbourThatStarts(p.mb.self)
        val dId = PeerId.of(d.peerId)
        p.mb.links.value = mapOf(p.ma.self to LinkId(1), PeerId(66) to LinkId(6), dId to LinkId(4))
        runCurrent()
        val before = p.mb.sentTo.size
        repeat(20) { second ->
            val start = p.mb.sentTo.size
            // Hops 0: it comes straight from peer 66, but in other names.
            repeat(50) { p.mb.inject(relayed(stranger(1_000 * second + it), madeUpMessage1(), LinkId(6), hops = 0)) }
            assertWorks(p, "text $second")
            val ahead = p.mb.sentTo.drop(start).indexOfFirst { it.first == p.ma.self }
            assertTrue(ahead <= 4, "$ahead answers went before the text")
            if (second == 10) assertTrue(handshakeWith(p.mb, d, hops = 0, ingress = LinkId(4)))
            advanceTimeBy(1_000)
        }
        val names = (0 until 20).flatMap { second -> (0 until 50).map { stranger(1_000 * second + it) } }.toSet()
        val flood =
            p.mb.sentTo.drop(before).filter { (to, packet, _) ->
                to in names && isHandshake(2, packet.type, packet.payload)
            }
        assertTrue(flood.size <= 4 + 20 * 2, "${flood.size}")
        assertTrue(
            flood.all { it.third == LinkId(6) },
            "only on the link the requests came in on: ${flood.map { it.third }.toSet()}",
        )
        assertTrue(p.b.sessionCount <= flood.size + 3, "no entry for a request that was refused: ${p.b.sessionCount}")
        assertTrue(dId in p.b.established.value)
    }

    @Test
    fun aStrangerFarAwayCannotUseUpTheOwnHandshakeOfTheRelayItComesThrough() = runTest {
        // Review 3.5 finding 4: honest relay R (the lower PeerId, so it starts) forwards messages 1 under fresh names
        // at 4/s from a stranger 3 hops away, on link 6. R's own message 1 on link 6, during the flood, is answered.
        val p = sessionPair()
        runCurrent()
        val r = neighbourThatStarts(p.mb.self)
        val rId = PeerId.of(r.peerId)
        p.mb.links.value = mapOf(p.ma.self to LinkId(1), rId to LinkId(6))
        runCurrent()
        // Exactly the names made here: the phones' own ids are random and can fall in any range of ids.
        val names = (0 until 10).flatMap { second -> (0 until 4).map { stranger(10 * second + it) } }.toSet()
        repeat(10) { second ->
            repeat(4) { p.mb.inject(relayed(stranger(10 * second + it), madeUpMessage1(), LinkId(6), hops = 3)) }
            runCurrent()
            if (second == 5)
                assertTrue(handshakeWith(p.mb, r, hops = 0, ingress = LinkId(6)), "R's own message 1 is answered")
            advanceTimeBy(1_000)
        }
        assertTrue(rId in p.b.established.value)
        assertEquals(4 + 9 * 2, p.mb.answersTo { it in names }, "the forwarded ones keep their share")
    }

    @Test
    fun anAnswerWhoseLinkIsGoneIsDropped() = runTest {
        val p = sessionPair()
        runCurrent()
        p.mb.relay = null
        val sent = p.mb.sentTo.size
        p.mb.inject(relayed(stranger(1), madeUpMessage1(), LinkId(77)))
        runCurrent()
        assertEquals(sent, p.mb.sentTo.size)
    }

    @Test
    fun aSenderThatKeepsStartingGetsFewAnswers() = runTest {
        val p = sessionPair()
        runCurrent()
        flood(p.mb, seconds = 60, perSecond = 5) { stranger(1) }
        assertTrue(p.mb.answersTo { it == stranger(1) } in 12..16, "4 at once, then 1 per 5 s")
    }

    @Test
    fun aFloodOfStrangersShutsOutNeitherALinkNorAPeerTheUserWroteTo() = runTest {
        val friend = IdentityKeys(X25519.generate(), Ed25519.generate())
        val friendId = PeerId.of(friend.peerId)
        val p = sessionPair(knownB = { it == friendId })
        runCurrent()
        flood(p.mb, seconds = 5, perSecond = 50, from = ::stranger)

        assertTrue(handshakeWith(p.mb, friend), "the friend gets its answer")
        assertTrue(friendId in p.b.established.value)
        // The neighbour restarts: its handshake comes over its own link.
        listOf(p.ma, p.mb).forEach { it.links.value = emptyMap() }
        runCurrent()
        flood(p.mb, seconds = 1, perSecond = 50, from = ::stranger)
        p.ma.links.value = mapOf(p.mb.self to LinkId(2))
        p.mb.links.value = mapOf(p.ma.self to LinkId(2))
        runCurrent()
        assertWorks(p, "after")
        p.assertNoOldKeys()
    }

    @Test
    fun relayedMessages1InTheNameOfANeighbourDoNotShutItOut() = runTest {
        val p = sessionPair { ma, mb ->
            listOf(ma, mb).forEach { it.drop = { type, payload -> isHandshake(3, type, payload) } }
        }
        runCurrent()
        flood(p.responderMesh, seconds = 4, perSecond = 50) { p.initiatorMesh.self }
        listOf(p.ma, p.mb).forEach { it.drop = { _, _ -> false } }
        advanceTimeBy(4_000) // the repeat of message 3 at 7 s
        runCurrent()
        assertWorks(p, "after")
        p.assertNoOldKeys()
    }

    @Test
    fun completedStrangersDoNotPushEachOtherOut() = runTest {
        val p = sessionPair()
        runCurrent()
        val strangers = List(SessionManager.MAX_STRANGERS + 20) { IdentityKeys(X25519.generate(), Ed25519.generate()) }
        val first = strangers.take(SessionManager.MAX_STRANGERS)
        for (keys in first) {
            assertTrue(handshakeWith(p.mb, keys))
            p.mb.heardOf(PeerId.of(keys.peerId))
            advanceTimeBy(2_000)
        }
        for (keys in strangers.drop(SessionManager.MAX_STRANGERS)) {
            handshakeWith(p.mb, keys)
            advanceTimeBy(2_000)
        }
        runCurrent()
        assertEquals(first.map { PeerId.of(it.peerId) }.toSet() + p.ma.self, p.b.established.value)
        assertWorks(p, "after")
        p.assertNoOldKeys()
    }

    @Test
    fun aRateLimitFillsUpAgainButNotPastItsBurst() {
        val limit = RateLimit(burst = 2, everyMs = 100)
        fun take(nowMs: Long) = limit.allows(nowMs).also { if (it) limit.take(nowMs) }
        assertEquals(listOf(true, true, false), List(3) { take(1_000) })
        assertEquals(listOf(true, false), List(2) { take(1_100) })
        assertEquals(listOf(true, true, false), List(3) { take(60_000) })
    }

    /** A neighbour whose PeerId is lower, so it starts the handshake on its link and we answer. */
    private fun neighbourThatStarts(self: PeerId): IdentityKeys {
        while (true) IdentityKeys(X25519.generate(), Ed25519.generate()).let {
            if (PeerId.of(it.peerId) < self) return it
        }
    }

    private fun FakeMesh.answersTo(match: (PeerId) -> Boolean) = sentTo.count { (to, packet, _) ->
        match(to) && isHandshake(2, packet.type, packet.payload)
    }

    /**
     * A whole handshake of [keys] with the phone behind [mesh], over relays unless [hops] is 0. False = message 1 got
     * no answer.
     */
    private fun TestScope.handshakeWith(
        mesh: FakeMesh,
        keys: IdentityKeys,
        hops: Int = 2,
        ingress: LinkId = LinkId(1),
    ): Boolean {
        val from = PeerId.of(keys.peerId)
        val before = mesh.sentTo.size
        val handshake = NoiseXxHandshake(NoiseRole.Initiator, keys.noiseStatic, SessionManager.PROLOGUE)
        val m1 = assertIs<HandshakeStep.Write>(handshake.writeMessage(X25519.generate()) { ByteArray(0) })
        mesh.inject(relayed(from, byteArrayOf(1) + m1.message, ingress, hops))
        runCurrent()
        val m2 = mesh.sentTo.drop(before).firstOrNull { it.first == from }?.second?.payload ?: return false
        assertIs<HandshakeStep.Read>(handshake.readMessage(m2.copyOfRange(1, m2.size)))
        val m3 =
            assertIs<HandshakeStep.Write>(
                handshake.writeMessage(X25519.generate()) { h -> provenPayload(keys.signing, h) },
            )
        mesh.inject(relayed(from, byteArrayOf(3) + m3.message, ingress, hops))
        runCurrent()
        return true
    }
}
