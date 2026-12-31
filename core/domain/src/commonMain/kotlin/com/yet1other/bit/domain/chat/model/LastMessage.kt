package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.peer.model.Peer
import kotlin.time.Duration
import kotlin.time.Instant

data class LastMessage(
    /** Of the message described here: a notification marks read up to it, not up to one that came meanwhile. */
    val key: MessageKey,
    val text: String,
    val mine: Boolean,
    /** Null for a message from the peer. */
    val status: DeliveryStatus?,
    val at: Instant,
    /** The length of a voice note ([text] is empty then); null for a text. */
    val voice: Duration? = null,
    /**
     * Content this build cannot open ([ChatMessage.needsUpdate]: a kind it does not know, or a voice note in a codec it
     * cannot play); [text] is empty and [voice] null, and the row reads "Update BitMessage to open this".
     */
    val needsUpdate: Boolean = false,
    /** A photo; [text] is its caption, often empty. */
    val photo: Boolean = false,
    /** The name of a file; [text] is its caption, often empty. */
    val file: String? = null,
    /** Who wrote it, in a group; null for your own and in every other chat. */
    val author: Peer? = null,
)
