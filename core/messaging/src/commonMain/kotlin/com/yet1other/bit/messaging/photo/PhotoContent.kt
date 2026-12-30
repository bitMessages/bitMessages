package com.yet1other.bit.messaging.photo

import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.domain.chat.MessageText
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.photo.PhotoLimits
import com.yet1other.bit.media.JpegCheck
import com.yet1other.bit.messaging.inner.InnerPayload

/** The rules for a photo on both sides (ADR-049 §2). */
object PhotoContent {
    /** [content] is one clean JPEG, nothing else in it, and its frame has the size that was claimed. */
    fun isPhoto(content: ByteArray, width: Int, height: Int): Boolean =
        JpegCheck.sizeOf(content)?.let { it.width == width && it.height == height } == true

    /**
     * An album this phone may send or keep: 1..[PhotoLimits.MAX_ALBUM] clean JPEGs of the size they claim, with a blur
     * the wire takes.
     */
    fun isAlbum(photos: List<Photo>): Boolean =
        photos.size in 1..PhotoLimits.MAX_ALBUM &&
            photos.all { photo ->
                isPhoto(photo.jpeg, photo.width, photo.height) &&
                    runCatching { InnerPayload.Photo(photo.width, photo.height, photo.blurhash) }.isSuccess
            }

    /** The id of an album of [count] photos, random so that it names nothing else; null for a photo alone. */
    fun albumId(count: Int, random: RandomBytes): Long? =
        if (count == 1) null
        else random.next(Long.SIZE_BYTES).fold(0L) { id, byte -> (id shl 8) or (byte.toLong() and 0xFF) }

    /** The caption to keep: "" for none, null for one that is too long. */
    fun caption(raw: String): String? =
        if (raw.isBlank()) "" else MessageText.normalize(raw, PhotoLimits.MAX_CAPTION_BYTES)

    /** Cut anywhere: unlike a voice note, no part shows alone. */
    fun split(jpeg: ByteArray): List<ByteArray> =
        (jpeg.indices step InnerPayload.MAX_PART_BYTES).map {
            jpeg.copyOfRange(it, minOf(it + InnerPayload.MAX_PART_BYTES, jpeg.size))
        }
}
