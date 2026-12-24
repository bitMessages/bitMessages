package com.yet1other.bit.audio.di

import com.yet1other.bit.audio.DefaultVoiceDrafts
import com.yet1other.bit.audio.DraftFolder
import com.yet1other.bit.audio.DraftWrites
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.audio.voice.VoiceNotes
import com.yet1other.bit.domain.audio.SpeechCodec
import com.yet1other.bit.domain.audio.VoiceDrafts
import com.yet1other.bit.domain.audio.VoiceNoteFiles
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/**
 * The voice-note drafts and their encoding. The recorder, player, joiner, microphone and folder come from the platform containers
 * (AndroidAudioBindings, NativeAudioBindings).
 */
@ContributesTo(AppScope::class)
@BindingContainer
object AudioBindings {
    /** One per app. */
    @SingleIn(AppScope::class)
    @Provides
    fun provideVoiceDrafts(folder: DraftFolder, random: RandomBytes): VoiceDrafts = DefaultVoiceDrafts(folder, random)

    /** One per app: the wipe's stop (AudioGate) ends the writes of everything that has it. */
    @SingleIn(AppScope::class)
    @Provides
    fun provideDraftWrites(): DraftWrites = DraftWrites()

    @Provides
    fun provideVoiceNoteFiles(codec: SpeechCodec, writes: DraftWrites): VoiceNoteFiles = VoiceNotes(codec, writes)
}
