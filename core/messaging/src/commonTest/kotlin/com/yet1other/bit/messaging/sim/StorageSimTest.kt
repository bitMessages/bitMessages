package com.yet1other.bit.messaging.sim

import com.yet1other.bit.database.storage.model.ContentKind
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.storage.model.FileDownloads
import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.messaging.file.FileDownloadsSetting
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.messaging.model.SendFileResult
import com.yet1other.bit.messaging.voice.VoiceParts
import com.yet1other.bit.testing.SimAir
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

/**
 * "Data and storage" over the simulated mesh (ADR-063): what was removed does not come back, and files that come
 * without a tap.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StorageSimTest {
    private class Two(val air: SimAir, val a: SimNode, val b: SimNode, val chatA: Long, val chatB: Long)

    private suspend fun TestScope.linked(seed: Long, wrapA: (MeshRouter) -> MeshRouter = { it }): Two {
        val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
        val a = SimNode("A", air, this, seed * 31 + 1, wrapRouter = wrapA)
        val b = SimNode("B", air, this, seed * 31 + 2)
        listOf(a, b).forEach { it.start() }
        near(a, b)
        return Two(air, a, b, a.chatWith(b), b.chatWith(a))
    }

    private suspend fun TestScope.near(a: SimNode, b: SimNode) =
        awaitUntil("a session both ways", maxMs = 60_000) { listOf(a, b).all { it.runtime.nearby.value.isNotEmpty() } }

    /** Both apps were closed for [ms]. */
    private fun later(p: Two, ms: Long) =
        listOf(p.a, p.b)
            .onEach { it.kill() }
            .forEach {
                it.wallShiftMs += ms
                it.start()
            }

    private suspend fun SimNode.sendFile(chat: Long): MessageId {
        files.contents["/tmp/a"] = Random(1).nextBytes(20_000)
        return assertIs<SendFileResult.Committed>(runtime.sendFile(chat, "/tmp/a", "a.pdf", "", null)).id
    }

    private suspend fun SimNode.state(id: MessageId) = file(id)?.state

    /** A file of A, once its offer is at B: what became of it there without a tap. */
    private suspend fun TestScope.arrives(p: Two): String? {
        val id = p.a.sendFile(p.chatA)
        awaitUntil("the offer") { p.a.status(id) == "DELIVERED" }
        return p.b.state(id)
    }

    /** B's acks do not reach A: it sends all of the photo once more after B let it go. */
    @Test
    fun aRemovedPhotoIsAckedWhenItComesAgainAndStaysRemoved() =
        runTest(timeout = 10.minutes) {
            var deaf = false
            val session = setOf(PacketType.NoiseHandshake, PacketType.NoiseTransport)
            val p =
                linked(
                    191,
                    wrapA = { router ->
                        object : MeshRouter by router {
                            override val received = router.received.filter { !deaf || it.type !in session }
                        }
                    },
                )
            deaf = true
            val id = p.a.sendPhotos(p.chatA, listOf(Photo(jpegOf(20_000), 24, 16, "LEHV6nWB2yk8")), "the sea").single()
            awaitUntil("whole at B") { p.b.mediaState(id) == "COMPLETE" }
            assertEquals(0, p.a.clear(ContentKind.PHOTO), "A still sends it")
            assertEquals(20_000, p.b.clear(ContentKind.PHOTO))
            val stored = p.b.runtime.diagnostics().inbox.partsStored

            deaf = false
            awaitUntil("Delivered") { p.a.status(id) == "DELIVERED" }
            assertEquals("REMOVED", p.b.mediaState(id))
            assertEquals(0, p.b.mediaParts(id))
            assertEquals(stored, p.b.runtime.diagnostics().inbox.partsStored)
            assertEquals(listOf("the sea"), p.b.texts(p.chatB))
            assertEquals(20_000, p.a.clear(ContentKind.PHOTO))
            assertEquals("DELIVERED", p.a.status(id), "the message is as it was")
        }

    @Test
    fun aRemovedFileThatIsOfferedAgainEndsAtItsSender() =
        runTest(timeout = 10.minutes) {
            val p = linked(192)
            val id = p.a.sendFile(p.chatA)
            awaitUntil("the offer") { p.b.state(id) == "OFFERED" }
            p.b.runtime.acceptFile(p.chatB, id)
            awaitUntil("asked") { id in p.a.transfer.sending }
            // B has it whole and lets it go, and A hears of neither before its offer ends.
            p.air.setInRange("A", "B", false)
            p.a.bring(id, p.b)
            assertEquals(20_000, p.b.clear(ContentKind.FILE))
            assertEquals(0, p.b.files.contents.keys.count { it.startsWith("/files/") })
            later(p, VoiceParts.PERIOD_MS)
            p.b.choose(FileDownloads.Known)
            p.b.send(p.chatB, "hi")
            assertTrue(p.a.sendAgain(p.chatA, id))
            p.air.setInRange("A", "B", true)

            awaitUntil("A knows that it came", maxMs = 5 * 60_000) { p.a.state(id) == "COMPLETE" }
            assertEquals("REMOVED", p.b.state(id))
            assertTrue(p.b.transfer.receiving.isEmpty())
            assertNull(p.b.runtime.openableFile(p.chatB, id))
        }

    @Test
    fun afterATapIsTheDefaultAndAWordNobodyKnowsIsThatToo() =
        runTest(timeout = 10.minutes) {
            val p = linked(193)
            p.b.send(p.chatB, "hi")
            assertEquals("OFFERED", arrives(p))
            p.b.sql("INSERT INTO setting(key, value) VALUES ('${FileDownloadsSetting.KEY}', 'everybody')")
            assertEquals("OFFERED", arrives(p))
            assertEquals(
                FileDownloads.entries,
                FileDownloads.entries.map { FileDownloadsSetting.of(FileDownloadsSetting.valueOf(it)) },
            )
        }

    @Test
    fun filesOfPeopleIWroteToComeByThemselves() =
        runTest(timeout = 10.minutes) {
            val p = linked(194)
            p.b.choose(FileDownloads.Known)
            assertEquals("OFFERED", arrives(p), "a stranger")
            p.b.send(p.chatB, "hi")
            val id = p.a.sendFile(p.chatA)
            awaitUntil("asked for without a tap") { id in p.a.transfer.sending && id in p.b.transfer.receiving }
            p.a.bring(id, p.b)
            assertEquals("COMPLETE", p.b.state(id))
            assertNotNull(p.b.runtime.openableFile(p.chatB, id))
        }

    @Test
    fun onlyVerifiedPeopleWhenThatIsTheChoice() =
        runTest(timeout = 10.minutes) {
            val p = linked(195)
            p.b.choose(FileDownloads.Verified)
            p.b.send(p.chatB, "hi")
            assertEquals("OFFERED", arrives(p), "known, not verified")
            p.b.kill()
            p.b.sql("UPDATE peer SET verified_at = 1")
            p.b.start()
            near(p.a, p.b)
            assertEquals("WANTED", arrives(p))
            assertTrue(p.b.runtime.block(p.a.self))
            val id = p.a.sendFile(p.chatA)
            advanceTimeBy(2 * 60_000L)
            assertNull(p.b.file(id), "nothing of somebody blocked")
        }

    @Test
    fun anOfferFromBeforeTheChoiceWaitsForATap() =
        runTest(timeout = 10.minutes) {
            val p = linked(196)
            p.b.send(p.chatB, "hi")
            val id = p.a.sendFile(p.chatA)
            awaitUntil("the offer") { p.b.state(id) == "OFFERED" }
            p.b.choose(FileDownloads.Known)
            advanceTimeBy(2 * VoiceParts.EXPIRY_CHECK_MS)
            p.b.kill()
            p.b.start()
            near(p.a, p.b)
            advanceTimeBy(2 * VoiceParts.EXPIRY_CHECK_MS)
            assertEquals("OFFERED", p.b.state(id))
            assertEquals("WANTED", arrives(p), "a new one comes")
        }

    @Test
    fun withTooLittleRoomAnOfferWaitsForATap() =
        runTest(timeout = 10.minutes) {
            val p = linked(197)
            p.b.choose(FileDownloads.Known)
            p.b.send(p.chatB, "hi")
            p.b.roomFor = 19_999
            val id = p.a.sendFile(p.chatA)
            awaitUntil("the offer") { p.b.state(id) != null }
            p.b.roomFor = Long.MAX_VALUE
            advanceTimeBy(2 * VoiceParts.EXPIRY_CHECK_MS)
            assertEquals("OFFERED", p.b.state(id), "it is not asked for later either")
        }

    /**
     * Whoever stopped a file does not get it because its sender offers it once more; one that was on its way goes on.
     */
    @Test fun aLaterOfferComesByItselfOnlyWhenTheFileWasComing() = offeredOnceMore(overHereToo = false)

    /** Also when the offer has ended at both. */
    @Test fun aLaterOfferComesByItselfAlsoWhenTheFirstOneIsOverHere() = offeredOnceMore(overHereToo = true)

    private fun offeredOnceMore(overHereToo: Boolean) =
        runTest(timeout = 10.minutes) {
            val p = linked(198)
            p.b.choose(FileDownloads.Known)
            p.b.send(p.chatB, "hi")
            awaitUntil("hi") { p.a.received() == listOf("hi") }
            // The offers take most of the 72 h, and B counts them from there: they end at A first.
            p.air.setInRange("A", "B", false)
            val (stopped, coming) = List(2) { p.a.sendFile(p.chatA) }
            later(p, VoiceParts.PERIOD_MS - 60 * 60_000)
            p.air.setInRange("A", "B", true)
            awaitUntil("both asked for", maxMs = 5 * 60_000) {
                listOf(stopped, coming).all { it in p.a.transfer.sending }
            }
            p.b.runtime.cancelFile(p.chatB, stopped)
            awaitUntil("A knows") { p.a.state(stopped) == "CANCELLED" }
            p.air.setInRange("A", "B", false)
            later(p, 60 * 60_000)
            assertEquals(
                listOf("EXPIRED", "EXPIRED", "CANCELLED", "WANTED"),
                listOf(p.a.state(stopped), p.a.state(coming), p.b.state(stopped), p.b.state(coming)),
            )
            if (overHereToo) {
                later(p, VoiceParts.PERIOD_MS)
                assertEquals(listOf("EXPIRED", "EXPIRED"), listOf(p.b.state(stopped), p.b.state(coming)))
            }
            for (id in listOf(stopped, coming)) assertTrue(p.a.sendAgain(p.chatA, id))
            p.air.setInRange("A", "B", true)

            awaitUntil("offered again", maxMs = 5 * 60_000) {
                listOf(stopped, coming).all { p.b.file(it)?.offer == p.a.file(it)?.offer }
            }
            awaitUntil("Delivered") { listOf(stopped, coming).all { p.a.status(it) == "DELIVERED" } }
            assertEquals("OFFERED" to "WANTED", p.b.state(stopped) to p.b.state(coming))
        }

    @Test
    fun whatIsPassedOnForOthersIsCountedOverTheRunsOfTheMesh() =
        runTest(timeout = 10.minutes) {
            val air = SimAir(backgroundScope, 199) { testScheduler.currentTime }
            air.setInRange("A", "C", false)
            val (a, relay, c) =
                listOf("A", "R", "C").mapIndexed { i, name ->
                    SimNode(name, air, this, 199L * 31 + i).also { it.start() }
                }
            fun counted() = relay.runtime.diagnostics().mesh.run { relayedPackets + relayedBroadcasts }
            suspend fun says(text: String) {
                awaitUntil("in the area", maxMs = 120_000) {
                    a.sendLive(text)
                    advanceTimeBy(2_000)
                    text in c.liveTexts()
                }
                awaitUntil("counted") { counted() == relay.runtime.passedOn.value }
            }
            assertEquals(0, relay.runtime.passedOn.value)
            says("one")
            val first = relay.runtime.passedOn.value
            assertTrue(first > 0)
            relay.runtime.stop()
            assertEquals(first, relay.runtime.passedOn.value)
            relay.runtime.start()
            awaitUntil("the second run") {
                a.sendLive("two")
                advanceTimeBy(2_000)
                "two" in c.liveTexts()
            }
            awaitUntil("both runs") { first + counted() == relay.runtime.passedOn.value && counted() > 0 }
        }
}
