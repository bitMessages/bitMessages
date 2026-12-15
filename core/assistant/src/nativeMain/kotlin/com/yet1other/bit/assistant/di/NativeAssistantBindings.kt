package com.yet1other.bit.assistant.di

import com.yet1other.bit.assistant.AppleIntelligenceEngine
import com.yet1other.bit.assistant.AppleModelBridge
import com.yet1other.bit.assistant.NativePhoneLanguage
import com.yet1other.bit.assistant.PhoneLanguage
import com.yet1other.bit.assistant.engine.AssistantEngine
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/** Apple Intelligence through the bridge the app passes to NativeAppGraph. */
@ContributesTo(AppScope::class)
@BindingContainer
object NativeAssistantBindings {
    @SingleIn(AppScope::class)
    @Provides
    fun provideAssistantEngine(bridge: AppleModelBridge): AssistantEngine = AppleIntelligenceEngine(bridge)

    @Provides
    fun providePhoneLanguage(): PhoneLanguage = NativePhoneLanguage()
}
