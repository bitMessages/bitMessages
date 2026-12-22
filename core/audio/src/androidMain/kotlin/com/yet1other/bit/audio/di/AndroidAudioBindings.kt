package com.yet1other.bit.audio.di

import android.content.Context
import com.yet1other.bit.audio.AndroidAudioJoiner
import com.yet1other.bit.audio.AndroidAudioPlayer
import com.yet1other.bit.audio.AndroidAudioRecorder
import com.yet1other.bit.audio.AndroidDraftFolder
import com.yet1other.bit.audio.androidMicrophoneAccess
import com.yet1other.bit.audio.DraftFolder
import com.yet1other.bit.domain.audio.AudioJoiner
import com.yet1other.bit.domain.audio.AudioPlayer
import com.yet1other.bit.domain.audio.AudioRecorder
import com.yet1other.bit.domain.audio.MicrophoneAccess
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/** The Android audio parts, from the application Context the app graph provides. */
@ContributesTo(AppScope::class)
@BindingContainer
object AndroidAudioBindings {
    @SingleIn(AppScope::class)
    @Provides
    fun provideAudioRecorder(context: Context): AudioRecorder = AndroidAudioRecorder(context)

    @SingleIn(AppScope::class)
    @Provides
    fun provideAudioPlayer(context: Context): AudioPlayer = AndroidAudioPlayer(context)

    @Provides
    fun provideAudioJoiner(): AudioJoiner = AndroidAudioJoiner()

    @SingleIn(AppScope::class)
    @Provides
    fun provideMicrophoneAccess(context: Context): MicrophoneAccess = androidMicrophoneAccess(context)

    @Provides
    fun provideDraftFolder(context: Context): DraftFolder = AndroidDraftFolder(context)
}
