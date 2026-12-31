package com.yet1other.bit.messaging.sim

import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.messaging.file.model.TransferCounters
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.messaging.model.SendFileResult
import com.yet1other.bit.testing.Impairment
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.BulkSendResult
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.link.LinkPhase
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

/**
 * The bytes of files over the real link layer (ADR-049, amendment 1, part 4). [FileSimTest] has the offers and their
 * answers.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FileTransferSimTest {
    private val megabyte = Random(2).nextBytes(1_048_576)

    /** Counts the Bulk frames a phone put on its links, and can change the n-th. */
    private class Tap(private val real: LinkManager, private val change: (Int, ByteArray) -> ByteArray) :
        LinkManager by real {
        var frames = 0
            private set

        override fun sendBulk(link: LinkId, frame: ByteArray, onWritten: (() -> Unit)?): BulkSendResult =
            real.sendBulk(link, change(frames, frame), onWritten).also { if (it == BulkSendResult.Queued) frames++ }
    }

    private class Pair(val air: SimAir, val a: SimNode, val b: SimNode, val chatA: Long, val chatB: Long)

    /** No phone here is told what to announce: these tests fail when the build stops announcing files. */
    private suspend fun TestScope.linked(
        seed: Long,
        change: (Int, ByteArray) -> ByteArray = { _, frame -> frame },
    ): Pair {
        val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
        val nodeA = SimNode("A", air, this, seed * 31 + 1, movesFiles = true, wrapLinks = { Tap(it, change) })
        val nodeB =
            SimNode("B", air, this, seed * 31 + 2, movesFiles = true, wrapLinks = { Tap(it) { _, frame -> frame } })
        listOf(nodeA, nodeB).forEach { it.start() }
        awaitUntil("a session both ways", maxMs = 60_000) {
            nodeA.runtime.nearby.value.isNotEmpty() && nodeB.runtime.nearby.value.isNotEmpty()
        }
        return Pair(air, nodeA, nodeB, nodeA.chatWith(nodeB), nodeB.chatWith(nodeA))
    }

    private val SimNode.sent
        get() = (links as Tap).frames

    private suspend fun SimNode.sendFile(chat: Long, bytes: ByteArray, name: String = "a.pdf"): MessageId {
        files.contents["/tmp/$name"] = bytes
        return assertIs<SendFileResult.Committed>(runtime.sendFile(chat, "/tmp/$name", name, "")).id
    }

    private suspend fun SimNode.state(id: MessageId) = file(id)?.state

    /** Offered by [from] and asked for by the other. */
    private suspend fun TestScope.wanted(
        from: SimNode,
        chatFrom: Long,
        to: SimNode,
        chatTo: Long,
        bytes: ByteArray,
        name: String = "a.pdf",
    ): MessageId {
        val id = from.sendFile(chatFrom, bytes, name)
        awaitUntil("the offer of $name", stepMs = 20) { to.state(id) == "OFFERED" }
        to.runtime.acceptFile(chatTo, id)
        return id
    }

    private suspend fun TestScope.wanted(p: Pair, bytes: ByteArray = megabyte, name: String = "a.pdf") =
        wanted(p.a, p.chatA, p.b, p.chatB, bytes, name)

    private suspend fun TestScope.some(p: Pair, id: MessageId, chunks: Long) =
        awaitUntil("$chunks chunks", stepMs = 50) { assertNotNull(p.b.file(id)).next_chunk >= chunks }

    private suspend fun TestScope.whole(
        node: SimNode,
        chat: Long,
        id: MessageId,
        bytes: ByteArray,
        from: SimNode,
        maxMs: Long = 30 * 60_000L,
    ) {
        awaitUntil("whole", maxMs = maxMs, stepMs = 100) { node.state(id) == "COMPLETE" }
        assertContentEquals(bytes, node.files.contents[node.runtime.openableFile(chat, id)])
        awaitUntil("the sender knows", maxMs = 60_000) { from.state(id) == "COMPLETE" }
        assertTrue(listOf(node, from).none { id in it.runtime.movingFiles.value })
    }

    private suspend fun TestScope.wholeAtB(
        p: Pair,
        id: MessageId,
        bytes: ByteArray = megabyte,
        maxMs: Long = 30 * 60_000L,
    ) = whole(p.b, p.chatB, id, bytes, p.a, maxMs)

    private fun SimNode.counters() = runtime.diagnostics().files

    private suspend fun TestScope.megabyteTakes(seed: Long, writeMs: Long): Long {
        val p = linked(seed)
        p.air.impairment = Impairment(writeDelayMs = writeMs)
        val id = p.a.sendFile(p.chatA, megabyte)
        awaitUntil("the offer") { p.b.state(id) == "OFFERED" }
        advanceTimeBy(5_000)
        assertEquals(0, p.a.sent, "nothing comes by itself")
        val at = testScheduler.currentTime
        p.b.runtime.acceptFile(p.chatB, id)
        val asked = p.b.file(id)?.event_version
        some(p, id, 16)
        assertTrue(id in p.a.runtime.movingFiles.value && id in p.b.runtime.movingFiles.value)
        some(p, id, 1_000)
        assertEquals(asked, p.b.file(id)?.event_version, "asked once")
        awaitUntil("whole", stepMs = 100) { p.b.state(id) == "COMPLETE" }
        val took = testScheduler.currentTime - at
        println("1 MB at $writeMs ms a write: $took ms")
        wholeAtB(p, id)
        assertEquals(1_024, p.a.sent, "each chunk once")
        for (node in listOf(p.a, p.b)) {
            assertEquals(TransferCounters(), node.counters())
            assertEquals(0, node.runtime.diagnostics().bulkFramesOverCredit)
        }
        return took
    }

    @Test
    fun aMegabyteOverTheUsualLink() =
        runTest(timeout = 10.minutes) {
            // 6 144 writes of up to 182 B are 49 s: the credit never makes the sender wait.
            assertTrue(megabyteTakes(201, writeMs = 8) < 60_000)
        }

    @Test
    fun aMegabyteOverTheSlowLink() =
        runTest(timeout = 10.minutes) {
            assertTrue(megabyteTakes(202, writeMs = 60) < 7 * 60_000)
        }

    @Test
    fun aFileGoesOnAfterTheLinkWasLost() =
        runTest(timeout = 10.minutes) {
            val p = linked(203)
            val id = wanted(p)
            some(p, id, 300)
            p.air.setInRange("A", "B", false)
            awaitUntil("it stands") { listOf(p.a, p.b).none { id in it.runtime.movingFiles.value } }
            advanceTimeBy(3 * 60_000)
            p.air.setInRange("A", "B", true)
            wholeAtB(p, id)
            // Not from the start: at most what was under way when the link went goes again.
            assertTrue(p.a.sent in 1_024..1_024 + 2 * 16, "${p.a.sent}")
            assertEquals(0, p.b.counters().silences)
        }

    @Test
    fun aFileGoesOnAfterARestartOfTheReceiver() =
        runTest(timeout = 10.minutes) {
            val p = linked(204)
            val id = wanted(p)
            some(p, id, 300)
            p.b.kill()
            advanceTimeBy(5_000)
            p.b.start()
            wholeAtB(p, id)
            // And what was not a whole block on the disk of B.
            assertTrue(p.a.sent in 1_024..1_024 + 3 * 16, "${p.a.sent}")
        }

    @Test
    fun aFileGoesOnAfterARestartOfTheSender() =
        runTest(timeout = 10.minutes) {
            val p = linked(205)
            val id = wanted(p)
            some(p, id, 300)
            val before = p.a.sent
            p.a.kill()
            advanceTimeBy(5_000)
            p.a.start()
            wholeAtB(p, id)
            assertTrue(before + p.a.sent in 1_024..1_024 + 3 * 16, "$before + ${p.a.sent}")
        }

    @Test
    fun theReceiverStopsInTheMiddleAndAsksAnew() =
        runTest(timeout = 10.minutes) {
            val p = linked(206)
            val id = wanted(p)
            some(p, id, 200)
            p.b.runtime.cancelFile(p.chatB, id)
            awaitUntil("A stops") { p.a.state(id) == "CANCELLED" }
            val sent = p.a.sent
            advanceTimeBy(60_000)
            assertEquals(sent, p.a.sent)
            assertTrue(p.a.runtime.movingFiles.value.isEmpty() && p.b.runtime.movingFiles.value.isEmpty())

            p.b.runtime.acceptFile(p.chatB, id)
            wholeAtB(p, id)
            assertEquals(1, p.b.files.contents.keys.count { it.startsWith("/files/") })
        }

    @Test
    fun theSenderStopsInTheMiddleAndTheNextFileComes() =
        runTest(timeout = 10.minutes) {
            val p = linked(207)
            val id = wanted(p)
            some(p, id, 200)
            p.a.runtime.cancelFile(p.chatA, id)
            val sent = p.a.sent
            awaitUntil("B hears of it") { p.b.state(id) == "CANCELLED" }
            advanceTimeBy(60_000)
            assertEquals(sent, p.a.sent, "not one more")

            // Its credit was not lost with the first.
            val next = wanted(p, megabyte.copyOf(200_000), "b.pdf")
            wholeAtB(p, next, megabyte.copyOf(200_000), maxMs = 60_000)
            assertEquals(0, p.b.counters().silences)
        }

    @Test
    fun aPhoneThatIsFullGoesOnWhenThereIsRoom() =
        runTest(timeout = 10.minutes) {
            val p = linked(208)
            val id = wanted(p)
            some(p, id, 200)
            p.b.hasRoom = false
            advanceTimeBy(5 * 60_000)
            assertEquals("WANTED" to "WANTED", p.a.state(id) to p.b.state(id))
            assertTrue(p.a.sent < 300, "it stands still: ${p.a.sent}")
            assertTrue(id !in p.b.runtime.movingFiles.value && id !in p.a.runtime.movingFiles.value)
            assertTrue(p.b.counters().notKept in 1..6, "tried from time to time")

            p.b.hasRoom = true
            wholeAtB(p, id, maxMs = 4 * 60_000)
            assertTrue(p.a.sent < 1_024 + 100, "${p.a.sent}")
        }

    /** The second is asked for while the first has no room: it is not held up by it. */
    @Test
    fun aSmallFileComesWhileABigOneHasNoRoom() =
        runTest(timeout = 10.minutes) {
            val p = linked(209)
            val big = wanted(p)
            some(p, big, 100)
            p.b.roomFor = 100_000
            advanceTimeBy(30_000)
            val small = wanted(p, megabyte.copyOf(50_000), "b.pdf")
            wholeAtB(p, small, megabyte.copyOf(50_000), maxMs = 3 * 60_000)
            assertEquals("WANTED", p.b.state(big))
            p.b.roomFor = Long.MAX_VALUE
            wholeAtB(p, big)
        }

    private suspend fun TestScope.messagesGoFirst(seed: Long, writeMs: Long) {
        val p = linked(seed)
        p.air.impairment = Impairment(writeDelayMs = writeMs)
        val id = wanted(p)
        some(p, id, 32)
        var longest = 0L
        for (n in 1..5) {
            val at = testScheduler.currentTime
            p.a.send(p.chatA, "text $n")
            awaitUntil("text $n", maxMs = 60_000, stepMs = 10) { "text $n" in p.b.received() }
            longest = maxOf(longest, testScheduler.currentTime - at)
            advanceTimeBy(1_700L + 130 * n)
        }
        assertTrue(longest <= 1_000, "a text waited $longest ms")
        // The other way too, and an album takes the link from the file.
        val back = testScheduler.currentTime
        p.b.send(p.chatB, "an answer")
        awaitUntil("the answer", maxMs = 60_000, stepMs = 10) { "an answer" in p.a.received() }
        val answer = testScheduler.currentTime - back
        assertTrue(answer <= 1_000, "an answer waited $answer ms")

        val at = testScheduler.currentTime
        val album = p.a.sendPhotos(p.chatA, List(3) { Photo(jpegOf(60_000), 24, 16, "LEHV6nWB2yk8") }, "")
        val before = p.a.sent
        awaitUntil("the album", stepMs = 50) { album.all { p.b.mediaState(it) == "COMPLETE" } }
        println(
            "at $writeMs ms a write: a text $longest ms, an answer $answer ms, an album of 180 KB ${testScheduler.currentTime - at} ms, ${p.a.sent - before} chunks in between",
        )
        assertNotEquals("COMPLETE", p.b.state(id), "the file was still on its way")
        wholeAtB(p, id)
    }

    @Test
    fun messagesAndPhotosGoBeforeAFileOnTheUsualLink() =
        runTest(timeout = 10.minutes) { messagesGoFirst(210, writeMs = 8) }

    @Test
    fun messagesAndPhotosGoBeforeAFileOnTheSlowLink() =
        runTest(timeout = 10.minutes) { messagesGoFirst(211, writeMs = 60) }

    @Test
    fun twoFilesOneWayGoOneAfterTheOther() =
        runTest(timeout = 10.minutes) {
            val p = linked(212)
            // The phones may still close a second link between them.
            advanceTimeBy(5_000)
            val first = wanted(p, megabyte.copyOf(300_000), "a.pdf")
            val second = wanted(p, megabyte.copyOfRange(300_000, 500_001), "b.pdf")
            some(p, first, 100)
            assertEquals(0, p.b.file(second)?.next_chunk)
            assertEquals(setOf(first), p.b.runtime.movingFiles.value)
            awaitUntil("the first", stepMs = 50) { p.b.state(first) == "COMPLETE" }
            assertNotEquals("COMPLETE", p.b.state(second))
            wholeAtB(p, first, megabyte.copyOf(300_000))
            wholeAtB(p, second, megabyte.copyOfRange(300_000, 500_001))
            assertEquals(293 + 196, p.a.sent, "each chunk once")
        }

    @Test
    fun smallFilesInARowKeepTheirOwnBytes() =
        runTest(timeout = 10.minutes) {
            val p = linked(219)
            val files = List(4) { megabyte.copyOfRange(it * 5_000, it * 5_000 + 4_999 + it) }
            val ids = files.mapIndexed { i, bytes -> p.a.sendFile(p.chatA, bytes, "$i.pdf") }
            awaitUntil("the offers") { ids.all { p.b.state(it) == "OFFERED" } }
            ids.forEach { p.b.runtime.acceptFile(p.chatB, it) }
            ids.zip(files).forEach { (id, bytes) -> wholeAtB(p, id, bytes, maxMs = 60_000) }
        }

    @Test
    fun aFileEachWayAtOnce() =
        runTest(timeout = 10.minutes) {
            val p = linked(213)
            val there = wanted(p, megabyte.copyOf(300_000), "a.pdf")
            val back = wanted(p.b, p.chatB, p.a, p.chatA, megabyte.copyOf(299_000), "b.pdf")
            some(p, there, 64)
            awaitUntil("both move", maxMs = 10_000) { p.a.runtime.movingFiles.value == setOf(there, back) }
            wholeAtB(p, there, megabyte.copyOf(300_000))
            whole(p.a, p.chatA, back, megabyte.copyOf(299_000), p.b)
        }

    @Test
    fun aWipeOfEitherPhoneEndsIt() =
        runTest(timeout = 10.minutes) {
            for ((seed, wiped) in listOf(214L to "A", 215L to "B")) {
                val p = linked(seed)
                val id = wanted(p)
                some(p, id, 100)
                val node = if (wiped == "A") p.a else p.b
                // As the wipe does: the database refuses, the files go, and then the process ends. No chunk makes the
                // folder anew.
                node.wipeGate.seal()
                node.fileStore.wipe()
                advanceTimeBy(30_000)
                assertEquals(emptySet(), node.files.contents.keys.filter { it.startsWith("/files/") }.toSet())
                node.kill()
                val sent = p.a.sent
                advanceTimeBy(2 * 60_000)
                if (wiped == "B") assertEquals(sent, p.a.sent)
                val left = if (wiped == "A") p.b else p.a
                assertEquals("WANTED", left.state(id), "it waits for its 72 h")
                assertTrue(left.runtime.movingFiles.value.isEmpty())
                left.kill()
            }
        }

    /** A chunk that was changed on the way, or by the sender, is asked for again. */
    @Test
    fun aChunkThatDoesNotOpenIsDroppedAndComesAgain() =
        runTest(timeout = 10.minutes) {
            val p =
                linked(216) { n, frame ->
                    if (n == 100) frame.copyOf().also { it[500] = (it[500] + 1).toByte() } else frame
                }
            val id = wanted(p, megabyte.copyOf(300_000))
            wholeAtB(p, id, megabyte.copyOf(300_000), maxMs = 60_000)
            assertEquals(1, p.b.counters().notOpened)
            assertTrue(p.b.counters().gaps > 0)
            assertEquals(0, p.b.counters().silences, "the gap is seen at the next chunk")
        }

    /** With the air as [Impairment.loss] makes it: chunks, credits, accepts and the messages of an album get lost. */
    private suspend fun TestScope.wholeInSpiteOfLoss(seed: Long, loss: Double, album: Boolean) {
        val p = linked(seed)
        val id = wanted(p)
        some(p, id, 32)
        if (album) {
            p.air.impairment = Impairment(writeDelayMs = 60)
            val photos = p.a.sendPhotos(p.chatA, List(6) { Photo(jpegOf(100_000), 24, 16, "LEHV6nWB2yk8") }, "")
            awaitUntil("the album") { photos.all { p.b.mediaState(it) == "COMPLETE" } }
            assertTrue(p.b.counters().silences >= 4, "the album held it up: ${p.b.counters()}")
        }
        p.air.impairment = Impairment(loss = loss)
        wholeAtB(p, id, maxMs = 60 * 60_000L)
        assertTrue(p.b.counters().gaps > 0, "something was lost")
    }

    /** One frame in 40 is lost. */
    @Test
    fun aFileComesWhenTheAirLosesALittle() =
        runTest(timeout = 10.minutes) { wholeInSpiteOfLoss(220, loss = 0.004, album = false) }

    /** One in 12. */
    @Test
    fun aFileComesWhenTheAirLosesALot() =
        runTest(timeout = 10.minutes) { wholeInSpiteOfLoss(221, loss = 0.014, album = false) }

    /** The sender was only busy at first, and what was granted then must not count against it. */
    @Test
    fun aFileComesAfterAnAlbumAndThenLoss() =
        runTest(timeout = 10.minutes) { wholeInSpiteOfLoss(222, loss = 0.008, album = true) }

    /**
     * The worker is one for all files and lives as long as the app: whatever goes wrong with one chunk must not end it.
     */
    @Test
    fun aChunkThatCannotBeMadeDoesNotEndTheSender() =
        runTest(timeout = 10.minutes) {
            var failures = 0
            val p = linked(223) { n, frame -> if (n == 50 && failures++ < 2) error("no frame") else frame }
            val id = wanted(p, megabyte.copyOf(300_000))
            wholeAtB(p, id, megabyte.copyOf(300_000), maxMs = 2 * 60_000)
            assertEquals(3, failures)
        }

    /** The disk of A lost a part of it: B must not ask for it for 72 h, nor a second file wait behind it. */
    @Test
    fun aFileItsSenderCannotReadAnyMoreEndsForBoth() =
        runTest(timeout = 10.minutes) {
            val p = linked(224)
            val id = p.a.sendFile(p.chatA, megabyte)
            awaitUntil("the offer") { p.b.state(id) == "OFFERED" }
            val path = p.a.files.contents.keys.single { it.startsWith("/files/") }
            val bytes = p.a.files.contents.getValue(path)
            bytes[bytes.size / 2] = (bytes[bytes.size / 2] + 1).toByte()
            val second = p.a.sendFile(p.chatA, megabyte.copyOf(50_000), "b.pdf")
            awaitUntil("the second offer") { p.b.state(second) == "OFFERED" }
            for (file in listOf(id, second)) p.b.runtime.acceptFile(p.chatB, file)

            awaitUntil("the end of it at both", maxMs = 2 * 60_000) {
                p.a.state(id) == "CANCELLED" && p.b.state(id) == "CANCELLED"
            }
            assertEquals(1L to 1L, p.a.file(id)?.withdrawn to p.b.file(id)?.withdrawn, "it cannot be asked for again")
            wholeAtB(p, second, megabyte.copyOf(50_000), maxMs = 60_000)
            awaitUntil("what came is gone") { p.b.files.contents.keys.count { it.startsWith("/files/") } == 1 }
        }

    /**
     * Back in range both connect at once, and for a moment there are two links. The duplicate rule closes one in the
     * step that makes the other Ready, and both phones keep the same one: a chooser of its own is not needed here.
     */
    @Test
    fun withTwoLinksBothSidesUseTheSameOne() =
        runTest(timeout = 10.minutes) {
            var twice = 0
            for (seed in 230L..237L) {
                val p = linked(seed)
                val id = wanted(p, megabyte.copyOf(300_000))
                some(p, id, 50)
                p.air.setInRange("A", "B", false)
                awaitUntil("apart", maxMs = 120_000) { listOf(p.a, p.b).all { it.links.links.value.isEmpty() } }
                p.air.setInRange("A", "B", true)
                repeat(12_000) {
                    advanceTimeBy(5)
                    val (a, b) = listOf(p.a, p.b).map { it.links.state.value.links.values }
                    if (a.size > 1 || b.size > 1) twice++
                    val ready = listOf(a, b).map { links -> links.filter { it.phase == LinkPhase.Ready } }
                    assertTrue(ready.all { it.size <= 1 }, "one Ready link to a neighbor")
                    // One and the same: the central of the one side is the peripheral of the other.
                    if (a.size == 1 && b.size == 1 && ready.all { it.size == 1 })
                        assertNotEquals(a.single().role, b.single().role)
                }
                wholeAtB(p, id, megabyte.copyOf(300_000), maxMs = 60_000)
                assertEquals(0, p.b.counters().silences)
                listOf(p.a, p.b).forEach { it.kill() }
            }
            assertTrue(twice > 0, "there were two links")
        }

    /** What is no chunk of a file on its way here changes nothing and does not eat up the credit. */
    @Test
    fun framesOfNoWantedFileAreDropped() =
        runTest(timeout = 10.minutes) {
            val p =
                linked(217) { n, frame ->
                    when (n) {
                        50 -> byteArrayOf(0x41)
                        90 -> frame.copyOf().also { it[3] = (it[3] + 1).toByte() }
                        else -> frame
                    }
                }
            val id = wanted(p, megabyte.copyOf(300_000))
            wholeAtB(p, id, megabyte.copyOf(300_000), maxMs = 60_000)
            assertEquals(1L to 1L, p.b.counters().let { it.malformed to it.unwanted })
        }

    /** A sender that takes the ask and sends nothing is asked less and less. */
    @Test
    fun aSilentSenderIsAskedAtAGrowingDistance() =
        runTest(timeout = 10.minutes) {
            val p = linked(218) { _, _ -> ByteArray(1) }
            val id = wanted(p)
            advanceTimeBy(60 * 60_000)
            assertEquals("WANTED", p.b.state(id))
            // 10, 20, 40, 80, 160 s, then every 5 minutes.
            assertTrue(p.b.counters().silences in 14..17, "${p.b.counters()}")
            assertEquals(0, p.b.file(id)?.next_chunk)
        }
}
