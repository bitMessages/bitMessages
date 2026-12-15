package com.yet1other.bit.assistant.di

import com.yet1other.bit.assistant.AndroidPhoneLanguage
import com.yet1other.bit.assistant.GeminiNanoEngine
import com.yet1other.bit.assistant.PhoneLanguage
import com.yet1other.bit.assistant.engine.AssistantEngine
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/** Gemini Nano through ML Kit (AICore). */
@ContributesTo(AppScope::class)
@BindingContainer
object AndroidAssistantBindings {
    @SingleIn(AppScope::class)
    @Provides
    fun provideAssistantEngine(): AssistantEngine = GeminiNanoEngine()

    @Provides
    fun providePhoneLanguage(): PhoneLanguage = AndroidPhoneLanguage()
}
