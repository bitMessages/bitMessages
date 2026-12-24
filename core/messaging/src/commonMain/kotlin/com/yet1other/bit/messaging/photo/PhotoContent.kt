package com.yet1other.bit.messaging.photo

import com.yet1other.bit.domain.chat.MessageText
import com.yet1other.bit.domain.photo.PhotoLimits
import com.yet1other.bit.media.JpegCheck
import com.yet1other.bit.messaging.inner.InnerPayload

/** The rules for a photo on both sides (ADR-049 §2). */
object PhotoContent {
    /** [content] is one clean JPEG, nothing else in it, and its frame has the size that was claimed. */
    fun isPhoto(content: ByteArray, width: Int, height: Int): Boolean =
        JpegCheck.sizeOf(content)?.let { it.width == width && it.height == height } == true

    /** The caption to keep: "" for none, null for one that is too long. */
    fun caption(raw: String): String? = if (raw.isBlank()) "" else MessageText.normalize(raw, PhotoLimits.MAX_CAPTION_BYTES)

    /** Cut anywhere: unlike a voice note, no part shows alone. */
    fun split(jpeg: ByteArray): List<ByteArray> =
        (jpeg.indices step InnerPayload.MAX_PART_BYTES).map { jpeg.copyOfRange(it, minOf(it + InnerPayload.MAX_PART_BYTES, jpeg.size)) }
}
