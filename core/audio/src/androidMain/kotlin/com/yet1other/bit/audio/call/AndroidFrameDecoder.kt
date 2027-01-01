package com.yet1other.bit.audio.call

import android.media.MediaCodec
import android.media.MediaFormat
import com.yet1other.bit.domain.audio.call.FrameDecoder

/** [codec] is a started decoder of [AndroidOpus]. */
internal class AndroidFrameDecoder(codec: MediaCodec) : FrameDecoder {
    private var frames = SpeechFrames(AndroidOpus.DECODER_RATE)
    private val stream =
        CodecStream(
            codec,
            onOutput = { buffer -> while (buffer.remaining() >= Short.SIZE_BYTES) frames.add(buffer.getShort()) },
            onFormat = { frames = SpeechFrames(it.getInteger(MediaFormat.KEY_SAMPLE_RATE)) },
        )

    override fun decode(frame: ByteArray): ShortArray? {
        stream.pass { buffer -> buffer.put(frame) }
        return frames.next()
    }

    override fun close() = stream.close()
}
