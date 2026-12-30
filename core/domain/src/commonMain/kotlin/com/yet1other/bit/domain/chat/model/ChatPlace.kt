package com.yet1other.bit.domain.chat.model

/** [message] is the last one on the screen; [offset] of it is below the edge, in dp. */
data class ChatPlace(val message: MessageKey, val offset: Int)
