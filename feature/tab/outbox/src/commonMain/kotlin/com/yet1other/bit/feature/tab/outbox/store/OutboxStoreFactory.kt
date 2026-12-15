package com.yet1other.bit.feature.tab.outbox.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.ChatSummary
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch

@Inject
internal class OutboxStoreFactory(
    private val storeFactory: StoreFactory,
    private val chats: ChatRepository,
) {
    fun create(): OutboxStore =
        object : OutboxStore, Store<Nothing, OutboxStore.State, Nothing> by storeFactory.create(
            name = "OutboxStore",
            initialState = OutboxStore.State(),
            bootstrapper = SimpleBootstrapper(OutboxStore.Action.Observe),
            executorFactory = ::ExecutorImpl,
            reducer = ReducerImpl,
        ) {}

    private inner class ExecutorImpl :
        CoroutineExecutor<Nothing, OutboxStore.Action, OutboxStore.State, OutboxStore.Msg, Nothing>() {

        override fun executeAction(action: OutboxStore.Action) {
            when (action) {
                OutboxStore.Action.Observe -> {
                    // One subscription to the chats for both: each is a query plus the reach and settings flows.
                    val summaries = chats.chats().shareIn(scope, SharingStarted.WhileSubscribed(), replay = 1)
                    scope.launch { summaries.collect { dispatch(OutboxStore.Msg.ChatsLoaded(it)) } }
                    scope.launch { waiting(summaries).collect { dispatch(OutboxStore.Msg.WaitingLoaded(it)) } }
                }
            }
        }

        /**
         * Follows each chat's messages, and starts again only when the set of chats changes (not on every new last
         * message). Interim (review 2026-12-15-pr12, finding 3): it reads each chat's whole history, again on every write
         * to a message or a reaction in any chat. `OutboxRepository.items`, one query on the outbox table, replaces it.
         */
        @OptIn(ExperimentalCoroutinesApi::class)
        private fun waiting(summaries: Flow<List<ChatSummary>>): Flow<Map<ChatId, List<ChatMessage>>> =
            summaries
                .map { list -> list.map { it.id } }
                .distinctUntilChanged()
                .flatMapLatest { ids ->
                    if (ids.isEmpty()) {
                        flowOf(emptyMap())
                    } else {
                        combine(ids.map { id -> waitingIn(id) }) { perChat -> perChat.toMap() }
                    }
                }
                .distinctUntilChanged()

        private fun waitingIn(id: ChatId): Flow<Pair<ChatId, List<ChatMessage>>> =
            chats.messages(id)
                .map { messages -> id to messages.filter { it.waitsInOutbox() } }
                .distinctUntilChanged()
    }

    private object ReducerImpl : Reducer<OutboxStore.State, OutboxStore.Msg> {
        override fun OutboxStore.State.reduce(msg: OutboxStore.Msg): OutboxStore.State =
            when (msg) {
                is OutboxStore.Msg.ChatsLoaded -> copy(chats = msg.chats)
                is OutboxStore.Msg.WaitingLoaded -> copy(waiting = msg.waiting)
            }
    }
}
