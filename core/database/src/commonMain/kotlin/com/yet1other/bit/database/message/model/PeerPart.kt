package com.yet1other.bit.database.message.model

/** A part as received from [sender]. */
class PeerPart(
    val partId: ByteArray,
    val messageId: ByteArray,
    val sender: ByteArray,
    val index: Int,
    val data: ByteArray,
    val receivedAtMs: Long,
)
