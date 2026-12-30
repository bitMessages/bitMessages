package com.yet1other.bit.domain.live

import com.yet1other.bit.domain.chat.model.ChatId
import kotlinx.coroutines.flow.Flow

/**
 * The Live area beside its chat, as [com.yet1other.bit.domain.saved.SavedMessagesRepository] for Saved messages. Its
 * lines and sending go through [com.yet1other.bit.domain.chat.ChatRepository] with [chat]'s id (ADR-044 §8).
 */
interface LiveAreaRepository {
    /** The Live area's chat; made on first use. */
    suspend fun chat(): ChatId

    /** For the row on Chats. */
    val area: Flow<LiveArea>
}
