package com.yet1other.bit.domain.chat.model

import kotlin.time.Instant

/** [replyTo]: the quoted message, null as well once it is gone. [at]: when the text or the reply changed last. */
data class ChatDraft(val text: String, val replyTo: MessageKey?, val at: Instant)
