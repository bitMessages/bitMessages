package com.yet1other.bit.domain.chat

import com.yet1other.bit.domain.chat.model.ChatDraft
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatPlace
import kotlinx.coroutines.flow.Flow

/**
 * What the user left in a chat: an unsent message, and where the list stood (order 3, B7 and B4). Only on this phone.
 * It goes with its chat, with a cleared history (the place only) and with an emergency wipe. Never logged.
 */
interface ChatDraftRepository {
    /** Every chat with a draft, for the chat list. Chats without one are missing. */
    val drafts: Flow<Map<ChatId, ChatDraft>>

    /** Null when there is none. */
    suspend fun draft(chat: ChatId): ChatDraft?

    /** Null, or a [ChatDraft] with nothing in it, removes the draft. Cheap to repeat: the same draft writes nothing. */
    suspend fun setDraft(chat: ChatId, draft: ChatDraft?)

    /** Null at the end of the chat, and when the message of the place is gone. */
    suspend fun place(chat: ChatId): ChatPlace?

    /** Null: the list stands at the end. */
    suspend fun setPlace(chat: ChatId, place: ChatPlace?)
}
