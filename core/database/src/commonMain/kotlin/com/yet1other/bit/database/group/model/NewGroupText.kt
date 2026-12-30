package com.yet1other.bit.database.group.model

/**
 * A text of the group. [sender] is null for your own. [counter] is of its first part in the epoch, [parts] how many it
 * has. [receivedAtMs]: null for your own. [kind]: [GroupMessageKind.TEXT] or [GroupMessageKind.UNKNOWN].
 */
class NewGroupText(
    val messageId: ByteArray,
    val sender: ByteArray?,
    val senderName: String?,
    val counter: Long,
    val body: String,
    val replyTo: ByteArray?,
    val sentAtMs: Long,
    val receivedAtMs: Long?,
    val parts: Int = 1,
    val kind: String = GroupMessageKind.TEXT,
)
