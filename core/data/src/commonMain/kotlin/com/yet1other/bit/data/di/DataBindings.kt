package com.yet1other.bit.data.di

import com.yet1other.bit.data.chat.DefaultChatRepository
import com.yet1other.bit.data.identity.DefaultIdentityRepository
import com.yet1other.bit.data.live.DefaultLiveRepository
import com.yet1other.bit.data.live.LiveRecording
import com.yet1other.bit.data.live.LiveSource
import com.yet1other.bit.data.live.NoLiveSource
import com.yet1other.bit.data.settings.DefaultSettingsRepository
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.identity.IdentityRepository
import com.yet1other.bit.domain.live.LiveRepository
import com.yet1other.bit.domain.settings.SettingsRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

@ContributesTo(AppScope::class)
@BindingContainer
abstract class DataBindings {
    @Binds
    internal abstract val DefaultChatRepository.bindChatRepository: ChatRepository

    @Binds
    internal abstract val DefaultIdentityRepository.bindIdentityRepository: IdentityRepository

    @Binds
    internal abstract val DefaultSettingsRepository.bindSettingsRepository: SettingsRepository

    @Binds
    internal abstract val DefaultLiveRepository.bindLiveRepository: LiveRepository

    /** The same single instance as the [LiveRepository] binding. */
    @Binds
    internal abstract val DefaultLiveRepository.bindLiveRecording: LiveRecording

    /** Until `core:messaging` sends and receives Live packets (M3 1.2, 1.3). */
    @Binds
    internal abstract val NoLiveSource.bindLiveSource: LiveSource
}
