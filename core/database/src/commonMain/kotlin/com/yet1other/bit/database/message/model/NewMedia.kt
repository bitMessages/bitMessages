package com.yet1other.bit.database.message.model

/**
 * Content in parts (ADR-040 amendment 1): what the bubble needs, stored with the message. [codec], [durationMs] and
 * [waveform] are set for audio only, [photo] for a photo only.
 */
class NewMedia(
    val mime: String,
    val size: Int,
    val parts: Int,
    val sha256: ByteArray,
    val codec: Int? = null,
    val durationMs: Long? = null,
    val waveform: ByteArray? = null,
    val photo: NewPhoto? = null,
)
