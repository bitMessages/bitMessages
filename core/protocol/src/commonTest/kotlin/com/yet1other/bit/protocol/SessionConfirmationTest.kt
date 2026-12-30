package com.yet1other.bit.protocol

import com.yet1other.bit.crypto.Ed25519
import com.yet1other.bit.crypto.HandshakeStep
import com.yet1other.bit.crypto.NoiseRole
import com.yet1other.bit.crypto.NoiseXxHandshake
import com.yet1other.bit.crypto.TransportCipher
import com.yet1other.bit.crypto.X25519
import com.yet1other.bit.mesh.ReceivedPacket
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.vault.IdentityKeys
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** ADR-030: the initiator repeats message 3 until a transport packet of the responder opens. */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionConfirmationTest {

    /** Loses the first [count] packets that [match]. */
    private fun FakeMesh.lose(count: Int, match: (PacketType, ByteArray) -> Boolean) {
        var left = count
        drop = { type, payload -> match(type, payload) && left-- > 0 }
    }

    private val message3 = { type: PacketType, payload: ByteArray -> isHandshake(3, type, payload) }
    private val transport = { type: PacketType, _: ByteArray -> type == PacketType.NoiseTransport }

    private fun SessionPair.completed() = a.counters.value.handshakesCompleted + b.counters.value.handshakesCompleted

    @Test
    fun aQuietResponderConfirmsWithAnEmptyPacketThatNobodyReceives() = runTest {
        val p = sessionPair()
        val received = mutableListOf<InboundPayload>()
        backgroundScope.launch { p.a.received.collect { received += it } }
        backgroundScope.launch { p.b.received.collect { received += it } }
        runCurrent()

        assertEquals(setOf(p.mb.self), p.a.established.value)
        assertEquals(setOf(p.ma.self), p.b.established.value)
        assertEquals(1, p.responderMesh.transports().size)
        assertEquals(0, p.initiatorMesh.transports().size)
        assertTrue(received.isEmpty())
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(1, p.initiatorMesh.handshakes(3).size, "confirmed: no repeat")
    }

    @Test
    fun message3LostOnceIsRepeatedWithTheSameBytes() = runTest {
        val p = sessionPair { ma, mb ->
            ma.lose(1, message3)
            mb.lose(1, message3)
        }
        advanceTimeBy(999)
        runCurrent()
        assertEquals(emptySet(), p.a.established.value + p.b.established.value, "unconfirmed is not Established")
        assertEquals(SessionSendResult.NoSession, p.initiator.send(p.responderMesh.self, byteArrayOf(1)))

        advanceTimeBy(1)
        runCurrent()
        val (first, second) = p.initiatorMesh.handshakes(3)
        assertContentEquals(first.payload, second.payload)
        assertWorks(p, "after")
        assertEquals(1, p.a.counters.value.handshakesStarted + p.b.counters.value.handshakesStarted)
        assertEquals(0, p.a.counters.value.openFailures + p.b.counters.value.openFailures)
    }

    @Test
    fun message3AlwaysLostFailsAfter20SecondsAndStartsAgain() = runTest {
        val p = sessionPair { ma, mb ->
            ma.drop = message3
            mb.drop = message3
        }
        runCurrent()
        val sentAt = mutableListOf<Long>()
        while (testScheduler.currentTime < 19_999) {
            repeat(p.initiatorMesh.handshakes(3).size - sentAt.size) { sentAt += testScheduler.currentTime }
            advanceTimeBy(1)
            runCurrent()
        }
        assertEquals(listOf(0L, 1_000L, 3_000L, 7_000L, 15_000L), sentAt)
        assertEquals(0, p.initiator.counters.value.handshakeFailures)
        assertEquals(emptySet(), p.a.established.value + p.b.established.value)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, p.initiator.counters.value.handshakeFailures)
        p.ma.drop = { _, _ -> false }
        p.mb.drop = p.ma.drop
        advanceTimeBy(5_000)
        runCurrent()
        assertWorks(p, "the next handshake")
    }

    @Test
    fun aLostConfirmationIsSentAgain() = runTest {
        val p = sessionPair { ma, mb -> (if (ma.self < mb.self) mb else ma).lose(1, transport) }
        runCurrent()
        assertEquals(1, p.responder.established.value.size)
        assertEquals(0, p.initiator.established.value.size)

        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(2, p.responderMesh.transports().size)
        assertWorks(p, "after")
        assertEquals(2, p.completed(), "one handshake, seen by both")
        assertEquals(0, p.responder.counters.value.openFailures)
    }

    @Test
    fun anyMessageOfTheResponderConfirms() = runTest {
        val p = sessionPair { ma, mb -> (if (ma.self < mb.self) mb else ma).lose(1, transport) }
        runCurrent()
        assertIs<SessionSendResult.Sent>(p.responder.send(p.initiatorMesh.self, byteArrayOf(1)))
        runCurrent()
        assertEquals(1, p.initiator.established.value.size)
        assertWorks(p, "after")
    }

    @Test
    fun aDuplicateMessage3GetsAConfirmationAndChangesNothing() = runTest {
        val p = sessionPair()
        runCurrent()
        assertWorks(p, "before")
        val copy = p.initiatorMesh.handshakes(3).single().payload
        val answers = p.responderMesh.transports().size

        p.responderMesh.injectFromOther(PacketType.NoiseHandshake, copy)
        runCurrent()
        assertEquals(answers + 1, p.responderMesh.transports().size)
        assertWorks(p, "after the copy")

        advanceTimeBy(20_000)
        p.responderMesh.injectFromOther(PacketType.NoiseHandshake, copy) // a replay: no initiator waits this long
        runCurrent()
        assertEquals(answers + 2, p.responderMesh.transports().size, "no answer: only the message of assertWorks")
        assertEquals(1, p.responder.counters.value.openFailures)
        assertEquals(2, p.completed())
        assertEquals(0, p.a.counters.value.handshakeFailures + p.b.counters.value.handshakeFailures)
        assertWorks(p, "after the replay")
    }

    @Test
    fun aForgedMessage3DoesNotEndThePendingHandshake() = runTest {
        val p = sessionPair { ma, mb ->
            ma.lose(1, message3)
            mb.lose(1, message3)
        }
        runCurrent()
        val real = p.initiatorMesh.handshakes(3).single().payload
        // In the static key; in the payload, after the static key decrypted; truncated; empty.
        for (forged in listOf(real.flip(1), real.flip(real.lastIndex), real.copyOf(60), byteArrayOf(3))) {
            p.responderMesh.injectFromOther(PacketType.NoiseHandshake, forged)
        }
        runCurrent()
        assertEquals(emptySet(), p.responder.established.value)
        assertEquals(4, p.responder.counters.value.openFailures)

        advanceTimeBy(1_000)
        runCurrent()
        assertWorks(p, "the real message 3")
    }

    @Test
    fun aValidMessage3OfAnotherIdentityEndsOnlyItsOwnHandshake() = runTest {
        val p = sessionPair { ma, mb ->
            ma.lose(1, message3)
            mb.lose(1, message3)
        }
        runCurrent()
        // Mallory runs a whole handshake in the initiator's name, with her own keys.
        val signing = Ed25519.generate()
        val mallory = NoiseXxHandshake(NoiseRole.Initiator, X25519.generate(), SessionManager.PROLOGUE)
        val m1 = assertIs<HandshakeStep.Write>(mallory.writeMessage(X25519.generate()) { ByteArray(0) })
        p.responderMesh.injectFromOther(PacketType.NoiseHandshake, byteArrayOf(1) + m1.message)
        runCurrent()
        val m2 = p.responderMesh.handshakes(2).last().payload
        assertIs<HandshakeStep.Read>(mallory.readMessage(m2.copyOfRange(1, m2.size)))
        val m3 =
            assertIs<HandshakeStep.Write>(mallory.writeMessage(X25519.generate()) { h -> provenPayload(signing, h) })
        repeat(2) { p.responderMesh.injectFromOther(PacketType.NoiseHandshake, byteArrayOf(3) + m3.message) }
        runCurrent()
        assertEquals(emptySet(), p.responder.established.value)
        assertEquals(1, p.responder.counters.value.identityBindFailures, "the copy finds no handshake")
        assertEquals(1, p.responder.counters.value.openFailures)

        advanceTimeBy(1_000)
        runCurrent()
        assertWorks(p, "the real message 3")
    }

    @Test
    fun message3LostDuringARekeyKeepsTheOldSessionInUse() = runTest {
        val p = sessionPair()
        runCurrent()
        assertWorks(p, "first session")
        advanceTimeBy(SessionManager.REKEY_AFTER_MS)
        val atResponder = mutableListOf<String>()
        val atInitiator = mutableListOf<String>()
        backgroundScope.launch { p.responder.received.collect { atResponder += it.inner.decodeToString() } }
        backgroundScope.launch { p.initiator.received.collect { atInitiator += it.inner.decodeToString() } }
        suspend fun send(from: SessionManager, to: FakeMesh, text: String) =
            assertIs<SessionSendResult.Sent>(from.send(to.self, text.encodeToByteArray())).epoch

        p.initiatorMesh.lose(1, message3)
        val oldEpoch = send(p.initiator, p.responderMesh, "1") // starts the rekey
        runCurrent()
        assertEquals(2, p.initiatorMesh.handshakes(3).size, "message 3 of the rekey went out and was lost")
        assertEquals(oldEpoch, send(p.initiator, p.responderMesh, "2"), "unconfirmed keys never seal")
        assertEquals(setOf(p.responderMesh.self), p.initiator.established.value)
        p.initiatorMesh.hold = true
        assertEquals(oldEpoch, send(p.initiator, p.responderMesh, "3"))
        p.initiatorMesh.hold = false // "3" stays on the way while the keys change

        advanceTimeBy(1_000)
        runCurrent()
        val newEpoch = send(p.initiator, p.responderMesh, "4")
        assertNotEquals(oldEpoch, newEpoch)
        assertEquals(newEpoch, send(p.responder, p.initiatorMesh, "5"))
        p.initiatorMesh.release()
        runCurrent()
        assertEquals(listOf("1", "2", "4", "3"), atResponder, "a message sealed with the old keys still opens")
        assertEquals(listOf("5"), atInitiator)
        assertEquals(0, p.a.counters.value.openFailures + p.b.counters.value.openFailures)
        assertEquals(0, p.a.counters.value.replays + p.b.counters.value.replays)
    }

    @Test
    fun aRekeyWithoutAnyConfirmationStartsAgainByItself() = runTest {
        val p = sessionPair()
        runCurrent()
        advanceTimeBy(SessionManager.REKEY_AFTER_MS)
        p.responderMesh.drop = transport
        p.initiator.send(p.responderMesh.self, byteArrayOf(1))
        runCurrent()
        assertEquals(setOf(p.responderMesh.self), p.initiator.established.value)

        advanceTimeBy(20_000) // the responder uses keys that the initiator gives up now
        runCurrent()
        assertEquals(1, p.initiator.counters.value.handshakeFailures)
        p.responderMesh.drop = { _, _ -> false }
        advanceTimeBy(5_000)
        runCurrent()
        assertWorks(p, "after")
    }

    @Test
    fun aPeerThatRestartedBehindALinkChangeGetsASessionWithinTheFallback() = runTest {
        // The lower PeerId is unconfirmed and never sees the link go (an iPhone as peripheral): link 1 becomes link 2.
        val results = mutableListOf<Long>()
        for (absentMs in listOf(0L, 5_000L, 12_000L, 26_000L)) {
            val p = sessionPair { ma, mb -> (if (ma.self < mb.self) mb else ma).drop = transport }
            runCurrent()
            val meshes = listOf(p.ma, p.mb)
            meshes.forEach { it.drop = { _, _ -> true } }
            p.responderMesh.links.value = emptyMap()
            runCurrent()
            advanceTimeBy(absentMs)
            meshes.forEach { it.drop = { _, _ -> false } }
            meshes.forEach { it.links.value = mapOf(it.other.self to LinkId(2)) }

            val from = testScheduler.currentTime
            val opened =
                listOf(p.a, p.b).map {
                    backgroundScope.async(start = CoroutineStart.UNDISPATCHED) { it.received.first() }
                }
            while (true) {
                runCurrent()
                p.a.send(p.mb.self, byteArrayOf(1))
                p.b.send(p.ma.self, byteArrayOf(1))
                runCurrent()
                if (opened.all { it.isCompleted } || testScheduler.currentTime - from > 60_000) break
                advanceTimeBy(100)
            }
            val ms = testScheduler.currentTime - from
            results += ms
        }
        assertTrue(results.all { it <= SessionManager.FALLBACK_MS }, "$results")
    }

    @Test
    fun aClosedDuplicateLinkDuringTheHandshakeDoesNotDelayTheSession() = runTest {
        // The peer did not restart. The old link still delivers message 3 after the new link delivered message 1.
        val p = sessionPair { ma, mb -> (if (ma.self < mb.self) ma else mb).delayMs = { 30 } }
        advanceTimeBy(40) // message 3 arrives at 60 ms
        p.initiatorMesh.delayMs = { 15 }
        p.initiatorMesh.links.value = mapOf(p.responderMesh.self to LinkId(2))
        advanceTimeBy(100)
        p.initiatorMesh.delayMs = { 0 }
        assertWorks(p, "after")
    }

    @Test
    fun keysWhoseMessage3WasNeverConfirmedStillOpenAfterTheHandshakeTimedOut() = runTest {
        // The responder took message 3, but every confirmation and repeat answer is lost until the initiator gives up.
        var lose = true
        val p = sessionPair { ma, mb ->
            listOf(ma, mb).forEach { m -> m.drop = { type, _ -> lose && type == PacketType.NoiseTransport } }
        }
        runCurrent()
        assertEquals(1, p.responder.established.value.size, "the responder has the session")
        advanceTimeBy(SessionManager.HANDSHAKE_TIMEOUT_MS + 1)
        runCurrent()
        assertEquals(emptySet(), p.initiator.established.value, "timed out unconfirmed")
        lose = false
        val heard = backgroundScope.async(start = CoroutineStart.UNDISPATCHED) { p.initiator.received.first() }
        p.responder.send(p.initiatorMesh.self, "late".encodeToByteArray())
        runCurrent()
        assertEquals("late", heard.await().inner.decodeToString(), "the kept keys open it")
        assertEquals(1, p.initiator.established.value.size)
        assertWorks(p, "after")
    }

    /**
     * The responder takes message 3; its confirmation (captured) and later every handshake packet are lost, so the
     * initiator times out at 20 s and keeps the keys to open, from then on for [SessionManager.LATE_KEYS_MS].
     */
    private fun TestScope.lateKeys(): Pair<SessionPair, ReceivedPacket> {
        var handshakes = true
        var confirmation: ReceivedPacket? = null
        lateinit var responderMesh: FakeMesh
        val p = sessionPair { ma, mb ->
            listOf(ma, mb).forEach { m ->
                m.drop = { type, payload ->
                    if (type == PacketType.NoiseTransport && m === responderMesh && confirmation == null) {
                        confirmation = m.sent.last()
                    }
                    type == PacketType.NoiseTransport || (!handshakes && type == PacketType.NoiseHandshake)
                }
            }
            responderMesh = if (ma.self < mb.self) mb else ma
        }
        runCurrent()
        handshakes = false
        assertEquals(1, p.responder.established.value.size)
        return p to assertNotNull(confirmation)
    }

    @Test
    fun keysWhoseMessage3WasNeverConfirmedOpenFor60SecondsAfterTheTimeoutAndNoLonger() = runTest {
        // Review 3.5 finding 10: the timeout is at 20 s, so the late keys open until 80 s and never after.
        for ((at, opens) in listOf(79_999L to true, 80_001L to false)) {
            val start = testScheduler.currentTime
            val (p, confirmation) = lateKeys()
            advanceTimeBy(start + at - testScheduler.currentTime)
            val failures = p.initiator.counters.value.openFailures
            p.initiatorMesh.inject(confirmation)
            runCurrent()
            assertEquals(if (opens) 1 else 0, p.initiator.established.value.size, "at $at ms")
            assertEquals(failures + if (opens) 0 else 1, p.initiator.counters.value.openFailures, "at $at ms")
        }
    }

    @Test
    fun aSecondUnconfirmedAttemptTakesTheSlotOfTheFirstKeys() = runTest {
        // Review 3.5 finding 11, one slot per peer: the retry at 25 s also gets no confirmation and times out at 45 s.
        var handshakes = true
        var confirmation: ReceivedPacket? = null
        lateinit var responderMesh: FakeMesh
        val p = sessionPair { ma, mb ->
            listOf(ma, mb).forEach { m ->
                m.drop = { type, _ ->
                    if (type == PacketType.NoiseTransport && m === responderMesh && confirmation == null)
                        confirmation = m.sent.last()
                    type == PacketType.NoiseTransport || (!handshakes && type == PacketType.NoiseHandshake)
                }
            }
            responderMesh = if (ma.self < mb.self) mb else ma
        }
        runCurrent()
        assertEquals(1, p.initiator.counters.value.handshakesStarted)
        advanceTimeBy(46_000)
        runCurrent()
        assertEquals(2, p.initiator.counters.value.handshakesStarted, "the retry at 25 s")
        assertEquals(2, p.responder.counters.value.handshakesCompleted, "the responder took both messages 3")
        handshakes = false
        val failures = p.initiator.counters.value.openFailures
        p.initiatorMesh.inject(assertNotNull(confirmation))
        runCurrent()
        assertEquals(emptySet(), p.initiator.established.value, "the first keys are gone")
        assertEquals(failures + 1, p.initiator.counters.value.openFailures)
    }

    @Test
    fun atMost64PeersKeepLateKeysAndTheOldestGoFirst() = runTest {
        // Review 3.5 finding 11, the total: A starts handshakes with 65 peers over relays, 250 ms apart. Each peer
        // takes message 3 and its confirmation never comes, so A times out on each of them, also 250 ms apart.
        val p = sessionPair()
        runCurrent()
        val peers = List(65) { IdentityKeys(X25519.generate(), Ed25519.generate()) }
        val confirmations = peers.map { keys ->
            val peer = PeerId.of(keys.peerId)
            p.a.send(peer, byteArrayOf(1))
            runCurrent()
            val m1 = p.ma.sentTo.last { it.first == peer }.second.payload
            val handshake = NoiseXxHandshake(NoiseRole.Responder, keys.noiseStatic, SessionManager.PROLOGUE)
            assertIs<HandshakeStep.Read>(handshake.readMessage(m1.copyOfRange(1, m1.size)))
            val m2 =
                assertIs<HandshakeStep.Write>(
                    handshake.writeMessage(X25519.generate()) { h -> provenPayload(keys.signing, h) },
                )
            p.ma.inject(
                ReceivedPacket(
                    PacketType.NoiseHandshake,
                    peer,
                    PacketId(-3_000_000 - peers.indexOf(keys).toLong()),
                    2,
                    LinkId(99),
                    byteArrayOf(2) + m2.message,
                    0,
                ),
            )
            runCurrent()
            val m3 =
                p.ma.sentTo
                    .last { it.first == peer && isHandshake(3, it.second.type, it.second.payload) }
                    .second
                    .payload
            val read = assertIs<HandshakeStep.Read>(handshake.readMessage(m3.copyOfRange(1, m3.size)))
            val cipher = TransportCipher(assertNotNull(read.result).keys)
            advanceTimeBy(250)
            ReceivedPacket(
                PacketType.NoiseTransport,
                peer,
                PacketId(-4_000_000 - peers.indexOf(keys).toLong()),
                2,
                LinkId(99),
                cipher.seal(TransportPadding.pad(ByteArray(0)).first),
                0,
            )
        }
        advanceTimeBy(SessionManager.HANDSHAKE_TIMEOUT_MS)
        runCurrent()
        assertEquals(setOf(p.mb.self), p.a.established.value, "65 timed out")
        val failures = p.a.counters.value.openFailures
        p.ma.inject(confirmations[0])
        runCurrent()
        assertEquals(failures + 1, p.a.counters.value.openFailures, "the oldest late keys made room")
        p.ma.inject(confirmations[1])
        p.ma.inject(confirmations[64])
        runCurrent()
        assertEquals(3, p.a.established.value.size, "the other 64 still open")
    }

    @Test
    fun aLostLinkDropsTheUnconfirmedSession() = runTest {
        val p = sessionPair { ma, mb ->
            ma.drop = message3
            mb.drop = message3
        }
        runCurrent()
        p.initiatorMesh.links.value = emptyMap()
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(1, p.initiatorMesh.handshakes(3).size, "no repeat without a link")

        p.initiatorMesh.drop = { _, _ -> false }
        p.responderMesh.drop = { _, _ -> false }
        p.initiatorMesh.links.value = mapOf(p.responderMesh.self to LinkId(3))
        runCurrent()
        assertWorks(p, "a new handshake")
    }

    @Test
    fun theFallbackOfTheResponderDoesNotCollideWithARepeat() = runTest {
        val p = sessionPair { ma, mb ->
            ma.lose(3, message3)
            mb.lose(3, message3)
        } // the repeat at 7 s arrives
        advanceTimeBy(6_999)
        runCurrent()
        assertEquals(1, p.responder.counters.value.handshakesStarted, "the 5 s fallback")
        advanceTimeBy(1)
        runCurrent()
        assertWorks(p, "after")
        assertEquals(2, p.completed(), "one session")
    }

    @Test
    fun twoMessages3ThatCrossEndOnTheSessionOfTheLowerPeerId() = runTest {
        val p =
            sessionPair(fallbackMs = 1_000) { ma, mb ->
                (if (ma.self < mb.self) ma else mb).drop = { type, payload -> isHandshake(1, type, payload) }
            }
        advanceTimeBy(20_500) // the lower one gave up and tries again at 25 s
        p.responderMesh.drop = message3
        p.responderMesh.links.value = emptyMap()
        runCurrent()
        p.responderMesh.links.value = mapOf(p.initiatorMesh.self to LinkId(2))
        advanceTimeBy(4_400) // the higher one starts a handshake; its message 3 is lost
        val crossing = p.responderMesh.handshakes(3).first().payload
        p.initiatorMesh.drop = { _, _ -> false }
        p.initiatorMesh.delayMs = { 10 }
        p.responderMesh.delayMs = { 10 }
        advanceTimeBy(125) // 25 025 ms: the lower one's message 3 is on the way
        assertEquals(1, p.initiatorMesh.handshakes(3).size)
        p.initiatorMesh.injectFromOther(PacketType.NoiseHandshake, crossing)
        advanceTimeBy(100)
        p.initiatorMesh.delayMs = { 0 }
        p.responderMesh.delayMs = { 0 }
        assertWorks(p, "after")
    }

    @Test
    fun aLateMessage3OfAHandshakeThePeerGaveUpIsIgnored() = runTest {
        val p =
            sessionPair(fallbackMs = 21_000) { ma, mb ->
                (if (ma.self < mb.self) ma else mb).delayMs = { 3_000 } // so the responder gives up 3 s later
            }
        runCurrent()
        p.initiatorMesh.drop = { type, payload -> message3(type, payload) || transport(type, payload) }
        advanceTimeBy(20_500)
        p.initiatorMesh.delayMs = { 0 }
        advanceTimeBy(1_000) // the higher one started a handshake at 21 s; the lower one's confirmation is lost
        assertEquals(1, p.initiator.established.value.size)
        assertEquals(0, p.responder.established.value.size)

        p.responderMesh.inject(p.initiatorMesh.handshakes(3).first())
        runCurrent()
        assertEquals(0, p.responder.established.value.size)
        p.initiatorMesh.drop = { _, _ -> false }
        advanceTimeBy(1_000)
        runCurrent()
        assertWorks(p, "after")
    }

    @Test
    fun bothSidesAlwaysEndOnOneSession() = runTest {
        // Loss, reorder, replayed and made-up messages, link changes and drops, rekeys; then two quiet minutes.
        repeat(ROUNDS) { seed ->
            val random = Random(seed)
            val p = sessionPair()
            for (mesh in listOf(p.ma, p.mb)) {
                mesh.drop = { _, _ -> random.nextInt(100) < 40 }
                mesh.delayMs = { if (random.nextBoolean()) 0 else random.nextLong(1, 3_000) }
            }
            repeat(40) {
                val mesh = if (random.nextBoolean()) p.ma else p.mb
                val session = if (mesh === p.ma) p.a else p.b
                when (random.nextInt(10)) {
                    0 -> mesh.links.value = emptyMap()
                    1,
                    2 -> mesh.links.value = mapOf(mesh.other.self to LinkId(random.nextLong(1, 9)))
                    3 -> mesh.other.handshakes(1).randomOrNull(random)?.let(mesh::inject)
                    4 -> mesh.injectFromOther(PacketType.NoiseHandshake, madeUpMessage1())
                    5 -> mesh.other.handshakes(3).randomOrNull(random)?.let(mesh::inject)
                    6 -> if (random.nextInt(4) == 0) advanceTimeBy(SessionManager.REKEY_AFTER_MS)
                    else -> session.send(mesh.other.self, byteArrayOf(1))
                }
                advanceTimeBy(random.nextLong(0, 4_000))
                p.assertNoOldKeys("seed $seed")
            }
            for (mesh in listOf(p.ma, p.mb)) {
                mesh.drop = { _, _ -> false }
                mesh.delayMs = { 0 }
                if (mesh.links.value.isEmpty()) mesh.links.value = mapOf(mesh.other.self to LinkId(10))
            }
            advanceTimeBy(120_000) // past every deadline, the longest retry and the 60 s of the previous keys
            runCurrent()
            assertWorks(p, "seed $seed")
            advanceTimeBy(150_000) // a handshake that ended late leaves previous or late keys for a minute more
            runCurrent()
            assertEquals(1, p.a.ciphers().size, "seed $seed: only the session in use")
            assertEquals(1, p.b.ciphers().size, "seed $seed")
            p.assertNoOldKeys("seed $seed, the end")
        }
    }

    private companion object {
        const val ROUNDS = 40
    }
}
