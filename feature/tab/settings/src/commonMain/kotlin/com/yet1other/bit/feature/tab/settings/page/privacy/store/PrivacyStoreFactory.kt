package com.yet1other.bit.feature.tab.settings.page.privacy.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.settings.SettingsRepository
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

/** A toggle writes the setting; the state follows the stored value, so it never shows a choice that was not saved. */
@Inject
internal class PrivacyStoreFactory(
    private val storeFactory: StoreFactory,
    private val settings: SettingsRepository,
    private val saved: SavedMessagesRepository,
) {
    fun create(): PrivacyStore =
        object : PrivacyStore, Store<PrivacyStore.Intent, PrivacyStore.State, Nothing> by storeFactory.create(
            name = "PrivacyStore",
            initialState = PrivacyStore.State(),
            bootstrapper = SimpleBootstrapper(PrivacyStore.Action.Observe),
            executorFactory = ::ExecutorImpl,
            reducer = ReducerImpl,
        ) {}

    private inner class ExecutorImpl :
        CoroutineExecutor<PrivacyStore.Intent, PrivacyStore.Action, PrivacyStore.State, PrivacyStore.Msg, Nothing>() {

        override fun executeAction(action: PrivacyStore.Action) {
            when (action) {
                PrivacyStore.Action.Observe -> {
                    scope.launch { settings.readReceipts.collect { dispatch(PrivacyStore.Msg.ReadReceiptsLoaded(it)) } }
                    scope.launch {
                        settings.typingIndicator.collect { dispatch(PrivacyStore.Msg.TypingIndicatorLoaded(it)) }
                    }
                    scope.launch { saved.eraseOnWipe.collect { dispatch(PrivacyStore.Msg.EraseSavedLoaded(it)) } }
                }
            }
        }

        override fun executeIntent(intent: PrivacyStore.Intent) {
            val state = state()
            when (intent) {
                PrivacyStore.Intent.ToggleReadReceipts -> scope.launch { settings.setReadReceipts(!state.readReceipts) }
                PrivacyStore.Intent.ToggleTypingIndicator ->
                    scope.launch { settings.setTypingIndicator(!state.typingIndicator) }
                PrivacyStore.Intent.ToggleEraseSaved -> scope.launch { saved.setEraseOnWipe(!state.eraseSaved) }
            }
        }
    }

    private object ReducerImpl : Reducer<PrivacyStore.State, PrivacyStore.Msg> {
        override fun PrivacyStore.State.reduce(msg: PrivacyStore.Msg): PrivacyStore.State =
            when (msg) {
                is PrivacyStore.Msg.ReadReceiptsLoaded -> copy(readReceipts = msg.on)
                is PrivacyStore.Msg.TypingIndicatorLoaded -> copy(typingIndicator = msg.on)
                is PrivacyStore.Msg.EraseSavedLoaded -> copy(eraseSaved = msg.on)
            }
    }
}
