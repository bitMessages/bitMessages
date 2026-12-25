package com.yet1other.bit.messaging.sim

import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.photo.PhotoLimits
import com.yet1other.bit.protocol.PeerCapabilities
import com.yet1other.bit.testing.Impairment
import com.yet1other.bit.testing.SimAir
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** ADR-049: messages and events go before the parts of an album, so a text never waits for one. */
@OptIn(ExperimentalCoroutinesApi::class)
class TextFirstSimTest {
    private val takesPhotos = PeerCapabilities(PeerCapabilities.SUPPORTED.features or PeerCapabilities.PHOTO)

    private suspend fun TestScope.nodes(seed: Long, relayed: Boolean): Triple<SimAir, SimNode, SimNode> {
        val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
        val all = listOf("A", "B", "R").mapIndexed { n, name -> SimNode(name, air, this, seed * 31 + n, capabilities = takesPhotos) }
        val (a, b, r) = all
        a.start(); b.start()
        awaitUntil("a session", maxMs = 60_000) { a.runtime.nearby.value.isNotEmpty() && b.runtime.nearby.value.isNotEmpty() }
        if (relayed) {
            r.start()
            advanceTimeBy(20_000)
            air.setInRange("A", "B", false)
            advanceTimeBy(20_000)
        }
        return Triple(air, a, b)
    }

    /** [writeMs] for each write of 182 bytes. The first text comes when the album's own messages are out. */
    private suspend fun TestScope.textsWaitOneSecondAtMost(writeMs: Long, relayed: Boolean = false, restart: Boolean = false) {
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

    @Test
    fun aTextAfterAnAlbumWaitsASecondAtMostOnASlowLink() = runTest(timeout = 10.minutes) { textsWaitOneSecondAtMost(writeMs = 60) }

    @Test
    fun theSameOverARelay() = runTest(timeout = 10.minutes) { textsWaitOneSecondAtMost(writeMs = 20, relayed = true) }

    @Test
    fun theSameAfterARestart() = runTest(timeout = 10.minutes) { textsWaitOneSecondAtMost(writeMs = 60, restart = true) }
}
