package com.yet1other.bit.feature.call.di

import com.yet1other.bit.feature.call.main.CallComponent
import com.yet1other.bit.feature.call.main.DefaultCallComponentFactory
import com.yet1other.bit.feature.call.start.DefaultStartCallComponentFactory
import com.yet1other.bit.feature.call.start.StartCallComponent
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

@ContributesTo(AppScope::class)
@BindingContainer
abstract class CallBindings {
    @Binds internal abstract val DefaultCallComponentFactory.bindCallComponentFactory: CallComponent.Factory

    @Binds
    internal abstract val DefaultStartCallComponentFactory.bindStartCallComponentFactory: StartCallComponent.Factory
}
