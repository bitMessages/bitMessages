package com.yet1other.bit.feature.tab.settings

import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.storage.NotStoredException
import kotlin.time.Instant
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList

/** All chats in [all]; those in [withoutMessage] are not on the list of Chats, as in the real repository. */
internal class FakeChats(vararg chats: ChatSummary, private val withoutMessage: Set<ChatId> = emptySet()) :
    ChatRepository {
    val all = MutableStateFlow(chats.toList())

    /** No room left on the phone: every write throws. */
    var full = false

    override fun chats(): Flow<List<ChatSummary>> = all.map { list -> list.filterNot { it.id in withoutMessage } }

    override fun mutedChats(): Flow<List<ChatSummary>> = all.map { list -> list.filter { it.muted } }

    override suspend fun setMuted(chats: Set<ChatId>, on: Boolean) {
        if (full) throw NotStoredException(IllegalStateException())
        all.value = all.value.map { if (it.id in chats) it.copy(muted = on) else it }
    }

    /** Chats whose header is refused each time, so its flow never says anything. */
    val refused = mutableSetOf<ChatId>()

    override fun chat(id: ChatId): Flow<ChatHeader?> =
        if (id in refused) flow { awaitCancellation() }
        else
            all.map { list ->
                list
                    .firstOrNull { it.id == id }
                    ?.let { ChatHeader(id, ChatKind.Private(it.peerCode), nearby = false, peer = it.peer) }
            }

    override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? = null

    override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?): SendResult = SendResult.NoSuchChat

    override suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>): SetReactionsResult =
        SetReactionsResult.NoSuchMessage

    override suspend fun deleteMessages(
        chat: ChatId,
        keys: List<MessageKey>,
        forEveryone: Boolean,
    ): DeleteMessagesResult = DeleteMessagesResult.Committed(0)

    override suspend fun setTyping(chat: ChatId, typing: Boolean) = Unit

    override suspend fun setPinned(chats: Set<ChatId>, on: Boolean) = Unit

    override suspend fun setArchived(chats: Set<ChatId>, on: Boolean) = Unit
}

internal fun chatWith(id: Long, name: String, muted: Boolean = false, archived: Boolean = false) =
    ChatSummary(
        id = ChatId(id),
        peerCode = "3F2A",
        nearby = false,
        lastMessage = null,
        lastActivity = Instant.fromEpochSeconds(id),
        muted = muted,
        archived = archived,
        peer =
            Peer(
                PeerId(id shl 48),
                name,
                Avatar.Shape(0, 0),
                verified = false,
                favorite = false,
                blocked = false,
                lastSeen = null,
                known = true,
            ),
    )
