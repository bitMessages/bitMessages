package com.yet1other.bit.assistant.di

import com.yet1other.bit.assistant.DefaultAssistantRepository
import com.yet1other.bit.domain.assistant.AssistantRepository
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

/** The engine and PhoneLanguage come from AndroidAssistantBindings / NativeAssistantBindings. */
@ContributesTo(AppScope::class)
@BindingContainer
abstract class AssistantBindings {
    @Binds
    internal abstract val DefaultAssistantRepository.bindAssistantRepository: AssistantRepository
}
