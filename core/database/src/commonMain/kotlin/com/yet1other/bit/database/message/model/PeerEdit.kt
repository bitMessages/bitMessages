package com.yet1other.bit.database.message.model

/** A peer's EDIT, as received: [text] for a text, [caption] for a photo, null when it is not valid as that. */
class PeerEdit(
    val eventId: ByteArray,
    val target: ByteArray,
    val sender: ByteArray,
    val version: Long,
    val text: String?,
    val receivedAtMs: Long,
    val caption: String? = null,
)
