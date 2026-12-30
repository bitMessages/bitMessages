package com.yet1other.bit.media

class JpegSize(val width: Int, val height: Int)

/**
 * Whether a JPEG holds a picture and nothing else (ADR-049 §2), by a list of what may be there: one plain JFIF header
 * without a thumbnail, tables of the exact size they claim, one baseline or progressive frame of one or three
 * components, its scans with their restart markers, and the end. EXIF, a place, a comment, a colour profile or a second
 * picture is refused because it is not on the list. It reads bytes from strangers: one pass, nothing copied. It does
 * not decode: a file that passes can still be no picture, or have bytes in a scan that no pixel uses.
 */
object JpegCheck {
    /**
     * More would be a trap: a decoder goes over the whole picture once per scan, and one may take a few bytes. libjpeg
     * writes 10.
     */
    const val MAX_SCANS = 32

    /** The size the frame claims, for the caller to refuse before it decodes; null: not a clean JPEG. */
    fun sizeOf(jpeg: ByteArray): JpegSize? = Reader(jpeg).read()

    private class Reader(private val jpeg: ByteArray) {
        private var at = 0
        private var frame: Frame? = null
        private var scans = 0

        private class Frame(val size: JpegSize, val components: Set<Int>, val progressive: Boolean)

        fun read(): JpegSize? {
            if (marker() != JpegMarker.START) return null
            var first = true
            while (true) {
                val marker = marker()
                if (marker == JpegMarker.END) return frame?.size.takeIf { at == jpeg.size && scans > 0 }
                val end = at + (u16(at) ?: return null)
                // The length counts its own two bytes.
                if (end < at + 2 || end > jpeg.size) return null
                val from = at + 2
                val good =
                    when (marker) {
                        JpegMarker.JFIF -> first && isPlainJfif(from, end)
                        JpegMarker.QUANTIZATION -> isTables(from, end, ::quantizationSize)
                        JpegMarker.HUFFMAN -> isTables(from, end, ::huffmanSize)
                        JpegMarker.RESTART_INTERVAL -> end - from == 2
                        JpegMarker.BASELINE,
                        JpegMarker.PROGRESSIVE -> readFrame(from, end, progressive = marker == JpegMarker.PROGRESSIVE)
                        JpegMarker.SCAN -> isScan(from, end) && ++scans <= MAX_SCANS
                        else -> false
                    }
                if (!good) return null
                at = if (marker == JpegMarker.SCAN) JpegMarker.endOfScan(jpeg, end) else end
                first = false
            }
        }

        private fun u8(index: Int) = jpeg[index].toInt() and 0xFF

        private fun u16(index: Int): Int? = if (index + 2 > jpeg.size) null else (u8(index) shl 8) or u8(index + 1)

        /** The second byte of the marker that must be here, -1 when there is none. */
        private fun marker(): Int {
            if (at + 2 > jpeg.size || u8(at) != 0xFF) return -1
            return u8(at + 1).also { at += 2 }
        }

        /** "JFIF" 0, version 1.x, units, two densities, a thumbnail of 0 x 0. */
        private fun isPlainJfif(from: Int, end: Int): Boolean =
            end - from == JFIF_SIZE &&
                JFIF.indices.all { jpeg[from + it] == JFIF[it] } &&
                u8(from + 5) == 1 &&
                u8(from + 7) <= 2 &&
                u8(from + 12) == 0 &&
                u8(from + 13) == 0

        /** One or more tables that fill the segment exactly. [size] of the one at an index, null when it is none. */
        private fun isTables(from: Int, end: Int, size: (from: Int, end: Int) -> Int?): Boolean {
            var table = from
            while (table < end) table += size(table, end) ?: return false
            return table == end && end > from
        }

        /** Precision of 8 or 16 bits and number 0..3, then 64 values. */
        private fun quantizationSize(from: Int, end: Int): Int? =
            when (u8(from)) {
                in 0x00..0x03 -> 65
                in 0x10..0x13 -> 129
                else -> null
            }

        /** Class 0..1 and number 0..3, how many codes there are of each length 1..16, then that many symbols. */
        private fun huffmanSize(from: Int, end: Int): Int? {
            if (u8(from) and 0xEC != 0 || from + 17 > end) return null
            val codes = (1..16).sumOf { u8(from + it) }
            return if (codes <= 256) 17 + codes else null
        }

        private fun readFrame(from: Int, end: Int, progressive: Boolean): Boolean {
            if (frame != null || end - from < 6 || u8(from) != 8) return false
            val height = u16(from + 1) ?: return false
            val width = u16(from + 3) ?: return false
            val count = u8(from + 5)
            // A height of 0 would mean that it follows after the scan. Four components are for print.
            if (width == 0 || height == 0 || (count != 1 && count != 3) || end - from != 6 + 3 * count) return false
            val components = (0 until count).map { from + 6 + 3 * it }
            if (components.any { u8(it + 1) shr 4 !in 1..4 || u8(it + 1) and 0xF !in 1..4 || u8(it + 2) > 3 })
                return false
            val ids = components.mapTo(HashSet()) { u8(it) }
            frame = Frame(JpegSize(width, height), ids, progressive)
            return ids.size == count
        }

        private fun isScan(from: Int, end: Int): Boolean {
            val frame = frame ?: return false
            val count = if (end > from) u8(from) else return false
            if (count !in 1..frame.components.size || end - from != 4 + 2 * count) return false
            val ids = (0 until count).mapTo(HashSet()) { u8(from + 1 + 2 * it) }
            if (ids.size != count || !frame.components.containsAll(ids)) return false
            val first = u8(end - 3)
            val last = u8(end - 2)
            return if (frame.progressive) first <= last && last <= 63 else first == 0 && last == 63 && u8(end - 1) == 0
        }
    }

    private const val JFIF_SIZE = 14
    private val JFIF = byteArrayOf(0x4A, 0x46, 0x49, 0x46, 0)
}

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
