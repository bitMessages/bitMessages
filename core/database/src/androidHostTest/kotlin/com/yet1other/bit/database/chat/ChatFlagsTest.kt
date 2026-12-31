package com.yet1other.bit.database.chat

import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.message.DefaultMessageDao
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.PeerReactions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/** C2 pin, archive and mute on the chat row, and the messages that bring an archived chat back. */
class ChatFlagsTest {

    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
            AppDatabase.Schema.synchronous().create(it)
        }
    private val database = AppDatabase(driver)
    private val peer = ByteArray(8) { 7 }
    private val other = ByteArray(8) { 8 }

    private fun TestScope.daos(): Pair<DefaultChatDao, DefaultMessageDao> {
        val dispatchers = AppDispatchers(io = StandardTestDispatcher(testScheduler))
        return DefaultChatDao(database, dispatchers) to DefaultMessageDao(database, dispatchers)
    }

    private fun id(n: Int) = ByteArray(16) { n.toByte() }

    private fun incoming(chat: Long, n: Int) =
        NewIncoming(
            id(n),
            chat,
            peer,
            senderSeq = n.toLong(),
            sentAtMs = 10L + n,
            receivedAtMs = 10L + n,
            body = "in $n",
            hops = 0,
        )

    /** The caller's rule (§6.3) as Inbox gives it; InboxTest tests the rule itself. */
    private suspend fun DefaultMessageDao.insertIncoming(message: NewIncoming) =
        insertIncoming(message) { previous ->
            maxOf(minOf(message.sentAtMs, message.receivedAtMs), previous ?: Long.MIN_VALUE)
        }

    /** (pinned, archived, muted) of one chat. */
    private suspend fun DefaultChatDao.flags(chat: Long): Triple<Boolean, Boolean, Boolean> =
        chatSummaries()
            .first()
            .single { it.chat_id == chat }
            .let { Triple(it.pinned == 1L, it.archived == 1L, it.muted == 1L) }

    /** "pinned,archived,muted" of any chat row, Saved and Live included. */
    private fun rawFlags(kind: String): String =
        driver
            .executeQuery(
                null,
                "SELECT pinned || ',' || archived || ',' || muted FROM chat WHERE kind = '$kind'",
                { cursor ->
                    cursor.next()
                    QueryResult.Value(cursor.getString(0))
                },
                0,
            )
            .value
            .orEmpty()

    @Test
    fun aNewChatHasNoFlagsAndEachOneTurnsOnAndOff() = runTest {
        val (chats, _) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        assertEquals(Triple(false, false, false), chats.flags(chat))

        chats.setPinned(listOf(chat), on = true)
        chats.setMuted(listOf(chat), on = true)
        assertEquals(Triple(true, false, true), chats.flags(chat))

        chats.setPinned(listOf(chat), on = false)
        chats.setMuted(listOf(chat), on = false)
        assertEquals(Triple(false, false, false), chats.flags(chat))
    }

    @Test
    fun severalChatsChangeTogetherAndTheOthersStayAsTheyWere() = runTest {
        val (chats, _) = daos()
        val a = chats.ensurePrivateChat(peer, 1)
        val b = chats.ensurePrivateChat(other, 1)
        val c = chats.ensurePrivateChat(ByteArray(8) { 9 }, 1)

        chats.setMuted(listOf(a, b), on = true)
        chats.setPinned(emptyList(), on = true)

        assertEquals(listOf(true, true, false), listOf(a, b, c).map { chats.flags(it).third })
        assertEquals(listOf(false, false, false), listOf(a, b, c).map { chats.flags(it).first })
    }

    @Test
    fun archivingUnpinsAndAnArchivedChatCannotBePinned() = runTest {
        val (chats, _) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        chats.setPinned(listOf(chat), on = true)

        chats.setArchived(listOf(chat), on = true)
        assertEquals(Triple(false, true, false), chats.flags(chat), "archived and unpinned")

        chats.setPinned(listOf(chat), on = true)
        assertEquals(Triple(false, true, false), chats.flags(chat), "pinning an archived chat does nothing")

        chats.setArchived(listOf(chat), on = false)
        assertEquals(Triple(false, false, false), chats.flags(chat), "unarchiving does not pin it again")
    }

    @Test
    fun aNewMessageFromThePeerBringsAnArchivedChatBack() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        chats.setArchived(listOf(chat), on = true)

        messages.insertIncoming(incoming(chat, 1))

        assertEquals(Triple(false, false, false), chats.flags(chat))
    }

    @Test
    fun aMutedArchivedChatStaysArchivedWhenThePeerWrites() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        chats.setMuted(listOf(chat), on = true)
        chats.setArchived(listOf(chat), on = true)

        messages.insertIncoming(incoming(chat, 1))

        assertEquals(Triple(false, true, true), chats.flags(chat))
    }

    @Test
    fun sendingInAnArchivedChatBringsItBackEvenWhenMuted() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        chats.setMuted(listOf(chat), on = true)
        chats.setArchived(listOf(chat), on = true)

        messages.insertOutgoing(NewOutgoing(id(1), chat, peer, "a", 10, 999, MessageStatus.SENDING))

        assertEquals(Triple(false, false, true), chats.flags(chat))
    }

    @Test
    fun aDuplicateAReactionAReadMarkOrAnAckKeepsAChatArchived() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertIncoming(incoming(chat, 1))
        messages.insertOutgoing(NewOutgoing(id(2), chat, peer, "a", 20, 999, MessageStatus.SENDING))
        chats.setArchived(listOf(chat), on = true)

        messages.insertIncoming(incoming(chat, 1)) // the same message again
        messages.applyPeerReactions(
            PeerReactions(id(30), id(2), peer, version = 1, emoji = listOf("👍"), receivedAtMs = 30),
        )
        messages.markDelivered(id(2), atMs = 31)
        messages.applyPeerRead(peer, id(2), 32)

        assertEquals(Triple(false, true, false), chats.flags(chat))
    }

    @Test
    fun aMessageInAnotherChatLeavesAnArchivedChatAlone() = runTest {
        val (chats, messages) = daos()
        val archived = chats.ensurePrivateChat(peer, 1)
        val open = chats.ensurePrivateChat(other, 1)
        chats.setArchived(listOf(archived), on = true)

        messages.insertIncoming(NewIncoming(id(5), open, other, 1, 5, 5, "hi", 0))
        messages.insertOutgoing(NewOutgoing(id(6), open, other, "a", 6, 999, MessageStatus.SENDING))

        assertEquals(true, chats.flags(archived).second)
    }

    @Test
    fun theSavedAndLiveChatsTakeNoFlags() = runTest {
        val (chats, _) = daos()
        database.savedQueries.insertSavedChat(1)
        database.chatQueries.insertLiveChat(1)
        val saved = database.savedQueries.savedChatId().awaitAsOne()
        val live = saved + 1 // the next row

        chats.setPinned(listOf(saved, live), on = true)
        chats.setArchived(listOf(saved, live), on = true)
        chats.setMuted(listOf(saved, live), on = true)

        assertEquals("0,0,0", rawFlags("SAVED"))
        assertEquals("0,0,0", rawFlags("LIVE"))
    }
}
