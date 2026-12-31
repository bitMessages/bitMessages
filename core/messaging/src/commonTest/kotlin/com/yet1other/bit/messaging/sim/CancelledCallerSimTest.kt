package com.yet1other.bit.messaging.sim

import com.yet1other.bit.database.MediaOf
import com.yet1other.bit.database.OwnMessage
import com.yet1other.bit.database.message.MessageDao
import com.yet1other.bit.database.message.model.DeleteResult
import com.yet1other.bit.database.message.model.NewMedia
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.NewPart
import com.yet1other.bit.database.message.model.OwnDelete
import com.yet1other.bit.database.message.model.OwnReactions
import com.yet1other.bit.database.message.model.OwnReactionsResult
import com.yet1other.bit.database.message.model.SentAgain
import com.yet1other.bit.domain.outbox.OutboxTimeLimit
import com.yet1other.bit.messaging.voice.VoiceParts
import com.yet1other.bit.testing.SimAir
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield

/**
 * The screen closes while a send, Send again, a reaction or a delete is writing: the row is stored, so delivery still
 * hears of it in this run, not only after the next start.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CancelledCallerSimTest {

    /**
     * Cancels [caller] right after its next write and suspends, as the return from the database's dispatcher does in
     * the app.
     */
    private class Closing {
        var caller: Job? = null
        var closed = false

        suspend fun afterWrite() {
            val job = caller ?: return
            caller = null
            closed = true
            job.cancel()
            yield()
        }

        fun wrap(dao: MessageDao): MessageDao =
            object : MessageDao by dao {
                override suspend fun insertOutgoing(message: NewOutgoing): Long =
                    dao.insertOutgoing(message).also { afterWrite() }

                override suspend fun insertOutgoingMedia(
                    message: NewOutgoing,
                    media: NewMedia,
                    parts: List<NewPart>,
                    encodeMessage: (senderSeq: Long) -> ByteArray,
                    encodePart: (NewPart) -> ByteArray,
                ): Long =
                    dao.insertOutgoingMedia(message, media, parts, encodeMessage, encodePart).also { afterWrite() }

                override suspend fun sendAgain(
                    chatId: Long,
                    messageId: ByteArray,
                    expiresAtMs: Long,
                    allowed: (sentAtMs: Long) -> Boolean,
                    status: (recipient: ByteArray) -> String,
                    encodeMessage: (OwnMessage, MediaOf) -> ByteArray,
                    encodePart: (NewPart) -> ByteArray,
                ): SentAgain =
                    dao.sendAgain(chatId, messageId, expiresAtMs, allowed, status, encodeMessage, encodePart).also {
                        afterWrite()
                    }

                override suspend fun setOwnReactions(
                    set: OwnReactions,
                    nextVersion: (last: Long?) -> Long,
                    encode: (version: Long) -> ByteArray,
                ): OwnReactionsResult = dao.setOwnReactions(set, nextVersion, encode).also { afterWrite() }

                override suspend fun deleteForEveryone(
                    delete: OwnDelete,
                    encode: (event: ByteArray, targets: List<ByteArray>) -> ByteArray,
                ): DeleteResult = dao.deleteForEveryone(delete, encode).also { afterWrite() }
            }

        /** Runs [call] from a screen that closes during its write. */
        suspend fun TestScope.during(call: suspend () -> Unit) {
            val screen = launch { call() }
            caller = screen
            screen.join()
            assertTrue(closed && screen.isCancelled, "the screen closed during the write")
        }
    }

    private class Two(val a: SimNode, val b: SimNode, val air: SimAir, val chat: Long, val closing: Closing)

    private suspend fun TestScope.two(seed: Long): Two {
        val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
        val closing = Closing()
        val a = SimNode("A", air, this, seed * 31 + 1, wrapMessages = closing::wrap).also { it.start() }
        val b = SimNode("B", air, this, seed * 31 + 2).also { it.start() }
        awaitUntil("a session") { a.runtime.nearby.value.isNotEmpty() && b.runtime.nearby.value.isNotEmpty() }
        advanceTimeBy(5_000)
        return Two(a, b, air, a.chatWith(b), closing)
    }

    private suspend fun TestScope.delivered(p: Two, text: String) =
        p.a.send(p.chat, text).also {
            awaitUntil("$text delivered") { p.a.sentStatus()[text] == "DELIVERED" }
        }

    @Test
    fun aTextStoredAsTheScreenClosesStillGoes() =
        runTest(timeout = 5.minutes) {
            val p = two(901)

            with(p.closing) { during { p.a.runtime.sendText(p.chat, "hello") } }

            awaitUntil("delivered", maxMs = 60_000) { p.a.sentStatus()["hello"] == "DELIVERED" }
            assertEquals(listOf("hello"), p.b.received())
        }

    @Test
    fun aVoiceNoteStoredAsTheScreenClosesStillGoes() =
        runTest(timeout = 5.minutes) {
            val p = two(902)

            val frames = ByteArray(300 * 31) { if (it % 31 == 0) 30 else it.toByte() }

            with(p.closing) { during { p.a.sendVoice(p.chat, frames) } }

            awaitUntil("delivered", maxMs = 60_000) { p.a.sentStatus()[""] == "DELIVERED" }
        }

    @Test
    fun sendAgainAsTheScreenClosesStillSends() =
        runTest(timeout = 10.minutes) {
            val p = two(903)
            p.air.setInRange("A", "B", false)
            advanceTimeBy(60_000)
            val id = p.a.send(p.chat, "hello")
            // The time limit passes in steps that are no clock jump, with a check after each.
            repeat(4) {
                p.a.wallShiftMs += OutboxTimeLimit.inWholeMilliseconds / 4
                p.b.wallShiftMs += OutboxTimeLimit.inWholeMilliseconds / 4
                advanceTimeBy(VoiceParts.EXPIRY_CHECK_MS + 1_000)
            }
            assertEquals("FAILED", p.a.sentStatus()["hello"])
            p.air.setInRange("A", "B", true)
            awaitUntil("a session") { p.a.runtime.nearby.value.isNotEmpty() }
            advanceTimeBy(60_000)

            with(p.closing) { during { p.a.sendAgain(p.chat, id) } }

            awaitUntil("delivered", maxMs = 60_000) { p.a.sentStatus()["hello"] == "DELIVERED" }
            assertEquals(listOf("hello"), p.b.received())
        }

    @Test
    fun aReactionStoredAsTheScreenClosesStillGoes() =
        runTest(timeout = 5.minutes) {
            val p = two(904)
            val lunch = delivered(p, "lunch at 1?")
            val atB = p.b.chatWith(p.a)

            with(p.closing) { during { p.a.runtime.setReactions(lunch, listOf("🔥")) } }

            awaitUntil("B has the reaction", maxMs = 60_000) { p.b.reactions(atB) == listOf("peer:🔥") }
        }

    @Test
    fun aDeleteForEveryoneStoredAsTheScreenClosesStillGoes() =
        runTest(timeout = 5.minutes) {
            val p = two(905)
            val secret = delivered(p, "wrong chat")

            with(p.closing) { during { p.a.runtime.deleteMessages(listOf(secret), forEveryone = true) } }

            awaitUntil("gone at B", maxMs = 60_000) { "wrong chat" !in p.b.received() }
        }
}
