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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The sender of a handshake packet is not authenticated: what made-up senders can cost (ADR-030 amendment 2). */
@OptIn(ExperimentalCoroutinesApi::class)
class HandshakeFloodTest {

    private var nextId = 1L

    private fun relayed(from: PeerId, payload: ByteArray) =
        ReceivedPacket(PacketType.NoiseHandshake, from, PacketId(-1_000_000 - nextId++), 2, LinkId(1), payload, 0)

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
        assertTrue(answers in 60..76, "16 at once, then 1 per second: $answers")
        assertEquals(3_000L - answers, p.b.counters.value.handshakesLimited)
        assertWorks(p, "after")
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
    }

    @Test
    fun relayedMessages1InTheNameOfANeighbourDoNotShutItOut() = runTest {
        val p = sessionPair { ma, mb -> listOf(ma, mb).forEach { it.drop = { type, payload -> isHandshake(3, type, payload) } } }
        runCurrent()
        flood(p.responderMesh, seconds = 4, perSecond = 50) { p.initiatorMesh.self }
        listOf(p.ma, p.mb).forEach { it.drop = { _, _ -> false } }
        advanceTimeBy(4_000) // the repeat of message 3 at 7 s
        runCurrent()
        assertWorks(p, "after")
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
            advanceTimeBy(1_000)
        }
        for (keys in strangers.drop(SessionManager.MAX_STRANGERS)) {
            handshakeWith(p.mb, keys)
            advanceTimeBy(1_000)
        }
        runCurrent()
        assertEquals(first.map { PeerId.of(it.peerId) }.toSet() + p.ma.self, p.b.established.value)
        assertWorks(p, "after")
    }

    @Test
    fun aRateLimitFillsUpAgainButNotPastItsBurst() {
        val limit = RateLimit(burst = 2, everyMs = 100)
        fun take(nowMs: Long) = limit.allows(nowMs).also { if (it) limit.take(nowMs) }
        assertEquals(listOf(true, true, false), List(3) { take(1_000) })
        assertEquals(listOf(true, false), List(2) { take(1_100) })
        assertEquals(listOf(true, true, false), List(3) { take(60_000) })
    }

    private fun FakeMesh.answersTo(match: (PeerId) -> Boolean) = sentTo.count { (to, packet) -> match(to) && isHandshake(2, packet.type, packet.payload) }

    /** A whole handshake of [keys] with the phone behind [mesh], over relays. False = message 1 got no answer. */
    private fun TestScope.handshakeWith(mesh: FakeMesh, keys: IdentityKeys): Boolean {
        val from = PeerId.of(keys.peerId)
        val before = mesh.sentTo.size
        val handshake = NoiseXxHandshake(NoiseRole.Initiator, keys.noiseStatic, SessionManager.PROLOGUE)
        val m1 = assertIs<HandshakeStep.Write>(handshake.writeMessage(X25519.generate()) { ByteArray(0) })
        mesh.inject(relayed(from, byteArrayOf(1) + m1.message))
        runCurrent()
        val m2 = mesh.sentTo.drop(before).firstOrNull { it.first == from }?.second?.payload ?: return false
        assertIs<HandshakeStep.Read>(handshake.readMessage(m2.copyOfRange(1, m2.size)))
        val m3 = assertIs<HandshakeStep.Write>(handshake.writeMessage(X25519.generate()) { h -> provenPayload(keys.signing, h) })
        mesh.inject(relayed(from, byteArrayOf(3) + m3.message))
        runCurrent()
        return true
    }
}
