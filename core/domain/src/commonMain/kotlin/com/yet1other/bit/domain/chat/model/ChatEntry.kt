package com.yet1other.bit.domain.chat.model

import kotlin.time.Instant

/** One line of a chat, oldest first. [key] is unique in the chat. */
sealed interface ChatEntry {
    val key: MessageKey
    val at: Instant
}
