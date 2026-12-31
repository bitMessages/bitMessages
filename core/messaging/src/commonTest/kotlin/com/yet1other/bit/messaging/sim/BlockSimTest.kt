package com.yet1other.bit.messaging.sim

import com.yet1other.bit.database.message.MessageDao
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.NewOwnPhoto
import com.yet1other.bit.database.message.model.NewPart
import com.yet1other.bit.domain.outbox.OutboxTimeLimit
import com.yet1other.bit.domain.outbox.SendAgainResult
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.messaging.model.DeleteMessagesResult
import com.yet1other.bit.messaging.model.EditTextResult
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.messaging.model.RuntimeMode
import com.yet1other.bit.messaging.model.SendFileResult
import com.yet1other.bit.messaging.model.SendTextResult
import com.yet1other.bit.messaging.model.SendVoiceResult
import com.yet1other.bit.messaging.model.SetReactionsResult
import com.yet1other.bit.messaging.model.VoiceNote
import com.yet1other.bit.messaging.voice.VoiceParts
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.BulkSendResult
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkManager
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** B blocks A (ADR-060), over the real stack on the simulated air. */
@OptIn(ExperimentalCoroutinesApi::class)
class BlockSimTest {
    private class Pair(val air: SimAir, val a: SimNode, val b: SimNode, val chatA: Long, val chatB: Long)

    /** Chunks of files that B gave to a link. */
    private var chunks = 0

    private fun counting(real: LinkManager) =
        object : LinkManager by real {
            override fun sendBulk(link: LinkId, frame: ByteArray, onWritten: (() -> Unit)?): BulkSendResult =
                real.sendBulk(link, frame, onWritten).also { if (it == BulkSendResult.Queued) chunks++ }
        }

    private suspend fun TestScope.linked(seed: Long, wrapMessages: (MessageDao) -> MessageDao = { it }): Pair {
        val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
        val a = SimNode("A", air, this, seed * 31 + 1, movesFiles = true)
        val b =
            SimNode(
                "B",
                air,
                this,
                seed * 31 + 2,
                movesFiles = true,
                wrapMessages = wrapMessages,
                wrapLinks = ::counting,
            )
        listOf(a, b).forEach { it.start() }
        near(a, b)
        return Pair(air, a, b, a.chatWith(b), b.chatWith(a))
    }

    private suspend fun TestScope.near(a: SimNode, b: SimNode) =
        awaitUntil("a session both ways", maxMs = 120_000) {
            a.self in b.runtime.nearby.value && b.self in a.runtime.nearby.value
        }

    private suspend fun Pair.block() = assertTrue(b.runtime.block(a.self))

    private suspend fun Pair.unblock() = assertTrue(b.runtime.unblock(a.self))

    private val SimNode.dropped
        get() = runtime.diagnostics().inbox.payloadsOfBlocked

    private val SimNode.acks
        get() = runtime.diagnostics().inbox.acksSent

    /** A - B - C in a line: B relays. */
    @Test
    fun theBlockedOneSeesSentAndAThirdPhoneStillGetsItsMessages() =
        runTest(timeout = 10.minutes) {
            for (seed in 301L..303L) {
                val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
                air.setInRange("A", "C", false)
                val (a, b, c) =
                    listOf("A", "B", "C").mapIndexed { i, name ->
                        SimNode(name, air, this, seed * 31 + i).also { it.start() }
                    }
                near(a, b)
                near(b, c)
                val (toB, toC) = a.chatWith(b) to a.chatWith(c)
                a.send(toB, "before")
                awaitUntil("before") { a.sentStatus()["before"] == "DELIVERED" }
                assertTrue(b.runtime.block(a.self))
                val acks = b.acks

                a.send(toB, "to B")
                awaitUntil("as if B were away") { a.sentStatus()["to B"] == "SENT" }
                a.send(toC, "to C")
                awaitUntil("C has it over B, seed $seed") { a.sentStatus()["to C"] == "DELIVERED" }
                c.send(c.chatWith(a), "back")
                awaitUntil("and A the answer") { a.received() == listOf("back") }
                // Between two tries it waits, as every message without an answer does.
                repeat(60) {
                    advanceTimeBy(10_000)
                    assertTrue(a.sentStatus()["to B"] in setOf("SENT", "SENDING", "QUEUED"), "never Delivered")
                }

                assertEquals(listOf("before"), b.received())
                assertEquals(listOf("to C"), c.received())
                assertTrue(b.dropped > 1, "A repeats it")
                assertEquals(acks, b.acks)
                assertTrue(b.self in a.runtime.nearby.value, "the session stays")
                assertFalse(a.self in b.runtime.nearby.value)
                assertTrue(c.self in b.runtime.nearby.value)

                assertTrue(b.runtime.unblock(a.self))
                awaitUntil("what A repeats comes") { a.sentStatus()["to B"] == "DELIVERED" }
                advanceTimeBy(10 * 60_000)
                assertEquals(listOf("before", "to B"), b.received(), "once")
                assertTrue(a.self in b.runtime.nearby.value)
                listOf(a, b, c).forEach { it.kill() }
            }
        }

