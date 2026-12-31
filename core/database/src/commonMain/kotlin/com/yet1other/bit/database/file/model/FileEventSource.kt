package com.yet1other.bit.database.file.model

import com.yet1other.bit.database.FileOf

/**
 * How a transaction that decides to tell the peer something makes the event: a new id, and the payload once the version
 * is known.
 */
class FileEventSource(
    val nowMs: Long,
    val expiresAtMs: Long,
    val newId: () -> ByteArray,
    val encode: (eventId: ByteArray, file: FileOf, version: Long, says: FileSays) -> ByteArray,
)
