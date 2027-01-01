package com.yet1other.bit.messaging.call.sound

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.mesh.wire.TalkFrame

/**
 * What one sealed frame has inside (ADR-065): who speaks, one bit for each place of a group call, a byte that is 0
 * until it gets a meaning, and three Opus frames of [FRAME_SIZE] bytes. Always the same size.
 */
internal class TalkPacket(val speaking: Int, val frames: List<ByteArray>) {
    fun encode(): ByteArray {
        val bytes = ByteArray(TalkFrame.PLAIN_SIZE)
        bytes[0] = speaking.toByte()
        frames.forEachIndexed { i, frame -> frame.copyInto(bytes, HEAD + i * FRAME_SIZE) }
        return bytes
    }

    companion object {
        private const val HEAD = 2
        const val FRAME_SIZE = (TalkFrame.PLAIN_SIZE - HEAD) / CallLimits.FRAMES_PER_PACKET

        fun decode(bytes: ByteArray): TalkPacket =
            TalkPacket(
                bytes[0].toInt() and 0xFF,
                List(CallLimits.FRAMES_PER_PACKET) {
                    bytes.copyOfRange(HEAD + it * FRAME_SIZE, HEAD + (it + 1) * FRAME_SIZE)
                },
            )
    }
}
