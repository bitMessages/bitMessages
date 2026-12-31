package com.yet1other.bit.audio

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import com.yet1other.bit.audio.wav.Resample
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.domain.audio.SpeechCodec
import com.yet1other.bit.domain.audio.SpeechFormat
import dev.zacsweers.metro.Inject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.withContext

/**
 * MediaCodec `audio/opus` (ADR-047 §2; a phone with a microphone must have it from Android 10). The encoder takes one
 * frame per input buffer and gives one frame per output buffer; its first output is the stream header, which is not
 * sent. The decoder needs that header, so it gets one of ours, built from the fixed settings; it gives 48 kHz, which is
 * brought back to 16 kHz.
 */
@Inject
internal class AndroidSpeechCodec(private val dispatchers: AppDispatchers) : SpeechCodec {

    override suspend fun encode(pcm: ShortArray): List<ByteArray>? =
        withContext(dispatchers.io) {
            runCatching { encodeAll(pcm) }.getOrNull()
        }

    override suspend fun decode(frames: List<ByteArray>): ShortArray? =
        withContext(dispatchers.io) {
            runCatching { decodeAll(frames) }.getOrNull()
        }

    private fun encodeAll(pcm: ShortArray): List<ByteArray>? {
        if (pcm.isEmpty()) return null
        val format =
            MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, SpeechFormat.SAMPLE_RATE, 1).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, SpeechFormat.BIT_RATE)
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
                setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, FRAME_BYTES)
            }
        val count = (pcm.size + SpeechFormat.FRAME_SAMPLES - 1) / SpeechFormat.FRAME_SAMPLES
        val frames = ArrayList<ByteArray>(count)
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            pump(
                codec,
                inputs = count,
                fill = { buffer, index ->
                    val shorts = buffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val from = index * SpeechFormat.FRAME_SAMPLES
                    for (i in 0 until SpeechFormat.FRAME_SAMPLES) shorts.put(
                        if (from + i < pcm.size) pcm[from + i] else 0,
                    )
                    FRAME_BYTES
                },
                take = { buffer, info ->
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0) {
                        frames +=
                            ByteArray(info.size).also {
                                buffer.position(info.offset)
                                buffer.get(it)
                            }
                    }
                },
            ) ?: return null
        } finally {
            codec.release()
        }
        return frames.ifEmpty { null }
    }

    private fun decodeAll(frames: List<ByteArray>): ShortArray? {
        if (frames.isEmpty()) return null
        val format =
            MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, DECODER_RATE, 1).apply {
                setByteBuffer("csd-0", ByteBuffer.wrap(opusHead()))
                setByteBuffer("csd-1", nanos(PRE_SKIP * 1_000_000_000L / DECODER_RATE))
                setByteBuffer("csd-2", nanos(SEEK_PRE_ROLL_NS))
                setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            }
        var rate = DECODER_RATE
        val out = ShortArrayBuilder(frames.size * SpeechFormat.FRAME_SAMPLES * 3)
        val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            pump(
                codec,
                inputs = frames.size,
                fill = { buffer, index ->
                    buffer.put(frames[index])
                    frames[index].size
                },
                take = { buffer, info ->
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    out.add(buffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer())
                },
                formatChanged = { rate = it.getInteger(MediaFormat.KEY_SAMPLE_RATE) },
            ) ?: return null
        } finally {
            codec.release()
        }
        return Resample.of(out.build(), rate, SpeechFormat.SAMPLE_RATE)
    }

    /**
     * Feeds [inputs] buffers, one frame each, then the end of stream, and drains until the codec ends it. Each pass
     * hands the codec every input buffer it has free and takes every output that is ready, without waiting; it waits
     * ([TIMEOUT_US]) only when a pass moved nothing, so a note's frames are not fed one per wait. Null when the codec
     * stops answering for [MAX_IDLE] such waits in a row.
     */
    private inline fun pump(
        codec: MediaCodec,
        inputs: Int,
        fill: (ByteBuffer, Int) -> Int,
        take: (ByteBuffer, MediaCodec.BufferInfo) -> Unit,
        formatChanged: (MediaFormat) -> Unit = {},
    ): Unit? {
        val info = MediaCodec.BufferInfo()
        var fed = 0
        var ended = false
        var idle = 0
        while (true) {
            var moved = false
            while (!ended) {
                val index = codec.dequeueInputBuffer(0)
                if (index < 0) break
                val time = fed.toLong() * SpeechFormat.FRAME_MS * 1_000
                if (fed < inputs) {
                    val buffer = codec.getInputBuffer(index) ?: return null
                    buffer.clear()
                    codec.queueInputBuffer(index, 0, fill(buffer, fed), time, 0)
                    fed++
                } else {
                    codec.queueInputBuffer(index, 0, 0, time, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    ended = true
                }
                moved = true
            }
            while (true) {
                val index = codec.dequeueOutputBuffer(info, if (moved) 0 else TIMEOUT_US)
                when {
                    index >= 0 -> {
                        moved = true
                        val buffer = codec.getOutputBuffer(index)
                        if (buffer != null && info.size > 0) take(buffer, info)
                        codec.releaseOutputBuffer(index, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return Unit
                    }
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> formatChanged(codec.outputFormat)
                    index == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                }
            }
            if (moved) idle = 0 else if (++idle > MAX_IDLE) return null
        }
    }

    /** The Ogg Opus identification header (RFC 7845 §5.1) for mono at 16 kHz, mapping family 0. */
    private fun opusHead(): ByteArray =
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

    /** Collects samples without boxing them. */
    private class ShortArrayBuilder(capacity: Int) {
        private var samples = ShortArray(capacity)
        private var size = 0

        fun add(from: java.nio.ShortBuffer) {
            val count = from.remaining()
            if (size + count > samples.size) samples = samples.copyOf(maxOf(samples.size * 2, size + count))
            from.get(samples, size, count)
            size += count
        }

        fun build(): ShortArray = samples.copyOf(size)
    }

    private companion object {
        const val FRAME_BYTES = SpeechFormat.FRAME_SAMPLES * 2
        const val DECODER_RATE = 48_000

        /** libopus's look-ahead at 48 kHz (6.5 ms); the decoder drops it from the start. */
        const val PRE_SKIP = 312
        const val SEEK_PRE_ROLL_NS = 80_000_000L
        const val TIMEOUT_US = 10_000L

        /** About 2 s in which the codec took no frame and gave nothing. */
        const val MAX_IDLE = 200
    }
}
