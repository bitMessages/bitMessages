package com.yet1other.bit.audio.call

import android.media.MediaCodec
import android.media.MediaFormat
import com.yet1other.bit.domain.audio.SpeechFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A started [codec] that gets one frame at a time and never waits for it: what it made is taken with the next frame, so
 * several people can be decoded and encoded within one frame's time.
 */
internal class CodecStream(
    private val codec: MediaCodec,
    private val onOutput: (ByteBuffer) -> Unit,
    private val onFormat: (MediaFormat) -> Unit = {},
) {
    private val info = MediaCodec.BufferInfo()
    private var fed = 0L

    /** Set on a failure of the codec, which cannot go on after one, and on [close]. */
    private var over = false

    /** Gives the codec what [fill] puts into the buffer, and hands on all that is ready. */
    fun pass(fill: (ByteBuffer) -> Unit) {
        if (over) return
        try {
            feed(fill)
            drain()
        } catch (_: IllegalStateException) {
            close()
        }
    }

    private fun feed(fill: (ByteBuffer) -> Unit) {
        val index = codec.dequeueInputBuffer(WAIT_US)
        if (index < 0) return
        val buffer = codec.getInputBuffer(index) ?: return
        buffer.clear()
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        fill(buffer)
        codec.queueInputBuffer(index, 0, buffer.position(), fed++ * SpeechFormat.FRAME_MS * 1_000, 0)
    }

    private fun drain() {
        while (true) {
            val index = codec.dequeueOutputBuffer(info, 0)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) onFormat(codec.outputFormat)
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) return
            if (index < 0) continue
            val buffer = codec.getOutputBuffer(index)
            if (buffer != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                buffer.position(info.offset)
                buffer.limit(info.offset + info.size)
                onOutput(buffer.order(ByteOrder.LITTLE_ENDIAN))
            }
            codec.releaseOutputBuffer(index, false)
        }
    }

    fun close() {
        if (over) return
        over = true
        codec.release()
    }

    private companion object {
        const val WAIT_US = 2_000L
    }
}
