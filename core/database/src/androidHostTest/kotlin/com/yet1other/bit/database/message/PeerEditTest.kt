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
import com.yet1other.bit.database.message.model.NewPhoto
import com.yet1other.bit.database.message.model.PeerDelete
import com.yet1other.bit.database.message.model.PeerEdit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest

/**
 * ADR-048 §4: a peer's edit is always acked, and changes only a text that peer wrote in its own chat, the newest
 * version last.
 */
class PeerEditTest {
    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
            AppDatabase.Schema.synchronous().create(it)
        }
    private val database = AppDatabase(driver)
    private val peer = ByteArray(8) { 7 }
    private val other = ByteArray(8) { 8 }

    private class Fixture(
        val messages: DefaultMessageDao,
        val chats: DefaultChatDao,
        val chat: Long,
        val otherChat: Long,
    )

    private fun edits(block: suspend Fixture.() -> Unit) = runTest {
        val dispatchers = AppDispatchers(io = StandardTestDispatcher(testScheduler))
        val chats = DefaultChatDao(database, dispatchers)
        Fixture(
                DefaultMessageDao(database, dispatchers),
                chats,
                chats.ensurePrivateChat(peer, 1),
                chats.ensurePrivateChat(other, 1),
            )
            .block()
    }

    private fun id(n: Int) = ByteArray(16) { n.toByte() }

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

    private fun texts() =
        rows(
            "SELECT body || ' ' || coalesce(edited_at, '-') || ' ' || coalesce(edit_version, '-') FROM private_message ORDER BY message_id",
        )

    private suspend fun Fixture.theirs(n: Int) =
        messages.insertIncoming(NewIncoming(id(n), chat, peer, n.toLong(), n.toLong(), n.toLong(), "old", hops = 0)) {
            n.toLong()
        }

    private suspend fun Fixture.edit(
        target: Int,
        version: Long,
        text: String?,
        event: Int = 0x51,
        from: ByteArray = peer,
        caption: String? = text,
    ) =
        messages.applyPeerEdit(PeerEdit(id(event), id(target), from, version, text, receivedAtMs = 100, caption)).also {
            assertTrue(messages.pendingAcks(from).any { it.contentEquals(id(event)) }, "acked in every case")
        }

    @Test
    fun theHighestVersionWinsInWhateverOrder() = edits {
        theirs(1)

        assertTrue(edit(1, version = 5, "second", event = 0x52))
        assertFalse(edit(1, version = 4, "first", event = 0x51), "late")
        assertFalse(edit(1, version = 5, "a copy", event = 0x52))
        assertEquals(listOf<String?>("second 100 5"), texts())

        assertTrue(edit(1, version = 6, "third", event = 0x53))
        assertEquals(listOf<String?>("third 100 6"), texts())
    }

    @Test
    fun nothingElseOfTheMessageOrItsChatChanges() = edits {
        theirs(1)
        theirs(2)
        chats.setArchived(listOf(chat), true)
        fun rest() =
            rows(
                "SELECT sender_seq || ' ' || sent_at || ' ' || sort_key || ' ' || unread || ' ' || status FROM private_message ORDER BY rowid",
            ) + rows("SELECT last_activity || ' ' || archived || ' ' || read_owed FROM chat ORDER BY chat_id")
        val before = rest()

        assertTrue(edit(1, version = 5, "new"))

        assertEquals(before, rest())
    }

    @Test
    fun onlyATextOfThatPeerInItsOwnChatChanges() = edits {
        theirs(1)
        messages.insertOutgoing(NewOutgoing(id(2), chat, peer, "mine", 2, 1_000, MessageStatus.QUEUED))
        messages.insertIncomingMedia(
            NewIncoming(id(3), chat, peer, 3, 3, 3, "", hops = 0),
            NewMedia(
                "audio/opus",
                3,
                parts = 1,
                sha256 = ByteArray(32),
                codec = 2,
                durationMs = 6_000,
                waveform = byteArrayOf(1),
            ),
        ) {
            3
        }
        val before = texts()

        assertFalse(edit(1, version = 5, "forged", from = other), "another peer")
        assertFalse(edit(2, version = 5, "forged"), "this phone's own")
        assertFalse(edit(3, version = 5, "a voice note has no text"))
        assertFalse(edit(9, version = 5, "nothing here"))

        assertEquals(before, texts())
    }

    @Test
    fun anEditDoesNotBringADeletedMessageBack() = edits {
        theirs(1)
        theirs(2)
        messages.deleteOnThisPhone(listOf(id(1)), 50)
        messages.applyPeerDelete(PeerDelete(id(0x60), peer, listOf(id(2)), 50))

        assertFalse(edit(1, version = 5, "new"))
        assertFalse(edit(2, version = 5, "new"))

        assertEquals(emptyList(), texts())
    }

    @Test
    fun aCaptionIsReplacedOrTakenAwayAndATextNeverEmptied() = edits {
        theirs(1)
        val photo = NewMedia("image/jpeg", 1, parts = 1, sha256 = ByteArray(32), photo = NewPhoto(1, 1, "LEHV6n"))
        messages.insertIncomingMedia(NewIncoming(id(2), chat, peer, 2, 2, 2, "caption", hops = 0), photo) { 2 }
        messages.insertIncomingMedia(
            NewIncoming(id(3), chat, peer, 3, 3, 3, "", hops = 0),
            NewMedia("image/jpeg", 1, 1, ByteArray(32)),
        ) {
            3
        }

        assertFalse(edit(1, version = 5, text = null, caption = ""), "a text")
        assertFalse(edit(2, version = 5, text = "too long for a caption", caption = null))
        assertFalse(edit(3, version = 5, "a picture this build does not show"))
        assertEquals(listOf<String?>("old - -", "caption - -", " - -"), texts())

        assertTrue(edit(2, version = 5, "new"))
        assertTrue(edit(2, version = 6, text = null, caption = ""))
        assertFalse(edit(2, version = 5, "late"))
        assertEquals(" 100 6", texts()[1])
    }
}
