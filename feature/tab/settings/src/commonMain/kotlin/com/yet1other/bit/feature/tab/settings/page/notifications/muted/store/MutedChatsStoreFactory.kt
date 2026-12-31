package com.yet1other.bit.feature.tab.settings.page.notifications.muted.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.store.MutedChatsStore.Action
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.store.MutedChatsStore.Intent
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.store.MutedChatsStore.Label
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.store.MutedChatsStore.Msg
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.store.MutedChatsStore.State
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** The list follows what is stored, so it never shows a change that was not saved. */
@Inject
internal class MutedChatsStoreFactory(
    private val storeFactory: StoreFactory,
    private val chats: ChatRepository,
) {
    fun create(): MutedChatsStore =
        object :
            MutedChatsStore,
            Store<Intent, State, Label> by storeFactory.create(
                name = "MutedChatsStore",
                initialState = State(),
                bootstrapper = SimpleBootstrapper(Action.Observe),
                executorFactory = ::ExecutorImpl,
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl : CoroutineExecutor<Intent, Action, State, Msg, Label>() {

        /** Runs for [UNMUTE_PAUSE_MS] after a tap: a second one falls on the row that took the place of the first. */
        private var pause: Job? = null

        override fun executeAction(action: Action) {
            when (action) {
                Action.Observe -> scope.launch { chats.mutedChats().collect { dispatch(Msg.Loaded(it)) } }
            }
        }

        override fun executeIntent(intent: Intent) {
            when (intent) {
                is Intent.Unmute -> unmute(intent.chat)
            }
        }

        private fun unmute(id: ChatId) {
            if (pause?.isActive == true) return
            val chat = state().muted?.firstOrNull { it.id == id } ?: return
            pause = scope.launch { delay(UNMUTE_PAUSE_MS) }
            scope.launch {
                storing(onNotStored = { publish(Label.NotSaved) }) {
                    chats.setMuted(setOf(id), on = false)
                    publish(Label.Unmuted(chat))
                }
            }
        }
    }

    private object ReducerImpl : Reducer<State, Msg> {
        override fun State.reduce(msg: Msg): State =
            when (msg) {
                is Msg.Loaded -> copy(muted = msg.muted)
            }
    }
}

/** Two taps in a row are over by then, and somebody who goes down the list does not wait for it. */
private const val UNMUTE_PAUSE_MS = 500L
