package com.yet1other.bit.audio.di

import com.yet1other.bit.audio.DefaultVoiceDrafts
import com.yet1other.bit.audio.DraftFolder
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.domain.audio.VoiceDrafts
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/**
 * The voice-note drafts. The recorder, player, joiner, microphone and folder come from the platform containers
 * (AndroidAudioBindings, NativeAudioBindings).
 */
@ContributesTo(AppScope::class)
@BindingContainer
object AudioBindings {
    /** One per app. */
    @SingleIn(AppScope::class)
    @Provides
    fun provideVoiceDrafts(folder: DraftFolder, random: RandomBytes): VoiceDrafts = DefaultVoiceDrafts(folder, random)
}
