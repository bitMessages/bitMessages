package com.yet1other.bit.data.live

/** A LIVE_MESSAGE of this phone, to sign and broadcast. */
class LiveOutgoing(
    val messageId: ByteArray,
    val text: String,
    val replyTo: ByteArray?,
)