    /** Somebody only read in the Live area has no row; they come near during the block. */
    @Test
    fun somebodyBlockedWhoComesNearGetsNoRowBeforeTheUnblock() =
        runTest(timeout = 10.minutes) {
            val air = SimAir(backgroundScope, 318) { testScheduler.currentTime }
            air.setInRange("A", "B", false)
            val a = SimNode("A", air, this, 318 * 31 + 1).also { it.start() }
            val b = SimNode("B", air, this, 318 * 31 + 2).also { it.start() }
            runCurrent()
            assertTrue(b.runtime.block(a.self))
            air.setInRange("A", "B", true)
            awaitUntil("a session", maxMs = 120_000) { b.self in a.runtime.nearby.value }
            a.send(a.chatWith(b), "hi")
            advanceTimeBy(60_000)
            suspend fun rows() = b.listed()
            assertEquals(0 to 0, rows())

            assertTrue(b.runtime.unblock(a.self))
            assertEquals(1 to 1, rows(), "the session is still the same one")
            awaitUntil("what A repeats") { b.received() == listOf("hi") }
            assertEquals(1 to 1, rows())
        }

    @Test
    fun whatTheirPhoneNoLongerRepeatsIsGone() =
        runTest(timeout = 10.minutes) {
            val p = linked(310)
            p.block()
            p.a.send(p.chatA, "too late")
            awaitUntil("sent") { p.a.sentStatus()["too late"] == "SENT" }
            // In steps that are no clock jump, with a check of the time limit after each.
            repeat(4) {
                listOf(p.a, p.b).forEach { it.wallShiftMs += OutboxTimeLimit.inWholeMilliseconds / 4 }
                advanceTimeBy(VoiceParts.EXPIRY_CHECK_MS + 1_000)
            }
            awaitUntil("over", maxMs = 10_000) { p.a.sentStatus()["too late"] == "FAILED" }

            p.unblock()
            advanceTimeBy(10 * 60_000)
            assertEquals(emptyList(), p.b.received())
            p.a.send(p.chatA, "new")
            awaitUntil("the next one comes") { p.b.received() == listOf("new") }
        }

