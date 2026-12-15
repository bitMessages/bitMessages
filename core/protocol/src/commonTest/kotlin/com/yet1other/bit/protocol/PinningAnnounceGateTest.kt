package com.yet1other.bit.protocol

import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PinningAnnounceGateTest {
    private fun key(n: Int) = ByteArray(32) { n.toByte() }

    private suspend fun TestScope.established(gate: PinningAnnounceGate): SessionPair {
        val p = sessionPair()
        gate.attach(p.a)
        runCurrent()
        assertWorks(p, "session up")
        return p
    }

    @Test
    fun aPinnedPeerNeverTakesOtherKeys() {
        val gate = PinningAnnounceGate { false }
        val peer = PeerId(1)

        assertTrue(gate.accept(peer, key(1), key(2)))
        assertTrue(gate.accept(peer, key(1), key(2)), "its next announce")
        assertFalse(gate.accept(peer, key(1), key(3)), "another signing key")
        assertFalse(gate.accept(peer, key(3), key(2)), "another noise key")
        assertTrue(gate.accept(peer, key(1), key(2)), "a refused announce changes nothing")
    }

    @Test
    fun withASessionOnlyTheKeysOfTheHandshakeAreAccepted() = runTest {
        val gate = PinningAnnounceGate { false }
        val p = established(gate)
        val b = assertNotNull(p.a.establishedPeer(p.mb.self))

        assertFalse(gate.accept(b.peer, b.noiseKey, key(9)), "another signing key")
        assertFalse(gate.accept(b.peer, key(9), b.signingKey), "another noise key")
        assertTrue(gate.accept(b.peer, b.noiseKey, b.signingKey), "the refused keys were not pinned")
    }

    @Test
    fun hasSessionFollowsTheSession() = runTest {
        val gate = PinningAnnounceGate { false }
        assertFalse(gate.hasSession(PeerId(1)), "before a session layer exists")
        val p = established(gate)

        assertTrue(gate.hasSession(p.mb.self))
        assertFalse(gate.hasSession(p.ma.self))

        p.ma.links.value = emptyMap()
        runCurrent()
        advanceTimeBy(SessionManager.UNREPORTED_MS + 1)
        assertFalse(gate.hasSession(p.mb.self), "the last link is gone and nothing came for 3 min")
    }

    @Test
    fun aPeerThatOnlyAnnouncedOrCompletedAHandshakeIsNotKnown() = runTest {
        val friend = PeerId(7)
        val gate = PinningAnnounceGate { it == friend }
        val p = established(gate)
        val b = assertNotNull(p.a.establishedPeer(p.mb.self))
        assertTrue(gate.accept(b.peer, b.noiseKey, b.signingKey))
        assertTrue(gate.accept(PeerId(8), key(1), key(2)))

        assertFalse(gate.isKnownPeer(b.peer), "a session and a pin")
        assertFalse(gate.isKnownPeer(PeerId(8)), "a pin")
        assertTrue(gate.isKnownPeer(friend))
    }

    @Test
    fun throwawayAnnouncesDropTheOldestPinButNeverOneWithASession() = runTest {
        val gate = PinningAnnounceGate(maxPins = 3) { false }
        val p = established(gate)
        val b = assertNotNull(p.a.establishedPeer(p.mb.self))
        assertTrue(gate.accept(b.peer, b.noiseKey, b.signingKey))
        for (i in 1..10) assertTrue(gate.accept(PeerId(i.toLong()), key(i), key(i)))

        assertFalse(gate.accept(PeerId(10), key(99), key(99)), "a recent pin stays")
        assertTrue(gate.accept(PeerId(1), key(99), key(99)), "the oldest pins went")
        p.ma.links.value = emptyMap()
        runCurrent()
        advanceTimeBy(SessionManager.UNREPORTED_MS + 1)
        assertEquals(null, p.a.establishedPeer(b.peer))
        assertFalse(gate.accept(b.peer, b.noiseKey, key(99)), "the pin of the session peer outlived the flood")
    }
}
