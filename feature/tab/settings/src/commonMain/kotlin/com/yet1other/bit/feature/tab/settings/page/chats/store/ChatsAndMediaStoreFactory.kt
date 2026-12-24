package com.yet1other.bit.feature.tab.settings.page.chats.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.domain.storage.storing
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

/** A choice writes the setting; the state follows the stored value, so it never shows a choice that was not saved. */
@Inject
internal class ChatsAndMediaStoreFactory(
    private val storeFactory: StoreFactory,
    private val settings: SettingsRepository,
) {
    fun create(): ChatsAndMediaStore =
        object : ChatsAndMediaStore,
            Store<ChatsAndMediaStore.Intent, ChatsAndMediaStore.State, ChatsAndMediaStore.Label> by storeFactory.create(
                name = "ChatsAndMediaStore",
                initialState = ChatsAndMediaStore.State(),
                bootstrapper = SimpleBootstrapper(ChatsAndMediaStore.Action.Observe),
                executorFactory = ::ExecutorImpl,
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl : CoroutineExecutor<
        ChatsAndMediaStore.Intent,
        ChatsAndMediaStore.Action,
        ChatsAndMediaStore.State,
        ChatsAndMediaStore.Msg,
        ChatsAndMediaStore.Label,
        >() {

        override fun executeAction(action: ChatsAndMediaStore.Action) {
            when (action) {
                ChatsAndMediaStore.Action.Observe -> scope.launch {
                    settings.liveHistory.collect { dispatch(ChatsAndMediaStore.Msg.LiveHistoryLoaded(it)) }
                }
            }
        }

        override fun executeIntent(intent: ChatsAndMediaStore.Intent) {
            when (intent) {
                is ChatsAndMediaStore.Intent.SelectLiveHistory -> save { settings.setLiveHistory(intent.history) }
            }
        }

        /** The state follows the stored value, so a write that failed leaves the old one there. */
        private fun save(write: suspend () -> Unit) {
            scope.launch { storing(onNotStored = { publish(ChatsAndMediaStore.Label.NotSaved) }) { write() } }
        }
    }

    private object ReducerImpl : Reducer<ChatsAndMediaStore.State, ChatsAndMediaStore.Msg> {
        override fun ChatsAndMediaStore.State.reduce(msg: ChatsAndMediaStore.Msg): ChatsAndMediaStore.State =
            when (msg) {
                is ChatsAndMediaStore.Msg.LiveHistoryLoaded -> copy(liveHistory = msg.history)
            }
    }
}
