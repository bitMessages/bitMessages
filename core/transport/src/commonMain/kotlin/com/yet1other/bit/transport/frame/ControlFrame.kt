package com.yet1other.bit.transport.frame

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.bytes
import com.yet1other.bit.common.bytes.decodeTotal
import com.yet1other.bit.common.bytes.malformed
import com.yet1other.bit.common.bytes.s32
import com.yet1other.bit.common.bytes.s64
import com.yet1other.bit.common.bytes.u16
import com.yet1other.bit.common.bytes.u8
import com.yet1other.bit.transport.PeerId
import kotlinx.io.Buffer
import kotlinx.io.readByteArray

/**
 * Control frames on channel 0 (architecture §5.2). M1: hello, keepalive, close; M2: ack; M3: announce request; files:
 * credit; calls: speech want.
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

    /**
     * SPEECH_WANT: "send me the sound of the Live talk [talkId]" or, with [on] false, "stop". Sound goes only over
     * links that asked for it. An older build drops it as malformed and its link stays.
     */
    data class SpeechWant(val talkId: Long, val on: Boolean) : ControlFrame

    companion object {
        const val NONCE_SIZE = 16
        internal const val HELLO_CODE = 0x01
        private const val HELLO = HELLO_CODE
        private const val KEEPALIVE = 0x02
        private const val CREDIT = 0x03
        private const val CLOSE = 0x04
        private const val ACK = 0x05
        private const val ANNOUNCE_REQUEST = 0x06
        private const val SPEECH_WANT = 0x07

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
                        is SpeechWant -> {
                            writeByte(SPEECH_WANT.toByte())
                            writeLong(frame.talkId)
                            writeByte(if (frame.on) 1 else 0)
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
                    SPEECH_WANT ->
                        SpeechWant(
                            talkId = s64("talkId"),
                            on =
                                when (u8("on")) {
                                    0 -> false
                                    1 -> true
                                    else -> malformed("on")
                                },
                        )
                    else -> malformed("control code")
                }
            }
    }
}
