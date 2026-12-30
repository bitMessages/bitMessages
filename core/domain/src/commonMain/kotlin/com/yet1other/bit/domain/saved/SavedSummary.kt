package com.yet1other.bit.domain.saved

import com.yet1other.bit.domain.chat.model.ChatId
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * The Chats row of Saved messages. [lastVoice] is the length of the newest note when it is a voice note; [lastPhoto]:
 * it is a photo, and [lastText] its caption, often empty. [lastFile]: the name of a file, and [lastText] its caption in
 * the same way.
 */
data class SavedSummary(
    val id: ChatId,
    val lastText: String?,
    val lastActivity: Instant,
    val lastVoice: Duration? = null,
    val lastPhoto: Boolean = false,
    val lastFile: String? = null,
)
