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
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/**
 * Review 3.5 finding 4: every limit of ADR-030 amendment 2 with its numbers written out, so that a changed constant
 * fails here. No time passes inside a burst unless a test says so.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HandshakeLimitsPinTest {
    private var nextId = 0L

    private fun packet(from: PeerId, payload: ByteArray, ingress: LinkId, hops: Int) =
        ReceivedPacket(PacketType.NoiseHandshake, from, PacketId(-2_000_000 - nextId++), hops, ingress, payload, 0)

    private fun stranger(n: Int) = PeerId(0x6000_0000_0000_0000L + n)

    /** Lower than any PeerId of a test phone (unsigned order), so the phone waits for them to start. */
    private fun neighbour(n: Int) = PeerId(1L + n)

    private fun isStranger(peer: PeerId) = peer.value in stranger(0).value..stranger(1_000).value

    private fun isNeighbour(peer: PeerId) = peer.value in 1L..100L

    private fun junkMessage3() = byteArrayOf(3) + Random.nextBytes(96)

    private fun FakeMesh.answersTo(match: (PeerId) -> Boolean) = sentTo.count { (to, packet, _) ->
        match(to) && isHandshake(2, packet.type, packet.payload)
    }

    private fun SessionPair.limited() = b.counters.value.handshakesLimited

    /**
     * B's links: A on 1, a relay on each of 50..69 (relays have high ids: B never waits on them), and [more]. 2 s
     * first: the session with A took 2 of the cap.
     */
    private fun TestScope.linkUp(p: SessionPair, more: Map<PeerId, LinkId> = emptyMap()) {
        advanceTimeBy(2_000)
        p.mb.links.value =
            mapOf(p.ma.self to LinkId(1)) +
                (0 until 20).associate { PeerId(Long.MAX_VALUE - it) to LinkId(50L + it) } +
                more
        runCurrent()
    }

    @Test
    fun relayedRequestsGet8OfTheCapAtOnceAndDirectNeighboursTheOther8() = runTest {
        val p = sessionPair()
        runCurrent()
        linkUp(p, (0 until 9).associate { neighbour(it) to LinkId(80L + it) })
        repeat(20) { p.mb.inject(packet(stranger(it), madeUpMessage1(), LinkId(50L + it), hops = 2)) }
        runCurrent()
        assertEquals(8, p.mb.answersTo(::isStranger), "the cap 16 without the reserve 8")
        repeat(9) { p.mb.inject(packet(neighbour(it), madeUpMessage1(), LinkId(80L + it), hops = 0)) }
        runCurrent()
        assertEquals(8, p.mb.answersTo(::isNeighbour), "the reserve 8, then the cap is used up")
        advanceTimeBy(125)
        p.mb.inject(packet(neighbour(8), madeUpMessage1(), LinkId(88), hops = 0))
        runCurrent()
        assertEquals(9, p.mb.answersTo(::isNeighbour), "then 8 per s")
    }

    @Test
    fun onlyHops0OnTheLinkOfTheSendersHelloIsDirect() = runTest {
        // Each case: the relayed part of the cap is used up, then one message 1 in neighbour 0's name. Only a direct
        // one can take the reserve.
        for ((case, answered) in
            listOf(
                Triple(LinkId(81), 0, "hops 0 on another link") to 0,
                Triple(LinkId(80), 2, "hops 2 on its link") to 0,
                Triple(LinkId(80), 0, "hops 0 on its link") to 1,
            )) {
            val (ingress, hops, what) = case
            val p = sessionPair()
            runCurrent()
            linkUp(p, mapOf(neighbour(0) to LinkId(80), neighbour(1) to LinkId(81)))
            repeat(8) { p.mb.inject(packet(stranger(it), madeUpMessage1(), LinkId(50L + it), hops = 2)) }
            runCurrent()
            p.mb.inject(packet(neighbour(0), madeUpMessage1(), ingress, hops))
            runCurrent()
            assertEquals(answered, p.mb.answersTo { it == neighbour(0) }, what)
        }
    }

    /** A stranger whose message 1 got an answer: a message 3 in its name costs a Noise read. */
    private fun TestScope.pending(p: SessionPair, n: Int, ingress: LinkId) {
        p.mb.inject(packet(stranger(n), madeUpMessage1(), ingress, hops = 2))
        runCurrent()
    }

    @Test
    fun aSenderGets8ReadsOfMessage3AtOnce() = runTest {
        val p = sessionPair()
        runCurrent()
        linkUp(p)
        pending(p, 0, LinkId(50))
        val before = p.limited()
        repeat(100) { p.mb.inject(packet(stranger(0), junkMessage3(), LinkId(50), hops = 2)) }
        runCurrent()
        assertEquals(92, p.limited() - before, "8 reads, the rest refused before any Noise work")
    }

    @Test
    fun aLinkGets16ReadsAtOnce() = runTest {
        val p = sessionPair()
        runCurrent()
        linkUp(p)
        repeat(3) { pending(p, it, LinkId(50L + it)) }
        val before = p.limited()
        repeat(3) { n -> repeat(8) { p.mb.inject(packet(stranger(n), junkMessage3(), LinkId(60), hops = 2)) } }
        runCurrent()
        assertEquals(8, p.limited() - before, "24 within each sender's 8; link 60 takes 16")
    }

    @Test
    fun strangersOnAllLinksGet32ReadsAtOnce() = runTest {
        val p = sessionPair()
        runCurrent()
        linkUp(p)
        repeat(5) { pending(p, it, LinkId(50L + it)) }
        val before = p.limited()
        repeat(5) { n -> repeat(8) { p.mb.inject(packet(stranger(n), junkMessage3(), LinkId(60L + n), hops = 2)) } }
        runCurrent()
        assertEquals(8, p.limited() - before, "40 within each sender's and each link's limits; all strangers 32")
    }

    @Test
    fun aMessage1Replayed10TimesIn1SecondGetsOneMessage2() = runTest {
        val p = sessionPair()
        runCurrent()
        linkUp(p)
        val message1 = madeUpMessage1()
        repeat(10) {
            p.mb.inject(packet(stranger(0), message1, LinkId(50), hops = 2))
            runCurrent()
            advanceTimeBy(100)
        }
        assertEquals(1, p.mb.answersTo { it == stranger(0) }, "the stored message 2 again only after 2 s")
        advanceTimeBy(1_000)
        p.mb.inject(packet(stranger(0), message1, LinkId(50), hops = 2))
        runCurrent()
        assertEquals(2, p.mb.answersTo { it == stranger(0) }, "2 s after the first")
    }

    @Test
    fun aMessage3Repeated50TimesASecondGetsTheShareOfItsLinkInConfirmations() = runTest {
        val p = sessionPair()
        runCurrent()
        linkUp(p)
        val keys = IdentityKeys(X25519.generate(), Ed25519.generate())
        val from = PeerId.of(keys.peerId)
        val handshake = NoiseXxHandshake(NoiseRole.Initiator, keys.noiseStatic, SessionManager.PROLOGUE)
        val m1 = assertIs<HandshakeStep.Write>(handshake.writeMessage(X25519.generate()) { ByteArray(0) })
        p.mb.inject(packet(from, byteArrayOf(1) + m1.message, LinkId(50), hops = 2))
        runCurrent()
        val m2 = p.mb.sentTo.last { it.first == from }.second.payload
        assertIs<HandshakeStep.Read>(handshake.readMessage(m2.copyOfRange(1, m2.size)))
        val m3 =
            byteArrayOf(3) +
                assertIs<HandshakeStep.Write>(
                        handshake.writeMessage(X25519.generate()) { h -> provenPayload(keys.signing, h) },
                    )
                    .message
        p.mb.inject(packet(from, m3, LinkId(50), hops = 2))
        runCurrent()
        val confirmations = {
            p.mb.sentTo.count { (to, packet, _) -> to == from && packet.type == PacketType.NoiseTransport }
        }
        assertEquals(1, confirmations())
        repeat(100) {
            p.mb.inject(packet(from, m3, LinkId(50), hops = 2))
            runCurrent()
            advanceTimeBy(20)
        }
        // Link 50's relayed share: 4 at once (message 2 and the first confirmation took 2), then one every 500 ms: at
        // 0.5, 1 and 1.5 s of the 2 s.
        assertEquals(1 + 2 + 3, confirmations())
    }

    @Test
    fun junkMessages2InAPeersNameOnOneLinkDoNotHoldBackItsRealOnesOnAnother() = runTest {
        // Review 3.5 finding 6: A starts a handshake with P (B here) over relays; its answers come in on link 99.
        // Someone
        // on link 1 sends made-up messages 2 in P's name every 50 ms; link 1's own limit lets 4/s through, and each
        // takes P's read the moment it is free again. P's answers come 30 ms after A's message 1 and its repeats.
        val p = sessionPair(linked = false)
        p.ma.links.value = mapOf(PeerId(Long.MAX_VALUE) to LinkId(1), PeerId(Long.MAX_VALUE - 1) to LinkId(99))
        p.mb.links.value = mapOf(PeerId(Long.MAX_VALUE - 1) to LinkId(99))
        p.mb.delayMs = { 30 }
        runCurrent()
        p.a.send(p.mb.self, byteArrayOf(1))
        runCurrent()
        // The junk starts with A's message 1, before P's answer, and goes on through the whole handshake.
        repeat(8) { p.ma.inject(packet(p.mb.self, byteArrayOf(2) + Random.nextBytes(96), LinkId(1), hops = 2)) }
        runCurrent()
        val junk = backgroundScope.launch {
            while (true) {
                p.ma.inject(packet(p.mb.self, byteArrayOf(2) + Random.nextBytes(96), LinkId(1), hops = 2))
                delay(50)
            }
        }
        advanceTimeBy(20_000)
        runCurrent()
        junk.cancel()
        assertEquals(setOf(p.mb.self), p.a.established.value, "the real message 2 on link 99 was read")
    }
}
