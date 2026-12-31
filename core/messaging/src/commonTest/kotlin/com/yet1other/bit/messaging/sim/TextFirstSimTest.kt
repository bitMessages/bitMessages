package com.yet1other.bit.messaging.sim

import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.photo.PhotoLimits
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.messaging.voice.VoiceParts
import com.yet1other.bit.protocol.PeerCapabilities
import com.yet1other.bit.testing.Impairment
import com.yet1other.bit.testing.SimAir
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

/** ADR-049: messages and events go before the parts of an album or a voice note, so a text never waits for one. */
@OptIn(ExperimentalCoroutinesApi::class)
class TextFirstSimTest {
    private val takesPhotos = PeerCapabilities.SUPPORTED

    private suspend fun TestScope.nodes(seed: Long, relayed: Boolean): Triple<SimAir, SimNode, SimNode> {
        val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
        val all =
            listOf("A", "B", "R").mapIndexed { n, name ->
                SimNode(name, air, this, seed * 31 + n, capabilities = takesPhotos)
            }
        val (a, b, r) = all
        a.start()
        b.start()
        awaitUntil("a session", maxMs = 60_000) {
            a.runtime.nearby.value.isNotEmpty() && b.runtime.nearby.value.isNotEmpty()
        }
        if (relayed) {
            r.start()
            advanceTimeBy(20_000)
            air.setInRange("A", "B", false)
            advanceTimeBy(20_000)
        }
        return Triple(air, a, b)
    }

    /** [writeMs] for each write of 182 bytes. The first text comes when the album's own messages are out. */
    private suspend fun TestScope.textsWaitOneSecondAtMost(
        writeMs: Long,
        relayed: Boolean = false,
        restart: Boolean = false,
    ) {
        val (air, a, b) = nodes(151, relayed)
        air.impairment = Impairment(writeDelayMs = writeMs)
        val chat = a.chatWith(b)
        val ids = a.sendPhotos(chat, List(PhotoLimits.MAX_ALBUM) { Photo(jpegOf(100_000), 24, 16, "LEHV6nWB2yk8") }, "")
        advanceTimeBy(2_000)
        if (restart) {
            a.kill()
            a.start()
            awaitUntil("a session again", maxMs = 60_000) { a.runtime.nearby.value.isNotEmpty() }
            advanceTimeBy(1_000)
        }
        for (n in 1..4) {
            val at = testScheduler.currentTime
            a.send(chat, "text $n")
            awaitUntil("text $n", maxMs = 60_000, stepMs = 20) { "text $n" in b.received() }
            val waited = testScheduler.currentTime - at
            assertTrue(waited <= 1_000, "text $n waited $waited ms")
            advanceTimeBy(5_000)
        }
        assertNotEquals("COMPLETE", b.mediaState(ids.last()), "the album was still on its way")
        // Over the relay's limits the rest takes minutes, and PhotoSimTest sees a photo arrive there.
        if (!relayed) awaitUntil("the album") { ids.all { b.mediaState(it) == "COMPLETE" } }
    }

    /** 60 s, 12 parts. */
    private val note = ByteArray(3_000 * 31) { if (it % 31 == 0) 30 else it.toByte() }

    private suspend fun TestScope.aTextGoesFirst(a: SimNode, b: SimNode, chat: Long, notes: List<MessageId>) {
        advanceTimeBy(3_000)
        val at = testScheduler.currentTime
        a.send(chat, "a text")
        awaitUntil("the text", maxMs = 60_000, stepMs = 20) { "a text" in b.received() }
        val waited = testScheduler.currentTime - at
        assertTrue(waited <= 1_000, "it waited $waited ms")
        assertNotEquals("COMPLETE", b.mediaState(notes.last()), "the notes were still on their way")
        awaitUntil("the notes") { notes.all { b.mediaState(it) == "COMPLETE" } }
    }

    /** Five notes: were their parts taken for messages, they would fill the window to the peer. */
    @Test
    fun aTextGoesBeforeThePartsOfVoiceNotes() =
        runTest(timeout = 10.minutes) {
            val (air, a, b) = nodes(159, relayed = false)
            air.impairment = Impairment(writeDelayMs = 60)
            val chat = a.chatWith(b)
            aTextGoesFirst(a, b, chat, List(5) { a.sendVoice(chat, note) })
        }

    @Test
    fun aTextGoesBeforeThePartsOfNotesSentAgain() =
        runTest(timeout = 10.minutes) {
            val (air, a, b) = nodes(160, relayed = false)
            val chat = a.chatWith(b)
            air.setInRange("A", "B", false)
            advanceTimeBy(60_000)
            val notes = List(5) { a.sendVoice(chat, note) }
            repeat(4) {
                listOf(a, b).forEach { it.wallShiftMs += VoiceParts.PERIOD_MS / 4 }
                advanceTimeBy(VoiceParts.EXPIRY_CHECK_MS + 1_000)
            }
            notes.forEach { assertEquals("FAILED", a.status(it)) }
            air.setInRange("A", "B", true)
            awaitUntil("a session again") { a.runtime.nearby.value.isNotEmpty() && b.runtime.nearby.value.isNotEmpty() }
            advanceTimeBy(5_000)
            air.impairment = Impairment(writeDelayMs = 60)

            notes.forEach { assertTrue(a.sendAgain(chat, it)) }
            aTextGoesFirst(a, b, chat, notes)
        }

    @Test
    fun aTextAfterAnAlbumWaitsASecondAtMostOnASlowLink() =
        runTest(timeout = 10.minutes) { textsWaitOneSecondAtMost(writeMs = 60) }

    @Test
    fun theSameOverARelay() = runTest(timeout = 10.minutes) { textsWaitOneSecondAtMost(writeMs = 20, relayed = true) }

    @Test
    fun theSameAfterARestart() =
        runTest(timeout = 10.minutes) { textsWaitOneSecondAtMost(writeMs = 60, restart = true) }
}
