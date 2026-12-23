package com.yet1other.bit.messaging.sim

import com.yet1other.bit.database.message.MessageDao
import com.yet1other.bit.domain.outbox.OutboxTimeLimit
import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.ReceivedPacket
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.messaging.voice.VoiceParts
import com.yet1other.bit.testing.SimAir
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The time limit of texts and Send again, over the simulated mesh. */
@OptIn(ExperimentalCoroutinesApi::class)
class TimeLimitSimTest {
    private val limit = OutboxTimeLimit.inWholeMilliseconds

    /** Loses what the peer sends in the session, so no end-to-end ack comes; [big]: only packets big enough to be a part. */
    private class Deaf(private val big: Boolean = false) {
        var on = false
        var lost = 0
        fun wrap(router: MeshRouter): MeshRouter = object : MeshRouter by router {
            override val received: Flow<ReceivedPacket> = router.received.filter { packet ->
                val drop = on && packet.type == PacketType.NoiseTransport && (!big || packet.payload.size > 2_000)
                if (drop) lost++
                !drop
            }
        }
    }

    private class Two(val a: SimNode, val b: SimNode, val air: SimAir, val chat: Long)

    private suspend fun TestScope.two(
        seed: Long,
        wrapA: (MeshRouter) -> MeshRouter = { it },
        wrapB: (MeshRouter) -> MeshRouter = { it },
        wrapMessages: (MessageDao) -> MessageDao = { it },
    ): Two {
        val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
        val a = SimNode("A", air, this, seed * 31 + 1, wrapRouter = wrapA, wrapMessages = wrapMessages).also { it.start() }
        val b = SimNode("B", air, this, seed * 31 + 2, wrapRouter = wrapB).also { it.start() }
        awaitUntil("a session") { a.runtime.nearby.value.isNotEmpty() && b.runtime.nearby.value.isNotEmpty() }
        advanceTimeBy(5_000)
        return Two(a, b, air, a.chatWith(b))
    }

    /** The limit passes on both phones in steps that are no clock jump, with a check after each. */
    private fun TestScope.limitPasses(p: Two, minusMs: Long = 0) = repeat(4) {
        p.a.wallShiftMs += (limit - minusMs) / 4
        p.b.wallShiftMs += (limit - minusMs) / 4
        advanceTimeBy(VoiceParts.EXPIRY_CHECK_MS + 1_000)
    }

    @Test
    fun aTextNobodyTookFailsAndGoesAgainAfterARestart() = runTest {
        val p = two(301)
        p.air.setInRange("A", "B", false)
        advanceTimeBy(60_000)
        val id = p.a.send(p.chat, "hello")
        limitPasses(p)
        assertEquals("FAILED", p.a.sentStatus()["hello"])
        assertEquals(0, p.a.runtime.diagnostics().openDeliveries)

        p.a.kill()
        p.a.start()
        p.air.setInRange("A", "B", true)
        awaitUntil("a session") { p.a.runtime.nearby.value.isNotEmpty() }
        advanceTimeBy(60_000)
        assertEquals("FAILED" to emptyList(), p.a.sentStatus()["hello"] to p.b.received(), "nothing goes by itself")

        assertTrue(p.a.sendAgain(p.chat, id))
        awaitUntil("Delivered", maxMs = 5_000) { p.a.sentStatus()["hello"] == "DELIVERED" }
        assertEquals(listOf("hello"), p.b.received())
        assertFalse(p.a.sendAgain(p.chat, id), "it left the Outbox")
    }

    /** Before the runtime of a restart is up, the entry waits in the database. */
    @Test
    fun sendAgainWhileThePeerIsAwayGoesWhenItComesAlsoAfterAKill() = runTest {
        val p = two(302)
        p.air.setInRange("A", "B", false)
        advanceTimeBy(60_000)
        val id = p.a.send(p.chat, "hello")
        limitPasses(p)
        assertTrue(p.a.sendAgain(p.chat, id))
        assertEquals("QUEUED", p.a.sentStatus()["hello"])

        p.a.kill()
        p.a.start()
        p.air.setInRange("A", "B", true)
        awaitUntil("Delivered") { p.a.sentStatus()["hello"] == "DELIVERED" }
        assertEquals(listOf("hello"), p.b.received())
    }

