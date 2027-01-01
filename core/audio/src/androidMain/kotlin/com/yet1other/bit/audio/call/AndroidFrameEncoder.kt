package com.yet1other.bit.audio.call

import android.media.MediaCodec
import com.yet1other.bit.domain.audio.call.FrameEncoder

/** [codec] is a started encoder of [AndroidOpus]. */
internal class AndroidFrameEncoder(codec: MediaCodec) : FrameEncoder {
    private val ready = ArrayDeque<ByteArray>()
    private val stream = CodecStream(codec, { buffer -> ready += ByteArray(buffer.remaining()).also(buffer::get) })

    override fun encode(pcm: ShortArray): ByteArray? {
        stream.pass { buffer -> pcm.forEach(buffer::putShort) }
        return ready.removeFirstOrNull()
    }

    override fun close() = stream.close()
}
