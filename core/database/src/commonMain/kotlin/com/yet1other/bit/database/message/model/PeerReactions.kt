package com.yet1other.bit.database.message.model

/** A peer's whole reaction set on one message, as received. */
class PeerReactions(
    val eventId: ByteArray,
    val target: ByteArray,
    val reactor: ByteArray,
    val version: Long,
    val emoji: List<String>,
    val receivedAtMs: Long,
)
