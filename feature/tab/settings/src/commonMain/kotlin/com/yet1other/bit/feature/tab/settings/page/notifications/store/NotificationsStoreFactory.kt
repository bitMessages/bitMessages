package com.yet1other.bit.feature.tab.settings.page.notifications.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.device.NotificationAccess
import com.yet1other.bit.domain.device.NotificationPermission
import com.yet1other.bit.domain.settings.NotificationSettingsRepository
import com.yet1other.bit.domain.storage.storing
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

/** A toggle writes the setting; the state follows the stored value, so it never shows a choice that was not saved. */
@Inject
internal class NotificationsStoreFactory(
    private val storeFactory: StoreFactory,
    private val settings: NotificationSettingsRepository,
    private val access: NotificationAccess,
    private val chats: ChatRepository,
) {
    fun create(): NotificationsStore =
        object :
            NotificationsStore,
            Store<NotificationsStore.Intent, NotificationsStore.State, NotificationsStore.Label> by storeFactory.create(
                name = "NotificationsStore",
                initialState = NotificationsStore.State(permission = access.permission.value),
                bootstrapper = SimpleBootstrapper(NotificationsStore.Action.Observe),
                executorFactory = ::ExecutorImpl,
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl :
        CoroutineExecutor<
            NotificationsStore.Intent,
            NotificationsStore.Action,
            NotificationsStore.State,
            NotificationsStore.Msg,
            NotificationsStore.Label,
        >() {

        override fun executeAction(action: NotificationsStore.Action) {
            when (action) {
                NotificationsStore.Action.Observe -> {
                    scope.launch { access.permission.collect { dispatch(NotificationsStore.Msg.PermissionRead(it)) } }
                    scope.launch { settings.messages.collect { dispatch(NotificationsStore.Msg.MessagesLoaded(it)) } }
                    scope.launch {
                        chats.mutedChats().collect { dispatch(NotificationsStore.Msg.MutedLoaded(it.size)) }
                    }
                    scope.launch {
                        settings.textOnLockScreen.collect {
                            dispatch(NotificationsStore.Msg.TextOnLockScreenLoaded(it))
                        }
                    }
                }
            }
        }

        override fun executeIntent(intent: NotificationsStore.Intent) {
            val state = state()
            when (intent) {
                NotificationsStore.Intent.Allow -> scope.launch { allow(state.permission) }
                NotificationsStore.Intent.ToggleMessages -> save { settings.setMessages(!state.messages) }
                NotificationsStore.Intent.ToggleTextOnLockScreen ->
                    save { settings.setTextOnLockScreen(!state.textOnLockScreen) }
            }
        }

        /**
         * After a first refusal Android may ask once more, so the prompt is tried before the system settings. A refusal
         * given just now is an answer: the settings open only on the next tap.
         */
        private suspend fun allow(before: NotificationPermission) {
            val after = access.request()
            if (before == NotificationPermission.Denied && after == NotificationPermission.Denied) access.openSettings()
        }

        /** The state follows the stored value, so a write that failed leaves the old one there. */
        private fun save(write: suspend () -> Unit) {
            scope.launch { storing(onNotStored = { publish(NotificationsStore.Label.NotSaved) }) { write() } }
        }
    }

    private object ReducerImpl : Reducer<NotificationsStore.State, NotificationsStore.Msg> {
        override fun NotificationsStore.State.reduce(msg: NotificationsStore.Msg): NotificationsStore.State =
            when (msg) {
                is NotificationsStore.Msg.PermissionRead -> copy(permission = msg.permission)
                is NotificationsStore.Msg.MessagesLoaded -> copy(messages = msg.on)
                is NotificationsStore.Msg.TextOnLockScreenLoaded -> copy(textOnLockScreen = msg.on)
                is NotificationsStore.Msg.MutedLoaded -> copy(muted = msg.count)
            }
    }
}
