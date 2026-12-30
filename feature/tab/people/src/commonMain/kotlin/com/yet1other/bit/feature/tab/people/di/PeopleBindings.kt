package com.yet1other.bit.feature.tab.people.di

import com.yet1other.bit.feature.tab.people.DefaultPeopleComponentFactory
import com.yet1other.bit.feature.tab.people.PeopleComponent
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

@ContributesTo(AppScope::class)
@BindingContainer
abstract class PeopleBindings {
    @Binds internal abstract val DefaultPeopleComponentFactory.bindPeopleComponentFactory: PeopleComponent.Factory
}
