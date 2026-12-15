package com.yet1other.bit.feature.wipe.di

import com.yet1other.bit.feature.wipe.DefaultWipeComponentFactory
import com.yet1other.bit.feature.wipe.WipeComponent
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

@ContributesTo(AppScope::class)
@BindingContainer
abstract class WipeBindings {
    @Binds
    internal abstract val DefaultWipeComponentFactory.bindWipeComponentFactory: WipeComponent.Factory
}
