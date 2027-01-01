package com.yet1other.bit.audio.call

import com.yet1other.bit.domain.audio.SpeechFormat
import com.yet1other.bit.domain.audio.call.CallAudio
import kotlinx.coroutines.delay

/**
 * Whether the codec of this phone makes frames of exactly the size that [bitRate] means, and reads them. A phone whose
 * encoder ignores the constant rate must not take a call: the packets have one size.
 */
internal suspend fun CallAudio.makesFrames(bitRate: Int): Boolean {
    val encoder = encoder(bitRate) ?: return false
    val decoder = decoder()
    try {
        if (decoder == null) return false
        val silence = ShortArray(SpeechFormat.FRAME_SAMPLES)
        val size = bitRate * SpeechFormat.FRAME_MS / 1_000 / Byte.SIZE_BITS
        var right = 0
        var heard = false
        repeat(TRIES) {
            val frame = encoder.encode(silence)
            if (frame != null) {
                if (frame.size != size) return false
                right++
                heard = decoder.decode(frame) != null || heard
            }
            if (right >= ENOUGH && heard) return true
            delay(PAUSE_MS)
        }
        return false
    } finally {
        encoder.close()
        decoder?.close()
    }
}

private const val TRIES = 100
private const val ENOUGH = 3
private const val PAUSE_MS = 5L
