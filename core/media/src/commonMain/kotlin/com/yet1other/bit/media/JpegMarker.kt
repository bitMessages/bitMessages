package com.yet1other.bit.media

/** The second bytes of the markers this module knows; the first one is always 0xFF. */
internal object JpegMarker {
    const val START = 0xD8
    const val END = 0xD9
    const val JFIF = 0xE0
    const val QUANTIZATION = 0xDB
    const val HUFFMAN = 0xC4
    const val RESTART_INTERVAL = 0xDD
    const val BASELINE = 0xC0
    const val PROGRESSIVE = 0xC2
    const val SCAN = 0xDA

    /**
     * Where the next marker is, from inside the data of a scan: in it 0xFF stands only before 0 (the byte itself) and
     * 0xD0..0xD7 (a restart). The size of [jpeg] when none comes.
     */
    fun endOfScan(jpeg: ByteArray, from: Int): Int {
        var at = from
        while (at < jpeg.size) {
            if (jpeg[at] != 0xFF.toByte()) {
                at++
                continue
            }
            val next = if (at + 1 < jpeg.size) jpeg[at + 1].toInt() and 0xFF else return jpeg.size
            if (next != 0 && next !in 0xD0..0xD7) return at
            at += 2
        }
        return jpeg.size
    }
}
