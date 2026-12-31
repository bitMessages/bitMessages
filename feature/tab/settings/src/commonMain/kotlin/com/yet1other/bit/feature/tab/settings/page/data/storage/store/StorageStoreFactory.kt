package com.yet1other.bit.feature.tab.settings.page.data.storage.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.storage.StorageRepository
import com.yet1other.bit.domain.storage.model.ClearedContent
import com.yet1other.bit.domain.storage.model.StoredKind
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.feature.tab.settings.page.data.storage.store.StorageStore.Action
import com.yet1other.bit.feature.tab.settings.page.data.storage.store.StorageStore.Intent
import com.yet1other.bit.feature.tab.settings.page.data.storage.store.StorageStore.Label
import com.yet1other.bit.feature.tab.settings.page.data.storage.store.StorageStore.Msg
import com.yet1other.bit.feature.tab.settings.page.data.storage.store.StorageStore.State
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The sizes are read when the page opens and after a clear, and stand still meanwhile (ADR-063 §6). */
@Inject
internal class StorageStoreFactory(
    private val storeFactory: StoreFactory,
    private val storage: StorageRepository,
    private val chats: ChatRepository,
) {
    fun create(): StorageStore =
        object :
            StorageStore,
            Store<Intent, State, Label> by storeFactory.create(
                name = "StorageStore",
                initialState = State(),
                bootstrapper = SimpleBootstrapper(Action.Read),
                executorFactory = ::ExecutorImpl,
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl : CoroutineExecutor<Intent, Action, State, Msg, Label>() {
        private var naming: Job? = null

        override fun executeAction(action: Action) {
            when (action) {
                Action.Read -> scope.launch { read() }
            }
        }

        private suspend fun read() =
            storing(onNotStored = { dispatch(Msg.NotRead) }) {
                val usage = storage.usage()
                dispatch(Msg.Read(usage))
                name(usage.largest.map { it.chat })
            }

        /**
         * Beside the sizes, each by itself: a chat that cannot be read asks again for ever ([ChatRepository.chat]), and
         * neither the page nor the button waits for it.
         */
        private fun name(largest: List<ChatId>) {
            naming?.cancel()
            naming = scope.launch {
                for (chat in largest) launch { dispatch(Msg.ChatRead(chat, chats.chat(chat).first())) }
            }
        }

        override fun executeIntent(intent: Intent) {
            when (intent) {
                is Intent.Tick -> tick(intent.kind)
                is Intent.Clear -> clear(intent.kinds)
            }
        }

        private fun tick(kind: StoredKind) {
            val state = state()
            if (state.clearing || (state.usage?.kinds?.get(kind)?.clearable ?: 0) <= 0) return
            dispatch(Msg.Ticked(if (kind in state.ticked) state.ticked - kind else state.ticked + kind))
        }

        private fun clear(kinds: Set<StoredKind>) {
            if (state().clearing || kinds.isEmpty()) return
            dispatch(Msg.Clearing(on = true))
            scope.launch {
                var cleared = ClearedContent(bytes = 0, all = false)
                storing(onNotStored = {}) { cleared = storage.clear(kinds) }
                // The tick on Saved messages holds for one clear.
                dispatch(Msg.Ticked(StorageStore.TICKED))
                read()
                dispatch(Msg.Clearing(on = false))
                publish(Label.Cleared(cleared))
            }
        }
    }

    private object ReducerImpl : Reducer<State, Msg> {
        override fun State.reduce(msg: Msg): State =
            when (msg) {
                is Msg.Read -> copy(usage = msg.usage, unreadable = false)
                is Msg.ChatRead ->
                    copy(chats = if (msg.header == null) chats - msg.chat else chats + (msg.chat to msg.header))
                Msg.NotRead -> copy(usage = null, chats = emptyMap(), unreadable = true)
                is Msg.Ticked -> copy(ticked = msg.kinds)
                is Msg.Clearing -> copy(clearing = msg.on)
            }
    }
}
