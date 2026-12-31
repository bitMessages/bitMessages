package com.yet1other.bit.protocol.di

import com.yet1other.bit.protocol.SessionLayerFactory
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

@ContributesTo(AppScope::class)
@BindingContainer
abstract class ProtocolBindings {
    @Binds internal abstract val DefaultSessionLayerFactory.bindSessionLayerFactory: SessionLayerFactory
}
