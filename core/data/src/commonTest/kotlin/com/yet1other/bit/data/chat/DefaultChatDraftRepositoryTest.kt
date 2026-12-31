package com.yet1other.bit.data.chat

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.data.FailingDriver
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.live.LiveKind
import com.yet1other.bit.database.live.NewLiveEntry
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.saved.model.NewSaved
import com.yet1other.bit.domain.chat.model.ChatDraft
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatPlace
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/**
 * Over a real database, on the JVM and on iOS. Messages 1 and 2 are in the private chat, 3 in Saved messages, 4 in the
 * Live area.
 */
class DefaultChatDraftRepositoryTest {

    private class Fixture(
        private val test: TestScope,
        val disk: FailingDriver,
        val daos: DatabaseDaos,
        dispatchers: AppDispatchers,
    ) {
        val drafts = DefaultChatDraftRepository(daos.drafts, dispatchers)
        var private = ChatId(0)
        var saved = ChatId(0)
        var live = ChatId(0)

        fun id(n: Int) = ByteArray(16) { n.toByte() }

        fun key(n: Int) = MessageKey(id(n).toHex())

        fun draft(text: String, replyTo: Int? = null, at: Long = 1) =
            ChatDraft(text, replyTo?.let(::key), Instant.fromEpochMilliseconds(at))

        fun place(n: Int, offset: Int = 0) = ChatPlace(key(n), offset)

        fun <T> seen(flow: Flow<T>): () -> List<T> {
            val seen = mutableListOf<T>()
            test.backgroundScope.launch { flow.collect { seen += it } }
            return {
                test.runCurrent()
                seen.toList()
            }
        }

        /** How often the queries of the table are told to read again. */
        fun wakes(): () -> Int = seen(daos.drafts.drafts()).let { { it().size - 1 } }
    }

    private val peer = ByteArray(8) { 7 }

