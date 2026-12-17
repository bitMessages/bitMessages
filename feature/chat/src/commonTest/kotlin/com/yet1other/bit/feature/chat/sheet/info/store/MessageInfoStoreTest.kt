package com.yet1other.bit.feature.chat.sheet.info.store

import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.ChatHeader
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.domain.chat.DeliveryStatus
import com.yet1other.bit.domain.chat.MessageDetails
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.SendResult
import com.yet1other.bit.feature.chat.ChatComponent
import com.yet1other.bit.feature.chat.DayLabel
import com.yet1other.bit.feature.chat.MessageStatus
import com.yet1other.bit.feature.chat.Moment
import com.yet1other.bit.feature.chat.sheet.info.mapper.toModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class MessageInfoStoreTest {

    private val at = Instant.parse("2026-11-27T14:03:00Z")
    private val messages = MutableStateFlow(
        listOf(
            ChatMessage(MessageKey("a"), "hi", mine = false, status = null, at = at),
            ChatMessage(MessageKey("b"), "On my way", mine = true, status = DeliveryStatus.Sent, at = at),
        ),
    )
    private val repository = object : ChatRepository {
        override fun chats(): Flow<List<ChatSummary>> = emptyFlow()
        override fun chat(id: ChatId): Flow<ChatHeader?> = emptyFlow()
        override fun messages(id: ChatId): Flow<List<ChatMessage>> = messages
        override suspend fun sendText(chat: ChatId, text: String, replyTo: com.yet1other.bit.domain.chat.MessageKey?): SendResult = SendResult.Committed
        override suspend fun setReactions(key: com.yet1other.bit.domain.chat.MessageKey, emoji: List<String>) = true
        override suspend fun markRead(chat: com.yet1other.bit.domain.chat.ChatId) = Unit
        override suspend fun setTyping(chat: com.yet1other.bit.domain.chat.ChatId, typing: Boolean) = Unit
        override suspend fun setPinned(chats: Set<com.yet1other.bit.domain.chat.ChatId>, on: Boolean) = Unit
        override suspend fun setArchived(chats: Set<com.yet1other.bit.domain.chat.ChatId>, on: Boolean) = Unit
        override suspend fun setMuted(chats: Set<com.yet1other.bit.domain.chat.ChatId>, on: Boolean) = Unit
        override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? = null
        override suspend fun deleteMessages(keys: List<com.yet1other.bit.domain.chat.MessageKey>, forEveryone: Boolean) = true
    }
    private val stores = mutableListOf<MessageInfoStore>()

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        stores.forEach { it.dispose() }
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    private fun store(key: String): MessageInfoStore =
        MessageInfoStoreFactory(DefaultStoreFactory(), repository).create(ChatId(1), MessageKey(key)).also { stores += it }

    @Test
    fun itShowsTheMessageItsStatusAndTime() {
        val model = store("b").state.toModel(TimeZone.UTC, NOW)

        assertEquals(ChatComponent.Body.Text("On my way"), model.body)
        assertTrue(model.mine)
        assertEquals(MessageStatus.Sent, model.status)
        assertEquals(Moment(DayLabel.Today, "14:03"), model.at)
        assertEquals(emptyList(), model.steps, "the domain keeps no per-status times")
        assertNull(model.transport)
        assertNull(model.path)
    }

    @Test
    fun itFollowsTheStatus() {
        val store = store("b")

        messages.value = messages.value.map { if (it.mine) it.copy(status = DeliveryStatus.Delivered) else it }

        assertEquals(MessageStatus.Delivered, store.state.toModel(TimeZone.UTC, NOW).status)
    }

    @Test
    fun thePeersMessageHasNoStatus() {
        val model = store("a").state.toModel(TimeZone.UTC, NOW)

        assertNull(model.status)
        assertEquals(false, model.mine)
    }

    @Test
    fun aMissingMessageHasNoBody() {
        val model = store("zz").state.toModel(TimeZone.UTC, NOW)

        assertNull(model.body)
        assertNull(model.at)
    }

    private companion object {
        val NOW: Instant = Instant.parse("2026-11-27T15:00:00Z")
    }
}
