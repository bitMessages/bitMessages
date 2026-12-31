package com.yet1other.bit.database.group.model

/**
 * A line about the group. [sender]: the 16 bytes of who did it, null for you. [body]: the name, in CREATED and RENAMED.
 */
class NewGroupLine(
    val messageId: ByteArray,
    val kind: String,
    val sender: ByteArray?,
    val senderName: String?,
    val atMs: Long,
    val body: String = "",
    val people: List<LinePerson> = emptyList(),
)
