package com.yet1other.bit.feature.chat.sheet.reactions.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.ChatHistoryRepository
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.identity.IdentityRepository
import com.yet1other.bit.domain.identity.IdentityState
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Inject
internal class ReactionsStoreFactory(
    private val storeFactory: StoreFactory,
    private val chats: ChatRepository,
    private val histories: ChatHistoryRepository,
    private val identity: IdentityRepository,
) {
    fun create(chat: ChatId, key: MessageKey): ReactionsStore =
        object :
            ReactionsStore,
            Store<Nothing, ReactionsStore.State, Nothing> by storeFactory.create(
                name = "ReactionsStore",
                initialState = ReactionsStore.State(),
                bootstrapper = SimpleBootstrapper(ReactionsStore.Action.Observe),
                executorFactory = { ExecutorImpl(chat, key) },
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl(private val chat: ChatId, private val key: MessageKey) :
        CoroutineExecutor<Nothing, ReactionsStore.Action, ReactionsStore.State, ReactionsStore.Msg, Nothing>() {

        override fun executeAction(action: ReactionsStore.Action) {
            when (action) {
                ReactionsStore.Action.Observe -> {
                    scope.launch {
                        histories.message(chat, key).distinctUntilChanged().collect {
                            dispatch(ReactionsStore.Msg.MessageLoaded(it))
                        }
                    }
                    scope.launch {
                        chats
                            .chat(chat)
                            .map {
                                ReactionsStore.Msg.PeerLoaded(
                                    (it?.kind as? ChatKind.Private)?.peerCode.orEmpty(),
                                    it?.peer,
                                )
                            }
                            .distinctUntilChanged()
                            .collect(::dispatch)
                    }
                    scope.launch {
                        identity.state
                            .filterIsInstance<IdentityState.Ready>()
                            .map { it.identity }
                            .distinctUntilChanged()
                            .collect { dispatch(ReactionsStore.Msg.IdentityLoaded(it)) }
                    }
                }
            }
        }
    }

    private object ReducerImpl : Reducer<ReactionsStore.State, ReactionsStore.Msg> {
        override fun ReactionsStore.State.reduce(msg: ReactionsStore.Msg): ReactionsStore.State =
            when (msg) {
                is ReactionsStore.Msg.MessageLoaded -> copy(message = msg.message)
                is ReactionsStore.Msg.PeerLoaded -> copy(peerCode = msg.code, peer = msg.peer)
                is ReactionsStore.Msg.IdentityLoaded -> copy(me = msg.me)
            }
    }
}
