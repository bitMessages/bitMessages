package com.yet1other.bit.database.message.model

/**
 * The new text of this phone's own message (ADR-048): [text] if it is a text, [caption] if it is a photo ("" takes it
 * away). Null: what the user wrote is not valid as that. [eventId]: of the EDIT event, if one is needed.
 */
class OwnEdit(
    val chatId: Long,
    val target: ByteArray,
    val text: String?,
    val eventId: ByteArray,
    val nowMs: Long,
    val expiresAtMs: Long,
    val caption: String? = null,
)
