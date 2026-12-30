package com.yet1other.bit.database.live

/**
 * One Live area row. [sender] null = you (a message) or no one (LEFT). [atMs] is the display time and the sort key;
 * [receivedAtMs] is null for your own rows. [avatarSeed]: the sender's, 3 bytes. [sentAtMs]: what the sender says.
 * [sent]: false for your own message that no phone took.
 */
class NewLiveEntry(
    val messageId: ByteArray,
    val sender: ByteArray?,
    val senderName: String?,
    val kind: String,
    val body: String,
    val replyTo: ByteArray?,
    val atMs: Long,
    val receivedAtMs: Long?,
    val avatarSeed: Int? = null,
    val sentAtMs: Long = atMs,
    val sent: Boolean = true,
)
