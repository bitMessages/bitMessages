package com.yet1other.bit.protocol

import com.yet1other.bit.crypto.Ed25519
import com.yet1other.bit.crypto.HandshakeStep
import com.yet1other.bit.crypto.NoiseRole
import com.yet1other.bit.crypto.NoiseXxHandshake
import com.yet1other.bit.crypto.TransportCipher
import com.yet1other.bit.crypto.TransportKeys
import com.yet1other.bit.crypto.X25519
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** ADR-030: what a stray message may and may not change. */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionRobustnessTest {

    private fun loseMessage3(ma: FakeMesh, mb: FakeMesh) {
        ma.drop = { type, payload -> isHandshake(3, type, payload) }
        mb.drop = ma.drop
    }

    @Test
    fun aReplayedMessage1DoesNotBreakAWorkingSession() = runTest {
        val p = sessionPair()
        advanceTimeBy(1_000)
        runCurrent()
        assertWorks(p, "before")
        val completed = p.a.counters.value.handshakesCompleted + p.b.counters.value.handshakesCompleted

        p.responderMesh.inject(p.initiatorMesh.handshakes(1).first()) // an attacker in range replays what it recorded
        runCurrent()
        assertWorks(p, "during") // the old session still carries traffic both ways

        advanceTimeBy(30_000) // the replayed handshake never finishes; its timeout passes
        runCurrent()
        assertWorks(p, "after")
        assertEquals(completed, p.a.counters.value.handshakesCompleted + p.b.counters.value.handshakesCompleted)
        assertEquals(setOf(p.mb.self), p.a.established.value)
        assertEquals(setOf(p.ma.self), p.b.established.value)
    }

    @Test
    fun anUnreadableMessageNeitherStartsAHandshakeNorEndsTheOneThatWaits() = runTest {
        // The responder waits for message 3. The old rule started over here, at most once per 5 s.
        val p = sessionPair(fallbackMs = 60_000, before = ::loseMessage3)
        runCurrent()
        for (pause in listOf(0L, 4_999L, 1L)) {
            advanceTimeBy(pause)
            p.responderMesh.injectFromOther(PacketType.NoiseTransport, ByteArray(64))
            p.responderMesh.injectFromOther(PacketType.NoiseTransport, ByteArray(64), hops = 2)
            p.responderMesh.injectFromOther(PacketType.NoiseTransport, ByteArray(64), ingress = LinkId(7))
            runCurrent()
        }
        assertEquals(9, p.responder.counters.value.openFailures)
        assertEquals(0, p.responder.counters.value.handshakesStarted)

        p.initiatorMesh.drop = { _, _ -> false }
        advanceTimeBy(2_000) // the repeat of message 3 at 7 s completes the same handshake
        runCurrent()
        assertWorks(p, "after")
        assertEquals(1, p.initiator.counters.value.handshakesStarted)
    }

    @Test
    fun otherMessages1DoNotReplaceThePendingHandshake() = runTest {
        val p = sessionPair(before = ::loseMessage3)
        runCurrent()
        p.responderMesh.injectFromOther(PacketType.NoiseHandshake, p.initiatorMesh.handshakes(1).single().payload)
        repeat(3) { p.responderMesh.injectFromOther(PacketType.NoiseHandshake, madeUpMessage1()) }
        runCurrent()
        assertEquals(4, p.responderMesh.handshakes(2).size, "the copy is ignored, the others are answered")

        p.initiatorMesh.drop = { _, _ -> false }
        advanceTimeBy(1_000)
        runCurrent()
        assertWorks(p, "after")
        assertEquals(1, p.initiator.counters.value.handshakesStarted)
    }

    @Test
    fun madeUpMessages1DoNotStopTheFallback() = runTest {
        // The lower PeerId is silent, and someone keeps sending messages 1 in its name.
        val p = sessionPair { ma, mb ->
            (if (ma.self < mb.self) ma else mb).drop = { type, payload -> isHandshake(1, type, payload) }
        }
        repeat(5) {
            p.responderMesh.injectFromOther(PacketType.NoiseHandshake, madeUpMessage1())
            advanceTimeBy(1_000)
        }
        runCurrent()
        assertEquals(1, p.responder.counters.value.handshakesStarted)
    }

    @Test
    fun aForgedMessage2DoesNotEndTheHandshake() = runTest {
        val p = sessionPair { ma, mb -> (if (ma.self < mb.self) mb else ma).hold = true }
        runCurrent()
        val real = p.responderMesh.handshakes(2).single().payload
        // In the static key, in the payload, truncated.
        for (forged in listOf(real.flip(40), real.flip(real.lastIndex), real.copyOf(50))) {
            p.initiatorMesh.injectFromOther(PacketType.NoiseHandshake, forged)
        }
        runCurrent()
        assertEquals(3, p.initiator.counters.value.openFailures)

        p.responderMesh.release()
        runCurrent()
        assertWorks(p, "after")
        assertEquals(0, p.initiator.counters.value.handshakeFailures)
    }

    @Test
    fun aMessage2OfAnotherIdentityDoesNotEndTheHandshake() = runTest {
        val p = sessionPair { ma, mb -> (if (ma.self < mb.self) mb else ma).hold = true }
        runCurrent()
        // Mallory sees message 1 and answers it first, correctly, with her own keys.
        val signing = Ed25519.generate()
        val mallory = NoiseXxHandshake(NoiseRole.Responder, X25519.generate(), SessionManager.PROLOGUE)
        val m1 = p.initiatorMesh.handshakes(1).single().payload
        assertIs<HandshakeStep.Read>(mallory.readMessage(m1.copyOfRange(1, m1.size)))
        val m2 =
            assertIs<HandshakeStep.Write>(mallory.writeMessage(X25519.generate()) { h -> provenPayload(signing, h) })
        repeat(3) { p.initiatorMesh.injectFromOther(PacketType.NoiseHandshake, byteArrayOf(2) + m2.message) }
        runCurrent()
        assertEquals(3, p.initiator.counters.value.identityBindFailures)
        assertEquals(0, p.initiatorMesh.handshakes(3).size)

        p.responderMesh.release()
        runCurrent()
        assertWorks(p, "the real message 2")
        assertEquals(1, p.initiator.counters.value.handshakesStarted)
    }

    @Test
    fun replayedMessages3CompleteAHandshakeOnlyOnce() = runTest {
        // Two handshakes of the real peer wait for message 3: its link changed after the first.
        val p = sessionPair(fallbackMs = 60_000, before = ::loseMessage3)
        runCurrent()
        p.initiatorMesh.links.value = emptyMap()
        runCurrent()
        p.initiatorMesh.links.value = mapOf(p.responderMesh.self to LinkId(2))
        runCurrent()
        val (a, b) = p.initiatorMesh.handshakes(3).map { it.payload }

        repeat(3) {
            p.responderMesh.injectFromOther(PacketType.NoiseHandshake, a)
            p.responderMesh.injectFromOther(PacketType.NoiseHandshake, b)
            runCurrent()
        }
        assertTrue(p.responder.counters.value.handshakesCompleted <= 2, "${p.responder.counters.value}")
        p.initiatorMesh.drop = { _, _ -> false }
        advanceTimeBy(1_000)
        runCurrent()
        assertWorks(p, "after")
    }

    @Test
    fun anOlderMessage3AfterTheNewerOneDoesNotReplaceTheSession() = runTest {
        // Two handshakes of the real peer wait for message 3: its link changed after the first.
        val p = sessionPair(fallbackMs = 60_000, before = ::loseMessage3)
        runCurrent()
        p.initiatorMesh.links.value = emptyMap()
        runCurrent()
        p.initiatorMesh.links.value = mapOf(p.responderMesh.self to LinkId(2))
        runCurrent()
        val (older, newer) = p.initiatorMesh.handshakes(3).map { it.payload }

        p.responderMesh.injectFromOther(PacketType.NoiseHandshake, newer)
        runCurrent()
        assertWorks(p, "the newer handshake")
        // Late, or replayed: the initiator no longer has those keys.
        p.responderMesh.injectFromOther(PacketType.NoiseHandshake, older)
        runCurrent()
        assertEquals(1, p.responder.counters.value.handshakesCompleted, "${p.responder.counters.value}")
        assertWorks(p, "after the older message 3")
    }

    @Test
    fun aMessage3FromBeforeALinkLossIsRefused() = runTest {
        val p = sessionPair(fallbackMs = 60_000, before = ::loseMessage3)
        runCurrent()
        p.responderMesh.links.value = emptyMap()
        runCurrent()
        p.responderMesh.links.value = mapOf(p.initiatorMesh.self to LinkId(2))
        runCurrent()
        p.responderMesh.injectFromOther(PacketType.NoiseHandshake, p.initiatorMesh.handshakes(3).first().payload)
        runCurrent()
        assertEquals(emptySet(), p.responder.established.value)
        assertEquals(1, p.responder.counters.value.openFailures)
    }

    @Test
    fun aMessage3After20SecondsIsRefused() = runTest {
        for ((waitMs, accepted) in listOf(19_999L to 1, 20_000L to 0)) {
            val p = sessionPair(fallbackMs = 60_000, before = ::loseMessage3)
            runCurrent()
            advanceTimeBy(waitMs)
            p.responderMesh.injectFromOther(PacketType.NoiseHandshake, p.initiatorMesh.handshakes(3).first().payload)
            runCurrent()
            assertEquals(accepted, p.responder.established.value.size, "after $waitMs ms")
        }
    }

    @Test
    fun theMeshHelperFindsARepeatedNonce() = runTest {
        val mesh = FakeMesh(PeerId(1), backgroundScope)
        mesh.relay = null
        var found = 0
        mesh.onNonceReuse = { found++ }
        val keys = TransportKeys(ByteArray(32) { 1 }, ByteArray(32) { 2 })
        fun send(cipher: TransportCipher, text: String) =
            mesh.sendDirected(
                PeerId(2),
                PacketType.NoiseTransport,
                cipher.seal(TransportPadding.pad(text.encodeToByteArray()).first),
            )
        val first = TransportCipher(keys)
        send(first, "one")
        send(first, "two")
        send(TransportCipher(TransportKeys(keys.receive, keys.send)), "one")
        assertEquals(0, found)
        send(TransportCipher(keys), "three")
        assertEquals(1, found)
    }

    @Test
    fun aMessage1BeforeTheReportOfTheLinkIsNotLost() = runTest {
        val p = sessionPair()
        runCurrent()
        p.ma.links.value = emptyMap()
        p.mb.links.value = emptyMap()
        runCurrent()
        p.initiatorMesh.hold = true
        p.initiatorMesh.links.value = mapOf(p.responderMesh.self to LinkId(2))
        runCurrent()
        p.initiatorMesh.hold = false

        // Both are there in one go; the session layer takes message 1 first.
        p.responderMesh.inject(p.initiatorMesh.handshakes(1).last())
        p.responderMesh.links.value = mapOf(p.initiatorMesh.self to LinkId(2))
        runCurrent()
        assertWorks(p, "after")
    }
}
