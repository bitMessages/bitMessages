package com.yet1other.bit.database.message

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.DefaultChatDao
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewMedia
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.NewPart
import com.yet1other.bit.database.message.model.OwnDelete
import com.yet1other.bit.database.message.model.OwnReactions
import com.yet1other.bit.database.message.model.SentAgain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest

/** The time limit of own messages, Send again and the rows of the Outbox tab. */
class OutboxDaoTest {
    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
            AppDatabase.Schema.synchronous().create(it)
        }
    private val database = AppDatabase(driver)
    private val peer = ByteArray(8) { 7 }

    private class Fixture(val messages: DefaultMessageDao, val chat: Long, val otherChat: Long)

    private fun outbox(block: suspend Fixture.() -> Unit) = runTest {
        val dispatchers = AppDispatchers(io = StandardTestDispatcher(testScheduler))
        val chats = DefaultChatDao(database, dispatchers)
        Fixture(
                DefaultMessageDao(database, dispatchers),
                chats.ensurePrivateChat(peer, 1),
                chats.ensurePrivateChat(ByteArray(8) { 8 }, 1),
            )
            .block()
    }

    private fun id(n: Int) = ByteArray(16) { n.toByte() }

    private fun hex(n: Int) = "X'" + n.toString(16).padStart(2, '0').repeat(16) + "'"

    private fun rows(sql: String): List<String?> =
        driver
            .executeQuery(
                null,
                sql,
                { cursor ->
                    QueryResult.Value(buildList { while (cursor.next().value) add(cursor.getString(0)) })
                },
                0,
            )
            .value

    private fun entry(n: Int) =
        rows(
                "SELECT state || ' ' || attempts || ' ' || expires_at || ' ' || CASE WHEN payload IS NULL THEN '-' ELSE hex(payload) END FROM outbox WHERE message_id = ${hex(n)}",
            )
            .single()

    private suspend fun Fixture.text(
        n: Int,
        status: String = MessageStatus.QUEUED,
        expiresAtMs: Long = 1_000,
        sentAtMs: Long = n.toLong(),
    ) = messages.insertOutgoing(NewOutgoing(id(n), chat, peer, "text $n", sentAtMs, expiresAtMs, status))

    /** Message [n] with the parts 0x40 and 0x41. */
    private suspend fun Fixture.voice(n: Int, expiresAtMs: Long = 1_000) =
        messages.insertOutgoingMedia(
            NewOutgoing(id(n), chat, peer, "", n.toLong(), expiresAtMs, MessageStatus.QUEUED),
            NewMedia(
                "audio/opus",
                6,
                parts = 2,
                sha256 = ByteArray(32),
                codec = 2,
                durationMs = 6_000,
                waveform = byteArrayOf(1),
            ),
            listOf(NewPart(0, id(0x40), byteArrayOf(1, 2, 3)), NewPart(1, id(0x41), byteArrayOf(4, 5, 6))),
            encodeMessage = { byteArrayOf(0x13) },
            encodePart = { it.data },
        )

    private suspend fun Fixture.tryAgain(n: Int, inChat: Long = chat, oldestMs: Long = 0) =
        messages.sendAgain(
            inChat,
            id(n),
            expiresAtMs = 5_000,
            allowed = { it >= oldestMs },
            status = { MessageStatus.QUEUED },
            encodeMessage = { message, media -> byteArrayOf(0x33, message.sender_seq.toByte(), media.parts.toByte()) },
            encodePart = { byteArrayOf(0x44, it.index.toByte()) + it.data },
        )

    private suspend fun Fixture.again(n: Int, inChat: Long = chat) =
        (tryAgain(n, inChat) as? SentAgain.Waits)?.entries?.map { it.first().toInt() }

    private suspend fun Fixture.status(n: Int) =
        database.messagesOf(chat).single { it.message_id.contentEquals(id(n)) }.status

    private suspend fun Fixture.items() = messages.outboxItems().first().map { it.message_id.first().toInt() }

    @Test
    fun aTextFailsAtItsLimitWhateverItWaitsFor() = outbox {
        for (n in 1..5) text(n)
        messages.markInFlight(id(2))
        messages.markInFlight(id(3))
        messages.markSent(id(3))
        messages.markDelivered(id(4), 20)
        text(6, expiresAtMs = 1_001)

        assertEquals(emptyList(), messages.expireOwn(999))
        assertEquals(listOf(1, 2, 3, 5), messages.expireOwn(1_000).map { it.first().toInt() }.sorted())

        assertEquals(listOf("FAILED", "FAILED", "FAILED", "DELIVERED", "FAILED", "QUEUED"), (1..6).map { status(it) })
        assertEquals(6, database.messagesOf(chat).size, "a message is never deleted by its limit")
        assertEquals("EXPIRED 0 1000 -", entry(1))
        assertEquals(emptyList(), messages.expireOwn(1_000), "once")
    }

    @Test
    fun reactionsAndDeletesDoNotExpire() = outbox {
        text(1)
        text(2)
        messages.setOwnReactions(OwnReactions(id(0x50), id(1), listOf("x"), 1, expiresAtMs = 2), { 1 }) {
            byteArrayOf(1)
        }
        messages.deleteForEveryone(OwnDelete(listOf(id(2)), 1, expiresAtMs = 2) { id(0x51) }) { _, _ -> byteArrayOf(2) }

        assertEquals(emptyList(), messages.expireOwn(500))
        assertEquals(listOf("PENDING 0 2 01", "PENDING 0 2 02"), listOf(entry(0x50), entry(0x51)))
    }

    /**
     * The peer has it, but the message had failed a moment before: it stays so, and Send again still finds an entry.
     */
    @Test
    fun anAckInTheMomentOfTheLimitCountsForTheOneThatCameFirst() = outbox {
        text(1)
        text(2)
        messages.markDelivered(id(1), 999)
        messages.expireOwn(1_000)
        messages.markDelivered(id(2), 1_000)

        assertEquals(listOf("DELIVERED", "FAILED"), listOf(status(1), status(2)))
        assertEquals(listOf(2), again(2))
        messages.markDelivered(id(2), 1_100)
        assertEquals("DELIVERED", status(2))
    }

    @Test
    fun aFailedTextWaitsAgainAsTheSameMessage() = outbox {
        text(1)
        text(2)
        messages.markInFlight(id(1))
        messages.expireOwn(1_000)
        val order = database.messagesOf(chat).map { it.body to it.sort_key }
        assertNull(messages.outgoingForSend(id(1)), "a failed text is not sent by a transmit that was under way")

        assertEquals(listOf(1), again(1))

        assertEquals("PENDING 1 5000 -", entry(1), "it was tried, and stays so")
        assertEquals("QUEUED", status(1))
        assertEquals(order, database.messagesOf(chat).map { it.body to it.sort_key })
        assertEquals(1L to 1L, assertNotNull(messages.outgoingForSend(id(1))).let { it.sender_seq to it.sent_at })
        assertEquals(listOf(1), messages.openOutbox().map { it.message_id.first().toInt() })
        assertEquals("FAILED", status(2))

        assertEquals(listOf(1), again(1), "a second tap finds it waiting")
        assertEquals("PENDING 1 5000 -", entry(1))
        assertEquals(emptyList(), messages.expireOwn(4_999))
        assertEquals(1, messages.expireOwn(5_000).size, "and it fails again")
    }

    @Test
    fun aFailedOneThatIsTooOldStaysFailedAndAWaitingOneHasNoAge() = outbox {
        text(1, sentAtMs = 10)
        voice(2)
        text(3, sentAtMs = 10, expiresAtMs = 9_000)
        messages.expireOwn(1_000)
        val before = listOf(1, 2, 0x40, 0x41).map { entry(it) }

        for (n in listOf(1, 2)) assertEquals(SentAgain.TooOld, tryAgain(n, oldestMs = 11))

        assertEquals(before, listOf(1, 2, 0x40, 0x41).map { entry(it) })
        assertEquals(listOf("FAILED", "FAILED"), listOf(status(1), status(2)))
        assertIs<SentAgain.Waits>(tryAgain(3, oldestMs = 11))
        assertEquals(SentAgain.NotInOutbox, tryAgain(9, oldestMs = 11))
        assertEquals(listOf(1), again(1), "by its own time only")
    }

    @Test
    fun oneThatWaitsKeepsItsLimit() = outbox {
        text(1)
        messages.markInFlight(id(1))
        messages.markSent(id(1))
        assertEquals(listOf(1), again(1))
        assertEquals("IN_FLIGHT 1 1000 -", entry(1))
        assertEquals("SENT", status(1))
    }

    @Test
    fun aFailedVoiceNoteGoesAgainWholeAlsoWhatWasAcked() = outbox {
        voice(1)
        messages.markDelivered(id(1), 20)
        messages.markDelivered(id(0x40), 21)
        messages.expireOwn(1_000)

        assertEquals(listOf(1, 0x40, 0x41), again(1))
        assertEquals("PENDING 0 5000 330102", entry(1))
        assertEquals("PENDING 0 5000 4400010203", entry(0x40))
        assertEquals("PENDING 0 5000 4401040506", entry(0x41))
        messages.markDelivered(id(1), 1_100)
        messages.markDelivered(id(0x41), 1_100)
        assertEquals("QUEUED", status(1), "the old ack of the part counts no more")
        assertEquals(listOf(0x40), again(1), "while it waits, only what is not acked")
        messages.markDelivered(id(0x40), 1_100)
        assertEquals("DELIVERED", status(1))
    }

    @Test
    fun aVoiceNoteNobodyAckedGoesAgainWholeAndNeverAsAText() = outbox {
        voice(1)
        assertNull(messages.outgoingForSend(id(1)))
        messages.expireOwn(1_000)
        assertNull(messages.eventToSend(id(1))?.payload)
        assertNull(messages.outgoingForSend(id(1)))

        assertEquals(listOf(1, 0x40, 0x41), again(1), "the message first")
        assertEquals("PENDING 0 5000 330102", entry(1))
        assertEquals("PENDING 0 5000 4400010203", entry(0x40))
    }

    @Test
    fun nothingElseIsSentAgain() = outbox {
        text(1)
        text(2)
        text(3)
        messages.markDelivered(id(1), 20)
        messages.markDelivered(id(2), 20)
        messages.applyPeerRead(peer, id(2), 30)
        messages.insertIncoming(NewIncoming(id(4), chat, peer, 1, 5, 5, "theirs", 0)) { 5 }
        messages.expireOwn(1_000)
        val before = rows("SELECT hex(message_id) || state || expires_at FROM outbox")

        for (n in listOf(1, 2, 4, 9)) assertNull(again(n), "$n")
        assertNull(again(3, inChat = otherChat))
        messages.deleteOnThisPhone(listOf(id(3)), 1)
        assertNull(again(3), "deleted")
        assertEquals(before, rows("SELECT hex(message_id) || state || expires_at FROM outbox"))
    }

    @Test
    fun theItemsAreTheMessagesWithoutAnEndToEndAckOldestFirst() = outbox {
        text(1, sentAtMs = 50)
        text(2, sentAtMs = 40)
        text(3, sentAtMs = 30)
        voice(4, expiresAtMs = 2_000)
        messages.markDelivered(id(3), 60)
        messages.markDelivered(id(4), 60) // its parts still wait
        messages.setOwnReactions(OwnReactions(id(0x50), id(1), listOf("x"), 1, expiresAtMs = 9_000), { 1 }) {
            byteArrayOf(1)
        }
        messages.insertIncoming(NewIncoming(id(5), otherChat, ByteArray(8) { 8 }, 1, 5, 5, "theirs", 0)) { 5 }

        assertEquals(listOf(4, 2, 1), items())
        messages.expireOwn(1_000)
        val items = messages.outboxItems().first()
        assertEquals(listOf("QUEUED", "FAILED", "FAILED"), items.map { it.status })
        assertEquals(listOf<Long?>(6_000, null, null), items.map { it.duration_ms })
        assertEquals(listOf<Long?>(2_000, 1_000, 1_000), items.map { it.expires_at })

        again(2)
        assertEquals(5_000, messages.outboxItems().first()[1].expires_at)
        messages.markDelivered(id(0x40), 70)
        messages.markDelivered(id(0x41), 70)
        messages.deleteOnThisPhone(listOf(id(1)), 1)
        assertEquals(listOf(2), items())
    }
}
