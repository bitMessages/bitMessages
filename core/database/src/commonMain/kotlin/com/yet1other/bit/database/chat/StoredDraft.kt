package com.yet1other.bit.database.chat

/** An unsent message. [replyTo] is a message of the same chat. */
class StoredDraft(val body: String, val replyTo: ByteArray?, val writtenAtMs: Long) {
    internal val isEmpty
        get() = body.isBlank() && replyTo == null
}
