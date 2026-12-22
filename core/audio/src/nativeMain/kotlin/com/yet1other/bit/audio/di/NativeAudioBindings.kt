package com.yet1other.bit.audio.di

import com.yet1other.bit.audio.DraftFolder
import com.yet1other.bit.audio.NativeAudioJoiner
import com.yet1other.bit.audio.NativeAudioPlayer
import com.yet1other.bit.audio.NativeAudioRecorder
import com.yet1other.bit.audio.NativeDraftFolder
import com.yet1other.bit.audio.nativeMicrophoneAccess
import com.yet1other.bit.domain.audio.AudioJoiner
import com.yet1other.bit.domain.audio.AudioPlayer
import com.yet1other.bit.domain.audio.AudioRecorder
import com.yet1other.bit.domain.audio.MicrophoneAccess
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/** The Apple audio parts. */
@ContributesTo(AppScope::class)
@BindingContainer
object NativeAudioBindings {
    @SingleIn(AppScope::class)
    @Provides
    fun provideAudioRecorder(): AudioRecorder = NativeAudioRecorder(NativeAudioPlayer())

    @SingleIn(AppScope::class)
    @Provides
    fun provideAudioPlayer(): AudioPlayer = NativeAudioPlayer()

    @Provides
    fun provideAudioJoiner(): AudioJoiner = NativeAudioJoiner()

    @SingleIn(AppScope::class)
    @Provides
    fun provideMicrophoneAccess(): MicrophoneAccess = nativeMicrophoneAccess()

    @Provides
    fun provideDraftFolder(): DraftFolder = NativeDraftFolder()
}
