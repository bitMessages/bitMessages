package com.yet1other.bit.feature.assistant.di

import com.yet1other.bit.feature.assistant.AssistantComponent
import com.yet1other.bit.feature.assistant.DefaultAssistantComponentFactory
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

@ContributesTo(AppScope::class)
@BindingContainer
abstract class AssistantChatBindings {
    @Binds
    internal abstract val DefaultAssistantComponentFactory.bindAssistantComponentFactory: AssistantComponent.Factory
}
