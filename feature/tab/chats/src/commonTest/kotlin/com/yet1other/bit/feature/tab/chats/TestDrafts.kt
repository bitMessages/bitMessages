package com.yet1other.bit.feature.tab.chats

import com.yet1other.bit.domain.chat.ChatDraftRepository
import com.yet1other.bit.domain.chat.model.ChatDraft
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatPlace
import kotlinx.coroutines.flow.MutableStateFlow

/** The list only reads. */
internal class TestDrafts : ChatDraftRepository {
    override val drafts = MutableStateFlow(emptyMap<ChatId, ChatDraft>())

    override suspend fun draft(chat: ChatId): ChatDraft? = error("not for the list")

    override suspend fun setDraft(chat: ChatId, draft: ChatDraft?) = error("not for the list")

    override suspend fun place(chat: ChatId): ChatPlace? = error("not for the list")

    override suspend fun setPlace(chat: ChatId, place: ChatPlace?) = error("not for the list")
}
