package com.yet1other.bit.di

import com.yet1other.bit.audio.DraftFolder
import com.yet1other.bit.domain.audio.AudioJoiner
import com.yet1other.bit.domain.audio.AudioPlayer
import com.yet1other.bit.domain.audio.AudioRecorder
import com.yet1other.bit.domain.audio.AudioShutdown
import com.yet1other.bit.domain.audio.MicrophoneAccess
import com.yet1other.bit.domain.audio.MicrophonePermission
import com.yet1other.bit.domain.audio.SpeechCodec
import com.yet1other.bit.domain.audio.call.CallAudio
import com.yet1other.bit.domain.audio.call.CallLine
import com.yet1other.bit.domain.audio.call.FrameDecoder
import com.yet1other.bit.domain.audio.call.FrameEncoder
import com.yet1other.bit.domain.call.Battery
import com.yet1other.bit.domain.call.CallsSwitch
import dev.zacsweers.metro.Provides
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The audio parts of a graph built on the JVM, in place of the Android ones, which need a Context. A test graph
 * excludes AndroidAudioBindings and extends this: nothing records or plays, and the microphone reads as denied.
 */
internal interface HostAudio {
    @Provides
    fun hostAudioRecorder(): AudioRecorder =
        object : AudioRecorder {
            override fun start(path: String) = false

            override fun level() = 0f

            override fun stop() = false

            override val interruptions: Flow<Unit> = emptyFlow()
        }

    @Provides
    fun hostAudioPlayer(): AudioPlayer =
        object : AudioPlayer {
            override fun play(path: String, fromMs: Long) = false

            override fun pause() = Unit

            override fun stop() = Unit

            override fun isPlaying() = false

            override fun positionMs() = 0L

            override fun durationMs(path: String): Long? = null
        }

    @Provides fun hostAudioShutdown(): AudioShutdown = AudioShutdown {}

    @Provides fun hostAudioJoiner(): AudioJoiner = AudioJoiner { _, _ -> false }

    @Provides
    fun hostMicrophone(): MicrophoneAccess =
        object : MicrophoneAccess {
            override suspend fun current() = MicrophonePermission.Denied

            override suspend fun request() = MicrophonePermission.Denied

            override fun openSettings() = Unit
        }

    @Provides
    fun hostSpeechCodec(): SpeechCodec =
        object : SpeechCodec {
            override suspend fun encode(pcm: ShortArray): List<ByteArray>? = null

            override suspend fun decode(frames: List<ByteArray>): ShortArray? = null
        }

    /** No calls in these tests: [CallsSwitch] is off, and nobody asks for the sound. */
    @Provides
    fun hostCallAudio(): CallAudio =
        object : CallAudio {
            override val startsOnSpeaker = true

            override suspend fun supports(bitRate: Int) = false

            override fun encoder(bitRate: Int): FrameEncoder? = null

            override fun decoder(): FrameDecoder? = null

            override suspend fun open(listen: Boolean, speaker: Boolean): CallLine? = null
        }

    @Provides fun hostCallsSwitch(): CallsSwitch = CallsSwitch(on = false)

    @Provides fun hostBattery(): Battery = Battery { false }

    @Provides
    fun hostDraftFolder(): DraftFolder =
        object : DraftFolder {
            override fun path(name: String) = "/nowhere/$name"

            override fun delete(path: String) = Unit

            override fun deleteAll() = Unit
        }
}
