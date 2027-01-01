package com.yet1other.bit.mesh.wire

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.bytes
import com.yet1other.bit.common.bytes.decodeTotal
import com.yet1other.bit.common.bytes.malformed
import com.yet1other.bit.common.bytes.u8
import com.yet1other.bit.common.call.CallLimits
import kotlinx.io.Buffer
import kotlinx.io.readByteArray

/**
 * The payload of a LIVE_VOICE: one phone speaks to everybody near. Signed by the speaker and not encrypted, as a
 * LIVE_MESSAGE. All packets of a talk have its random [talkId]. Each starts with the id (8), the kind (1) and the
 * number (3).
 *
 * A Start and an End go to everybody, as a text does. A Sound goes only to neighbors that asked for it, and fits one
 * segment of a link with its header and its signature.
 */
sealed class LiveVoice(val talkId: Long, private val kind: Int, private val number: Int, private val body: ByteArray) :
    SignedBroadcast {
    /** The talk begins, at the time of the packet. [codec]: of all its sound. */
    class Start(talkId: Long, val codec: Int) : LiveVoice(talkId, START, 0, byteArrayOf(codec.toByte()))

    /** [number] counts from 0. [sound]: three Opus frames, 60 ms. */
    class Sound(talkId: Long, val number: Int, val sound: ByteArray) : LiveVoice(talkId, SOUND, number, sound) {
        init {
            require(number in 0 until PACKETS && sound.size == SOUND_SIZE) { "a packet of a turn, $SOUND_SIZE B" }
        }
    }

    class End(talkId: Long) : LiveVoice(talkId, END, 0, ByteArray(0))

    override val type: PacketType
        get() = PacketType.LiveVoice

    override fun encode(): ByteArray =
        Buffer()
            .apply {
                writeLong(talkId)
                writeInt((kind shl NUMBER_BITS) or number)
                write(body)
            }
            .readByteArray()

    override fun toString(): String = "LiveVoice(${this::class.simpleName})"

    companion object {
        /** Opus, mono, 9.6 kbit/s with a constant rate. */
        const val OPUS = 1
        const val SOUND_SIZE = 72

        /** In the longest turn. */
        const val PACKETS = (CallLimits.LIVE_TURN_MS / CallLimits.PACKET_MS).toInt()

        private const val START = 1
        private const val SOUND = 2
        private const val END = 3
        private const val NUMBER_BITS = 24

        /** By its kind alone; the rest is checked by [decode]. */
        fun isSound(packet: MeshPacket): Boolean =
            packet.type == PacketType.LiveVoice && packet.payload.getOrNull(Long.SIZE_BYTES)?.toInt() == SOUND

        fun decode(bytes: ByteArray): Decoded<LiveVoice> =
            decodeTotal(bytes) {
                if (bytes.size < Long.SIZE_BYTES + Int.SIZE_BYTES) malformed("too short")
                val talkId = readLong()
                val head = readInt()
                val number = head and ((1 shl NUMBER_BITS) - 1)
                when (head ushr NUMBER_BITS) {
                    START if number == 0 -> Start(talkId, u8("codec"))
                    SOUND if number < PACKETS -> Sound(talkId, number, bytes(SOUND_SIZE, "sound"))
                    END if number == 0 -> End(talkId)
                    else -> malformed("live voice")
                }
            }
    }
}
