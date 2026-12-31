package com.yet1other.bit.messaging.sim

import com.yet1other.bit.database.message.MessageDao
import com.yet1other.bit.database.message.model.NewMedia
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.NewOwnPhoto
import com.yet1other.bit.database.message.model.NewPart
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.messaging.model.RuntimeMode
import com.yet1other.bit.protocol.PeerCapabilities
import com.yet1other.bit.testing.SimAir
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/**
 * A start while the phone refuses the keys (iOS before the first unlock), then the unlock; and what is sent meanwhile.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LockedStartTest {

    @Test
    fun aRestartWithRefusedKeysRunsNothingAndDeliversAfterTheUnlock() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 7) { testScheduler.currentTime }
            val a = SimNode("A", air, this, 71).also { it.start() }
            val b = SimNode("B", air, this, 72).also { it.start() }
            awaitUntil("a Ready link both ways", maxMs = 60_000) {
                a.runtime.nearby.value.isNotEmpty() && b.runtime.nearby.value.isNotEmpty()
            }
            val self = a.self
            val chat = a.chatWith(b)
            a.kill()
            a.keysRefused = true
            a.start()
            a.runtime.start() // still refused
            runCurrent()
            assertEquals(RuntimeMode.Locked, a.runtime.mode.value)
            assertTrue(a.runtime.nearby.value.isEmpty())

            a.keysRefused = false
            a.runtime.start()
            runCurrent()

            assertEquals(RuntimeMode.Foreground, a.runtime.mode.value)
            assertEquals(self, a.self, "the identity from before, not a new one")
            a.send(chat, "back")
            awaitUntil("delivered after the unlock", maxMs = 120_000) { a.sentStatus()["back"] == "DELIVERED" }
        }

    /** The send began before there was a stack to tell, and its rows are written while the app starts. */
    private fun writtenDuringTheStart(seed: Long, send: suspend SimNode.(chat: Long) -> Unit) =
        runTest(timeout = 5.minutes) {
            val takesPhotos = PeerCapabilities.SUPPORTED
            var write: CompletableDeferred<Unit>? = null
            val held = { dao: MessageDao ->
                object : MessageDao by dao {
                    override suspend fun insertOutgoing(message: NewOutgoing): Long {
                        write?.await()
                        return dao.insertOutgoing(message)
                    }

                    override suspend fun insertOutgoingMedia(
                        message: NewOutgoing,
                        media: NewMedia,
                        parts: List<NewPart>,
                        encodeMessage: (senderSeq: Long) -> ByteArray,
                        encodePart: (NewPart) -> ByteArray,
                    ): Long {
                        write?.await()
                        return dao.insertOutgoingMedia(message, media, parts, encodeMessage, encodePart)
                    }

                    override suspend fun insertOutgoingPhotos(
                        photos: List<NewOwnPhoto>,
                        encodePart: (NewOutgoing, NewPart) -> ByteArray,
                    ) {
                        write?.await()
                        dao.insertOutgoingPhotos(photos, encodePart)
                    }
                }
            }
            val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
            val a =
                SimNode("A", air, this, seed * 31 + 1, capabilities = takesPhotos, wrapMessages = held).also {
                    it.start()
                }
            val b = SimNode("B", air, this, seed * 31 + 2, capabilities = takesPhotos).also { it.start() }
            awaitUntil("a session", maxMs = 60_000) {
                a.runtime.nearby.value.isNotEmpty() && b.runtime.nearby.value.isNotEmpty()
            }
            val chat = a.chatWith(b)
            a.kill()
            a.keysRefused = true
            a.start()
            write = CompletableDeferred()
            backgroundScope.launch { a.send(chat) }
            runCurrent()

            a.keysRefused = false
            a.runtime.start()
            runCurrent()
            assertEquals(RuntimeMode.Starting, a.runtime.mode.value, "it waits for its turn after the send")
            write.complete(Unit)

            awaitUntil("delivered without another start", maxMs = 120_000) {
                a.chatRows(chat).let { rows -> rows.isNotEmpty() && rows.all { it.status == "DELIVERED" } }
            }
        }

    @Test fun aTextWrittenWhileTheAppStartsGoes() = writtenDuringTheStart(155) { send(it, "early") }

    @Test
    fun aVoiceNoteWrittenWhileTheAppStartsGoes() =
        writtenDuringTheStart(156) { sendVoice(it, byteArrayOf(2, 1, 2), durationMs = 20) }

    @Test
    fun anAlbumWrittenWhileTheAppStartsGoes() =
        writtenDuringTheStart(157) { chat ->
            sendPhotos(chat, List(2) { Photo(jpegOf(9_000), 24, 16, "LEHV6nWB2yk8") })
        }
}
