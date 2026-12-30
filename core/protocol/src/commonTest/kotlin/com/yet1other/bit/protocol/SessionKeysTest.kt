package com.yet1other.bit.protocol

import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.crypto.Ed25519
import com.yet1other.bit.crypto.HandshakeStep
import com.yet1other.bit.crypto.NoiseRole
import com.yet1other.bit.crypto.NoiseXxHandshake
import com.yet1other.bit.crypto.X25519
import com.yet1other.bit.mesh.Reachability
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.vault.IdentityKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/**
 * Keys whose time is over do not stay in the memory, whichever way they went; and a session whose keys are old gets new
 * ones.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionKeysTest {
    private val message2: (PacketType, ByteArray) -> Boolean = { type, payload -> isHandshake(2, type, payload) }
    private val message3: (PacketType, ByteArray) -> Boolean = { type, payload -> isHandshake(3, type, payload) }
    private val transport: (PacketType, ByteArray) -> Boolean = { type, _ -> type == PacketType.NoiseTransport }
    private val nothing: (PacketType, ByteArray) -> Boolean = { _, _ -> false }

    private fun TestScope.after(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    private fun SessionPair.dropOnBoth(what: (PacketType, ByteArray) -> Boolean) {
        ma.drop = what
        mb.drop = what
    }

    @Test
    fun aFinishedHandshakeLeavesOnlyTheCipher() = runTest {
        val p = sessionPair()
        runCurrent()
        assertWorks(p, "first")
        assertEquals(emptyList(), p.a.handshakes() + p.b.handshakes())
        p.assertNoOldKeys()
        assertEquals(1, p.a.ciphers().size)
    }

    @Test
    fun aPeerOutOfRangeTakesItsKeysWithIt() = runTest {
        val p = sessionPair()
        runCurrent()
        assertWorks(p, "first")
        after(SessionManager.REKEY_AFTER_MS)
        assertWorks(p, "the rekey, with previous keys")
        assertEquals(2, p.a.ciphers().size)
        p.assertNoOldKeys()
        for (mesh in listOf(p.ma, p.mb)) {
            mesh.links.value = emptyMap()
            mesh.heardOf(mesh.other.self, Reachability.OutOfRange(0))
        }
        after(SessionManager.UNREPORTED_MS + 1)
        assertEquals(0, p.a.sessionCount)
        assertEquals(emptyList(), p.a.ciphers() + p.b.ciphers())
        p.assertNoOldKeys()
    }

    @Test
    fun aHandshakeThatEndsWithItsLinkTakesItsKeysWithIt() = runTest {
        for (lost in listOf(message2, message3)) {
            val p =
                sessionPair(
                    before = { a, b ->
                        a.drop = lost
                        b.drop = lost
                    },
                )
            runCurrent()
            p.assertNoOldKeys("in progress")
            p.dropOnBoth { _, _ -> true }
            for (mesh in listOf(p.ma, p.mb)) mesh.links.value = emptyMap()
            runCurrent()
            assertEquals(0, p.a.sessionCount + p.b.sessionCount)
            p.assertNoOldKeys("the link is gone")
        }
    }

    @Test
    fun thePreviousKeysGoAfterAMinuteByThemselves() = runTest {
        val p = sessionPair()
        runCurrent()
        assertWorks(p, "first")
        after(SessionManager.REKEY_AFTER_MS)
        assertWorks(p, "rekey")
        after(SessionManager.PREVIOUS_KEYS_MS - 1)
        assertEquals(2, p.a.ciphers().size)
        assertEquals(2, p.b.ciphers().size)
        after(1)
        assertEquals(1, p.a.ciphers().size)
        assertEquals(1, p.b.ciphers().size)
        p.assertNoOldKeys()
        assertWorks(p, "the ones in use stayed")
    }

    @Test
    fun aNewHandshakeInPlaceOfOneInProgressEndsIt() = runTest {
        val p =
            sessionPair(
                before = { a, b ->
                    a.drop = message2
                    b.drop = message2
                },
            )
        runCurrent()
        repeat(3) { n ->
            p.assertNoOldKeys("link $n")
            p.initiatorMesh.links.value = mapOf(p.responderMesh.self to LinkId(10L + n))
            runCurrent()
        }
        assertEquals(4, p.initiator.counters.value.handshakesStarted)
        assertEquals(1, p.initiator.handshakes().size)
        p.assertNoOldKeys()
    }

    @Test
    fun aHandshakeThatTimesOutKeepsNothing() = runTest {
        val p =
            sessionPair(
                before = { a, b ->
                    a.drop = message2
                    b.drop = message2
                },
            )
        runCurrent()
        p.assertNoOldKeys()
        p.dropOnBoth { _, _ -> true }
        after(SessionManager.HANDSHAKE_TIMEOUT_MS)
        assertEquals(1, p.initiator.counters.value.handshakeFailures)
        p.assertNoOldKeys()
    }

    /** Nothing of the peer comes any more: the handshakes it asked for go by themselves. */
    @Test
    fun answeredHandshakesGoWhenTheirTimeIsOver() = runTest {
        val p =
            sessionPair(
                fallbackMs = 60 * 60_000L,
                before = { a, b ->
                    a.drop = message3
                    b.drop = message3
                },
            )
        runCurrent()
        after(4_000)
        repeat(2) {
            p.responderMesh.injectFromOther(PacketType.NoiseHandshake, madeUpMessage1())
            after(1_000)
        }
        p.dropOnBoth { _, _ -> true }
        val open = p.responder.handshakes().size
        assertTrue(open >= 2, "$open")
        p.assertNoOldKeys()
        after(SessionManager.HANDSHAKE_TIMEOUT_MS - 1_001)
        assertEquals(1, p.responder.handshakes().size, "each has its own time")
        p.assertNoOldKeys()
        after(1)
        assertEquals(0, p.responder.handshakes().size)
        p.assertNoOldKeys()
    }

    @Test
    fun junkAndHandshakesThatArePushedOutKeepNoKeys() = runTest {
        val p =
            sessionPair(
                before = { a, b ->
                    a.drop = message2
                    b.drop = message2
                },
            )
        runCurrent()
        val before = p.responder.counters.value.openFailures
        for (bad in
            listOf(
                byteArrayOf(1),
                byteArrayOf(1) + ByteArray(32),
                byteArrayOf(1) + ByteArray(31),
                byteArrayOf(2) + ByteArray(96),
                byteArrayOf(3) + ByteArray(64),
            )) {
            p.responderMesh.injectFromOther(PacketType.NoiseHandshake, bad)
            p.initiatorMesh.injectFromOther(PacketType.NoiseHandshake, bad)
            after(1_100)
            p.assertNoOldKeys("${bad[0]} ${bad.size}")
        }
        assertTrue(p.responder.counters.value.openFailures > before)
        repeat(SessionManager.MAX_RESPONDING + 2) {
            p.responderMesh.injectFromOther(PacketType.NoiseHandshake, madeUpMessage1())
            after(1_100)
            assertTrue(p.responder.handshakes().size <= SessionManager.MAX_RESPONDING)
            p.assertNoOldKeys("made up $it")
        }
    }

    /** Messages 2 and 3 that open but prove another identity. */
    @Test
    fun whoDoesNotProveItsNameLeavesNoKeys() = runTest {
        val p =
            sessionPair(
                fallbackMs = 60 * 60_000L,
                before = { a, b ->
                    a.drop = { _, _ -> true }
                    b.drop = { _, _ -> true }
                },
            )
        runCurrent()
        val mallory = IdentityKeys(X25519.generate(), Ed25519.generate())
        val answer = NoiseXxHandshake(NoiseRole.Responder, mallory.noiseStatic, SessionManager.PROLOGUE)
        val m1 = p.initiatorMesh.handshakes(1).first().payload
        assertIs<HandshakeStep.Read>(answer.readMessage(m1.copyOfRange(1, m1.size)))
        val m2 =
            assertIs<HandshakeStep.Write>(answer.writeMessage(X25519.generate()) { provenPayload(mallory.signing, it) })
                .message
        p.initiatorMesh.injectFromOther(PacketType.NoiseHandshake, byteArrayOf(2) + m2)
        runCurrent()
        assertEquals(1, p.initiator.counters.value.identityBindFailures)
        assertEquals(1, p.initiator.handshakes().size, "the real answer can still come")
        p.assertNoOldKeys("message 2")

        val ask = NoiseXxHandshake(NoiseRole.Initiator, mallory.noiseStatic, SessionManager.PROLOGUE)
        val first = assertIs<HandshakeStep.Write>(ask.writeMessage(X25519.generate()) { ByteArray(0) }).message
        p.responderMesh.injectFromOther(PacketType.NoiseHandshake, byteArrayOf(1) + first)
        runCurrent()
        val second = p.responderMesh.handshakes(2).last().payload
        assertIs<HandshakeStep.Read>(ask.readMessage(second.copyOfRange(1, second.size)))
        val third =
            assertIs<HandshakeStep.Write>(ask.writeMessage(X25519.generate()) { provenPayload(mallory.signing, it) })
                .message
        p.responderMesh.injectFromOther(PacketType.NoiseHandshake, byteArrayOf(3) + third)
        runCurrent()
        assertEquals(1, p.responder.counters.value.identityBindFailures)
        assertEquals(0, p.responder.handshakes().size)
        p.assertNoOldKeys("message 3")
    }

    /** Its message 3 was never confirmed, and the session the peer made with it ends another way. */
    @Test
    fun unconfirmedAndLateKeysGo() = runTest {
        val p =
            sessionPair(
                fallbackMs = 60 * 60_000L,
                before = { a, b -> (if (a.self < b.self) b else a).drop = transport },
            )
        runCurrent()
        assertEquals(1, p.initiator.ciphers().size, "unconfirmed")
        p.assertNoOldKeys("unconfirmed")
        after(SessionManager.HANDSHAKE_TIMEOUT_MS)
        p.assertNoOldKeys("late")
        p.dropOnBoth(nothing)
        after(SessionManager.LATE_KEYS_MS + SessionManager.PREVIOUS_KEYS_MS + 1_000)
        assertWorks(p, "after")
        assertEquals(listOf(1, 1), listOf(p.a, p.b).map { it.ciphers().size })
        p.assertNoOldKeys("one session")
    }

    @Test
    fun theCloseZeroesEverything() = runTest {
        val p =
            sessionPair(
                before = { a, b ->
                    a.drop = message3
                    b.drop = message3
                },
            )
        after(5_500) // both have a handshake of their own and one of the other
        p.assertNoOldKeys("before")
        p.a.close()
        p.b.close()
        p.assertNoOldKeys("closed")
    }

    // --- old keys ----------------------------------------------------------------------------------------

    private suspend fun TestScope.says(p: SessionPair, from: SessionManager) {
        val to = if (from === p.a) p.mb else p.ma
        assertIs<SessionSendResult.Sent>(from.send(to.self, byteArrayOf(7)))
        runCurrent()
    }

    /** The other side sends, and starts nothing: its handshakes are lost. */
    @Test
    fun aSessionOf25HoursThatOnlyReceivesGetsNewKeys() = runTest {
        for (receiver in listOf(true, false)) {
            val p = sessionPair()
            runCurrent()
            assertWorks(p, "first")
            after(25 * 60 * 60_000L)
            val (to, from) = if (receiver) p.initiator to p.responder else p.responder to p.initiator
            val fromMesh = if (receiver) p.responderMesh else p.initiatorMesh
            // Its message 1 only: it answers.
            fromMesh.drop = { type, payload -> isHandshake(1, type, payload) }
            val epoch = p.a.establishedPeer(p.mb.self)?.epoch
            says(p, from)
            after(1)
            assertTrue(to.counters.value.handshakesStarted > 0)
            if (receiver) {
                assertTrue(epoch != p.a.establishedPeer(p.mb.self)?.epoch, "new keys")
                assertEquals(p.a.establishedPeer(p.mb.self)?.epoch, p.b.establishedPeer(p.ma.self)?.epoch)
            } else {
                // The lower PeerId keeps to its own handshake (§4.2), until that has failed.
                after(SessionManager.HANDSHAKE_TIMEOUT_MS + 60_000)
                fromMesh.drop = nothing
                says(p, from)
                after(60_000)
                assertTrue(epoch != p.a.establishedPeer(p.mb.self)?.epoch, "new keys")
            }
            fromMesh.drop = nothing
            assertWorks(p, "with them")
            after(SessionManager.PREVIOUS_KEYS_MS)
            assertEquals(listOf(1, 1), listOf(p.a, p.b).map { it.ciphers().size })
            p.assertNoOldKeys()
        }
    }

    @Test
    fun aYoungSessionStartsNothingWhenItReceives() = runTest {
        val p = sessionPair()
        runCurrent()
        assertWorks(p, "first")
        val started = { p.a.counters.value.handshakesStarted + p.b.counters.value.handshakesStarted }
        val before = started()
        after(SessionManager.REKEY_AFTER_MS - 1_000)
        repeat(5) {
            says(p, p.a)
            says(p, p.b)
        }
        after(500)
        assertEquals(before, started())
    }

    @Test
    fun bothSidesAtOnceEndOnTheHandshakeOfTheLowerPeerId() = runTest {
        val p = sessionPair()
        runCurrent()
        assertWorks(p, "first")
        after(25 * 60 * 60_000L)
        for (mesh in listOf(p.ma, p.mb)) mesh.delayMs = { 50 }
        val (sentLow, sentHigh) = p.initiatorMesh.handshakes(1).size to p.responderMesh.handshakes(1).size
        assertIs<SessionSendResult.Sent>(p.a.send(p.mb.self, byteArrayOf(1)))
        assertIs<SessionSendResult.Sent>(p.b.send(p.ma.self, byteArrayOf(1)))
        after(10)
        assertEquals(sentLow + 1, p.initiatorMesh.handshakes(1).size)
        assertEquals(sentHigh + 1, p.responderMesh.handshakes(1).size, "both began")
        after(1_000)
        for (mesh in listOf(p.ma, p.mb)) mesh.delayMs = { 0 }
        assertEquals(p.a.establishedPeer(p.mb.self)?.epoch, p.b.establishedPeer(p.ma.self)?.epoch)
        assertEquals(emptyList(), p.a.handshakes() + p.b.handshakes())
        assertWorks(p, "after")
        after(SessionManager.PREVIOUS_KEYS_MS)
        p.assertNoOldKeys()
        after(10 * 60_000L)
        assertEquals(sentHigh + 1, p.responderMesh.handshakes(1).size, "no more of them")
    }

    /** It goes on with the old keys, and asks again after the time of a retry only. */
    @Test
    fun aPeerThatNeverAnswersKeepsItsSession() = runTest {
        val p = sessionPair(linked = false)
        assertIs<SessionSendResult.NoSession>(p.a.send(p.mb.self, byteArrayOf(1)))
        after(1_000)
        assertWorks(p, "first")
        after(25 * 60 * 60_000L)
        p.dropOnBoth { type, _ -> type == PacketType.NoiseHandshake }
        val before = p.a.counters.value.handshakesStarted
        val epoch = p.a.establishedPeer(p.mb.self)?.epoch
        repeat(60 * 60) {
            says(p, p.b)
            says(p, p.a)
            after(1_000)
        }
        val started = p.a.counters.value.handshakesStarted - before
        assertTrue(
            started in 30..50,
            "$started in an hour with 3600 packets each way: 20 s until it fails, and a pause of 5, 15, then 60 s",
        )
        assertEquals(epoch, p.a.establishedPeer(p.mb.self)?.epoch)
        p.dropOnBoth(nothing)
        assertWorks(p, "still the session")
        p.assertNoOldKeys()
    }

    /**
     * The peer took the new keys and its confirmation was lost: after a minute neither opens the other. The lot of
     * [SessionManager.REKEY_SPREAD_MS] is for sessions that work, so this one does not wait for it, also when the air
     * is bad for longer than the late keys live.
     */
    @Test
    fun aRekeyWhoseConfirmationIsLostDoesNotWaitForTheLot() = runTest {
        val sealed = transport
        val everything: (PacketType, ByteArray) -> Boolean = { _, _ -> true }
        for (linked in listOf(true, false)) for (lowerSends in listOf(true, false)) for ((what, lost) in
            listOf("sealed" to sealed, "everything" to everything)) {
            val case = "linked $linked, the lower one sends $lowerSends, lost: $what"
            lateinit var quiet: FakeMesh
            // The middle of the 5 minutes for the one that sends, the end for the other.
            val p =
                sessionPair(
                    linked = linked,
                    random = { mesh -> RandomBytes { ByteArray(it) { if (mesh === quiet) -1 else 0x40 } } },
                ) { a, b ->
                    quiet = if ((a.self < b.self) == lowerSends) b else a
                }
            val (from, to) = if (lowerSends) p.initiator to p.responder else p.responder to p.initiator
            val toMesh = quiet
            from.send(toMesh.self, byteArrayOf(1))
            after(10_000)
            assertWorks(p, "$case: first")
            after(25 * 60 * 60_000L)

            // From its answer on nothing more of the peer arrives.
            val epoch = to.establishedPeer(toMesh.other.self)?.epoch
            toMesh.drop = sealed
            var changed = 0
            while (to.establishedPeer(toMesh.other.self)?.epoch == epoch) {
                check(++changed < 400) { "$case: no rekey" }
                says(p, from)
                after(1_000)
            }
            toMesh.drop = lost
            repeat(3 * 60) {
                says(p, from)
                after(1_000)
            }

            toMesh.drop = nothing
            val opened = mutableListOf<Long>()
            backgroundScope.launch { to.received.collect { opened += testScheduler.currentTime } }
            runCurrent()
            val start = testScheduler.currentTime
            repeat(400) {
                if (opened.isEmpty()) {
                    says(p, from)
                    after(1_000)
                }
            }
            val waited = opened.firstOrNull()?.minus(start)
            assertTrue(waited != null && waited <= 2_000, "$case: $waited ms")

            // The two have the same keys again: the next time it is for the lot.
            after(25 * 60 * 60_000L)
            val started = p.a.counters.value.handshakesStarted + p.b.counters.value.handshakesStarted
            says(p, from)
            after(60_000)
            assertEquals(
                started,
                p.a.counters.value.handshakesStarted + p.b.counters.value.handshakesStarted,
                "$case: a day later",
            )
        }
    }

    /**
     * The same with keys that are not old: nothing else would make them new. [SessionManager.LATE_KEYS_MS] are over,
     * the last handshakes of the one that is not sure got no answer, and the messages wait. Who sends: the one that is
     * not sure, or only the one with the new keys, which sees nothing wrong.
     */
    @Test
    fun aYoungSessionWhoseConfirmationIsLostHealsByItself() = runTest {
        for (linked in listOf(true, false)) for (unsureSends in listOf(true, false)) {
            val case = "linked $linked, the unsure one sends $unsureSends"
            val p = sessionPair(linked = linked)
            val (unsure, sure) = p.initiator to p.responder
            val (unsureMesh, sureMesh) = p.initiatorMesh to p.responderMesh
            unsure.send(sureMesh.self, byteArrayOf(1))
            after(1_000)
            assertWorks(p, "$case: first")
            after(if (linked) 1_000 else 40_000)

            // A link that comes back after silence, or a doubt: a new handshake, and from its answer on nothing more of
            // the peer arrives.
            val epoch = sure.establishedPeer(unsureMesh.self)?.epoch
            sureMesh.drop = transport
            if (linked) {
                val links = p.ma.links.value to p.mb.links.value
                listOf(p.ma, p.mb).forEach { it.links.value = emptyMap() }
                after(1_000)
                p.ma.links.value = links.first
                p.mb.links.value = links.second
            } else {
                unsure.doubt(sureMesh.self)
            }
            after(1_000)
            assertTrue(
                sure.establishedPeer(unsureMesh.self)?.epoch.let { it != null && it != epoch },
                "$case: new keys",
            )
            assertEquals(epoch, unsure.establishedPeer(sureMesh.self)?.epoch, case)
            sureMesh.drop = { _, _ -> true }
            after(3 * 60_000L)
            if (unsureSends) {
                val before = unsure.counters.value.handshakesStarted
                repeat(30 * 60) {
                    says(p, unsure)
                    after(1_000)
                }
                val tries = unsure.counters.value.handshakesStarted - before
                assertTrue(
                    tries in 15..30,
                    "$case: $tries in half an hour with a packet each second: 20 s until it fails, and a pause of 60 s",
                )
            }
            sureMesh.drop = nothing

            val (from, to) = if (unsureSends) unsure to sure else sure to unsure
            val toMesh = if (unsureSends) sureMesh else unsureMesh
            val opened = mutableListOf<Long>()
            backgroundScope.launch { to.received.collect { opened += testScheduler.currentTime } }
            runCurrent()
            val start = testScheduler.currentTime
            repeat(60 * 60) {
                if (opened.isEmpty()) {
                    from.send(toMesh.self, byteArrayOf(7))
                    // As the delivery does when no ack comes.
                    if (it % 30 == 29) from.doubt(toMesh.self)
                    after(1_000)
                }
            }
            val waited = opened.firstOrNull()?.minus(start)
            assertTrue(waited != null && waited <= 81_000, "$case: $waited ms")
            assertWorks(p, case)
            after(SessionManager.LATE_KEYS_MS + SessionManager.PREVIOUS_KEYS_MS)
            p.assertNoOldKeys(case)
            val started = p.a.counters.value.handshakesStarted + p.b.counters.value.handshakesStarted
            repeat(600) {
                says(p, from)
                after(1_000)
            }
            assertEquals(
                started,
                p.a.counters.value.handshakesStarted + p.b.counters.value.handshakesStarted,
                "$case: and then it is quiet",
            )
        }
    }

    /** Over hops nothing starts by itself, so the one packet in the pause after a failure is remembered. */
    @Test
    fun onePacketInThePauseIsEnoughForAnUnsureSession() = runTest {
        val p = sessionPair(linked = false)
        val (unsure, sureMesh) = p.initiator to p.responderMesh
        unsure.send(sureMesh.self, byteArrayOf(1))
        after(1_000)
        assertWorks(p, "first")
        after(40_000)
        val epoch = unsure.establishedPeer(sureMesh.self)?.epoch
        sureMesh.drop = transport
        unsure.doubt(sureMesh.self)
        val failed = unsure.counters.value.handshakeFailures
        after(SessionManager.HANDSHAKE_TIMEOUT_MS)
        assertEquals(failed + 1, unsure.counters.value.handshakeFailures)
        val started = unsure.counters.value.handshakesStarted

        says(p, unsure)
        assertEquals(started, unsure.counters.value.handshakesStarted, "not in the pause")
        sureMesh.drop = nothing
        after(6_000)
        assertEquals(started + 1, unsure.counters.value.handshakesStarted)
        assertTrue(unsure.establishedPeer(sureMesh.self)?.epoch != epoch, "new keys")
        assertWorks(p, "after")
    }

    /**
     * A timer that fired while the handshake was on its way in: what it was for is gone, and in its place are keys that
     * packets on the way need.
     */
    @Test
    fun aTimerOfOlderKeysTakesNoNewerOnes() = runTest {
        val pause = PausingDispatcher(StandardTestDispatcher(testScheduler))
        val p = sessionPair(linked = false, contextA = pause)
        assertIs<SessionSendResult.NoSession>(p.a.send(p.mb.self, byteArrayOf(1)))
        after(1_000)
        assertWorks(p, "first")
        after(SessionManager.REKEY_AFTER_MS)
        assertWorks(p, "second")
        after(SessionManager.PREVIOUS_KEYS_MS - 1)
        val current = p.a.ciphers().first()
        assertEquals(2, p.a.ciphers().size)

        // A third handshake, from B, whose message 3 reaches A in the millisecond in which the timer fires.
        p.mb.drop = { type, payload ->
            if (isHandshake(3, type, payload)) p.mb.hold = true
            false
        }
        p.b.doubt(p.ma.self)
        runCurrent()
        assertTrue(p.mb.hold)
        pause.paused = true
        p.mb.release()
        after(1)
        pause.resume()
        runCurrent()

        assertEquals(2, p.a.ciphers().size)
        assertTrue(p.a.ciphers()[1] === current && !current.isDestroyed, "the keys of before stay to open")
        after(SessionManager.PREVIOUS_KEYS_MS)
        assertEquals(1, p.a.ciphers().size, "for their own minute")
        p.assertNoOldKeys()
    }

    /**
     * The same for the keys of two handshakes of ours that nothing confirmed: the time of the first ends while the
     * owner is behind with the failure of the second.
     */
    @Test
    fun aTimerOfOlderLateKeysTakesNoNewerOnes() = runTest {
        var pair: Pair<SessionPair, PausingDispatcher>? = null
        while (pair == null) {
            val pause = PausingDispatcher(StandardTestDispatcher(testScheduler))
            val p =
                sessionPair(fallbackMs = 60 * 60_000L, contextA = pause) { a, b ->
                    (if (a.self < b.self) b else a).drop = transport
                }
            if (p.initiator === p.a) pair = p to pause
        }
        val (p, pause) = pair
        after(SessionManager.HANDSHAKE_TIMEOUT_MS + 100)
        val first = p.a.ciphers().single()
        while (p.a.ciphers().size == 1) after(100)
        val second = p.a.ciphers().single { it !== first }
        assertTrue(!first.isDestroyed && !second.isDestroyed)

        pause.paused = true
        after(SessionManager.LATE_KEYS_MS)
        pause.resume()
        runCurrent()
        assertTrue(first.isDestroyed)
        assertTrue(!second.isDestroyed, "its own time begins with its failure")
        after(SessionManager.LATE_KEYS_MS)
        assertTrue(second.isDestroyed)
    }

    /** 50 people met on one evening, and a day later each says something at once. */
    @Test
    fun manyOldSessionsDoNotStartTogether() = runTest {
        val draws = kotlin.random.Random(5)
        val pairs = List(50) { sessionPair(random = { RandomBytes { size -> draws.nextBytes(size) } }) }
        runCurrent()
        pairs.forEach { assertWorks(it, "first") }
        after(25 * 60 * 60_000L)
        fun started() = pairs.count {
            (it.a.counters.value.handshakesStarted + it.b.counters.value.handshakesStarted) > 1
        }
        assertEquals(0, started())
        pairs.forEach { says(it, it.a) }
        val byTenSeconds = mutableListOf<Int>()
        var before = 0 // also those that start with the packet
        repeat(30) {
            after(10_000)
            byTenSeconds += started() - before
            before = started()
        }
        assertEquals(50, started(), "all in five minutes")
        assertTrue(byTenSeconds.max() <= 8, "$byTenSeconds")
        pairs.forEach { it.assertNoOldKeys() }
    }
}
