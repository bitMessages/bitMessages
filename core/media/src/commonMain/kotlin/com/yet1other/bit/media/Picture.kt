package com.yet1other.bit.media

/** A decoded picture; its memory is held until [close]. */
internal interface Picture : AutoCloseable {
    val width: Int
    val height: Int

    /** A new one, the longest side [maxSide]. */
    fun smaller(maxSide: Int): Picture

    /** As the phone writes it, with whatever it adds. [quality] 1..100. */
    fun jpeg(quality: Int): ByteArray?

    fun pixels(): Pixels
}
