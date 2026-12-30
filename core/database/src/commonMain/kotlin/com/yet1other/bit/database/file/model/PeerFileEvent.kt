package com.yet1other.bit.database.file.model

/** A peer's event about a file. [nextChunk] of an accept, else 0. */
class PeerFileEvent(
    val eventId: ByteArray,
    val messageId: ByteArray,
    val sender: ByteArray,
    val offer: Long,
    val version: Long,
    val says: FileSays,
    val nextChunk: Long = 0,
)
