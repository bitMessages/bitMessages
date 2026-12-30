package com.yet1other.bit.database.message

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.DefaultChatDao
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.message.model.DeleteResult
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewMedia
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.NewOwnPhoto
import com.yet1other.bit.database.message.model.NewPart
import com.yet1other.bit.database.message.model.NewPhoto
import com.yet1other.bit.database.message.model.OwnDelete
import com.yet1other.bit.database.message.model.OwnEdit
import com.yet1other.bit.database.message.model.OwnEditResult
import com.yet1other.bit.database.message.model.SentAgain
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest

/** ADR-048 §3: when an own text changes only here, when its peer is told, and what closes the event. */
class OwnEditTest {
    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
            AppDatabase.Schema.synchronous().create(it)
        }
    private val database = AppDatabase(driver)
    private val peer = ByteArray(8) { 7 }

    private class Fixture(val messages: DefaultMessageDao, val chat: Long, val otherChat: Long)

    private fun edits(block: suspend Fixture.() -> Unit) = runTest {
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
        rows("SELECT state || ' ' || coalesce(nullif(hex(payload), ''), '-') FROM outbox WHERE message_id = ${hex(n)}")
            .singleOrNull()

    /** Body, edited_at, edit_version and the first byte of edit_event. */
    private fun row(n: Int) =
        rows(
                "SELECT body || ' ' || coalesce(edited_at, '-') || ' ' || coalesce(edit_version, '-') || ' ' || " +
                    "coalesce(nullif(substr(hex(edit_event), 1, 2), ''), '-') FROM private_message WHERE message_id = ${hex(n)}",
            )
            .single()

    private suspend fun Fixture.text(n: Int, expiresAtMs: Long = 1_000) =
        messages.insertOutgoing(NewOutgoing(id(n), chat, peer, "old", n.toLong(), expiresAtMs, MessageStatus.QUEUED))

    private suspend fun Fixture.delivered(n: Int) {
        text(n)
        messages.outgoingForSend(id(n))
        messages.markDelivered(id(n), 5)
    }

    /** The payload is the version, so [entry] shows it. */
    private suspend fun Fixture.edit(
        n: Int,
        event: Int,
        text: String?,
        now: Long = 10,
        inChat: Long = chat,
        oldestMs: Long = 0,
        caption: String? = null,
    ) =
        messages.editOwn(
            OwnEdit(inChat, id(n), text, id(event), now, expiresAtMs = 9_000, caption),
            allowed = { it >= oldestMs },
            nextVersion = { last -> maxOf(now, (last ?: 0) + 1) },
        ) { version, _ ->
            byteArrayOf(version.toByte())
        }

    private fun eventOf(result: OwnEditResult) =
        assertIs<OwnEditResult.Committed>(result).event?.eventId?.first()?.toInt()

    private fun replacedBy(result: OwnEditResult) = assertIs<OwnEditResult.Committed>(result).replaced?.first()?.toInt()

    @Test
    fun aTextNeverReadForASendChangesOnlyHere() = edits {
        text(1)

        assertNull(eventOf(edit(1, event = 0x51, "new")))

        assertEquals("new - 10 -", row(1), "not edited: nobody saw another text")
        assertNull(entry(0x51))
        val sent = assertNotNull(messages.outgoingForSend(id(1)))
        assertEquals("new", sent.body)
        assertNull(messages.markDelivered(id(1), 20))
        assertEquals("new - 10 -", row(1))
    }

    /** The race: the attempt has the old text already, and nothing in the database says so but the read itself. */
    @Test
    fun anEditAfterTheTextWasReadForASendWaitsForItsMessage() = edits {
        text(1)
        assertEquals("old", messages.outgoingForSend(id(1))?.body)

        assertNull(eventOf(edit(1, event = 0x51, "new")))

        assertEquals("new 10 10 51", row(1))
        assertEquals("WAITING 0A", entry(0x51))
        assertNull(messages.eventToSend(id(0x51)))
        assertEquals(
            listOf(1),
            messages.openOutbox().map { it.message_id.first().toInt() },
            "a restart does not send it either",
        )
        assertEquals("new", messages.outgoingForSend(id(1))?.body, "the next attempt has the new text")

        messages.markInFlight(id(1))
        messages.markSent(id(1))
        assertEquals("WAITING 0A", entry(0x51), "the next phone has the message, the peer perhaps not")

        val next = assertNotNull(messages.markDelivered(id(1), 20))
        assertContentEquals(id(0x51), next.eventId)
        assertContentEquals(peer, next.recipient)
        assertEquals("PENDING 0A", entry(0x51))
        assertEquals(listOf(0x51), messages.openOutbox().map { it.message_id.first().toInt() })
        assertNull(messages.markDelivered(id(1), 21), "once")

        assertNull(messages.markDelivered(id(0x51), 30))
        assertEquals("DONE -", entry(0x51))
        assertEquals("new 10 10 -", row(1), "acked")
    }

    /** The ack of the message may never be stored: the mark says as well that the peer has it. */
    @Test
    fun aReadMarkReleasesTheEditOfTheMarkedMessageOnly() = edits {
        for (n in 1..2) {
            text(n)
            messages.outgoingForSend(id(n))
            edit(n, event = 0x50 + n, "new")
        }

        val next = assertNotNull(messages.applyPeerRead(peer, id(2), 6).edit)

        assertContentEquals(id(0x52), next.eventId)
        assertContentEquals(peer, next.recipient)
        assertEquals(
            listOf("WAITING 0A", "PENDING 0A"),
            listOf(entry(0x51), entry(0x52)),
            "the first is not confirmed: the peer may not have it",
        )
        assertNull(messages.applyPeerRead(peer, id(2), 7).edit, "once")
        assertNull(messages.markDelivered(id(2), 8), "nor by its ack")
        assertNotNull(messages.markDelivered(id(1), 8))
    }

    @Test
    fun anEditOfADeliveredOrReadTextGoesAtOnce() = edits {
        delivered(1)
        delivered(2)
        messages.applyPeerRead(peer, id(2), 6)

        assertEquals(0x51, eventOf(edit(1, event = 0x51, "new")))
        assertEquals(0x52, eventOf(edit(2, event = 0x52, "new")))

        assertEquals(listOf("PENDING 0A", "PENDING 0A"), listOf(entry(0x51), entry(0x52)))
    }

    @Test
    fun aNewerEditClosesTheOneBeforeWhereverItIs() = edits {
        delivered(1)
        edit(1, event = 0x51, "two")
        messages.markInFlight(id(0x51))

        // The clock went back: the version still grows.
        val second = edit(1, event = 0x52, "three", now = 3)
        assertEquals(0x51 to 0x52, replacedBy(second) to eventOf(second))
        assertEquals("three 3 11 52", row(1))
        assertEquals(listOf("DONE -", "PENDING 0B"), listOf(entry(0x51), entry(0x52)))
        messages.markDelivered(id(0x51), 8)
        assertEquals("three 3 11 52", row(1), "a late ack of the first is no ack of the second")

        text(2)
        messages.outgoingForSend(id(2))
        edit(2, event = 0x53, "two")
        val waiting = edit(2, event = 0x54, "three")
        assertEquals(0x53 to null, replacedBy(waiting) to eventOf(waiting))
        assertEquals(listOf("DONE -", "WAITING 0B"), listOf(entry(0x53), entry(0x54)))
        assertContentEquals(id(0x54), messages.markDelivered(id(2), 9)?.eventId)
    }

    @Test
    fun theSameTextWritesNothing() = edits {
        delivered(1)
        assertEquals(OwnEditResult.Unchanged, edit(1, event = 0x51, "old"))
        assertEquals("old - - -", row(1))
        assertNull(entry(0x51))
    }

    /**
     * The peer may hold the text of a try before the failure, so Send again and its ack do not make the event
     * superfluous.
     */
    @Test
    fun aFailedTextKeepsItsWaitingEditThroughSendAgain() = edits {
        text(1)
        messages.outgoingForSend(id(1))
        messages.expireOwn(1_000)

        edit(1, event = 0x51, "new")
        assertEquals("WAITING 0A", entry(0x51))
        assertNull(messages.markDelivered(id(1), 1_001), "a late ack leaves it failed")
        assertEquals(emptyList(), messages.expireOwn(1_000_000), "an edit does not expire")

        sendAgain(1)
        assertEquals("new", messages.outgoingForSend(id(1))?.body)
        assertContentEquals(id(0x51), messages.markDelivered(id(1), 2_000)?.eventId)
    }

    @Test
    fun anEditAfterSendAgainKnowsOfTheTryBeforeTheFailure() = edits {
        text(1)
        messages.outgoingForSend(id(1))
        messages.expireOwn(1_000)
        sendAgain(1)

        edit(1, event = 0x51, "new")
        assertEquals("WAITING 0A", entry(0x51))
    }

    @Test
    fun aTextThatFailedWithoutATryChangesOnlyHere() = edits {
        text(1)
        messages.expireOwn(1_000)

        edit(1, event = 0x51, "new")
        assertEquals("new - 10 -", row(1))
        assertNull(entry(0x51))
        sendAgain(1)
        assertEquals("new", messages.outgoingForSend(id(1))?.body)
    }

    private suspend fun Fixture.sendAgain(n: Int) =
        assertIs<SentAgain.Waits>(
            messages.sendAgain(
                chat,
                id(n),
                expiresAtMs = 5_000,
                allowed = { true },
                status = { MessageStatus.QUEUED },
                encodeMessage = { _, _ -> error("no media") },
                encodePart = { error("no media") },
            ),
        )

    /** Every delete goes through these two: of one message, of a selection, and "Clear history". */
    @Test
    fun aDeleteClosesTheEditWaitingOrOnItsWay() = edits {
        for (everyone in listOf(false, true)) {
            val n = if (everyone) 3 else 1
            text(n)
            messages.outgoingForSend(id(n))
            edit(n, event = 0x50 + n, "new")
            delivered(n + 1)
            edit(n + 1, event = 0x51 + n, "new")
            val both = listOf(id(n), id(n + 1))

            val result =
                if (everyone) {
                    messages.deleteForEveryone(OwnDelete(both, 20, 9_000) { id(0x60) }) { _, _ -> byteArrayOf(9) }
                } else {
                    messages.deleteOnThisPhone(both, 20)
                }

            assertEquals(listOf("DONE -", "DONE -"), listOf(entry(0x50 + n), entry(0x51 + n)))
            assertEquals(
                true,
                assertIs<DeleteResult.Committed>(result).cancelled.any { it.contentEquals(id(0x51 + n)) },
                "delivery drops it",
            )
            assertNull(messages.markDelivered(id(n), 30))
        }
    }

    @Test
    fun whatIsNoOwnTextOfThisChatOrTooOldIsRefused() = edits {
        messages.insertIncoming(NewIncoming(id(1), chat, peer, 1, 1, 1, "theirs", hops = 0)) { 1 }
        messages.insertOutgoingMedia(
            NewOutgoing(id(2), chat, peer, "", 2, 1_000, MessageStatus.QUEUED),
            NewMedia(
                "audio/opus",
                3,
                parts = 1,
                sha256 = ByteArray(32),
                codec = 2,
                durationMs = 6_000,
                waveform = byteArrayOf(1),
            ),
            listOf(NewPart(0, id(0x40), byteArrayOf(1, 2, 3))),
            encodeMessage = { byteArrayOf(0x13) },
            encodePart = { it.data },
        )
        delivered(3)
        delivered(4)

        assertEquals(OwnEditResult.NotAllowed, edit(1, event = 0x51, "new"))
        assertEquals(OwnEditResult.NotAllowed, edit(2, event = 0x51, "new"))
        assertEquals(OwnEditResult.NotAllowed, edit(3, event = 0x51, "new", oldestMs = 4))
        assertEquals(OwnEditResult.NoSuchMessage, edit(4, event = 0x51, "new", inChat = otherChat))
        assertEquals(OwnEditResult.NoSuchMessage, edit(9, event = 0x51, "new"))

        assertNull(entry(0x51))
        assertEquals(listOf("theirs - - -", " - - -", "old - - -", "old - - -"), (1..4).map { row(it) })
    }

    private suspend fun Fixture.photo(n: Int) =
        messages.insertOutgoingPhotos(
            listOf(
                NewOwnPhoto(
                    NewOutgoing(id(n), chat, peer, "old", n.toLong(), 1_000, MessageStatus.QUEUED),
                    NewMedia("image/jpeg", 1, parts = 1, sha256 = ByteArray(32), photo = NewPhoto(1, 1, "LEHV6n")),
                    listOf(NewPart(0, id(0x40 + n), byteArrayOf(1))),
                ),
            ),
        ) { _, part ->
            part.data
        }

    @Test
    fun aCaptionChangesAsATextDoesAndCanBeTakenAway() = edits {
        photo(1)
        assertNull(eventOf(edit(1, event = 0x51, text = null, caption = "unsent")))
        assertEquals("unsent - 10 -", row(1))
        assertEquals("unsent", messages.outgoingForSend(id(1))?.body)

        assertNull(eventOf(edit(1, event = 0x52, text = null, caption = "")), "tried once: the peer may have it")
        assertEquals(" 10 11 52", row(1))
        assertEquals("", messages.outgoingForSend(id(1))?.body, "the next try has none")

        assertNull(messages.markDelivered(id(1), 20), "its part is still open")
        assertContentEquals(id(0x52), messages.markDelivered(id(0x41), 21)?.eventId)
    }

    @Test
    fun aCaptionOnlyAPhotoTakesAndATextOnlyATextTakes() = edits {
        photo(1)
        text(2)

        assertEquals(OwnEditResult.Invalid, edit(1, event = 0x51, text = "too long for a caption", caption = null))
        assertEquals(OwnEditResult.Invalid, edit(2, event = 0x51, text = null, caption = ""))

        assertEquals(listOf("old - - -", "old - - -"), listOf(row(1), row(2)))
    }
}
