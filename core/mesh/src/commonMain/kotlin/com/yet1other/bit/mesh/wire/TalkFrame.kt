package com.yet1other.bit.mesh.wire

import kotlinx.io.Buffer
import kotlinx.io.readByteArray

/**
 * The payload of a TALK_FRAME (ADR-047 §4): 60 ms of sound of the call [talkId], encrypted by the phone that speaks.
 * [seq] counts from 0, as an unsigned number. [sealed]: [PLAIN_SIZE] bytes and their tag. Every frame of every call has
 * the same size, so nobody learns from it who speaks.
 */
class TalkFrame(val talkId: Long, val seq: Int, val sealed: ByteArray) {
    init {
        require(sealed.size == SEALED_SIZE) { "a sealed frame is $SEALED_SIZE bytes" }
    }

    fun encode(): ByteArray =
        Buffer()
            .apply {
                writeLong(talkId)
                writeInt(seq)
                write(sealed)
            }
            .readByteArray()

    override fun toString(): String = "TalkFrame(seq=${seq.toUInt()})"

    companion object {
        /** Who speaks (1), reserved (1), three Opus frames of 30 bytes. */
        const val PLAIN_SIZE = 92
        private const val TAG_SIZE = 16
        const val SEALED_SIZE = PLAIN_SIZE + TAG_SIZE
        private const val SIZE = 8 + 4 + SEALED_SIZE

        /** All that a phone can check without the key: type, flags, size, and that it comes from the speaker itself. */
        fun of(packet: MeshPacket): TalkFrame? =
            packet.payload
                .takeIf {
                    packet.type == PacketType.TalkFrame &&
                        packet.recipient != null &&
                        packet.signature == null &&
                        !packet.padded &&
                        packet.hops == 0 &&
                        it.size == SIZE
                }
                ?.let { Buffer().apply { write(it) } }
                ?.run { TalkFrame(readLong(), readInt(), readByteArray()) }
    }
}
