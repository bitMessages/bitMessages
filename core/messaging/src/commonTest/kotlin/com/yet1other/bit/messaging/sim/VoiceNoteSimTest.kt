package com.yet1other.bit.messaging.sim

import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.MeshSendResult
import com.yet1other.bit.mesh.ReceivedPacket
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.protocol.PeerCapabilities
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * A 60 s voice note in parts over the simulated mesh (draft ADR-040 amendment 1): it arrives whole, once, also when a
 * part is lost on the way, and waits at a peer that has not announced voice notes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VoiceNoteSimTest {

    private val voice = PeerCapabilities.SUPPORTED

    /** A build from before voice notes. */
    private val noVoice = PeerCapabilities(PeerCapabilities.SUPPORTED.chatFeatures and PeerCapabilities.VOICE.inv())

    /** 3 000 frames of 30 B: 60 s of ADR-047 Opus, twelve parts. */
    private val frames = (0 until 3000).fold(ByteArray(0)) { all, i -> all + byteArrayOf(30) + ByteArray(30) { (i * 7 + it).toByte() } }

    /** A router that loses the first [count] packets big enough to be a part (after reassembly), as a link drop would. */
    private fun losing(count: Int, lost: MutableList<Int>): (MeshRouter) -> MeshRouter = { router ->
        object : MeshRouter by router {
            override val received: Flow<ReceivedPacket> = router.received.filter { packet ->
                val drop = packet.type == PacketType.NoiseTransport && packet.payload.size > 2_000 && lost.size < count
                if (drop) lost += packet.payload.size
                !drop
            }
        }
    }

    /** A router that counts the packets big enough to be a part that it queued on a link (Backpressure is not a send). */
    private fun countingParts(sent: MutableList<Int>): (MeshRouter) -> MeshRouter = { router ->
        object : MeshRouter by router {
            override fun sendDirected(to: PeerId, type: PacketType, payload: ByteArray, padded: Boolean): MeshSendResult =
                router.sendDirected(to, type, payload, padded).also { if (payload.size > 2_000 && it is MeshSendResult.Sent) sent += payload.size }

            override fun sendDirected(to: PeerId, type: PacketType, payload: ByteArray, padded: Boolean, via: LinkId?): MeshSendResult =
                router.sendDirected(to, type, payload, padded, via).also { if (payload.size > 2_000 && it is MeshSendResult.Sent) sent += payload.size }
        }
    }

    private suspend fun TestScope.linked(a: SimNode, b: SimNode) {
        awaitUntil("a session both ways", maxMs = 60_000) {
            listOf(a, b).all { it.runtime.diagnostics().sessions.handshakesCompleted > 0 } &&
                a.runtime.nearby.value.isNotEmpty() && b.runtime.nearby.value.isNotEmpty()
        }
        advanceTimeBy(5_000) // past the duplicate-link swap of the first second, so its resends are not counted
    }

    @Test
    fun aSixtySecondNoteArrivesWholeAndOnce() = runTest {
        val air = SimAir(backgroundScope, 121) { testScheduler.currentTime }
        val bigSends = mutableListOf<Int>()
        val a = SimNode("A", air, this, 121 * 31 + 1, capabilities = voice, wrapRouter = countingParts(bigSends)).also { it.start() }
        val b = SimNode("B", air, this, 121 * 31 + 2, capabilities = voice).also { it.start() }
        linked(a, b)

        val id = a.sendVoice(a.chatWith(b), frames)
        awaitUntil("the note is whole at B", maxMs = 10 * 60_000L) { b.mediaState(id) == "COMPLETE" }

        assertContentEquals(frames, b.mediaContent(id))
        val inbox = b.runtime.diagnostics().inbox
        assertEquals(12, inbox.partsStored)
        assertEquals(1, inbox.mediaCompleted)
        assertEquals(0, inbox.mediaBroken)
        awaitUntil("Delivered at A") { a.sentStatus()[""] == "DELIVERED" && a.runtime.diagnostics().openDeliveries == 0 }
        assertEquals(12, bigSends.size, "each part sent once")
    }

    @Test
    fun aLostPartIsSentAgainAloneAndTheNoteCompletesOnce() = runTest {
        val air = SimAir(backgroundScope, 122) { testScheduler.currentTime }
        val lost = mutableListOf<Int>()
        val bigSends = mutableListOf<Int>()
        val a = SimNode("A", air, this, 122 * 31 + 1, capabilities = voice, wrapRouter = countingParts(bigSends)).also { it.start() }
        val b = SimNode("B", air, this, 122 * 31 + 2, capabilities = voice, wrapRouter = losing(1, lost)).also { it.start() }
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
    fun aPeerWithoutVoiceNotesIsNotSentThemUntilItAnnouncesThem() = runTest {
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
        awaitUntil("the note is whole at B after its new session", maxMs = 10 * 60_000L) { b.mediaState(id) == "COMPLETE" }
        assertContentEquals(frames.copyOf(31 * 50), b.mediaContent(id))
    }
}
