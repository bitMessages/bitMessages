package com.yet1other.bit.data.chat.history

import com.yet1other.bit.domain.chat.ChatHistoryRepository
import com.yet1other.bit.domain.chat.model.ChatEntry
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.HistoryPlace
import kotlinx.coroutines.flow.first

/** What an open chat shows now, for a chat that fits in one window. */
internal suspend fun ChatHistoryRepository.entriesOf(chat: ChatId): List<ChatEntry> =
    history(chat, HistoryPlace.Newest).window.first().also { check(!it.hasOlder && !it.hasNewer) }.entries

internal suspend fun ChatHistoryRepository.messagesOf(chat: ChatId): List<ChatMessage> =
    entriesOf(chat).filterIsInstance<ChatMessage>()
