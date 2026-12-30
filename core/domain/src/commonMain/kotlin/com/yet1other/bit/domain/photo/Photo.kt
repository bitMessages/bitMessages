package com.yet1other.bit.domain.photo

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
