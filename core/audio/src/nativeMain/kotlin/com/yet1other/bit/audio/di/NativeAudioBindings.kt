package com.yet1other.bit.audio.di

import com.yet1other.bit.audio.AudioGate
import com.yet1other.bit.audio.DraftFolder
import com.yet1other.bit.audio.DraftWrites
import com.yet1other.bit.audio.NativeAudioPlayer
import com.yet1other.bit.audio.NativeAudioRecorder
import com.yet1other.bit.audio.NativeDraftFolder
import com.yet1other.bit.audio.NativeSpeechCodec
import com.yet1other.bit.audio.call.NativeBattery
import com.yet1other.bit.audio.call.NativeCallAudio
import com.yet1other.bit.audio.call.RoomForCalls
import com.yet1other.bit.audio.nativeMicrophoneAccess
import com.yet1other.bit.audio.wav.WavJoiner
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.domain.audio.AudioJoiner
import com.yet1other.bit.domain.audio.AudioPlayer
import com.yet1other.bit.domain.audio.AudioRecorder
import com.yet1other.bit.domain.audio.AudioShutdown
import com.yet1other.bit.domain.audio.MicrophoneAccess
import com.yet1other.bit.domain.audio.SpeechCodec
import com.yet1other.bit.domain.audio.call.CallAudio
import com.yet1other.bit.domain.call.Battery
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/** The Apple audio parts. */
@ContributesTo(AppScope::class)
@BindingContainer
abstract class NativeAudioBindings {
    @Binds internal abstract val AudioGate.bindAudioShutdown: AudioShutdown

    @Binds internal abstract val NativeSpeechCodec.bindSpeechCodec: SpeechCodec

    @Binds internal abstract val NativeDraftFolder.bindDraftFolder: DraftFolder

    companion object {
        /** The player and the recorder behind the wipe's stop: one of each per graph. */
        @SingleIn(AppScope::class)
        @Provides
        internal fun provideAudioGate(writes: DraftWrites): AudioGate =
            AudioGate(NativeAudioPlayer(), NativeAudioRecorder(), writes)

        @Provides internal fun provideAudioRecorder(gate: AudioGate): AudioRecorder = gate.recorder

        @Provides internal fun provideAudioPlayer(gate: AudioGate): AudioPlayer = gate.player

        @SingleIn(AppScope::class)
        @Provides
        internal fun provideCallAudio(gate: AudioGate, clock: MonotonicClock, dispatchers: AppDispatchers): CallAudio =
            RoomForCalls(NativeCallAudio(clock, dispatchers), gate, dispatchers.main)

        @Provides
        fun provideAudioJoiner(writes: DraftWrites, dispatchers: AppDispatchers): AudioJoiner =
            WavJoiner(writes, dispatcher = dispatchers.io)

        @SingleIn(AppScope::class) @Provides fun provideMicrophoneAccess(): MicrophoneAccess = nativeMicrophoneAccess()

        @Provides fun provideBattery(): Battery = NativeBattery()
    }
}
