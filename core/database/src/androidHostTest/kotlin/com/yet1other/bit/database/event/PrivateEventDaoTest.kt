package com.yet1other.bit.database.event

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.event.model.NewPrivateEvent
import com.yet1other.bit.database.event.model.PrivateEventKind
import com.yet1other.bit.database.event.model.PrivateEventOutcome
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.message.model.MessagePlace
import com.yet1other.bit.database.message.model.NewIncoming
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

class PrivateEventDaoTest {

    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
            AppDatabase.Schema.synchronous().create(it)
        }
    private val peer = ByteArray(8) { 7 }

    @AfterTest fun tearDown() = driver.close()

    private fun TestScope.daos() =
        DatabaseDaos.create(AppDatabase(driver), AppDispatchers(io = StandardTestDispatcher(testScheduler)))

    private fun id(n: Int) = ByteArray(16).also { it[15] = n.toByte() }

    private fun event(n: Int, at: Long, kind: String = PrivateEventKind.CALL_IN) =
        NewPrivateEvent(id(n), kind, at, 5, PrivateEventOutcome.ENDED)

    private fun List<MessagePlace>.ids() = map { it.messageId.last().toInt() and 0xFF }

    @Test
    fun placesAreInOrderOfTimeThenId() = runTest {
        val daos = daos()
        val chat = daos.chats.ensurePrivateChat(peer, 1)
        val other = ByteArray(8) { 8 }
        daos.chats.ensurePrivateChat(other, 1)
        listOf(3 to 20L, 1 to 10L, 200 to 20L, 4 to 30L).forEach { (n, at) ->
            assertTrue(daos.events.add(peer, event(n, at)))
        }
        daos.events.add(other, event(9, 20))

        assertEquals(listOf(1, 3, 200, 4), daos.events.after(chat, MessagePlace.FIRST, 9).ids())
        assertEquals(listOf(4, 200, 3, 1), daos.events.before(chat, MessagePlace.LAST, 9).ids())
        val middle = daos.events.placeOf(chat, id(3))!!
        assertEquals(listOf(200, 4), daos.events.after(chat, middle, 9).ids())
        assertEquals(listOf(1), daos.events.before(chat, middle, 9).ids())
        // Around a message of the same moment: its number is 1 or more, so it stands behind.
        val message = MessagePlace(20, 1, id(0))
        assertEquals(listOf(4), daos.events.after(chat, message, 9).ids())
        assertEquals(listOf(200, 3, 1), daos.events.before(chat, message, 9).ids())
        assertEquals(listOf(3, 200), daos.events.between(chat, 20, 20).map { it.event_id.last().toInt() and 0xFF })
        assertNull(daos.events.placeOf(chat, id(9)), "of another chat")
    }

    @Test
    fun aCallMovesItsChatAndBringsItBackFromTheArchive() = runTest {
        val daos = daos()
        val chat = daos.chats.ensurePrivateChat(peer, 1)
        daos.chats.setArchived(listOf(chat), true)
        daos.messages.insertIncoming(NewIncoming(id(50), chat, peer, 1, 40, 40, "hello", 0)) { 40 }
        daos.chats.setArchived(listOf(chat), true)

        daos.events.add(peer, event(1, 60))

        val row = daos.chats.chatSummaries().first().single()
        assertEquals(60, row.last_activity)
        assertEquals(0, row.archived)
        assertEquals("hello", row.last_body)
        assertEquals(PrivateEventKind.CALL_IN, row.last_event)
        assertEquals(60, row.last_event_at)
        assertEquals(1, row.unread, "a call is not unread")
    }

    @Test
    fun aMutedChatStaysInTheArchiveUntilYouCall() = runTest {
        val daos = daos()
        val chat = daos.chats.ensurePrivateChat(peer, 1)
        daos.chats.setMuted(listOf(chat), true)
        daos.chats.setArchived(listOf(chat), true)
        daos.events.add(peer, event(1, 60))
        assertEquals(1, daos.chats.chatSummaries().first().single().archived)
        daos.events.add(peer, event(2, 61, PrivateEventKind.CALL_OUT))
        assertEquals(0, daos.chats.chatSummaries().first().single().archived)
    }

    @Test
    fun clearTakesTheEventsOfOneChat() = runTest {
        val daos = daos()
        val chat = daos.chats.ensurePrivateChat(peer, 1)
        val other = daos.chats.ensurePrivateChat(ByteArray(8) { 8 }, 1)
        daos.events.add(peer, event(1, 10))
        daos.events.add(ByteArray(8) { 8 }, event(2, 10))
        assertEquals(1, daos.events.clear(chat))
        assertEquals(0, daos.events.clear(chat))
        assertEquals(listOf(2), daos.events.after(other, MessagePlace.FIRST, 9).ids())
        assertFalse(daos.events.add(ByteArray(8) { 9 }, event(3, 10)), "no such chat")
    }
}
