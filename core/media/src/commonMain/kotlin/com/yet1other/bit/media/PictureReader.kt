package com.yet1other.bit.media

/** The phone's own picture codecs. Any function may throw. */
internal fun interface PictureReader {
    /**
     * The picture at [path] upright, in sRGB, on white, its longest side at most [maxSide], and never larger than it
     * is; null: none.
     */
    fun read(path: String, maxSide: Int): Picture?
}
