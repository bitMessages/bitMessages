package com.yet1other.bit.feature.tab.outbox.di

import com.yet1other.bit.feature.tab.outbox.DefaultOutboxComponentFactory
import com.yet1other.bit.feature.tab.outbox.OutboxComponent
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

@ContributesTo(AppScope::class)
@BindingContainer
abstract class OutboxBindings {
    @Binds internal abstract val DefaultOutboxComponentFactory.bindOutboxComponentFactory: OutboxComponent.Factory
}
