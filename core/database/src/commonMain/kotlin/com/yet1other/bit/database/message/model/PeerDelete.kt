package com.yet1other.bit.database.message.model

/** A peer's DELETE, as received. */
class PeerDelete(
    val eventId: ByteArray,
    val sender: ByteArray,
    val targets: List<ByteArray>,
    val receivedAtMs: Long,
)
