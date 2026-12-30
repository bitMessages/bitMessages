package com.yet1other.bit.feature.avatar.di

import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.avatar.AvatarShuffler
import com.yet1other.bit.feature.avatar.DefaultAvatarPickerComponentFactory
import com.yet1other.bit.feature.avatar.RandomAvatar
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

@ContributesTo(AppScope::class)
@BindingContainer
abstract class AvatarBindings {
    @Binds
    internal abstract val DefaultAvatarPickerComponentFactory.bindAvatarPickerComponentFactory:
        AvatarPickerComponent.Factory

    @Binds internal abstract val AvatarShuffler.bindRandomAvatar: RandomAvatar
}
