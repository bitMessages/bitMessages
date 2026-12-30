package com.yet1other.bit.database.message.model

class NewIncoming(
    val messageId: ByteArray,
    val chatId: Long,
    val sender: ByteArray,
    val senderSeq: Long,
    val sentAtMs: Long,
    val receivedAtMs: Long,
    val body: String,
    val hops: Int,
    /** The message this one replies to, or null. It may name a message this phone never got. */
    val replyTo: ByteArray? = null,
)
