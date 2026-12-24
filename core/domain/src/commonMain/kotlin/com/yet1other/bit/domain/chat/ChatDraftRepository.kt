package com.yet1other.bit.domain.chat

import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

/**
 * What the user left in a chat: an unsent message, and where the list stood (order 3, B7 and B4). Only on this phone. It goes
 * with its chat, with a cleared history (the place only) and with an emergency wipe. Never logged.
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

/** [replyTo]: the quoted message, null as well once it is gone. [at]: when the text or the reply changed last. */
data class ChatDraft(val text: String, val replyTo: MessageKey?, val at: Instant)

/** [message] is the last one on the screen; [offset] of it is below the edge, in dp. */
data class ChatPlace(val message: MessageKey, val offset: Int)