    private fun chats(block: suspend Fixture.() -> Unit) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher)
        val disk = FailingDriver((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver)
        with(Fixture(this, disk, DatabaseDaos.create(AppDatabase(disk), dispatchers), dispatchers)) {
            private = ChatId(daos.chats.ensurePrivateChat(peer, 1))
            for (n in 1..2) daos.messages.insertIncoming(
                NewIncoming(id(n), private.value, peer, n.toLong(), 1, 1, "$n", 0),
            ) {
                1
            }
            daos.saved.insert(listOf(NewSaved(id(3), "3", atMs = 1, from = null)))
            saved = ChatId(daos.saved.ensureChat(1))
            live = ChatId(daos.live.ensureChat(1))
            daos.live.insert(NewLiveEntry(id(4), null, null, LiveKind.TEXT, "4", null, 1, null), 1)
            block()
        }
    }

    @Test
    fun aDraftIsKeptChangedAndRemovedInEveryKindOfChat() = chats {
        for ((chat, message) in listOf(private to 1, saved to 3, live to 4)) {
            val all = seen(drafts.drafts)
            assertNull(drafts.draft(chat))

            drafts.setDraft(chat, draft("a"))
            assertEquals(draft("a"), drafts.draft(chat))
            drafts.setDraft(chat, draft(" b\n", replyTo = message, at = 2))
            assertEquals(draft(" b\n", replyTo = message, at = 2), drafts.draft(chat), "as it was typed")
            assertEquals(mapOf(chat to draft(" b\n", replyTo = message, at = 2)), all().last())
            drafts.setDraft(chat, null)
            assertNull(drafts.draft(chat))
            assertEquals(emptyMap(), all().last())
        }
    }

    @Test
    fun blankTextIsADraftOnlyWithAQuote() = chats {
        drafts.setDraft(private, draft("", replyTo = 1))
        assertEquals(draft("", replyTo = 1), drafts.draft(private))

        for (blank in listOf("", " \n\t")) {
            drafts.setDraft(private, draft("a"))
            drafts.setDraft(private, draft(blank))
            assertNull(drafts.draft(private))
        }
    }

    @Test
    fun aDeletedQuoteGoesAndTheTextStays() = chats {
        val all = seen(drafts.drafts)
        drafts.setDraft(private, draft("a", replyTo = 1))
        drafts.setDraft(saved, draft("b", replyTo = 3))
        drafts.setDraft(live, draft("", replyTo = 4))
        assertEquals(setOf(private, saved, live), all().last().keys)

        daos.messages.deleteOnThisPhone(listOf(id(1)), nowMs = 2)
        daos.saved.delete(listOf(id(3)))
        daos.live.clearHistory()

        assertEquals(draft("a"), drafts.draft(private))
        assertEquals(draft("b"), drafts.draft(saved))
        assertNull(drafts.draft(live), "nothing is left in it")
        assertEquals(mapOf(private to draft("a"), saved to draft("b")), all().last())

        val wakes = wakes()
        wakes()
        drafts.setDraft(private, draft("a", at = 9))
        assertEquals(0, wakes(), "what the screen was given, given back")
    }

    /** The id of a private message must not get into the Live area, nor any other into a chat it is not of. */
    @Test
    fun aMessageOfAnotherChatIsNoQuoteAndNoPlace() = chats {
        drafts.setDraft(live, draft("a", replyTo = 1))
        drafts.setPlace(live, place(1))
        drafts.setDraft(private, ChatDraft("b", MessageKey("not hex"), Instant.fromEpochMilliseconds(1)))
        drafts.setPlace(private, ChatPlace(MessageKey("not hex"), 1))

        assertEquals(draft("a"), drafts.draft(live))
        assertNull(drafts.place(live))
        assertEquals(draft("b"), drafts.draft(private))
        assertNull(drafts.place(private))
    }

    @Test
    fun thePlaceIsKeptUntilTheEndOrUntilItsMessageGoes() = chats {
        for ((chat, message) in listOf(private to 1, saved to 3, live to 4)) {
            assertNull(drafts.place(chat))
            drafts.setPlace(chat, place(message, 40))
            assertEquals(place(message, 40), drafts.place(chat))
            drafts.setPlace(chat, place(message, -3))
            assertEquals(place(message, -3), drafts.place(chat))
            drafts.setPlace(chat, null)
            assertNull(drafts.place(chat))
        }
        drafts.setPlace(private, place(1))
        daos.messages.deleteOnThisPhone(listOf(id(1)), nowMs = 2)
        assertNull(drafts.place(private))
        drafts.setPlace(private, place(2))
        assertEquals(place(2), drafts.place(private))
    }

    @Test
    fun clearedHistoryTakesThePlaceAndLeavesTheDraft() = chats {
        for ((chat, message) in listOf(private to 2, saved to 3, live to 4)) {
            drafts.setDraft(chat, draft("a"))
            drafts.setPlace(chat, place(message))
        }
        daos.messages.deleteOnThisPhone(listOf(id(1), id(2)), nowMs = 2)
        daos.saved.delete(listOf(id(3)))
        daos.live.clearHistory()

        for (chat in listOf(private, saved, live)) {
            assertNull(drafts.place(chat))
            assertEquals(draft("a"), drafts.draft(chat))
        }
    }

    @Test
    fun theDraftAndThePlaceDoNotTouchEachOther() = chats {
        drafts.setPlace(private, place(1, 5))
        drafts.setDraft(private, draft("a", replyTo = 2, at = 7))
        assertEquals(place(1, 5), drafts.place(private))
        drafts.setPlace(private, place(2))
        assertEquals(draft("a", replyTo = 2, at = 7), drafts.draft(private))
        drafts.setPlace(private, null)
        assertEquals(draft("a", replyTo = 2, at = 7), drafts.draft(private))
        drafts.setPlace(private, place(1))
        drafts.setDraft(private, null)
        assertEquals(place(1), drafts.place(private))
    }

    @Test
    fun aDeletedChatTakesBothAndTakesNoMore() = chats {
        val empty = ChatId(daos.chats.ensurePrivateChat(ByteArray(8) { 9 }, 1))
        val all = seen(drafts.drafts)
        drafts.setDraft(empty, draft("a"))
        assertEquals(setOf(empty), all().last().keys)

        disk.execute(null, "UPDATE chat SET touched = 0", 0) // The sweep deletes the chat only then.
        assertEquals(1, daos.peers.deleteUntouched(seenBeforeMs = 100) { false })

        assertNull(drafts.draft(empty))
        assertEquals(emptyMap(), all().last(), "the list hears of it")
        drafts.setDraft(empty, draft("b"))
        drafts.setPlace(empty, place(1))
        assertNull(drafts.draft(empty))
        assertNull(drafts.place(empty))
    }

    @Test
    fun theSameAgainWakesNobody() = chats {
        drafts.setDraft(private, draft("a", replyTo = 1, at = 1))
        drafts.setPlace(private, place(1, 5))
        val wakes = wakes()
        wakes()

        drafts.setDraft(private, draft("a", replyTo = 1, at = 2))
        drafts.setPlace(private, place(1, 5))
        drafts.setDraft(saved, null)
        drafts.setDraft(saved, draft(" "))
        drafts.setPlace(saved, null)

        assertEquals(0, wakes())
        assertEquals(draft("a", replyTo = 1, at = 1), drafts.draft(private), "the time of the last change")
        drafts.setPlace(private, place(1, 6))
        assertEquals(1, wakes(), "the test sees a write")
    }

    @Test
    fun aPlaceOrAMessageIsNoNewsForTheDrafts() = chats {
        drafts.setDraft(private, draft("a", replyTo = 1))
        val all = seen(drafts.drafts)
        assertEquals(1, all().size)

        drafts.setPlace(private, place(1))
        all()
        drafts.setPlace(saved, place(3))
        all()
        daos.messages.deleteOnThisPhone(listOf(id(2)), nowMs = 2)

        assertEquals(1, all().size)
    }

    /** A draft wakes the chat list by its own flow, not by the chats: only the first one marks the chat as touched. */
    @Test
    fun typingDoesNotWakeTheChatRows() = chats {
        val fresh = ChatId(daos.chats.ensurePrivateChat(ByteArray(8) { 9 }, 1))
        val rows = seen(daos.chats.chatSummaries())
        rows()
        drafts.setDraft(fresh, draft("a"))
        assertEquals(2, rows().size)
        drafts.setDraft(fresh, draft("ab"))
        drafts.setDraft(fresh, null)
        assertEquals(2, rows().size)
    }

    @Test
    fun twoChatsAtOnceKeepTheirOwn() = chats {
        coroutineScope {
            launch { for (n in 1..20) drafts.setDraft(private, draft("p$n", at = n.toLong())) }
            launch { for (n in 1..20) drafts.setDraft(saved, draft("s$n", at = n.toLong())) }
            launch { for (n in 1..20) drafts.setPlace(private, place(1, n)) }
            launch { for (n in 1..20) drafts.setPlace(saved, place(3, -n)) }
        }
        assertEquals(draft("p20", at = 20), drafts.draft(private))
        assertEquals(draft("s20", at = 20), drafts.draft(saved))
        assertEquals(place(1, 20), drafts.place(private))
        assertEquals(place(3, -20), drafts.place(saved))
    }

    @Test
    fun aFullDiskSaysSoAndLeavesTheOldOne() = chats {
        drafts.setDraft(private, draft("a", replyTo = 1))
        drafts.setPlace(private, place(1))
        disk.full()

        assertFailsWith<NotStoredException> { drafts.setDraft(private, draft("b")) }
        assertFailsWith<NotStoredException> { drafts.setDraft(private, null) }
        assertFailsWith<NotStoredException> { drafts.setPlace(private, place(2)) }
        drafts.setDraft(private, draft("a", replyTo = 1)) // Nothing to write.
        assertEquals(draft("a", replyTo = 1), drafts.draft(private))
        assertEquals(place(1), drafts.place(private))

        // The draft goes in before the mark on the chat is refused: neither stays.
        val fresh =
            ChatId(
                disk.run {
                    works()
                    daos.chats.ensurePrivateChat(ByteArray(8) { 9 }, 1)
                },
            )
        disk.fails = { "UPDATE chat" in it }
        assertFailsWith<NotStoredException> { drafts.setDraft(fresh, draft("c")) }
        assertNull(drafts.draft(fresh))
        disk.works()
        drafts.setDraft(fresh, draft("c"))
        assertEquals(draft("c"), drafts.draft(fresh))
    }
}
