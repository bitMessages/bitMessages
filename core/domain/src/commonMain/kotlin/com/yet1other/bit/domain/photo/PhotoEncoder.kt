package com.yet1other.bit.domain.photo

/** Makes a picked picture small enough to send (ADR-049 §2). */
interface PhotoEncoder {
    /**
     * Reads the picture at [path], a copy in the app's own cache that the caller deletes, and never changes it. The
     * result is turned upright, sRGB, at most [Photo.MAX_BYTES], and holds nothing but the picture: no place, camera or
     * time.
     */
    suspend fun encode(path: String): PhotoResult
}

sealed interface PhotoResult {
    data class Done(val photo: Photo) : PhotoResult

    /** Not a picture this phone can read, or it cannot be made small or clean enough. Nothing may be sent. */
    data object Unreadable : PhotoResult
}

/** A JPEG ready to send. [blurhash] is what a bubble shows until the picture is there. */
class Photo(val jpeg: ByteArray, val width: Int, val height: Int, val blurhash: String) {
    init {
        require(jpeg.size in 1..MAX_BYTES) { "at most $MAX_BYTES B" }
        require(width in 1..MAX_SIDE && height in 1..MAX_SIDE) { "sides of 1..$MAX_SIDE px" }
    }

    companion object {
        const val MAX_BYTES = 128 * 1024

        /** The longest side of a photo this app sends, in pixels. */
        const val MAX_SIDE = 1_280
    }
}
