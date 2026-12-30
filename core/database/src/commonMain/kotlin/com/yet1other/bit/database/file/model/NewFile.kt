package com.yet1other.bit.database.file.model

/**
 * One offer of a file. [event]: its id in the Outbox of its sender, which the ack names; each offer has a new one, the
 * message keeps its own. [fileKey] is for its chunks, [version] tells it from the offer before.
 */
class NewFile(
    val event: ByteArray,
    val name: String,
    val size: Long,
    val sha256: ByteArray,
    val fileKey: ByteArray,
    val chunkSize: Int,
    val version: Long,
    val expiresAtMs: Long,
)