    @Test
    fun nothingGoesToTheBlockedOneNorLater() =
        runTest(timeout = 10.minutes) {
            val p = linked(311)
            val hers = p.a.send(p.chatA, "hers")
            val mine = p.b.send(p.chatB, "mine")
            awaitUntil("both") { p.a.sentStatus()["hers"] == "DELIVERED" && p.b.sentStatus()["mine"] == "DELIVERED" }
            p.air.setInRange("A", "B", false)
            awaitUntil("apart", maxMs = 10 * 60_000) {
                p.b.runtime.nearby.value.isEmpty() && p.a.runtime.nearby.value.isEmpty()
            }
            p.b.send(p.chatB, "waits")
            val voice = p.b.sendVoice(p.chatB, ByteArray(200) { if (it % 2 == 0) 1 else 5 }, durationMs = 2_000)
            p.b.react(hers, "👍")
            p.b.edit(p.chatB, mine, "mine, edited")
            p.b.look(p.chatB)
            assertNotNull(p.b.owedRead(p.a))

            p.block()

            assertEquals("FAILED", p.b.sentStatus()["waits"])
            assertEquals("FAILED", p.b.status(voice))
            assertNull(p.b.owedRead(p.a))
            assertEquals(0, p.b.runtime.diagnostics().openDeliveries)
            p.air.setInRange("A", "B", true)
            awaitUntil("a session") { p.b.self in p.a.runtime.nearby.value }
            advanceTimeBy(60_000)
            assertEquals(SendTextResult.Blocked, p.b.runtime.sendText(p.chatB, "no"))
            assertEquals(
                SendVoiceResult.Blocked,
                p.b.runtime.sendVoice(p.chatB, VoiceNote(byteArrayOf(1, 5), 20, listOf(1))),
            )
            p.b.files.contents["/tmp/a.pdf"] = ByteArray(10)
            assertEquals(SendFileResult.Blocked, p.b.runtime.sendFile(p.chatB, "/tmp/a.pdf", "a.pdf"))
            assertEquals(setOf("/tmp/a.pdf"), p.b.files.contents.keys.toSet(), "no copy is left")
            assertEquals(SetReactionsResult.Invalid, p.b.runtime.setReactions(hers, listOf("😮")))
            assertEquals(EditTextResult.NotAllowed, p.b.runtime.editText(p.chatB, mine, "again"))
            assertEquals(DeleteMessagesResult.NotOwn, p.b.runtime.deleteMessages(listOf(mine), forEveryone = true))
            assertEquals(SendAgainResult.NotInOutbox, p.b.runtime.sendAgain(p.chatB, voice))
            p.b.typing(p.chatB, true)
            p.b.look(p.chatB)
            advanceTimeBy(5_000)
            assertEquals(emptySet(), p.a.runtime.typing.value)

            p.unblock()
            advanceTimeBy(10 * 60_000)
            assertEquals(listOf("mine"), p.a.received())
            assertEquals("DELIVERED", p.a.sentStatus()["hers"], "not READ")
            assertEquals(emptyList(), p.a.reactions(p.chatA))
            assertTrue(p.b.sendAgain(p.chatB, voice), "the user may send it again now")
            awaitUntil("it comes") { p.a.mediaState(voice) == "COMPLETE" }
        }

    @Test
    fun nothingTheBlockedOneDoesChangesAnythingHere() =
        runTest(timeout = 10.minutes) {
            val p = linked(312)
            val hers = p.a.send(p.chatA, "hers")
            val mine = p.b.send(p.chatB, "mine")
            awaitUntil("both") { p.a.sentStatus()["hers"] == "DELIVERED" && p.b.sentStatus()["mine"] == "DELIVERED" }
            p.block()
            val rows = p.b.chatRows(p.chatB).size

            p.a.typing(p.chatA, true)
            p.a.look(p.chatA)
            p.a.react(mine, "👍")
            p.a.edit(p.chatA, hers, "changed")
            p.a.sendVoice(p.chatA, ByteArray(200) { if (it % 2 == 0) 1 else 5 }, durationMs = 2_000)
            p.a.files.contents["/tmp/a.pdf"] = ByteArray(10) { 1 }
            assertIs<SendFileResult.Committed>(p.a.runtime.sendFile(p.chatA, "/tmp/a.pdf", "a.pdf"))
            advanceTimeBy(5_000)
            assertEquals(emptySet(), p.b.runtime.typing.value)
            p.a.delete(hers)
            advanceTimeBy(60_000)

            assertEquals(rows, p.b.chatRows(p.chatB).size)
            assertEquals(listOf("hers"), p.b.received())
            assertEquals("DELIVERED", p.b.sentStatus()["mine"], "the read mark is dropped too")
            assertEquals(emptyList(), p.b.reactions(p.chatB))
            assertEquals(0, p.b.owedAcks(p.a))
            assertTrue(p.b.dropped >= 7, "${p.b.dropped}")
        }

