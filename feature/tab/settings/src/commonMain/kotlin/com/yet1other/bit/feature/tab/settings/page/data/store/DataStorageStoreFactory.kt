package com.yet1other.bit.feature.tab.settings.page.data.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.domain.storage.StorageRepository
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.feature.tab.settings.page.data.store.DataStorageStore.Action
import com.yet1other.bit.feature.tab.settings.page.data.store.DataStorageStore.Intent
import com.yet1other.bit.feature.tab.settings.page.data.store.DataStorageStore.Label
import com.yet1other.bit.feature.tab.settings.page.data.store.DataStorageStore.Msg
import com.yet1other.bit.feature.tab.settings.page.data.store.DataStorageStore.State
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** A choice writes the setting; the state follows the stored value, so it never shows a choice that was not saved. */
@Inject
internal class DataStorageStoreFactory(
    private val storeFactory: StoreFactory,
    private val settings: SettingsRepository,
    private val storage: StorageRepository,
) {
    fun create(): DataStorageStore =
        object :
            DataStorageStore,
            Store<Intent, State, Label> by storeFactory.create(
                name = "DataStorageStore",
                initialState = State(),
                bootstrapper = SimpleBootstrapper(Action.Observe),
                executorFactory = ::ExecutorImpl,
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl : CoroutineExecutor<Intent, Action, State, Msg, Label>() {
        private var reading: Job? = null

        override fun executeAction(action: Action) {
            when (action) {
                Action.Observe -> {
                    show(storage.fileDownloads, Msg::FileDownloadsLoaded)
                    show(storage.keeping, Msg::KeepingLoaded)
                    show(settings.liveHistory, Msg::LiveHistoryLoaded)
                    show(storage.passedOn, Msg::PassedOnCounted)
                }
            }
        }

        private fun <T> show(flow: Flow<T>, msg: (T) -> Msg) {
            scope.launch { flow.collect { dispatch(msg(it)) } }
        }

        override fun executeIntent(intent: Intent) {
            when (intent) {
                Intent.ReadUsage -> readUsage()
                is Intent.SelectFileDownloads -> save { storage.setFileDownloads(intent.downloads) }
                is Intent.SelectKeeping ->
                    save {
                        storage.setKeeping(intent.keeping)
                        // A shorter period has removed something by now.
                        readUsage()
                    }
                is Intent.SelectLiveHistory -> save { settings.setLiveHistory(intent.history) }
            }
        }

        private fun readUsage() {
            reading?.cancel()
            reading = scope.launch {
                storing(onNotStored = { dispatch(Msg.UsageRead(null)) }) { dispatch(Msg.UsageRead(storage.usage())) }
            }
        }

        /** The state follows the stored value, so a write that failed leaves the old one there. */
        private fun save(write: suspend () -> Unit) {
            scope.launch { storing(onNotStored = { publish(Label.NotSaved) }) { write() } }
        }
    }

    private object ReducerImpl : Reducer<State, Msg> {
        override fun State.reduce(msg: Msg): State =
            when (msg) {
                is Msg.UsageRead -> copy(usage = msg.usage)
                is Msg.FileDownloadsLoaded -> copy(fileDownloads = msg.downloads)
                is Msg.KeepingLoaded -> copy(keeping = msg.keeping)
                is Msg.LiveHistoryLoaded -> copy(liveHistory = msg.history)
                is Msg.PassedOnCounted -> copy(passedOn = msg.packets)
            }
    }
}
