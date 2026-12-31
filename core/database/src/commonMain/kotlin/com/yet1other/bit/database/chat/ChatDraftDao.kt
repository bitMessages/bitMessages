package com.yet1other.bit.database.chat

import kotlinx.coroutines.flow.Flow

/**
 * What the user left in a chat of any kind (ChatDraft.sq). A message that is not in the chat, or not any more, is never
 * given back: a draft loses its quote, a place is gone.
 */
interface ChatDraftDao {
    /** By chat id. Emits again after every write to a draft, a place or a message, also when no draft changed. */
    fun drafts(): Flow<Map<Long, StoredDraft>>

    suspend fun draft(chatId: Long): StoredDraft?

    /**
     * Null, or a blank body without a quote, removes the draft. The same body and quote again write nothing, so the
     * first `writtenAtMs` stays. A private chat with a draft counts as touched from then on: it is never swept.
     */
    suspend fun setDraft(chatId: Long, draft: StoredDraft?)

    suspend fun place(chatId: Long): StoredPlace?

    /** The same place again writes nothing. */
    suspend fun setPlace(chatId: Long, place: StoredPlace?)
}
