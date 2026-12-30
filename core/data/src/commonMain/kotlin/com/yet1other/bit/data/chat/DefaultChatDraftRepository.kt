package com.yet1other.bit.data.chat

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.data.storage.shown
import com.yet1other.bit.data.storage.stored
import com.yet1other.bit.database.chat.ChatDraftDao
import com.yet1other.bit.database.chat.StoredDraft
import com.yet1other.bit.database.chat.StoredPlace
import com.yet1other.bit.domain.chat.ChatDraftRepository
import com.yet1other.bit.domain.chat.model.ChatDraft
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatPlace
import com.yet1other.bit.domain.chat.model.MessageKey
import dev.zacsweers.metro.Inject
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** Chats of every kind alike: the rows name a chat and a message, nothing of it is ever sent. */
@Inject
internal class DefaultChatDraftRepository(
    private val dao: ChatDraftDao,
    private val dispatchers: AppDispatchers,
) : ChatDraftRepository {

    /** The rows are read again after every write to a message or a place; only a changed draft is passed on. */
    override val drafts: Flow<Map<ChatId, ChatDraft>> =
        dao.drafts()
            .map { rows -> rows.entries.associate { (chat, draft) -> ChatId(chat) to draft.toDomain() } }
            .distinctUntilChanged()
            .flowOn(dispatchers.default)
            .shown("read the drafts")

    override suspend fun draft(chat: ChatId): ChatDraft? = stored { dao.draft(chat.value)?.toDomain() }

    override suspend fun setDraft(chat: ChatId, draft: ChatDraft?) = stored {
        dao.setDraft(
            chat.value,
            draft?.let { StoredDraft(it.text, it.replyTo?.toMessageId()?.toBytes(), it.at.toEpochMilliseconds()) },
        )
    }

    override suspend fun place(chat: ChatId): ChatPlace? = stored {
        dao.place(chat.value)?.let { ChatPlace(MessageKey(it.messageId.toHex()), it.offset) }
    }

    override suspend fun setPlace(chat: ChatId, place: ChatPlace?) = stored {
        dao.setPlace(
            chat.value,
            place?.let { p -> p.message.toMessageId()?.let { StoredPlace(it.toBytes(), p.offset) } },
        )
    }
}

private fun StoredDraft.toDomain() =
    ChatDraft(body, replyTo?.let { MessageKey(it.toHex()) }, Instant.fromEpochMilliseconds(writtenAtMs))
