package com.yet1other.bit.media

/**
 * The JPEG a phone's own encoder wrote, without what the encoder adds (its JFIF header, EXIF, a colour profile, a gain
 * map after the end). It only leaves out: whether the rest is clean is for [JpegCheck]. Null when it cannot be read as
 * segments.
 */
internal fun stripped(jpeg: ByteArray): ByteArray? {
    if (jpeg.size < 2 || jpeg.marker(0) != JpegMarker.START) return null
    val kept = ByteArray(PLAIN_JFIF.size + jpeg.size)
    PLAIN_JFIF.copyInto(kept)
    var size = PLAIN_JFIF.size
    var at = 2
    while (true) {
        val marker = jpeg.marker(at) ?: return null
        if (marker == JpegMarker.END) {
            jpeg.copyInto(kept, size, at, at + 2)
            return kept.copyOf(size + 2)
        }
        if (at + 4 > jpeg.size) return null
        val length = ((jpeg[at + 2].toInt() and 0xFF) shl 8) or (jpeg[at + 3].toInt() and 0xFF)
        var end = at + 2 + length
        if (length < 2 || end > jpeg.size) return null
        if (marker == JpegMarker.SCAN) end = JpegMarker.endOfScan(jpeg, end)
        if (marker !in APPLICATION && marker != COMMENT) {
            jpeg.copyInto(kept, size, at, end)
            size += end - at
        }
        at = end
    }
}

private fun ByteArray.marker(at: Int): Int? =
    if (at + 2 <= size && this[at] == 0xFF.toByte()) this[at + 1].toInt() and 0xFF else null

private val APPLICATION = 0xE0..0xEF
private const val COMMENT = 0xFE

/**
 * The start, then "JFIF" 1.1 with square pixels: it says that the colours are YCbCr, and nothing of where the file
 * comes from.
 */
private val PLAIN_JFIF =
    byteArrayOf(-1, 0xD8.toByte(), -1, 0xE0.toByte(), 0, 16, 0x4A, 0x46, 0x49, 0x46, 0, 1, 1, 0, 0, 1, 0, 1, 0, 0)