    /** Only the acks were lost: the same message id, so the peer does not get it twice. */
    @Test
    fun aRecipientWhoHadItGetsItOnceHoweverOftenItIsTapped() = runTest {
        val deaf = Deaf()
        val p = two(303, wrapA = deaf::wrap)
        deaf.on = true
        val id = p.a.send(p.chat, "hello")
        advanceTimeBy(10_000)
        assertEquals(listOf("hello"), p.b.received())
        limitPasses(p)
        assertEquals("FAILED", p.a.sentStatus()["hello"])
        assertTrue(deaf.lost > 0)

        deaf.on = false
        val taps = List(2) { backgroundScope.async { p.a.sendAgain(p.chat, id) } }
        awaitUntil("Delivered") { p.a.sentStatus()["hello"] == "DELIVERED" }
        assertEquals(listOf(true, true), taps.map { it.await() })
        advanceTimeBy(5 * 60_000)
        assertEquals(listOf("hello"), p.b.received())
        assertEquals(0, p.a.runtime.diagnostics().openDeliveries)
    }

    /** Set ahead while the app runs it fails nothing; after a restart it counts as time that passed. The retry starts from that clock. */
    @Test
    fun aClockSetAheadThenSendAgain() = runTest {
        val p = two(304)
        p.air.setInRange("A", "B", false)
        advanceTimeBy(60_000)
        val id = p.a.send(p.chat, "hello")
        p.a.wallShiftMs += 10 * limit
        advanceTimeBy(2 * VoiceParts.EXPIRY_CHECK_MS)
        assertEquals("QUEUED", p.a.sentStatus()["hello"])
        p.a.kill()
        p.a.start()
        assertEquals("FAILED", p.a.sentStatus()["hello"])

        assertTrue(p.a.sendAgain(p.chat, id))
        advanceTimeBy(2 * VoiceParts.EXPIRY_CHECK_MS)
        p.a.kill()
        p.a.start()
        assertEquals("QUEUED", p.a.sentStatus()["hello"], "a whole new period")
        p.a.wallShiftMs = 0 // corrected: phones refuse packets of a clock that is days off
        p.air.setInRange("A", "B", true)
        awaitUntil("Delivered") { p.a.sentStatus()["hello"] == "DELIVERED" }
    }

    /** While the peer still waits for the parts: its own 72 h began when the note's message came, here two hours after ours. */
    @Test
    fun aFailedVoiceNoteSendsOnlyThePartsThePeerDoesNotHave() = runTest {
        val frames = (0 until 1_000).fold(ByteArray(0)) { all, i -> all + byteArrayOf(30) + ByteArray(30) { (i * 7 + it).toByte() } }
        val deaf = Deaf(big = true)
        val p = two(305, wrapB = { deaf.wrap(it) })
        val away = 2 * 60 * 60_000L
        p.air.setInRange("A", "B", false)
        advanceTimeBy(60_000)
        val id = p.a.sendVoice(p.chat, frames, durationMs = 20_000)
        for (node in listOf(p.a, p.b)) node.wallShiftMs += away
        p.air.setInRange("A", "B", true)
        awaitUntil("one part at B") { p.b.mediaParts(id) >= 1 }
        deaf.on = true
        advanceTimeBy(60_000)
        val had = p.b.mediaParts(id)
        assertTrue(had in 1..3)
        limitPasses(p, minusMs = away)
        assertEquals("FAILED", p.a.sentStatus()[""])

        deaf.on = false
        deaf.lost = 0
        assertTrue(p.a.sendAgain(p.chat, id))
        awaitUntil("whole at B") { p.b.mediaState(id) == "COMPLETE" }
        assertContentEquals(frames, p.b.mediaContent(id))
        awaitUntil("Delivered") { p.a.sentStatus()[""] == "DELIVERED" }
        assertEquals(4, p.b.runtime.diagnostics().inbox.partsStored)
        assertEquals(0, p.b.runtime.diagnostics().inbox.partsIgnored)
    }

    /** The check has closed the entry and not told delivery yet: that late word must not take out the entry that waits again. */
    @Test
    fun sendAgainInTheMomentOfTheLimitIsNotUndone() = runTest {
        var hold: CompletableDeferred<Unit>? = null
        val closed = CompletableDeferred<Unit>()
        val p = two(306, wrapMessages = { dao ->
            object : MessageDao by dao {
                override suspend fun expireOwn(nowMs: Long): List<ByteArray> = dao.expireOwn(nowMs).also {
                    if (it.isNotEmpty()) { closed.complete(Unit); hold?.await() }
                }
            }
        })
        p.air.setInRange("A", "B", false)
        advanceTimeBy(60_000)
        val id = p.a.send(p.chat, "hello")
        hold = CompletableDeferred()
        limitPasses(p)
        assertTrue(closed.isCompleted)

        val tap = backgroundScope.async { p.a.sendAgain(p.chat, id) }
        runCurrent()
        hold.complete(Unit)
        assertTrue(tap.await())
        runCurrent()
        assertEquals(1, p.a.runtime.diagnostics().openDeliveries)
        p.air.setInRange("A", "B", true)
        awaitUntil("Delivered") { p.a.sentStatus()["hello"] == "DELIVERED" }
    }
}
