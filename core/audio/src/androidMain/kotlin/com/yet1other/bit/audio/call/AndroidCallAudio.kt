package com.yet1other.bit.audio.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaCodec
import android.media.audiofx.AcousticEchoCanceler
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.domain.audio.call.CallAudio
import com.yet1other.bit.domain.audio.call.CallLine
import com.yet1other.bit.domain.audio.call.FrameDecoder
import com.yet1other.bit.domain.audio.call.FrameEncoder
import java.io.IOException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.withContext

/**
 * AudioRecord and AudioTrack in the phone's mode for calls, and its own Opus codec (ADR-047 §2 and §5). A phone call or
 * another app that takes the audio focus ends the line.
 */
internal class AndroidCallAudio(
    private val context: Context,
    private val clock: MonotonicClock,
    private val dispatchers: AppDispatchers,
) : CallAudio {

    private val audio = context.getSystemService(AudioManager::class.java)

    override val startsOnSpeaker: Boolean
        get() = AcousticEchoCanceler.isAvailable()

    override suspend fun supports(bitRate: Int): Boolean = withContext(dispatchers.io) { makesFrames(bitRate) }

    override fun encoder(bitRate: Int): FrameEncoder? =
        started({ MediaCodec.createEncoderByType(AndroidOpus.MIME) }) {
                it.configure(AndroidOpus.encoder(bitRate), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            ?.let(::AndroidFrameEncoder)

    override fun decoder(): FrameDecoder? =
        started({ MediaCodec.createDecoderByType(AndroidOpus.MIME) }) {
                it.configure(AndroidOpus.decoder(), null, null, 0)
            }
            ?.let(::AndroidFrameDecoder)

    /** Null: the phone has no such codec, or it does not take these settings. */
    private fun started(create: () -> MediaCodec, configure: (MediaCodec) -> Unit): MediaCodec? {
        val codec =
            try {
                create()
            } catch (_: IOException) {
                return null
            } catch (_: IllegalArgumentException) {
                return null
            }
        return try {
            configure(codec)
            codec.start()
            codec
        } catch (_: IllegalStateException) {
            codec.release()
            null
        } catch (_: IllegalArgumentException) {
            codec.release()
            null
        }
    }

    override suspend fun open(listen: Boolean, speaker: Boolean): CallLine? =
        withContext(dispatchers.io) { if (listen) listening() else talking(speaker) }

    private fun talking(speaker: Boolean): CallLine? {
        val attributes = attributes(AudioAttributes.USAGE_VOICE_COMMUNICATION)
        val focus = Focus(attributes)
        if (!focus.take()) return null
        val route = CallRoute(context)
        route.take(speaker)
        val microphone = SpeechMicrophone.start()
        val output = microphone?.let { SpeechSpeaker.of(attributes) }
        if (microphone == null || output == null) {
            microphone?.close()
            route.giveBack()
            focus.giveBack()
            return null
        }
        return AndroidCallLine(focus.until(microphone.frames), output, route) {
            microphone.close()
            focus.giveBack()
        }
    }

    private fun listening(): CallLine? {
        val attributes = attributes(AudioAttributes.USAGE_MEDIA)
        val focus = Focus(attributes)
        if (!focus.take()) return null
        val output = SpeechSpeaker.of(attributes)
        if (output == null) {
            focus.giveBack()
            return null
        }
        return AndroidCallLine(focus.until(silentMicrophone(clock)), output, route = null, focus::giveBack)
    }

    private fun attributes(usage: Int): AudioAttributes =
        AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

    private inner class Focus(attributes: AudioAttributes) {
        private val lost = Channel<ShortArray?>(Channel.CONFLATED)
        private val request =
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener { change ->
                    // A short beep of another app lowers the call for a moment; the system does that.
                    if (change < 0 && change != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) lost.trySend(null)
                }
                .build()

        fun take(): Boolean = audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED

        fun giveBack() {
            audio.abandonAudioFocusRequest(request)
        }

        /** [frames] to their end, or until something else takes the sound. Frames wait only where they come from. */
        fun until(frames: Flow<ShortArray>): Flow<ShortArray> {
            val toTheEnd = flow {
                emitAll(frames)
                emit(null)
            }
            return merge(toTheEnd, lost.receiveAsFlow()).buffer(Channel.RENDEZVOUS).transformWhile { frame ->
                if (frame != null) emit(frame)
                frame != null
            }
        }
    }
}
