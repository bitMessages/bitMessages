package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.peer.model.Peer

/**
 * The message a reply quotes. [text] and [mine] are null when this phone does not have it (never got it, or deleted).
 * [from] is the author's label when the quoted message is a forwarded copy in Saved messages; it is not yours then.
 * [author] is as in [ChatMessage.author].
 */
data class QuotedMessage(
    val key: MessageKey,
    val text: String?,
    val mine: Boolean?,
    val from: String? = null,
    val author: Peer? = null,
    /** It is a photo; [text] is its caption. */
    val photo: Boolean = false,
    /** It is a file with this name; [text] is its caption. */
    val file: String? = null,
)
