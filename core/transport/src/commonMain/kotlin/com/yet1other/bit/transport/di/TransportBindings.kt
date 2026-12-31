package com.yet1other.bit.transport.di

import com.yet1other.bit.transport.LinkManagerFactory
import com.yet1other.bit.transport.radio.BleRadio
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

/** The platform graphs provide [BleRadio] (Blue Falcon on Android and iOS). */
@ContributesTo(AppScope::class)
@BindingContainer
abstract class TransportBindings {
    @Binds internal abstract val DefaultLinkManagerFactory.bindLinkManagerFactory: LinkManagerFactory
}
