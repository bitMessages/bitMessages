package com.yet1other.bit.audio.di

import android.content.Context
import com.yet1other.bit.audio.AndroidAudioPlayer
import com.yet1other.bit.audio.AndroidAudioRecorder
import com.yet1other.bit.audio.AndroidDraftFolder
import com.yet1other.bit.audio.AndroidSpeechCodec
import com.yet1other.bit.audio.AudioGate
import com.yet1other.bit.audio.DraftFolder
import com.yet1other.bit.audio.DraftWrites
import com.yet1other.bit.audio.androidMicrophoneAccess
import com.yet1other.bit.audio.call.AndroidBattery
import com.yet1other.bit.audio.call.AndroidCallAudio
import com.yet1other.bit.audio.call.RoomForCalls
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

/** The Android audio parts, from the application Context the app graph provides. */
@ContributesTo(AppScope::class)
@BindingContainer
abstract class AndroidAudioBindings {
    @Binds internal abstract val AudioGate.bindAudioShutdown: AudioShutdown

    @Binds internal abstract val AndroidSpeechCodec.bindSpeechCodec: SpeechCodec

    @Binds internal abstract val AndroidDraftFolder.bindDraftFolder: DraftFolder

    companion object {
        /** The player and the recorder behind the wipe's stop: one of each per graph. */
        @SingleIn(AppScope::class)
        @Provides
        internal fun provideAudioGate(context: Context, writes: DraftWrites): AudioGate =
            AudioGate(AndroidAudioPlayer(context), AndroidAudioRecorder(context), writes)

        @Provides internal fun provideAudioRecorder(gate: AudioGate): AudioRecorder = gate.recorder

        @Provides internal fun provideAudioPlayer(gate: AudioGate): AudioPlayer = gate.player

        @SingleIn(AppScope::class)
        @Provides
        internal fun provideCallAudio(
            context: Context,
            gate: AudioGate,
            clock: MonotonicClock,
            dispatchers: AppDispatchers,
        ): CallAudio = RoomForCalls(AndroidCallAudio(context, clock, dispatchers), gate, dispatchers.main)

        @Provides
        fun provideAudioJoiner(writes: DraftWrites, dispatchers: AppDispatchers): AudioJoiner =
            WavJoiner(writes, dispatcher = dispatchers.io)

        @SingleIn(AppScope::class)
        @Provides
        fun provideMicrophoneAccess(context: Context): MicrophoneAccess = androidMicrophoneAccess(context)

        @Provides fun provideBattery(context: Context): Battery = AndroidBattery(context)
    }
}
