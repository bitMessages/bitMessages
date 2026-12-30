package com.yet1other.bit.database.block

/**
 * What ended with a block: Outbox [entries] that delivery must drop, messages whose [files] must not move any more, and
 * [invitations], by chat, whose keys must go.
 */
class BlockEnds(
    val entries: List<ByteArray> = emptyList(),
    val files: List<ByteArray> = emptyList(),
    val invitations: List<Long> = emptyList(),
)
