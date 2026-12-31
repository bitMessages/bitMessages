package com.yet1other.bit.domain.storage.model

import com.yet1other.bit.domain.chat.model.ChatId

/** [bytes] of the content of one chat, and how many [photos], [voice] notes and [files] still have theirs. */
data class ChatAmount(val chat: ChatId, val bytes: Long, val photos: Int, val voice: Int, val files: Int)
