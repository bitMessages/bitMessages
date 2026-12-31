package com.yet1other.bit.transport.frame

import com.yet1other.bit.transport.Channel
import kotlinx.io.Buffer
import kotlinx.io.readByteArray

/**
 * GATT segments of architecture §5.2. Segment header: `F L C C C C C C` (first, last, 6-bit sequence that wraps). A
 * first segment then carries `channel(1) length(2)`. Frames of one direction are never interleaved.
 */
object Segments {
    const val MAX_FRAME = 2_048
    private const val FIRST = 0x80
    private const val LAST = 0x40
    private const val SEQ_MASK = 0x3F
    private const val FIRST_HEADER = 4

    /** The smallest ATT payload (MTU 23): one header byte plus three of frame header leave 16 for data. */
    const val MIN_SEGMENT = 20

    /**
     * Whether [segment] starts a LINK_HELLO frame: its channel (byte 1) is Control and the frame's first byte (byte 4)
     * is the hello code. Null for a segment that starts no frame (a continuation). ADR-031, B2.
     */
    fun startsHello(segment: ByteArray): Boolean? {
        if (segment.isEmpty() || segment[0].toInt() and FIRST == 0) return null
        return segment.size > FIRST_HEADER &&
            segment[1].toInt() == Channel.Control.code &&
            segment[FIRST_HEADER].toInt() == ControlFrame.HELLO_CODE
    }

    /** Splits one frame; [firstSeq] is the sender's next sequence number. Returns the segments in order. */
    fun split(channel: Channel, frame: ByteArray, maxSegment: Int, firstSeq: Int): List<ByteArray> {
        require(frame.size <= MAX_FRAME) { "frame over $MAX_FRAME B" }
        require(maxSegment >= MIN_SEGMENT) { "segment under $MIN_SEGMENT B" }
        val out = ArrayList<ByteArray>()
        var offset = 0
        var seq = firstSeq
        val firstData = minOf(frame.size, maxSegment - FIRST_HEADER)
        out +=
            Buffer()
                .apply {
                    val last = firstData == frame.size
                    writeByte((FIRST or (if (last) LAST else 0) or (seq and SEQ_MASK)).toByte())
                    writeByte(channel.code.toByte())
                    writeShort(frame.size.toShort())
                    write(frame, 0, firstData)
                }
                .readByteArray()
        offset += firstData
        while (offset < frame.size) {
            seq++
            val size = minOf(frame.size - offset, maxSegment - 1)
            val last = offset + size == frame.size
            out +=
                Buffer()
                    .apply {
                        writeByte(((if (last) LAST else 0) or (seq and SEQ_MASK)).toByte())
                        write(frame, offset, offset + size)
                    }
                    .readByteArray()
            offset += size
        }
        return out
    }
}
