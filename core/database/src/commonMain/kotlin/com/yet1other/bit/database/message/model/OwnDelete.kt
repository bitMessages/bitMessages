package com.yet1other.bit.database.message.model

import com.yet1other.bit.database.message.MAX_DELETE_TARGETS

/**
 * Delete for everyone: this phone's own messages in one private chat. [newEventId] gives the id of each DELETE event
 * queued (one per [MAX_DELETE_TARGETS] targets).
 */
class OwnDelete(
    val targets: List<ByteArray>,
    val nowMs: Long,
    val expiresAtMs: Long,
    val newEventId: () -> ByteArray,
)
