package com.yet1other.bit.audio.call

import com.yet1other.bit.audio.releaseAudioSession
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.domain.audio.call.CallAudio
import com.yet1other.bit.domain.audio.call.CallLine
import com.yet1other.bit.domain.audio.call.FrameDecoder
import com.yet1other.bit.domain.audio.call.FrameEncoder
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.withContext
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionAllowBluetooth
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVAudioSessionModeVoiceChat
import platform.AVFAudio.AVAudioSessionRecordPermissionGranted
import platform.AVFAudio.bitRate
import platform.AVFAudio.setActive
import platform.AVFAudio.stop

/** [SpeechEngine] in the audio session for calls, and the phone's own Opus codec (ADR-047 §2 and §5). */
@OptIn(ExperimentalForeignApi::class)
internal class NativeCallAudio(
    private val clock: MonotonicClock,
    private val dispatchers: AppDispatchers,
) : CallAudio {

    /** Every iPhone has the voice processing that takes the echo out. */
    override val startsOnSpeaker: Boolean = true

    override suspend fun supports(bitRate: Int): Boolean = withContext(dispatchers.default) { makesFrames(bitRate) }

    override fun encoder(bitRate: Int): FrameEncoder? {
        val pcm = NativeOpus.pcm() ?: return null
        return NativeFrameEncoder(pcm, NativeOpus.frames() ?: return null, bitRate)
    }

    override fun decoder(): FrameDecoder? {
        val pcm = NativeOpus.pcm() ?: return null
        return NativeFrameDecoder(pcm, NativeOpus.frames() ?: return null)
    }

    override suspend fun open(listen: Boolean, speaker: Boolean): CallLine? =
        withContext(dispatchers.io) {
            val session = AVAudioSession.sharedInstance()
            val ready = if (listen) session.toListen() else session.mayRecord && session.toTalk()
            if (!ready || !session.setActive(true, error = null)) {
                releaseAudioSession()
                return@withContext null
            }
            val engine = SpeechEngine(listensOnly = listen)
            if (!engine.start()) {
                engine.stop()
                releaseAudioSession()
                return@withContext null
            }
            NativeCallLine(engine, if (listen) silentMicrophone(clock) else null, speaker)
        }

    /** Without it the microphone would only give silence. */
    private val AVAudioSession.mayRecord: Boolean
        get() = recordPermission == AVAudioSessionRecordPermissionGranted

    private fun AVAudioSession.toTalk(): Boolean =
        setCategory(
            AVAudioSessionCategoryPlayAndRecord,
            mode = AVAudioSessionModeVoiceChat,
            options = AVAudioSessionCategoryOptionAllowBluetooth,
            error = null,
        )

    private fun AVAudioSession.toListen(): Boolean = setCategory(AVAudioSessionCategoryPlayback, error = null)
}
