package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.chat.ChatRepository

/**
 * A file in a message (ADR-049 §3). [name] is cleaned ([com.yet1other.bit.domain.file.FileName.clean]). [bytesHere] of
 * [size] have reached the receiver: this phone, or for your own file the peer's as far as it told. [canAskAgain]: the
 * peer's file is [FileState.Cancelled] or [FileState.Broken] and its offer still stands, so [ChatRepository.acceptFile]
 * starts it once more; false when the sender withdrew it or its 72 hours are over.
 */
data class MessageFile(
    val name: String,
    val size: Long,
    val state: FileState,
    val bytesHere: Long = 0,
    val canAskAgain: Boolean = false,
)
