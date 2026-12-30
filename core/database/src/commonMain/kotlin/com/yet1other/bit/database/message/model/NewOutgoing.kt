package com.yet1other.bit.database.message.model

class NewOutgoing(
    val messageId: ByteArray,
    val chatId: Long,
    val recipient: ByteArray,
    val body: String,
    val nowMs: Long,
    val expiresAtMs: Long,
    val status: String,
    /** The message this one replies to, or null. */
    val replyTo: ByteArray? = null,
)
