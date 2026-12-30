package com.yet1other.bit.feature.root.main.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.identity.IdentityRepository
import com.yet1other.bit.domain.identity.IdentityState
import com.yet1other.bit.domain.settings.AppearanceRepository
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.domain.wipe.WipeService
import com.yet1other.bit.domain.wipe.WipeState
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

@Inject
internal class RootStoreFactory(
    private val storeFactory: StoreFactory,
    private val identity: IdentityRepository,
    private val settings: SettingsRepository,
    private val appearance: AppearanceRepository,
    private val chats: ChatRepository,
    private val wipe: WipeService,
) {
    fun create(): RootStore =
        object :
            RootStore,
            Store<RootStore.Intent, RootStore.State, RootStore.Label> by storeFactory.create(
                name = "RootStore",
                initialState = RootStore.State(wipe = wipe.state.value),
                bootstrapper = SimpleBootstrapper(RootStore.Action.Observe),
                executorFactory = ::ExecutorImpl,
                reducer = ReducerImpl,
            ) {}

    /** On the immediate dispatcher, so an identity that is known already decides the root's first screen at once. */
    private inner class ExecutorImpl :
        CoroutineExecutor<RootStore.Intent, RootStore.Action, RootStore.State, RootStore.Msg, RootStore.Label>(
            Dispatchers.Main.immediate,
        ) {

        /** The newest chat asked for; an older one still being read is dropped. */
        private var check: Job? = null

        override fun executeAction(action: RootStore.Action) {
            when (action) {
                RootStore.Action.Observe -> {
                    scope.launch { identity.state.collect { dispatch(RootStore.Msg.IdentityChanged(it)) } }
                    scope.launch { wipe.state.collect { dispatch(RootStore.Msg.WipeChanged(it)) } }
                    scope.launch { settings.theme.collect { dispatch(RootStore.Msg.ThemeLoaded(it)) } }
                    scope.launch { appearance.appearance.collect { dispatch(RootStore.Msg.AppearanceLoaded(it)) } }
                }
            }
        }

        override fun executeIntent(intent: RootStore.Intent) {
            check?.cancel()
            when (intent) {
                is RootStore.Intent.CheckStartChat -> {
                    dispatch(RootStore.Msg.StartChatChecked(null))
                    check = scope.launch {
                        val chat = readOnceReady(intent.id)
                        dispatch(
                            RootStore.Msg.StartChatChecked(
                                RootStore.StartChat(intent.id, canOpen = chat != null, invited = chat.isInvitation()),
                            ),
                        )
                    }
                }
                is RootStore.Intent.OpenChat -> check = scope.launch {
                        readToOpen(intent.id)?.let { publish(RootStore.Label.OpenChat(intent.id, it.isInvitation())) }
                    }
            }
        }

        /** Reads the chat again when the phone was locked in between. */
        @OptIn(ExperimentalCoroutinesApi::class)
        private suspend fun readOnceReady(id: ChatId): ChatHeader? =
            identity.state
                .transformLatest<IdentityState, ChatHeader?> { if (it is IdentityState.Ready) emit(readToOpen(id)) }
                .first()

        /**
         * Null: not to be opened. A chat the phone could not get ready is one of them: the tabs show their list, as for
         * one that is gone.
         */
        private suspend fun readToOpen(id: ChatId): ChatHeader? {
            var chat: ChatHeader? = null
            storing(onNotStored = { Log.w(TAG, "chat not opened: not stored") }) { chat = chats.chat(id).first() }
            return chat.takeIf { wipe.state.value == WipeState.Idle }
        }

        private fun ChatHeader?.isInvitation() = this?.group?.membership == GroupMembership.Invited
    }

    private object ReducerImpl : Reducer<RootStore.State, RootStore.Msg> {
        override fun RootStore.State.reduce(msg: RootStore.Msg): RootStore.State =
            when (msg) {
                is RootStore.Msg.IdentityChanged -> copy(identity = msg.identity)
                is RootStore.Msg.WipeChanged -> copy(wipe = msg.wipe)
                is RootStore.Msg.ThemeLoaded -> copy(theme = msg.theme)
                is RootStore.Msg.AppearanceLoaded -> copy(appearance = msg.appearance)
                is RootStore.Msg.StartChatChecked -> copy(startChat = msg.startChat)
            }
    }

    private companion object {
        const val TAG = "Root"
    }
}
