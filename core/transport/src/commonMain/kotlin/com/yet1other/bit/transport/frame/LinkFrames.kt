package com.yet1other.bit.transport.frame

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.bytes
import com.yet1other.bit.common.bytes.decodeTotal
import com.yet1other.bit.common.bytes.malformed
import com.yet1other.bit.common.bytes.s32
import com.yet1other.bit.common.bytes.s64
import com.yet1other.bit.common.bytes.u16
import com.yet1other.bit.common.bytes.u8
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.PeerId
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

/** A frame put back together from segments. */
class Frame(val channel: Channel, val bytes: ByteArray)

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

/**
 * Control frames on channel 0 (architecture §5.2). M1: hello, keepalive, close; M2: ack; M3: announce request; files:
 * credit.
 */
sealed interface ControlFrame {
    data class Hello(
        val protoMin: Int,
        val protoMax: Int,
        val peerIdHint: PeerId,
        val linkNonce: ByteArray,
        val l2capPsm: Int,
        val maxFrame: Int,
    ) : ControlFrame {
        init {
            require(linkNonce.size == NONCE_SIZE) { "link nonce is 16 bytes" }
        }

        override fun equals(other: Any?) =
            other is Hello &&
                protoMin == other.protoMin &&
                protoMax == other.protoMax &&
                peerIdHint == other.peerIdHint &&
                linkNonce.contentEquals(other.linkNonce) &&
                l2capPsm == other.l2capPsm &&
                maxFrame == other.maxFrame

        override fun hashCode() = peerIdHint.hashCode() * 31 + linkNonce.contentHashCode()
    }

    data object KeepAlive : ControlFrame

    data class Close(val reason: CloseReason) : ControlFrame

    /**
     * LINK_ACK (ADR-028): hop ack of mesh packets received on this link, by packet id. [epoch]: the session in which
     * the recipient opened them; 0 = custody only (a relay).
     */
    data class Ack(val epoch: Int, val packetIds: List<Long>) : ControlFrame {
        init {
            require(packetIds.size in 1..MAX_ACK_IDS) { "1 to $MAX_ACK_IDS packet ids" }
        }
    }

    /**
     * ANNOUNCE_REQUEST (ADR-033 §7): "send the announce of [peerId]" on this link. Sent when a LIVE_MESSAGE comes from
     * a sender whose announce we have not accepted; a phone answers for its own `PeerId`.
     */
    data class AnnounceRequest(val peerId: PeerId) : ControlFrame

    /**
     * LINK_CREDIT (ADR-049): [totalBytes] of Bulk frames may be sent since this link came up, frames sent before
     * included. A total, not a step, so a lost one is healed by the next. Unsigned 32 bits on the wire.
     */
    data class Credit(val totalBytes: Long) : ControlFrame {
        init {
            require(totalBytes in 0..MAX_CREDIT) { "credit is an unsigned 32-bit total" }
        }
    }

    companion object {
        const val NONCE_SIZE = 16
        internal const val HELLO_CODE = 0x01
        private const val HELLO = HELLO_CODE
        private const val KEEPALIVE = 0x02
        private const val CREDIT = 0x03
        private const val CLOSE = 0x04
        private const val ACK = 0x05
        private const val ANNOUNCE_REQUEST = 0x06

        /** Packet ids per LINK_ACK frame. */
        const val MAX_ACK_IDS = 32

        /** The highest total of a LINK_CREDIT. */
        const val MAX_CREDIT = 0xFFFF_FFFFL

        fun encode(frame: ControlFrame): ByteArray =
            Buffer()
                .apply {
                    when (frame) {
                        is Hello -> {
                            writeByte(HELLO.toByte())
                            writeByte(frame.protoMin.toByte())
                            writeByte(frame.protoMax.toByte())
                            writeLong(frame.peerIdHint.value)
                            write(frame.linkNonce)
                            writeShort(frame.l2capPsm.toShort())
                            writeShort(frame.maxFrame.toShort())
                        }
                        KeepAlive -> writeByte(KEEPALIVE.toByte())
                        is Close -> {
                            writeByte(CLOSE.toByte())
                            writeByte(frame.reason.code.toByte())
                        }
                        is Ack -> {
                            writeByte(ACK.toByte())
                            writeInt(frame.epoch)
                            writeByte(frame.packetIds.size.toByte())
                            frame.packetIds.forEach { writeLong(it) }
                        }
                        is AnnounceRequest -> {
                            writeByte(ANNOUNCE_REQUEST.toByte())
                            writeLong(frame.peerId.value)
                        }
                        is Credit -> {
                            writeByte(CREDIT.toByte())
                            writeInt(frame.totalBytes.toInt())
                        }
                    }
                }
                .readByteArray()

        /** Unknown codes are malformed. */
        fun decode(bytes: ByteArray): Decoded<ControlFrame> =
            decodeTotal(bytes) {
                when (u8("control code")) {
                    HELLO ->
                        Hello(
                            protoMin = u8("protoMin"),
                            protoMax = u8("protoMax"),
                            peerIdHint = PeerId(s64("peerIdHint")),
                            linkNonce = bytes(NONCE_SIZE, "linkNonce"),
                            l2capPsm = u16("l2capPsm"),
                            maxFrame = u16("maxFrame"),
                        )
                    KEEPALIVE -> KeepAlive
                    CREDIT -> Credit(s32("bulkBytes").toLong() and MAX_CREDIT)
                    CLOSE -> Close(CloseReason.of(u8("reason")))
                    ACK -> {
                        val epoch = s32("epoch")
                        val count = u8("ack count")
                        if (count !in 1..MAX_ACK_IDS) malformed("ack count")
                        Ack(epoch, List(count) { s64("packetId") })
                    }
                    ANNOUNCE_REQUEST -> AnnounceRequest(PeerId(s64("peerId")))
                    else -> malformed("control code")
                }
            }
    }
}

enum class CloseReason(val code: Int) {
    Other(0),
    Duplicate(1),
    Busy(2),
    Version(3),
    Shutdown(4);

    companion object {
        fun of(code: Int): CloseReason = entries.firstOrNull { it.code == code } ?: Other
    }
}