    @Test
    fun aFileOnItsWayStopsInBothDirections() =
        runTest(timeout = 10.minutes) {
            val p = linked(313)
            val bytes = ByteArray(1024 * 1024) { (it % 251).toByte() }
            suspend fun offer(from: SimNode, chat: Long): MessageId {
                from.files.contents["/tmp/${from.name}"] = bytes
                return assertIs<SendFileResult.Committed>(from.runtime.sendFile(chat, "/tmp/${from.name}", from.name))
                    .id
            }
            val hers = offer(p.a, p.chatA)
            val mine = offer(p.b, p.chatB)
            awaitUntil("the offers") { p.b.file(hers) != null && p.a.file(mine) != null }
            p.b.runtime.acceptFile(p.chatB, hers)
            p.a.runtime.acceptFile(p.chatA, mine)
            awaitUntil("both move", stepMs = 50) {
                listOf(p.b.file(hers), p.a.file(mine)).all { (it?.next_chunk ?: 0) >= 100 }
            }

            p.block()

            val sent = chunks
            advanceTimeBy(10_000)
            assertEquals(emptySet(), p.b.runtime.movingFiles.value)
            assertEquals(
                listOf<Any?>("CANCELLED", 0L, null),
                p.b.file(hers).let { listOf(it?.state, it?.withdrawn, it?.stored_name) },
            )
            assertEquals("CANCELLED" to 1L, p.b.file(mine).let { it?.state to it?.withdrawn })
            p.b.runtime.acceptFile(p.chatB, hers)
            advanceTimeBy(5 * 60_000)
            assertEquals(sent, chunks, "no chunk goes any more")
            assertEquals("WANTED" to "WANTED", p.a.file(hers)?.state to p.a.file(mine)?.state, "A is told nothing")
            assertEquals("CANCELLED", p.b.file(hers)?.state)

            p.unblock()
            p.b.runtime.acceptFile(p.chatB, hers)
            awaitUntil("whole") { p.b.file(hers)?.state == "COMPLETE" }
            assertContentEquals(bytes, p.b.files.contents[p.b.runtime.openableFile(p.chatB, hers)])
            awaitUntil("A knows") { p.a.file(hers)?.state == "COMPLETE" }
            awaitUntil("and that the other is over") { p.a.file(mine)?.state == "CANCELLED" }
        }

    @Test
    fun aBlockCountsForThePacketThatIsBeingHandled() =
        runTest(timeout = 10.minutes) {
            var turn: CompletableDeferred<Unit>? = null
            var waiting = false
            val p =
                linked(314) { real ->
                    object : MessageDao by real {
                        override suspend fun insertIncoming(
                            message: NewIncoming,
                            sortKey: (previousMax: Long?) -> Long,
                        ): Boolean {
                            turn?.let {
                                waiting = true
                                it.await()
                            }
                            return real.insertIncoming(message, sortKey)
                        }
                    }
                }
            val held = CompletableDeferred<Unit>().also { turn = it }
            p.a.send(p.chatA, "just now")
            awaitUntil("past the first check", stepMs = 10) { waiting }

            p.block()
            turn = null
            held.complete(Unit)
            advanceTimeBy(20_000)

            assertEquals(emptyList(), p.b.received())
            assertEquals("SENT", p.a.sentStatus()["just now"])
            assertEquals(0, p.b.owedAcks(p.a))
            assertEquals(0, p.b.runtime.diagnostics().inbox.payloadsNotStored, "a drop, not a refusal of the database")
            p.unblock()
            awaitUntil("repeated") { p.a.sentStatus()["just now"] == "DELIVERED" }
            assertEquals(listOf("just now"), p.b.received())
        }

    /** The start reads the Outbox and a block comes before delivery has what was read. */
    @Test
    fun aBlockDuringTheStartLeavesNothingOpenInDelivery() =
        runTest(timeout = 10.minutes) {
            var turn: CompletableDeferred<Unit>? = null
            val p =
                linked(319) { real ->
                    object : MessageDao by real {
                        override suspend fun openOutbox() = real.openOutbox().also { turn?.await() }
                    }
                }
            p.a.kill()
            advanceTimeBy(120_000)
            p.b.send(p.chatB, "waits")
            p.b.kill()
            val held = CompletableDeferred<Unit>().also { turn = it }
            p.b.start(mode = RuntimeMode.Starting)
            val block = backgroundScope.launch { p.block() }
            runCurrent()

            turn = null
            held.complete(Unit)
            advanceTimeBy(5_000)

            assertTrue(block.isCompleted)
            assertEquals("FAILED", p.b.sentStatus()["waits"])
            assertEquals(0, p.b.runtime.diagnostics().openDeliveries)
        }

