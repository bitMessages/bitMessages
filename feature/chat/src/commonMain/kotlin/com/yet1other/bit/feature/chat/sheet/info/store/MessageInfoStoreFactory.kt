package com.yet1other.bit.feature.chat.sheet.info.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.ChatHistoryRepository
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@Inject
internal class MessageInfoStoreFactory(
    private val storeFactory: StoreFactory,
    private val chats: ChatRepository,
    private val histories: ChatHistoryRepository,
) {
    fun create(chat: ChatId, key: MessageKey): MessageInfoStore =
        object :
            MessageInfoStore,
            Store<Nothing, MessageInfoStore.State, Nothing> by storeFactory.create(
                name = "MessageInfoStore",
                initialState = MessageInfoStore.State(),
                bootstrapper = SimpleBootstrapper(MessageInfoStore.Action.Observe),
                executorFactory = { ExecutorImpl(chat, key) },
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl(private val chat: ChatId, private val key: MessageKey) :
        CoroutineExecutor<Nothing, MessageInfoStore.Action, MessageInfoStore.State, MessageInfoStore.Msg, Nothing>() {

        override fun executeAction(action: MessageInfoStore.Action) {
            when (action) {
                MessageInfoStore.Action.Observe ->
                    scope.launch {
                        histories.message(chat, key).distinctUntilChanged().collect { message ->
                            // A new status comes with its time (delivered, read): read them with it.
                            val details = message?.let { chats.messageDetails(chat, key) }
                            dispatch(MessageInfoStore.Msg.Loaded(message, details))
                        }
                    }
            }
        }
    }

    private object ReducerImpl : Reducer<MessageInfoStore.State, MessageInfoStore.Msg> {
        override fun MessageInfoStore.State.reduce(msg: MessageInfoStore.Msg): MessageInfoStore.State =
            when (msg) {
                is MessageInfoStore.Msg.Loaded -> copy(message = msg.message, details = msg.details)
            }
    }
}
