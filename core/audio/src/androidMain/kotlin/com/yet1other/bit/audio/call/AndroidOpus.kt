package com.yet1other.bit.audio.call

import android.media.AudioFormat
import android.media.MediaCodecInfo
import android.media.MediaFormat
import com.yet1other.bit.domain.audio.SpeechFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The settings of MediaCodec `audio/opus` (ADR-047 §2; a phone with a microphone must have it from Android 10). The
 * encoder takes one frame per input buffer and gives one frame per output buffer; its first output is the stream
 * header, which is not sent. The decoder needs that header, so it gets one of ours, built from the fixed settings.
 */
internal object AndroidOpus {
    const val MIME = MediaFormat.MIMETYPE_AUDIO_OPUS
    const val FRAME_BYTES = SpeechFormat.FRAME_SAMPLES * Short.SIZE_BYTES

    /** What the decoder gives until it names another rate. */
    const val DECODER_RATE = 48_000

    /** libopus's look-ahead at 48 kHz (6.5 ms); the decoder drops it from the start. */
    private const val PRE_SKIP = 312
    private const val SEEK_PRE_ROLL_NS = 80_000_000L

    fun encoder(bitRate: Int): MediaFormat =
        MediaFormat.createAudioFormat(MIME, SpeechFormat.SAMPLE_RATE, 1).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
            setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, FRAME_BYTES)
        }

    fun decoder(): MediaFormat =
        MediaFormat.createAudioFormat(MIME, DECODER_RATE, 1).apply {
            setByteBuffer("csd-0", ByteBuffer.wrap(head()))
            setByteBuffer("csd-1", nanos(PRE_SKIP * 1_000_000_000L / DECODER_RATE))
            setByteBuffer("csd-2", nanos(SEEK_PRE_ROLL_NS))
            setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
        }

    /** The Ogg Opus identification header (RFC 7845 §5.1) for mono at 16 kHz, mapping family 0. */
    private fun head(): ByteArray =
        ByteBuffer.allocate(19)
            .order(ByteOrder.LITTLE_ENDIAN)
            .apply {
                put("OpusHead".encodeToByteArray())
                put(1)
                put(1)
                putShort(PRE_SKIP.toShort())
                putInt(SpeechFormat.SAMPLE_RATE)
                putShort(0)
                put(0)
            }
            .array()

    private fun nanos(value: Long): ByteBuffer =
        ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()).putLong(value).apply { flip() }
}
