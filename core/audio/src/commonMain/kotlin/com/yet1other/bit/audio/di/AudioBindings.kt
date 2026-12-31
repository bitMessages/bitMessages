package com.yet1other.bit.audio.di

import com.yet1other.bit.audio.DefaultVoiceDrafts
import com.yet1other.bit.audio.DraftWrites
import com.yet1other.bit.audio.voice.VoiceNotes
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.domain.audio.SpeechCodec
import com.yet1other.bit.domain.audio.VoiceDrafts
import com.yet1other.bit.domain.audio.VoiceNoteFiles
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

/**
 * The voice-note drafts and their encoding. The recorder, player, joiner, microphone and folder come from the platform
 * containers (AndroidAudioBindings, NativeAudioBindings).
 */
@ContributesTo(AppScope::class)
@BindingContainer
abstract class AudioBindings {
    @Binds internal abstract val DefaultVoiceDrafts.bindVoiceDrafts: VoiceDrafts

    companion object {
        @Provides
        fun provideVoiceNoteFiles(
            codec: SpeechCodec,
            writes: DraftWrites,
            dispatchers: AppDispatchers,
        ): VoiceNoteFiles = VoiceNotes(codec, writes, dispatcher = dispatchers.io)
    }
}
