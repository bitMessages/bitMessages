package com.yet1other.bit.database.message.model

/** This phone's whole reaction set on one message, to store and send (ADR draft 2026-12-11). */
class OwnReactions(
    val eventId: ByteArray,
    val target: ByteArray,
    val emoji: List<String>,
    val nowMs: Long,
    val expiresAtMs: Long,
)