    /**
     * The rows of the send are written and delivery does not know them yet; the block and one more send wait for their
     * turn.
     */
    private fun raceOfSendAndBlock(seed: Long, send: suspend SimNode.(chat: Long) -> Unit) =
        runTest(timeout = 10.minutes) {
            var turn: CompletableDeferred<Unit>? = null
            val p =
                linked(seed) { real ->
                    object : MessageDao by real {
                        override suspend fun insertOutgoing(message: NewOutgoing) =
                            real.insertOutgoing(message).also { turn?.await() }

                        override suspend fun insertOutgoingPhotos(
                            photos: List<NewOwnPhoto>,
                            encodePart: (NewOutgoing, NewPart) -> ByteArray,
                        ) {
                            real.insertOutgoingPhotos(photos, encodePart)
                            turn?.await()
                        }
                    }
                }
            val held = CompletableDeferred<Unit>().also { turn = it }
            backgroundScope.launch { p.b.send(p.chatB) }
            runCurrent()
            val block = backgroundScope.launch { p.block() }
            runCurrent()
            assertFalse(block.isCompleted)
            var after: SendTextResult? = null
            backgroundScope.launch { after = p.b.runtime.sendText(p.chatB, "after") }
            runCurrent()

            turn = null
            held.complete(Unit)
            advanceTimeBy(60_000)

            assertTrue(block.isCompleted)
            assertEquals(SendTextResult.Blocked, after)
            assertTrue(p.b.chatRows(p.chatB).let { rows -> rows.isNotEmpty() && rows.all { it.status == "FAILED" } })
            assertEquals(0, p.b.runtime.diagnostics().openDeliveries)
            assertEquals(0, p.a.chatRows(p.chatA).size)
            p.unblock()
            advanceTimeBy(60_000)
            assertEquals(0, p.a.chatRows(p.chatA).size, "nothing starts again by itself")
        }

    @Test fun aBlockThatMeetsATextEndsItAndTheNextOneIsRefused() = raceOfSendAndBlock(320) { send(it, "before") }

    @Test
    fun aBlockThatMeetsAnAlbumEndsIt() =
        raceOfSendAndBlock(321) { chat -> sendPhotos(chat, List(2) { Photo(jpegOf(9_000), 24, 16, "LEHV6nWB2yk8") }) }

    @Test
    fun aBlockOutlivesTheProcessAndCountsForItsFirstPacket() =
        runTest(timeout = 10.minutes) {
            val p = linked(315)
            p.block()
            p.b.kill()
            p.a.send(p.chatA, "while B was off")
            advanceTimeBy(30_000)
            // The rows cannot be read at first: no packet is handled before they are.
            p.b.disk.fails = { "blocked_peer" in it }
            p.b.start(mode = RuntimeMode.Starting)
            advanceTimeBy(20_000)
            assertNull(p.b.runtime.self)
            p.b.disk.works()

            awaitUntil("B runs", maxMs = 120_000) { p.b.runtime.self != null }
            awaitUntil("a session") { p.b.self in p.a.runtime.nearby.value }
            awaitUntil("it came") { p.b.dropped > 0 }
            advanceTimeBy(60_000)
            assertEquals(emptyList(), p.b.received())
            assertTrue(p.a.sentStatus()["while B was off"] != "DELIVERED")
            assertEquals(emptySet(), p.b.runtime.nearby.value)
        }

    @Test
    fun whatIsNotStoredIsNoBlockAndNobodyBlocksThemselves() =
        runTest(timeout = 10.minutes) {
            val p = linked(316)
            assertFalse(p.b.runtime.block(p.b.self))
            p.b.disk.full()
            assertFalse(p.b.runtime.block(p.a.self))
            p.b.disk.works()
            p.a.send(p.chatA, "still here")
            awaitUntil("not blocked") { p.b.received() == listOf("still here") }

            p.block()
            p.b.disk.full()
            assertFalse(p.b.runtime.unblock(p.a.self))
            p.b.disk.works()
            p.a.send(p.chatA, "still not")
            advanceTimeBy(60_000)
            assertEquals(listOf("still here"), p.b.received())
            p.block()
            p.unblock()
            awaitUntil("now") { p.b.received() == listOf("still here", "still not") }
        }

    /** The wiped runtime takes no block any more; the one after the wipe has a database and an owner of its own. */
    @Test
    fun aWipedRuntimeBlocksNobody() =
        runTest(timeout = 10.minutes) {
            val p = linked(317)
            p.b.wipeGate.seal()
            val answers = mutableListOf<Boolean>()
            val job = backgroundScope.launch { answers += p.b.runtime.block(p.a.self) }
            runCurrent()
            assertTrue(job.isCancelled)
            assertFailsWith<CancellationException> { p.b.runtime.unblock(p.a.self) }
            assertEquals(emptyList(), answers)
            assertTrue(p.a.self in p.b.runtime.nearby.value, "nothing is kept of it in memory")
        }
}
