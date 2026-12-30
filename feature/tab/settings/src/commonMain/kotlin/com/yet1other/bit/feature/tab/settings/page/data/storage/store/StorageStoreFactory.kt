package com.yet1other.bit.feature.tab.settings.page.data.storage.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.ChatHeader
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.storage.StorageRepository
import com.yet1other.bit.domain.storage.StorageUsage
import com.yet1other.bit.domain.storage.StoredKind
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.feature.tab.settings.page.data.storage.store.StorageStore.Action
import com.yet1other.bit.feature.tab.settings.page.data.storage.store.StorageStore.Intent
import com.yet1other.bit.feature.tab.settings.page.data.storage.store.StorageStore.Label
import com.yet1other.bit.feature.tab.settings.page.data.storage.store.StorageStore.Msg
import com.yet1other.bit.feature.tab.settings.page.data.storage.store.StorageStore.State
import dev.zacsweers.metro.Inject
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
        object : StorageStore, Store<Intent, State, Label> by storeFactory.create(
            name = "StorageStore",
            initialState = State(),
            bootstrapper = SimpleBootstrapper(Action.Read),
            executorFactory = ::ExecutorImpl,
            reducer = ReducerImpl,
        ) {}

    private inner class ExecutorImpl : CoroutineExecutor<Intent, Action, State, Msg, Label>() {

        override fun executeAction(action: Action) {
            when (action) {
                Action.Read -> scope.launch { read() }
            }
        }

        private suspend fun read() = storing(onNotStored = { dispatch(Msg.NotRead) }) {
            val usage = storage.usage()
            dispatch(Msg.Read(usage, headers(usage)))
        }

        private suspend fun headers(usage: StorageUsage): Map<ChatId, ChatHeader> =
            usage.largest.mapNotNull { amount -> chats.chat(amount.chat).first()?.let { amount.chat to it } }.toMap()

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
                var gone = 0L
                storing(onNotStored = { gone = 0L }) { gone = storage.clear(kinds) }
                // The tick on Saved messages holds for one clear.
                dispatch(Msg.Ticked(StorageStore.TICKED))
                read()
                dispatch(Msg.Clearing(on = false))
                publish(if (gone > 0) Label.Cleared(gone) else Label.NotCleared)
            }
        }
    }

    private object ReducerImpl : Reducer<State, Msg> {
        override fun State.reduce(msg: Msg): State = when (msg) {
            is Msg.Read -> copy(usage = msg.usage, chats = msg.chats, unreadable = false)
            Msg.NotRead -> copy(usage = null, chats = emptyMap(), unreadable = true)
            is Msg.Ticked -> copy(ticked = msg.kinds)
            is Msg.Clearing -> copy(clearing = msg.on)
        }
    }
}
