package com.yet1other.bit.feature.live.di

import com.yet1other.bit.feature.live.DefaultLiveComponentFactory
import com.yet1other.bit.feature.live.LiveComponent
import com.yet1other.bit.feature.live.menu.message.DefaultMessageMenuComponentFactory
import com.yet1other.bit.feature.live.menu.message.MessageMenuComponent
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

/** The nickname menu and the Block confirmation have no Default yet (see `DefaultLiveComponent`). */
@ContributesTo(AppScope::class)
@BindingContainer
abstract class LiveBindings {
    @Binds
    internal abstract val DefaultLiveComponentFactory.bindLiveComponentFactory: LiveComponent.Factory

    @Binds
    internal abstract val DefaultMessageMenuComponentFactory.bindMessageMenuComponentFactory: MessageMenuComponent.Factory
}
