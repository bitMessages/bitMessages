package com.yet1other.bit.messaging.sim

import com.yet1other.bit.database.message.MessageDao
import com.yet1other.bit.domain.outbox.OutboxTimeLimit
import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.ReceivedPacket
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.messaging.MessageId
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

    /** Four parts. */
    private val frames = (0 until 1_000).fold(ByteArray(0)) { all, i -> all + byteArrayOf(30) + ByteArray(30) { (i * 7 + it).toByte() } }

    /** While the peer still waits for the parts: its own 72 h began when the note's message came, here two hours after ours. */
    @Test
    fun aFailedVoiceNoteCompletesThePartsThePeerStillHolds() = runTest {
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
        assertEquals(4, p.b.runtime.diagnostics().inbox.partsStored, "each stored once")
        assertTrue(p.b.runtime.diagnostics().inbox.partsIgnored >= had, "all parts went again, those it held were acked")
    }

    /** A's note of which B holds a part or more, but not all: the rest is lost until [deaf] is off. */
    private suspend fun TestScope.halfArrives(p: Two, deaf: Deaf): MessageId {
        val id = p.a.sendVoice(p.chat, frames, durationMs = 20_000)
        awaitUntil("one part at B", stepMs = 50) { p.b.mediaParts(id) >= 1 }
        deaf.on = true
        advanceTimeBy(60_000)
        assertTrue(p.b.mediaParts(id) in 1..3)
        assertEquals("SENT", p.a.sentStatus()[""])
        return id
    }

    @Test
    fun aVoiceNoteThePeerBrokeForTimeArrivesWholeWhenSentAgain() = runTest {
        val deaf = Deaf(big = true)
        val p = two(307, wrapB = { deaf.wrap(it) })
        val id = halfArrives(p, deaf)
        val theirs = p.b.chatWith(p.a)
        p.b.look(theirs)
        val before = p.b.chatRows(theirs).single()
        limitPasses(p)
        assertEquals(Triple("FAILED", "BROKEN", 0L), Triple(p.a.sentStatus()[""], p.b.mediaState(id), p.b.mediaParts(id)))

        deaf.on = false
        assertTrue(p.a.sendAgain(p.chat, id))
        awaitUntil("Delivered") { p.a.sentStatus()[""] in listOf("DELIVERED", "READ") }

        assertContentEquals(frames, p.b.mediaContent(id))
        val after = p.b.chatRows(theirs).single()
        assertEquals(before.sort_key to before.sent_at, after.sort_key to after.sent_at, "the same row at its place")
        assertEquals(0, p.b.unread(theirs), "not new again")
    }

    /** The peer's wait ended first, and the sender still tries: what it holds as acked is gone there. */
    @Test
    fun aLatePartOfTheOldTryNeitherOpensABrokenNoteNorMakesItDelivered() = runTest {
        val deaf = Deaf(big = true)
        val p = two(308, wrapB = { deaf.wrap(it) })
        val id = halfArrives(p, deaf)
        repeat(4) {
            p.b.wallShiftMs += limit / 4
            advanceTimeBy(VoiceParts.EXPIRY_CHECK_MS + 1_000)
        }
        assertEquals("BROKEN", p.b.mediaState(id))
        p.b.wallShiftMs = 0 // else it refuses A's packets as too old
        deaf.on = false
        awaitUntil("a late part at B") { p.b.runtime.diagnostics().inbox.partsLate > 0 }
        advanceTimeBy(30 * 60_000)

        assertEquals(Triple("SENT", "BROKEN", 0L), Triple(p.a.sentStatus()[""], p.b.mediaState(id), p.b.mediaParts(id)))
        limitPasses(p)
        assertEquals("FAILED", p.a.sentStatus()[""])
        assertTrue(p.a.sendAgain(p.chat, id))
        awaitUntil("Delivered") { p.a.sentStatus()[""] == "DELIVERED" }
        assertContentEquals(frames, p.b.mediaContent(id))
    }

    @Test
    fun aVoiceNoteTheyHeardWithAllAcksLostStaysOneAndHeard() = runTest { wholeButNotAcked(309) }

    @Test
    fun aVoiceNoteTheyHeardWithTheLastAcksLostStaysOneAndHeard() = runTest { wholeButNotAcked(310, someAcks = true) }

    @Test
    fun aVoiceNoteTheyHeardWithAllAcksLostStaysOneAndHeardAfterTheirRestart() = runTest { wholeButNotAcked(311, restart = true) }

    @Test
    fun aVoiceNoteTheyHeardWithTheLastAcksLostStaysOneAndHeardAfterTheirRestart() = runTest {
        wholeButNotAcked(312, someAcks = true, restart = true)
    }

    /** The note is whole and read at B, and A does not know it; [someAcks]: A knows it of the message or some parts. */
    private suspend fun TestScope.wholeButNotAcked(seed: Long, someAcks: Boolean = false, restart: Boolean = false) {
        val deaf = Deaf()
        val p = two(seed, wrapA = deaf::wrap)
        deaf.on = !someAcks
        val id = p.a.sendVoice(p.chat, frames, durationMs = 20_000)
        if (someAcks) {
            awaitUntil("some acks", stepMs = 20) { p.a.runtime.diagnostics().openDeliveries in 1..4 }
            deaf.on = true
        }
        val theirs = p.b.chatWith(p.a)
        awaitUntil("whole at B") { p.b.mediaState(id) == "COMPLETE" }
        assertEquals(1, p.b.unread(theirs))
        p.b.look(theirs)
        val before = p.b.chatRows(theirs).single()
        advanceTimeBy(60_000)
        assertTrue(p.a.runtime.diagnostics().openDeliveries in if (someAcks) 1..4 else 5..5)
        limitPasses(p)
        assertEquals("FAILED", p.a.sentStatus()[""])
        deaf.on = false
        if (restart) {
            p.b.kill()
            p.b.start()
            awaitUntil("a session") { p.b.runtime.nearby.value.isNotEmpty() && p.a.runtime.nearby.value.isNotEmpty() }
            assertEquals("FAILED", p.a.sentStatus()[""], "nothing goes by itself")
        }

        assertTrue(p.a.sendAgain(p.chat, id))
        awaitUntil("Delivered", maxMs = 5 * 60_000) { p.a.sentStatus()[""] in listOf("DELIVERED", "READ") }
        advanceTimeBy(10 * 60_000)

        assertTrue(p.a.sentStatus()[""] in listOf("DELIVERED", "READ"))
        assertEquals(0, p.a.runtime.diagnostics().openDeliveries)
        val after = p.b.chatRows(theirs).single()
        assertEquals(before.toString(), after.toString(), "the same row, whole, at its place")
        assertContentEquals(frames, p.b.mediaContent(id))
        assertEquals(0, p.b.unread(theirs), "not new again")
        val inbox = p.b.runtime.diagnostics().inbox
        assertEquals(if (restart) 0 to 0 else 1 to 1, inbox.messagesReceived.toInt() to inbox.mediaCompleted.toInt())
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
