package com.yet1other.bit.messaging.call.sound

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.domain.audio.SpeechFormat
import com.yet1other.bit.domain.audio.call.FrameDecoder
import com.yet1other.bit.domain.audio.call.FrameEncoder
import com.yet1other.bit.mesh.wire.TalkFrame

/** Both directions of the sound with one phone. Used by one coroutine at a time; [close] zeroes its keys. */
internal class LegSound(
    private val cipher: TalkCipher,
    private val encoder: FrameEncoder,
    private val decoder: FrameDecoder,
    /** Of the peer in the call of a group that this phone hosts; null: no such call. */
    val place: Int?,
    now: Long,
) {
    private val buffer = JitterBuffer()
    private val gaps = GapFiller()
    private val ready = ArrayList<ByteArray>(CallLimits.FRAMES_PER_PACKET)

    var heard = false
        private set

    /** The last sound of the peer, or the beginning. */
    var heardAtMs = now
        private set

    var weak = false

    /** Who speaks, as the peer says. */
    var speaking = 0
        private set

    /** False: not from the peer, or heard before. */
    fun received(frame: TalkFrame, now: Long): Boolean {
        val packet = TalkPacket.decode(cipher.open(frame) ?: return false)
        heard = true
        heardAtMs = now
        speaking = packet.speaking
        buffer.put(frame.seq.toUInt().toLong(), packet.frames)
        return true
    }

    /** The next 20 ms of the peer. */
    fun pull(): ShortArray {
        val taken = buffer.next() as? JitterBuffer.Taken.Frame ?: return gaps.fill()
        val pcm = decoder.decode(taken.bytes)?.takeIf { it.size == SpeechFormat.FRAME_SAMPLES } ?: return gaps.fill()
        gaps.heard(pcm)
        return pcm
    }

    /** Takes 20 ms for the peer. Not null each time a packet is full. */
    fun push(pcm: ShortArray, speaking: Int): TalkFrame? {
        ready += encoder.encode(pcm)?.takeIf { it.size == TalkPacket.FRAME_SIZE } ?: return null
        if (ready.size < CallLimits.FRAMES_PER_PACKET) return null
        val sealed = cipher.seal(TalkPacket(speaking, ready).encode())
        ready.clear()
        return sealed
    }

    fun close() {
        cipher.close()
        encoder.close()
        decoder.close()
    }
}
