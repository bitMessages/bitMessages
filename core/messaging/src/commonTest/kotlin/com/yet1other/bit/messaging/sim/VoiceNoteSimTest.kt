package com.yet1other.bit.messaging.sim

import com.yet1other.bit.database.message.MessageDao
import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.MeshSendResult
import com.yet1other.bit.mesh.ReceivedPacket
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.messaging.voice.VoiceParts
import com.yet1other.bit.protocol.PeerCapabilities
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

/**
 * A 60 s voice note in parts over the simulated mesh (draft ADR-040 amendment 1): it arrives whole, once, also when a
 * part is lost on the way, and waits at a peer that has not announced voice notes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VoiceNoteSimTest {

    private val voice = PeerCapabilities.SUPPORTED

    /** A build from before voice notes. */
    private val noVoice = PeerCapabilities(PeerCapabilities.SUPPORTED.features and PeerCapabilities.VOICE.inv())

    /** 3 000 frames of 30 B: 60 s of ADR-047 Opus, twelve parts. */
    private val frames =
        (0 until 3000).fold(ByteArray(0)) { all, i -> all + byteArrayOf(30) + ByteArray(30) { (i * 7 + it).toByte() } }

    /**
     * A router that loses the first [count] packets big enough to be a part (after reassembly), as a link drop would.
     */
    private fun losing(count: Int, lost: MutableList<Int>): (MeshRouter) -> MeshRouter = { router ->
        object : MeshRouter by router {
            override val received: Flow<ReceivedPacket> =
                router.received.filter { packet ->
                    val drop =
                        packet.type == PacketType.NoiseTransport && packet.payload.size > 2_000 && lost.size < count
                    if (drop) lost += packet.payload.size
                    !drop
                }
        }
    }

    /** A router that lets the first [kept] packets big enough to be a part through, then none, in every run. */
    private fun keepingOnly(kept: Int): (MeshRouter) -> MeshRouter {
        var arrived = 0
        return { router ->
            object : MeshRouter by router {
                override val received: Flow<ReceivedPacket> =
                    router.received.filter { packet ->
                        val big = packet.type == PacketType.NoiseTransport && packet.payload.size > 2_000
                        !big || arrived++ < kept
                    }
            }
        }
    }

    /**
     * A router that counts the packets big enough to be a part that it queued on a link (Backpressure is not a send).
     */
    private fun countingParts(sent: MutableList<Int>): (MeshRouter) -> MeshRouter = { router ->
        object : MeshRouter by router {
            override fun sendDirected(
                to: PeerId,
                type: PacketType,
                payload: ByteArray,
                padded: Boolean,
            ): MeshSendResult =
                router.sendDirected(to, type, payload, padded).also {
                    if (payload.size > 2_000 && it is MeshSendResult.Sent) sent += payload.size
                }

            override fun sendDirected(
                to: PeerId,
                type: PacketType,
                payload: ByteArray,
                padded: Boolean,
                via: LinkId?,
            ): MeshSendResult =
                router.sendDirected(to, type, payload, padded, via).also {
                    if (payload.size > 2_000 && it is MeshSendResult.Sent) sent += payload.size
                }
        }
    }

    private suspend fun TestScope.linked(a: SimNode, b: SimNode) {
        awaitUntil("a session both ways", maxMs = 60_000) {
            listOf(a, b).all { it.runtime.diagnostics().sessions.handshakesCompleted > 0 } &&
                a.runtime.nearby.value.isNotEmpty() &&
                b.runtime.nearby.value.isNotEmpty()
        }
        advanceTimeBy(5_000) // past the duplicate-link swap of the first second, so its resends are not counted
    }

    @Test
    fun aSixtySecondNoteArrivesWholeAndOnce() =
        runTest(timeout = 10.minutes) {
            val air = SimAir(backgroundScope, 121) { testScheduler.currentTime }
            val bigSends = mutableListOf<Int>()
            val a =
                SimNode("A", air, this, 121 * 31 + 1, capabilities = voice, wrapRouter = countingParts(bigSends)).also {
                    it.start()
                }
            val b = SimNode("B", air, this, 121 * 31 + 2, capabilities = voice).also { it.start() }
            linked(a, b)

            val id = a.sendVoice(a.chatWith(b), frames)
            awaitUntil("the note is whole at B", maxMs = 10 * 60_000L) { b.mediaState(id) == "COMPLETE" }

            assertContentEquals(frames, b.mediaContent(id))
            val inbox = b.runtime.diagnostics().inbox
            assertEquals(12, inbox.partsStored)
            assertEquals(1, inbox.mediaCompleted)
            assertEquals(0, inbox.mediaBroken)
            awaitUntil("Delivered at A") {
                a.sentStatus()[""] == "DELIVERED" && a.runtime.diagnostics().openDeliveries == 0
            }
            assertEquals(12, bigSends.size, "each part sent once")
        }

    @Test
    fun aLostPartIsSentAgainAloneAndTheNoteCompletesOnce() =
        runTest(timeout = 10.minutes) {
            val air = SimAir(backgroundScope, 122) { testScheduler.currentTime }
            val lost = mutableListOf<Int>()
            val bigSends = mutableListOf<Int>()
            val a =
                SimNode("A", air, this, 122 * 31 + 1, capabilities = voice, wrapRouter = countingParts(bigSends)).also {
                    it.start()
                }
            val b =
                SimNode("B", air, this, 122 * 31 + 2, capabilities = voice, wrapRouter = losing(1, lost)).also {
                    it.start()
                }
            linked(a, b)

            val id = a.sendVoice(a.chatWith(b), frames)
            awaitUntil("the note is whole at B", maxMs = 15 * 60_000L) { b.mediaState(id) == "COMPLETE" }

            assertEquals(1, lost.size, "one part was lost on the way")
            assertContentEquals(frames, b.mediaContent(id))
            val inbox = b.runtime.diagnostics().inbox
            assertEquals(12, inbox.partsStored, "each part stored once")
            assertEquals(1, inbox.mediaCompleted, "made whole once")
            assertEquals(0, inbox.mediaBroken)
            awaitUntil("Delivered at A, every part acked") {
                a.sentStatus()[""] == "DELIVERED" && a.runtime.diagnostics().openDeliveries == 0
            }
            advanceTimeBy(5 * 60_000L)
            assertEquals(1, b.runtime.diagnostics().inbox.mediaCompleted)
            assertEquals(13, bigSends.size, "the twelve parts and the lost one once more, not the whole note")
        }

    @Test
    fun aPeerWithoutVoiceNotesIsNotSentThemUntilItAnnouncesThem() =
        runTest(timeout = 10.minutes) {
            val air = SimAir(backgroundScope, 123) { testScheduler.currentTime }
            val a = SimNode("A", air, this, 123 * 31 + 1, capabilities = voice).also { it.start() }
            val b = SimNode("B", air, this, 123 * 31 + 2, capabilities = noVoice).also { it.start() }
            linked(a, b)

            val id = a.sendVoice(a.chatWith(b), frames.copyOf(31 * 50), durationMs = 1_000)
            advanceTimeBy(2 * 60_000L)
            assertNull(b.mediaState(id), "parked at A")
            assertEquals(0, b.runtime.diagnostics().inbox.partsStored)

            b.kill()
            b.capabilities = voice
            b.start()
            awaitUntil("the note is whole at B after its new session", maxMs = 10 * 60_000L) {
                b.mediaState(id) == "COMPLETE"
            }
            assertContentEquals(frames.copyOf(31 * 50), b.mediaContent(id))
        }

    private val period = VoiceParts.PERIOD_MS

    /** A sends the 60 s note to B, which takes only the first [kept] parts; both wait until nothing more arrives. */
    private suspend fun TestScope.partlyDelivered(
        seed: Long,
        kept: Int,
        bigSends: MutableList<Int> = mutableListOf(),
        wrapMessages: (MessageDao) -> MessageDao = { it },
    ): Triple<SimNode, SimNode, MessageId> {
        val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
        val a =
            SimNode(
                    "A",
                    air,
                    this,
                    seed * 31 + 1,
                    capabilities = voice,
                    wrapRouter = countingParts(bigSends),
                    wrapMessages = wrapMessages,
                )
                .also { it.start() }
        val b =
            SimNode("B", air, this, seed * 31 + 2, capabilities = voice, wrapRouter = keepingOnly(kept)).also {
                it.start()
            }
        linked(a, b)
        val id = a.sendVoice(a.chatWith(b), frames)
        awaitUntil("the note's message at B") { b.mediaState(id) == "RECEIVING" && b.mediaParts(id) == kept.toLong() }
        advanceTimeBy(15 * 60_000L) // the missing parts go again and again, and never arrive
        return Triple(a, b, id)
    }

    private fun SimNode.shiftWall(ms: Long) {
        wallShiftMs += ms
    }

    /**
     * [ms] of wall time pass on [nodes] in steps of 20 h with an expiry check after each, as a phone asleep with the
     * app running sees them: each step is less than a jump ([com.yet1other.bit.messaging.voice.VoiceClock.JUMP_MS]),
     * and the monotonic clock moves only by the checks. 72 h of resends in the simulation take too long to run.
     */
    private fun TestScope.hoursPass(nodes: List<SimNode>, ms: Long) {
        var left = ms
        while (left > 0) {
            val step = minOf(left, 20 * 60 * 60_000L)
            nodes.forEach { it.shiftWall(step) }
            advanceTimeBy(VoiceParts.EXPIRY_CHECK_MS + 1_000)
            left -= step
        }
    }

    @Test
    fun threePartsOfTwelveLeaveTheNoteSentNotDeliveredAndIncompleteAtTheReceiver() =
        runTest(timeout = 10.minutes) {
            val (a, b, id) = partlyDelivered(seed = 131, kept = 3)

            assertEquals("SENT", a.sentStatus()[""], "the message is acked, nine parts are not")
            assertEquals("RECEIVING", b.mediaState(id))
            assertEquals(3, b.mediaParts(id))
            assertEquals(9, a.runtime.diagnostics().openDeliveries)
        }

    @Test
    fun noPartLeavesTheNoteSentAndEmptyAtTheReceiver() =
        runTest(timeout = 10.minutes) {
            val (a, b, id) = partlyDelivered(seed = 132, kept = 0)

            assertEquals("SENT", a.sentStatus()[""])
            assertEquals("RECEIVING", b.mediaState(id))
            assertEquals(0, b.mediaParts(id))
        }

    @Test
    fun after72HoursTheSenderGivesUpAndTheReceiverBreaksTheNote() =
        runTest(timeout = 10.minutes) {
            val bigSends = mutableListOf<Int>()
            val (a, b, id) = partlyDelivered(seed = 133, kept = 3, bigSends = bigSends)

            hoursPass(listOf(a, b), period)

            assertEquals("FAILED", a.sentStatus()[""])
            assertEquals(0, a.runtime.diagnostics().openDeliveries)
            assertEquals("BROKEN", b.mediaState(id))
            assertEquals(0, b.mediaParts(id))
            val sends = bigSends.size
            advanceTimeBy(30 * 60_000L)
            assertEquals(sends, bigSends.size, "no part goes again")
            assertEquals("FAILED", a.sentStatus()[""])
        }

    @Test
    fun aRestartAfterThe72HoursClosesTheNoteOnBothSidesAtOnce() =
        runTest(timeout = 10.minutes) {
            val bigSends = mutableListOf<Int>()
            val (a, b, id) = partlyDelivered(seed = 134, kept = 3, bigSends = bigSends)
            a.kill()
            b.kill()
            a.shiftWall(period)
            b.shiftWall(period)

            a.start()
            b.start()

            assertEquals("FAILED", a.sentStatus()[""], "at the start, before the first timer")
            assertEquals(0, a.runtime.diagnostics().openDeliveries)
            assertEquals("BROKEN", b.mediaState(id))
            val sends = bigSends.size
            advanceTimeBy(30 * 60_000L)
            assertEquals(sends, bigSends.size, "nothing of the note goes after the restart")
        }

    @Test
    fun aRestartBeforeThe72HoursKeepsSendingAndWaiting() =
        runTest(timeout = 10.minutes) {
            val (a, b, id) = partlyDelivered(seed = 135, kept = 3)
            a.kill()
            b.kill()
            a.shiftWall(period - 60 * 60_000L)
            b.shiftWall(period - 60 * 60_000L)

            a.start()
            b.start()
            advanceTimeBy(VoiceParts.EXPIRY_CHECK_MS + 1_000)

            assertEquals("SENT", a.sentStatus()[""])
            assertEquals(9, a.runtime.diagnostics().openDeliveries)
            assertEquals("RECEIVING", b.mediaState(id))
            assertEquals(3, b.mediaParts(id))
        }

    @Test
    fun aNoteTheSenderDeletedOnlyOnItsPhoneStopsThereAndBreaksAtTheReceiverAfter72Hours() =
        runTest(timeout = 10.minutes) {
            val bigSends = mutableListOf<Int>()
            val (a, b, id) = partlyDelivered(seed = 136, kept = 3, bigSends = bigSends)

            a.delete(id, forEveryone = false)
            val sends = bigSends.size
            advanceTimeBy(30 * 60_000L)

            assertEquals(0, a.runtime.diagnostics().openDeliveries)
            assertEquals(sends, bigSends.size, "no part goes after the delete")
            assertEquals("RECEIVING", b.mediaState(id), "the receiver cannot know yet")
            hoursPass(listOf(a, b), period)
            assertEquals("BROKEN", b.mediaState(id))
            assertEquals(0, b.mediaParts(id))
        }

    @Test
    fun aWallClockSetDaysAheadWhileTheAppRunsFailsNoNoteAndBreaksNone() =
        runTest(timeout = 10.minutes) {
            val (a, b, id) = partlyDelivered(seed = 138, kept = 3)

            a.shiftWall(period + 24 * 60 * 60_000L)
            b.shiftWall(period + 24 * 60 * 60_000L)
            advanceTimeBy(3 * VoiceParts.EXPIRY_CHECK_MS)

            assertEquals("SENT", a.sentStatus()[""])
            assertEquals(9, a.runtime.diagnostics().openDeliveries)
            assertEquals("RECEIVING", b.mediaState(id))
            assertEquals(3, b.mediaParts(id))
        }

    /** Voice-note expiry checks to fail, as a full or busy database does. */
    private class ExpiryFailures(var left: Int = 0) {
        fun wrap(dao: MessageDao): MessageDao =
            object : MessageDao by dao {
                override suspend fun expireOwn(nowMs: Long): List<ByteArray> {
                    if (left > 0) {
                        left--
                        error("disk I/O error")
                    }
                    return dao.expireOwn(nowMs)
                }
            }
    }

    @Test
    fun anExpiryCheckTheDatabaseFailsNeitherStopsTheStartNorEndsTheChecks() =
        runTest(timeout = 10.minutes) {
            val failures = ExpiryFailures()
            val (a, b, id) = partlyDelivered(seed = 137, kept = 3, wrapMessages = failures::wrap)
            a.kill()
            b.kill()
            a.shiftWall(period)
            b.shiftWall(period)
            failures.left = 2

            a.start() // the check at the start fails: the runtime still starts (start() checks Foreground)
            b.start()
            assertEquals("SENT", a.sentStatus()[""], "not closed by the failed check")
            advanceTimeBy(VoiceParts.EXPIRY_CHECK_MS + 1_000) // fails again
            assertEquals("SENT", a.sentStatus()[""])

            advanceTimeBy(VoiceParts.EXPIRY_CHECK_MS)
            assertEquals("FAILED", a.sentStatus()[""], "the next check closes it")
            assertEquals(0, a.runtime.diagnostics().openDeliveries)
            assertEquals("BROKEN", b.mediaState(id))
        }
}
