package com.yet1other.bit.feature.tab.outbox.store

import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.ChatHeader
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.domain.chat.DeleteMessagesResult
import com.yet1other.bit.domain.chat.DeliveryStatus
import com.yet1other.bit.domain.chat.MessageDetails
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.SendResult
import com.yet1other.bit.domain.chat.SetReactionsResult
import com.yet1other.bit.feature.tab.outbox.OutboxComponent
import com.yet1other.bit.feature.tab.outbox.OutboxComponent.Reason
import com.yet1other.bit.feature.tab.outbox.mapper.toModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class OutboxStoreTest {

    private val chats = MutableStateFlow(emptyList<ChatSummary>())
    private val messages = mutableMapOf<ChatId, MutableStateFlow<List<ChatMessage>>>()
    private var messageSubscriptions = 0
    private var chatSubscriptions = 0

    private val repository = object : ChatRepository {
        override fun chats(): Flow<List<ChatSummary>> {
            chatSubscriptions++
            return chats
        }
        override fun chat(id: ChatId): Flow<ChatHeader?> = emptyFlow()
        override fun messages(id: ChatId): Flow<List<ChatMessage>> {
            messageSubscriptions++
            return messagesOf(id)
        }
        override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?) = SendResult.Committed
        override suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>) = SetReactionsResult.Committed
        override suspend fun deleteMessages(chat: ChatId, keys: List<MessageKey>, forEveryone: Boolean) = DeleteMessagesResult.Committed(0)
        override suspend fun markRead(chat: ChatId) = Unit
        override suspend fun setTyping(chat: ChatId, typing: Boolean) = Unit
        override suspend fun setPinned(chats: Set<ChatId>, on: Boolean) = Unit
        override suspend fun setArchived(chats: Set<ChatId>, on: Boolean) = Unit
        override suspend fun setMuted(chats: Set<ChatId>, on: Boolean) = Unit
        override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? = null
    }

    private lateinit var store: OutboxStore

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
        store = OutboxStoreFactory(DefaultStoreFactory(), repository).create()
    }

    @AfterTest
    fun tearDown() {
        store.dispose()
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    private fun messagesOf(id: ChatId) = messages.getOrPut(id) { MutableStateFlow(emptyList()) }

    private fun model() = store.state.toModel()

    private fun chat(id: Long, code: String, nearby: Boolean = false) =
        ChatSummary(ChatId(id), code, nearby, lastMessage = null, lastActivity = at(0))

    private fun at(minute: Int) = Instant.parse("2026-12-14T10:00:00Z") + minute.minutes

    private fun own(key: String, status: DeliveryStatus, minute: Int, text: String = "text $key") =
        ChatMessage(MessageKey(key), text, mine = true, status = status, at = at(minute))

    private fun theirs(key: String, minute: Int) =
        ChatMessage(MessageKey(key), "from the peer", mine = false, status = null, at = at(minute))

    @Test
    fun nothingWaitingWithoutButtons() {
        chats.value = listOf(chat(1, "3F2A"))
        messagesOf(ChatId(1)).value = listOf(own("a", DeliveryStatus.Delivered, 1), theirs("b", 2))

        val model = model()

        assertTrue(model.items.isEmpty())
        assertEquals(0, model.waiting)
        assertEquals(0, model.failed)
        assertFalse(model.actions)
    }

    @Test
    fun ownMessagesWaitUntilDeliveredOldestFirstAcrossChats() {
        chats.value = listOf(chat(1, "3F2A"), chat(2, "91C0"))
        messagesOf(ChatId(1)).value = listOf(
            own("a1", DeliveryStatus.Sent, 1),
            own("a2", DeliveryStatus.Queued, 5),
            theirs("a3", 6),
            own("a4", DeliveryStatus.Read, 7),
        )
        messagesOf(ChatId(2)).value = listOf(
            own("b1", DeliveryStatus.Sending, 3),
            own("b2", DeliveryStatus.Delivered, 4),
            own("b3", DeliveryStatus.Queued, 9),
        )

        val model = model()

        assertEquals(listOf("a1", "b1", "a2", "b3"), model.items.map { it.key.value })
        assertEquals(listOf(ChatId(1), ChatId(2), ChatId(1), ChatId(2)), model.items.map { it.chat })
        assertEquals(4, model.waiting)
        assertEquals(0, model.failed)
    }

    @Test
    fun aCardShowsThePeerTheTextAndWhyItWaitsWithoutTimeLeft() {
        chats.value = listOf(chat(1, "3F2A", nearby = false), chat(2, "91C0", nearby = true))
        messagesOf(ChatId(1)).value = listOf(own("a", DeliveryStatus.Queued, 1, text = "Did you get the map?"))
        messagesOf(ChatId(2)).value = listOf(
            own("b", DeliveryStatus.Queued, 2),
            own("c", DeliveryStatus.Sending, 3),
            own("d", DeliveryStatus.Sent, 4),
        )

        val (a, b, c, d) = model().items

        assertEquals("3F2A", a.name)
        assertEquals("3", a.initials)
        assertEquals(0x3F % 8, a.colorIndex)
        assertFalse(a.group)
        assertEquals(OutboxComponent.Preview.Text("Did you get the map?"), a.preview)
        assertEquals(Reason.PeerOutOfRange(since = null), a.reason)
        assertNull(a.timeLeft)
        assertNull(a.progress)
        assertFalse(a.failed)
        assertEquals(Reason.InRangeNotSent, b.reason)
        assertEquals(Reason.Sending, c.reason)
        assertEquals(Reason.WaitingForRecipient, d.reason)
    }

    @Test
    fun aCardFollowsTheMessageAndThePeer() {
        chats.value = listOf(chat(1, "3F2A", nearby = false))
        messagesOf(ChatId(1)).value = listOf(own("a", DeliveryStatus.Queued, 1))
        assertEquals(Reason.PeerOutOfRange(since = null), model().items.single().reason)

        chats.value = listOf(chat(1, "3F2A", nearby = true))
        assertEquals(Reason.InRangeNotSent, model().items.single().reason)

        messagesOf(ChatId(1)).value = listOf(own("a", DeliveryStatus.Sending, 1))
        assertEquals(Reason.Sending, model().items.single().reason)

        // A hop ack does not end the wait (ADR-028)…
        messagesOf(ChatId(1)).value = listOf(own("a", DeliveryStatus.Sent, 1))
        assertEquals(Reason.WaitingForRecipient, model().items.single().reason)

        // …and without a delivery ack in 30 s it is Queued again (§4.3): the same card, still there.
        messagesOf(ChatId(1)).value = listOf(own("a", DeliveryStatus.Queued, 1))
        assertEquals(Reason.InRangeNotSent, model().items.single().reason)

        // Only the recipient's confirmation ends it.
        messagesOf(ChatId(1)).value = listOf(own("a", DeliveryStatus.Delivered, 1))
        assertTrue(model().items.isEmpty())
    }

    @Test
    fun readAlsoEndsTheWait() {
        chats.value = listOf(chat(1, "3F2A", nearby = true))
        messagesOf(ChatId(1)).value = listOf(own("a", DeliveryStatus.Sent, 1))
        assertEquals(1, model().waiting)

        messagesOf(ChatId(1)).value = listOf(own("a", DeliveryStatus.Read, 1))
        assertEquals(0, model().waiting)
    }

    @Test
    fun aNewChatIsFollowedAndARemovedOneLeaves() {
        chats.value = listOf(chat(1, "3F2A"))
        messagesOf(ChatId(2)).value = listOf(own("b", DeliveryStatus.Queued, 1))
        assertTrue(model().items.isEmpty())

        chats.value = listOf(chat(1, "3F2A"), chat(2, "91C0"))
        assertEquals(listOf("b"), model().items.map { it.key.value })

        chats.value = listOf(chat(1, "3F2A"))
        assertTrue(model().items.isEmpty())
    }

    @Test
    fun theChatsAreFollowedOnce() {
        chats.value = listOf(chat(1, "3F2A"), chat(2, "91C0"))
        messagesOf(ChatId(1)).value = listOf(own("a", DeliveryStatus.Queued, 1))

        assertEquals(listOf("a"), model().items.map { it.key.value })
        assertEquals(1, chatSubscriptions)
        assertEquals(2, messageSubscriptions)
    }

    @Test
    fun aNewLastMessageDoesNotFollowTheChatsAgain() {
        chats.value = listOf(chat(1, "3F2A"))
        val before = messageSubscriptions

        chats.value = listOf(chat(1, "3F2A", nearby = true).copy(lastActivity = at(30)))

        assertEquals(before, messageSubscriptions)
    }
}
