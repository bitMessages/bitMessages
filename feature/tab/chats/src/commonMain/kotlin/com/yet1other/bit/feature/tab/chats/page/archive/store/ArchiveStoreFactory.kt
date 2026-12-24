package com.yet1other.bit.feature.tab.chats.page.archive.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.feature.tab.chats.page.archive.ArchiveComponent.Action as RowAction
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Inject
internal class ArchiveStoreFactory(
    private val storeFactory: StoreFactory,
    private val chats: ChatRepository,
) {
    fun create(): ArchiveStore =
        object : ArchiveStore, Store<ArchiveStore.Intent, ArchiveStore.State, ArchiveStore.Label> by storeFactory.create(
            name = "ArchiveStore",
            initialState = ArchiveStore.State(),
            bootstrapper = SimpleBootstrapper(ArchiveStore.Action.ObserveChats),
            executorFactory = ::ExecutorImpl,
            reducer = ReducerImpl,
        ) {}

    private inner class ExecutorImpl :
        CoroutineExecutor<ArchiveStore.Intent, ArchiveStore.Action, ArchiveStore.State, ArchiveStore.Msg, ArchiveStore.Label>() {

        override fun executeAction(action: ArchiveStore.Action) {
            when (action) {
                ArchiveStore.Action.ObserveChats -> scope.launch {
                    chats.chats()
                        .map { all -> all.filter { it.archived }.sortedByDescending { it.lastActivity } }
                        .collect { dispatch(ArchiveStore.Msg.ChatsLoaded(it)) }
                }
            }
        }

        override fun executeIntent(intent: ArchiveStore.Intent) {
            when (intent) {
                is ArchiveStore.Intent.Act -> act(intent)
            }
        }

        /** Unarchive takes the chat back to Chats; Mute turns on or off. */
        private fun act(intent: ArchiveStore.Intent.Act) {
            val chat = state().chats.firstOrNull { it.id == intent.id } ?: return
            save {
                when (intent.action) {
                    RowAction.Unarchive -> chats.setArchived(setOf(chat.id), on = false)
                    RowAction.Mute -> chats.setMuted(setOf(chat.id), on = !chat.muted)
                    // Not in this task (Delete chat comes later); the Model never offers it.
                    RowAction.Delete -> Unit
                }
            }
        }

        /** The rows follow the database, so a write that failed leaves them as they were. */
        private fun save(write: suspend () -> Unit) {
            scope.launch { storing(onNotStored = { publish(ArchiveStore.Label.NotSaved) }) { write() } }
        }
    }

    private object ReducerImpl : Reducer<ArchiveStore.State, ArchiveStore.Msg> {
        override fun ArchiveStore.State.reduce(msg: ArchiveStore.Msg): ArchiveStore.State =
            when (msg) {
                is ArchiveStore.Msg.ChatsLoaded -> copy(chats = msg.chats, loaded = true)
            }
    }
}
