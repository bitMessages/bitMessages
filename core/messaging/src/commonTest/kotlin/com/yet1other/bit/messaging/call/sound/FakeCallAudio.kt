package com.yet1other.bit.messaging.call.sound

import com.yet1other.bit.domain.audio.SpeechFormat
import com.yet1other.bit.domain.audio.call.CallAudio
import com.yet1other.bit.domain.audio.call.CallLine
import com.yet1other.bit.domain.audio.call.FrameDecoder
import com.yet1other.bit.domain.audio.call.FrameEncoder
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext

/** A phone whose microphone always hears the level [voice], and that remembers the loudest it [played]. */
class FakeCallAudio(var voice: Short, override val startsOnSpeaker: Boolean = true) : CallAudio {
    /** The encoder is not there, as on a phone without Opus. */
    var hasEncoder = true

    /** Another app has the microphone. */
    var busy = false

    /** The phone takes the microphone away. */
    var taken = false

    /** Takes this long to open a line, on a thread of its own: who is cancelled meanwhile does not get it. */
    var opensIn = 0L
    var opensOn: CoroutineDispatcher? = null

    var lines = 0
        private set

    /** Lines and codecs that nobody closed yet. */
    var open = 0
        private set

    private var openLines = 0

    var onSpeaker = false
        private set

    /** The latest frames, the newest last. */
    val played = ArrayDeque<Short>()

    override suspend fun supports(bitRate: Int) = hasEncoder

    override fun encoder(bitRate: Int): FrameEncoder? {
        if (!hasEncoder) return null
        open++
        return object : FrameEncoder {
            override fun encode(pcm: ShortArray) =
                ByteArray(bitRate / 8 / 50).also {
                    it[0] = (pcm[0].toInt() shr 8).toByte()
                    it[1] = pcm[0].toByte()
                }

            override fun close() {
                open--
            }
        }
    }

    override fun decoder(): FrameDecoder {
        open++
        return object : FrameDecoder {
            override fun decode(frame: ByteArray): ShortArray {
                val level = ((frame[0].toInt() shl 8) or (frame[1].toInt() and 0xFF)).toShort()
                return ShortArray(SpeechFormat.FRAME_SAMPLES) { level }
            }

            override fun close() {
                open--
            }
        }
    }

    override suspend fun open(listen: Boolean, speaker: Boolean): CallLine? =
        withContext(opensOn ?: EmptyCoroutineContext) {
            withContext(NonCancellable) { delay(opensIn) }
            line(listen, speaker)
        }

    private fun line(listen: Boolean, speaker: Boolean): CallLine? {
        if (busy) return null
        lines++
        check(openLines == 0) { "the phone gives its sound to one line at a time" }
        openLines++
        open++
        onSpeaker = speaker
        return object : CallLine {
            private var closed = false

            override val microphone: Flow<ShortArray> = flow {
                while (!taken) {
                    delay(SpeechFormat.FRAME_MS.toLong())
                    emit(ShortArray(SpeechFormat.FRAME_SAMPLES) { if (listen) 0 else voice })
                }
            }

            override fun play(frame: ShortArray) {
                played.addLast(frame[frame.size / 2])
                if (played.size > KEPT) played.removeFirst()
            }

            override fun setSpeaker(on: Boolean) {
                onSpeaker = on
            }

            override fun close() {
                if (closed) return
                closed = true
                open--
                openLines--
            }
        }
    }

    private companion object {
        const val KEPT = 50
    }
}
