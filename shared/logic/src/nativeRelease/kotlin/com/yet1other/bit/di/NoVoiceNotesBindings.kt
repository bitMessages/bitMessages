package com.yet1other.bit.di

import com.yet1other.bit.domain.audio.AudioJoiner
import com.yet1other.bit.domain.audio.EncodedVoice
import com.yet1other.bit.domain.audio.AudioPlayer
import com.yet1other.bit.domain.audio.AudioRecorder
import com.yet1other.bit.domain.audio.MicrophoneAccess
import com.yet1other.bit.domain.audio.MicrophonePermission
import com.yet1other.bit.domain.audio.SpeechCodec
import com.yet1other.bit.domain.audio.VoiceDrafts
import com.yet1other.bit.domain.audio.VoiceNoteFiles
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The voice-note parts of an Apple build without the debug tools (Xcode Release, CI): core:audio is not linked, so
 * the release binary holds no AVAudioRecorder and no microphone request while the microphone is off and
 * Info.plist has no microphone text (ADR-017, ADR-040). The recorder never starts and the microphone reads as
 * denied, so the chat shows the recorder as unavailable.
 */
@ContributesTo(AppScope::class)
@BindingContainer
object NoVoiceNotesBindings {
    @Provides
    fun provideAudioRecorder(): AudioRecorder = object : AudioRecorder {
        override fun start(path: String) = false
        override fun level() = 0f
        override fun stop() = false
        override val interruptions: Flow<Unit> = emptyFlow()
    }

    @Provides
    fun provideAudioPlayer(): AudioPlayer = object : AudioPlayer {
        override fun play(path: String, fromMs: Long) = false
        override fun pause() = Unit
        override fun stop() = Unit
        override fun isPlaying() = false
        override fun positionMs() = 0L
        override fun durationMs(path: String): Long? = null
    }

    @Provides
    fun provideAudioJoiner(): AudioJoiner = AudioJoiner { _, _ -> false }

    @Provides
    fun provideMicrophoneAccess(): MicrophoneAccess = object : MicrophoneAccess {
        override suspend fun current() = MicrophonePermission.Denied
        override suspend fun request() = MicrophonePermission.Denied
    }

    @Provides
    fun provideSpeechCodec(): SpeechCodec = object : SpeechCodec {
        override suspend fun encode(pcm: ShortArray): List<ByteArray>? = null
        override suspend fun decode(frames: List<ByteArray>): ShortArray? = null
    }

    @Provides
    fun provideVoiceNoteFiles(): VoiceNoteFiles = object : VoiceNoteFiles {
        override suspend fun encode(draft: String): EncodedVoice? = null
        override suspend fun decode(content: ByteArray, target: String) = false
    }

    @Provides
    fun provideVoiceDrafts(): VoiceDrafts = object : VoiceDrafts {
        override fun newPath() = ""
        override fun delete(path: String) = Unit
        override fun clean() = Unit
    }
}
