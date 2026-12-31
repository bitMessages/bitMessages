package com.yet1other.bit.transport.frame

import com.yet1other.bit.transport.Channel
import kotlinx.io.Buffer
import kotlinx.io.readByteArray

/**
 * Inbound segments of one link direction. A sequence gap or a malformed segment drops the frame in progress and waits
 * for the next first segment, so one lost write costs one frame, never the link.
 */
class SegmentReassembler {
    private var expectedSeq: Int? = null
    private var channel: Channel? = null
    private var length = 0
    private var buffer: Buffer? = null

    /** Frames dropped because of gaps or bad segments. */
    var dropped: Long = 0
        private set

    fun add(segment: ByteArray): Frame? {
        if (segment.isEmpty()) return null
        val header = segment[0].toInt() and 0xFF
        val first = header and 0x80 != 0
        val last = header and 0x40 != 0
        val seq = header and 0x3F
        val gap = expectedSeq != null && seq != expectedSeq
        expectedSeq = (seq + 1) and 0x3F

        if (first) {
            if (buffer != null) dropped++
            if (segment.size < 4) return reset()
            val ch = Channel.of(segment[1].toInt() and 0xFF) ?: return reset()
            val len = ((segment[2].toInt() and 0xFF) shl 8) or (segment[3].toInt() and 0xFF)
            if (len > Segments.MAX_FRAME) return reset()
            channel = ch
            length = len
            buffer = Buffer().apply { write(segment, 4, segment.size) }
        } else {
            val current = buffer ?: return null // waiting for a first segment
            if (gap) return reset()
            current.write(segment, 1, segment.size)
        }
        val current = buffer!!
        return when {
            current.size > length -> reset()
            current.size == length.toLong() && last -> Frame(channel!!, current.readByteArray()).also { buffer = null }
            last -> reset() // last segment but the frame is short
            else -> null
        }
    }

    private fun reset(): Frame? {
        dropped++
        buffer = null
        channel = null
        return null
    }
}
