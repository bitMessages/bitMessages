package com.yet1other.bit.feature.tab.settings.main.store

import com.arkivanov.mvikotlin.core.store.Reducer
import com.arkivanov.mvikotlin.core.store.SimpleBootstrapper
import com.arkivanov.mvikotlin.core.store.Store
import com.arkivanov.mvikotlin.core.store.StoreFactory
import com.arkivanov.mvikotlin.extensions.coroutines.CoroutineExecutor
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.NotificationAccess
import com.yet1other.bit.domain.device.NotificationPermission
import com.yet1other.bit.domain.identity.IdentityRepository
import com.yet1other.bit.domain.identity.IdentityState
import com.yet1other.bit.domain.identity.MyIdentity
import com.yet1other.bit.domain.live.LiveAreaRepository
import com.yet1other.bit.domain.peer.BlockRepository
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.settings.NotificationSettingsRepository
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.domain.storage.storing
import com.yet1other.bit.feature.tab.settings.main.store.SettingsStore.Action
import com.yet1other.bit.feature.tab.settings.main.store.SettingsStore.Intent
import com.yet1other.bit.feature.tab.settings.main.store.SettingsStore.Label
import com.yet1other.bit.feature.tab.settings.main.store.SettingsStore.Msg
import com.yet1other.bit.feature.tab.settings.main.store.SettingsStore.State
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** What the list reads; one parameter for the factory of its store. */
@Inject
internal class SettingsSources(
    val identity: IdentityRepository,
    val settings: SettingsRepository,
    val notifications: NotificationSettingsRepository,
    val notificationAccess: NotificationAccess,
    val bluetooth: BluetoothAccess,
    val live: LiveAreaRepository,
    val chats: ChatRepository,
    val saved: SavedMessagesRepository,
    val blocks: BlockRepository,
)

@Inject
internal class SettingsStoreFactory(
    private val storeFactory: StoreFactory,
    private val sources: SettingsSources,
) {
    fun create(): SettingsStore =
        object :
            SettingsStore,
            Store<Intent, State, Label> by storeFactory.create(
                name = "SettingsStore",
                // Read at once, so the first frame shows neither a wrong permission nor an empty top.
                initialState =
                    State(
                        identity = sources.identity.state.value.mine,
                        bluetooth = sources.bluetooth.permission.value,
                        notificationsAllowed =
                            sources.notificationAccess.permission.value == NotificationPermission.Granted,
                    ),
                bootstrapper = SimpleBootstrapper(Action.Observe),
                executorFactory = ::ExecutorImpl,
                reducer = ReducerImpl,
            ) {}

    private inner class ExecutorImpl : CoroutineExecutor<Intent, Action, State, Msg, Label>() {

        override fun executeAction(action: Action) {
            when (action) {
                Action.Observe -> {
                    show(sources.identity.state) { Msg.IdentityLoaded(it.mine) }
                    show(sources.live.area, Msg::AreaLoaded)
                    show(sources.bluetooth.permission, Msg::BluetoothRead)
                    show(sources.chats.chats()) { all -> Msg.ArchivedLoaded(all.count { it.archived }) }
                    show(sources.blocks.blocked) { Msg.BlockedLoaded(it.size) }
                    show(sources.settings.theme, Msg::ThemeLoaded)
                    show(sources.notificationAccess.permission) {
                        Msg.NotificationPermissionRead(it == NotificationPermission.Granted)
                    }
                    show(sources.notifications.messages, Msg::NotifyMessagesLoaded)
                }
            }
        }

        private fun <T> show(flow: Flow<T>, msg: (T) -> Msg) {
            scope.launch { flow.collect { dispatch(msg(it)) } }
        }

        override fun executeIntent(intent: Intent) {
            when (intent) {
                is Intent.SetAvatar -> setAvatar(intent.avatar)
                Intent.OpenSaved -> save { publish(Label.OpenChat(sources.saved.chat())) }
            }
        }

        /**
         * The top follows identity.state. The avatar in use is not written again, so a default that was never changed
         * stays one.
         */
        private fun setAvatar(avatar: Avatar) {
            if (avatar == state().identity?.avatar) return
            save { if (!sources.identity.setAvatar(avatar)) publish(Label.NotSaved) }
        }

        /** The state follows the stored value, so a write that failed leaves the old one there. */
        private fun save(write: suspend () -> Unit) {
            scope.launch { storing(onNotStored = { publish(Label.NotSaved) }) { write() } }
        }
    }

    private object ReducerImpl : Reducer<State, Msg> {
        override fun State.reduce(msg: Msg): State =
            when (msg) {
                is Msg.IdentityLoaded -> copy(identity = msg.identity)
                is Msg.AreaLoaded -> copy(area = msg.area)
                is Msg.BluetoothRead -> copy(bluetooth = msg.permission)
                is Msg.ArchivedLoaded -> copy(archived = msg.count)
                is Msg.BlockedLoaded -> copy(blocked = msg.count)
                is Msg.ThemeLoaded -> copy(theme = msg.theme)
                is Msg.NotificationPermissionRead -> copy(notificationsAllowed = msg.allowed)
                is Msg.NotifyMessagesLoaded -> copy(notifyMessages = msg.on)
            }
    }
}

private val IdentityState.mine: MyIdentity?
    get() = (this as? IdentityState.Ready)?.identity
