package com.yet1other.bit.di

import com.yet1other.bit.audio.DraftFolder
import com.yet1other.bit.domain.audio.AudioJoiner
import com.yet1other.bit.domain.audio.AudioPlayer
import com.yet1other.bit.domain.audio.AudioRecorder
import com.yet1other.bit.domain.audio.AudioShutdown
import com.yet1other.bit.domain.audio.MicrophoneAccess
import com.yet1other.bit.domain.audio.MicrophonePermission
import com.yet1other.bit.domain.audio.SpeechCodec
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
        }

    @Provides
    fun hostSpeechCodec(): SpeechCodec =
        object : SpeechCodec {
            override suspend fun encode(pcm: ShortArray): List<ByteArray>? = null

            override suspend fun decode(frames: List<ByteArray>): ShortArray? = null
        }

    @Provides
    fun hostDraftFolder(): DraftFolder =
        object : DraftFolder {
            override fun path(name: String) = "/nowhere/$name"

            override fun delete(path: String) = Unit

            override fun deleteAll() = Unit
        }
}
