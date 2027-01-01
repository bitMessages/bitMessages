package com.yet1other.bit.audio.call

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.yet1other.bit.domain.audio.SpeechFormat

/** An AudioTrack with room for a few frames, already playing silence, so that the first voice does not wait. */
internal class SpeechSpeaker private constructor(private val track: AudioTrack) {

    /** Never waits: what finds no room is dropped. */
    fun play(frame: ShortArray) {
        track.write(frame, 0, frame.size, AudioTrack.WRITE_NON_BLOCKING)
    }

    fun close() = track.release()

    companion object {
        private const val CHANNEL = AudioFormat.CHANNEL_OUT_MONO
        private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
        private const val FRAMES = 4

        /** Null: the phone gave none. */
        fun of(attributes: AudioAttributes): SpeechSpeaker? {
            val minimum = AudioTrack.getMinBufferSize(SpeechFormat.SAMPLE_RATE, CHANNEL, ENCODING)
            if (minimum <= 0) return null
            val format =
                AudioFormat.Builder()
                    .setSampleRate(SpeechFormat.SAMPLE_RATE)
                    .setChannelMask(CHANNEL)
                    .setEncoding(ENCODING)
                    .build()
            val size = maxOf(minimum, FRAMES * SpeechFormat.FRAME_SAMPLES * Short.SIZE_BYTES)
            val track =
                try {
                    AudioTrack.Builder()
                        .setAudioAttributes(attributes)
                        .setAudioFormat(format)
                        .setBufferSizeInBytes(size)
                        .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                        .build()
                } catch (_: UnsupportedOperationException) {
                    return null
                }
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                return null
            }
            track.play()
            // It begins once the buffer is full.
            track.write(ShortArray(size / Short.SIZE_BYTES), 0, size / Short.SIZE_BYTES, AudioTrack.WRITE_NON_BLOCKING)
            return SpeechSpeaker(track)
        }
    }
}
