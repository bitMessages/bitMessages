package com.yet1other.bit.domain.chat

import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

/** ADR-044 §12: nothing private becomes public by a forward. */
class ForwardTextTest {
    private val sent = mutableListOf<Pair<ChatId, String>>()

    private fun repository(kind: ChatKind?) =
        object : ChatRepository {
            override fun chats(): Flow<List<ChatSummary>> = flowOf(emptyList())

            override fun chat(id: ChatId): Flow<ChatHeader?> = flowOf(kind?.let { ChatHeader(id, it, nearby = true) })

            override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? = null

            override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?): SendResult {
                sent += chat to text
                return SendResult.Committed
            }

            override suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>) =
                SetReactionsResult.Unchanged

            override suspend fun deleteMessages(chat: ChatId, keys: List<MessageKey>, forEveryone: Boolean) =
                DeleteMessagesResult.Committed(0)

            override suspend fun setTyping(chat: ChatId, typing: Boolean) = Unit

            override suspend fun setPinned(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun setArchived(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun setMuted(chats: Set<ChatId>, on: Boolean) = Unit
        }

    @Test
    fun aForwardIntoTheLiveAreaIsRefused() = runTest {
        assertEquals(SendResult.NotAllowed, repository(ChatKind.Live).forwardText(ChatId(1), "private"))
        assertEquals(emptyList(), sent)
    }

    @Test
    fun aForwardIntoAPrivateChatIsSent() = runTest {
        assertEquals(SendResult.Committed, repository(ChatKind.Private("3F2A")).forwardText(ChatId(1), "hi"))
        assertEquals(listOf(ChatId(1) to "hi"), sent)
    }

    @Test
    fun aChatThatIsGoneTakesNothing() = runTest {
        assertEquals(SendResult.NoSuchChat, repository(null).forwardText(ChatId(1), "hi"))
        assertEquals(emptyList(), sent)
    }
}
